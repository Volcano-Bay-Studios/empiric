package xyz.volcanobay.empiric.api.block.module;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.ButtonBlock;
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
 * Makes a data block a button, the way vanilla's buttons work. It adds the {@code face}, {@code facing} and
 * {@code powered} states, stays pressed for a while after it is used, powers its neighbours and the block it is
 * attached to, and counts as a {@link ButtonBlock}. The model ids default to the block model and {@code _pressed}
 * after it.
 */
public class ButtonModule extends Module<TypeAttachment> implements BlockHooks, BlockModelHooks {

    private static final VoxelShape[] CEILING = FacingFrames.horizontalBoxes(5.0, 14.0, 6.0, 11.0, 16.0, 10.0);
    private static final VoxelShape[] FLOOR = FacingFrames.horizontalBoxes(5.0, 0.0, 6.0, 11.0, 2.0, 10.0);
    private static final VoxelShape[] WALL = FacingFrames.horizontalBoxes(5.0, 6.0, 14.0, 11.0, 10.0, 16.0);
    private static final VoxelShape[] PRESSED_CEILING = FacingFrames.horizontalBoxes(5.0, 15.0, 6.0, 11.0, 16.0, 10.0);
    private static final VoxelShape[] PRESSED_FLOOR = FacingFrames.horizontalBoxes(5.0, 0.0, 6.0, 11.0, 1.0, 10.0);
    private static final VoxelShape[] PRESSED_WALL = FacingFrames.horizontalBoxes(5.0, 6.0, 15.0, 11.0, 10.0, 16.0);

    /**
     * How many ticks the button stays pressed. Vanilla uses 30 for wooden buttons and 20 for stone ones.
     */
    @Data
    public int ticks = 20;
    /**
     * Whether arrows that touch the button press it.
     */
    @Data
    public boolean arrows = false;
    /**
     * The id of the sound played when the button is pressed.
     */
    @Data(id = "on_sound")
    public String onSound = "minecraft:block.stone_button.click_on";
    /**
     * The id of the sound played when the button pops back out.
     */
    @Data(id = "off_sound")
    public String offSound = "minecraft:block.stone_button.click_off";
    @Data(id = "pressed_model", optional = true)
    public String pressedModel;

    @Override
    public List<Property<?>> stateProperties() {
        return List.of(BlockStateProperties.ATTACH_FACE, BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.POWERED);
    }

    @Override
    public Set<Class<?>> actsAs() {
        return Set.of(ButtonBlock.class);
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
        boolean pressed = state.getValue(BlockStateProperties.POWERED);
        VoxelShape[] shapes = switch (state.getValue(BlockStateProperties.ATTACH_FACE)) {
            case FLOOR -> pressed ? PRESSED_FLOOR : FLOOR;
            case WALL -> pressed ? PRESSED_WALL : WALL;
            case CEILING -> pressed ? PRESSED_CEILING : CEILING;
        };
        return shapes[facing.get2DDataValue()];
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (state.getValue(BlockStateProperties.POWERED)) {
            return InteractionResult.CONSUME;
        }
        press(state, level, pos, player);
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    /**
     * Presses the button at {@code pos}, with the sound and game event. It pops back out after {@link #ticks}.
     *
     * @param player the one who presses it, or null
     */
    public void press(BlockState state, Level level, BlockPos pos, @Nullable Player player) {
        level.setBlock(pos, state.setValue(BlockStateProperties.POWERED, true), 3);
        updateNeighbours(state, level, pos);
        level.scheduleTick(pos, state.getBlock(), Math.max(1, ticks));
        BlockSounds.play(player, level, pos, onSound, 1.0F, 1.0F);
        level.gameEvent(player, GameEvent.BLOCK_ACTIVATE, pos);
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
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(BlockStateProperties.POWERED)) {
            checkPressed(state, level, pos);
        }
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (!level.isClientSide() && arrows && !state.getValue(BlockStateProperties.POWERED)) {
            checkPressed(state, level, pos);
        }
    }

    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        return AttachedFaces.variants(model, BlockModelHooks.id(pressedModel, model, "_pressed"));
    }

    private void checkPressed(BlockState state, Level level, BlockPos pos) {
        AbstractArrow arrow = null;
        if (arrows) {
            List<AbstractArrow> found = level.getEntitiesOfClass(AbstractArrow.class, state.getShape(level, pos).bounds().move(pos));
            arrow = found.isEmpty() ? null : found.get(0);
        }
        boolean pressed = arrow != null;
        boolean wasPressed = state.getValue(BlockStateProperties.POWERED);
        if (pressed != wasPressed) {
            level.setBlock(pos, state.setValue(BlockStateProperties.POWERED, pressed), 3);
            updateNeighbours(state, level, pos);
            BlockSounds.play(null, level, pos, pressed ? onSound : offSound, 1.0F, 1.0F);
            level.gameEvent(arrow, pressed ? GameEvent.BLOCK_ACTIVATE : GameEvent.BLOCK_DEACTIVATE, pos);
        }
        if (pressed) {
            level.scheduleTick(pos, state.getBlock(), Math.max(1, ticks));
        }
    }

    private static void updateNeighbours(BlockState state, Level level, BlockPos pos) {
        level.updateNeighborsAt(pos, state.getBlock());
        level.updateNeighborsAt(pos.relative(AttachedFaces.connected(state).getOpposite()), state.getBlock());
    }
}
