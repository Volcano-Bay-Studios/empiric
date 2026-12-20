package xyz.volcanobay.empiric.api.shape;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.part.Frames;
import xyz.volcanobay.empiric.api.studio.preview.Gizmo;

/**
 * A box, or a plane when one side has no size, turned about its middle. It suits things like an area light, where the
 * bounds and the direction it faces matter. As a field of module or type module data it shows in Studio's Preview with
 * its bounds and an arrow, which can be moved, resized and turned.
 *
 * <p>{@code from} and {@code to} are corners in the area's own axes, before it turns. The turn is about
 * {@link #middle()}, and the area faces its local +Z, so the face that looks along {@link #direction()} is its local x
 * by y face. A plane facing that way has no size on z. A 2 by 14 pixel panel at y 1 facing up is from (0, -6, 7) to
 * (2, 8, 7) with pitch 90.
 *
 * @param from  one corner, in the area's own axes before turning
 * @param to    the opposite corner, in the area's own axes before turning
 * @param yaw   degrees, about y
 * @param pitch degrees, with up as positive
 * @param roll  degrees, about the direction
 */
@Gizmo("empiric:area")
public record Area(Vector3f from, Vector3f to, float yaw, float pitch, float roll) {

    /**
     * The middle of the area, which it turns about.
     */
    public Vector3f middle() {
        return from.add(to, new Vector3f()).mul(0.5f);
    }

    /**
     * The length of each side, never negative. A plane has 0 on one side.
     */
    public Vector3f size() {
        return to.sub(from, new Vector3f()).absolute();
    }

    /**
     * The unit vector it faces along, its local +Z turned by yaw, pitch and roll.
     */
    public Vector3f direction() {
        return Frames.rotate(new Matrix4f(), yaw, pitch, roll).transformDirection(new Vector3f(0, 0, 1));
    }

    /**
     * The frame at the area's middle, turned so its +Z is {@link #direction()}. In it the area spans minus to plus half
     * of {@link #size()}. Multiply it onto a thing's root frame to place the area in the world.
     */
    public Matrix4f frame() {
        return Frames.rotate(new Matrix4f().translation(middle()), yaw, pitch, roll);
    }
}
