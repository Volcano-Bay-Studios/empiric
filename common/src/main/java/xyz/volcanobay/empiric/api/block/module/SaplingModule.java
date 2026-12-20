package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.api.block.client.BlockModelHooks;
import xyz.volcanobay.empiric.core.data.Data;

import java.util.List;
import java.util.Set;

/**
 * Makes a data block a sapling, the way vanilla's saplings work. It adds the {@code stage} state. On random ticks in
 * enough light it first ripens and then grows the configured feature in its place, and bone meal does the same. It
 * survives on dirt and farmland. The block counts as a {@link SaplingBlock}.
 */
public class SaplingModule extends Module<TypeAttachment> implements BlockHooks, BlockModelHooks, BonemealRule {

    @Override
    public String renderType(DataBlock block) {
        return "cutout";
    }

    private static final VoxelShape SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 12.0, 14.0);

    /**
     * The id of the configured feature that grows, such as {@code minecraft:oak}.
     */
    @Data
    public String feature = "minecraft:oak";
    /**
     * The light the sapling needs above it to grow.
     */
    @Data(id = "min_light")
    public int minLight = 9;

    @Override
    public List<Property<?>> stateProperties() {
        return List.of(BlockStateProperties.STAGE);
    }

    @Override
    public Set<Class<?>> actsAs() {
        return Set.of(SaplingBlock.class);
    }

    @Override
    public void properties(BlockBehaviour.Properties properties) {
        properties.noCollission().noOcclusion().instabreak().pushReaction(PushReaction.DESTROY);
    }

    @Override
    public BlockState defaultState(BlockState state) {
        return state.setValue(BlockStateProperties.STAGE, 0);
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return Soil.isBushSoil(level.getBlockState(pos.below()));
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return Soil.breakWithoutSupport(state, level, pos);
    }

    @Override
    public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        return SHAPE;
    }

    @Override
    public boolean randomTicks(BlockState state, boolean ticks) {
        return true;
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getMaxLocalRawBrightness(pos.above()) >= minLight && random.nextInt(7) == 0) {
            advance(state, level, pos, random);
        }
    }

    @Override
    public boolean isBonemealTarget(BlockState state, LevelReader level, BlockPos pos) {
        return true;
    }

    @Override
    public boolean isBonemealSuccess(BlockState state, Level level, RandomSource random, BlockPos pos) {
        return level.random.nextFloat() < 0.45;
    }

    @Override
    public void performBonemeal(BlockState state, ServerLevel level, RandomSource random, BlockPos pos) {
        advance(state, level, pos, random);
    }

    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        JsonObject variants = new JsonObject();
        variants.add("", BlockModelHooks.variant(model, 0, 0, false));
        return BlockModelHooks.variants(variants);
    }

    private void advance(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(BlockStateProperties.STAGE) == 0) {
            level.setBlock(pos, state.cycle(BlockStateProperties.STAGE), 4);
            return;
        }
        ConfiguredFeature<?, ?> configured = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).get(ResourceLocation.parse(feature));
        if (configured == null) {
            return;
        }
        BlockState cleared = level.getFluidState(pos).createLegacyBlock();
        level.setBlock(pos, cleared, 4);
        if (configured.place(level, level.getChunkSource().getGenerator(), random, pos)) {
            if (level.getBlockState(pos) == cleared) {
                level.sendBlockUpdated(pos, state, cleared, 2);
            }
        } else {
            level.setBlock(pos, state, 4);
        }
    }
}
