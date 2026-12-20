package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.content.FacingFrames;
import xyz.volcanobay.empiric.api.part.PartItem;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.PartTypes;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.api.part.module.Slots;
import xyz.volcanobay.empiric.api.thing.BlockThings;
import xyz.volcanobay.empiric.api.thing.Pose;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.Things;
import xyz.volcanobay.empiric.platform.Platform;
import xyz.volcanobay.empiric.platform.Registrar;

import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class BlockFrameGameTests {

    private static final DirectionProperty FACING = DirectionProperty.create("facing");
    private static final float EPSILON = 1.0E-3f;

    private static PartType HOLDER;
    private static PartType CHILD;
    private static Supplier<Block> TURNING_BLOCK;
    private static Supplier<Block> SHIFTED_BLOCK;
    private static Supplier<Block> PLAIN_BLOCK;

    private BlockFrameGameTests() {
    }

    static void bootstrap() {
        Registrar<Item> items = Platform.registrar(Registries.ITEM);
        Registrar<Block> blocks = Platform.registrar(Registries.BLOCK);
        Supplier<Item> childItem = items.register("test_frame_child", () -> new PartItem(() -> CHILD, new Item.Properties()));
        CHILD = PartTypes.register(PartType.builder(id("test_frame_child"), 2, 2, 2).item(childItem).build());
        SlotSpec socket = new SlotSpec();
        socket.id = "socket";
        socket.accepts.add("empiric:test_frame_child");
        socket.x = 2;
        socket.y = 3;
        socket.z = 4;
        Slots slots = new Slots();
        slots.slots.add(socket);
        HOLDER = PartTypes.register(PartType.builder(id("test_frame_holder"), 16, 16, 16).with(PartModules.SLOTS, slots).build());
        TURNING_BLOCK = blocks.register("test_frame_turning", () -> new FacingBlock());
        SHIFTED_BLOCK = blocks.register("test_frame_shifted", () -> new FacingBlock());
        PLAIN_BLOCK = blocks.register("test_frame_plain", () -> new Block(BlockBehaviour.Properties.of()));
        items.register("test_frame_turning", () -> new BlockItem(TURNING_BLOCK.get(), new Item.Properties()));
        items.register("test_frame_shifted", () -> new BlockItem(SHIFTED_BLOCK.get(), new Item.Properties()));
        items.register("test_frame_plain", () -> new BlockItem(PLAIN_BLOCK.get(), new Item.Properties()));
        BlockThings.register(TURNING_BLOCK, HOLDER, state -> FacingFrames.frame(state.getValue(FACING)));
        BlockThings.register(SHIFTED_BLOCK, HOLDER, state -> FacingFrames.frame(state.getValue(FACING)).translate(0, 0, 1));
        BlockThings.register(PLAIN_BLOCK, HOLDER);
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("block_frame_facing_turns_socket", BlockFrameGameTests::facingTurnsSocket),
                test.apply("block_frame_all_facings", BlockFrameGameTests::allFacings),
                test.apply("block_frame_post_multiplies", BlockFrameGameTests::postMultiplies),
                test.apply("block_frame_identity_unchanged", BlockFrameGameTests::identityUnchanged));
    }

    private static void facingTurnsSocket(GameTestHelper helper) {
        Vector3f up = socketPixels(helper, TURNING_BLOCK.get(), Direction.UP, new BlockPos(1, 1, 1));
        helper.assertTrue(near(up, 2, 3, 4), "an upward block should keep the socket where it is, got " + up);
        Vector3f north = socketPixels(helper, TURNING_BLOCK.get(), Direction.NORTH, new BlockPos(3, 1, 1));
        helper.assertTrue(near(north, 2, 4, 13), "a north block should turn the socket about the centre like its model, got " + north);
        Vector3f turned = FacingFrames.frame(Direction.NORTH).transformPosition(2, 3, 4, new Vector3f());
        helper.assertTrue(near(north, turned.x, turned.y, turned.z), "the socket should be the upward position turned by the facing, got " + north);
        helper.succeed();
    }

    private static void allFacings(GameTestHelper helper) {
        int x = 0;
        for (Direction facing : Direction.values()) {
            Vector3f pixels = socketPixels(helper, TURNING_BLOCK.get(), facing, new BlockPos(x, 1, 3));
            Vector3f expected = FacingFrames.frame(facing).transformPosition(2, 3, 4, new Vector3f());
            helper.assertTrue(near(pixels, expected.x, expected.y, expected.z), facing + " put the socket at " + pixels + " instead of " + expected);
            x++;
        }
        helper.succeed();
    }

    private static void postMultiplies(GameTestHelper helper) {
        Vector3f shifted = socketPixels(helper, SHIFTED_BLOCK.get(), Direction.NORTH, new BlockPos(1, 1, 1));
        Vector3f turned = FacingFrames.frame(Direction.NORTH).transformPosition(2, 3, 5, new Vector3f());
        helper.assertTrue(near(shifted, turned.x, turned.y, turned.z), "the shift should come after the facing turn, got " + shifted);
        helper.assertTrue(!near(shifted, 2, 4, 13), "the shift wasn't applied, got " + shifted);
        helper.succeed();
    }

    private static void identityUnchanged(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlock(pos, PLAIN_BLOCK.get().defaultBlockState(), Block.UPDATE_ALL);
        Matrix4f frame = BlockThings.frame(level.getBlockState(pos));
        helper.assertTrue(frame.equals(new Matrix4f(), EPSILON), "a block without a frame should keep the identity, got " + frame);
        helper.assertTrue(BlockThings.frame(Blocks.STONE.defaultBlockState()).equals(new Matrix4f(), EPSILON), "a block that is no thing should get the identity");
        Vector3f pixels = socketChild(helper, pos).toRootPixels().transformPosition(new Vector3f());
        helper.assertTrue(near(pixels, 2, 3, 4), "the socket should stay put, got " + pixels);
        helper.succeed();
    }

    private static Vector3f socketPixels(GameTestHelper helper, Block block, Direction facing, BlockPos relative) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(relative);
        level.setBlock(pos, block.defaultBlockState().setValue(FACING, facing), Block.UPDATE_ALL);
        return socketChild(helper, pos).toRootPixels().transformPosition(new Vector3f());
    }

    private static Thing socketChild(GameTestHelper helper, BlockPos pos) {
        Thing holder = BlockThings.find(helper.getLevel(), pos);
        helper.assertTrue(holder != null, "no block thing at " + pos);
        Thing child = new Thing(UUID.randomUUID(), CHILD, CHILD.newStack());
        helper.assertTrue(Things.insert(holder, child, "socket", Pose.IDENTITY), "the child should go in the socket");
        return child;
    }

    private static boolean near(Vector3f point, float x, float y, float z) {
        return Math.abs(point.x - x) < EPSILON && Math.abs(point.y - y) < EPSILON && Math.abs(point.z - z) < EPSILON;
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Empiric.MODID, path);
    }

    private static final class FacingBlock extends Block {

        FacingBlock() {
            super(BlockBehaviour.Properties.of());
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING);
        }
    }
}
