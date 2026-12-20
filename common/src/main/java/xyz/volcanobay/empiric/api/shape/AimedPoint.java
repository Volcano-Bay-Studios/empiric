package xyz.volcanobay.empiric.api.shape;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.part.Frames;
import xyz.volcanobay.empiric.api.studio.preview.Gizmo;

/**
 * A position with a direction, such as where a light shines from. As a field of module or type module data it shows in
 * Studio's Preview as a point with an arrow, which can be moved and turned.
 *
 * @param pos   the position
 * @param yaw   degrees, about y
 * @param pitch degrees, with up as positive
 * @param roll  degrees, about the direction
 */
@Gizmo("empiric:aimed_point")
public record AimedPoint(Vector3f pos, float yaw, float pitch, float roll) {

    /**
     * The unit vector it points along, its local +Z turned by yaw, pitch and roll.
     */
    public Vector3f direction() {
        return Frames.rotate(new Matrix4f(), yaw, pitch, roll).transformDirection(new Vector3f(0, 0, 1));
    }
}
