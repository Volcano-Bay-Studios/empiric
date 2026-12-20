package xyz.volcanobay.empiric.api.studio.preview;

import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.part.Frames;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

import java.util.List;

final class BuiltinGizmoKinds {

    static final GizmoKind POINT = new Builtin(0xFFFF9F43, BuiltinGizmoKinds::point);
    static final GizmoKind AIMED_POINT = new Builtin(0xFFFF6B9D, BuiltinGizmoKinds::aimedPoint);
    static final GizmoKind BOX = new Builtin(0xFF4DD0E1, BuiltinGizmoKinds::box);
    static final GizmoKind AREA = new Builtin(0xFFB388FF, BuiltinGizmoKinds::area);

    private static final float EPSILON = 0.0001f;

    private interface Maker {

        @Nullable PreviewItem make(List<String> path, String name, @Nullable DataNode value, int color);
    }

    private record Builtin(int defaultColor, Maker maker) implements GizmoKind {

        @Override
        public @Nullable PreviewItem item(List<String> path, String name, @Nullable DataNode value, int color) {
            return maker.make(path, name, value, color);
        }
    }

    private BuiltinGizmoKinds() {
    }

    private static PreviewItem point(List<String> path, String name, DataNode value, int color) {
        Vector3f at = vector(value);
        DataNode seed = value != null && value.isObject() ? pointObject(at) : PreviewValues.vector(at);
        PreviewEdit edit = PreviewEdit.builder()
                .move((entry, axis, amount) -> entry.isObject() ? Move.keys("x", "y", "z").apply(entry, axis, amount) : Move.wholeArray().apply(entry, axis, amount))
                .seed(seeded(seed))
                .build();
        return new PreviewItem(path, name, new Matrix4f().translation(at), centred(1.5f), color, edit, null);
    }

    private static PreviewItem aimedPoint(List<String> path, String name, DataNode value, int color) {
        Vector3f at = vector(field(value, "pos"));
        DataNode seed = DataNode.object();
        seed.put("pos", PreviewValues.vector(at));
        putAngles(seed, value);
        PreviewEdit edit = PreviewEdit.builder()
                .move((entry, axis, amount) -> {
                    straighten(entry, "pos");
                    return Move.vector("pos").apply(entry, axis, amount);
                })
                .turns(Turns.YAW_PITCH_ROLL)
                .seed(seeded(seed))
                .aims()
                .build();
        Matrix4f frame = Frames.rotate(new Matrix4f().translation(at), angle(value, "yaw"), angle(value, "pitch"), angle(value, "roll"));
        return new PreviewItem(path, name, frame, centred(1.5f), color, edit, null);
    }

    private static PreviewItem box(List<String> path, String name, DataNode value, int color) {
        Vector3f from = vector(field(value, "from"));
        Vector3f to = vector(field(value, "to"));
        DataNode seed = DataNode.object();
        seed.put("from", PreviewValues.vector(from));
        seed.put("to", PreviewValues.vector(to));
        PreviewEdit edit = PreviewEdit.builder()
                .move(BuiltinGizmoKinds::moveCorners)
                .resize(BuiltinGizmoKinds::resizeCorners)
                .seed(seeded(seed))
                .centreOnBox()
                .build();
        AABB box = new AABB(Math.min(from.x, to.x), Math.min(from.y, to.y), Math.min(from.z, to.z), Math.max(from.x, to.x), Math.max(from.y, to.y), Math.max(from.z, to.z));
        return new PreviewItem(path, name, new Matrix4f(), box, color, edit, null);
    }

    private static PreviewItem area(List<String> path, String name, DataNode value, int color) {
        Vector3f from = vector(field(value, "from"));
        Vector3f to = vector(field(value, "to"));
        DataNode seed = DataNode.object();
        seed.put("from", PreviewValues.vector(from));
        seed.put("to", PreviewValues.vector(to));
        putAngles(seed, value);
        PreviewEdit edit = PreviewEdit.builder()
                .move(BuiltinGizmoKinds::moveCorners)
                .turns(Turns.YAW_PITCH_ROLL)
                .resize(BuiltinGizmoKinds::resizeArea)
                .seed(seeded(seed))
                .aims()
                .build();
        Vector3f middle = from.add(to, new Vector3f()).mul(0.5f);
        Vector3f half = to.sub(from, new Vector3f()).absolute().mul(0.5f);
        Matrix4f frame = Frames.rotate(new Matrix4f().translation(middle), angle(value, "yaw"), angle(value, "pitch"), angle(value, "roll"));
        return new PreviewItem(path, name, frame, new AABB(-half.x, -half.y, -half.z, half.x, half.y, half.z), color, edit, null);
    }

    private static DataNode moveCorners(DataNode entry, int axis, float amount) {
        straighten(entry, "from");
        straighten(entry, "to");
        PreviewValues.add(entry, "from", axis, amount);
        PreviewValues.add(entry, "to", axis, amount);
        return entry;
    }

    private static DataNode resizeCorners(PreviewItem item, DataNode entry, int face, float amount) {
        straighten(entry, "from");
        straighten(entry, "to");
        return Resize.fromTo().apply(item, entry, face, amount);
    }

    private static DataNode resizeArea(PreviewItem item, DataNode entry, int face, float amount) {
        straighten(entry, "from");
        straighten(entry, "to");
        int axis = face / 2;
        Vector3f from = vector(entry.get("from"));
        Vector3f to = vector(entry.get("to"));
        float before = to.get(axis) - from.get(axis);
        if (Math.abs(before) < EPSILON) {
            return entry;
        }
        Resize.fromTo().apply(item, entry, face, amount);
        float grown = vector(entry.get("to")).get(axis) - vector(entry.get("from")).get(axis) - before;
        Vector3f local = new Vector3f();
        local.setComponent(axis, face % 2 == 1 ? grown / 2 : -grown / 2);
        Vector3f correction = Frames.rotate(new Matrix4f(), angle(entry, "yaw"), angle(entry, "pitch"), angle(entry, "roll")).transformDirection(new Vector3f(local)).sub(local);
        for (int i = 0; i < 3; i++) {
            if (Math.abs(correction.get(i)) > EPSILON) {
                PreviewValues.add(entry, "from", i, correction.get(i));
                PreviewValues.add(entry, "to", i, correction.get(i));
            }
        }
        return entry;
    }

    private static Seed seeded(DataNode seed) {
        return (item, tool, type, entry) -> seed.copy();
    }

    private static AABB centred(float size) {
        return new AABB(-size / 2, -size / 2, -size / 2, size / 2, size / 2, size / 2);
    }

    private static DataNode pointObject(Vector3f at) {
        DataNode object = DataNode.object();
        object.put("x", PreviewValues.clean(at.x));
        object.put("y", PreviewValues.clean(at.y));
        object.put("z", PreviewValues.clean(at.z));
        return object;
    }

    private static void putAngles(DataNode seed, @Nullable DataNode value) {
        seed.put("yaw", PreviewValues.clean(angle(value, "yaw")));
        seed.put("pitch", PreviewValues.clean(angle(value, "pitch")));
        seed.put("roll", PreviewValues.clean(angle(value, "roll")));
    }

    private static float angle(@Nullable DataNode value, String key) {
        return PreviewValues.number(value, key, -1);
    }

    private static @Nullable DataNode field(@Nullable DataNode value, String key) {
        return value != null && value.isObject() ? value.get(key) : null;
    }

    private static Vector3f vector(@Nullable DataNode node) {
        Vector3f result = new Vector3f();
        if (node == null) {
            return result;
        }
        if (node.isArray()) {
            for (int i = 0; i < 3; i++) {
                result.setComponent(i, PreviewValues.number(node, null, i));
            }
        } else if (node.isObject()) {
            result.set(PreviewValues.number(node, "x", -1), PreviewValues.number(node, "y", -1), PreviewValues.number(node, "z", -1));
        }
        return result;
    }

    private static void straighten(DataNode entry, String key) {
        DataNode current = entry.get(key);
        if (current != null && !current.isArray()) {
            entry.put(key, PreviewValues.vector(vector(current)));
        }
    }
}
