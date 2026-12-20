package xyz.volcanobay.empiric.api.part;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/**
 * Helpers for the frames of slots, ports, controls and points.
 */
public final class Frames {

    private Frames() {
    }

    /**
     * Turns a matrix by yaw around y, then pitch around x (positive pitch looks up), then roll around z.
     *
     * @param matrix the matrix to turn, which is changed
     * @param yaw    degrees
     * @param pitch  degrees
     * @param roll   degrees
     * @return the same matrix
     */
    public static Matrix4f rotate(Matrix4f matrix, float yaw, float pitch, float roll) {
        return matrix.rotateY((float) Math.toRadians(yaw)).rotateX((float) Math.toRadians(-pitch)).rotateZ((float) Math.toRadians(roll));
    }

    /**
     * The inverse of {@link #rotate}, which only looks at the rotation part of the matrix.
     *
     * @return A new vector of the yaw (x), pitch (y) and roll (z) in degrees that {@link #rotate} turns into the same rotation
     */
    public static Vector3f angles(Matrix4fc rotation) {
        Matrix3f matrix = new Matrix3f(rotation);
        float pitch = (float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, matrix.m21()))));
        float yaw;
        float roll;
        if (Math.abs(matrix.m21()) > 0.99999f) {
            yaw = (float) Math.toDegrees(Math.atan2(-matrix.m20(), matrix.m00()));
            roll = 0;
        } else {
            yaw = (float) Math.toDegrees(Math.atan2(matrix.m20(), matrix.m22()));
            roll = (float) Math.toDegrees(Math.atan2(matrix.m01(), matrix.m11()));
        }
        return new Vector3f(yaw, pitch, roll);
    }

    /**
     * Turns yaw, pitch and roll into the Blockbench style rotation of a {@link xyz.volcanobay.empiric.api.model.GroupTransform}.
     *
     * @param yaw   degrees around y
     * @param pitch degrees, positive looks up
     * @param roll  degrees around the facing
     * @return the X, Y and Z angles in degrees that give the same turn
     */
    public static Vector3f euler(float yaw, float pitch, float roll) {
        Vector3f euler = new Vector3f();
        if (yaw != 0 || pitch != 0 || roll != 0) {
            rotate(new Matrix4f(), yaw, pitch, roll).getEulerAnglesZYX(euler);
            euler.set((float) Math.toDegrees(euler.x), (float) Math.toDegrees(euler.y), (float) Math.toDegrees(euler.z));
        }
        return euler;
    }
}
