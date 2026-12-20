package xyz.volcanobay.empiric.api.block.module;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.block.client.BlockModelHooks;

final class AttachedFaces {

    private AttachedFaces() {
    }

    static Direction connected(BlockState state) {
        return switch (state.getValue(BlockStateProperties.ATTACH_FACE)) {
            case CEILING -> Direction.DOWN;
            case FLOOR -> Direction.UP;
            default -> state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        };
    }

    static boolean canAttach(LevelReader level, BlockPos pos, Direction direction) {
        BlockPos support = pos.relative(direction);
        return level.getBlockState(support).isFaceSturdy(level, support, direction.getOpposite());
    }

    static boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return canAttach(level, pos, connected(state).getOpposite());
    }

    @Nullable
    static BlockState placement(BlockState state, BlockPlaceContext context) {
        for (Direction direction : context.getNearestLookingDirections()) {
            BlockState placed;
            if (direction.getAxis() == Direction.Axis.Y) {
                placed = state.setValue(BlockStateProperties.ATTACH_FACE, direction == Direction.UP ? AttachFace.CEILING : AttachFace.FLOOR)
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, context.getHorizontalDirection());
            } else {
                placed = state.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL)
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, direction.getOpposite());
            }
            if (placed.canSurvive(context.getLevel(), context.getClickedPos())) {
                return placed;
            }
        }
        return null;
    }

    static BlockState updateShape(BlockState state, Direction direction, LevelAccessor level, BlockPos pos) {
        if (connected(state).getOpposite() == direction && !state.canSurvive(level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return state;
    }

    static JsonObject variants(String off, String on) {
        JsonObject variants = new JsonObject();
        for (AttachFace face : AttachFace.values()) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                int x = switch (face) {
                    case CEILING -> 180;
                    case WALL -> 90;
                    default -> 0;
                };
                int y = rotation(face, facing);
                for (boolean powered : new boolean[]{false, true}) {
                    String key = "face=" + face.getSerializedName() + ",facing=" + facing.getSerializedName() + ",powered=" + powered;
                    variants.add(key, BlockModelHooks.variant(powered ? on : off, x, y, false));
                }
            }
        }
        return BlockModelHooks.variants(variants);
    }

    private static int rotation(AttachFace face, Direction facing) {
        if (face == AttachFace.CEILING) {
            return switch (facing) {
                case EAST -> 270;
                case NORTH -> 180;
                case WEST -> 90;
                default -> 0;
            };
        }
        return switch (facing) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
    }
}
