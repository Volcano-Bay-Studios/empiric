package xyz.volcanobay.empiric.api.thing;

import xyz.volcanobay.empiric.core.circuit.CircuitKinds;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.attachment.EmpiricAttachments;
import xyz.volcanobay.empiric.api.event.EmpiricEvents;
import xyz.volcanobay.empiric.api.event.ThingEvents;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.spec.ObjectSpec;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.ui.bind.ModuleField;

import java.util.Objects;

/**
 * Reads and writes the synced {@code @Data} fields of modules by module type id and field id, without the module's
 * class. Only boolean, number and String fields that have a setter can be used. Values are always one of three kinds,
 * {@link CircuitKinds#BOOL} read as a {@link Boolean}, {@link CircuitKinds#NUMBER} read as a {@link Double} and {@link CircuitKinds#TEXT} read as a
 * {@link String}.
 *
 * <p>A write through {@link #write} raises {@link ThingEvents.FieldChanged} on the thing when the value changes, on the
 * server and on a client. Plain assignment to a field raises nothing, so a module that edits its own field calls
 * {@link #changed} afterwards. On the server a write also marks the field to sync.
 */
public final class ModuleFields {


    private ModuleFields() {
    }

    /**
     * @return The thing's module of that type, or null if the type doesn't exist or the thing doesn't have it
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static @Nullable Module<?> module(Thing thing, String moduleId) {
        if (!thing.hasModules()) {
            return null;
        }
        ModuleType type = thingType(moduleId);
        return type == null ? null : (Module<?>) thing.modules().get(type);
    }

    /**
     * @return {@link CircuitKinds#BOOL}, {@link CircuitKinds#NUMBER} or {@link CircuitKinds#TEXT} for a usable field of a thing module type, or null
     */
    public static @Nullable String kind(String moduleId, String field) {
        ModuleType<?, ?> type = thingType(moduleId);
        if (type == null) {
            return null;
        }
        return kind(type.spec(), field);
    }

    /**
     * @return {@link CircuitKinds#BOOL}, {@link CircuitKinds#NUMBER} or {@link CircuitKinds#TEXT} for a usable field of the module, or null
     */
    public static @Nullable String kind(Module<?> module, String field) {
        return kind(module.spec(), field);
    }

    /**
     * @return Why the field can't be used, or null if it can
     */
    public static @Nullable String problem(String moduleId, String field) {
        ModuleType<?, ?> type = thingType(moduleId);
        if (type == null) {
            return EmpiricCore.modules().type(moduleId) == null ? "no module type " + moduleId : moduleId + " doesn't attach to things";
        }
        if (kind(type.spec(), field) == null) {
            return moduleId + " has no synced boolean, number or text field " + field + " that can be set";
        }
        return null;
    }

    /**
     * @return The field's value as a Boolean, Double or String, or null if the field can't be used
     */
    public static @Nullable Object read(Module<?> module, String field) {
        ModuleField binding = binding(module.spec(), field);
        return binding == null ? null : normalize(binding.read(module));
    }

    /**
     * @return The field's value as a Boolean, Double or String, or null if the thing lacks the module or the field can't
     * be used
     */
    public static @Nullable Object read(Thing thing, String moduleId, String field) {
        Module<?> module = module(thing, moduleId);
        return module == null ? null : read(module, field);
    }

    /**
     * Sets a field, turning the value into the field's own type. A Boolean, number or String can be given for any kind,
     * so a number sets a boolean field to whether it isn't 0, and a number field rounds to its integer type. For a
     * {@link NamedFieldValues} module, text naming a value sets that value, and text that is neither a name nor a
     * number changes nothing.
     *
     * @return Whether the field exists and its value changed
     */
    public static boolean write(Module<?> module, String field, @Nullable Object value) {
        ModuleField binding = binding(module.spec(), field);
        if (binding == null || value == null) {
            return false;
        }
        String kind = kindOf(binding.type());
        if (value instanceof String text && kind.equals(CircuitKinds.NUMBER) && module instanceof NamedFieldValues named) {
            Integer number = named.valueOfName(field, text);
            if (number != null) {
                value = number;
            } else if (Double.isNaN(asNumber(text, Double.NaN))) {
                return false;
            }
        }
        Object next = coerce(binding.type(), kind, value);
        Object old = normalize(binding.read(module));
        if (Objects.equals(old, normalize(next))) {
            return false;
        }
        binding.write(module, next);
        publish(module, field, old, normalize(next));
        return true;
    }

    /**
     * @return Whether the thing has the module, the field exists and its value changed
     */
    public static boolean write(Thing thing, String moduleId, String field, @Nullable Object value) {
        Module<?> module = module(thing, moduleId);
        return module != null && write(module, field, value);
    }

    /**
     * For a module that edited one of its fields itself. It raises {@link ThingEvents.FieldChanged} if the value now
     * differs from {@code old}, and on the server marks the field to sync.
     *
     * @param old The value the field had before the edit, as a Boolean, Number or String
     */
    public static void changed(Module<?> module, String field, @Nullable Object old) {
        ModuleField binding = binding(module.spec(), field);
        if (binding == null) {
            return;
        }
        Object now = normalize(binding.read(module));
        Object before = normalize(old);
        if (!Objects.equals(before, now)) {
            publish(module, field, before, now);
        }
    }

    /**
     * @return The value as a boolean, where a number is true unless it is 0 and a String is true if it is "true"
     */
    public static boolean asBool(@Nullable Object value) {
        return CircuitKinds.asBool(value);
    }

    /**
     * @return The value as a number, where true is 1, false is 0 and a String that isn't a number is {@code fallback}
     */
    public static double asNumber(@Nullable Object value, double fallback) {
        return CircuitKinds.asNumber(value, fallback);
    }

    /**
     * @return The value as text, where a whole number has no decimal point
     */
    public static String asText(@Nullable Object value) {
        return CircuitKinds.asText(value);
    }

    private static @Nullable ModuleType<?, ?> thingType(String moduleId) {
        ModuleType<?, ?> type = EmpiricCore.modules().type(moduleId);
        return type == null || type.attachmentType() != EmpiricAttachments.THING ? null : type;
    }

    private static void publish(Module<?> module, String field, @Nullable Object old, @Nullable Object now) {
        if (module.side() == Side.SERVER) {
            module.markDirty(field);
        }
        if (module.attachment() instanceof Thing thing) {
            EmpiricEvents.raise(thing, new ThingEvents.FieldChanged(thing, new FieldRef(module.type().id(), field), old, now));
        }
    }

    private static @Nullable Object normalize(@Nullable Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        return value;
    }

    private static Object coerce(Class<?> type, String kind, Object value) {
        if (kind.equals(CircuitKinds.BOOL)) {
            return asBool(value);
        }
        if (kind.equals(CircuitKinds.TEXT)) {
            return asText(value);
        }
        return ModuleField.number(asNumber(value, 0), type);
    }

    private static @Nullable ModuleField binding(ObjectSpec<?> spec, String field) {
        ModuleField found = ModuleField.find(spec, field);
        return found != null && found.settable() && kindOf(found.type()) != null ? found : null;
    }

    private static @Nullable String kind(ObjectSpec<?> spec, String field) {
        ModuleField binding = binding(spec, field);
        return binding == null ? null : kindOf(binding.type());
    }

    private static @Nullable String kindOf(Class<?> type) {
        if (type == boolean.class || type == Boolean.class) {
            return CircuitKinds.BOOL;
        }
        if (type == String.class) {
            return CircuitKinds.TEXT;
        }
        boolean number = type == int.class || type == Integer.class || type == long.class || type == Long.class || type == float.class || type == Float.class
                || type == double.class || type == Double.class || type == short.class || type == Short.class || type == byte.class || type == Byte.class;
        return number ? CircuitKinds.NUMBER : null;
    }
}
