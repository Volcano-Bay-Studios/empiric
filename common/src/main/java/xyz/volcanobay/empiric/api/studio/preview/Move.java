package xyz.volcanobay.empiric.api.studio.preview;

import xyz.volcanobay.empiric.core.data.tree.DataNode;

/**
 * How the move tool changes an entry, part of a {@link PreviewEdit}.
 */
@FunctionalInterface
public interface Move {

    /**
     * Moves the entry along an axis and returns the result.
     *
     * @param entry a copy of the entry that may be changed and returned
     * @param axis  0 for x, 1 for y and 2 for z
     */
    DataNode apply(DataNode entry, int axis, float amount);

    /**
     * Each axis is its own number key of the entry, such as {@code x}, {@code y} and {@code z}.
     */
    static Move keys(String x, String y, String z) {
        String[] keys = {x, y, z};
        return (entry, axis, amount) -> {
            entry.put(keys[axis], PreviewValues.clean(PreviewValues.number(entry, keys[axis], -1) + amount));
            return entry;
        };
    }

    /**
     * The entry holds an x, y and z array at the key, such as {@code offset}.
     */
    static Move vector(String key) {
        return (entry, axis, amount) -> {
            PreviewValues.add(entry, key, axis, amount);
            return entry;
        };
    }

    /**
     * The entry is an x, y and z array itself.
     */
    static Move wholeArray() {
        return (entry, axis, amount) -> {
            DataNode holder = DataNode.object();
            holder.put("value", entry);
            PreviewValues.add(holder, "value", axis, amount);
            return holder.get("value");
        };
    }

    /**
     * The entry is a box array of two corners, {@code [x1, y1, z1, x2, y2, z2]}, and both corners move.
     */
    static Move wholeBox() {
        return (entry, axis, amount) -> {
            DataNode holder = DataNode.object();
            holder.put("value", entry);
            PreviewValues.add(holder, "value", axis, amount);
            PreviewValues.add(holder, "value", axis + 3, amount);
            return holder.get("value");
        };
    }
}
