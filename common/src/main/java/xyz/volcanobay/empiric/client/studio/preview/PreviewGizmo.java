package xyz.volcanobay.empiric.client.studio.preview;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import xyz.volcanobay.empiric.api.studio.preview.PreviewEdit;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;
import xyz.volcanobay.empiric.api.studio.preview.PreviewValues;
import xyz.volcanobay.empiric.api.studio.preview.Turns;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

import java.util.ArrayList;
import java.util.List;

/**
 * The handles of the Preview's tools, and the ray and snapping math of dragging one. Every position is in the part's
 * pixels.
 */
final class PreviewGizmo {

    enum Shape {
        ARROW, RING, FACE
    }

    // One handle. An arrow starts at its point and runs along its axis, a ring circles its point around the axis, and a
    // face sits at its point and is pulled along the axis. The index says which field or face it changes.
    record Handle(Shape shape, Vector3f from, Vector3f axis, int index, int color) {
    }

    record Ray(Vector3f origin, Vector3f direction) {
    }

    static final float ARROW = 6;
    static final float RING = 5;
    static final float GRAB = 0.9f;
    static final float CUBE = 0.5f;
    private static final float REFERENCE_DISTANCE = 35.2f;
    private static final int[] AXIS_COLORS = {0xFFFF5555, 0xFF55FF55, 0xFF5599FF};
    private static final Vector3f[] UNIT = {new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1)};

    private PreviewGizmo() {
    }

    static List<Handle> handles(PreviewItem item, DataNode entry, PreviewEdit.Tool tool) {
        List<Handle> handles = new ArrayList<>();
        PreviewEdit edit = item.edit();
        Vector3f centre = edit.centre(item, entry);
        switch (tool) {
            case MOVE -> {
                for (int axis = 0; axis < 3; axis++) {
                    handles.add(new Handle(Shape.ARROW, centre, new Vector3f(UNIT[axis]), axis, AXIS_COLORS[axis]));
                }
            }
            case ROTATE -> {
                Turns turns = edit.turns();
                Matrix4f rotation = new Matrix4f();
                for (int i = 0; i < turns.list().size(); i++) {
                    Turns.Turn turn = turns.list().get(i);
                    Vector3f axis = rotation.transformDirection(new Vector3f(turn.axis())).normalize();
                    handles.add(new Handle(Shape.RING, centre, axis, i, AXIS_COLORS[axisIndex(turn.axis())]));
                    rotation.rotate((float) Math.toRadians(turn.sign() * turns.angle(entry, i)), turn.axis());
                }
            }
            case RESIZE -> {
                AABB box = item.box();
                Vector3f middle = PreviewValues.middle(box);
                for (int face = 0; face < 6; face++) {
                    int axis = face / 2;
                    boolean max = face % 2 == 1;
                    // A flat box's two faces on its thin axis sit on top of each other, so only the max one gets a handle
                    if (!max && box.max(Direction.Axis.values()[axis]) - box.min(Direction.Axis.values()[axis]) < 1.0E-4) {
                        continue;
                    }
                    Vector3f local = new Vector3f(middle);
                    local.setComponent(axis, (float) (max ? box.max(Direction.Axis.values()[axis]) : box.min(Direction.Axis.values()[axis])));
                    Vector3f normal = new Vector3f(UNIT[axis]).mul(max ? 1 : -1);
                    handles.add(new Handle(Shape.FACE, item.frame().transformPosition(local, new Vector3f()), item.frame().transformDirection(normal, new Vector3f()).normalize(), face, AXIS_COLORS[axis]));
                }
            }
            case PIVOT -> {
                for (int axis = 0; axis < 3; axis++) {
                    Vector3f along = item.frame().transformDirection(new Vector3f(UNIT[axis])).normalize();
                    handles.add(new Handle(Shape.ARROW, centre, along, axis, AXIS_COLORS[axis]));
                }
            }
        }
        return handles;
    }

    static Vector3f eye(OrbitCamera camera) {
        return camera.viewMatrix().invert().transformPosition(new Vector3f()).mul(16);
    }

    static float scale(Vector3f eye, Vector3f at) {
        return Math.max(0.05f, eye.distance(at) / REFERENCE_DISTANCE);
    }

    private static int axisIndex(Vector3fc unit) {
        return unit.x() != 0 ? 0 : unit.y() != 0 ? 1 : 2;
    }

    static float snapMove(float amount, boolean fine, boolean free) {
        return free ? amount : snap(amount, fine ? 0.5f : 1);
    }

    static float snapTurn(float degrees, boolean fine, boolean free) {
        return free ? degrees : snap(degrees, fine ? 5 : 15);
    }

    private static float snap(float value, float step) {
        return Math.round(value / step) * step;
    }

    static double distance(Handle handle, Ray ray, Vector3f eye) {
        float scale = scale(eye, handle.from);
        return reach(handle, ray, scale) / scale;
    }

    private static double reach(Handle handle, Ray ray, float scale) {
        double best = Double.MAX_VALUE;
        switch (handle.shape) {
            case ARROW -> {
                for (int i = 0; i <= 10; i++) {
                    Vector3f point = new Vector3f(handle.axis).mul(ARROW * scale * i / 10f).add(handle.from);
                    best = Math.min(best, toRay(point, ray));
                }
            }
            case FACE -> best = toRay(handle.from, ray);
            case RING -> {
                for (Vector3f point : ring(handle, 48, scale)) {
                    best = Math.min(best, toRay(point, ray));
                }
            }
        }
        return best;
    }

    static List<Vector3f> ring(Handle handle, int segments, float scale) {
        Vector3f u = perpendicular(handle.axis);
        Vector3f v = new Vector3f(handle.axis).cross(u);
        List<Vector3f> points = new ArrayList<>();
        for (int i = 0; i <= segments; i++) {
            double angle = Math.PI * 2 * i / segments;
            points.add(new Vector3f(u).mul((float) Math.cos(angle) * RING * scale).add(new Vector3f(v).mul((float) Math.sin(angle) * RING * scale)).add(handle.from));
        }
        return points;
    }

    private static Vector3f perpendicular(Vector3f axis) {
        Vector3f other = Math.abs(axis.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        return new Vector3f(axis).cross(other).normalize();
    }

    private static double toRay(Vector3f point, Ray ray) {
        Vector3f offset = new Vector3f(point).sub(ray.origin);
        if (offset.dot(ray.direction) < 0) {
            return Double.MAX_VALUE;
        }
        return offset.cross(ray.direction).length();
    }

    static float along(Ray ray, Vector3f from, Vector3f axis) {
        Vector3f between = new Vector3f(from).sub(ray.origin);
        float b = axis.dot(ray.direction);
        float denominator = 1 - b * b;
        if (denominator < 1.0E-6) {
            return 0;
        }
        return (b * ray.direction.dot(between) - axis.dot(between)) / denominator;
    }

    static float angle(Ray ray, Handle handle) {
        float facing = handle.axis.dot(ray.direction);
        if (Math.abs(facing) < 1.0E-4) {
            return Float.NaN;
        }
        float t = new Vector3f(handle.from).sub(ray.origin).dot(handle.axis) / facing;
        Vector3f hit = new Vector3f(ray.direction).mul(t).add(ray.origin).sub(handle.from);
        Vector3f u = perpendicular(handle.axis);
        Vector3f v = new Vector3f(handle.axis).cross(u);
        return (float) Math.toDegrees(Math.atan2(hit.dot(v), hit.dot(u)));
    }
}
