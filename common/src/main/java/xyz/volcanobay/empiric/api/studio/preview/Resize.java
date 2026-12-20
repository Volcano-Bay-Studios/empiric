package xyz.volcanobay.empiric.api.studio.preview;

import net.minecraft.core.Direction;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

/**
 * How the resize tool changes an entry, part of a {@link PreviewEdit}. A face is its axis times two, plus one for the
 * maximum side, and a positive amount pulls it outwards.
 */
@FunctionalInterface
public interface Resize {

    /**
     * Pulls a face of the item by an amount and returns the result.
     *
     * @param entry a copy of the entry that may be changed and returned
     */
    DataNode apply(PreviewItem item, DataNode entry, int face, float amount);

    /**
     * The entry has an {@code x, y, z} corner and a {@code width, height, depth} size. Pulling a minimum face moves the
     * corner so the other side stays put. Sizes don't go below 0.
     */
    static Resize corner() {
        String[] position = {"x", "y", "z"};
        String[] size = {"width", "height", "depth"};
        return (item, entry, face, amount) -> {
            int axis = face / 2;
            boolean max = face % 2 == 1;
            float current = PreviewValues.number(entry, size[axis], -1);
            float grown = Math.max(0, current + amount);
            if (!max) {
                entry.put(position[axis], PreviewValues.clean(PreviewValues.number(entry, position[axis], -1) - (grown - current)));
            }
            entry.put(size[axis], PreviewValues.clean(grown));
            return entry;
        };
    }

    /**
     * The entry has a {@code width, height, depth} size around its origin, so both sides of an axis move together.
     * Sizes don't go below 0.
     */
    static Resize centred() {
        String[] size = {"width", "height", "depth"};
        return (item, entry, face, amount) -> {
            int axis = face / 2;
            entry.put(size[axis], PreviewValues.clean(Math.max(0, PreviewValues.number(entry, size[axis], -1) + 2 * amount)));
            return entry;
        };
    }

    /**
     * The entry has one size number at the key for every axis, centred on its origin.
     *
     * @param min the smallest size
     */
    static Resize scalar(String key, float min) {
        return (item, entry, face, amount) -> {
            entry.put(key, PreviewValues.clean(Math.max(min, PreviewValues.number(entry, key, -1) + 2 * amount)));
            return entry;
        };
    }

    /**
     * The entry has a {@code scale} array that grows the item's box, so pulling a face by a pixel adds a pixel to the
     * box along that axis. A missing scale counts as 1, and a scale doesn't go below 0.05.
     */
    static Resize scale() {
        return (item, entry, face, amount) -> {
            int axis = face / 2;
            DataNode scale = entry.get("scale");
            float current = scale != null && scale.isArray() && scale.elements().size() > axis ? PreviewValues.number(entry, "scale", axis) : 1;
            for (int i = 0; i < 3; i++) {
                if (scale == null || !scale.isArray() || scale.elements().size() <= i) {
                    PreviewValues.set(entry, "scale", i, 1);
                }
            }
            float extent = (float) Math.max(0.5, item.box().max(Direction.Axis.values()[axis]) - item.box().min(Direction.Axis.values()[axis]));
            PreviewValues.set(entry, "scale", axis, Math.max(0.05f, current + amount / extent));
            return entry;
        };
    }

    /**
     * The entry is a box array of two corners itself, {@code [x1, y1, z1, x2, y2, z2]}. A face never passes the other
     * side.
     */
    static Resize box6() {
        return (item, entry, face, amount) -> {
            DataNode holder = DataNode.object();
            holder.put("value", entry);
            int axis = face / 2;
            boolean max = face % 2 == 1;
            int index = max ? axis + 3 : axis;
            float moved = PreviewValues.number(holder, "value", index) + (max ? amount : -amount);
            float other = PreviewValues.number(holder, "value", max ? axis : axis + 3);
            PreviewValues.set(holder, "value", index, max ? Math.max(other, moved) : Math.min(other, moved));
            return holder.get("value");
        };
    }

    /**
     * The entry has {@code from} and {@code to} corner arrays. A face never passes the other side.
     */
    static Resize fromTo() {
        return (item, entry, face, amount) -> {
            int axis = face / 2;
            boolean max = face % 2 == 1;
            String key = max ? "to" : "from";
            float moved = PreviewValues.number(entry, key, axis) + (max ? amount : -amount);
            float other = PreviewValues.number(entry, max ? "from" : "to", axis);
            PreviewValues.set(entry, key, axis, max ? Math.max(other, moved) : Math.min(other, moved));
            return entry;
        };
    }

    /**
     * The entry is a size array itself, in whole pixels from its minimum corner, so either face of an axis changes the
     * size.
     *
     * @param min the smallest size
     * @param max the largest size
     */
    static Resize wholeSize(int min, int max) {
        return (item, entry, face, amount) -> {
            DataNode holder = DataNode.object();
            holder.put("value", entry);
            int axis = face / 2;
            PreviewValues.set(holder, "value", axis, Math.clamp(Math.round(PreviewValues.number(holder, "value", axis) + amount), min, max));
            return holder.get("value");
        };
    }
}
