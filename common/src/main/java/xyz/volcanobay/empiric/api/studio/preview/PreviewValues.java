package xyz.volcanobay.empiric.api.studio.preview;

import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads and writes the numbers of document entries the way the Preview's edits do.
 */
public final class PreviewValues {

    private PreviewValues() {
    }

    /**
     * The number at a key of an object, or at an element of the array there. Missing values and nulls read as 0.
     *
     * @param key     the key, or null for the entry itself
     * @param element the array element, or -1 for the value itself
     */
    public static float number(DataNode entry, String key, int element) {
        DataNode value = entry;
        if (key != null) {
            value = entry != null && entry.isObject() ? entry.get(key) : null;
        }
        if (element >= 0) {
            value = value != null && value.isArray() && element < value.elements().size() ? value.elements().get(element) : null;
        }
        return value == null || value.isNull() ? 0 : value.asNumber().floatValue();
    }

    /**
     * Adds to an element of the array at a key, growing the array with zeros as needed.
     */
    public static void add(DataNode entry, String key, int element, float amount) {
        set(entry, key, element, number(entry, key, element) + amount);
    }

    /**
     * Sets an element of the array at a key, growing the array with zeros as needed. The array is replaced, not changed.
     */
    public static void set(DataNode entry, String key, int element, float value) {
        DataNode array = entry.get(key);
        DataNode rebuilt = DataNode.array();
        int size = Math.max(element + 1, array != null && array.isArray() ? array.elements().size() : 0);
        for (int i = 0; i < size; i++) {
            if (i == element) {
                rebuilt.add(clean(value));
            } else {
                rebuilt.add(array != null && array.isArray() && i < array.elements().size() ? array.elements().get(i) : DataNode.of(0L));
            }
        }
        entry.put(key, rebuilt);
    }

    /**
     * The numbers of an array, with nulls as 0. Empty when the node isn't an array.
     */
    public static List<Float> floats(DataNode node) {
        List<Float> values = new ArrayList<>();
        if (node != null && node.isArray()) {
            for (DataNode element : node.elements()) {
                values.add(element.isNull() ? 0 : element.asNumber().floatValue());
            }
        }
        return values;
    }

    /**
     * An array of the values, each rounded with {@link #clean}.
     */
    public static DataNode vector(List<Float> values) {
        DataNode array = DataNode.array();
        for (float value : values) {
            array.add(clean(value));
        }
        return array;
    }

    /**
     * An array of the vector's x, y and z, each rounded with {@link #clean}.
     */
    public static DataNode vector(Vector3fc value) {
        return vector(List.of(value.x(), value.y(), value.z()));
    }

    /**
     * The value rounded to two decimals, written as a whole number when it is one.
     */
    public static DataNode clean(float value) {
        double rounded = Math.round(value * 100) / 100.0;
        return rounded == Math.rint(rounded) ? DataNode.of((long) rounded) : DataNode.of(rounded);
    }

    /**
     * The middle of the box.
     */
    public static Vector3f middle(AABB box) {
        return new Vector3f((float) (box.minX + box.maxX) / 2, (float) (box.minY + box.maxY) / 2, (float) (box.minZ + box.maxZ) / 2);
    }

    /**
     * The angle in degrees, brought into -180 to 180.
     */
    public static float wrapDegrees(float angle) {
        return (float) (angle - 360 * Math.floor((angle + 180) / 360));
    }
}
