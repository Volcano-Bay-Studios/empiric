package xyz.volcanobay.empiric.api.model;

import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.part.Frames;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.SelfSpec;

/**
 * The data form of a {@link GroupTransform}, with the same units, except that it turns by yaw, pitch and roll. Fields left out stay at no change.
 */
@SelfSpec
public class PoseEntry {

    @Data
    public Vector3f offset = new Vector3f();
    /**
     * Degrees around y.
     */
    @Data
    public float yaw;
    /**
     * Degrees, positive looks up.
     */
    @Data
    public float pitch;
    /**
     * Degrees around the facing.
     */
    @Data
    public float roll;
    /**
     * Euler angles in degrees, used only when yaw, pitch and roll are all 0.
     *
     * @deprecated Use yaw, pitch and roll.
     */
    @Deprecated(forRemoval = true)
    @Data
    public Vector3f rotation = new Vector3f();
    @Data
    public Vector3f scale = new Vector3f(1, 1, 1);

    public GroupTransform transform() {
        if (yaw != 0 || pitch != 0 || roll != 0) {
            return new GroupTransform(offset, Frames.euler(yaw, pitch, roll), scale);
        }
        return new GroupTransform(offset, rotation, scale);
    }
}
