package xyz.volcanobay.empiric.data;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.part.Frames;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Reads the old {@code rotation} arrays of {@code host.models} as yaw, pitch and roll.
 * To be removed after one release.
 */
public final class LegacyRotations {

    private static final String ROTATION = "rotation";
    private static final Set<String> WARNED = new HashSet<>();

    private LegacyRotations() {
    }

    /**
     * @param models the {@code models} array of a host, which is not changed
     * @return The models, or a copy with each {@code rotation [x, y, z]} turned into the same turn as yaw, pitch and roll
     */
    public static DataNode models(DataNode models, String owner) {
        if (models == null || !models.isArray()) {
            return models;
        }
        boolean legacy = false;
        for (DataNode node : models.elements()) {
            if (node.isObject() && node.get(ROTATION) != null) {
                legacy = true;
            }
        }
        if (!legacy) {
            return models;
        }
        DataNode copy = models.copy();
        for (DataNode node : copy.elements()) {
            if (!node.isObject() || node.get(ROTATION) == null) {
                continue;
            }
            List<Float> angles = angles(node.remove(ROTATION));
            if (angles == null) {
                continue;
            }
            Vector3f turn = yawPitchRoll(angles.get(0), angles.get(1), angles.get(2));
            fill(node, turn.x, turn.y, turn.z);
        }
        warn(owner, "host.models[].rotation", "yaw, pitch and roll");
        return copy;
    }

    /**
     * @return The yaw (x), pitch (y) and roll (z) in degrees that turn like Blockbench X, Y and Z angles in degrees
     */
    public static Vector3f yawPitchRoll(float x, float y, float z) {
        Matrix3f matrix = new Matrix3f().rotateZ((float) Math.toRadians(z)).rotateY((float) Math.toRadians(y)).rotateX((float) Math.toRadians(x));
        return Frames.angles(new Matrix4f(matrix));
    }

    static void fill(DataNode node, float yaw, float pitch, float roll) {
        put(node, "yaw", yaw);
        put(node, "pitch", pitch);
        put(node, "roll", roll);
    }

    static void put(DataNode node, String key, float value) {
        float rounded = Math.round(value * 10000) / 10000f;
        if (rounded != 0 && node.get(key) == null) {
            node.put(key, DataNode.of((double) rounded));
        }
    }

    static List<Float> angles(DataNode node) {
        if (node == null || !node.isArray() || node.elements().size() < 3) {
            return null;
        }
        for (DataNode element : node.elements().subList(0, 3)) {
            if (element.kind() != DataNode.Kind.NUMBER) {
                return null;
            }
        }
        return List.of(node.elements().get(0).asNumber().floatValue(), node.elements().get(1).asNumber().floatValue(), node.elements().get(2).asNumber().floatValue());
    }

    static void warn(String owner, String path, String replacement) {
        if (WARNED.add(owner + path)) {
            Empiric.LOGGER.warn("Prototype {} uses {}, which is deprecated and will be removed. Use {} instead", owner, path, replacement);
        }
    }
}
