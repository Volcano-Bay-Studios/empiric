package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.WeightedPressurePlateBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.block.module.BuildingModules;
import xyz.volcanobay.empiric.api.block.module.ButtonModule;
import xyz.volcanobay.empiric.api.block.module.SlabModule;
import xyz.volcanobay.empiric.api.block.module.ContainerContents;
import xyz.volcanobay.empiric.api.block.module.ContainerModule;
import xyz.volcanobay.empiric.api.block.module.ContainerView;
import xyz.volcanobay.empiric.api.block.module.FunctionalModules;
import xyz.volcanobay.empiric.api.block.module.SignText;
import xyz.volcanobay.empiric.api.block.module.SignModule;
import xyz.volcanobay.empiric.system.WorldModuleSystem;
import xyz.volcanobay.empiric.api.block.BlockTypes;
import xyz.volcanobay.empiric.api.block.module.CropModule;
import xyz.volcanobay.empiric.api.block.module.NatureModules;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.content.DataBlock;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * The block type modules on data blocks made from the {@code test_*} prototypes, and the places in vanilla that
 * treat those blocks as the vanilla block they act like.
 */
final class TypeModuleGameTests {

    private TypeModuleGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("trait_waterloggable", TypeModuleGameTests::waterloggable),
                test.apply("trait_vanilla_turns_and_shapes", TypeModuleGameTests::vanillaTurnsAndShapes),
                test.apply("trait_slab", TypeModuleGameTests::slab),
                test.apply("trait_stairs", TypeModuleGameTests::stairs),
                test.apply("trait_fence", TypeModuleGameTests::fence),
                test.apply("trait_fence_gate", TypeModuleGameTests::fenceGate),
                test.apply("trait_wall", TypeModuleGameTests::wall),
                test.apply("trait_pane", TypeModuleGameTests::pane),
                test.apply("trait_door", TypeModuleGameTests::door),
                test.apply("trait_falling", TypeModuleGameTests::falling),
                test.apply("trait_leaves_decay", TypeModuleGameTests::leavesDecay),
                test.apply("trait_leaves_distance", TypeModuleGameTests::leavesDistance),
                test.apply("trait_crop", TypeModuleGameTests::crop),
                test.apply("trait_sapling", TypeModuleGameTests::sapling),
                test.apply("trait_trapdoor", TypeModuleGameTests::trapdoor),
                test.apply("trait_container", TypeModuleGameTests::container),
                test.apply("trait_container_hoppers", TypeModuleGameTests::containerHoppers),
                test.apply("trait_lever", TypeModuleGameTests::lever),
                test.apply("trait_button", TypeModuleGameTests::button),
                test.apply("trait_pressure_plate", TypeModuleGameTests::pressurePlate),
                test.apply("trait_pressure_plate_weighted", TypeModuleGameTests::weightedPressurePlate),
                test.apply("trait_redstone_emitter", TypeModuleGameTests::redstoneEmitter),
                test.apply("trait_bed", TypeModuleGameTests::bed),
                test.apply("trait_bed_nether", TypeModuleGameTests::bedNether),
                test.apply("trait_sign", TypeModuleGameTests::sign));
    }

    private static void vanillaTurnsAndShapes(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(BlockPos.ZERO);
        Object[][] pairs = {
                {"test_fence", Blocks.OAK_FENCE}, {"test_wall", Blocks.COBBLESTONE_WALL}, {"test_pane", Blocks.GLASS_PANE}, {"test_stairs", Blocks.OAK_STAIRS},
                {"test_door", Blocks.OAK_DOOR}, {"test_trapdoor", Blocks.OAK_TRAPDOOR}, {"test_fence_gate", Blocks.OAK_FENCE_GATE},
                {"test_trait_lever", Blocks.LEVER}, {"test_trait_button", Blocks.STONE_BUTTON}, {"test_trait_bed", Blocks.RED_BED}
        };
        for (Object[] pair : pairs) {
            Block data = block(helper, (String) pair[0]);
            Block vanilla = (Block) pair[1];
            for (BlockState state : data.getStateDefinition().getPossibleStates()) {
                BlockState expected = vanillaState(vanilla, state);
                for (Rotation rotation : Rotation.values()) {
                    helper.assertTrue(vanillaState(vanilla, state.rotate(rotation)) == expected.rotate(rotation), pair[0] + " should rotate " + rotation + " like vanilla, got " + state.rotate(rotation) + " for " + state);
                }
                for (Mirror mirror : Mirror.values()) {
                    helper.assertTrue(vanillaState(vanilla, state.mirror(mirror)) == expected.mirror(mirror), pair[0] + " should mirror " + mirror + " like vanilla, got " + state.mirror(mirror) + " for " + state);
                }
                helper.assertTrue(!Shapes.joinIsNotEmpty(state.getShape(helper.getLevel(), pos), expected.getShape(helper.getLevel(), pos), BooleanOp.NOT_SAME), pair[0] + " should have the vanilla shape for " + state);
                helper.assertTrue(!Shapes.joinIsNotEmpty(state.getCollisionShape(helper.getLevel(), pos), expected.getCollisionShape(helper.getLevel(), pos), BooleanOp.NOT_SAME), pair[0] + " should have the vanilla collision shape for " + state);
            }
        }
        helper.succeed();
    }

    private static BlockState vanillaState(Block vanilla, BlockState data) {
        BlockState state = vanilla.defaultBlockState();
        for (Property<?> property : vanilla.defaultBlockState().getProperties()) {
            state = copyValue(state, property, data);
        }
        return state;
    }

    private static <T extends Comparable<T>> BlockState copyValue(BlockState state, Property<T> property, BlockState data) {
        Property<?> other = data.getBlock().getStateDefinition().getProperty(property.getName());
        if (other == null) {
            return state;
        }
        return state.setValue(property, property.getValue(valueName(data, other)).orElseThrow());
    }

    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    private static Block block(GameTestHelper helper, String name) {
        Block block = BuiltInRegistries.BLOCK.get(Empiric.id(name));
        helper.assertTrue(block instanceof DataBlock, "the " + name + " prototype wasn't registered as a data block, found " + block);
        return block;
    }

    private static void floor(GameTestHelper helper, int x, int z, int length) {
        for (int i = 0; i < length; i++) {
            helper.getLevel().setBlock(helper.absolutePos(new BlockPos(x + i, 1, z)), Blocks.STONE.defaultBlockState(), 3);
        }
    }

    private static BlockPlaceContext context(GameTestHelper helper, Player player, Block block, BlockPos clicked, Direction face, double height) {
        Vec3 hit = new Vec3(clicked.getX() + 0.5, clicked.getY() + height, clicked.getZ() + 0.5);
        return new BlockPlaceContext(player, InteractionHand.MAIN_HAND, new ItemStack(block), new BlockHitResult(hit, face, clicked, false));
    }

    private static BlockPlaceContext onFloor(GameTestHelper helper, Player player, Block block, BlockPos pos) {
        return context(helper, player, block, pos.below(), Direction.UP, 1.0);
    }

    private static BlockState place(GameTestHelper helper, Player player, Block block, BlockPos pos) {
        BlockState state = block.getStateForPlacement(onFloor(helper, player, block, pos));
        helper.assertTrue(state != null, "the " + block + " refused to be placed at " + pos);
        helper.getLevel().setBlock(pos, state, 3);
        return state;
    }

    private static BlockHitResult hit(BlockPos pos) {
        return new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
    }

    private static void waterloggable(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_waterloggable");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        helper.assertTrue(block instanceof SimpleWaterloggedBlock, "data blocks should be simple waterlogged blocks");
        BlockPos wet = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlock(wet, Blocks.WATER.defaultBlockState(), 3);
        BlockState inWater = block.getStateForPlacement(context(helper, player, block, wet, Direction.UP, 1.0));
        helper.assertTrue(inWater != null && inWater.getValue(BlockStateProperties.WATERLOGGED), "a block placed in water should be waterlogged, got " + inWater);
        level.setBlock(wet, inWater, 3);
        helper.assertTrue(level.getFluidState(wet).isSource() && level.getFluidState(wet).is(Fluids.WATER), "the waterlogged block should hold a water source");
        BlockPos dry = helper.absolutePos(new BlockPos(3, 2, 1));
        BlockState dryState = block.defaultBlockState();
        level.setBlock(dry, dryState, 3);
        SimpleWaterloggedBlock waterlogged = (SimpleWaterloggedBlock) block;
        helper.assertTrue(waterlogged.canPlaceLiquid(null, level, dry, dryState, Fluids.WATER), "a dry block should take water");
        helper.assertTrue(!waterlogged.canPlaceLiquid(null, level, dry, dryState, Fluids.LAVA), "a block shouldn't take lava");
        helper.assertTrue(waterlogged.placeLiquid(level, dry, dryState, Fluids.WATER.getSource(false)), "placing water should waterlog the block");
        helper.assertTrue(level.getBlockState(dry).getValue(BlockStateProperties.WATERLOGGED), "the block should be waterlogged after placing water");
        ItemStack bucket = waterlogged.pickupBlock(null, level, dry, level.getBlockState(dry));
        helper.assertTrue(bucket.is(Items.WATER_BUCKET), "a bucket should take the water, got " + bucket);
        helper.assertTrue(!level.getBlockState(dry).getValue(BlockStateProperties.WATERLOGGED), "the block should be dry after the bucket took its water");
        Block plain = BuiltInRegistries.BLOCK.get(Empiric.id("test_data_block"));
        BlockState plainState = plain.defaultBlockState();
        helper.assertTrue(!((SimpleWaterloggedBlock) plain).canPlaceLiquid(null, level, dry, plainState, Fluids.WATER), "a block without the type module shouldn't take water");
        helper.assertTrue(((SimpleWaterloggedBlock) plain).pickupBlock(null, level, dry, plainState).isEmpty(), "a block without the type module has no water to pick up");
        helper.succeed();
    }

    private static void slab(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_slab");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        floor(helper, 1, 1, 3);
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockState bottom = place(helper, player, block, pos);
        helper.assertTrue(bottom.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.BOTTOM, "a slab placed on the floor should be a bottom slab, got " + bottom);
        double height = bottom.getShape(level, pos).max(Direction.Axis.Y);
        helper.assertTrue(height == 0.5, "a bottom slab should be half high, got " + height);
        BlockPlaceContext onTop = context(helper, player, block, pos, Direction.UP, 0.5);
        helper.assertTrue(level.getBlockState(pos).canBeReplaced(onTop), "a slab should be replaceable by a slab clicked on its top");
        BlockState doubled = block.getStateForPlacement(onTop);
        helper.assertTrue(doubled != null && doubled.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE, "a second slab should make a double slab, got " + doubled);
        level.setBlock(pos, doubled, 3);
        helper.assertTrue(level.getBlockState(pos).getShape(level, pos) == Shapes.block(), "a double slab should be a full block");
        helper.assertTrue(!level.getBlockState(pos).canBeReplaced(onTop), "a double slab shouldn't be replaceable");
        SimpleWaterloggedBlock waterlogged = (SimpleWaterloggedBlock) block;
        helper.assertTrue(!waterlogged.canPlaceLiquid(null, level, pos, doubled, Fluids.WATER), "a double slab shouldn't take water");
        BlockPos top = helper.absolutePos(new BlockPos(2, 2, 1));
        level.setBlock(top.west(), Blocks.STONE.defaultBlockState(), 3);
        BlockState upper = block.getStateForPlacement(context(helper, player, block, top.west(), Direction.EAST, 0.75));
        helper.assertTrue(upper != null && upper.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.TOP, "a slab clicked on the upper half of a side should be a top slab, got " + upper);
        double low = upper.getShape(level, top).min(Direction.Axis.Y);
        helper.assertTrue(low == 0.5, "a top slab should start at half height, got " + low);
        helper.assertTrue(waterlogged.canPlaceLiquid(null, level, top, upper, Fluids.WATER), "a single slab should take water");
        SlabModule module = BuildingModules.SLAB.get(block);
        helper.assertTrue(module != null && module.isFixed() && module == BuildingModules.SLAB.get(upper), "the slab should be one fixed type module shared by its block, got " + module);
        helper.succeed();
    }

    private static void stairs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block data = block(helper, "test_stairs");
        BlockState vanilla = Blocks.OAK_STAIRS.defaultBlockState();
        BlockPos first = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlock(first, data.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST), 3);
        level.setBlock(first.east(), vanilla.setValue(StairBlock.FACING, Direction.NORTH), 3);
        StairsShape beside = level.getBlockState(first).getValue(BlockStateProperties.STAIRS_SHAPE);
        helper.assertTrue(beside == StairsShape.OUTER_LEFT, "a data stair next to a vanilla stair should turn a corner, got " + beside);
        BlockPos second = helper.absolutePos(new BlockPos(1, 2, 3));
        level.setBlock(second, data.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST), 3);
        level.setBlock(second.east(), data.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH), 3);
        StairsShape between = level.getBlockState(second).getValue(BlockStateProperties.STAIRS_SHAPE);
        helper.assertTrue(between == StairsShape.OUTER_LEFT, "a data stair next to a data stair should turn a corner, got " + between);
        helper.assertTrue(level.getBlockState(second).getShape(level, second) != level.getBlockState(second.east()).getShape(level, second.east()), "the corner stair should have its own shape");
        BlockPos third = helper.absolutePos(new BlockPos(1, 2, 5));
        level.setBlock(third, vanilla.setValue(StairBlock.FACING, Direction.EAST), 3);
        level.setBlock(third.east(), data.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH), 3);
        StairsShape vanillaShape = level.getBlockState(third).getValue(StairBlock.SHAPE);
        helper.assertTrue(vanillaShape == StairsShape.OUTER_LEFT, "a vanilla stair next to a data stair should turn a corner, got " + vanillaShape);
        helper.assertTrue(level.getBlockState(third.east()).getValue(BlockStateProperties.HALF) == Half.BOTTOM, "the data stair should be a bottom stair");
        helper.succeed();
    }

    private static void fence(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block data = block(helper, "test_fence");
        Block gate = block(helper, "test_fence_gate");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        floor(helper, 1, 1, 3);
        floor(helper, 1, 3, 3);
        floor(helper, 1, 5, 3);
        BlockPos first = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlock(first, data.defaultBlockState(), 3);
        level.setBlock(first.east(), Blocks.OAK_FENCE.defaultBlockState(), 3);
        BlockState joined = level.getBlockState(first);
        helper.assertTrue(joined.getValue(BlockStateProperties.EAST) && !joined.getValue(BlockStateProperties.WEST), "a data fence should join a vanilla fence on its east, got " + joined);
        BlockPos second = helper.absolutePos(new BlockPos(1, 2, 3));
        level.setBlock(second, data.defaultBlockState(), 3);
        BlockState vanilla = Blocks.OAK_FENCE.getStateForPlacement(onFloor(helper, player, Blocks.OAK_FENCE, second.east()));
        helper.assertTrue(vanilla != null && vanilla.getValue(BlockStateProperties.WEST), "a vanilla fence should join a data fence, got " + vanilla);
        helper.assertTrue(data.getStateForPlacement(onFloor(helper, player, data, second.east())).getValue(BlockStateProperties.WEST), "a data fence should join a data fence when placed");
        BlockPos third = helper.absolutePos(new BlockPos(1, 2, 5));
        level.setBlock(third, data.defaultBlockState(), 3);
        level.setBlock(third.east(), gate.defaultBlockState(), 3);
        helper.assertTrue(level.getBlockState(third).getValue(BlockStateProperties.EAST), "a data fence should join a data gate that faces along it");
        BlockState alongGate = Blocks.OAK_FENCE.getStateForPlacement(onFloor(helper, player, Blocks.OAK_FENCE, third.east().east()));
        helper.assertTrue(alongGate != null && alongGate.getValue(BlockStateProperties.WEST), "a vanilla fence should join a data gate, got " + alongGate);
        BlockPos shapes = helper.absolutePos(new BlockPos(1, 2, 1));
        double height = level.getBlockState(shapes).getCollisionShape(level, shapes, CollisionContext.empty()).max(Direction.Axis.Y);
        helper.assertTrue(height == 1.5, "a fence should be one and a half blocks tall to walk into, got " + height);
        helper.succeed();
    }

    private static void fenceGate(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_fence_gate");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlock(pos, block.defaultBlockState(), 3);
        helper.assertTrue(!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty(), "a closed gate should block");
        level.getBlockState(pos).useWithoutItem(level, player, hit(pos));
        helper.assertTrue(level.getBlockState(pos).getValue(BlockStateProperties.OPEN), "using a gate should open it");
        helper.assertTrue(level.getBlockState(pos).getCollisionShape(level, pos).isEmpty(), "an open gate shouldn't block");
        level.getBlockState(pos).useWithoutItem(level, player, hit(pos));
        helper.assertTrue(!level.getBlockState(pos).getValue(BlockStateProperties.OPEN), "using an open gate should close it");
        BlockPos powered = helper.absolutePos(new BlockPos(1, 2, 3));
        level.setBlock(powered, block.defaultBlockState(), 3);
        level.setBlock(powered.east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        BlockState lit = level.getBlockState(powered);
        helper.assertTrue(lit.getValue(BlockStateProperties.OPEN) && lit.getValue(BlockStateProperties.POWERED), "a powered gate should open, got " + lit);
        level.setBlock(powered.east(), Blocks.AIR.defaultBlockState(), 3);
        helper.assertTrue(!level.getBlockState(powered).getValue(BlockStateProperties.OPEN), "a gate should close when the power goes");
        BlockPos wall = helper.absolutePos(new BlockPos(1, 2, 5));
        level.setBlock(wall.east(), Blocks.COBBLESTONE_WALL.defaultBlockState(), 3);
        BlockState inWall = block.getStateForPlacement(onFloor(helper, player, block, wall));
        helper.assertTrue(inWall != null && inWall.getValue(BlockStateProperties.IN_WALL), "a gate beside a wall should be set into it, got " + inWall);
        helper.succeed();
    }

    private static void wall(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block data = block(helper, "test_wall");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        floor(helper, 1, 1, 3);
        floor(helper, 1, 3, 3);
        BlockPos alone = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockState single = data.getStateForPlacement(onFloor(helper, player, data, alone));
        helper.assertTrue(single != null && single.getValue(BlockStateProperties.UP), "a lone wall should have its post, got " + single);
        level.setBlock(alone, single, 3);
        level.setBlock(alone.east(), Blocks.COBBLESTONE_WALL.defaultBlockState(), 3);
        BlockState joined = level.getBlockState(alone);
        helper.assertTrue(joined.getValue(BlockStateProperties.EAST_WALL) != WallSide.NONE, "a data wall should join a vanilla wall, got " + joined);
        helper.assertTrue(joined.getValue(BlockStateProperties.UP), "a wall that ends should keep its post, got " + joined);
        BlockPos second = helper.absolutePos(new BlockPos(1, 2, 3));
        level.setBlock(second.east(), data.defaultBlockState(), 3);
        BlockState vanilla = Blocks.COBBLESTONE_WALL.getStateForPlacement(onFloor(helper, player, Blocks.COBBLESTONE_WALL, second));
        helper.assertTrue(vanilla != null && vanilla.getValue(BlockStateProperties.EAST_WALL) != WallSide.NONE, "a vanilla wall should join a data wall, got " + vanilla);
        helper.succeed();
    }

    private static void pane(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block data = block(helper, "test_pane");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        floor(helper, 1, 1, 3);
        floor(helper, 1, 3, 3);
        BlockPos first = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlock(first, data.defaultBlockState(), 3);
        level.setBlock(first.east(), Blocks.GLASS_PANE.defaultBlockState(), 3);
        BlockState joined = level.getBlockState(first);
        helper.assertTrue(joined.getValue(BlockStateProperties.EAST) && !joined.getValue(BlockStateProperties.NORTH), "a data pane should join a vanilla pane, got " + joined);
        BlockPos second = helper.absolutePos(new BlockPos(1, 2, 3));
        level.setBlock(second.east(), data.defaultBlockState(), 3);
        BlockState vanilla = Blocks.GLASS_PANE.getStateForPlacement(onFloor(helper, player, Blocks.GLASS_PANE, second));
        helper.assertTrue(vanilla != null && vanilla.getValue(BlockStateProperties.EAST), "a vanilla pane should join a data pane, got " + vanilla);
        BlockState placed = data.getStateForPlacement(onFloor(helper, player, data, second));
        helper.assertTrue(placed != null && placed.getValue(BlockStateProperties.EAST), "a data pane should join a data pane when placed, got " + placed);
        helper.succeed();
    }

    private static void door(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        DataBlock block = (DataBlock) block(helper, "test_door");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        floor(helper, 1, 1, 3);
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockState lower = place(helper, player, block, pos);
        block.setPlacedBy(level, pos, lower, player, new ItemStack(block));
        BlockState upper = level.getBlockState(pos.above());
        helper.assertTrue(upper.is(block) && upper.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER, "placing a door should place its upper half, got " + upper);
        helper.assertTrue(level.getBlockState(pos).getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER, "the placed block should be the lower half");
        level.getBlockState(pos.above()).useWithoutItem(level, player, hit(pos.above()));
        helper.assertTrue(level.getBlockState(pos).getValue(BlockStateProperties.OPEN) && level.getBlockState(pos.above()).getValue(BlockStateProperties.OPEN),
                "using one half should open both, got " + level.getBlockState(pos) + " and " + level.getBlockState(pos.above()));
        level.getBlockState(pos).useWithoutItem(level, player, hit(pos));
        helper.assertTrue(!level.getBlockState(pos).getValue(BlockStateProperties.OPEN) && !level.getBlockState(pos.above()).getValue(BlockStateProperties.OPEN), "using it again should close both");
        BlockPos powered = helper.absolutePos(new BlockPos(3, 2, 1));
        BlockState poweredLower = place(helper, player, block, powered);
        block.setPlacedBy(level, powered, poweredLower, player, new ItemStack(block));
        level.setBlock(powered.east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        helper.assertTrue(level.getBlockState(powered).getValue(BlockStateProperties.OPEN) && level.getBlockState(powered.above()).getValue(BlockStateProperties.OPEN),
                "a powered door should open both halves, got " + level.getBlockState(powered) + " and " + level.getBlockState(powered.above()));
        helper.assertTrue(level.getBlockState(powered).isPathfindable(PathComputationType.LAND), "an open door should let mobs through");
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        helper.assertTrue(level.getBlockState(pos.above()).isAir(), "removing the lower half should remove the upper half, got " + level.getBlockState(pos.above()));
        helper.succeed();
    }

    private static void trapdoor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_trapdoor");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        floor(helper, 1, 1, 3);
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockState placed = place(helper, player, block, pos);
        helper.assertTrue(placed.getValue(BlockStateProperties.HALF) == Half.BOTTOM && !placed.getValue(BlockStateProperties.OPEN), "a trapdoor placed on the floor should lie closed, got " + placed);
        level.getBlockState(pos).useWithoutItem(level, player, hit(pos));
        helper.assertTrue(level.getBlockState(pos).getValue(BlockStateProperties.OPEN), "using a trapdoor should open it");
        level.getBlockState(pos).useWithoutItem(level, player, hit(pos));
        helper.assertTrue(!level.getBlockState(pos).getValue(BlockStateProperties.OPEN), "using an open trapdoor should close it");
        BlockPos powered = helper.absolutePos(new BlockPos(3, 2, 1));
        place(helper, player, block, powered);
        level.setBlock(powered.east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        BlockState lit = level.getBlockState(powered);
        helper.assertTrue(lit.getValue(BlockStateProperties.OPEN) && lit.getValue(BlockStateProperties.POWERED), "a powered trapdoor should open, got " + lit);
        BlockPos wet = helper.absolutePos(new BlockPos(2, 3, 3));
        level.setBlock(wet, Blocks.WATER.defaultBlockState(), 3);
        BlockState inWater = block.getStateForPlacement(context(helper, player, block, wet, Direction.UP, 1.0));
        helper.assertTrue(inWater != null && inWater.getValue(BlockStateProperties.WATERLOGGED), "a trapdoor placed in water should be waterlogged, got " + inWater);
        helper.succeed();
    }

    private static void falling(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_trait_falling");
        helper.assertTrue(block instanceof Fallable, "data blocks should be fallable");
        helper.assertTrue(BlockTypes.actsAs(block.defaultBlockState(), FallingBlock.class), "a falling block should act as a FallingBlock");
        floor(helper, 1, 1, 1);
        BlockPos support = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockPos top = support.above();
        level.setBlock(support, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(top, block.defaultBlockState(), 3);
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(level.getBlockState(top).is(block), "the block should stay while it is supported");
            level.setBlock(support, Blocks.AIR.defaultBlockState(), 3);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(level.getBlockState(top).isAir(), "the block should have left its place");
            helper.assertTrue(level.getBlockState(support).is(block), "the block should have landed on the floor, found " + level.getBlockState(support));
        });
    }

    private static BlockState leaves(Block block, boolean persistent, int distance) {
        return block.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, persistent).setValue(BlockStateProperties.DISTANCE, distance);
    }

    private static void leavesDecay(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_trait_leaves");
        helper.assertTrue(BlockTypes.actsAs(block.defaultBlockState(), LeavesBlock.class), "leaves should act as a LeavesBlock");
        BlockPos far = helper.absolutePos(new BlockPos(1, 3, 1));
        BlockPos kept = helper.absolutePos(new BlockPos(3, 3, 1));
        level.setBlock(far, leaves(block, false, 7), 3);
        level.setBlock(kept, leaves(block, true, 7), 3);
        helper.assertTrue(level.getBlockState(far).isRandomlyTicking(), "far leaves that weren't placed should random tick");
        helper.assertTrue(!level.getBlockState(kept).isRandomlyTicking(), "persistent leaves shouldn't random tick");
        level.getBlockState(far).randomTick(level, far, level.random);
        helper.assertTrue(level.getBlockState(far).isAir(), "far leaves should decay, found " + level.getBlockState(far));
        level.getBlockState(kept).randomTick(level, kept, level.random);
        helper.assertTrue(level.getBlockState(kept).is(block), "persistent leaves shouldn't decay");
        BlockPos placed = helper.absolutePos(new BlockPos(2, 3, 3));
        BlockState byPlayer = block.getStateForPlacement(context(helper, helper.makeMockPlayer(GameType.CREATIVE), block, placed.below(), Direction.UP, 1.0));
        helper.assertTrue(byPlayer != null && byPlayer.getValue(BlockStateProperties.PERSISTENT), "leaves placed by a player should be persistent, got " + byPlayer);
        helper.succeed();
    }

    private static void leavesDistance(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_trait_leaves");
        BlockPos log = helper.absolutePos(new BlockPos(1, 3, 1));
        BlockPos data = log.east();
        BlockPos vanilla = data.east();
        level.setBlock(vanilla, Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, false), 3);
        level.setBlock(data, leaves(block, false, 7), 3);
        level.setBlock(log, Blocks.OAK_LOG.defaultBlockState(), 3);
        helper.succeedWhen(() -> {
            helper.assertTrue(level.getBlockState(data).getValue(BlockStateProperties.DISTANCE) == 1, "leaves next to a log should have distance 1, found " + level.getBlockState(data));
            helper.assertTrue(level.getBlockState(vanilla).getValue(BlockStateProperties.DISTANCE) == 2, "vanilla leaves next to data leaves should have distance 2, found " + level.getBlockState(vanilla));
        });
    }

    private static void crop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_trait_crop");
        helper.assertTrue(BlockTypes.actsAs(block.defaultBlockState(), CropBlock.class), "a crop should act as a CropBlock");
        helper.assertTrue(block instanceof BonemealableBlock, "data blocks should be bonemealable blocks");
        CropModule crop = NatureModules.CROP.get(block.defaultBlockState());
        helper.assertTrue(crop != null && crop.max() == 7, "the crop should have 8 ages");
        BlockPos soil = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos pos = soil.above();
        level.setBlock(soil, Blocks.FARMLAND.defaultBlockState(), 3);
        level.setBlock(pos, block.defaultBlockState(), 3);
        helper.assertTrue(level.getBlockState(pos).is(block), "the crop should survive on farmland");
        double young = level.getBlockState(pos).getShape(level, pos).max(Direction.Axis.Y);
        helper.assertTrue(young == 0.125, "a young crop should be 2 pixels high, got " + young);
        helper.assertTrue(block.getCloneItemStack(level, pos, level.getBlockState(pos)).is(Items.WHEAT_SEEDS), "picking the crop should give its seed");
        for (int i = 0; i < 1000 && !crop.isMaxAge(level.getBlockState(pos)); i++) {
            level.getBlockState(pos).randomTick(level, pos, level.random);
        }
        BlockState grown = level.getBlockState(pos);
        helper.assertTrue(crop.isMaxAge(grown), "random ticks should grow the crop to its last age, found " + grown);
        helper.assertTrue(!grown.isRandomlyTicking(), "a grown crop shouldn't random tick");
        helper.assertTrue(grown.getShape(level, pos).max(Direction.Axis.Y) == 1.0, "a grown crop should be a full block high");
        BlockPos second = helper.absolutePos(new BlockPos(3, 2, 1));
        level.setBlock(second.below(), Blocks.FARMLAND.defaultBlockState(), 3);
        level.setBlock(second, block.defaultBlockState(), 3);
        BonemealableBlock bonemealable = (BonemealableBlock) block;
        int uses = 0;
        while (!crop.isMaxAge(level.getBlockState(second)) && uses < 10) {
            helper.assertTrue(bonemealable.isValidBonemealTarget(level, second, level.getBlockState(second)), "a young crop should take bone meal");
            bonemealable.performBonemeal(level, level.random, second, level.getBlockState(second));
            uses++;
        }
        helper.assertTrue(crop.isMaxAge(level.getBlockState(second)) && uses <= 4, "bone meal should grow the crop in at most 4 uses, took " + uses);
        helper.assertTrue(!bonemealable.isValidBonemealTarget(level, second, level.getBlockState(second)), "a grown crop shouldn't take bone meal");
        level.setBlock(soil, Blocks.DIRT.defaultBlockState(), 3);
        helper.assertTrue(level.getBlockState(pos).isAir(), "the crop should pop off when its farmland turns to dirt, found " + level.getBlockState(pos));
        helper.assertTrue(!block.defaultBlockState().canSurvive(level, soil.above()), "a crop shouldn't survive on dirt");
        helper.succeed();
    }

    private static void sapling(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_trait_sapling");
        BlockPos soil = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos pos = soil.above();
        for (int y = 2; y < 10; y++) {
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    level.setBlock(pos.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
        level.setBlock(soil, Blocks.DIRT.defaultBlockState(), 3);
        level.setBlock(pos, block.defaultBlockState(), 3);
        helper.assertTrue(level.getBlockState(pos).is(block), "the sapling should survive on dirt");
        BonemealableBlock bonemealable = (BonemealableBlock) block;
        helper.assertTrue(bonemealable.isValidBonemealTarget(level, pos, level.getBlockState(pos)), "a sapling should take bone meal");
        bonemealable.performBonemeal(level, level.random, pos, level.getBlockState(pos));
        helper.assertTrue(level.getBlockState(pos).is(block) && level.getBlockState(pos).getValue(BlockStateProperties.STAGE) == 1, "the first bone meal should ripen the sapling, found " + level.getBlockState(pos));
        for (int i = 0; i < 5 && level.getBlockState(pos).is(block); i++) {
            bonemealable.performBonemeal(level, level.random, pos, level.getBlockState(pos));
        }
        helper.assertTrue(level.getBlockState(pos).is(BlockTags.LOGS), "the sapling should have grown a tree, found " + level.getBlockState(pos));
        helper.assertTrue(level.getBlockState(pos.above()).is(BlockTags.LOGS), "the tree should have a trunk");
        helper.succeed();
    }

    private static BlockPos at(GameTestHelper helper, int x, int y, int z) {
        return helper.absolutePos(new BlockPos(x, y, z));
    }

    private static int count(ServerLevel level, BlockPos pos, Item item) {
        int total = 0;
        for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3.0))) {
            if (entity.getItem().is(item)) {
                total += entity.getItem().getCount();
            }
        }
        return total;
    }

    private static void container(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_trait_container");
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        floor(helper, 1, 1, 3);
        BlockPos pos = at(helper, 2, 2, 2);
        level.setBlock(pos, block.defaultBlockState(), 3);
        helper.assertTrue(FunctionalModules.CONTAINER_MODULE.get(level, pos) != null, "placing a container block should attach its module");
        BlockState state = level.getBlockState(pos);
        ContainerView view = ContainerModule.view(level, pos);
        helper.assertTrue(view != null && view.getContainerSize() == 9, "a one row container should have 9 slots");
        helper.assertTrue(state.hasAnalogOutputSignal() && state.getAnalogOutputSignal(level, pos) == 0, "an empty container should be a comparator source with no signal");
        MenuProvider provider = state.getMenuProvider(level, pos);
        helper.assertTrue(provider != null, "a container block should have a menu provider");
        ChestMenu menu = (ChestMenu) provider.createMenu(1, player.getInventory(), player);
        helper.assertTrue(menu.getRowCount() == 1, "the menu should have one row");
        menu.getContainer().setItem(0, new ItemStack(Items.DIAMOND, 5));
        menu.getContainer().setItem(4, new ItemStack(Items.GOLD_INGOT, 3));
        menu.removed(player);
        ContainerView again = ContainerModule.view(level, pos);
        helper.assertTrue(again.getItem(0).is(Items.DIAMOND) && again.getItem(0).getCount() == 5, "items put in through the menu should be in the container");
        helper.assertTrue(helper.getLevel().getBlockState(pos).getAnalogOutputSignal(level, pos) > 0, "a container with items should give a comparator signal");

        BlockAttachment attachment = BlockAttachment.find(level, pos);
        byte[] saved = WorldModuleSystem.withLevel(level, () -> WorldModuleSystem.encode(attachment));
        FunctionalModules.CONTAINER_MODULE.detach(level, pos);
        helper.assertTrue(FunctionalModules.CONTAINER_MODULE.get(level, pos) == null, "the module should be gone after it is detached");
        WorldModuleSystem.withLevel(level, () -> {
            WorldModuleSystem.decode(BlockAttachment.get(level, pos), saved);
            return null;
        });
        ContainerContents loaded = FunctionalModules.CONTAINER_MODULE.get(level, pos);
        helper.assertTrue(loaded != null, "the module should load back from its save");
        ContainerView reloaded = ContainerModule.view(level, pos);
        helper.assertTrue(reloaded.getItem(0).is(Items.DIAMOND) && reloaded.getItem(0).getCount() == 5, "the diamonds should survive a save and load");
        helper.assertTrue(reloaded.getItem(4).is(Items.GOLD_INGOT) && reloaded.getItem(4).getCount() == 3, "the gold should survive a save and load");

        for (int i = 0; i < reloaded.getContainerSize(); i++) {
            reloaded.setItem(i, new ItemStack(Items.STONE, 64));
        }
        helper.assertTrue(level.getBlockState(pos).getAnalogOutputSignal(level, pos) == 15, "a full container should give signal 15, got " + level.getBlockState(pos).getAnalogOutputSignal(level, pos));
        reloaded.setItem(0, new ItemStack(Items.DIAMOND, 7));
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        helper.assertTrue(count(level, pos, Items.DIAMOND) == 7 && count(level, pos, Items.STONE) == 8 * 64, "breaking the block should drop its items, got "
                + count(level, pos, Items.DIAMOND) + " diamonds and " + count(level, pos, Items.STONE) + " stone");
        helper.assertTrue(FunctionalModules.CONTAINER_MODULE.get(level, pos) == null, "the module should go with the block");
        helper.succeed();
    }

    private static void containerHoppers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_trait_container");
        floor(helper, 1, 1, 3);
        BlockPos pos = at(helper, 2, 3, 2);
        level.setBlock(pos, block.defaultBlockState(), 3);
        ContainerView view = ContainerModule.view(level, pos);
        helper.assertTrue(HopperBlockEntity.getContainerAt(level, pos) != null, "a hopper should find the container block");
        BlockPos above = pos.above();
        level.setBlock(above, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN), 3);
        HopperBlockEntity feeder = (HopperBlockEntity) level.getBlockEntity(above);
        feeder.setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        HopperBlockEntity.pushItemsTick(level, above, level.getBlockState(above), feeder);
        helper.assertTrue(view.getItem(0).is(Items.IRON_INGOT) && view.getItem(0).getCount() == 1, "a hopper above should insert an item, found " + view.getItem(0));
        BlockPos below = pos.below();
        level.setBlock(below, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN), 3);
        HopperBlockEntity drain = (HopperBlockEntity) level.getBlockEntity(below);
        helper.assertTrue(HopperBlockEntity.suckInItems(level, drain), "a hopper below should take an item");
        helper.assertTrue(drain.getItem(0).is(Items.IRON_INGOT) && view.isEmpty(), "the taken item should leave the container, found " + drain.getItem(0));
        helper.succeed();
    }

    private static void lever(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_trait_lever");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        floor(helper, 1, 1, 3);
        BlockState floorState = place(helper, player, block, at(helper, 3, 2, 1));
        helper.assertTrue(floorState.getValue(BlockStateProperties.ATTACH_FACE) == AttachFace.FLOOR, "a lever placed on the floor should be a floor lever, got " + floorState);
        helper.assertTrue(BlockTypes.actsAs(floorState, LeverBlock.class), "a lever should act as a LeverBlock");
        BlockPos support = at(helper, 2, 2, 1);
        BlockPos lamp = at(helper, 1, 2, 1);
        BlockPos pos = at(helper, 2, 2, 2);
        level.setBlock(support, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(lamp, Blocks.REDSTONE_LAMP.defaultBlockState(), 3);
        level.setBlock(pos, block.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH), 3);
        helper.assertTrue(level.getBlockState(pos).is(block), "a lever on a wall should survive");
        level.getBlockState(pos).useWithoutItem(level, player, hit(pos));
        helper.assertTrue(level.getBlockState(pos).getValue(BlockStateProperties.POWERED), "using a lever should power it");
        helper.assertTrue(level.getBlockState(lamp).getValue(BlockStateProperties.LIT), "a lamp next to the block the lever is on should light");
        level.getBlockState(pos).useWithoutItem(level, player, hit(pos));
        helper.assertTrue(!level.getBlockState(pos).getValue(BlockStateProperties.POWERED), "using it again should turn it off");
        level.setBlock(support, Blocks.AIR.defaultBlockState(), 3);
        helper.assertTrue(level.getBlockState(pos).isAir(), "a lever should pop off when its support goes");
        helper.succeed();
    }

    private static void button(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_trait_button");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        floor(helper, 1, 1, 3);
        BlockPos support = at(helper, 2, 2, 1);
        BlockPos lamp = at(helper, 1, 2, 1);
        BlockPos pos = at(helper, 2, 2, 2);
        level.setBlock(support, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(lamp, Blocks.REDSTONE_LAMP.defaultBlockState(), 3);
        level.setBlock(pos, block.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH), 3);
        ButtonModule config = FunctionalModules.BUTTON.get(level.getBlockState(pos));
        helper.assertTrue(config != null && config.ticks == 3 && config.arrows, "the button should read its config");
        helper.assertTrue(BlockTypes.actsAs(level.getBlockState(pos), ButtonBlock.class), "a button should act as a ButtonBlock");
        level.getBlockState(pos).useWithoutItem(level, player, hit(pos));
        helper.assertTrue(level.getBlockState(pos).getValue(BlockStateProperties.POWERED), "using a button should press it");
        helper.assertTrue(level.getBlockState(lamp).getValue(BlockStateProperties.LIT), "a lamp next to the block the button is on should light");
        helper.runAfterDelay(8, () -> {
            helper.assertTrue(!level.getBlockState(pos).getValue(BlockStateProperties.POWERED), "the button should pop out after its ticks");
            helper.succeed();
        });
    }

    private static void pressurePlate(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_trait_pressure_plate");
        BlockPos pos = at(helper, 2, 2, 2);
        level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(pos, block.defaultBlockState(), 3);
        helper.assertTrue(level.getBlockState(pos).hasProperty(BlockStateProperties.POWERED) && !level.getBlockState(pos).hasProperty(BlockStateProperties.POWER), "an ordinary plate should have the powered state");
        helper.assertTrue(BlockTypes.actsAs(level.getBlockState(pos), PressurePlateBlock.class), "a plate should act as a PressurePlateBlock");
        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        helper.succeedWhen(() -> {
            BlockState state = level.getBlockState(pos);
            helper.assertTrue(state.getValue(BlockStateProperties.POWERED), "a pig on the plate should press it");
            helper.assertTrue(state.getSignal(level, pos, Direction.UP) == 15, "a pressed plate should give full signal");
        });
    }

    private static void weightedPressurePlate(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_trait_weighted_plate");
        BlockPos pos = at(helper, 2, 2, 2);
        level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(pos, block.defaultBlockState(), 3);
        helper.assertTrue(level.getBlockState(pos).hasProperty(BlockStateProperties.POWER), "a weighted plate should have the power state");
        helper.assertTrue(BlockTypes.actsAs(level.getBlockState(pos), WeightedPressurePlateBlock.class), "a weighted plate should act as a WeightedPressurePlateBlock");
        helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 2));
        helper.succeedWhen(() -> {
            int power = level.getBlockState(pos).getValue(BlockStateProperties.POWER);
            helper.assertTrue(power == 8, "one entity on a plate that takes two should give power 8, got " + power);
        });
    }

    private static void redstoneEmitter(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_trait_emitter");
        floor(helper, 1, 1, 3);
        BlockPos lamp = at(helper, 1, 2, 2);
        BlockPos pos = at(helper, 2, 2, 2);
        level.setBlock(lamp, Blocks.REDSTONE_LAMP.defaultBlockState(), 3);
        level.setBlock(pos, block.defaultBlockState(), 3);
        helper.assertTrue(level.getBlockState(pos).getSignal(level, pos, Direction.WEST) == 9, "a lit emitter should give its power");
        helper.assertTrue(level.getBlockState(lamp).getValue(BlockStateProperties.LIT), "a lamp next to an emitter should light");
        level.setBlock(pos, level.getBlockState(pos).setValue(DataBlock.LIT, false), 3);
        helper.assertTrue(level.getBlockState(pos).getSignal(level, pos, Direction.WEST) == 0, "an emitter that only gives power while lit should stop when it isn't");
        helper.succeed();
    }

    private static void bed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        DataBlock block = (DataBlock) block(helper, "test_trait_bed");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        floor(helper, 1, 1, 3);
        BlockPos pos = at(helper, 1, 2, 2);
        BlockState foot = place(helper, player, block, pos);
        block.setPlacedBy(level, pos, foot, player, new ItemStack(block));
        Direction facing = level.getBlockState(pos).getValue(BlockStateProperties.HORIZONTAL_FACING);
        BlockPos headPos = pos.relative(facing);
        BlockState head = level.getBlockState(headPos);
        helper.assertTrue(head.is(block) && head.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD, "placing a bed should place its head, got " + head);
        helper.assertTrue(level.getBlockState(pos).getValue(BlockStateProperties.BED_PART) == BedPart.FOOT, "the placed block should be the foot");
        helper.assertTrue(BlockTypes.actsAs(head, BedBlock.class), "a bed should act as a BedBlock");
        helper.assertTrue(BedBlock.getBedOrientation(level, headPos) == facing, "vanilla should read the bed's orientation");
        level.getBlockState(headPos).useWithoutItem(level, player, hit(headPos));
        helper.assertTrue(player.isSleeping(), "using a bed should put the player to sleep");
        helper.assertTrue(level.getBlockState(headPos).getValue(BlockStateProperties.OCCUPIED) && level.getBlockState(pos).getValue(BlockStateProperties.OCCUPIED), "a bed with a sleeper should be occupied on both halves");
        player.stopSleeping();
        helper.assertTrue(!player.isSleeping() && !level.getBlockState(headPos).getValue(BlockStateProperties.OCCUPIED), "waking up should free the bed");
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        helper.assertTrue(level.getBlockState(headPos).isAir(), "removing the foot should remove the head, got " + level.getBlockState(headPos));
        helper.succeed();
    }

    private static void bedNether(GameTestHelper helper) {
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        helper.assertTrue(nether != null, "the server should have a nether");
        DataBlock block = (DataBlock) block(helper, "test_trait_bed");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        helper.assertTrue(!BedBlock.canSetSpawn(nether), "beds shouldn't work in the nether");
        nether.setChunkForced(0, 0, true);
        BlockPos pos = new BlockPos(3, 100, 3);
        BlockState foot = block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
        nether.setBlock(pos, foot, 3);
        nether.setBlock(pos.south(), foot.setValue(BlockStateProperties.BED_PART, BedPart.HEAD), 3);
        helper.assertTrue(nether.getBlockState(pos).is(block), "the bed should be placed in the nether");
        nether.getBlockState(pos.south()).useWithoutItem(nether, player, hit(pos.south()));
        helper.assertTrue(!player.isSleeping(), "nobody should sleep in the nether");
        helper.assertTrue(!nether.getBlockState(pos).is(block) && !nether.getBlockState(pos.south()).is(block), "a bed used in the nether should explode");
        nether.setChunkForced(0, 0, false);
        helper.succeed();
    }

    private static void sign(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block block = block(helper, "test_trait_sign");
        floor(helper, 1, 1, 3);
        BlockPos pos = at(helper, 2, 2, 2);
        level.setBlock(pos, block.defaultBlockState(), 3);
        SignModule config = FunctionalModules.SIGN.get(level.getBlockState(pos));
        helper.assertTrue(config != null && config.lines.equals(List.of("Hello", "Second line")), "the sign config should read its lines");
        SignText module = FunctionalModules.SIGN_MODULE.get(level, pos);
        helper.assertTrue(module != null && module.lines.equals(List.of("Hello", "Second line")) && "red".equals(module.color), "placing a sign should attach its text");
        helper.assertTrue(!level.getBlockState(pos).hasBlockEntity(), "a sign block shouldn't need a block entity");
        helper.succeed();
    }
}
