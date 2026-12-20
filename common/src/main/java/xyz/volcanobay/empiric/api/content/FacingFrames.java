package xyz.volcanobay.empiric.api.content;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The turn a data block with a {@code facing} property gets for each direction, with UP as the unturned model. The
 * generated blockstates and {@link DataBlock#thingFrame} both use it, so a block's model and its slots, ports and
 * controls always turn together.
 */
public final class FacingFrames {

    private FacingFrames() {
    }

    /**
     * @return The blockstate {@code x} rotation in degrees for the facing
     */
    public static int xDegrees(Direction facing) {
        return switch (facing) {
            case UP -> 0;
            case DOWN -> 180;
            default -> 90;
        };
    }

    /**
     * @return The blockstate {@code y} rotation in degrees for the facing
     */
    public static int yDegrees(Direction facing) {
        return switch (facing) {
            case SOUTH -> 180;
            case EAST -> 90;
            case WEST -> 270;
            default -> 0;
        };
    }

    /**
     * @return A new matrix from the pixels (0 to 16) of an unturned block to the pixels of the block facing the
     * direction, turned about the block centre the way the blockstate rotation turns the model
     */
    public static Matrix4f frame(Direction facing) {
        Matrix4f matrix = new Matrix4f();
        if (facing == Direction.UP) {
            return matrix;
        }
        float toRadians = (float) (Math.PI / 180.0);
        return matrix.translate(8, 8, 8).rotateY(-yDegrees(facing) * toRadians).rotateX(-xDegrees(facing) * toRadians).translate(-8, -8, -8);
    }

    /**
     * @return The block shape around the box, from the corner x1 y1 z1 to the corner x2 y2 z2 in the pixels of an
     * unturned block, after the frame turns it, rounded to a thousandth of a pixel
     */
    public static VoxelShape turnedBox(Matrix4f frame, double x1, double y1, double z1, double x2, double y2, double z2) {
        Vector3f min = new Vector3f(Float.MAX_VALUE);
        Vector3f max = new Vector3f(-Float.MAX_VALUE);
        Vector3f corner = new Vector3f();
        for (int i = 0; i < 8; i++) {
            frame.transformPosition((float) ((i & 1) == 0 ? x1 : x2), (float) ((i & 2) == 0 ? y1 : y2), (float) ((i & 4) == 0 ? z1 : z2), corner);
            min.min(corner);
            max.max(corner);
        }
        return Block.box(round(min.x), round(min.y), round(min.z), round(max.x), round(max.y), round(max.z));
    }

    public static double round(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }

    /**
     * @return The shapes of a box written for a block facing north, turned for each horizontal facing, indexed by
     * {@link Direction#get2DDataValue()}
     */
    public static VoxelShape[] horizontalBoxes(double x1, double y1, double z1, double x2, double y2, double z2) {
        VoxelShape[] shapes = new VoxelShape[4];
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            Matrix4f frame = new Matrix4f().translate(8, 0, 8).rotateY((float) Math.toRadians(-yDegrees(facing))).translate(-8, 0, -8);
            shapes[facing.get2DDataValue()] = turnedBox(frame, x1, y1, z1, x2, y2, z2);
        }
        return shapes;
    }
}
