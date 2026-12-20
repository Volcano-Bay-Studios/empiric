package xyz.volcanobay.empiric.api.thing;

import org.jetbrains.annotations.Nullable;

/**
 * A condition on a synced field, written as {@code mymod:module.field}, or {@code !mymod:module.field} to need the
 * field to be false. An empty text always passes.
 */
public record FieldCondition(String text, boolean negated, @Nullable FieldRef ref) {

    public static FieldCondition parse(String text) {
        boolean negated = text.startsWith("!");
        return new FieldCondition(text, negated, FieldRef.parse(negated ? text.substring(1) : text));
    }

    public boolean isEmpty() {
        return text.isEmpty();
    }

    /**
     * @return Why the condition can't be used, or null if it can or it is empty
     */
    public @Nullable String problem() {
        if (isEmpty()) {
            return null;
        }
        if (ref == null) {
            return "expected a field reference like mymod:module.field but found " + text;
        }
        return ref.problem();
    }

    /**
     * @return Whether the thing passes. A missing module or a malformed reference counts as false.
     */
    public boolean test(Thing thing) {
        return isEmpty() || ref != null && passes(ref.read(thing));
    }

    /**
     * @param value what the field reads as, or null if it can't be read
     * @return Whether the value passes
     */
    public boolean passes(@Nullable Object value) {
        if (isEmpty()) {
            return true;
        }
        return value != null && ModuleFields.asBool(value) != negated;
    }
}
