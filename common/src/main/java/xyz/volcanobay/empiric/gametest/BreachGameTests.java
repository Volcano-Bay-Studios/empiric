package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.*;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.FlowSystem;
import xyz.volcanobay.empiric.system.OutdoorWakeSystem;
import xyz.volcanobay.empiric.system.RoomFlowSystem;

import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Rooms breached into open air vent through the hole into an outdoor wake, which ends once the air around it is still
 * again. Also a sealed door, two-way flow through a tall doorway and an opening into open air.
 */
final class BreachGameTests {

    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final double EXTRA_CARBON = 8000;

    private BreachGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("breach_awake_room_vents", helper -> vents(helper, true)),
                test.apply("breach_sleeping_room_vents", helper -> vents(helper, false)),
                test.apply("breach_reseal_keeps_gas", BreachGameTests::reseal),
                test.apply("breach_sealed_trapdoor_holds", BreachGameTests::trapdoor),
                test.apply("breach_doorway_two_way", BreachGameTests::doorway),
                test.apply("breach_opening_to_open_air", BreachGameTests::openAir),
                test.apply("breach_side_hole_settles", BreachGameTests::sideHole),
                test.apply("breach_mined_hole_settles", BreachGameTests::minedHole),
                test.apply("breach_steady_vent_keeps_wake", BreachGameTests::steadyVent),
                test.apply("breach_wake_ends_under_sky", BreachGameTests::coveredWake),
                test.apply("breach_source_keeps_venting", BreachGameTests::sourceKeepsVenting),
                test.apply("flow_keeps_moving_through_reshape", helper -> keepsMoving(helper, false)),
                test.apply("flow_keeps_moving_through_breach", helper -> keepsMoving(helper, true)),
                test.apply("flow_keeps_running_under_constant_updates", BreachGameTests::constantUpdates));
    }

    private static void vents(GameTestHelper helper, boolean awake) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos inside = new OctPos(min.offset(3, 2, 3), 0);
            AtmosphereNetwork room = pressurized(helper, inside);
            double excess = excess(level, room.getVolume());
            if (awake) {
                RoomFlowSystem.wake(room);
                RoomFlowSystem.finishBuilds(level);
                helper.assertTrue(room.flowField() != null, "the room didn't wake");
            } else {
                helper.assertTrue(room.shape() != null, "a small sleeping room didn't keep its cells");
            }
            BlockPos hole = min.offset(3, 7, 3);
            level.setBlock(hole, Blocks.AIR.defaultBlockState(), FLAGS);
            AtmosphereNetwork open = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(inside);
            helper.assertTrue(open != null && open.isWorldAtmosphere(), "the hole didn't open the room to the sky");
            tick(level);
            OutdoorWake wake = OutdoorWakeSystem.at(level, inside);
            helper.assertTrue(wake != null, "breaching the room didn't make a wake over it");
            double start = wake.excess() + wake.vented();
            helper.assertTrue(Math.abs(start - excess) < 0.05 * excess, String.format(Locale.ROOT, "the wake started with %.0f mol over open air, the room had %.0f", start, excess));
            OctPos holeOct = new OctPos(hole, 0);
            double outward = 0;
            double ringing = 0;
            for (int tick = 0; tick < 100; tick++) {
                tick(level);
                RoomField field = wake.field();
                int cell = field.cellAt(holeOct.getLongX(), holeOct.getLongY(), holeOct.getLongZ());
                if (cell >= 0) {
                    double rising = field.velocities(true)[cell * 3 + 1];
                    outward = Math.max(outward, rising);
                    if (tick >= 60) {
                        ringing = Math.max(ringing, Math.abs(rising));
                    }
                }
            }
            helper.assertTrue(ringing < 1.5, "the hole still rings at " + ringing + " m/s 3 s after the breach");
            helper.assertTrue(OutdoorWakeSystem.at(level, inside) == wake, "the wake was rebuilt or ended while venting");
            helper.assertTrue(outward > 5, "the gas only rose through the hole at " + outward + " m/s");
            RoomField field = wake.field();
            int cell = field.cellAt(inside.getLongX(), inside.getLongY(), inside.getLongZ());
            double ambient = AtmosphereSystem.levelAtmosphere(level).pressure * 1000;
            helper.assertTrue(Math.abs(field.pressure(cell) - ambient) < 0.05 * ambient, "the room is still at " + field.pressure(cell) + " Pa after 5 s, open air is at " + ambient);
            double kept = wake.excess() + wake.vented();
            helper.assertTrue(Math.abs(kept - start) < 1.0E-3 * start, String.format(Locale.ROOT, "the wake held plus vented %.1f mol over open air, it started with %.1f", kept, start));
            int ticks = 0;
            while (OutdoorWakeSystem.count(level) > 0 && ticks < 4000) {
                tick(level);
                ticks++;
            }
            helper.assertTrue(OutdoorWakeSystem.count(level) == 0, "the wake didn't end in 200 s, " + diagnose(wake));
        });
    }

    private static void reseal(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos inside = new OctPos(min.offset(3, 2, 3), 0);
            pressurized(helper, inside);
            BlockPos hole = min.offset(3, 7, 3);
            level.setBlock(hole, Blocks.AIR.defaultBlockState(), FLAGS);
            AtmosphereSystem.ATMOSPHERE.get(level).flush();
            tick(level);
            tick(level);
            helper.assertTrue(OutdoorWakeSystem.at(level, inside) != null, "breaching the room didn't make a wake over it");
            level.setBlock(hole, Blocks.STONE.defaultBlockState(), FLAGS);
            AtmosphereNetwork room = FlowGameTests.room(helper, inside);
            double carbon = room.getVolume().getChemicalAmount(carbonDioxide(helper), Volume.State.GAS);
            helper.assertTrue(carbon > 1000, "the resealed room holds only " + carbon + " mol of carbon dioxide, not what the wake held there");
        });
    }

    private static void trapdoor(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        EmpiricCore.modules().subscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.SEALING);
        try {
            FlowGameTests.flowing(helper, min, max, () -> {
                ServerLevel level = helper.getLevel();
                OctPos inside = new OctPos(min.offset(3, 2, 3), 0);
                BlockPos hole = min.offset(3, 7, 3);
                level.setBlock(hole, Blocks.IRON_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.OPEN, false).setValue(TrapDoorBlock.HALF, Half.TOP), FLAGS);
                AtmosphereNetwork room = pressurized(helper, inside);
                RoomFlowSystem.wake(room);
                RoomFlowSystem.finishBuilds(level);
                double before = room.getVolume().getGasPressure();
                for (int tick = 0; tick < 100; tick++) {
                    tick(level);
                }
                helper.assertTrue(AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(inside) == room, "the closed trapdoor didn't keep the room sealed");
                helper.assertTrue(OutdoorWakeSystem.count(level) == 0, "a sealed room made a wake");
                double after = room.getVolume().getGasPressure();
                helper.assertTrue(Math.abs(after - before) < 1.0E-3 * before, "the room behind a closed trapdoor went from " + before + " to " + after + " Pa");
            });
        } finally {
            EmpiricCore.modules().unsubscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.SEALING);
        }
    }

    private static void doorway(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(15, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            for (BlockPos pos : BlockPos.betweenClosed(min.offset(7, 1, 1), min.offset(7, 6, 6))) {
                if (pos.getZ() != min.getZ() + 3) {
                    level.setBlock(pos, Blocks.STONE.defaultBlockState(), FLAGS);
                }
            }
            OctPos bottom = new OctPos(min.offset(7, 1, 3), 0);
            OctPos top = new OctPos(min.offset(7, 6, 3), 0);
            AtmosphereNetwork room = FlowGameTests.room(helper, bottom);
            for (BlockPos pos : BlockPos.betweenClosed(min.offset(1, 1, 1), min.offset(6, 6, 6))) {
                RoomFlowSystem.heat(level, new OctPos(pos, 0), 40000);
            }
            RoomFlowSystem.finishBuilds(level);
            RoomField field = room.flowField();
            helper.assertTrue(field != null, "heating the room didn't wake it");
            double low = 0;
            double high = 0;
            for (int tick = 0; tick < 100; tick++) {
                tick(level);
                if (tick < 40) {
                    continue;
                }
                double[] velocities = field.velocities(true);
                low += velocities[field.cellAt(bottom.getLongX(), bottom.getLongY(), bottom.getLongZ()) * 3];
                high += velocities[field.cellAt(top.getLongX(), top.getLongY(), top.getLongZ()) * 3];
            }
            helper.assertTrue(high > 0 && low < 0, String.format(Locale.ROOT, "hot air didn't leave at the top of the doorway and cold air come in at the bottom, top %+.3f, bottom %+.3f m/s", high / 60, low / 60));
        });
    }

    private static void openAir(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos inside = new OctPos(min.offset(3, 6, 3), 0);
            AtmosphereNetwork room = FlowGameTests.room(helper, inside);
            Chemical nitrogen = ChemicalRegistry.getChemical("empiric:nitrogen");
            helper.assertTrue(nitrogen != null, "the chemistry registry didn't load nitrogen");
            room.getVolume().addChemical(nitrogen, EXTRA_CARBON, Volume.State.GAS);
            room.markDirty();
            OctPos outside = new OctPos(min.offset(3, 8, 3), 0);
            AtmosphereNetwork open = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(outside);
            helper.assertTrue(open != null && open.isWorldAtmosphere(), "the air above the shell isn't open air");
            Opening opening = new Opening(1, Opening.at(outside));
            double before = room.getVolume().getGasPressure();
            double rising = 0;
            boolean woke = false;
            for (int tick = 0; tick < 40; tick++) {
                RoomFlowSystem.open(level, inside, Direction.UP, opening);
                tick(level);
                OutdoorWake wake = OutdoorWakeSystem.at(level, outside);
                if (wake != null) {
                    woke = true;
                    int cell = wake.field().cellAt(outside.getLongX(), outside.getLongY(), outside.getLongZ());
                    rising = Math.max(rising, wake.field().velocities(true)[cell * 3 + 1]);
                }
            }
            helper.assertTrue(woke, "the opening into open air didn't make a wake there");
            helper.assertTrue(rising > 0.5, "the gas above the opening only rises at " + rising + " m/s");
            double after = room.getVolume().getGasPressure();
            helper.assertTrue(after < before - 0.3 * (before - 101325), "the room only went from " + before + " to " + after + " Pa");
        });
    }

    private static void sideHole(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos inside = new OctPos(min.offset(3, 2, 3), 0);
            RoomFlowSystem.wake(pressurized(helper, inside));
            RoomFlowSystem.finishBuilds(level);
            BlockPos hole = min.offset(7, 2, 3);
            level.setBlock(hole, Blocks.AIR.defaultBlockState(), FLAGS);
            level.setBlock(hole.above(), Blocks.AIR.defaultBlockState(), FLAGS);
            OctPos holeOct = new OctPos(hole, 0);
            double ringing = 0;
            for (int tick = 0; tick < 140; tick++) {
                tick(level);
                OutdoorWake wake = OutdoorWakeSystem.at(level, inside);
                helper.assertTrue(wake != null, "the wake ended " + tick + " ticks after the breach, while the room vented");
                RoomField field = wake.field();
                int cell = field.cellAt(holeOct.getLongX(), holeOct.getLongY(), holeOct.getLongZ());
                if (tick >= 100 && cell >= 0) {
                    ringing = Math.max(ringing, Math.abs(field.velocities(true)[cell * 3]));
                }
            }
            helper.assertTrue(ringing < 1.5, "the room still breathes through the hole at " + ringing + " m/s 5 s after the breach");
        });
    }

    private static String diagnose(OutdoorWake wake) {
        RoomField field = wake.field();
        double[] speeds = field.speeds();
        int fastest = 0;
        for (int cell = 0; cell < speeds.length; cell++) {
            if (speeds[cell] > speeds[fastest]) {
                fastest = cell;
            }
        }
        int[] where = new int[3];
        int target = fastest;
        field.forEachCell((cell, x, y, z, mask) -> {
            if (cell == target) {
                where[0] = (int) x;
                where[1] = (int) y;
                where[2] = (int) z;
            }
        });
        return String.format(Locale.ROOT, "max speed %.4f m/s (cell %d at %d %d %d, %.1f Pa, %.2f K, tracked %.3f), %d cells, vented %.1f, excess %.1f",
                field.maxSpeed(), fastest, where[0], where[1], where[2], field.pressure(fastest), field.temperature(fastest), field.trackedShare(fastest), field.cellCount(), wake.vented(), wake.excess());
    }

    private static AtmosphereNetwork pressurized(GameTestHelper helper, OctPos inside) {
        AtmosphereNetwork room = FlowGameTests.room(helper, inside);
        room.getVolume().addChemical(carbonDioxide(helper), EXTRA_CARBON, Volume.State.GAS);
        room.markDirty();
        return room;
    }

    /**
     * Moles a volume holds over what open air would hold in its space at its temperature.
     */
    private static double excess(ServerLevel level, Volume volume) {
        double ambient = AtmosphereSystem.levelAtmosphere(level).pressure * 1000 * volume.getGasSpace() / (8.314462618 * volume.getTemperature());
        return volume.getStateTotal(Volume.State.GAS) - ambient;
    }

    private static void minedHole(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos inside = new OctPos(min.offset(3, 2, 3), 0);
            AtmosphereNetwork room = pressurized(helper, inside);
            RoomFlowSystem.wake(room);
            RoomFlowSystem.finishBuilds(level);
            OctPos holeOct = new OctPos(min.offset(3, 7, 3), 0);
            OutdoorWake first = null;
            double ringing = 0;
            for (int tick = 0; tick < 100; tick++) {
                if (tick < 3) {
                    level.setBlock(min.offset(3 + tick, 7, 3), Blocks.AIR.defaultBlockState(), FLAGS);
                }
                tick(level);
                OutdoorWake wake = OutdoorWakeSystem.at(level, holeOct);
                helper.assertTrue(wake != null, "the hole had no wake " + tick + " ticks into mining it");
                if (tick == 3) {
                    first = wake;
                }
                if (tick > 3) {
                    helper.assertTrue(wake == first, "the wake was rebuilt " + tick + " ticks after the hole was mined");
                }
                if (tick >= 60) {
                    int cell = wake.field().cellAt(holeOct.getLongX(), holeOct.getLongY(), holeOct.getLongZ());
                    ringing = Math.max(ringing, Math.abs(wake.field().velocities(true)[cell * 3 + 1]));
                }
            }
            helper.assertTrue(ringing < 1.5, "a hole mined a block a tick still rings at " + ringing + " m/s 3 s later");
        });
    }

    private static void steadyVent(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos inside = new OctPos(min.offset(3, 6, 3), 0);
            AtmosphereNetwork room = FlowGameTests.room(helper, inside);
            Chemical nitrogen = ChemicalRegistry.getChemical("empiric:nitrogen");
            helper.assertTrue(nitrogen != null, "the chemistry registry didn't load nitrogen");
            OctPos outside = new OctPos(min.offset(3, 8, 3), 0);
            Opening opening = new Opening(1, Opening.at(outside));
            OutdoorWake kept = null;
            for (int tick = 0; tick < 1200; tick++) {
                if (room.getVolume().getGasPressure() < 101325 + 5000) {
                    room.getVolume().addChemical(nitrogen, 500, Volume.State.GAS);
                    room.markDirty();
                }
                RoomFlowSystem.open(level, inside, Direction.UP, opening);
                tick(level);
                OutdoorWake wake = OutdoorWakeSystem.at(level, outside);
                if (tick == 5) {
                    helper.assertTrue(wake != null, "the vent into open air made no wake");
                    kept = wake;
                }
                if (tick > 5) {
                    helper.assertTrue(wake == kept, "a running vent's wake ended or was rebuilt after " + tick + " ticks");
                }
            }
        });
    }

    /**
     * A wake started at the back of a long roofed room with a window at the front. Its edges are held at ambient, so
     * any edge left under the roof would draw the gas into the room's corners instead of out of the window.
     */
    private static void coveredWake(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(13, 6, 6);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            FlowGameTests.shell(level, min, max);
            for (BlockPos pos : BlockPos.betweenClosed(min.offset(13, 2, 2), min.offset(13, 3, 4))) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
            }
            OctPos back = new OctPos(min.offset(1, 1, 3), 0);
            tick(level);
            AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(back);
            helper.assertTrue(room != null && room.isWorldAtmosphere(), "the room with a window isn't open air");
            OutdoorWakeSystem.request(level, back);
            tick(level);
            tick(level);
            OutdoorWake wake = OutdoorWakeSystem.at(level, back);
            helper.assertTrue(wake != null, "asking for a wake at the back of the room didn't make one");
            int covered = 0;
            BoundingBox inside = BoundingBox.fromCorners(min.offset(1, 1, 1), max.offset(-1, -1, -1));
            for (WakeShape.Edge edge : wake.shape().edges()) {
                FlowCell fragment = wake.shape().fragments().get(edge.fragment());
                BlockPos corner = new BlockPos((int) fragment.cellX() * 2, (int) fragment.cellY() * 2, (int) fragment.cellZ() * 2);
                if (inside.intersects(BoundingBox.fromCorners(corner, corner.offset(1, 1, 1))) && OutdoorWakeSystem.covered(level, fragment)) {
                    covered++;
                }
            }
            OctPos window = new OctPos(min.offset(14, 2, 3), 0);
            helper.assertTrue(covered == 0, covered + " of the wake's " + wake.shape().edges().size() + " edges are inside the roofed room");
            helper.assertTrue(wake.field().cellAt(window.getLongX(), window.getLongY(), window.getLongZ()) >= 0, "the wake doesn't reach out of the window");
        });
    }

    /**
     * Gas fed into a room keeps coming out of a hole mined in it. The room becomes open air when it is breached, so its
     * gas source has to feed the wake there, or it would go nowhere.
     */
    private static void sourceKeepsVenting(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos source = new OctPos(min.offset(2, 3, 3), 0);
            BlockPos wall = min.offset(7, 3, 3);
            OctPos hole = new OctPos(wall, 0);
            Chemical nitrogen = ChemicalRegistry.getChemical("empiric:nitrogen");
            helper.assertTrue(nitrogen != null, "the chemistry registry didn't load nitrogen");
            level.setBlock(wall, Blocks.AIR.defaultBlockState(), FLAGS);
            double perTick = 2;
            for (int tick = 0; tick < 20; tick++) {
                RoomFlowSystem.inject(level, source, nitrogen, perTick, 293.15);
                tick(level);
            }
            OutdoorWake wake = OutdoorWakeSystem.at(level, hole);
            helper.assertTrue(wake != null, "breaching the room made no wake over the hole");
            double before = wake.vented();
            for (int tick = 0; tick < 60; tick++) {
                RoomFlowSystem.inject(level, source, nitrogen, perTick, 293.15);
                tick(level);
            }
            helper.assertTrue(OutdoorWakeSystem.at(level, hole) == wake, "the wake was rebuilt or ended while the gas came in");
            double vented = wake.vented() - before;
            helper.assertTrue(vented > 0.5 * 60 * perTick, "of " + 60 * perTick + " mol fed into a breached room in 3 s only " + vented + " came out of the wake");
            int cell = wake.field().cellAt(hole.getLongX(), hole.getLongY(), hole.getLongZ());
            helper.assertTrue(wake.field().wind()[cell * 3] > 0, "the gas at the hole doesn't blow out of it");
        });
    }

    /**
     * A fan drives a current through a room, then a block is placed in a far corner, or a hole is mined in a wall. The
     * current is still there right after, in the rebuilt field or in the wake, instead of starting again from still.
     */
    private static void keepsMoving(GameTestHelper helper, boolean breach) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos fan = new OctPos(min.offset(2, 3, 3), 0);
            OctPos probe = new OctPos(min.offset(4, 3, 3), 0);
            for (int tick = 0; tick < 40; tick++) {
                RoomFlowSystem.blow(level, fan, Direction.EAST, 10);
                tick(level);
            }
            RoomField before = RoomFlowSystem.field(level, probe);
            helper.assertTrue(before != null, "the fan didn't wake the room");
            double wind = before.wind()[before.cellAt(probe.getLongX(), probe.getLongY(), probe.getLongZ()) * 3];
            helper.assertTrue(wind > 1, "a 10 m/s fan only made a " + wind + " m/s current");
            BlockPos changed = breach ? min.offset(7, 3, 6) : min.offset(1, 1, 6);
            level.setBlock(changed, breach ? Blocks.AIR.defaultBlockState() : Blocks.STONE.defaultBlockState(), FLAGS);
            String what = breach ? "breaching the room" : "placing a block in the room";
            RoomField after = before;
            for (int tick = 0; tick < 4; tick++) {
                RoomFlowSystem.blow(level, fan, Direction.EAST, 10);
                tick(level);
                after = RoomFlowSystem.field(level, probe);
                helper.assertTrue(after != null, "the current had no field " + tick + " ticks after " + what);
                int cell = after.cellAt(probe.getLongX(), probe.getLongY(), probe.getLongZ());
                helper.assertTrue(cell >= 0, "the probe had no cell " + tick + " ticks after " + what);
                double kept = after.wind()[cell * 3];
                helper.assertTrue(kept > 0.6 * wind, tick + " ticks after " + what + " the " + wind + " m/s current fell to " + kept + " m/s");
            }
            helper.assertTrue(after != before, "the field for the room's new shape never took over after " + what);
        });
    }

    /**
     * A block placed in an awake room every tick. The room keeps flowing on its old field while each new one is built,
     * and hands over to a newer field every couple of ticks instead of starting each build again.
     */
    private static void constantUpdates(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos fan = new OctPos(min.offset(2, 3, 3), 0);
            OctPos probe = new OctPos(min.offset(4, 3, 3), 0);
            for (int tick = 0; tick < 40; tick++) {
                RoomFlowSystem.blow(level, fan, Direction.EAST, 10);
                tick(level);
            }
            Set<RoomField> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int tick = 0; tick < 12; tick++) {
                level.setBlock(min.offset(1 + tick % 6, 6, 1 + tick / 6), Blocks.STONE.defaultBlockState(), FLAGS);
                RoomFlowSystem.blow(level, fan, Direction.EAST, 10);
                tick(level);
                RoomField field = RoomFlowSystem.field(level, probe);
                helper.assertTrue(field != null, "the room had no running field at tick " + tick + " of constant block updates");
                seen.add(field);
            }
            helper.assertTrue(seen.size() >= 4, "under a block update every tick the room only handed over to " + (seen.size() - 1) + " new fields in 12 ticks");
        });
    }

    private static void tick(ServerLevel level) {
        AtmosphereSystem.ATMOSPHERE.get(level).flush();
        RoomFlowSystem.tick(level);
    }

    private static Chemical carbonDioxide(GameTestHelper helper) {
        Chemical chemical = ChemicalRegistry.getChemical("empiric:carbon_dioxide");
        helper.assertTrue(chemical != null, "the chemistry registry didn't load carbon dioxide");
        return chemical;
    }
}
