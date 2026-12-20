package xyz.volcanobay.empiric.api.action;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.thing.FieldCondition;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

import java.util.Map;

/**
 * One entry of a prototype's {@code empiric:actions} type module. In data it is either the name of the input that runs
 * it, such as {@code "toggle": "use"}, or an object with an optional {@code "input"}, an optional {@code "when"} and
 * any other keys, which are kept as extension data for mods to read.
 */
public final class ActionSpec {

    private final String id;
    private final String input;
    private final String when;
    private final DataNode extras;
    private final Map<String, Object> parsed;

    ActionSpec(String id, String input, String when, DataNode extras, Map<String, Object> parsed) {
        this.id = id;
        this.input = input;
        this.when = when;
        this.extras = extras;
        this.parsed = parsed;
    }

    public String id() {
        return id;
    }

    /**
     * @return The name of the input bound to the action, or empty if no input runs it and only code does
     */
    public String input() {
        return input;
    }

    /**
     * @return The field reference that must be true for the action to run, starting with {@code !} when it must be
     * false, or empty when the action always may run
     */
    public String when() {
        return when;
    }

    /**
     * Whether the action's {@code when} lets it run on the thing now. A missing module or a malformed reference counts
     * as false.
     */
    public boolean allows(Thing thing) {
        return FieldCondition.parse(when).test(thing);
    }

    /**
     * @return Every key of the entry other than {@code input} and {@code when}, as an object. Don't change it
     */
    public DataNode extras() {
        return extras;
    }

    /**
     * @return The raw value of an extension key, or null if the entry doesn't have it
     */
    public @Nullable DataNode extra(String key) {
        DataNode value = extras.get(key);
        return value == null || value.isNull() ? null : value;
    }

    /**
     * Reads the extension registered for the class with {@link Actions#extension}.
     *
     * @return The value, or null if the entry doesn't have the key, it couldn't be read, or no extension has the class
     */
    public <T> @Nullable T extra(Class<T> type) {
        String key = Actions.extensions().key(type);
        if (key == null) {
            return null;
        }
        Object value = parsed.get(key);
        if (value == null) {
            DataNode node = extra(key);
            value = node == null ? null : Actions.extensions().read(type, node, null);
        }
        return type.isInstance(value) ? type.cast(value) : null;
    }

    @Override
    public String toString() {
        return "ActionSpec[" + id + "]";
    }
}
