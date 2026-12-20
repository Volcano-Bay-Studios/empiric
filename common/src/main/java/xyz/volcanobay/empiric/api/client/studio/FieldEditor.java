package xyz.volcanobay.empiric.api.client.studio;

import xyz.volcanobay.empiric.core.ui.Widget;

/**
 * Shows one field of a data type its own way in Studio's forms, registered with {@link Studio#field}.
 */
public interface FieldEditor {

    /**
     * The body of the field. The caller supplies the title around it, such as a card's header. Return null to use the usual rendering for the field.
     */
    Widget body(FieldContext context);
}
