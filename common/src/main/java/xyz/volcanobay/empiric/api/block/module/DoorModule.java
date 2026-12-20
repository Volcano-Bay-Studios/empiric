package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.content.FacingFrames;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.api.block.BlockTypes;
import xyz.volcanobay.empiric.api.block.client.BlockModelHooks;
import xyz.volcanobay.empiric.core.data.Data;

import java.util.List;
import java.util.Set;

/**
 * Makes a data block a two block high door, the way vanilla's door blocks work. It adds the {@code half},
 * {@code facing}, {@code open}, {@code hinge} and {@code powered} states, places both halves, breaks them together,
 * opens by hand and by redstone, and counts as a {@link DoorBlock}. The model ids default to the block model with
 * {@code _bottom_left}, {@code _bottom_hingeLeftopen}, {@code _bottom_right}, {@code _bottom_right_open} and the same
 * with {@code _top}.
 */
public class DoorModule extends Module<TypeAttachment> implements BlockHooks, BlockModelHooks {

    @Override
    public String renderType(DataBlock block) {
        return "cutout";
    }

    private static final VoxelShape[] SHAPES = FacingFrames.horizontalBoxes(0.0, 0.0, 13.0, 16.0, 16.0, 16.0);

    /**
     * Whether a player opens the door by using it. Turn it off for doors that only redstone opens, like iron doors.
     */
    @Data(id = "opens_by_hand")
    public boolean opensByHand = true;
    /**
     * The id of the sound played when the door opens.
     */
    @Data(id = "open_sound")
    public String openSound = "minecraft:block.wooden_door.open";
    /**
     * The id of the sound played when the door closes.
     */
    @Data(id = "close_sound")
    public String closeSound = "minecraft:block.wooden_door.close";
    @Data(id = "bottom_left", optional = true)
    public String bottomLeft;
    @Data(id = "bottom_hingeLeftopen", optional = true)
    public String bottomLeftOpen;
    @Data(id = "bottom_right", optional = true)
    public String bottomRight;
    @Data(id = "bottom_right_open", optional = true)
    public String bottomRightOpen;
    @Data(id = "top_left", optional = true)
    public String topLeft;
    @Data(id = "top_hingeLeftopen", optional = true)
    public String topLeftOpen;
    @Data(id = "top_right", optional = true)
    public String topRight;
    @Data(id = "top_right_open", optional = true)
    public String topRightOpen;

    /**
     * Whether the door state is open.
     */
    public boolean isOpen(BlockState state) {
        return state.getValue(BlockStateProperties.OPEN);
    }

    /**
     * Opens or closes the door at {@code pos}, with the sound and game event, if it isn't already so.
     *
     * @param entity the one who does it, or null
     */
    public void setOpen(@Nullable Entity entity, Level level, BlockState state, BlockPos pos, boolean open) {
        if (state.getValue(BlockStateProperties.OPEN) == open) {
            return;
        }
        level.setBlock(pos, state.setValue(BlockStateProperties.OPEN, open), 10);
        BlockSounds.open(entity, level, pos, open, openSound, closeSound);
    }

    @Override
    public List<Property<?>> stateProperties() {
        return List.of(BlockStateProperties.DOUBLE_BLOCK_HALF, BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.OPEN,
                BlockStateProperties.DOOR_HINGE, BlockStateProperties.POWERED);
    }

    @Override
    public Set<Class<?>> actsAs() {
        return Set.of(DoorBlock.class);
    }

    @Override
    public void properties(BlockBehaviour.Properties properties) {
        properties.noOcclusion().dynamicShape();
    }

    @Override
    public BlockState defaultState(BlockState state) {
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(BlockStateProperties.OPEN, false)
                .setValue(BlockStateProperties.DOOR_HINGE, DoorHingeSide.LEFT)
                .setValue(BlockStateProperties.POWERED, false)
                .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER);
    }

    @Override
    public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        Direction direction = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        boolean closed = !state.getValue(BlockStateProperties.OPEN);
        boolean right = state.getValue(BlockStateProperties.DOOR_HINGE) == DoorHingeSide.RIGHT;
        return SHAPES[(closed ? direction : right ? direction.getCounterClockWise() : direction.getClockWise()).get2DDataValue()];
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        DoubleBlockHalf half = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF);
        if (direction.getAxis() != Direction.Axis.Y || half == DoubleBlockHalf.LOWER != (direction == Direction.UP)) {
            if (half == DoubleBlockHalf.LOWER && direction == Direction.DOWN && !state.canSurvive(level, pos)) {
                return Blocks.AIR.defaultBlockState();
            }
            return state;
        }
        if (BlockTypes.actsAs(neighbor, DoorBlock.class) && neighbor.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) != half) {
            return neighbor.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, half);
        }
        return Blocks.AIR.defaultBlockState();
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && (player.isCreative() || !player.hasCorrectToolForDrops(state))
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            BlockPos below = pos.below();
            BlockState lower = level.getBlockState(below);
            if (lower.is(state.getBlock()) && lower.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER) {
                BlockState replacement = lower.getFluidState().is(Fluids.WATER) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
                level.setBlock(below, replacement, 35);
                level.levelEvent(player, 2001, below, Block.getId(lower));
            }
        }
        return state;
    }

    @Override
    public List<ItemStack> drops(BlockState state, List<ItemStack> drops) {
        if (state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            return List.of();
        }
        return drops;
    }

    @Override
    public boolean isPathfindable(BlockState state, PathComputationType type, boolean pathfindable) {
        return (type == PathComputationType.LAND || type == PathComputationType.AIR) && state.getValue(BlockStateProperties.OPEN);
    }

    @Nullable
    @Override
    public BlockState placement(BlockState state, BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (pos.getY() >= level.getMaxBuildHeight() - 1 || !level.getBlockState(pos.above()).canBeReplaced(context)) {
            return null;
        }
        boolean powered = level.hasNeighborSignal(pos) || level.hasNeighborSignal(pos.above());
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING, context.getHorizontalDirection())
                .setValue(BlockStateProperties.DOOR_HINGE, hinge(context))
                .setValue(BlockStateProperties.POWERED, powered)
                .setValue(BlockStateProperties.OPEN, powered)
                .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER);
    }

    @Override
    public void placedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        level.setBlock(pos.above(), state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), 3);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!opensByHand) {
            return InteractionResult.PASS;
        }
        BlockState toggled = state.cycle(BlockStateProperties.OPEN);
        level.setBlock(pos, toggled, 10);
        BlockSounds.open(player, level, pos, toggled.getValue(BlockStateProperties.OPEN), openSound, closeSound);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos neighborPos, boolean movedByPiston) {
        Direction other = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN;
        boolean powered = level.hasNeighborSignal(pos) || level.hasNeighborSignal(pos.relative(other));
        if (state.getBlock() != neighbor) {
            BlockSounds.power(state, level, pos, powered, openSound, closeSound);
        }
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos below = pos.below();
        BlockState support = level.getBlockState(below);
        if (state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER) {
            return support.isFaceSturdy(level, below, Direction.UP);
        }
        return support.is(state.getBlock());
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) {
            return state;
        }
        return state.cycle(BlockStateProperties.DOOR_HINGE);
    }

    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        JsonObject variants = new JsonObject();
        for (DoubleBlockHalf half : DoubleBlockHalf.values()) {
            String part = half == DoubleBlockHalf.LOWER ? "_bottom" : "_top";
            String left = BlockModelHooks.id(half == DoubleBlockHalf.LOWER ? bottomLeft : topLeft, model, part + "_left");
            String leftOpen = BlockModelHooks.id(half == DoubleBlockHalf.LOWER ? bottomLeftOpen : topLeftOpen, model, part + "_hingeLeftopen");
            String right = BlockModelHooks.id(half == DoubleBlockHalf.LOWER ? bottomRight : topRight, model, part + "_right");
            String rightOpen = BlockModelHooks.id(half == DoubleBlockHalf.LOWER ? bottomRightOpen : topRightOpen, model, part + "_right_open");
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                int base = switch (facing) {
                    case SOUTH -> 90;
                    case WEST -> 180;
                    case NORTH -> 270;
                    default -> 0;
                };
                String prefix = "facing=" + facing.getSerializedName() + ",half=" + half.getSerializedName();
                variants.add(prefix + ",hinge=left,open=false", BlockModelHooks.variant(left, 0, base, false));
                variants.add(prefix + ",hinge=right,open=false", BlockModelHooks.variant(right, 0, base, false));
                variants.add(prefix + ",hinge=left,open=true", BlockModelHooks.variant(rightOpen, 0, (base + 90) % 360, false));
                variants.add(prefix + ",hinge=right,open=true", BlockModelHooks.variant(leftOpen, 0, (base + 270) % 360, false));
            }
        }
        return BlockModelHooks.variants(variants);
    }

    private static DoorHingeSide hinge(BlockPlaceContext context) {
        BlockGetter level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction direction = context.getHorizontalDirection();
        BlockPos above = pos.above();
        Direction counterClockWise = direction.getCounterClockWise();
        BlockPos leftPos = pos.relative(counterClockWise);
        BlockState left = level.getBlockState(leftPos);
        BlockPos leftAbovePos = above.relative(counterClockWise);
        BlockState leftAbove = level.getBlockState(leftAbovePos);
        Direction clockWise = direction.getClockWise();
        BlockPos rightPos = pos.relative(clockWise);
        BlockState right = level.getBlockState(rightPos);
        BlockPos rightAbovePos = above.relative(clockWise);
        BlockState rightAbove = level.getBlockState(rightAbovePos);
        int solid = (left.isCollisionShapeFullBlock(level, leftPos) ? -1 : 0)
                + (leftAbove.isCollisionShapeFullBlock(level, leftAbovePos) ? -1 : 0)
                + (right.isCollisionShapeFullBlock(level, rightPos) ? 1 : 0)
                + (rightAbove.isCollisionShapeFullBlock(level, rightAbovePos) ? 1 : 0);
        boolean leftDoor = BlockTypes.actsAs(left, DoorBlock.class) && left.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER;
        boolean rightDoor = BlockTypes.actsAs(right, DoorBlock.class) && right.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER;
        if ((!leftDoor || rightDoor) && solid <= 0) {
            if ((!rightDoor || leftDoor) && solid >= 0) {
                int stepX = direction.getStepX();
                int stepZ = direction.getStepZ();
                Vec3 click = context.getClickLocation();
                double x = click.x - pos.getX();
                double z = click.z - pos.getZ();
                boolean hingeLeft = (stepX >= 0 || !(z < 0.5)) && (stepX <= 0 || !(z > 0.5)) && (stepZ >= 0 || !(x > 0.5)) && (stepZ <= 0 || !(x < 0.5));
                return hingeLeft ? DoorHingeSide.LEFT : DoorHingeSide.RIGHT;
            }
            return DoorHingeSide.LEFT;
        }
        return DoorHingeSide.RIGHT;
    }
}
