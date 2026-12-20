package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.network.NetworkType;
import xyz.volcanobay.empiric.api.network.SpatialNetworkable;
import xyz.volcanobay.empiric.api.oct.OctBlock;
import xyz.volcanobay.empiric.api.oct.OctBlockEntity;
import xyz.volcanobay.empiric.api.oct.OctMultiblock;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.SelfSpec;
import xyz.volcanobay.empiric.platform.Platform;
import xyz.volcanobay.empiric.platform.Registrar;

import java.util.List;
import java.util.function.Supplier;

public final class EmpiricTestBlocks {

    public static Supplier<TestOctBlock> TEST_OCT;
    public static Supplier<OctBlock> PLAIN_OCT;
    public static Supplier<TestPipeOct> PIPE;
    public static Supplier<TestMultiblock> MULTIBLOCK;
    public static Supplier<TestPipeBlock> PIPE_BLOCK;
    public static Supplier<Block> THING_BLOCK;

    private EmpiricTestBlocks() {
    }

    public static void bootstrap() {
        Registrar<Block> blocks = Platform.registrar(Registries.BLOCK);
        TEST_OCT = blocks.register("test_oct", () -> new TestOctBlock(BlockBehaviour.Properties.of()));
        PLAIN_OCT = blocks.register("test_plain_oct", () -> new OctBlock(BlockBehaviour.Properties.of()));
        PIPE = blocks.register("test_pipe", () -> new TestPipeOct(BlockBehaviour.Properties.of()));
        MULTIBLOCK = blocks.register("test_multiblock", () -> new TestMultiblock(BlockBehaviour.Properties.of()));
        PIPE_BLOCK = blocks.register("test_pipe_block", () -> new TestPipeBlock(BlockBehaviour.Properties.of()));
        THING_BLOCK = blocks.register("test_thing_block", () -> new Block(BlockBehaviour.Properties.of()));
    }

    public static void parts() {
        PartGameTests.bootstrap();
        ThingGameTests.bootstrap();
        BehaviorGameTests.bootstrap();
        NodeGameTests.bootstrap();
        ActionGameTests.bootstrap();
        SlotExtensionGameTests.bootstrap();
        BlockFrameGameTests.bootstrap();
    }

    public static class TestOctBlock extends OctBlock {

        public TestOctBlock(Properties properties) {
            super(properties);
        }

        @Override
        public @Nullable Class<? extends OctBlockEntity> getOctEntityType() {
            return TestOctEntity.class;
        }

        @Override
        public @Nullable OctBlockEntity createOctEntity(BlockPos pos, int octant, BlockState state) {
            return new TestOctEntity(pos, octant, state);
        }

        public static int removed;
        public static int neighborChanges;
        public static @Nullable net.minecraft.world.InteractionHand lastHand;

        @Override
        public void onRemove(BlockState state, xyz.volcanobay.empiric.api.oct.OctLevel octLevel, net.minecraft.world.level.Level level, BlockPos pos, int octant, BlockState newState) {
            removed++;
        }

        @Override
        public void neighborChanged(BlockState state, xyz.volcanobay.empiric.api.oct.OctLevel octLevel, net.minecraft.world.level.Level level, BlockPos pos, int octant, Block neighborBlock, BlockPos neighborPos) {
            neighborChanges++;
        }

        /**
         * Has no collision, so it can be walked through, but it is still selectable.
         */
        @Override
        public net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(BlockState state, xyz.volcanobay.empiric.api.oct.OctGetter level, BlockPos pos, int octant, net.minecraft.world.phys.shapes.CollisionContext context) {
            return net.minecraft.world.phys.shapes.Shapes.empty();
        }

        @Override
        public net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, xyz.volcanobay.empiric.api.oct.OctLevel level, BlockPos pos, int octant, net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand, net.minecraft.world.phys.BlockHitResult hitResult) {
            lastHand = hand;
            return net.minecraft.world.ItemInteractionResult.SUCCESS;
        }
    }

    public static class TestPipeOct extends OctBlock implements SpatialNetworkable {

        public TestPipeOct(Properties properties) {
            super(properties);
        }

        @Override
        public List<NetworkType<?>> spatialNetworks() {
            return List.of(EmpiricTestModules.PIPES);
        }
    }

    public static class TestPipeBlock extends Block implements SpatialNetworkable {

        public TestPipeBlock(Properties properties) {
            super(properties);
        }

        @Override
        public List<NetworkType<?>> spatialNetworks() {
            return List.of(EmpiricTestModules.PIPES);
        }
    }

    public static class TestMultiblock extends Block implements OctMultiblock {

        private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 24, 16);

        public TestMultiblock(Properties properties) {
            super(properties);
        }

        @Override
        public VoxelShape getMultiblockShape(BlockState state, BlockGetter level, BlockPos pos) {
            return SHAPE;
        }
    }

    public static class TestOctEntity extends OctBlockEntity {

        public int ticks;

        public TestOctEntity(BlockPos worldPosition, int octantPosition, BlockState blockState) {
            super(worldPosition, octantPosition, blockState);
        }

        @Override
        public boolean isTicked() {
            return true;
        }

        @Override
        public void tick() {
            ticks++;
        }
    }

    @SelfSpec
    public static class TestSelfEntity extends BlockEntity {

        @Data
        public int energy;
        @Data
        public String label = "";

        public TestSelfEntity(BlockPos pos, BlockState state) {
            super(BlockEntityType.CHEST, pos, state);
        }
    }

    @SelfSpec
    public static class TestEditEntity extends BlockEntity implements xyz.volcanobay.empiric.api.module.SelfNetworkBehavior {

        @Data(clientMutable = true)
        public int level;
        @Data(clientMutable = true)
        public int locked;
        public final java.util.List<String> updated = new java.util.ArrayList<>();

        public TestEditEntity(BlockPos pos, BlockState state) {
            super(BlockEntityType.CHEST, pos, state);
        }

        @Override
        public boolean acceptClientUpdate(net.minecraft.server.level.ServerPlayer player, String field) {
            return !field.equals("locked");
        }

        @Override
        public void onClientUpdate(net.minecraft.server.level.ServerPlayer player, String field) {
            updated.add(field);
            if (field.equals("level")) {
                level = Math.min(level, 10);
            }
        }
    }
}
