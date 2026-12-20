package xyz.volcanobay.empiric.api.graph;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.core.circuit.CircuitKinds;
import xyz.volcanobay.empiric.core.circuit.Node;
import xyz.volcanobay.empiric.core.circuit.Nodes;

import java.util.function.DoubleBinaryOperator;

/**
 * Math and logic as graph nodes. The arithmetic nodes take numbers, vectors and frames alike. Two numbers give a
 * number, a vector and a number or two vectors work per component, and {@code mul} on frames composes them or moves a
 * vector by a frame. A missing value counts as zero, and a missing frame as the identity.
 */
@Nodes
public final class MathNodes {

    public record Components(double x, double y, double z) {
    }

    private MathNodes() {
    }

    @Node(value = "add", pure = true, category = "Math")
    public static Object add(Object a, Object b) {
        return each(a, b, Double::sum);
    }

    @Node(value = "sub", pure = true, category = "Math")
    public static Object sub(Object a, Object b) {
        return each(a, b, (x, y) -> x - y);
    }

    @Node(value = "mul", pure = true, category = "Math")
    public static Object mul(Object a, Object b) {
        if (a instanceof Matrix4dc frame && b instanceof Matrix4dc other) {
            return frame.mul(other, new Matrix4d());
        }
        if (a instanceof Matrix4dc frame) {
            return toWorld(frame, vector(b));
        }
        return each(a, b, (x, y) -> x * y);
    }

    @Node(value = "div", pure = true, category = "Math")
    public static Object div(Object a, Object b) {
        return each(a, b, (x, y) -> y == 0 ? 0 : x / y);
    }

    @Node(value = "min", pure = true, category = "Math")
    public static Object min(Object a, Object b) {
        return each(a, b, Math::min);
    }

    @Node(value = "max", pure = true, category = "Math")
    public static Object max(Object a, Object b) {
        return each(a, b, Math::max);
    }

    @Node(value = "mod", pure = true, category = "Math")
    public static Object mod(Object a, Object b) {
        return each(a, b, (x, y) -> y == 0 ? 0 : x - y * Math.floor(x / y));
    }

    /**
     * Keeps a value between low and high, which default to 0 and 1.
     */
    @Node(value = "clamp", pure = true, category = "Math")
    public static Object clamp(Object value, Object low, Object high) {
        return min(max(value, low == null ? 0.0 : low), high == null ? 1.0 : high);
    }

    /**
     * Goes from a at t = 0 to b at t = 1.
     */
    @Node(value = "lerp", pure = true, category = "Math")
    public static Object lerp(Object a, Object b, double t) {
        return add(a, mul(sub(b, a), t));
    }

    /**
     * The length of a vector, or the size of a number.
     */
    @Node(value = "length", pure = true, category = "Math")
    public static double length(Object value) {
        return value instanceof Vec3 vector ? vector.length() : Math.abs(CircuitKinds.asNumber(value, 0));
    }

    @Node(value = "and", pure = true, category = "Logic")
    public static boolean and(boolean a, boolean b) {
        return a && b;
    }

    @Node(value = "or", pure = true, category = "Logic")
    public static boolean or(boolean a, boolean b) {
        return a || b;
    }

    @Node(value = "xor", pure = true, category = "Logic")
    public static boolean xor(boolean a, boolean b) {
        return a != b;
    }

    @Node(value = "not", pure = true, category = "Logic")
    public static boolean not(boolean in) {
        return !in;
    }

    @Node(value = "vector", pure = true, category = "Vectors")
    public static Vec3 vector(double x, double y, double z) {
        return new Vec3(x, y, z);
    }

    @Node(value = "split", pure = true, category = "Vectors")
    public static Components split(Vec3 vector) {
        Vec3 value = orZero(vector);
        return new Components(value.x, value.y, value.z);
    }

    @Node(value = "normalize", pure = true, category = "Vectors")
    public static Vec3 normalize(Vec3 vector) {
        return orZero(vector).normalize();
    }

    @Node(value = "cross", pure = true, category = "Vectors")
    public static Vec3 cross(Vec3 a, Vec3 b) {
        return orZero(a).cross(orZero(b));
    }

    @Node(value = "dot", pure = true, category = "Vectors")
    public static double dot(Vec3 a, Vec3 b) {
        return orZero(a).dot(orZero(b));
    }

    @Node(value = "distance", pure = true, category = "Vectors")
    public static double distance(Vec3 a, Vec3 b) {
        return orZero(a).distanceTo(orZero(b));
    }

    @Node(value = "position", pure = true, category = "Frames")
    public static Vec3 position(Matrix4dc frame) {
        Vector3d translation = orIdentity(frame).getTranslation(new Vector3d());
        return new Vec3(translation.x, translation.y, translation.z);
    }

    @Node(value = "forward", pure = true, category = "Frames")
    public static Vec3 forward(Matrix4dc frame) {
        return direction(frame, 0, 0, 1);
    }

    @Node(value = "up", pure = true, category = "Frames")
    public static Vec3 up(Matrix4dc frame) {
        return direction(frame, 0, 1, 0);
    }

    @Node(value = "right", pure = true, category = "Frames")
    public static Vec3 right(Matrix4dc frame) {
        return direction(frame, 1, 0, 0);
    }

    @Node(value = "to_world", pure = true, category = "Frames")
    public static Vec3 toWorld(Matrix4dc frame, Vec3 local) {
        Vec3 value = orZero(local);
        Vector3d result = orIdentity(frame).transformPosition(new Vector3d(value.x, value.y, value.z));
        return new Vec3(result.x, result.y, result.z);
    }

    @Node(value = "to_local", pure = true, category = "Frames")
    public static Vec3 toLocal(Matrix4dc frame, Vec3 world) {
        Vec3 value = orZero(world);
        Vector3d result = orIdentity(frame).invert(new Matrix4d()).transformPosition(new Vector3d(value.x, value.y, value.z));
        return new Vec3(result.x, result.y, result.z);
    }

    @Node(value = "look_at", pure = true, category = "Frames")
    public static Matrix4d lookAt(Vec3 from, Vec3 to) {
        Vec3 start = orZero(from);
        Matrix4d frame = new Matrix4d().translation(start.x, start.y, start.z);
        Vec3 toward = orZero(to).subtract(start).normalize();
        if (toward.lengthSqr() == 0) {
            return frame;
        }
        if (Math.abs(toward.y) > 0.9999) {
            return frame.rotateTowards(toward.x, toward.y, toward.z, 0, 0, 1);
        }
        return frame.rotateTowards(toward.x, toward.y, toward.z, 0, 1, 0);
    }

    // Numbers give a number. Anything with a vector works per component, a number counting as the same in all three
    private static Object each(Object a, Object b, DoubleBinaryOperator operation) {
        if (a instanceof Vec3 || b instanceof Vec3) {
            Vec3 x = vector(a);
            Vec3 y = vector(b);
            return new Vec3(operation.applyAsDouble(x.x, y.x), operation.applyAsDouble(x.y, y.y), operation.applyAsDouble(x.z, y.z));
        }
        return operation.applyAsDouble(CircuitKinds.asNumber(a, 0), CircuitKinds.asNumber(b, 0));
    }

    private static Vec3 vector(Object value) {
        if (value instanceof Vec3 vector) {
            return vector;
        }
        double n = CircuitKinds.asNumber(value, 0);
        return new Vec3(n, n, n);
    }

    private static Vec3 direction(Matrix4dc frame, double x, double y, double z) {
        Vector3d result = orIdentity(frame).transformDirection(new Vector3d(x, y, z)).normalize();
        return new Vec3(result.x, result.y, result.z);
    }

    private static Vec3 orZero(Vec3 vector) {
        return vector == null ? Vec3.ZERO : vector;
    }

    private static Matrix4dc orIdentity(Matrix4dc frame) {
        return frame == null ? new Matrix4d() : frame;
    }
}
