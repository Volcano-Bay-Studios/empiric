package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.content.FacingFrames;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.api.thing.BlockThingRoot;
import xyz.volcanobay.empiric.api.thing.BlockThings;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.block.module.EdgeAlign;
import xyz.volcanobay.empiric.api.block.module.EdgeMountModule;
import xyz.volcanobay.empiric.api.block.module.MultiblockModule;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

final class BlockStructureGameTests {

    private static final double EPSILON = 1.0E-4;

    private BlockStructureGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("block_structure_prototypes_read", BlockStructureGameTests::prototypesRead),
                test.apply("block_structure_facing_modes", BlockStructureGameTests::facingModes),
                test.apply("block_structure_facing_mode_block", BlockStructureGameTests::facingModeBlock),
                test.apply("block_structure_shapes_per_state", BlockStructureGameTests::shapesPerState),
                test.apply("block_structure_shapes_turn", BlockStructureGameTests::shapesTurn),
                test.apply("block_structure_multiblock_places_cells", BlockStructureGameTests::multiblockPlacesCells),
                test.apply("block_structure_multiblock_turns", BlockStructureGameTests::multiblockTurns),
                test.apply("block_structure_multiblock_breaks_together", BlockStructureGameTests::multiblockBreaksTogether),
                test.apply("block_structure_multiblock_player_break", BlockStructureGameTests::multiblockPlayerBreak),
                test.apply("block_structure_multiblock_thing", BlockStructureGameTests::multiblockThing),
                test.apply("block_structure_multiblock_refuses_blocked", BlockStructureGameTests::multiblockRefusesBlocked),
                test.apply("block_structure_edge_mount_placement", BlockStructureGameTests::edgeMountPlacement));
    }

    private static DataBlock block(GameTestHelper helper, String name) {
        Block block = BuiltInRegistries.BLOCK.get(Empiric.id(name));
        helper.assertTrue(block instanceof DataBlock, "the " + name + " prototype wasn't registered as a data block, found " + block);
        return (DataBlock) block;
    }

    private static BlockPlaceContext context(Player player, Block block, BlockPos clicked, Direction face, Vec3 within) {
        Vec3 hit = Vec3.atLowerCornerOf(clicked).add(within);
        return new BlockPlaceContext(player, InteractionHand.MAIN_HAND, new ItemStack(block), new BlockHitResult(hit, face, clicked, false));
    }

    private static void prototypesRead(GameTestHelper helper) {
        for (String name : List.of("test_shapes_block", "test_cells_block", "test_edge_mount")) {
            DataBlock block = block(helper, name);
            List<String> problems = new ArrayList<>();
            TypeAttachment types = TypeAttachment.read(Prototypes.findForBlock(block).value().modules, problems);
            helper.assertTrue(problems.isEmpty() && !types.isEmpty(), "the type modules of " + name + " should read without problems, got " + problems);
        }
        helper.succeed();
    }

    private static void facingModes(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        BlockPos clicked = helper.absolutePos(new BlockPos(2, 2, 2));
        Vec3 middle = new Vec3(0.5, 0.5, 0.5);
        player.setYRot(0);
        player.setXRot(0);
        BlockPlaceContext east = context(player, Blocks.STONE, clicked, Direction.EAST, middle);
        BlockPlaceContext top = context(player, Blocks.STONE, clicked, Direction.UP, middle);
        helper.assertTrue(DataBlock.placementFacing("clicked_face", east) == Direction.EAST, "clicked_face should use the side clicked");
        helper.assertTrue(DataBlock.placementFacing("nonsense", east) == Direction.EAST, "an unknown mode should use the side clicked");
        helper.assertTrue(DataBlock.placementFacing("horizontal_look", top) == Direction.NORTH, "a player looking south should place a horizontal_look block facing north, got " + DataBlock.placementFacing("horizontal_look", top));
        helper.assertTrue(DataBlock.placementFacing("horizontal_clicked", east) == Direction.EAST, "horizontal_clicked should use a side that is horizontal");
        helper.assertTrue(DataBlock.placementFacing("horizontal_clicked", top) == Direction.NORTH, "horizontal_clicked should look sideways when the top is clicked, got " + DataBlock.placementFacing("horizontal_clicked", top));
        helper.assertTrue(DataBlock.placementFacing("look", east) == Direction.NORTH, "a player looking south sideways should place a look block facing north");
        player.setXRot(-90);
        helper.assertTrue(DataBlock.placementFacing("look", east) == Direction.DOWN, "a player looking up should place a look block facing down, got " + DataBlock.placementFacing("look", east));
        player.setXRot(90);
        helper.assertTrue(DataBlock.placementFacing("look", east) == Direction.UP, "a player looking down should place a look block facing up, got " + DataBlock.placementFacing("look", east));
        helper.assertTrue(DataBlock.placementFacing("horizontal_look", east) == Direction.NORTH, "horizontal_look should ignore looking down");
        helper.succeed();
    }

    private static void facingModeBlock(GameTestHelper helper) {
        DataBlock block = block(helper, "test_facing_look");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        player.setYRot(0);
        player.setXRot(90);
        BlockPos clicked = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockState state = block.getStateForPlacement(context(player, block, clicked, Direction.NORTH, new Vec3(0.5, 0.5, 0)));
        helper.assertTrue(state != null && state.getValue(DataBlock.FACING) == Direction.UP, "a look block placed by a player looking down should face up, got " + state);
        helper.succeed();
    }

    private static void shapesPerState(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        DataBlock block = block(helper, "test_shapes_block");
        BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockState up = block.defaultBlockState().setValue(DataBlock.FACING, Direction.UP);
        AABB lit = up.getShape(level, pos).bounds();
        helper.assertTrue(near(lit, new AABB(0, 0, 0, 1, 0.25, 0.5)), "the lit shape should be the first box, got " + lit);
        AABB litCollision = up.getCollisionShape(level, pos).bounds();
        helper.assertTrue(near(litCollision, lit), "a collision left out should be the outline, got " + litCollision);
        BlockState unlitState = up.setValue(DataBlock.LIT, false);
        AABB unlit = unlitState.getShape(level, pos).bounds();
        helper.assertTrue(near(unlit, new AABB(0, 0, 0, 1, 0.125, 1)), "the unlit shape should be the second box, got " + unlit);
        helper.assertTrue(unlitState.getCollisionShape(level, pos).isEmpty(), "an empty collision list should leave no collision");
        helper.succeed();
    }

    private static void shapesTurn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        DataBlock block = block(helper, "test_shapes_block");
        BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
        AABB north = block.defaultBlockState().setValue(DataBlock.FACING, Direction.NORTH).getShape(level, pos).bounds();
        AABB east = block.defaultBlockState().setValue(DataBlock.FACING, Direction.EAST).getShape(level, pos).bounds();
        helper.assertTrue(!near(north, east), "a north and an east block should have different outlines, both were " + north);
        for (Direction facing : Direction.values()) {
            Vector3f first = FacingFrames.frame(facing).transformPosition(0, 0, 0, new Vector3f());
            Vector3f second = FacingFrames.frame(facing).transformPosition(16, 4, 8, new Vector3f());
            AABB expected = new AABB(Math.min(first.x, second.x) / 16, Math.min(first.y, second.y) / 16, Math.min(first.z, second.z) / 16,
                    Math.max(first.x, second.x) / 16, Math.max(first.y, second.y) / 16, Math.max(first.z, second.z) / 16);
            AABB actual = block.defaultBlockState().setValue(DataBlock.FACING, facing).getShape(level, pos).bounds();
            helper.assertTrue(near(actual, expected), facing + " should turn the box to " + expected + " but it was " + actual);
        }
        helper.succeed();
    }

    private static BlockState placeCells(GameTestHelper helper, DataBlock block, BlockPos core, Direction facing) {
        ServerLevel level = helper.getLevel();
        BlockState state = block.defaultBlockState().setValue(DataBlock.FACING, facing).setValue(DataBlock.LIT, true);
        level.setBlock(core, state, Block.UPDATE_ALL);
        block.setPlacedBy(level, core, state, null, new ItemStack(block));
        return level.getBlockState(core);
    }

    private static void assertCells(GameTestHelper helper, DataBlock block, BlockState coreState, BlockPos core, boolean present) {
        ServerLevel level = helper.getLevel();
        for (int cell = 0; cell < 4; cell++) {
            BlockPos at = MultiblockModule.cellPos(coreState, core, cell);
            BlockState state = level.getBlockState(at);
            if (present) {
                helper.assertTrue(state.is(block) && state.getValue(cellProperty(block)) == cell, "cell " + cell + " at " + at + " should be the block with that cell value, got " + state);
                helper.assertTrue(DataBlock.corePos(state, at).equals(core), "the core of cell " + cell + " should be " + core + ", got " + DataBlock.corePos(state, at));
            } else {
                helper.assertTrue(state.isAir(), "cell " + cell + " at " + at + " should be gone, got " + state);
            }
        }
    }

    private static IntegerProperty cellProperty(DataBlock block) {
        return (IntegerProperty) block.getStateDefinition().getProperty("cell");
    }

    private static void multiblockPlacesCells(GameTestHelper helper) {
        DataBlock block = block(helper, "test_cells_block");
        BlockPos core = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockState state = placeCells(helper, block, core, Direction.UP);
        helper.assertTrue(MultiblockModule.cellPos(state, core, 1).equals(core.above()), "cell 1 should be above the core");
        helper.assertTrue(MultiblockModule.cellPos(state, core, 2).equals(core.east()), "cell 2 should be east of the core");
        helper.assertTrue(MultiblockModule.cellPos(state, core, 3).equals(core.above().east()), "cell 3 should be above and east of the core");
        assertCells(helper, block, state, core, true);
        helper.assertTrue(Block.getDrops(state, helper.getLevel(), core, null).size() == 1, "the core should drop the block");
        BlockState cell = helper.getLevel().getBlockState(core.above());
        helper.assertTrue(Block.getDrops(cell, helper.getLevel(), core.above(), null).isEmpty(), "a cell should drop nothing");
        AABB cellShape = cell.getShape(helper.getLevel(), core.above()).bounds();
        helper.assertTrue(near(cellShape, new AABB(0, 0, 0, 1, 0.5, 1)), "cell 1 should get its outline from the shapes type module, got " + cellShape);
        helper.getLevel().setBlock(core, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        assertCells(helper, block, state, core, false);
        helper.succeed();
    }

    private static void multiblockTurns(GameTestHelper helper) {
        DataBlock block = block(helper, "test_cells_block");
        BlockPos core = helper.absolutePos(new BlockPos(4, 4, 4));
        BlockState state = placeCells(helper, block, core, Direction.NORTH);
        for (int cell = 1; cell <= 3; cell++) {
            Vector3f raw = switch (cell) {
                case 1 -> new Vector3f(0, 1, 0);
                case 2 -> new Vector3f(1, 0, 0);
                default -> new Vector3f(1, 1, 0);
            };
            Vector3f turned = FacingFrames.frame(Direction.NORTH).transformDirection(raw, new Vector3f());
            BlockPos expected = core.offset(Math.round(turned.x), Math.round(turned.y), Math.round(turned.z));
            helper.assertTrue(MultiblockModule.cellPos(state, core, cell).equals(expected), "cell " + cell + " of a north block should be at " + expected + ", got " + MultiblockModule.cellPos(state, core, cell));
        }
        helper.assertTrue(!MultiblockModule.cellPos(state, core, 1).equals(core.above()), "a north block should turn its cells");
        assertCells(helper, block, state, core, true);
        helper.getLevel().setBlock(core, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        assertCells(helper, block, state, core, false);
        helper.succeed();
    }

    private static void multiblockBreaksTogether(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        DataBlock block = block(helper, "test_cells_block");
        BlockPos core = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockState state = placeCells(helper, block, core, Direction.UP);
        level.setBlock(MultiblockModule.cellPos(state, core, 3), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        assertCells(helper, block, state, core, false);
        state = placeCells(helper, block, core, Direction.UP);
        level.setBlock(MultiblockModule.cellPos(state, core, 1), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        assertCells(helper, block, state, core, false);
        helper.succeed();
    }

    private static void multiblockPlayerBreak(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        DataBlock block = block(helper, "test_cells_block");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        BlockPos core = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockState state = placeCells(helper, block, core, Direction.UP);
        BlockPos cell = MultiblockModule.cellPos(state, core, 2);
        BlockState cellState = level.getBlockState(cell);
        cellState.getBlock().playerWillDestroy(level, cell, cellState, player);
        helper.assertTrue(level.getBlockState(core).isAir(), "breaking a cell should break the core, got " + level.getBlockState(core));
        level.setBlock(cell, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        assertCells(helper, block, state, core, false);
        helper.succeed();
    }

    private static void multiblockThing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        DataBlock block = block(helper, "test_cells_block");
        BlockPos core = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockState state = placeCells(helper, block, core, Direction.UP);
        Thing thing = BlockThings.find(level, core);
        helper.assertTrue(thing != null, "the core should be a block thing");
        for (int cell = 1; cell <= 3; cell++) {
            BlockPos at = MultiblockModule.cellPos(state, core, cell);
            helper.assertTrue(BlockThings.find(level, at) == thing, "cell " + cell + " should find the core's thing");
            helper.assertTrue(BlockThings.root(level, at) == BlockThings.root(level, core), "cell " + cell + " should find the core's root");
            helper.assertTrue(BlockThingRoot.TYPE.get(level, at) == null, "cell " + cell + " shouldn't have a root of its own");
        }
        level.setBlock(core, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        helper.succeed();
    }

    private static void multiblockRefusesBlocked(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        DataBlock block = block(helper, "test_cells_block");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        BlockPos floor = helper.absolutePos(new BlockPos(2, 1, 2));
        level.setBlock(floor, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        BlockPlaceContext free = context(player, block, floor, Direction.UP, new Vec3(0.5, 1, 0.5));
        helper.assertTrue(block.getStateForPlacement(free) != null, "a multiblock with room should be placed");
        BlockPos core = floor.above();
        level.setBlock(core.east(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        helper.assertTrue(block.getStateForPlacement(free) == null, "a multiblock with a cell blocked should be refused");
        level.setBlock(core.east(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(floor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        helper.succeed();
    }

    private static void edgeMountPlacement(GameTestHelper helper) {
        DataBlock block = block(helper, "test_edge_mount");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        BlockPos floor = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockState nearWest = place(helper, block, player, floor, Direction.UP, new Vec3(0.05, 1, 0.5));
        helper.assertTrue(nearWest.getValue(EdgeMountModule.ALIGN) == EdgeAlign.LEFT && !nearWest.getValue(EdgeMountModule.TURNED) && nearWest.getValue(EdgeMountModule.FACING) == Direction.UP,
                "a click near the west edge of a floor should give a left, unturned, upward mount, got " + nearWest);
        AABB west = nearWest.getShape(helper.getLevel(), floor.above()).bounds();
        helper.assertTrue(west.minX < EPSILON && west.maxZ - west.minZ > 0.99, "the mount should run along the west edge, got " + west);
        BlockState nearSouth = place(helper, block, player, floor, Direction.UP, new Vec3(0.5, 1, 0.95));
        helper.assertTrue(nearSouth.getValue(EdgeMountModule.TURNED), "a click near the south edge should turn the mount, got " + nearSouth);
        AABB south = nearSouth.getShape(helper.getLevel(), floor.above()).bounds();
        helper.assertTrue(south.maxZ > 1 - EPSILON && south.maxX - south.minX > 0.99, "the mount should run along the south edge, got " + south);
        BlockState middle = place(helper, block, player, floor, Direction.UP, new Vec3(0.5, 1, 0.52));
        helper.assertTrue(middle.getValue(EdgeMountModule.ALIGN) == EdgeAlign.CENTER, "a click in the middle should centre the mount, got " + middle);
        BlockPos wall = floor.above().south();
        BlockState nearTop = place(helper, block, player, wall, Direction.NORTH, new Vec3(0.5, 0.95, 0));
        helper.assertTrue(nearTop.getValue(EdgeMountModule.FACING) == Direction.NORTH, "a click on a north face should face north, got " + nearTop);
        AABB top = nearTop.getShape(helper.getLevel(), wall.north()).bounds();
        helper.assertTrue(top.maxY > 1 - EPSILON && top.maxX - top.minX > 0.99 && top.maxZ > 1 - EPSILON, "the mount should run along the top of the wall, got " + top);
        helper.getLevel().setBlock(floor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        helper.getLevel().setBlock(wall, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        helper.succeed();
    }

    private static BlockState place(GameTestHelper helper, DataBlock block, Player player, BlockPos support, Direction face, Vec3 within) {
        helper.getLevel().setBlock(support, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        BlockState state = block.getStateForPlacement(context(player, block, support, face, within));
        helper.assertTrue(state != null, "the mount refused to be placed on " + face);
        return state;
    }

    private static boolean near(AABB first, AABB second) {
        return Math.abs(first.minX - second.minX) < EPSILON && Math.abs(first.minY - second.minY) < EPSILON && Math.abs(first.minZ - second.minZ) < EPSILON
                && Math.abs(first.maxX - second.maxX) < EPSILON && Math.abs(first.maxY - second.maxY) < EPSILON && Math.abs(first.maxZ - second.maxZ) < EPSILON;
    }
}
