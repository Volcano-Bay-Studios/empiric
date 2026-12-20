package xyz.volcanobay.empiric.api.studio.preview;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The registry of {@link GizmoKind}s by id. Empiric's own kinds are {@code empiric:point}, a {@code [x, y, z]} array or
 * {@code x}, {@code y} and {@code z} object, {@code empiric:aimed_point}, an object with {@code pos}, {@code yaw},
 * {@code pitch} and {@code roll}, {@code empiric:box}, an object with {@code from} and {@code to}, and
 * {@code empiric:area}, a box with {@code yaw}, {@code pitch} and {@code roll} about its middle. Every vector is read
 * as an array or as an object with {@code x}, {@code y} and {@code z}, and is written back as an array.
 */
public final class GizmoKinds {

    private static final Map<String, GizmoKind> KINDS = new ConcurrentHashMap<>();

    static {
        KINDS.put("empiric:point", BuiltinGizmoKinds.POINT);
        KINDS.put("empiric:aimed_point", BuiltinGizmoKinds.AIMED_POINT);
        KINDS.put("empiric:box", BuiltinGizmoKinds.BOX);
        KINDS.put("empiric:area", BuiltinGizmoKinds.AREA);
    }

    private GizmoKinds() {
    }

    /**
     * Registers a kind. An id that is already registered is replaced.
     */
    public static void register(String id, GizmoKind kind) {
        KINDS.put(id, kind);
    }

    /**
     * The kind with the id, or null.
     */
    public static @Nullable GizmoKind get(String id) {
        return KINDS.get(id);
    }

    /**
     * The ids of all kinds, in alphabetical order.
     */
    public static List<String> ids() {
        return KINDS.keySet().stream().sorted().toList();
    }
}
