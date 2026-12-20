package xyz.volcanobay.empiric.gametest;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.RoomField;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.oct.OctLevel;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.system.SystemPhase;
import xyz.volcanobay.empiric.networking.packet.FlowOverlayS2CPacket;
import xyz.volcanobay.empiric.system.*;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

final class FlowGameTests {

    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private FlowGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("flow_blast_calms", FlowGameTests::blastCalms),
                test.apply("flow_unsubscribed_does_nothing", FlowGameTests::unsubscribed),
                test.apply("flow_conserves_through_sleep", FlowGameTests::conserves),
                test.apply("flow_thin_wall_barrier", FlowGameTests::barrier),
                test.apply("flow_stratifies", FlowGameTests::stratifies),
                test.apply("flow_hot_gas_rises", FlowGameTests::hotGasRises),
                test.apply("flow_reshape_keeps_spread", FlowGameTests::reshapeKeepsSpread),
                test.apply("flow_split_shares_by_cells", FlowGameTests::splitSharesByCells),
                test.apply("flow_reacts_in_hot_cell", FlowGameTests::reactsInHotCell),
                test.apply("flow_hot_wall_wakes_room", FlowGameTests::hotWallWakesRoom),
                test.apply("flow_debug_velocity", FlowGameTests::debugVelocity),
                test.apply("flow_builds_next_tick", FlowGameTests::buildsNextTick),
                test.apply("flow_floor_heater_plume", FlowGameTests::floorHeaterPlume));
    }

    private static void unsubscribed(GameTestHelper helper) {
        helper.assertFalse(FlowSystem.FLOW.isEnabled(), "flow is subscribed by default");
        BlockPos min = base(helper);
        BlockPos max = min.offset(5, 7, 5);
        try {
            shell(helper.getLevel(), min, max);
            OctPos inside = new OctPos(min.offset(2, 2, 2), 0);
            AtmosphereNetwork room = room(helper, inside);
            double before = room.getVolume().getChemicalAmount(carbonDioxide(helper), Volume.State.GAS);
            helper.assertFalse(RoomFlowSystem.inject(helper.getLevel(), inside, carbonDioxide(helper), 5, 293), "unsubscribed flow put gas into a cell");
            helper.assertTrue(room.flowField() == null && RoomFlowSystem.awakeCount(helper.getLevel()) == 0, "unsubscribed flow woke a room");
            double after = room.getVolume().getChemicalAmount(carbonDioxide(helper), Volume.State.GAS);
            helper.assertTrue(Math.abs(after - before - 5) < 1.0E-9, "the gas didn't reach the room's volume");
        } finally {
            clear(helper.getLevel(), min, max);
        }
        helper.succeed();
    }

    private static void conserves(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(7, 13, 7);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            Chemical carbon = carbonDioxide(helper);
            OctPos floor = new OctPos(min.offset(1, 1, 1), 0);
            OctPos ceiling = new OctPos(max.offset(-2, -2, -2), 7);
            helper.assertTrue(RoomFlowSystem.inject(level, floor, carbon, 30, 520), "injecting didn't reach a cell");
            helper.assertTrue(RoomFlowSystem.heat(level, ceiling, 4.0E5), "heating didn't reach a cell");
            RoomFlowSystem.finishBuilds(level);
            AtmosphereNetwork room = room(helper, floor);
            RoomField field = room.flowField();
            Volume volume = room.getVolume();
            double energy = field.energy();
            for (int tick = 0; tick < 200; tick++) {
                RoomFlowSystem.tick(level);
            }
            helper.assertTrue(room.flowField() == field, "the room fell asleep or rebuilt during the run");
            for (Chemical chemical : volume.getChemicalComponentsList().keySet()) {
                double kept = volume.getChemicalAmount(chemical, Volume.State.GAS);
                helper.assertTrue(Math.abs(field.totalMoles(chemical) - kept) <= 1.0E-6 * Math.max(1, kept), chemical.getName() + " went from " + kept + " to " + field.totalMoles(chemical) + " moles");
            }
            helper.assertTrue(Math.abs(field.energy() - energy) <= 1.0E-6 * energy, "the gas's heat went from " + energy + " to " + field.energy() + " J");
            int ticks = 0;
            while (room.flowField() != null && ticks < 8000) {
                RoomFlowSystem.tick(level);
                ticks++;
            }
            helper.assertTrue(room.flowField() == null && RoomFlowSystem.awakeCount(level) == 0, "the room was still awake after " + ticks + " more ticks, moving at " + field.maxSpeed() + " m/s");
            helper.assertTrue(Math.abs(volume.getChemicalAmount(carbon, Volume.State.GAS) - field.totalMoles(carbon)) <= 1.0E-6 * field.totalMoles(carbon), "the room's volume lost carbon dioxide on sleep");
        });
    }

    private static void barrier(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(5, 39, 3);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctLevel octLevel = OctLevel.get(level);
            BlockState plain = EmpiricTestBlocks.PLAIN_OCT.get().defaultBlockState();
            for (int y = 4; y < 39; y++) {
                for (int z = 1; z <= 2; z++) {
                    BlockPos wall = min.offset(2, y, z);
                    for (int octant = 1; octant < 8; octant += 2) {
                        octLevel.setOctState(wall, octant, plain);
                    }
                }
            }
            OctPos left = new OctPos(min.offset(2, 37, 1), 0);
            OctPos right = new OctPos(min.offset(3, 37, 1), 0);
            AtmosphereNetwork room = room(helper, left);
            helper.assertTrue(room == room(helper, right), "the two shafts aren't one room joined under the wall");
            helper.assertTrue(room.getVolume().getChemicalAmount(carbonDioxide(helper), Volume.State.GAS) == 0, "the new room inherited carbon dioxide from an earlier test");
            helper.assertTrue(RoomFlowSystem.inject(level, left, carbonDioxide(helper), 20, 293), "injecting didn't reach a cell");
            RoomFlowSystem.finishBuilds(level);
            RoomField field = room.flowField();
            int leftCell = field.cellAt(left.getLongX(), left.getLongY(), left.getLongZ());
            int rightCell = field.cellAt(right.getLongX(), right.getLongY(), right.getLongZ());
            helper.assertTrue(leftCell >= 0 && rightCell >= 0 && leftCell != rightCell, "the octs either side of the thin wall share a cell");
            helper.assertTrue(Math.floorDiv(left.getLongX(), 4) == Math.floorDiv(right.getLongX(), 4), "the test wall isn't inside one 2 m block of space");
            RoomFlowSystem.tick(level);
            helper.assertTrue(field.moles(rightCell, carbonDioxide(helper)) == 0, "carbon dioxide leaked through the thin wall in one tick: "
                    + field.moles(rightCell, carbonDioxide(helper)) + " mol there after " + field.lastSubsteps() + " substeps");
            helper.assertTrue(field.moles(leftCell, carbonDioxide(helper)) > 0, "the injected cell lost all its carbon dioxide at once");
        });
    }

    private static void stratifies(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(7, 17, 7);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            Chemical hydrogen = ChemicalRegistry.getChemical("empiric:hydrogen");
            Chemical carbon = carbonDioxide(helper);
            OctPos floor = new OctPos(min.offset(3, 1, 3), 0);
            OctPos ceiling = new OctPos(min.offset(3, 16, 3), 7);
            helper.assertTrue(RoomFlowSystem.inject(level, floor, hydrogen, 60, 293), "injecting hydrogen didn't reach a cell");
            helper.assertTrue(RoomFlowSystem.inject(level, ceiling, carbon, 60, 293), "injecting carbon dioxide didn't reach a cell");
            RoomFlowSystem.finishBuilds(level);
            RoomField field = room(helper, floor).flowField();
            double hydrogenBefore = height(field, hydrogen);
            double carbonBefore = height(field, carbon);
            for (int tick = 0; tick < 200; tick++) {
                RoomFlowSystem.tick(level);
            }
            double hydrogenAfter = height(field, hydrogen);
            double carbonAfter = height(field, carbon);
            helper.assertTrue(hydrogenAfter > hydrogenBefore + 2, "hydrogen only rose from " + hydrogenBefore + " m to " + hydrogenAfter + " m");
            helper.assertTrue(carbonAfter < carbonBefore - 2, "carbon dioxide only sank from " + carbonBefore + " m to " + carbonAfter + " m");
        });
    }

    private static void hotGasRises(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(7, 17, 7);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos floor = new OctPos(min.offset(3, 1, 3), 0);
            AtmosphereNetwork room = room(helper, floor);
            double ambient = room.getVolume().getTemperature();
            helper.assertTrue(RoomFlowSystem.heat(level, floor, 5.0E5), "heating didn't reach a cell");
            RoomFlowSystem.finishBuilds(level);
            RoomField field = room.flowField();
            double before = heatHeight(field, ambient);
            for (int tick = 0; tick < 200; tick++) {
                RoomFlowSystem.tick(level);
            }
            double after = heatHeight(field, ambient);
            helper.assertTrue(after > before + 2, "the heat only rose from " + before + " m to " + after + " m");
        });
    }

    private static void reshapeKeepsSpread(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(7, 13, 7);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            Chemical carbon = carbonDioxide(helper);
            OctPos floor = new OctPos(min.offset(1, 1, 1), 0);
            OctPos ceiling = new OctPos(max.offset(-1, -1, -1), 7);
            helper.assertTrue(RoomFlowSystem.inject(level, floor, carbon, 60, 293), "injecting didn't reach a cell");
            RoomFlowSystem.finishBuilds(level);
            AtmosphereNetwork room = room(helper, floor);
            for (int tick = 0; tick < 3; tick++) {
                RoomFlowSystem.tick(level);
            }
            RoomField before = room.flowField();
            double floorBefore = fractionAt(before, floor, carbon);
            level.setBlock(min.offset(4, 6, 4), Blocks.STONE.defaultBlockState(), FLAGS);
            RoomFlowSystem.tick(level);
            RoomFlowSystem.finishBuilds(level);
            AtmosphereNetwork after = room(helper, floor);
            RoomField field = after.flowField();
            helper.assertTrue(field != null && field != before, "the reshaped room didn't rebuild its field while awake");
            double floorAfter = fractionAt(field, floor, carbon);
            double ceilingAfter = fractionAt(field, ceiling, carbon);
            helper.assertTrue(floorAfter > 0.5 * floorBefore, "the floor's carbon dioxide went from " + floorBefore + " to " + floorAfter + " of its gas on reshape");
            helper.assertTrue(floorAfter > 10 * ceilingAfter, "the carbon dioxide spread out on reshape, floor " + floorAfter + " against ceiling " + ceilingAfter);
            double kept = after.getVolume().getChemicalAmount(carbon, Volume.State.GAS);
            helper.assertTrue(Math.abs(field.totalMoles(carbon) - kept) <= 1.0E-6 * kept, "the field holds " + field.totalMoles(carbon) + " mol of carbon dioxide, the room " + kept);
        });
    }

    private static void splitSharesByCells(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(7, 13, 7);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            Chemical carbon = carbonDioxide(helper);
            OctPos floor = new OctPos(min.offset(3, 1, 3), 0);
            OctPos top = new OctPos(max.offset(-3, -1, -3), 7);
            double background = room(helper, floor).getVolume().getChemicalAmount(carbon, Volume.State.GAS);
            helper.assertTrue(RoomFlowSystem.inject(level, floor, carbon, 60, 293), "injecting didn't reach a cell");
            RoomFlowSystem.finishBuilds(level);
            RoomFlowSystem.tick(level);
            for (BlockPos pos : BlockPos.betweenClosed(min.offset(1, 7, 1), max.offset(-1, -6, -1))) {
                level.setBlock(pos, Blocks.STONE.defaultBlockState(), FLAGS);
            }
            RoomFlowSystem.tick(level);
            RoomFlowSystem.finishBuilds(level);
            AtmosphereNetwork lower = room(helper, floor);
            AtmosphereNetwork upper = room(helper, top);
            helper.assertTrue(lower != upper, "the floor didn't split the room");
            double below = lower.getVolume().getChemicalAmount(carbon, Volume.State.GAS);
            double above = upper.getVolume().getChemicalAmount(carbon, Volume.State.GAS);
            helper.assertTrue(above < background + 3, "the upper room got " + above + " mol of carbon dioxide, a size split would give it about 30");
            helper.assertTrue(below > background * 0.5 + 57, "the lower room kept only " + below + " mol of carbon dioxide");
            helper.assertTrue(lower.flowField() != null && upper.flowField() != null, "the split rooms didn't stay awake");
            helper.assertTrue(Math.abs(upper.flowField().totalMoles(carbon) - above) <= 1.0E-6 * Math.max(1, above), "the upper field and volume disagree");
        });
    }

    private static void reactsInHotCell(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(7, 13, 7);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            Chemical hydrogen = ChemicalRegistry.getChemical("empiric:hydrogen");
            Chemical water = ChemicalRegistry.getChemical("empiric:water");
            helper.assertTrue(hydrogen != null && water != null, "the chemistry registry didn't load hydrogen and water");
            OctPos floor = new OctPos(min.offset(3, 1, 3), 0);
            OctPos ceiling = new OctPos(max.offset(-3, -1, -3), 7);
            helper.assertTrue(RoomFlowSystem.inject(level, ceiling, hydrogen, 10, 293), "injecting didn't reach a cell");
            AtmosphereNetwork room = room(helper, floor);
            Volume volume = room.getVolume();
            for (int tick = 0; tick < 10; tick++) {
                RoomFlowSystem.tick(level);
            }
            double waterBefore = volume.getChemicalAmount(water, Volume.State.GAS) + volume.getChemicalAmount(water, Volume.State.LIQUID);
            helper.assertTrue(RoomFlowSystem.heat(level, ceiling, 6.0E6), "heating didn't reach a cell");
            RoomField field = room.flowField();
            int hot = field.cellAt(ceiling.getLongX(), ceiling.getLongY(), ceiling.getLongZ());
            helper.assertTrue(field.temperature(hot) > 820 && volume.getTemperature() < 400, "the test didn't make one hot cell in a cool room: cell "
                    + field.temperature(hot) + " K, room " + volume.getTemperature() + " K");
            for (int tick = 0; tick < 10; tick++) {
                RoomFlowSystem.tick(level);
                RoomFlowSystem.heat(level, ceiling, 3.0E6);
            }
            double made = volume.getChemicalAmount(water, Volume.State.GAS) + volume.getChemicalAmount(water, Volume.State.LIQUID) - waterBefore;
            helper.assertTrue(made > 1.0E-3, "the hot cell made no water, " + made + " mol");
            helper.assertTrue(room.flowField() == field, "the room rebuilt or slept while reacting");
            int far = field.cellAt(floor.getLongX(), floor.getLongY(), floor.getLongZ());
            helper.assertTrue(field.moles(hot, water) > 10 * field.moles(far, water), "the water isn't where the reaction ran: hot cell "
                    + field.moles(hot, water) + " mol, floor " + field.moles(far, water) + " mol");
            for (Chemical chemical : List.of(hydrogen, water)) {
                double kept = volume.getChemicalAmount(chemical, Volume.State.GAS);
                helper.assertTrue(Math.abs(field.totalMoles(chemical) - kept) <= 1.0E-6 * Math.max(1, kept), chemical.getName() + ": the field holds " + field.totalMoles(chemical) + " mol, the room " + kept);
            }
        });
    }

    private static void hotWallWakesRoom(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(7, 13, 7);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            helper.assertTrue(AtmosphereThermalSystem.isActive(), "the temperature and atmosphere systems should be on");
            OctPos floor = new OctPos(min.offset(3, 1, 3), 0);
            OctPos ceiling = new OctPos(max.offset(-3, -1, -3), 7);
            AtmosphereNetwork room = room(helper, floor);
            for (BlockPos pos : BlockPos.betweenClosed(min.offset(1, 0, 1), max.offset(-1, 0, -1).atY(min.getY()))) {
                TemperatureSystem.setKelvin(level, pos, 1500);
            }
            AtmosphereThermalSystem.exchange(room);
            helper.assertTrue(room.flowField() == null && room.pendingFlow() == null, "a hot floor woke the room without wall heating subscribed");
            EmpiricCore.modules().subscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.WALL_HEATING);
            try {
                for (BlockPos pos : BlockPos.betweenClosed(min.offset(1, 0, 1), max.offset(-1, 0, -1).atY(min.getY()))) {
                    TemperatureSystem.setKelvin(level, pos, room.getVolume().getTemperature() + 5);
                }
                AtmosphereThermalSystem.exchange(room);
                helper.assertTrue(room.flowField() == null && room.pendingFlow() == null, "a floor 5 K warmer than the air woke the room");
                for (BlockPos pos : BlockPos.betweenClosed(min.offset(1, 0, 1), max.offset(-1, 0, -1).atY(min.getY()))) {
                    TemperatureSystem.setKelvin(level, pos, 1500);
                }
                AtmosphereThermalSystem.exchange(room);
                hotWallWoke(helper, level, room, floor, ceiling);
            } finally {
                EmpiricCore.modules().unsubscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.WALL_HEATING);
            }
        });
    }

    private static void hotWallWoke(GameTestHelper helper, ServerLevel level, AtmosphereNetwork room, OctPos floor, OctPos ceiling) {
        helper.assertTrue(room.flowField() == null && room.pendingFlow() != null, "the woken room's field wasn't left to build on a worker");
        RoomFlowSystem.finishBuilds(level);
        RoomField field = room.flowField();
        helper.assertTrue(field != null, "a 1500 K floor didn't wake the room");
        double low = field.temperature(field.cellAt(floor.getLongX(), floor.getLongY(), floor.getLongZ()));
        double high = field.temperature(field.cellAt(ceiling.getLongX(), ceiling.getLongY(), ceiling.getLongZ()));
        helper.assertTrue(low > high + 1, "the floor's heat didn't stay by the floor: floor air " + low + " K, ceiling air " + high + " K");
        double kept = room.getVolume().getTemperature();
        RoomFlowSystem.tick(level);
        helper.assertTrue(Math.abs(room.getVolume().getTemperature() - kept) < 1.0E-9, "the volume's temperature moved on the next tick, the field and volume disagree");
    }

    private static void floorHeaterPlume(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(13, 13, 13);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            EmpiricCore.modules().subscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.WALL_HEATING);
            try {
                OctPos centre = new OctPos(min.offset(6, 11, 6), 7);
                OctPos corner = new OctPos(min.offset(1, 1, 1), 0);
                AtmosphereNetwork room = room(helper, corner);
                double ambient = room.getVolume().getTemperature();
                for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
                    if (!level.getBlockState(pos).isAir()) {
                        TemperatureSystem.setKelvin(level, pos, ambient);
                    }
                }
                Iterable<BlockPos> heater = BlockPos.betweenClosed(min.offset(6, 0, 6), min.offset(7, 0, 7));
                double centreRise = 0;
                int seconds = 0;
                double cornerRise = 0;
                for (int second = 0; second < 60; second++) {
                    for (BlockPos pos : heater) {
                        TemperatureSystem.setKelvin(level, pos, 1500);
                    }
                    AtmosphereThermalSystem.exchange(room);
                    RoomFlowSystem.finishBuilds(level);
                    for (int tick = 0; tick < 20; tick++) {
                        RoomFlowSystem.tick(level);
                    }
                    RoomField field = room.flowField();
                    helper.assertTrue(field != null, "the floor heater didn't keep the room awake");
                    centreRise = field.temperature(field.cellAt(centre.getLongX(), centre.getLongY(), centre.getLongZ())) - ambient;
                    cornerRise = field.temperature(field.cellAt(corner.getLongX(), corner.getLongY(), corner.getLongZ())) - ambient;
                    seconds = second + 1;
                    if (centreRise > 0.5) {
                        break;
                    }
                }
                RoomField field = room.flowField();
                StringBuilder column = new StringBuilder();
                for (int y = 1; y <= 12; y++) {
                    OctPos at = new OctPos(min.offset(6, y, 6), 7);
                    int cell = field.cellAt(at.getLongX(), at.getLongY(), at.getLongZ());
                    column.append(String.format(" %.2f", field.temperature(cell) - ambient));
                }
                helper.assertTrue(centreRise > 0.5 && centreRise > 3 * cornerRise, "the ceiling centre didn't warm before the floor corners: ceiling +"
                        + centreRise + " K, corner +" + cornerRise + " K after " + seconds + " s, column" + column + ", volume +" + (room.getVolume().getTemperature() - ambient));
            } finally {
                EmpiricCore.modules().unsubscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.WALL_HEATING);
            }
        });
    }

    private static void debugVelocity(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(7, 17, 7);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos floor = new OctPos(min.offset(3, 1, 3), 0);
            helper.assertTrue(RoomFlowSystem.heat(level, floor, 5.0E5), "heating didn't reach a cell");
            RoomFlowSystem.finishBuilds(level);
            RoomField field = room(helper, floor).flowField();
            for (int tick = 0; tick < 40; tick++) {
                RoomFlowSystem.tick(level);
            }
            int cell = field.cellAt(floor.getLongX(), floor.getLongY() + 4, floor.getLongZ());
            double[] velocities = field.velocities();
            helper.assertTrue(velocities[cell * 3 + 1] > 0.05, "the gas above the heated cell isn't rising: " + velocities[cell * 3 + 1] + " m/s");
            FlowOverlayS2CPacket.Cell sent = new FlowOverlayS2CPacket.Cell(-8, 12, 40, 0x8000000000000001L, 200, -127, 64, 3);
            FlowOverlayS2CPacket packet = new FlowOverlayS2CPacket(true, FlowOverlayS2CPacket.VELOCITY, List.of(sent));
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            FlowOverlayS2CPacket.CODEC.encode(buffer, packet);
            FlowOverlayS2CPacket read = FlowOverlayS2CPacket.CODEC.decode(buffer);
            helper.assertTrue(read.cells().size() == 1 && read.cells().getFirst().equals(sent) && read.mode() == FlowOverlayS2CPacket.VELOCITY,
                    "the velocity view packet didn't survive a round trip: " + read.cells());
        });
    }

    private static double fractionAt(RoomField field, OctPos pos, Chemical chemical) {
        int cell = field.cellAt(pos.getLongX(), pos.getLongY(), pos.getLongZ());
        return cell < 0 ? 0 : field.fraction(cell, chemical);
    }

    static void flowing(GameTestHelper helper, BlockPos min, BlockPos max, Runnable body) {
        EmpiricCore.modules().subscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.FLOW);
        try {
            shell(helper.getLevel(), min, max);
            body.run();
        } finally {
            EmpiricCore.modules().unsubscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.FLOW);
            OutdoorWakeSystem.clear();
            clear(helper.getLevel(), min, max);
        }
        helper.assertTrue(RoomFlowSystem.awakeCount(helper.getLevel()) == 0, "rooms stayed awake after flow was unsubscribed");
        helper.succeed();
    }

    private static void buildsNextTick(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(7, 9, 7);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            Chemical carbon = carbonDioxide(helper);
            OctPos floor = new OctPos(min.offset(1, 1, 1), 0);
            OctPos ceiling = new OctPos(max.offset(-2, -2, -2), 7);
            AtmosphereNetwork room = room(helper, floor);
            helper.assertTrue(RoomFlowSystem.inject(level, floor, carbon, 30, 293), "injecting into a room being woken didn't wait for a cell");
            helper.assertTrue(room.flowField() == null && room.pendingFlow() != null, "waking built the field on the main thread at once");
            serverTick(level);
            helper.assertTrue(room.flowField() == null && room.pendingFlow() != null && room.pendingFlow().isBuilt(), "the late phase didn't build the woken room's field");
            helper.assertTrue(RoomFlowSystem.lastTick().built() >= 1, "the tick's counts missed the build");
            serverTick(level);
            RoomField field = room.flowField();
            helper.assertTrue(field != null && room.pendingFlow() == null, "the built field wasn't handed over the next tick");
            helper.assertTrue(field.lastSubsteps() > 0 && RoomFlowSystem.lastTick().rooms() >= 1, "the late phase didn't step the handed over field");
            int near = field.cellAt(floor.getLongX(), floor.getLongY(), floor.getLongZ());
            int far = field.cellAt(ceiling.getLongX(), ceiling.getLongY(), ceiling.getLongZ());
            helper.assertTrue(field.moles(near, carbon) > 10 * field.moles(far, carbon), "the gas injected while the field was built didn't start in its cell: "
                    + field.moles(near, carbon) + " mol there, " + field.moles(far, carbon) + " mol at the ceiling");
            double kept = room.getVolume().getChemicalAmount(carbon, Volume.State.GAS);
            helper.assertTrue(Math.abs(field.totalMoles(carbon) - kept) <= 1.0E-6 * kept, "the field holds " + field.totalMoles(carbon) + " mol of carbon dioxide, the room " + kept);
        });
    }

    /**
     * The flow half of a server tick, readying on the main thread and then the late phase where rooms step and build.
     */
    private static void serverTick(ServerLevel level) {
        RoomFlowSystem.prepare(level);
        EmpiricCore.engine().systems().run(Side.SERVER, SystemPhase.LATE, RoomFlowSystem.DT);
        RoomFlowSystem.endTick();
    }

    static AtmosphereNetwork room(GameTestHelper helper, OctPos pos) {
        AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(helper.getLevel()).getNetwork(pos);
        helper.assertTrue(room != null && !room.isWorldAtmosphere(), "the test shell didn't seal a room at " + pos);
        return room;
    }

    private static Chemical carbonDioxide(GameTestHelper helper) {
        Chemical chemical = ChemicalRegistry.getChemical("empiric:carbon_dioxide");
        helper.assertTrue(chemical != null, "the chemistry registry didn't load carbon dioxide");
        return chemical;
    }

    private static double height(RoomField field, Chemical chemical) {
        double weighted = 0;
        double total = 0;
        for (int cell = 0; cell < field.cellCount(); cell++) {
            double moles = field.moles(cell, chemical);
            weighted += moles * field.gas().height(cell);
            total += moles;
        }
        return weighted / total;
    }

    private static void blastCalms(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(11, 6, 11);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos pos = new OctPos(min.offset(3, 1, 3), 0);
            AtmosphereNetwork room = room(helper, pos);
            Chemical oxygen = ChemicalRegistry.getChemical("empiric:oxygen");
            helper.assertTrue(oxygen != null, "the chemistry registry didn't load oxygen");
            helper.assertTrue(RoomFlowSystem.inject(level, pos, oxygen, 1000, 400), "injecting didn't reach a cell");
            RoomFlowSystem.finishBuilds(level);
            RoomField field = room.flowField();
            for (int tick = 0; tick < 100; tick++) {
                RoomFlowSystem.tick(level);
            }
            double spread = 0;
            double low = Double.MAX_VALUE;
            for (int cell = 0; cell < field.cellCount(); cell++) {
                low = Math.min(low, field.pressure(cell));
                spread = Math.max(spread, field.pressure(cell));
            }
            helper.assertTrue(spread - low < 100, "the blast's pressure hadn't evened out after 5 s, it spans " + (spread - low) + " Pa");
            helper.assertTrue(field.maxSpeed() < 2.5, "the air still swirls at " + field.maxSpeed() + " m/s 5 s after the blast");
        });
    }

    private static double heatHeight(RoomField field, double ambient) {
        double weighted = 0;
        double total = 0;
        for (int cell = 0; cell < field.cellCount(); cell++) {
            double extra = field.gas().heatCapacity(cell) * (field.temperature(cell) - ambient);
            weighted += extra * field.gas().height(cell);
            total += extra;
        }
        return weighted / total;
    }

    static BlockPos base(GameTestHelper helper) {
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        return new BlockPos(((origin.getX() >> 4) + 2) << 4, ((origin.getY() >> 4) + 2) << 4, ((origin.getZ() >> 4) + 2) << 4);
    }

    static void shell(ServerLevel level, BlockPos min, BlockPos max) {
        BlockState stone = Blocks.STONE.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            boolean side = pos.getX() == min.getX() || pos.getX() == max.getX() || pos.getY() == min.getY() || pos.getY() == max.getY() || pos.getZ() == min.getZ() || pos.getZ() == max.getZ();
            level.setBlock(pos, side ? stone : air, FLAGS);
        }
    }

    static void clear(ServerLevel level, BlockPos min, BlockPos max) {
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
        }
        AtmosphereSystem.ATMOSPHERE.get(level).flush();
    }
}
