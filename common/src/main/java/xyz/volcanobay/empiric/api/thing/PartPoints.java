package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.part.Frames;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.module.PointKind;
import xyz.volcanobay.empiric.api.part.module.PointSpec;
import xyz.volcanobay.empiric.api.part.module.Points;

import java.util.List;

/**
 * Where the named points of parts are, such as where a light shines from or a shot leaves.
 */
public final class PartPoints {

    private PartPoints() {
    }

    /**
     * @return The points of the type, or an empty list if it has none
     */
    public static List<PointSpec> points(PartType type) {
        Points points = PartModules.POINTS.get(type);
        return points == null ? List.of() : points.points;
    }

    /**
     * @return The point of the type with the id, or null if there is none
     */
    public static @Nullable PointSpec point(PartType type, String id) {
        Points points = PartModules.POINTS.get(type);
        return points == null ? null : points.get(id);
    }

    /**
     * @return A new vector of the point's yaw, pitch and roll in degrees. For a point with no explicit direction these
     * aim it out from the middle of the part's box.
     */
    public static Vector3f angles(PartType type, PointSpec point) {
        float roll = point.roll == null ? 0 : point.roll;
        if (point.hasDirection()) {
            return new Vector3f(point.yaw == null ? 0 : point.yaw, point.pitch == null ? 0 : point.pitch, roll);
        }
        Vector3f out = new Vector3f(point.x - type.width() / 2f, point.y - type.height() / 2f, point.z - type.depth() / 2f);
        if (out.lengthSquared() < 1.0E-8) {
            return new Vector3f(0, 0, roll);
        }
        out.normalize();
        float yaw = (float) Math.toDegrees(Math.atan2(out.x, out.z));
        float pitch = (float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, out.y))));
        return new Vector3f(yaw, pitch, roll);
    }

    /**
     * @return A new matrix from the point's frame to the part's pixels. The point's direction is the frame's +z.
     */
    public static Matrix4f frame(PartType type, PointSpec point) {
        Vector3f angles = angles(type, point);
        return Frames.rotate(new Matrix4f().translate(point.x, point.y, point.z), angles.x, angles.y, angles.z);
    }

    /**
     * @return The point's shape in its own frame (see {@link #frame}), centred on it. A plane is flat in z and a bare
     * point is empty.
     */
    public static AABB shape(PointSpec point) {
        float width = point.kind == PointKind.POINT ? 0 : point.width / 2;
        float height = point.kind == PointKind.POINT ? 0 : point.height / 2;
        float depth = point.kind == PointKind.BOX ? point.depth / 2 : 0;
        return new AABB(-width, -height, -depth, width, height, depth);
    }

    /**
     * @return A new unit vector of the point's direction in the part's pixels
     */
    public static Vector3f direction(PartType type, PointSpec point) {
        return frame(type, point).transformDirection(new Vector3f(0, 0, 1)).normalize();
    }

    /**
     * Finds a point for a thing in the world, whether it sits loose or is held, since both go through the thing's root.
     * A held thing's frame is the one the root gives it, which is not smoothed between ticks.
     *
     * @return A new matrix from the point's frame to world coordinates in blocks, in doubles so it stays exact far from
     * the origin, or null if the thing's type has no such point or the thing isn't in the world
     */
    public static @Nullable Matrix4d worldFrame(Thing thing, String id) {
        PointSpec spec = point(thing.type(), id);
        ThingRoot root = thing.root();
        if (spec == null || root == null) {
            return null;
        }
        BlockPos anchor = root.anchor();
        Matrix4f local = thing.toRootPixels().mul(frame(thing.type(), spec));
        return new Matrix4d().translation(anchor.getX(), anchor.getY(), anchor.getZ()).scale(1 / 16.0).mul(new Matrix4d(local));
    }
}
