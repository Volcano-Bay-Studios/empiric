package xyz.volcanobay.empiric.api.part.module;

import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.SelfSpec;

/**
 * A named point on a part, such as where a light shines from or a shot leaves. The point is at x, y, z in pixels in the
 * part's own unrotated frame, and its direction is its frame's +z.
 *
 * <p>The direction is explicit if the yaw or the pitch is given. It is then turned by the yaw, tilted by the pitch
 * (positive tilts +z up) and rolled, in the same way as a slot. Otherwise it points from the middle of the part's box
 * toward the point. A missing yaw, pitch or roll counts as 0 when the direction is explicit.
 */
@SelfSpec
public class PointSpec {

    /**
     * The open id other code looks the point up by, such as {@code light} or {@code barrel}.
     */
    @Data
    public String id = "";
    @Data
    public float x;
    @Data
    public float y;
    @Data
    public float z;
    @Data(optional = true)
    public Float yaw;
    @Data(optional = true)
    public Float pitch;
    @Data(optional = true)
    public Float roll;
    /**
     * The shape around the point. A plane or a box is centred on it and turned with its direction.
     */
    @Data
    public PointKind kind = PointKind.POINT;
    /**
     * The size in pixels of a plane (width and height) or a box. A point ignores it.
     */
    @Data
    public float width;
    @Data
    public float height;
    @Data
    public float depth;

    public static PointSpec of(String id, float x, float y, float z) {
        PointSpec spec = new PointSpec();
        spec.id = id;
        spec.x = x;
        spec.y = y;
        spec.z = z;
        return spec;
    }

    /**
     * Gives the point an explicit direction, in degrees.
     *
     * @return This spec
     */
    public PointSpec aimed(float yaw, float pitch, float roll) {
        this.yaw = yaw;
        this.pitch = pitch;
        this.roll = roll;
        return this;
    }

    /**
     * Makes the point a plane or a box of this size, in pixels.
     *
     * @return This spec
     */
    public PointSpec shaped(PointKind kind, float width, float height, float depth) {
        this.kind = kind;
        this.width = width;
        this.height = height;
        this.depth = depth;
        return this;
    }

    /**
     * Whether the direction is explicit, as opposed to pointing out from the middle of the part.
     */
    public boolean hasDirection() {
        return yaw != null || pitch != null;
    }
}
