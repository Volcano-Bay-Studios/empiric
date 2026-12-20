package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import xyz.volcanobay.empiric.api.atmosphere.flow.AtmosphereVoxels;
import xyz.volcanobay.empiric.api.atmosphere.flow.PassabilitySection;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.FlowSystem;
import xyz.volcanobay.empiric.system.PassabilitySystem;
import xyz.volcanobay.empiric.system.SealingSystem;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

final class SealingGameTests {

    private SealingGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("sealing_permeability", SealingGameTests::permeability),
                test.apply("sealing_passability_masks", SealingGameTests::passabilityMasks),
                test.apply("sealing_unsubscribed_grate_splits", SealingGameTests::unsubscribedGrateSplits),
                test.apply("sealing_grate_joins", SealingGameTests::grateJoins),
                test.apply("sealing_trapdoor", SealingGameTests::trapdoor));
    }

    private static void subscribed(GameTestHelper helper, Runnable body, ModuleType<?, ?>... types) {
        for (ModuleType<?, ?> type : types) {
            EmpiricCore.modules().subscribe(EmpiricTestModules.SUBSCRIBER, type);
        }
        try {
            body.run();
        } finally {
            for (ModuleType<?, ?> type : types) {
                EmpiricCore.modules().unsubscribe(EmpiricTestModules.SUBSCRIBER, type);
            }
        }
        helper.succeed();
    }

    private static BlockState trapdoor(boolean open) {
        return Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.OPEN, open);
    }

    private static void permeability(GameTestHelper helper) {
        helper.assertTrue(SealingSystem.permeability(Blocks.STONE.defaultBlockState()) == 0, "stone isn't airtight");
        helper.assertTrue(SealingSystem.permeability(Blocks.IRON_BARS.defaultBlockState()) == 0.6, "iron bars should be 0.6");
        helper.assertTrue(SealingSystem.permeability(trapdoor(false)) == 0.02, "a closed trapdoor should be 0.02");
        helper.assertTrue(SealingSystem.permeability(trapdoor(true)) == 1.0, "an open trapdoor should be 1");
        helper.assertTrue(SealingSystem.permeability(Blocks.IRON_TRAPDOOR.defaultBlockState()) == 0, "a closed iron trapdoor isn't airtight");
        helper.assertFalse(FlowSystem.SEALING.isEnabled(), "sealing is subscribed by default");
        helper.assertTrue(AtmosphereVoxels.classify(Blocks.IRON_BARS.defaultBlockState()) == AtmosphereVoxels.SOLID, "unsubscribed sealing changed how iron bars classify");
        helper.assertTrue(AtmosphereVoxels.classify(Blocks.SHORT_GRASS.defaultBlockState()) == AtmosphereVoxels.OPEN, "grass stops gas");
        helper.assertTrue(AtmosphereVoxels.classify(Blocks.TORCH.defaultBlockState()) == AtmosphereVoxels.OPEN, "a torch stops gas");
        helper.assertTrue(AtmosphereVoxels.classify(Blocks.WATER.defaultBlockState()) == AtmosphereVoxels.SOLID, "gas flows through water");
        helper.assertTrue(AtmosphereVoxels.classify(Blocks.SEAGRASS.defaultBlockState()) == AtmosphereVoxels.SOLID, "gas flows through underwater seagrass");
        subscribed(helper, () -> {
            helper.assertTrue(AtmosphereVoxels.classify(Blocks.SHORT_GRASS.defaultBlockState()) == AtmosphereVoxels.OPEN, "grass with no sealing entry stops gas");
            helper.assertTrue(AtmosphereVoxels.classify(Blocks.IRON_BARS.defaultBlockState()) == AtmosphereVoxels.POROUS, "iron bars aren't porous");
            helper.assertTrue(AtmosphereVoxels.classify(trapdoor(false)) == AtmosphereVoxels.SEEP, "a closed trapdoor isn't semi-sealed");
            helper.assertTrue(AtmosphereVoxels.classify(trapdoor(true)) == AtmosphereVoxels.POROUS, "an open trapdoor isn't open");
            helper.assertTrue(AtmosphereVoxels.classify(Blocks.STONE.defaultBlockState()) == AtmosphereVoxels.SOLID, "stone isn't solid");
            helper.assertTrue(AtmosphereVoxels.classify(Blocks.AIR.defaultBlockState()) == AtmosphereVoxels.OPEN, "air isn't open");
        }, FlowSystem.SEALING);
    }

    private static AtmosphereNetwork[] rooms(GameTestHelper helper, BlockState connector) {
        ServerLevel level = helper.getLevel();
        BlockPos min = helper.absolutePos(new BlockPos(0, 1, 1));
        BlockPos max = helper.absolutePos(new BlockPos(4, 3, 3));
        BlockPos left = helper.absolutePos(new BlockPos(1, 2, 2));
        BlockPos middle = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos right = helper.absolutePos(new BlockPos(3, 2, 2));
        clear(helper);
        AtmosphereNetwork outdoors = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(new OctPos(left, 0));
        helper.assertTrue(outdoors != null && outdoors.isWorldAtmosphere(), "the air of the test area isn't outdoors before the walls go up");
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (pos.getY() != left.getY() || pos.getZ() != left.getZ() || pos.getX() < left.getX() || pos.getX() > right.getX()) {
                level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
            }
        }
        level.setBlock(middle, connector, 2);
        AtmosphereNetwork first = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(new OctPos(left, 0));
        AtmosphereNetwork second = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(new OctPos(right, 0));
        helper.assertTrue(first != null && second != null && !first.isWorldAtmosphere() && !second.isWorldAtmosphere(), "the test rooms didn't form around " + connector + ": "
                + (first == null ? "null" : first.id()) + " and " + (second == null ? "null" : second.id()));
        return new AtmosphereNetwork[]{first, second};
    }

    private static void clear(GameTestHelper helper) {
        BlockPos min = helper.absolutePos(new BlockPos(0, 1, 1));
        BlockPos max = helper.absolutePos(new BlockPos(4, 3, 3));
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            helper.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        }
    }

    private static void unsubscribedGrateSplits(GameTestHelper helper) {
        try {
            AtmosphereNetwork[] rooms = rooms(helper, Blocks.IRON_BARS.defaultBlockState());
            helper.assertTrue(rooms[0].id() != rooms[1].id(), "iron bars joined two rooms while sealing is off");
        } finally {
            clear(helper);
        }
        helper.succeed();
    }

    private static void grateJoins(GameTestHelper helper) {
        subscribed(helper, () -> {
            try {
                AtmosphereNetwork[] rooms = rooms(helper, Blocks.IRON_BARS.defaultBlockState());
                helper.assertTrue(rooms[0].id() == rooms[1].id(), "iron bars didn't join the two rooms");
                double expected = (16 + 8 * 0.6) / 8;
                double volume = rooms[0].getVolume().getVolumeLiters() / 1000;
                helper.assertTrue(Math.abs(volume - expected) < 1e-6, "the room should hold " + expected + " m3 of gas, holds " + volume);
            } finally {
                clear(helper);
            }
        }, FlowSystem.SEALING);
    }

    private static void trapdoor(GameTestHelper helper) {
        subscribed(helper, () -> {
            try {
                AtmosphereNetwork[] closed = rooms(helper, trapdoor(false));
                helper.assertTrue(closed[0].id() != closed[1].id(), "a closed trapdoor joined two rooms");
                AtmosphereNetwork[] open = rooms(helper, trapdoor(true));
                helper.assertTrue(open[0].id() == open[1].id(), "an open trapdoor didn't join two rooms");
            } finally {
                clear(helper);
            }
        }, FlowSystem.SEALING);
    }

    private static void passabilityMasks(GameTestHelper helper) {
        subscribed(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos grate = helper.absolutePos(new BlockPos(1, 2, 1));
            BlockPos plank = helper.absolutePos(new BlockPos(2, 2, 1));
            try {
                level.setBlock(grate, Blocks.IRON_BARS.defaultBlockState(), 2);
                level.setBlock(plank, Blocks.OAK_PLANKS.defaultBlockState(), 2);
                PassabilitySection section = PassabilitySystem.section(level, grate.getX() >> 4, level.getSectionIndex(grate.getY()), grate.getZ() >> 4);
                int gx = (grate.getX() & 15) * 2;
                int gy = (grate.getY() & 15) * 2;
                int gz = (grate.getZ() & 15) * 2;
                helper.assertTrue(section.isOpen(gx, gy, gz) && section.isPorous(gx, gy, gz), "the grate isn't open and porous");
                PassabilitySection plankSection = PassabilitySystem.section(level, plank.getX() >> 4, level.getSectionIndex(plank.getY()), plank.getZ() >> 4);
                int px = (plank.getX() & 15) * 2;
                helper.assertTrue(!plankSection.isOpen(px, gy, (plank.getZ() & 15) * 2) && plankSection.isSeep(px, gy, (plank.getZ() & 15) * 2), "the planks aren't semi-sealed");
            } finally {
                level.setBlock(grate, Blocks.AIR.defaultBlockState(), 2);
                level.setBlock(plank, Blocks.AIR.defaultBlockState(), 2);
            }
        }, FlowSystem.PASSABILITY, FlowSystem.SEALING);
    }
}
