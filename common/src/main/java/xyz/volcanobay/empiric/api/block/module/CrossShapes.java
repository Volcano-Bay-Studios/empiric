package xyz.volcanobay.empiric.api.block.module;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class CrossShapes {

    private CrossShapes() {
    }

    static BooleanProperty property(Direction direction) {
        return switch (direction) {
            case NORTH -> BlockStateProperties.NORTH;
            case EAST -> BlockStateProperties.EAST;
            case SOUTH -> BlockStateProperties.SOUTH;
            default -> BlockStateProperties.WEST;
        };
    }

    static int index(BlockState state) {
        int index = 0;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (state.getValue(property(direction))) {
                index |= 1 << direction.get2DDataValue();
            }
        }
        return index;
    }

    static VoxelShape[] make(float nodeWidth, float extensionWidth, float nodeHeight, float extensionBottom, float extensionHeight) {
        float nodeMin = 8.0F - nodeWidth;
        float nodeMax = 8.0F + nodeWidth;
        float extensionMin = 8.0F - extensionWidth;
        float extensionMax = 8.0F + extensionWidth;
        VoxelShape post = Block.box(nodeMin, 0.0, nodeMin, nodeMax, nodeHeight, nodeMax);
        VoxelShape north = Block.box(extensionMin, extensionBottom, 0.0, extensionMax, extensionHeight, extensionMax);
        VoxelShape south = Block.box(extensionMin, extensionBottom, extensionMin, extensionMax, extensionHeight, 16.0);
        VoxelShape west = Block.box(0.0, extensionBottom, extensionMin, extensionMax, extensionHeight, extensionMax);
        VoxelShape east = Block.box(extensionMin, extensionBottom, extensionMin, 16.0, extensionHeight, extensionMax);
        VoxelShape northEast = Shapes.or(north, east);
        VoxelShape southWest = Shapes.or(south, west);
        VoxelShape[] shapes = new VoxelShape[]{
                Shapes.empty(),
                south,
                west,
                southWest,
                north,
                Shapes.or(south, north),
                Shapes.or(west, north),
                Shapes.or(southWest, north),
                east,
                Shapes.or(south, east),
                Shapes.or(west, east),
                Shapes.or(southWest, east),
                northEast,
                Shapes.or(south, northEast),
                Shapes.or(west, northEast),
                Shapes.or(southWest, northEast)
        };
        for (int i = 0; i < 16; i++) {
            shapes[i] = Shapes.or(post, shapes[i]);
        }
        return shapes;
    }
}
