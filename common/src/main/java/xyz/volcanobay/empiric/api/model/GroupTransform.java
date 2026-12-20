package xyz.volcanobay.empiric.api.model;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * How a group of a model is moved from where it rests. The group is scaled and turned about a pivot and then moved by
 * the offset.
 * <p>
 * Rotation follows Blockbench's bones, so it is in degrees and applied about X first, then Y, then Z. The matrix is
 * {@code rotateZ.rotateY.rotateX}. Offset and pivot are in model pixels, 16 to a block.
 *
 * @param offset   how far it moves, in pixels
 * @param rotation Euler angles in degrees
 * @param scale    the factor on each axis, 1 for no change
 */
public record GroupTransform(Vector3fc offset, Vector3fc rotation, Vector3fc scale) {

    public static final GroupTransform IDENTITY = new GroupTransform(new Vector3f(), new Vector3f(), new Vector3f(1, 1, 1));

    public GroupTransform {
        offset = new Vector3f(offset);
        rotation = new Vector3f(rotation);
        scale = new Vector3f(scale);
    }

    public static GroupTransform rotation(float x, float y, float z) {
        return new GroupTransform(new Vector3f(), new Vector3f(x, y, z), new Vector3f(1, 1, 1));
    }

    public boolean isIdentity() {
        return offset.equals(0, 0, 0) && rotation.equals(0, 0, 0) && scale.equals(1, 1, 1);
    }

    /**
     * @param t 0 gives this, 1 gives the other, and values between blend each component
     */
    public GroupTransform lerp(GroupTransform other, float t) {
        return new GroupTransform(offset.lerp(other.offset, t, new Vector3f()), rotation.lerp(other.rotation, t, new Vector3f()), scale.lerp(other.scale, t, new Vector3f()));
    }

    /**
     * @param pivot in model pixels
     * @return A new matrix in blocks that applies the transform to a point of the model
     */
    public Matrix4f matrix(Vector3fc pivot) {
        float px = pivot.x() / 16;
        float py = pivot.y() / 16;
        float pz = pivot.z() / 16;
        return new Matrix4f()
                .translate(offset.x() / 16, offset.y() / 16, offset.z() / 16)
                .translate(px, py, pz)
                .rotateZ((float) Math.toRadians(rotation.z()))
                .rotateY((float) Math.toRadians(rotation.y()))
                .rotateX((float) Math.toRadians(rotation.x()))
                .scale(scale.x(), scale.y(), scale.z())
                .translate(-px, -py, -pz);
    }
}
