package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.RoomField;
import xyz.volcanobay.empiric.api.atmosphere.flow.SealingBlockData;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.system.*;

import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Gas seeps through plank walls but not through an iron lining, filters keep gases back, and glass breaks above its
 * pressure limit.
 */
final class SeepageGameTests {

    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final double R = 8.314462618;

    private SeepageGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("seepage_plank_room_leaks", SeepageGameTests::plankLeaks),
                test.apply("seepage_iron_lined_holds", SeepageGameTests::ironHolds),
                test.apply("seepage_off_by_default", SeepageGameTests::offByDefault),
                test.apply("seepage_filter", SeepageGameTests::filter),
                test.apply("seepage_awake_room_per_cell", SeepageGameTests::perCell),
                test.apply("blowout_glass_breaks", helper -> glass(helper, 60, true)),
                test.apply("blowout_glass_holds", helper -> glass(helper, 40, false)));
    }

    private static void plankLeaks(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        with(helper, min, max, List.of(FlowSystem.SEEPAGE), () -> {
            ServerLevel level = helper.getLevel();
            shell(level, min, max, Blocks.OAK_PLANKS.defaultBlockState());
            AtmosphereNetwork room = pressurize(helper, min, 10);
            double ambient = ambient(level);
            double before = room.getVolume().getGasPressure() - ambient;
            for (int second = 0; second < 30; second++) {
                SeepageSystem.step(level, 1);
            }
            double after = room.getVolume().getGasPressure() - ambient;
            helper.assertTrue(after < 0.85 * before && after > 0.1 * before, String.format(Locale.ROOT, "a plank room went from %.0f to %.0f Pa over open air in 30 s, leaks: %s", before, after, describe(room)));
            helper.assertTrue(room.flowField() == null && room.pendingFlow() == null && RoomFlowSystem.awakeCount(level) == 0, "seepage woke the room");
        });
    }

    private static void ironHolds(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(9, 9, 9);
        with(helper, min, max, List.of(FlowSystem.SEEPAGE), () -> {
            ServerLevel level = helper.getLevel();
            shell(level, min, max, Blocks.IRON_BLOCK.defaultBlockState());
            shell(level, min.offset(1, 1, 1), max.offset(-1, -1, -1), Blocks.OAK_PLANKS.defaultBlockState());
            AtmosphereNetwork room = pressurize(helper, min.offset(1, 1, 1), 10);
            double before = room.getVolume().getGasPressure();
            for (int second = 0; second < 30; second++) {
                SeepageSystem.step(level, 1);
            }
            double after = room.getVolume().getGasPressure();
            helper.assertTrue(Math.abs(after - before) < 1.0E-6 * before, "an iron-lined plank room went from " + before + " to " + after + " Pa, leaks: " + describe(room));
        });
    }

    private static void offByDefault(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        with(helper, min, max, List.of(FlowSystem.SEALING), () -> {
            ServerLevel level = helper.getLevel();
            helper.assertTrue(!FlowSystem.SEEPAGE.isEnabled() && !FlowSystem.BLOWOUTS.isEnabled(), "seepage or blowouts are on without anyone subscribing them");
            shell(level, min, max, Blocks.OAK_PLANKS.defaultBlockState());
            AtmosphereNetwork room = pressurize(helper, min, 10);
            double before = room.getVolume().getGasPressure();
            for (int second = 0; second < 30; second++) {
                SeepageSystem.step(level, 1);
            }
            helper.assertTrue(room.getVolume().getGasPressure() == before, "a plank room leaked with seepage off");
        });
    }

    private static void filter(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        SealingBlockData planks = SealingSystem.DATA.get(Blocks.OAK_PLANKS.defaultBlockState());
        ResourceLocation carbonId = ResourceLocation.parse("empiric:carbon_dioxide");
        planks.blockedChemicals.add(carbonId);
        SeepageSystem.changed();
        try {
            with(helper, min, max, List.of(FlowSystem.SEEPAGE), () -> {
                ServerLevel level = helper.getLevel();
                shell(level, min, max, Blocks.OAK_PLANKS.defaultBlockState());
                AtmosphereNetwork room = pressurize(helper, min, 10);
                Chemical carbon = chemical(helper, "empiric:carbon_dioxide");
                Chemical nitrogen = chemical(helper, "empiric:nitrogen");
                room.getVolume().addChemical(carbon, 200, Volume.State.GAS);
                room.markDirty();
                double carbonBefore = room.getVolume().getChemicalAmount(carbon, Volume.State.GAS);
                double nitrogenBefore = room.getVolume().getChemicalAmount(nitrogen, Volume.State.GAS);
                for (int second = 0; second < 30; second++) {
                    SeepageSystem.step(level, 1);
                }
                double carbonAfter = room.getVolume().getChemicalAmount(carbon, Volume.State.GAS);
                double nitrogenAfter = room.getVolume().getChemicalAmount(nitrogen, Volume.State.GAS);
                helper.assertTrue(nitrogenAfter < nitrogenBefore - 1, "nitrogen didn't pass the filter: " + nitrogenBefore + " to " + nitrogenAfter + " mol");
                helper.assertTrue(Math.abs(carbonAfter - carbonBefore) < 1.0E-9 * carbonBefore, "carbon dioxide passed a filter that keeps it back: " + carbonBefore + " to " + carbonAfter + " mol");
            });
        } finally {
            planks.blockedChemicals.remove(carbonId);
            SeepageSystem.changed();
        }
    }

    private static void perCell(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        with(helper, min, max, List.of(FlowSystem.SEEPAGE, FlowSystem.FLOW), () -> {
            ServerLevel level = helper.getLevel();
            shell(level, min, max, Blocks.OAK_PLANKS.defaultBlockState());
            AtmosphereNetwork room = pressurize(helper, min, 10);
            RoomFlowSystem.wake(room);
            RoomFlowSystem.finishBuilds(level);
            RoomField field = room.flowField();
            helper.assertTrue(field != null, "the room didn't wake");
            OctPos wall = new OctPos(min.offset(1, 3, 3), 0);
            OctPos centre = new OctPos(min.offset(3, 3, 3), 0);
            int wallCell = field.cellAt(wall.getLongX(), wall.getLongY(), wall.getLongZ());
            int centreCell = field.cellAt(centre.getLongX(), centre.getLongY(), centre.getLongZ());
            double wallBefore = field.gas().moles(wallCell);
            double centreBefore = field.gas().moles(centreCell);
            for (int second = 0; second < 5; second++) {
                SeepageSystem.step(level, 1);
            }
            double wallLost = wallBefore - field.gas().moles(wallCell);
            double centreLost = centreBefore - field.gas().moles(centreCell);
            helper.assertTrue(wallLost > 0 && Math.abs(centreLost) < 1.0E-9 * centreBefore, "seepage took " + wallLost + " mol from the cell by the wall and " + centreLost + " from the centre");
            double held = 0;
            for (int cell = 0; cell < field.cellCount(); cell++) {
                held += field.gas().moles(cell);
            }
            double kept = room.getVolume().getStateTotal(Volume.State.GAS);
            helper.assertTrue(Math.abs(held - kept) < 1.0E-6 * kept, "the field holds " + held + " mol, the room's volume " + kept);
        });
    }

    private static void glass(GameTestHelper helper, double kpa, boolean breaks) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        with(helper, min, max, List.of(FlowSystem.BLOWOUTS), () -> {
            ServerLevel level = helper.getLevel();
            shell(level, min, max, Blocks.STONE.defaultBlockState());
            BlockPos window = min.offset(3, 7, 3);
            level.setBlock(window, Blocks.GLASS.defaultBlockState(), FLAGS);
            AtmosphereNetwork room = pressurize(helper, min, kpa);
            double difference = room.getVolume().getGasPressure() - ambient(level);
            SeepageSystem.step(level, 1, BoundingBox.fromCorners(min, max));
            boolean broken = level.getBlockState(window).isAir();
            helper.assertTrue(broken == breaks, String.format(Locale.ROOT, "glass rated %.0f kPa %s at %.0f kPa over open air, sealing %s",
                    SealingSystem.DATA.get(Blocks.GLASS.defaultBlockState()).maxPressureDiffKpa, broken ? "broke" : "held", difference / 1000, FlowSystem.SEALING.isEnabled()));
            if (breaks) {
                AtmosphereSystem.ATMOSPHERE.get(level).flush();
                AtmosphereNetwork open = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(new OctPos(min.offset(3, 2, 3), 0));
                helper.assertTrue(open != null && open.isWorldAtmosphere(), "the room didn't open to the sky after its window broke");
            }
        });
    }

    private static void with(GameTestHelper helper, BlockPos min, BlockPos max, List<ModuleType<?, ?>> types, Runnable body) {
        for (ModuleType<?, ?> type : types) {
            EmpiricCore.modules().subscribe(EmpiricTestModules.SUBSCRIBER, type);
        }
        try {
            body.run();
        } finally {
            for (ModuleType<?, ?> type : types) {
                EmpiricCore.modules().unsubscribe(EmpiricTestModules.SUBSCRIBER, type);
            }
            OutdoorWakeSystem.clear();
            FlowGameTests.clear(helper.getLevel(), min, max);
        }
        helper.succeed();
    }

    private static void shell(ServerLevel level, BlockPos min, BlockPos max, BlockState wall) {
        BlockState air = Blocks.AIR.defaultBlockState();
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            boolean side = pos.getX() == min.getX() || pos.getX() == max.getX() || pos.getY() == min.getY() || pos.getY() == max.getY() || pos.getZ() == min.getZ() || pos.getZ() == max.getZ();
            if (side || level.getBlockState(pos).isAir()) {
                level.setBlock(pos, side ? wall : air, FLAGS);
            }
        }
        AtmosphereSystem.ATMOSPHERE.get(level).flush();
    }

    /**
     * The room inside a shell whose corner is {@code min}, raised {@code kpa} over open air with nitrogen.
     */
    private static AtmosphereNetwork pressurize(GameTestHelper helper, BlockPos min, double kpa) {
        AtmosphereNetwork room = FlowGameTests.room(helper, new OctPos(min.offset(3, 2, 3), 0));
        Volume volume = room.getVolume();
        double kelvin = volume.getTemperature();
        double moles = kpa * 1000 * volume.getGasSpace() / (R * kelvin);
        volume.addChemical(chemical(helper, "empiric:nitrogen"), moles, Volume.State.GAS);
        room.markDirty();
        return room;
    }

    private static double ambient(ServerLevel level) {
        return AtmosphereSystem.levelAtmosphere(level).pressure * 1000;
    }

    private static Chemical chemical(GameTestHelper helper, String id) {
        Chemical chemical = ChemicalRegistry.getChemical(id);
        helper.assertTrue(chemical != null, "the chemistry registry didn't load " + id);
        return chemical;
    }

    private static String describe(AtmosphereNetwork room) {
        StringBuilder text = new StringBuilder();
        for (SeepageSystem.Pair pair : SeepageSystem.pairs(room)) {
            text.append(pair.far().isWorldAtmosphere() ? "open air" : "room " + pair.far().id()).append(" over ").append(pair.paths()).append(" faces at ").append(pair.conductance()).append("; ");
        }
        return text.isEmpty() ? "none" : text.toString();
    }
}
