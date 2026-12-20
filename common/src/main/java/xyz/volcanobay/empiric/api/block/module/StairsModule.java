package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.api.block.BlockTypes;
import xyz.volcanobay.empiric.api.block.client.BlockModelHooks;
import xyz.volcanobay.empiric.core.data.Data;

import java.util.List;
import java.util.Set;

/**
 * Makes a data block a stair, the way vanilla's stair blocks work. It adds the {@code facing}, {@code half},
 * {@code shape} and {@code waterlogged} states, turns into corners next to other stairs, and counts as a
 * {@link StairBlock}, so vanilla stairs join up with it too. The prototype's block model is the straight stair, and
 * the corner models default to that with {@code _inner} and {@code _outer}.
 */
public class StairsModule extends Module<TypeAttachment> implements BlockHooks, BlockModelHooks {

    private static final VoxelShape TOP_SLAB = Block.box(0.0, 8.0, 0.0, 16.0, 16.0, 16.0);
    private static final VoxelShape BOTTOM_SLAB = Block.box(0.0, 0.0, 0.0, 16.0, 8.0, 16.0);
    private static final VoxelShape OCTET_NNN = Block.box(0.0, 0.0, 0.0, 8.0, 8.0, 8.0);
    private static final VoxelShape OCTET_NNP = Block.box(0.0, 0.0, 8.0, 8.0, 8.0, 16.0);
    private static final VoxelShape OCTET_NPN = Block.box(0.0, 8.0, 0.0, 8.0, 16.0, 8.0);
    private static final VoxelShape OCTET_NPP = Block.box(0.0, 8.0, 8.0, 8.0, 16.0, 16.0);
    private static final VoxelShape OCTET_PNN = Block.box(8.0, 0.0, 0.0, 16.0, 8.0, 8.0);
    private static final VoxelShape OCTET_PNP = Block.box(8.0, 0.0, 8.0, 16.0, 8.0, 16.0);
    private static final VoxelShape OCTET_PPN = Block.box(8.0, 8.0, 0.0, 16.0, 16.0, 8.0);
    private static final VoxelShape OCTET_PPP = Block.box(8.0, 8.0, 8.0, 16.0, 16.0, 16.0);
    private static final VoxelShape[] TOP_SHAPES = makeShapes(TOP_SLAB, OCTET_NNN, OCTET_PNN, OCTET_NNP, OCTET_PNP);
    private static final VoxelShape[] BOTTOM_SHAPES = makeShapes(BOTTOM_SLAB, OCTET_NPN, OCTET_PPN, OCTET_NPP, OCTET_PPP);
    private static final int[] SHAPE_BY_STATE = new int[]{12, 5, 3, 10, 14, 13, 7, 11, 13, 7, 11, 14, 8, 4, 1, 2, 4, 1, 2, 8};

    /**
     * The model of an inner corner, or the block model with {@code _inner} if not set.
     */
    @Data(optional = true)
    public String inner;
    /**
     * The model of an outer corner, or the block model with {@code _outer} if not set.
     */
    @Data(optional = true)
    public String outer;

    @Override
    public List<Property<?>> stateProperties() {
        return List.of(BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.HALF, BlockStateProperties.STAIRS_SHAPE, BlockStateProperties.WATERLOGGED);
    }

    @Override
    public Set<Class<?>> actsAs() {
        return Set.of(StairBlock.class);
    }

    @Override
    public void properties(BlockBehaviour.Properties properties) {
        properties.dynamicShape();
    }

    @Override
    public BlockState defaultState(BlockState state) {
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(BlockStateProperties.HALF, Half.BOTTOM)
                .setValue(BlockStateProperties.STAIRS_SHAPE, StairsShape.STRAIGHT)
                .setValue(BlockStateProperties.WATERLOGGED, false);
    }

    @Override
    public boolean useShapeForLightOcclusion(BlockState state, boolean use) {
        return true;
    }

    @Override
    public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        int index = state.getValue(BlockStateProperties.STAIRS_SHAPE).ordinal() * 4 + state.getValue(BlockStateProperties.HORIZONTAL_FACING).get2DDataValue();
        return (state.getValue(BlockStateProperties.HALF) == Half.TOP ? TOP_SHAPES : BOTTOM_SHAPES)[SHAPE_BY_STATE[index]];
    }

    @Nullable
    @Override
    public BlockState placement(BlockState state, BlockPlaceContext context) {
        Direction direction = context.getClickedFace();
        BlockPos pos = context.getClickedPos();
        boolean bottom = direction != Direction.DOWN && (direction == Direction.UP || !(context.getClickLocation().y - pos.getY() > 0.5));
        BlockState placed = state.setValue(BlockStateProperties.HORIZONTAL_FACING, context.getHorizontalDirection())
                .setValue(BlockStateProperties.HALF, bottom ? Half.BOTTOM : Half.TOP);
        return placed.setValue(BlockStateProperties.STAIRS_SHAPE, shapeFor(placed, context.getLevel(), pos));
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (direction.getAxis().isHorizontal()) {
            return state.setValue(BlockStateProperties.STAIRS_SHAPE, shapeFor(state, level, pos));
        }
        return state;
    }

    @Override
    public boolean isPathfindable(BlockState state, PathComputationType type, boolean pathfindable) {
        return false;
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        Direction direction = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        StairsShape shape = state.getValue(BlockStateProperties.STAIRS_SHAPE);
        boolean swaps = mirror == Mirror.LEFT_RIGHT && direction.getAxis() == Direction.Axis.Z
                || mirror == Mirror.FRONT_BACK && direction.getAxis() == Direction.Axis.X;
        if (!swaps) {
            return state;
        }
        StairsShape mirrored = switch (shape) {
            case INNER_LEFT -> mirror == Mirror.LEFT_RIGHT ? StairsShape.INNER_RIGHT : StairsShape.INNER_LEFT;
            case INNER_RIGHT -> mirror == Mirror.LEFT_RIGHT ? StairsShape.INNER_LEFT : StairsShape.INNER_RIGHT;
            case OUTER_LEFT -> StairsShape.OUTER_RIGHT;
            case OUTER_RIGHT -> StairsShape.OUTER_LEFT;
            default -> shape;
        };
        return state.setValue(BlockStateProperties.STAIRS_SHAPE, mirrored);
    }

    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        String innerModel = BlockModelHooks.id(inner, model, "_inner");
        String outerModel = BlockModelHooks.id(outer, model, "_outer");
        JsonObject variants = new JsonObject();
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            int base = switch (facing) {
                case SOUTH -> 90;
                case WEST -> 180;
                case NORTH -> 270;
                default -> 0;
            };
            for (Half half : Half.values()) {
                for (StairsShape shape : StairsShape.values()) {
                    String id = shape == StairsShape.STRAIGHT ? model : shape.getSerializedName().startsWith("inner") ? innerModel : outerModel;
                    boolean left = shape == StairsShape.INNER_LEFT || shape == StairsShape.OUTER_LEFT;
                    boolean right = shape == StairsShape.INNER_RIGHT || shape == StairsShape.OUTER_RIGHT;
                    int y = half == Half.BOTTOM ? base + (left ? 270 : 0) : base + (right ? 90 : 0);
                    String key = "facing=" + facing.getSerializedName() + ",half=" + half.getSerializedName() + ",shape=" + shape.getSerializedName();
                    variants.add(key, BlockModelHooks.variant(id, half == Half.TOP ? 180 : 0, y % 360, true));
                }
            }
        }
        return BlockModelHooks.variants(variants);
    }

    private static boolean isStairs(BlockState state) {
        return BlockTypes.actsAs(state, StairBlock.class);
    }

    private static StairsShape shapeFor(BlockState state, BlockGetter level, BlockPos pos) {
        Direction direction = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        BlockState front = level.getBlockState(pos.relative(direction));
        if (isStairs(front) && state.getValue(BlockStateProperties.HALF) == front.getValue(BlockStateProperties.HALF)) {
            Direction frontFacing = front.getValue(BlockStateProperties.HORIZONTAL_FACING);
            if (frontFacing.getAxis() != direction.getAxis() && canTakeShape(state, level, pos, frontFacing.getOpposite())) {
                if (frontFacing == direction.getCounterClockWise()) {
                    return StairsShape.OUTER_LEFT;
                }
                return StairsShape.OUTER_RIGHT;
            }
        }
        BlockState back = level.getBlockState(pos.relative(direction.getOpposite()));
        if (isStairs(back) && state.getValue(BlockStateProperties.HALF) == back.getValue(BlockStateProperties.HALF)) {
            Direction backFacing = back.getValue(BlockStateProperties.HORIZONTAL_FACING);
            if (backFacing.getAxis() != direction.getAxis() && canTakeShape(state, level, pos, backFacing)) {
                if (backFacing == direction.getCounterClockWise()) {
                    return StairsShape.INNER_LEFT;
                }
                return StairsShape.INNER_RIGHT;
            }
        }
        return StairsShape.STRAIGHT;
    }

    private static boolean canTakeShape(BlockState state, BlockGetter level, BlockPos pos, Direction face) {
        BlockState other = level.getBlockState(pos.relative(face));
        return !isStairs(other)
                || other.getValue(BlockStateProperties.HORIZONTAL_FACING) != state.getValue(BlockStateProperties.HORIZONTAL_FACING)
                || other.getValue(BlockStateProperties.HALF) != state.getValue(BlockStateProperties.HALF);
    }

    private static VoxelShape[] makeShapes(VoxelShape slab, VoxelShape nwCorner, VoxelShape neCorner, VoxelShape swCorner, VoxelShape seCorner) {
        VoxelShape[] shapes = new VoxelShape[16];
        for (int bits = 0; bits < 16; bits++) {
            VoxelShape shape = slab;
            if ((bits & 1) != 0) {
                shape = Shapes.or(shape, nwCorner);
            }
            if ((bits & 2) != 0) {
                shape = Shapes.or(shape, neCorner);
            }
            if ((bits & 4) != 0) {
                shape = Shapes.or(shape, swCorner);
            }
            if ((bits & 8) != 0) {
                shape = Shapes.or(shape, seCorner);
            }
            shapes[bits] = shape;
        }
        return shapes;
    }
}
