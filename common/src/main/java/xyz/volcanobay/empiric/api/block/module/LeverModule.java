package xyz.volcanobay.empiric.api.block.module;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.content.FacingFrames;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.api.block.client.BlockModelHooks;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

import java.util.List;
import java.util.Set;

/**
 * Makes a data block a lever, the way vanilla's lever works. It adds the {@code face}, {@code facing} and
 * {@code powered} states, toggles when used, powers its neighbours and the block it is attached to, and counts as a
 * {@link LeverBlock}. The model ids default to the block model and {@code _on} after it.
 */
public class LeverModule extends Module<TypeAttachment> implements BlockHooks, BlockModelHooks {

    private static final VoxelShape[] WALL = FacingFrames.horizontalBoxes(5.0, 4.0, 10.0, 11.0, 12.0, 16.0);
    private static final VoxelShape[] FLOOR = FacingFrames.horizontalBoxes(5.0, 0.0, 4.0, 11.0, 6.0, 12.0);
    private static final VoxelShape[] CEILING = FacingFrames.horizontalBoxes(5.0, 10.0, 4.0, 11.0, 16.0, 12.0);

    /**
     * The id of the sound played when the lever is pulled.
     */
    @Data(id = "click_sound")
    public String clickSound = "minecraft:block.lever.click";
    @Data(id = "on_model", optional = true)
    public String onModel;

    @Override
    public List<Property<?>> stateProperties() {
        return List.of(BlockStateProperties.ATTACH_FACE, BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.POWERED);
    }

    @Override
    public Set<Class<?>> actsAs() {
        return Set.of(LeverBlock.class);
    }

    @Override
    public void properties(BlockBehaviour.Properties properties) {
        properties.noCollission().noOcclusion().dynamicShape().pushReaction(PushReaction.DESTROY);
    }

    @Override
    public BlockState defaultState(BlockState state) {
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(BlockStateProperties.POWERED, false)
                .setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL);
    }

    @Nullable
    @Override
    public BlockState placement(BlockState state, BlockPlaceContext context) {
        return AttachedFaces.placement(state, context);
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return AttachedFaces.canSurvive(state, level, pos);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return AttachedFaces.updateShape(state, direction, level, pos);
    }

    @Override
    public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        VoxelShape[] shapes = switch (state.getValue(BlockStateProperties.ATTACH_FACE)) {
            case FLOOR -> FLOOR;
            case WALL -> WALL;
            case CEILING -> CEILING;
        };
        return shapes[facing.get2DDataValue()];
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            BlockState toggled = state.cycle(BlockStateProperties.POWERED);
            if (toggled.getValue(BlockStateProperties.POWERED)) {
                makeParticle(toggled, level, pos, 1.0F);
            }
            return InteractionResult.SUCCESS;
        }
        pull(state, level, pos, player);
        return InteractionResult.CONSUME;
    }

    /**
     * Toggles the lever at {@code pos}, with the sound and game event.
     *
     * @param player the one who pulls it, or null
     */
    public void pull(BlockState state, Level level, BlockPos pos, @Nullable Player player) {
        BlockState toggled = state.cycle(BlockStateProperties.POWERED);
        level.setBlock(pos, toggled, 3);
        updateNeighbours(toggled, level, pos);
        boolean powered = toggled.getValue(BlockStateProperties.POWERED);
        BlockSounds.play(player, level, pos, clickSound, 0.3F, powered ? 0.6F : 0.5F);
        level.gameEvent(player, powered ? GameEvent.BLOCK_ACTIVATE : GameEvent.BLOCK_DEACTIVATE, pos);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(BlockStateProperties.POWERED) && random.nextFloat() < 0.25F) {
            makeParticle(state, level, pos, 0.5F);
        }
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!movedByPiston && !state.is(newState.getBlock()) && state.getValue(BlockStateProperties.POWERED)) {
            updateNeighbours(state, level, pos);
        }
    }

    @Override
    public boolean isSignalSource(BlockState state, boolean source) {
        return true;
    }

    @Override
    public int signal(BlockState state, BlockGetter level, BlockPos pos, Direction direction, boolean direct, int power) {
        if (!state.getValue(BlockStateProperties.POWERED)) {
            return power;
        }
        if (direct && AttachedFaces.connected(state) != direction) {
            return power;
        }
        return 15;
    }

    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        return AttachedFaces.variants(model, BlockModelHooks.id(onModel, model, "_on"));
    }

    private static void updateNeighbours(BlockState state, Level level, BlockPos pos) {
        level.updateNeighborsAt(pos, state.getBlock());
        level.updateNeighborsAt(pos.relative(AttachedFaces.connected(state).getOpposite()), state.getBlock());
    }

    private static void makeParticle(BlockState state, LevelAccessor level, BlockPos pos, float alpha) {
        Direction direction = state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
        Direction connected = AttachedFaces.connected(state).getOpposite();
        double x = pos.getX() + 0.5 + 0.1 * direction.getStepX() + 0.2 * connected.getStepX();
        double y = pos.getY() + 0.5 + 0.1 * direction.getStepY() + 0.2 * connected.getStepY();
        double z = pos.getZ() + 0.5 + 0.1 * direction.getStepZ() + 0.2 * connected.getStepZ();
        level.addParticle(new DustParticleOptions(DustParticleOptions.REDSTONE_PARTICLE_COLOR, alpha), x, y, z, 0.0, 0.0, 0.0);
    }
}
