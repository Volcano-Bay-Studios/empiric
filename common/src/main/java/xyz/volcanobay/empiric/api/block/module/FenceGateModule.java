package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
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
 * Makes a data block a fence gate, the way vanilla's fence gate blocks work. It adds the {@code facing},
 * {@code open}, {@code powered} and {@code in_wall} states, opens by hand and by redstone, and counts as a
 * {@link FenceGateBlock}, so vanilla fences and walls join it and mobs path through it. The model ids default to the
 * block model for a closed gate and that model with {@code _open}, {@code _wall} and {@code _wall_open}.
 */
public class FenceGateModule extends Module<TypeAttachment> implements BlockHooks, BlockModelHooks {

    private static final VoxelShape[] SHAPES = FacingFrames.horizontalBoxes(0.0, 0.0, 6.0, 16.0, 16.0, 10.0);
    private static final VoxelShape[] SHAPES_LOW = FacingFrames.horizontalBoxes(0.0, 0.0, 6.0, 16.0, 13.0, 10.0);
    private static final VoxelShape[] COLLISIONS = FacingFrames.horizontalBoxes(0.0, 0.0, 6.0, 16.0, 24.0, 10.0);

    /**
     * The id of the sound played when the gate opens.
     */
    @Data(id = "open_sound")
    public String openSound = "minecraft:block.fence_gate.open";
    /**
     * The id of the sound played when the gate closes.
     */
    @Data(id = "close_sound")
    public String closeSound = "minecraft:block.fence_gate.close";
    /**
     * The model of the open gate, or the block model with {@code _open} if not set.
     */
    @Data(optional = true)
    public String open;
    /**
     * The model of a closed gate set into a wall, or the block model with {@code _wall} if not set.
     */
    @Data(optional = true)
    public String wall;
    /**
     * The model of an open gate set into a wall, or the block model with {@code _wall_open} if not set.
     */
    @Data(id = "wall_open", optional = true)
    public String wallOpen;

    @Override
    public List<Property<?>> stateProperties() {
        return List.of(BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.OPEN, BlockStateProperties.POWERED, BlockStateProperties.IN_WALL);
    }

    @Override
    public Set<Class<?>> actsAs() {
        return Set.of(FenceGateBlock.class);
    }

    @Override
    public void properties(BlockBehaviour.Properties properties) {
        properties.dynamicShape();
    }

    @Override
    public BlockState defaultState(BlockState state) {
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(BlockStateProperties.OPEN, false)
                .setValue(BlockStateProperties.POWERED, false)
                .setValue(BlockStateProperties.IN_WALL, false);
    }

    @Nullable
    @Override
    public BlockState placement(BlockState state, BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        boolean powered = level.hasNeighborSignal(pos);
        Direction direction = context.getHorizontalDirection();
        Direction.Axis axis = direction.getAxis();
        boolean inWall = axis == Direction.Axis.Z && (isWall(level.getBlockState(pos.west())) || isWall(level.getBlockState(pos.east())))
                || axis == Direction.Axis.X && (isWall(level.getBlockState(pos.north())) || isWall(level.getBlockState(pos.south())));
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING, direction)
                .setValue(BlockStateProperties.OPEN, powered)
                .setValue(BlockStateProperties.POWERED, powered)
                .setValue(BlockStateProperties.IN_WALL, inWall);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(BlockStateProperties.HORIZONTAL_FACING).getClockWise().getAxis() != direction.getAxis()) {
            return state;
        }
        boolean inWall = isWall(neighbor) || isWall(level.getBlockState(pos.relative(direction.getOpposite())));
        return state.setValue(BlockStateProperties.IN_WALL, inWall);
    }

    @Override
    public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        int facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING).get2DDataValue();
        return (state.getValue(BlockStateProperties.IN_WALL) ? SHAPES_LOW : SHAPES)[facing];
    }

    @Override
    public VoxelShape collisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        if (state.getValue(BlockStateProperties.OPEN)) {
            return Shapes.empty();
        }
        return COLLISIONS[state.getValue(BlockStateProperties.HORIZONTAL_FACING).get2DDataValue()];
    }

    @Override
    public boolean isPathfindable(BlockState state, PathComputationType type, boolean pathfindable) {
        return (type == PathComputationType.LAND || type == PathComputationType.AIR) && state.getValue(BlockStateProperties.OPEN);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockState toggled;
        if (state.getValue(BlockStateProperties.OPEN)) {
            toggled = state.setValue(BlockStateProperties.OPEN, false);
        } else {
            Direction direction = player.getDirection();
            toggled = state;
            if (state.getValue(BlockStateProperties.HORIZONTAL_FACING) == direction.getOpposite()) {
                toggled = state.setValue(BlockStateProperties.HORIZONTAL_FACING, direction);
            }
            toggled = toggled.setValue(BlockStateProperties.OPEN, true);
        }
        level.setBlock(pos, toggled, 10);
        BlockSounds.open(player, level, pos, toggled.getValue(BlockStateProperties.OPEN), openSound, closeSound);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos neighborPos, boolean movedByPiston) {
        if (level.isClientSide) {
            return;
        }
        BlockSounds.power(state, level, pos, level.hasNeighborSignal(pos), openSound, closeSound);
    }

    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        JsonObject variants = new JsonObject();
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            int y = switch (facing) {
                case WEST -> 90;
                case NORTH -> 180;
                case EAST -> 270;
                default -> 0;
            };
            for (boolean inWall : new boolean[]{false, true}) {
                for (boolean opened : new boolean[]{false, true}) {
                    String id;
                    if (inWall) {
                        id = opened ? BlockModelHooks.id(wallOpen, model, "_wall_open") : BlockModelHooks.id(wall, model, "_wall");
                    } else {
                        id = opened ? BlockModelHooks.id(open, model, "_open") : model;
                    }
                    String key = "facing=" + facing.getSerializedName() + ",in_wall=" + inWall + ",open=" + opened;
                    variants.add(key, BlockModelHooks.variant(id, 0, y, true));
                }
            }
        }
        return BlockModelHooks.variants(variants);
    }

    private static boolean isWall(BlockState state) {
        return state.is(BlockTags.WALLS) || BlockTypes.actsAs(state, WallBlock.class);
    }
}
