package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.BooleanOp;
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
 * Makes a data block a wall, the way vanilla's wall blocks work. It adds the {@code up}, four side and
 * {@code waterlogged} states, joins to solid faces, gates, panes and other walls, raises its post where needed, and
 * counts as a {@link WallBlock}. The model ids default to the block model with {@code _post}, {@code _side} and
 * {@code _side_tall}, and the item to {@code _inventory}.
 */
public class WallModule extends Module<TypeAttachment> implements BlockHooks, BlockModelHooks {

    private static final VoxelShape POST_TEST = Block.box(7.0, 0.0, 7.0, 9.0, 16.0, 9.0);
    private static final VoxelShape NORTH_TEST = Block.box(7.0, 0.0, 0.0, 9.0, 16.0, 9.0);
    private static final VoxelShape SOUTH_TEST = Block.box(7.0, 0.0, 7.0, 9.0, 16.0, 16.0);
    private static final VoxelShape WEST_TEST = Block.box(0.0, 0.0, 7.0, 9.0, 16.0, 9.0);
    private static final VoxelShape EAST_TEST = Block.box(7.0, 0.0, 7.0, 16.0, 16.0, 9.0);
    private static final VoxelShape[] SHAPES = makeShapes(4.0F, 3.0F, 16.0F, 0.0F, 14.0F, 16.0F);
    private static final VoxelShape[] COLLISION_SHAPES = makeShapes(4.0F, 3.0F, 24.0F, 0.0F, 24.0F, 24.0F);

    /**
     * The model of the post, or the block model with {@code _post} if not set.
     */
    @Data(optional = true)
    public String post;
    /**
     * The model of a low arm, or the block model with {@code _side} if not set.
     */
    @Data(optional = true)
    public String side;
    /**
     * The model of a tall arm, or the block model with {@code _side_tall} if not set.
     */
    @Data(id = "side_tall", optional = true)
    public String sideTall;
    /**
     * The model of the item, or the block model with {@code _inventory} if not set.
     */
    @Data(optional = true)
    public String inventory;

    @Override
    public List<Property<?>> stateProperties() {
        return List.of(BlockStateProperties.UP, BlockStateProperties.NORTH_WALL, BlockStateProperties.EAST_WALL, BlockStateProperties.SOUTH_WALL,
                BlockStateProperties.WEST_WALL, BlockStateProperties.WATERLOGGED);
    }

    @Override
    public Set<Class<?>> actsAs() {
        return Set.of(WallBlock.class);
    }

    @Override
    public void properties(BlockBehaviour.Properties properties) {
        properties.dynamicShape();
    }

    @Override
    public BlockState defaultState(BlockState state) {
        return state.setValue(BlockStateProperties.UP, true)
                .setValue(BlockStateProperties.NORTH_WALL, WallSide.NONE)
                .setValue(BlockStateProperties.EAST_WALL, WallSide.NONE)
                .setValue(BlockStateProperties.SOUTH_WALL, WallSide.NONE)
                .setValue(BlockStateProperties.WEST_WALL, WallSide.NONE)
                .setValue(BlockStateProperties.WATERLOGGED, false);
    }

    @Nullable
    @Override
    public BlockState placement(BlockState state, BlockPlaceContext context) {
        LevelReader level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        boolean north = connectsTo(level, pos, Direction.NORTH);
        boolean east = connectsTo(level, pos, Direction.EAST);
        boolean south = connectsTo(level, pos, Direction.SOUTH);
        boolean west = connectsTo(level, pos, Direction.WEST);
        BlockPos above = pos.above();
        BlockState placed = state;
        return update(level, placed, above, level.getBlockState(above), north, east, south, west);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (direction == Direction.DOWN) {
            return state;
        }
        if (direction == Direction.UP) {
            return update(level, state, neighborPos, neighbor, isConnected(state, BlockStateProperties.NORTH_WALL), isConnected(state, BlockStateProperties.EAST_WALL),
                    isConnected(state, BlockStateProperties.SOUTH_WALL), isConnected(state, BlockStateProperties.WEST_WALL));
        }
        Direction face = direction.getOpposite();
        boolean connects = connectsTo(neighbor, neighbor.isFaceSturdy(level, neighborPos, face), face);
        boolean north = direction == Direction.NORTH ? connects : isConnected(state, BlockStateProperties.NORTH_WALL);
        boolean east = direction == Direction.EAST ? connects : isConnected(state, BlockStateProperties.EAST_WALL);
        boolean south = direction == Direction.SOUTH ? connects : isConnected(state, BlockStateProperties.SOUTH_WALL);
        boolean west = direction == Direction.WEST ? connects : isConnected(state, BlockStateProperties.WEST_WALL);
        BlockPos above = pos.above();
        return update(level, state, above, level.getBlockState(above), north, east, south, west);
    }

    /**
     * Whether the wall joins the neighbour on the side that is its {@code direction} face.
     */
    public boolean connectsTo(BlockState state, boolean sideSolid, Direction direction) {
        boolean gate = BlockTypes.actsAs(state, FenceGateBlock.class) && FenceGateBlock.connectsToDirection(state, direction);
        return state.is(BlockTags.WALLS) || BlockTypes.actsAs(state, WallBlock.class) || !Block.isExceptionForConnection(state) && sideSolid
                || BlockTypes.actsAs(state, IronBarsBlock.class) || gate;
    }

    private boolean connectsTo(BlockGetter level, BlockPos pos, Direction direction) {
        BlockPos neighborPos = pos.relative(direction);
        BlockState neighbor = level.getBlockState(neighborPos);
        Direction face = direction.getOpposite();
        return connectsTo(neighbor, neighbor.isFaceSturdy(level, neighborPos, face), face);
    }

    @Override
    public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        return SHAPES[index(state)];
    }

    @Override
    public VoxelShape collisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        return COLLISION_SHAPES[index(state)];
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos, boolean propagates) {
        return !state.getValue(BlockStateProperties.WATERLOGGED);
    }

    @Override
    public boolean isPathfindable(BlockState state, PathComputationType type, boolean pathfindable) {
        return false;
    }

    @Override
    public JsonObject blockstate(DataBlock block, String model, String modelOff) {
        String sideModel = BlockModelHooks.id(side, model, "_side");
        String tallModel = BlockModelHooks.id(sideTall, model, "_side_tall");
        JsonArray parts = new JsonArray();
        parts.add(BlockModelHooks.part(BlockModelHooks.when("up", "true"), BlockModelHooks.variant(BlockModelHooks.id(post, model, "_post"), 0, 0, false)));
        String[] names = {"north", "east", "south", "west"};
        for (int i = 0; i < 4; i++) {
            parts.add(BlockModelHooks.part(BlockModelHooks.when(names[i], "low"), BlockModelHooks.variant(sideModel, 0, i * 90, true)));
        }
        for (int i = 0; i < 4; i++) {
            parts.add(BlockModelHooks.part(BlockModelHooks.when(names[i], "tall"), BlockModelHooks.variant(tallModel, 0, i * 90, true)));
        }
        return BlockModelHooks.multipart(parts);
    }

    @Override
    public String itemModel(DataBlock block, String model) {
        return BlockModelHooks.id(inventory, model, "_inventory");
    }

    private static boolean isConnected(BlockState state, EnumProperty<WallSide> property) {
        return state.getValue(property) != WallSide.NONE;
    }

    private static boolean isCovered(VoxelShape first, VoxelShape second) {
        return !Shapes.joinIsNotEmpty(second, first, BooleanOp.ONLY_FIRST);
    }

    private BlockState update(LevelReader level, BlockState state, BlockPos pos, BlockState neighbor, boolean north, boolean east, boolean south, boolean west) {
        VoxelShape shape = neighbor.getCollisionShape(level, pos).getFaceShape(Direction.DOWN);
        BlockState sided = state.setValue(BlockStateProperties.NORTH_WALL, wallSide(north, shape, NORTH_TEST))
                .setValue(BlockStateProperties.EAST_WALL, wallSide(east, shape, EAST_TEST))
                .setValue(BlockStateProperties.SOUTH_WALL, wallSide(south, shape, SOUTH_TEST))
                .setValue(BlockStateProperties.WEST_WALL, wallSide(west, shape, WEST_TEST));
        return sided.setValue(BlockStateProperties.UP, shouldRaisePost(sided, neighbor, shape));
    }

    private static WallSide wallSide(boolean connects, VoxelShape shape, VoxelShape test) {
        if (!connects) {
            return WallSide.NONE;
        }
        return isCovered(shape, test) ? WallSide.TALL : WallSide.LOW;
    }

    private static boolean shouldRaisePost(BlockState state, BlockState neighbor, VoxelShape shape) {
        if (BlockTypes.actsAs(neighbor, WallBlock.class) && neighbor.getValue(BlockStateProperties.UP)) {
            return true;
        }
        WallSide north = state.getValue(BlockStateProperties.NORTH_WALL);
        WallSide south = state.getValue(BlockStateProperties.SOUTH_WALL);
        WallSide east = state.getValue(BlockStateProperties.EAST_WALL);
        WallSide west = state.getValue(BlockStateProperties.WEST_WALL);
        boolean noSouth = south == WallSide.NONE;
        boolean noWest = west == WallSide.NONE;
        boolean noEast = east == WallSide.NONE;
        boolean noNorth = north == WallSide.NONE;
        if (noNorth && noSouth && noWest && noEast || noNorth != noSouth || noWest != noEast) {
            return true;
        }
        if (north == WallSide.TALL && south == WallSide.TALL || east == WallSide.TALL && west == WallSide.TALL) {
            return false;
        }
        return neighbor.is(BlockTags.WALL_POST_OVERRIDE) || isCovered(shape, POST_TEST);
    }

    private static int index(BlockState state) {
        int index = state.getValue(BlockStateProperties.UP) ? 1 : 0;
        index = index * 3 + state.getValue(BlockStateProperties.EAST_WALL).ordinal();
        index = index * 3 + state.getValue(BlockStateProperties.NORTH_WALL).ordinal();
        index = index * 3 + state.getValue(BlockStateProperties.WEST_WALL).ordinal();
        return index * 3 + state.getValue(BlockStateProperties.SOUTH_WALL).ordinal();
    }

    private static VoxelShape applyWallShape(VoxelShape base, WallSide height, VoxelShape low, VoxelShape tall) {
        if (height == WallSide.TALL) {
            return Shapes.or(base, tall);
        }
        return height == WallSide.LOW ? Shapes.or(base, low) : base;
    }

    private static VoxelShape[] makeShapes(float width, float depth, float postHeight, float minY, float lowHeight, float tallHeight) {
        float postMin = 8.0F - width;
        float postMax = 8.0F + width;
        float armMin = 8.0F - depth;
        float armMax = 8.0F + depth;
        VoxelShape post = Block.box(postMin, 0.0, postMin, postMax, postHeight, postMax);
        VoxelShape northLow = Block.box(armMin, minY, 0.0, armMax, lowHeight, armMax);
        VoxelShape southLow = Block.box(armMin, minY, armMin, armMax, lowHeight, 16.0);
        VoxelShape westLow = Block.box(0.0, minY, armMin, armMax, lowHeight, armMax);
        VoxelShape eastLow = Block.box(armMin, minY, armMin, 16.0, lowHeight, armMax);
        VoxelShape northTall = Block.box(armMin, minY, 0.0, armMax, tallHeight, armMax);
        VoxelShape southTall = Block.box(armMin, minY, armMin, armMax, tallHeight, 16.0);
        VoxelShape westTall = Block.box(0.0, minY, armMin, armMax, tallHeight, armMax);
        VoxelShape eastTall = Block.box(armMin, minY, armMin, 16.0, tallHeight, armMax);
        VoxelShape[] shapes = new VoxelShape[2 * 81];
        for (int up = 0; up < 2; up++) {
            for (WallSide east : WallSide.values()) {
                for (WallSide north : WallSide.values()) {
                    for (WallSide west : WallSide.values()) {
                        for (WallSide south : WallSide.values()) {
                            VoxelShape shape = Shapes.empty();
                            shape = applyWallShape(shape, east, eastLow, eastTall);
                            shape = applyWallShape(shape, west, westLow, westTall);
                            shape = applyWallShape(shape, north, northLow, northTall);
                            shape = applyWallShape(shape, south, southLow, southTall);
                            if (up == 1) {
                                shape = Shapes.or(shape, post);
                            }
                            int index = up;
                            index = index * 3 + east.ordinal();
                            index = index * 3 + north.ordinal();
                            index = index * 3 + west.ordinal();
                            index = index * 3 + south.ordinal();
                            shapes[index] = shape;
                        }
                    }
                }
            }
        }
        return shapes;
    }
}
