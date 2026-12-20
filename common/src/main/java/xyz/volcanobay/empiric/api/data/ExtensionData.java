package xyz.volcanobay.empiric.api.data;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The extension keys of one data entry. It keeps every key as raw data and reads the registered ones as their classes
 * on request. It never changes after it is made.
 */
public class ExtensionData {

    private final DataNode node;
    private final Extensions registry;
    private final Map<Class<?>, Object> cache = new ConcurrentHashMap<>();

    public ExtensionData(DataNode node, Extensions registry) {
        this.node = node.isObject() ? node.copy() : DataNode.object();
        this.registry = registry;
    }

    public Extensions registry() {
        return registry;
    }

    /**
     * @return The raw data under the key, or null if there is none
     */
    public @Nullable DataNode raw(String key) {
        DataNode found = node.get(key);
        return found == null ? null : found.copy();
    }

    /**
     * @return The data of the registered class, or null if the class isn't registered, the key is missing or reading
     * failed
     */
    @SuppressWarnings("unchecked")
    public <T> @Nullable T get(Class<T> type) {
        Object cached = cache.get(type);
        if (cached != null) {
            return (T) cached;
        }
        String key = registry.key(type);
        if (key == null) {
            return null;
        }
        DataNode found = node.get(key);
        if (found == null || found.isNull()) {
            return null;
        }
        T read = registry.read(type, found, null);
        if (read != null) {
            cache.put(type, read);
        }
        return read;
    }

    public boolean isEmpty() {
        return node.entries().isEmpty();
    }

    /**
     * @return A copy of every key as an object
     */
    public DataNode node() {
        return node.copy();
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof ExtensionData other && node.equals(other.node);
    }

    @Override
    public int hashCode() {
        return node.hashCode();
    }
}
