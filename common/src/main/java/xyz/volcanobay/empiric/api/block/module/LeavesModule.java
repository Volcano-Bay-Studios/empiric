package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ParticleUtils;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.PushReaction;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.api.block.client.BlockModelHooks;
import xyz.volcanobay.empiric.core.data.Data;

import java.util.List;
import java.util.Set;

/**
 * Makes a data block leaves, the way vanilla's leaves work. It adds the {@code distance}, {@code persistent} and
 * {@code waterlogged} states. The distance counts blocks to the nearest log (a block in {@code #minecraft:logs}), and
 * leaves that stay far from every log and weren't placed by a player decay. Vanilla's leaves and data leaves count
 * each other through their distance. The block counts as a {@link LeavesBlock} and is drawn cutout.
 */
public class LeavesModule extends Module<TypeAttachment> implements BlockHooks, BlockModelHooks {

    @Override
    public String renderType(DataBlock block) {
        return "cutout_mipped";
    }

    /**
     * Whether the leaves decay when far from a log. When false they never decay.
     */
    @Data
    public boolean decays = true;

    @Override
    public List<Property<?>> stateProperties() {
        return List.of(BlockStateProperties.DISTANCE, BlockStateProperties.PERSISTENT, BlockStateProperties.WATERLOGGED);
    }

    @Override
    public Set<Class<?>> actsAs() {
        return Set.of(LeavesBlock.class);
    }

    @Override
    public void properties(BlockBehaviour.Properties properties) {
        properties.noOcclusion().isSuffocating((state, level, pos) -> false).isViewBlocking((state, level, pos) -> false)
                .isRedstoneConductor((state, level, pos) -> false).pushReaction(PushReaction.DESTROY);
    }

    @Override
    public BlockState defaultState(BlockState state) {
        return state.setValue(BlockStateProperties.DISTANCE, 7).setValue(BlockStateProperties.PERSISTENT, false).setValue(BlockStateProperties.WATERLOGGED, false);
    }

    @Nullable
    @Override
    public BlockState placement(BlockState state, BlockPlaceContext context) {
        BlockState placed = state.setValue(BlockStateProperties.PERSISTENT, true);
        return updateDistance(placed, context.getLevel(), context.getClickedPos());
    }

    @Override
    public boolean randomTicks(BlockState state, boolean ticks) {
        return decays && decaying(state);
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (decays && decaying(state)) {
            Block.dropResources(state, level, pos);
            level.removeBlock(pos, false);
        }
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.setBlock(pos, updateDistance(state, level, pos), 3);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        int distance = distanceAt(neighbor) + 1;
        if (distance != 1 || state.getValue(BlockStateProperties.DISTANCE) != distance) {
            level.scheduleTick(pos, state.getBlock(), 1);
        }
        return state;
    }

    @Override
    public boolean useShapeForLightOcclusion(BlockState state, boolean use) {
        return false;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (level.isRainingAt(pos.above()) && random.nextInt(15) == 1) {
            BlockPos below = pos.below();
            BlockState belowState = level.getBlockState(below);
            if (!belowState.canOcclude() || !belowState.isFaceSturdy(level, below, Direction.UP)) {
                ParticleUtils.spawnParticleBelow(level, pos, random, ParticleTypes.DRIPPING_WATER);
            }
        }
    }

    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        JsonObject variants = new JsonObject();
        variants.add("", BlockModelHooks.variant(model, 0, 0, false));
        return BlockModelHooks.variants(variants);
    }

    private static boolean decaying(BlockState state) {
        return !state.getValue(BlockStateProperties.PERSISTENT) && state.getValue(BlockStateProperties.DISTANCE) == 7;
    }

    private static int distanceAt(BlockState neighbor) {
        return LeavesBlock.getOptionalDistanceAt(neighbor).orElse(7);
    }

    private static BlockState updateDistance(BlockState state, LevelAccessor level, BlockPos pos) {
        int distance = 7;
        BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
        for (Direction direction : Direction.values()) {
            neighbor.setWithOffset(pos, direction);
            distance = Math.min(distance, distanceAt(level.getBlockState(neighbor)) + 1);
            if (distance == 1) {
                break;
            }
        }
        return state.setValue(BlockStateProperties.DISTANCE, distance);
    }
}
