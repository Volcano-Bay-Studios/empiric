package xyz.volcanobay.empiric.api.studio.preview;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

import java.util.ArrayList;
import java.util.List;

/**
 * How the pivot tool changes an entry, part of a {@link PreviewEdit}.
 */
@FunctionalInterface
public interface Pivot {

    /**
     * Moves the entry's pivot along an axis of the item's frame and returns the result.
     *
     * @param entry a copy of the entry that may be changed and returned
     */
    DataNode apply(PreviewItem item, DataNode entry, int axis, float amount);

    /**
     * The pivot in the item's box frame, where its handles centre, or null to centre them as usual.
     *
     * @param entry the entry as the game sees it, or null
     */
    default @Nullable Vector3f centre(PreviewItem item, @Nullable DataNode entry) {
        return null;
    }

    /**
     * The entry holds the pivot as an x, y and z array at the key. A missing pivot counts as 0.
     */
    static Pivot vector(String key) {
        return (item, entry, axis, amount) -> {
            PreviewValues.add(entry, key, axis, amount);
            return entry;
        };
    }

    /**
     * The entry holds the pivot as an x, y and z array at the key, and a missing pivot is the middle of the item's box.
     */
    static Pivot vectorOrMiddle(String key) {
        return new Pivot() {
            @Override
            public DataNode apply(PreviewItem item, DataNode entry, int axis, float amount) {
                List<Float> pivot = PreviewValues.floats(entry.get(key));
                if (pivot.size() < 3) {
                    Vector3f middle = PreviewValues.middle(item.box());
                    pivot = new ArrayList<>(List.of(middle.x, middle.y, middle.z));
                }
                pivot.set(axis, pivot.get(axis) + amount);
                entry.put(key, PreviewValues.vector(pivot));
                return entry;
            }

            @Override
            public Vector3f centre(PreviewItem item, @Nullable DataNode entry) {
                if (entry != null) {
                    List<Float> pivot = PreviewValues.floats(entry.get(key));
                    if (pivot.size() >= 3) {
                        return new Vector3f(pivot.get(0), pivot.get(1), pivot.get(2));
                    }
                }
                return PreviewValues.middle(item.box());
            }
        };
    }
}
