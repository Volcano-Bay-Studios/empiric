package xyz.volcanobay.empiric.api.data;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.DataContext;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.data.Spec;
import xyz.volcanobay.empiric.core.data.SpecRegistry;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.data.tree.TreeDataBuffer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The typed extension keys of one kind of data entry, such as the slots of a part. A mod registers a key with the
 * class its value is read as, either a record or a class with {@code @Data} fields. Studio shows registered keys as
 * fields, and keys nobody registered are still kept and readable raw.
 */
public final class Extensions {

    private final String what;
    private final Set<String> reserved;
    private final Map<String, Class<?>> types = new LinkedHashMap<>();

    /**
     * @param what     What the entries are called, used in messages
     * @param reserved Keys the entries use themselves, which can't be extensions
     */
    public Extensions(String what, Set<String> reserved) {
        this.what = what;
        this.reserved = Set.copyOf(reserved);
    }

    /**
     * Registers typed data under the key. Call it during mod setup, before data loads.
     *
     * @throws IllegalArgumentException if the key is reserved or another class already has it
     */
    public synchronized <T> void register(String key, Class<T> type) {
        if (reserved.contains(key)) {
            throw new IllegalArgumentException("The " + what + " key " + key + " is reserved");
        }
        Class<?> existing = types.get(key);
        if (existing != null && existing != type) {
            throw new IllegalArgumentException("The " + what + " extension " + key + " is already registered for " + existing.getName());
        }
        types.put(key, type);
    }

    public synchronized @Nullable Class<?> type(String key) {
        return types.get(key);
    }

    public synchronized @Nullable String key(Class<?> type) {
        for (Map.Entry<String, Class<?>> entry : types.entrySet()) {
            if (entry.getValue() == type) {
                return entry.getKey();
            }
        }
        return null;
    }

    /**
     * @return Every registered key with its class, in registration order
     */
    public synchronized Map<String, Class<?>> all() {
        return new LinkedHashMap<>(types);
    }

    /**
     * Reads the node as the class.
     *
     * @param problems Receives a line for each problem, or null to ignore them
     * @return The value, or null if reading failed
     */
    public <T> @Nullable T read(Class<T> type, DataNode node, @Nullable List<String> problems) {
        SpecRegistry specs = EmpiricCore.specs();
        List<String> found = problems == null ? new ArrayList<>() : problems;
        DataContext context = specs.context(Encoding.KEYED).with(DataContext.PROBLEMS, found);
        try {
            Spec<T> spec = type.isRecord() ? specs.spec(type) : specs.objectSpec(type);
            return spec.read(TreeDataBuffer.reader(node), context);
        } catch (RuntimeException e) {
            found.add(": " + e.getMessage());
            return null;
        }
    }

    /**
     * @return The spec that reads and describes values of the class
     */
    public Spec<?> spec(Class<?> type) {
        SpecRegistry specs = EmpiricCore.specs();
        return type.isRecord() ? specs.spec(type) : specs.objectSpec(type);
    }
}
