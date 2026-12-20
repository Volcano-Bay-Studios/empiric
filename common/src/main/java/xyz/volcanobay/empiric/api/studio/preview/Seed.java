package xyz.volcanobay.empiric.api.studio.preview;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.module.PointSpec;
import xyz.volcanobay.empiric.api.thing.PartPoints;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

import java.util.List;
import java.util.function.Function;

/**
 * What an entry starts from before a drag, part of a {@link PreviewEdit}. See {@link PreviewEdit#seed}.
 */
@FunctionalInterface
public interface Seed {

    /**
     * Leaves the entry as it is.
     */
    Seed NONE = (item, tool, type, entry) -> null;

    /**
     * @param entry the entry as the game sees it, or null
     * @return the value to start from, or null for none
     */
    @Nullable DataNode seed(PreviewItem item, PreviewEdit.Tool tool, PartType type, @Nullable DataNode entry);

    /**
     * Makes sure the entry is an object, for entries such as a pose that may not exist yet.
     */
    static Seed object() {
        return (item, tool, type, entry) -> DataNode.object();
    }

    /**
     * Makes sure the entry is an object with an x, y and z array at the key, filled from the part type when missing.
     */
    static Seed object(String key, Function<PartType, Vector3f> value) {
        return (item, tool, type, entry) -> {
            DataNode seed = DataNode.object();
            seed.put(key, PreviewValues.vector(value.apply(type)));
            return seed;
        };
    }

    /**
     * Starts a missing entry as an x, y and z array from the part type.
     */
    static Seed array(Function<PartType, Vector3f> value) {
        return (item, tool, type, entry) -> PreviewValues.vector(value.apply(type));
    }

    /**
     * For the entries of the part's points list. On the first rotate of a point that aims out from the middle of the
     * part, writes the {@code yaw}, {@code pitch} and {@code roll} it aims at, so turning starts from where it points.
     */
    static Seed pointAim() {
        return (item, tool, type, entry) -> {
            if (tool != PreviewEdit.Tool.ROTATE) {
                return null;
            }
            List<String> path = item.path();
            int index = Integer.parseInt(path.get(path.size() - 1));
            List<PointSpec> points = PartPoints.points(type);
            if (entry == null || !entry.isObject() || entry.get("yaw") != null || entry.get("pitch") != null || index >= points.size()) {
                return null;
            }
            Vector3f angles = PartPoints.angles(type, points.get(index));
            DataNode aim = DataNode.object();
            aim.put("yaw", PreviewValues.clean(angles.x));
            aim.put("pitch", PreviewValues.clean(angles.y));
            aim.put("roll", PreviewValues.clean(angles.z));
            return aim;
        };
    }
}
