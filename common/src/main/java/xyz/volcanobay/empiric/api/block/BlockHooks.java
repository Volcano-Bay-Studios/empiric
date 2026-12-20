package xyz.volcanobay.empiric.api.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.List;
import java.util.Set;

/**
 * A block type module implements this to take part in how a data block behaves. A data block asks each of its type
 * modules in order, so type modules combine, such as a slab that is also waterloggable and falls. Every method has a
 * default that leaves the block as it is, so a type module overrides only what it changes.
 *
 * <p>Methods that build a value get the value so far and return the new one ("folds"). Methods that only react are
 * called on every type module. Uses stop at the first type module that doesn't pass.
 *
 * <p>The state properties a type module adds are fixed when the block is registered. A type module added to a prototype
 * later only takes part once the block is rebuilt with it, so until then {@link BlockTypes} leaves out type modules
 * whose properties the block lacks.
 */
public interface BlockHooks {

    /**
     * The state properties the type module needs. Two type modules can share one property, such as {@code waterlogged}.
     */
    default List<Property<?>> stateProperties() {
        return List.of();
    }

    /**
     * Vanilla block classes the block counts as, for the places in vanilla that check a block's class, such as
     * {@code SlabBlock} or {@code DoorBlock}. See {@link BlockTypes#actsAs}.
     */
    default Set<Class<?>> actsAs() {
        return Set.of();
    }

    /**
     * Changes the block's properties before it is built, such as making it random tick or see through.
     */
    default void properties(BlockBehaviour.Properties properties) {
    }

    /**
     * Turns or moves the things in the block, such as the slots, ports and controls of a block thing, for a state.
     * The frame maps the block thing's pixels (0 to 16) to the block's pixels and starts as the turn the block's
     * {@code facing} gives. A type module can post-multiply it to turn the things further, or return a new matrix to
     * replace it. Type modules are asked in order, so each one gets the frame the one before it made.
     *
     * @param frame The frame so far, which the type module may change and return
     */
    default Matrix4f thingFrame(BlockState state, Matrix4f frame) {
        return frame;
    }

    default BlockState defaultState(BlockState state) {
        return state;
    }

    /**
     * The state to place, or null to refuse the placement.
     */
    @Nullable
    default BlockState placement(BlockState state, BlockPlaceContext context) {
        return state;
    }

    default void placedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
    }

    /**
     * The position of the core block of a structure that spans several positions, or {@code pos} for a block that is
     * not part of one.
     */
    default BlockPos corePos(BlockState state, BlockPos pos) {
        return pos;
    }

    default boolean canBeReplaced(BlockState state, BlockPlaceContext context, boolean replaceable) {
        return replaceable;
    }

    default boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return true;
    }

    default BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return state;
    }

    default VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        return shape;
    }

    default VoxelShape collisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        return shape;
    }

    default boolean useShapeForLightOcclusion(BlockState state, boolean use) {
        return use;
    }

    default boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos, boolean propagates) {
        return propagates;
    }

    default FluidState fluidState(BlockState state, FluidState fluid) {
        return fluid;
    }

    default BlockState rotate(BlockState state, Rotation rotation) {
        return state;
    }

    default BlockState mirror(BlockState state, Mirror mirror) {
        return state;
    }

    default boolean isPathfindable(BlockState state, PathComputationType type, boolean pathfindable) {
        return pathfindable;
    }

    default InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return InteractionResult.PASS;
    }

    default ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Nullable
    default MenuProvider menuProvider(BlockState state, Level level, BlockPos pos) {
        return null;
    }

    default void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
    }

    default void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
    }

    /**
     * The state actually broken, as when the lower half of a door breaks along with the upper.
     */
    default BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        return state;
    }

    default void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos neighborPos, boolean movedByPiston) {
    }

    default boolean randomTicks(BlockState state, boolean ticks) {
        return ticks;
    }

    default void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
    }

    default void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
    }

    default void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
    }

    default void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
    }

    default void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
    }

    /**
     * The fall damage multiplier so far, starting at 1. Return 0 for no damage.
     */
    default float fallDamage(Level level, BlockState state, BlockPos pos, Entity entity, float fallDistance, float multiplier) {
        return multiplier;
    }

    default boolean isSignalSource(BlockState state, boolean source) {
        return source;
    }

    default int signal(BlockState state, BlockGetter level, BlockPos pos, Direction direction, boolean direct, int power) {
        return power;
    }

    default boolean hasAnalogOutput(BlockState state, boolean has) {
        return has;
    }

    default int analogOutput(BlockState state, Level level, BlockPos pos, int output) {
        return output;
    }

    /**
     * The drops so far, from the loot table or the block itself.
     */
    default List<ItemStack> drops(BlockState state, List<ItemStack> drops) {
        return drops;
    }
}
