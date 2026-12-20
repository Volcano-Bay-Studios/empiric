package xyz.volcanobay.empiric.gametest;

import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.*;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.atmosphere.volume.AtmosphereVolume;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.client.flow.ClientFlowField;
import xyz.volcanobay.empiric.core.flow.GasField;
import xyz.volcanobay.empiric.networking.packet.FlowFieldS2CPacket;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.FlowOverlaySystem;
import xyz.volcanobay.empiric.system.OutdoorWakeSystem;
import xyz.volcanobay.empiric.system.RoomFlowSystem;

import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Outdoor wakes following the flow. They grow after a strong current or a plume, give cells back once the air there
 * is plain open air again, and run on while they are rebuilt.
 */
final class WakeGameTests {

    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private WakeGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("wake_breach_reaches_far", WakeGameTests::reachesFar),
                test.apply("wake_outdoor_fan_blows_far", WakeGameTests::fanBlowsFar),
                test.apply("flow_fan_draws_air_in", WakeGameTests::drawsAirIn),
                test.apply("wake_warm_doorway_stays_small", WakeGameTests::warmDoorway),
                test.apply("wake_shrinks_after_vent", WakeGameTests::shrinks),
                test.apply("wake_no_cycling", WakeGameTests::noCycling),
                test.apply("wake_plume_doesnt_vanish", WakeGameTests::plume),
                test.apply("wake_build_keeps_flowing", WakeGameTests::keepsFlowing),
                test.apply("wake_full_follows_stream", WakeGameTests::fullFollowsStream),
                test.apply("wake_mixed_cells", WakeGameTests::mixedCells),
                test.apply("wake_view_sends_nearest", WakeGameTests::viewSendsNearest),
                test.apply("wake_detail_follows_stream", WakeGameTests::detailFollowsStream),
                test.apply("wake_level_cap_holds", WakeGameTests::levelCap));
    }

    /**
     * A room at about twice open air's pressure, breached at the top. Its gas is thrown well up.
     */
    private static void reachesFar(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos inside = new OctPos(min.offset(3, 2, 3), 0);
            AtmosphereNetwork room = FlowGameTests.room(helper, inside);
            room.getVolume().addChemical(chemical(helper, "empiric:nitrogen"), 8000, Volume.State.GAS);
            room.markDirty();
            RoomFlowSystem.wake(room);
            RoomFlowSystem.finishBuilds(level);
            BlockPos hole = min.offset(3, 7, 3);
            level.setBlock(hole, Blocks.AIR.defaultBlockState(), FLAGS);
            double reach = 0;
            for (int tick = 0; tick < 200; tick++) {
                tick(level);
                OutdoorWake wake = OutdoorWakeSystem.at(level, inside);
                if (wake != null) {
                    for (FlowCell fragment : wake.shape().fragments()) {
                        reach = Math.max(reach, fragment.cellY() * 2 + 1 - (hole.getY() + 0.5));
                    }
                }
            }
            helper.assertTrue(reach > 12, String.format(Locale.ROOT, "10 s after a breach the wake only reaches %.1f m above the hole", reach));
        });
    }

    /**
     * A fan in open air blowing at 10 m/s. The air 10 m in front of it moves too.
     */
    private static void fanBlowsFar(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        FlowGameTests.flowing(helper, min, min, () -> {
            ServerLevel level = helper.getLevel();
            OctPos fan = new OctPos(min.offset(4, 4, 4), 0);
            OctPos probe = new OctPos(min.offset(14, 4, 4), 0);
            for (int tick = 0; tick < 100; tick++) {
                RoomFlowSystem.blow(level, fan, Direction.EAST, 10);
                tick(level);
            }
            double wind = speed(level, probe);
            helper.assertTrue(wind > 1, String.format(Locale.ROOT, "10 m in front of a fan blowing at 10 m/s outdoors the air moves at %.2f m/s", wind));
        });
    }

    /**
     * A fan blowing along a long closed room. Its current carries on well past the fan before it turns back.
     */
    private static void drawsAirIn(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(23, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos fan = new OctPos(min.offset(3, 3, 3), 0);
            OctPos ahead = new OctPos(min.offset(11, 3, 3), 0);
            for (int tick = 0; tick < 160; tick++) {
                RoomFlowSystem.blow(level, fan, Direction.EAST, 10);
                tick(level);
            }
            double wind = speed(level, ahead);
            helper.assertTrue(wind > 0.5, String.format(Locale.ROOT, "8 m ahead of a fan in a room the air moves at %.2f m/s", wind));
        });
    }

    /**
     * A room 15 K warm with an opening into open air. The faint draught out of it doesn't spread the wake far.
     */
    private static void warmDoorway(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos inside = new OctPos(min.offset(3, 6, 3), 0);
            AtmosphereNetwork room = FlowGameTests.room(helper, inside);
            room.getVolume().setTemperature(room.getVolume().getTemperature() + 15);
            room.markDirty();
            OctPos outside = new OctPos(min.offset(3, 8, 3), 0);
            Opening opening = new Opening(1, Opening.at(outside));
            int most = 0;
            for (int tick = 0; tick < 200; tick++) {
                RoomFlowSystem.open(level, inside, Direction.UP, opening);
                tick(level);
                most = Math.max(most, OutdoorWakeSystem.cellCount(level));
            }
            helper.assertTrue(OutdoorWakeSystem.at(level, outside) != null, "the opening into open air didn't make a wake there");
            helper.assertTrue(most <= 64, "a warm room's opening spread its wake over " + most + " cells");
        });
    }

    /**
     * A fan outdoors blows hard, then is turned right down. The wake gives the cells it no longer stirs back.
     */
    private static void shrinks(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        FlowGameTests.flowing(helper, min, min, () -> {
            ServerLevel level = helper.getLevel();
            OctPos fan = new OctPos(min.offset(4, 4, 4), 0);
            int peak = 0;
            for (int tick = 0; tick < 100; tick++) {
                RoomFlowSystem.blow(level, fan, Direction.EAST, 15);
                tick(level);
                peak = Math.max(peak, OutdoorWakeSystem.cellCount(level));
            }
            for (int tick = 0; tick < 600; tick++) {
                RoomFlowSystem.blow(level, fan, Direction.EAST, 0.05);
                tick(level);
            }
            OutdoorWake wake = OutdoorWakeSystem.at(level, fan);
            helper.assertTrue(wake != null, "the wake around a fan still blowing ended");
            helper.assertTrue(wake.cellCount() < peak / 4, "the wake around a turned down fan still has " + wake.cellCount() + " cells, it had " + peak + " at most");
        });
    }

    /**
     * A steady fan outdoors. Its wake settles on a shape instead of growing into cells and giving them back over and over.
     */
    private static void noCycling(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        FlowGameTests.flowing(helper, min, min, () -> {
            ServerLevel level = helper.getLevel();
            OctPos fan = new OctPos(min.offset(4, 4, 4), 0);
            Long2IntOpenHashMap flips = new Long2IntOpenHashMap();
            LongOpenHashSet before = new LongOpenHashSet();
            for (int tick = 0; tick < 400; tick++) {
                RoomFlowSystem.blow(level, fan, Direction.EAST, 3);
                tick(level);
                OutdoorWake wake = OutdoorWakeSystem.at(level, fan);
                LongOpenHashSet now = new LongOpenHashSet();
                if (wake != null) {
                    for (FlowCell fragment : wake.shape().fragments()) {
                        now.add(CellKeys.key(fragment.cellX(), fragment.cellY(), fragment.cellZ()));
                    }
                }
                if (tick >= 100) {
                    for (long key : now) {
                        if (!before.contains(key)) {
                            flips.addTo(key, 1);
                        }
                    }
                    for (long key : before) {
                        if (!now.contains(key)) {
                            flips.addTo(key, 1);
                        }
                    }
                }
                before = now;
            }
            int most = 0;
            for (int count : flips.values()) {
                most = Math.max(most, count);
            }
            helper.assertTrue(most < 3, "a cell of a steady fan's wake was added or given up " + most + " times in 15 s");
        });
    }

    /**
     * Carbon dioxide put into open air in front of a fan. The wake follows it as it sinks and spreads rather than letting
     * it go at its edge, until it is too thin to follow.
     */
    private static void plume(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        FlowGameTests.flowing(helper, min, min, () -> {
            ServerLevel level = helper.getLevel();
            Chemical carbon = chemical(helper, "empiric:carbon_dioxide");
            OctPos fan = new OctPos(min.offset(4, 4, 4), 0);
            double put = 0;
            for (int tick = 0; tick < 300; tick++) {
                RoomFlowSystem.blow(level, fan, Direction.EAST, 5);
                if (put < 50 && RoomFlowSystem.inject(level, fan, carbon, 5, 293.15)) {
                    put += 5;
                }
                tick(level);
            }
            OutdoorWake wake = OutdoorWakeSystem.at(level, fan);
            helper.assertTrue(wake != null && put == 50, "the fan's wake didn't take the carbon dioxide, " + put + " mol went in");
            double held = 0;
            RoomField field = wake.field();
            for (int cell = 0; cell < field.cellCount(); cell++) {
                held += field.moles(cell, carbon);
            }
            helper.assertTrue(held > 0.6 * put, String.format(Locale.ROOT, "of %.0f mol of carbon dioxide blown at 5 m/s the wake only holds %.1f after 15 s", put, held));
        });
    }

    /**
     * A fan outdoors, with a block placed beside its wake every tick. The wake always has a running field, keeps moving
     * and keeps handing over to the rebuilt ones.
     */
    private static void keepsFlowing(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        FlowGameTests.flowing(helper, min, min, () -> {
            ServerLevel level = helper.getLevel();
            OctPos fan = new OctPos(min.offset(4, 4, 4), 0);
            OctPos probe = new OctPos(min.offset(7, 4, 4), 0);
            for (int tick = 0; tick < 60; tick++) {
                RoomFlowSystem.blow(level, fan, Direction.EAST, 10);
                tick(level);
            }
            OutdoorWake wake = OutdoorWakeSystem.at(level, fan);
            helper.assertTrue(wake != null, "a fan outdoors made no wake");
            double start = speed(level, probe);
            Set<RoomField> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int tick = 0; tick < 12; tick++) {
                level.setBlock(min.offset(3 + tick % 6, 7, 2 + tick / 6), Blocks.STONE.defaultBlockState(), FLAGS);
                RoomFlowSystem.blow(level, fan, Direction.EAST, 10);
                tick(level);
                helper.assertTrue(OutdoorWakeSystem.at(level, fan) == wake, "the fan's wake ended or was replaced at tick " + tick + " of constant block updates");
                seen.add(wake.field());
                double speed = speed(level, probe);
                helper.assertTrue(speed > 0.6 * start, String.format(Locale.ROOT, "the wind in front of the fan fell from %.2f to %.2f m/s at tick %d of constant block updates", start, speed, tick));
            }
            helper.assertTrue(seen.size() >= 4, "under a block update every tick the wake only handed over to " + (seen.size() - 1) + " new fields in 12 ticks");
            for (int tick = 0; tick < 12; tick++) {
                level.setBlock(min.offset(3 + tick % 6, 7, 2 + tick / 6), Blocks.AIR.defaultBlockState(), FLAGS);
            }
        });
    }

    /**
     * Four fans outdoors blowing hard, with the level's wakes held to 300 cells together.
     */
    private static void levelCap(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        int limit = 300;
        OutdoorWakeSystem.limitLevelCells(limit);
        try {
            FlowGameTests.flowing(helper, min, min, () -> {
                ServerLevel level = helper.getLevel();
                int most = 0;
                for (int tick = 0; tick < 200; tick++) {
                    for (int fan = 0; fan < 4; fan++) {
                        RoomFlowSystem.blow(level, new OctPos(min.offset(4 + fan * 12, 4, 4), 0), Direction.UP, 20);
                    }
                    tick(level);
                    int cells = OutdoorWakeSystem.cellCount(level);
                    helper.assertTrue(cells <= limit + 4, "the level's wakes have " + cells + " cells, over the limit of " + limit);
                    most = Math.max(most, cells);
                }
                helper.assertTrue(most > limit / 2, "four fans blowing at 20 m/s only made " + most + " wake cells, so the limit was never tested");
            });
        } finally {
            OutdoorWakeSystem.limitLevelCells(OutdoorWakeSystem.MAX_LEVEL_CELLS);
        }
    }

    /**
     * A wake at its cell limit around a strong fan. It trades its still cells for the stream, which reaches on.
     */
    private static void fullFollowsStream(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        int limit = 300;
        OutdoorWakeSystem.limitLevelCells(limit);
        List<ChunkPos> forced = new ArrayList<>();
        for (ChunkPos chunk : streamChunks(min)) {
            if (!helper.getLevel().getForcedChunks().contains(chunk.toLong())) {
                helper.getLevel().setChunkForced(chunk.x, chunk.z, true);
                forced.add(chunk);
            }
            helper.getLevel().getChunk(chunk.x, chunk.z);
        }
        try {
            FlowGameTests.flowing(helper, min, min, () -> {
                ServerLevel level = helper.getLevel();
                OctPos fan = new OctPos(min.offset(4, 6, 4), 0);
                OctPos probe = new OctPos(min.offset(34, 6, 4), 0);
                for (int tick = 0; tick < 300; tick++) {
                    RoomFlowSystem.blow(level, fan, Direction.EAST, 40);
                    tick(level);
                    OutdoorWakeSystem.awaitBuilds(level);
                    int cells = OutdoorWakeSystem.cellCount(level);
                    helper.assertTrue(cells <= limit + 4, "the wake has " + cells + " cells, over the limit of " + limit);
                }
                double wind = speed(level, probe);
                helper.assertTrue(wind > 0.5, String.format(Locale.ROOT, "30 m along a stream from a fan in a full wake the air moves at %.2f m/s", wind));
            });
        } finally {
            for (ChunkPos chunk : forced) {
                helper.getLevel().setChunkForced(chunk.x, chunk.z, false);
            }
            OutdoorWakeSystem.limitLevelCells(OutdoorWakeSystem.MAX_LEVEL_CELLS);
        }
    }

    /**
     * The chunks a stream blowing east from a test's corner runs through, and those beside it. The test loads them at
     * once and forces only those not forced yet, so releasing them never unloads another test's structure.
     */
    private static List<ChunkPos> streamChunks(BlockPos min) {
        List<ChunkPos> chunks = new ArrayList<>();
        for (int x = (min.getX() - 16) >> 4; x <= (min.getX() + 64) >> 4; x++) {
            for (int z = (min.getZ() - 24) >> 4; z <= (min.getZ() + 32) >> 4; z++) {
                chunks.add(new ChunkPos(x, z));
            }
        }
        return chunks;
    }

    /**
     * A steady stream's cells are smaller on average than those of the calmer air the wake covers beside it.
     */
    private static void detailFollowsStream(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        FlowGameTests.flowing(helper, min, min, () -> {
            ServerLevel level = helper.getLevel();
            OctPos fan = new OctPos(min.offset(4, 6, 4), 0);
            for (int tick = 0; tick < 200; tick++) {
                RoomFlowSystem.blow(level, fan, Direction.EAST, 20);
                tick(level);
            }
            OutdoorWakeSystem.awaitBuilds(level);
            OutdoorWake wake = OutdoorWakeSystem.at(level, fan);
            helper.assertTrue(wake != null, "the fan has no wake");
            double[] wind = wake.field().wind();
            double fastSpan = 0;
            double fastCells = 0;
            double calmSpan = 0;
            double calmCells = 0;
            List<FlowCell> cells = wake.shape().fragments();
            for (int cell = 0; cell < cells.size(); cell++) {
                double speed = Math.sqrt(wind[cell * 3] * wind[cell * 3] + wind[cell * 3 + 1] * wind[cell * 3 + 1] + wind[cell * 3 + 2] * wind[cell * 3 + 2]);
                if (speed > 3) {
                    fastSpan += cells.get(cell).span();
                    fastCells++;
                } else if (speed < 0.5) {
                    calmSpan += cells.get(cell).span();
                    calmCells++;
                }
            }
            helper.assertTrue(fastCells > 0 && calmCells > 0, String.format(Locale.ROOT, "the wake has %.0f fast and %.0f calm cells", fastCells, calmCells));
            double fast = fastSpan / fastCells;
            double calm = calmSpan / calmCells;
            helper.assertTrue(fast < calm, String.format(Locale.ROOT, "cells in the stream average %.2f across %.0f cells, calm air %.2f across %.0f", fast, fastCells, calm, calmCells));
        });
    }

    /**
     * A viewer at the far end of a wake of large cells is sent the air around them, and each large cell arrives whole.
     */
    private static void viewSendsNearest(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        long x = Math.floorDiv(min.getX(), 8) * 4L;
        long y = Math.floorDiv(min.getY(), 8) * 4L;
        long z = Math.floorDiv(min.getZ(), 8) * 4L;
        AtmosphereVolume ambient = new AtmosphereVolume();
        ambient.updateVolume(1000);
        ambient.fill(AtmosphereSystem.levelAtmosphere(helper.getLevel()));
        List<FlowCell> cells = new ArrayList<>();
        for (int dx = 0; dx < 3; dx++) {
            for (int dy = 0; dy < 3; dy++) {
                for (int dz = 0; dz < 3; dz++) {
                    cells.add(new FlowCell(x + dx * 4L, y + dy * 4L, z + dz * 4L, -1L, 4));
                }
            }
        }
        RoomField field = RoomField.assembleWake(shapeOf(cells), ambient, Double.NaN).field();
        Vector3d viewer = new Vector3d((x + 10) * 2.0, (y + 10) * 2.0, (z + 10) * 2.0);
        List<FlowOverlaySystem.Nearby> sent = FlowOverlaySystem.nearest(List.of(field), viewer);
        helper.assertTrue(sent.size() == cells.size(), "the view sent " + sent.size() + " of " + cells.size() + " large cells");
        FlowOverlaySystem.Nearby first = sent.getFirst();
        helper.assertTrue(first.distance() == 0 && first.cell() == field.cellAt((x + 10) * 4, (y + 10) * 4, (z + 10) * 4), "the first cell sent isn't the one around the viewer");
        FlowFieldS2CPacket.Cell large = new FlowFieldS2CPacket.Cell(first.x(), first.y(), first.z(), -1L, 1, 2, 3, false, 4);
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        FlowFieldS2CPacket.CODEC.encode(buffer, new FlowFieldS2CPacket(true, List.of(large), List.of()));
        FlowFieldS2CPacket read = FlowFieldS2CPacket.CODEC.decode(buffer);
        helper.assertTrue(read.cells().size() == 1 && read.cells().getFirst().span() == 4, "a large cell arrived as " + read.cells());
        ClientFlowField client = new ClientFlowField((px, py, pz) -> true);
        client.update(read.cells());
        Vector3d far = new Vector3d((first.x() + 15.5) * 0.5, (first.y() + 15.5) * 0.5, (first.z() + 15.5) * 0.5);
        Vector3d wind = new Vector3d();
        helper.assertTrue(client.sample(far, wind) && wind.distance(1, 2, 3) < 1.0E-6, "the far corner of a large cell reads wind " + wind);
        helper.assertTrue(!client.passable(far.x + 1, far.y, far.z), "the air just past a large cell counts as inside it");
        helper.succeed();
    }

    /**
     * A wake with a 4 m cell beside 2 m cells finds its cells, stays still at rest, and hands its gas over both ways.
     */
    private static void mixedCells(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        long x = min.getX() / 2;
        long y = min.getY() / 2;
        long z = min.getZ() / 2;
        AtmosphereVolume ambient = new AtmosphereVolume();
        ambient.updateVolume(1000);
        ambient.fill(AtmosphereSystem.levelAtmosphere(helper.getLevel()));
        List<FlowCell> mixed = new ArrayList<>();
        List<FlowCell> fine = new ArrayList<>();
        mixed.add(new FlowCell(x, y, z, -1L, 2));
        for (int dy = 0; dy < 2; dy++) {
            for (int dz = 0; dz < 2; dz++) {
                mixed.add(new FlowCell(x + 2, y + dy, z + dz, -1L));
                for (int dx = 0; dx < 3; dx++) {
                    fine.add(new FlowCell(x + dx, y + dy, z + dz, -1L));
                }
            }
        }
        OutdoorWake still = RoomField.assembleWake(shapeOf(mixed), ambient, Double.NaN);
        RoomField field = still.field();
        int large = field.cellAt((x + 1) * 4 + 3, (y + 1) * 4 + 3, (z + 1) * 4 + 3);
        int small = field.cellAt((x + 2) * 4, y * 4, z * 4);
        helper.assertTrue(large == 0 && Math.abs(field.volume(large) - 64) < 1.0E-9, "the far corner of the 4 m cell is in cell " + large);
        helper.assertTrue(small > 0 && Math.abs(field.volume(small) - 8) < 1.0E-9, "the 2 m cell is cell " + small);
        for (int tick = 0; tick < 200; tick++) {
            still.step(0.05, GasField.Settings.DEFAULT);
        }
        helper.assertTrue(field.maxSpeed() < 0.02, String.format(Locale.ROOT, "still air in a mixed wake moves at %.4f m/s", field.maxSpeed()));
        OutdoorWake from = RoomField.assembleWake(shapeOf(fine), ambient, still.baseHeight());
        GasField gas = from.field().gas();
        gas.setMoles(0, 0, gas.moles(0, 0) * 1.2);
        gas.setTemperature(1, 350);
        double moles = gas.totalMoles(0);
        double energy = gas.energy();
        OutdoorWake merged = RoomField.assembleWake(shapeOf(mixed), ambient, still.baseHeight());
        merged.field().takeSeeds(List.of(from.field()));
        OutdoorWake split = RoomField.assembleWake(shapeOf(fine), ambient, still.baseHeight());
        split.field().takeSeeds(List.of(merged.field()));
        for (OutdoorWake wake : List.of(merged, split)) {
            GasField after = wake.field().gas();
            helper.assertTrue(Math.abs(after.totalMoles(0) - moles) < moles * 1.0E-6, String.format(Locale.ROOT, "a handover went from %.3f to %.3f mol", moles, after.totalMoles(0)));
            helper.assertTrue(Math.abs(after.energy() - energy) < energy * 1.0E-6, String.format(Locale.ROOT, "a handover went from %.1f to %.1f J", energy, after.energy()));
        }
        helper.succeed();
    }

    /**
     * A shape over fully open cells, with an edge on every side that faces no other cell.
     */
    private static WakeShape shapeOf(List<FlowCell> fragments) {
        LongOpenHashSet blocks = new LongOpenHashSet();
        double[] open = new double[fragments.size()];
        for (int i = 0; i < open.length; i++) {
            FlowCell fragment = fragments.get(i);
            int span = fragment.span();
            open[i] = 64.0 * span * span * span;
            for (int dx = 0; dx < span; dx++) {
                for (int dy = 0; dy < span; dy++) {
                    for (int dz = 0; dz < span; dz++) {
                        blocks.add(CellKeys.key(fragment.cellX() + dx, fragment.cellY() + dy, fragment.cellZ() + dz));
                    }
                }
            }
        }
        List<WakeShape.Edge> edges = new ArrayList<>();
        for (int i = 0; i < open.length; i++) {
            FlowCell fragment = fragments.get(i);
            int span = fragment.span();
            for (int direction = 0; direction < 6; direction++) {
                int axis = direction >> 1;
                int across = (direction & 1) == 1 ? span : -1;
                int exposed = 0;
                for (int u = 0; u < span; u++) {
                    for (int v = 0; v < span; v++) {
                        long bx = fragment.cellX() + (axis == 0 ? across : u);
                        long by = fragment.cellY() + (axis == 1 ? across : axis == 0 ? u : v);
                        long bz = fragment.cellZ() + (axis == 2 ? across : v);
                        if (!blocks.contains(CellKeys.key(bx, by, bz))) {
                            exposed += 16;
                        }
                    }
                }
                if (exposed > 0) {
                    edges.add(new WakeShape.Edge(i, direction, exposed));
                }
            }
        }
        return new WakeShape(fragments, open, edges);
    }

    private static double speed(ServerLevel level, OctPos pos) {
        RoomField field = RoomFlowSystem.field(level, pos);
        if (field == null) {
            return 0;
        }
        int cell = field.cellAt(pos.getLongX(), pos.getLongY(), pos.getLongZ());
        if (cell < 0) {
            return 0;
        }
        double[] wind = field.wind();
        return Math.sqrt(wind[cell * 3] * wind[cell * 3] + wind[cell * 3 + 1] * wind[cell * 3 + 1] + wind[cell * 3 + 2] * wind[cell * 3 + 2]);
    }

    private static void tick(ServerLevel level) {
        AtmosphereSystem.ATMOSPHERE.get(level).flush();
        RoomFlowSystem.tick(level);
    }

    private static Chemical chemical(GameTestHelper helper, String id) {
        Chemical chemical = ChemicalRegistry.getChemical(id);
        helper.assertTrue(chemical != null, "the chemistry registry didn't load " + id);
        return chemical;
    }
}
