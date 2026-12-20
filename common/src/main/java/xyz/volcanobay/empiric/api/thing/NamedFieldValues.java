package xyz.volcanobay.empiric.api.thing;

import org.jetbrains.annotations.Nullable;

/**
 * Implemented by a module with number fields whose values have names, such as the state of a model. {@link ModuleFields}
 * writes a name given as text to such a field as the number the module gives for it, so behavior graphs and controls
 * can set it by name.
 */
public interface NamedFieldValues {

    /**
     * @param field the id of a field of the module
     * @param name  the text being written to the field
     * @return The number the name stands for, or null if the field has no value of that name
     */
    @Nullable Integer valueOfName(String field, String name);
}
