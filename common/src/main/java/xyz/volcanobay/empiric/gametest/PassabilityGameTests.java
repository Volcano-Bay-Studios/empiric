package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import xyz.volcanobay.empiric.api.atmosphere.flow.PassabilityModule;
import xyz.volcanobay.empiric.api.atmosphere.flow.PassabilitySection;
import xyz.volcanobay.empiric.api.oct.OctLevel;
import xyz.volcanobay.empiric.api.oct.OctUtil;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.spatial.OctreeHit;
import xyz.volcanobay.empiric.core.spatial.OctreeMasks;
import xyz.volcanobay.empiric.system.FlowSystem;
import xyz.volcanobay.empiric.system.PassabilitySystem;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

final class PassabilityGameTests {

    private PassabilityGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("passability_unsubscribed", PassabilityGameTests::unsubscribed),
                test.apply("passability_uniform_sections", PassabilityGameTests::uniformSections),
                test.apply("passability_block_change", PassabilityGameTests::blockChange),
                test.apply("passability_oct_change", PassabilityGameTests::octChange),
                test.apply("passability_raycast", PassabilityGameTests::raycast));
    }

    private static void subscribed(GameTestHelper helper, Runnable body) {
        EmpiricCore.modules().subscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.PASSABILITY);
        try {
            body.run();
        } finally {
            EmpiricCore.modules().unsubscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.PASSABILITY);
        }
        helper.succeed();
    }

    private static PassabilitySection sectionAt(ServerLevel level, BlockPos pos) {
        return PassabilitySystem.section(level, pos.getX() >> 4, level.getSectionIndex(pos.getY()), pos.getZ() >> 4);
    }

    private static boolean octOpen(PassabilitySection section, BlockPos pos, int octant) {
        return section.isOpen((pos.getX() & 15) * 2 + OctUtil.x(octant), (pos.getY() & 15) * 2 + OctUtil.y(octant), (pos.getZ() & 15) * 2 + OctUtil.z(octant));
    }

    private static void unsubscribed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        helper.assertFalse(FlowSystem.PASSABILITY.isEnabled(), "passability is subscribed by default");
        helper.assertTrue(sectionAt(level, pos) == null, "an unsubscribed level built a snapshot");
        LevelChunk chunk = level.getChunkAt(pos);
        helper.assertTrue(FlowSystem.PASSABILITY.get(chunk) == null, "an unsubscribed chunk got a passability module");
        helper.assertFalse(PassabilitySystem.raycast(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 1, 0, 0, 8, new OctreeHit()), "an unsubscribed raycast hit something");
        helper.succeed();
    }

    private static void uniformSections(GameTestHelper helper) {
        subscribed(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos pos = helper.absolutePos(BlockPos.ZERO);
            PassabilitySection sky = PassabilitySystem.section(level, pos.getX() >> 4, level.getSectionsCount() - 1, pos.getZ() >> 4);
            helper.assertTrue(sky != null && sky.isUniformOpen() && sky.memoryBytes() == 0, "the top section isn't uniform open without arrays");
            LevelChunkSection section = new LevelChunkSection(level.registryAccess().registryOrThrow(Registries.BIOME));
            BlockState stone = Blocks.STONE.defaultBlockState();
            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        section.setBlockState(x, y, z, stone, false);
                    }
                }
            }
            PassabilitySection solid = PassabilityModule.build(section, BlockPos.ZERO, null);
            helper.assertTrue(solid.isUniformSolid() && solid.memoryBytes() == 0, "a stone section isn't uniform solid without arrays");
            section.setBlockState(3, 4, 5, Blocks.AIR.defaultBlockState(), false);
            PassabilitySection mixed = PassabilityModule.build(section, BlockPos.ZERO, null);
            helper.assertTrue(!mixed.isUniform() && mixed.openCount() == 8, "one air block should open exactly 8 octs, got " + mixed.openCount());
            helper.assertTrue(mixed.isOpen(6, 8, 10) && mixed.isOpen(7, 9, 11) && !mixed.isOpen(8, 8, 10), "the open octs are in the wrong place");
        });
    }

    private static void blockChange(GameTestHelper helper) {
        subscribed(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            int before = sectionAt(level, pos).openCount();
            level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
            PassabilitySection after = sectionAt(level, pos);
            helper.assertTrue(after.openCount() == before - 8, "placing a block should close 8 octs, closed " + (before - after.openCount()));
            for (int octant = 0; octant < 8; octant++) {
                helper.assertFalse(octOpen(after, pos, octant), "octant " + octant + " of the new block is still open");
            }
            helper.assertTrue(octOpen(after, pos.above(), 0), "the block above should stay open");
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            helper.assertTrue(sectionAt(level, pos).openCount() == before, "removing the block didn't reopen its octs");
        });
    }

    private static void octChange(GameTestHelper helper) {
        subscribed(helper, () -> {
            ServerLevel level = helper.getLevel();
            OctLevel octLevel = OctLevel.get(level);
            BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            int before = sectionAt(level, pos).openCount();
            octLevel.setOctState(pos, 3, EmpiricTestBlocks.PLAIN_OCT.get().defaultBlockState());
            PassabilitySection after = sectionAt(level, pos);
            helper.assertTrue(after.openCount() == before - 1, "one oct should close exactly 1 oct, closed " + (before - after.openCount()));
            helper.assertFalse(octOpen(after, pos, 3), "the placed octant is still open");
            for (int octant = 0; octant < 8; octant++) {
                if (octant != 3) {
                    helper.assertTrue(octOpen(after, pos, octant), "octant " + octant + " closed but holds nothing");
                }
            }
            octLevel.setOctState(pos, 3, Blocks.AIR.defaultBlockState());
            helper.assertTrue(sectionAt(level, pos).openCount() == before, "removing the oct didn't reopen it");
        });
    }

    private static void raycast(GameTestHelper helper) {
        subscribed(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos start = helper.absolutePos(new BlockPos(0, 2, 2));
            BlockPos wall = start.east(3);
            for (BlockPos pos : BlockPos.betweenClosed(helper.absolutePos(new BlockPos(0, 1, 1)), helper.absolutePos(new BlockPos(4, 3, 3)))) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            }
            level.setBlock(wall, Blocks.STONE.defaultBlockState(), 2);
            try {
                OctreeHit hit = new OctreeHit();
                double y = start.getY() + 0.5;
                double z = start.getZ() + 0.5;
                helper.assertTrue(PassabilitySystem.raycast(level, start.getX() + 0.5, y, z, 1, 0, 0, 16, hit), "the ray missed the wall");
                helper.assertTrue(Math.abs(hit.distance - 2.5) < 1e-9, "the hit should be 2.5 blocks away, was " + hit.distance);
                helper.assertTrue(hit.face == OctreeMasks.NX && hit.x == wall.getX() * 2, "the ray hit the wrong face or oct: face " + hit.face + " x " + hit.x);
                double back = wall.getX() + 1.5;
                helper.assertTrue(PassabilitySystem.raycast(level, back, y, z, -1, 0, 0, 16, hit), "the ray from behind missed the wall");
                helper.assertTrue(Math.abs(hit.distance - 0.5) < 1e-9 && hit.face == OctreeMasks.PX && hit.x == wall.getX() * 2 + 1, "the ray from behind hit wrong: " + hit.distance + " face " + hit.face);
                helper.assertFalse(PassabilitySystem.raycast(level, start.getX() + 0.5, y, z, 1, 0, 0, 2, hit), "a short ray reached the wall");
                helper.assertTrue(PassabilitySystem.raycast(level, wall.getX() + 0.5, y, z, 1, 0, 0, 4, hit) && hit.distance == 0 && hit.face == -1, "a ray starting in the wall didn't hit at once");
            } finally {
                level.setBlock(wall, Blocks.AIR.defaultBlockState(), 2);
            }
        });
    }
}
