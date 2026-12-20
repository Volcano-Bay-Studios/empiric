package xyz.volcanobay.empiric.api.block.module;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import xyz.volcanobay.empiric.api.block.BlockHooks;

import java.util.List;

abstract class CrossModule extends Module<TypeAttachment> implements BlockHooks {

    private final VoxelShape[] shapes;
    private final VoxelShape[] collisionShapes;

    CrossModule(VoxelShape[] shapes, VoxelShape[] collisionShapes) {
        this.shapes = shapes;
        this.collisionShapes = collisionShapes;
    }

    abstract boolean connects(BlockState neighbor, boolean sideSolid, Direction face);

    @Override
    public List<Property<?>> stateProperties() {
        return List.of(BlockStateProperties.NORTH, BlockStateProperties.EAST, BlockStateProperties.SOUTH, BlockStateProperties.WEST, BlockStateProperties.WATERLOGGED);
    }

    @Override
    public BlockState defaultState(BlockState state) {
        return state.setValue(BlockStateProperties.NORTH, false)
                .setValue(BlockStateProperties.EAST, false)
                .setValue(BlockStateProperties.SOUTH, false)
                .setValue(BlockStateProperties.WEST, false)
                .setValue(BlockStateProperties.WATERLOGGED, false);
    }

    @Override
    public BlockState placement(BlockState state, BlockPlaceContext context) {
        BlockGetter level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockState placed = state;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos neighborPos = pos.relative(direction);
            BlockState neighbor = level.getBlockState(neighborPos);
            Direction face = direction.getOpposite();
            placed = placed.setValue(CrossShapes.property(direction), connects(neighbor, neighbor.isFaceSturdy(level, neighborPos, face), face));
        }
        return placed;
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (!direction.getAxis().isHorizontal()) {
            return state;
        }
        Direction face = direction.getOpposite();
        return state.setValue(CrossShapes.property(direction), connects(neighbor, neighbor.isFaceSturdy(level, neighborPos, face), face));
    }

    @Override
    public VoxelShape shape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        return shapes[CrossShapes.index(state)];
    }

    @Override
    public VoxelShape collisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, VoxelShape shape) {
        return collisionShapes[CrossShapes.index(state)];
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos, boolean propagates) {
        return !state.getValue(BlockStateProperties.WATERLOGGED);
    }

    @Override
    public boolean isPathfindable(BlockState state, PathComputationType type, boolean pathfindable) {
        return false;
    }
}
