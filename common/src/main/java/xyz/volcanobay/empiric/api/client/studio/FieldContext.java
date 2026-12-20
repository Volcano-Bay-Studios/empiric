package xyz.volcanobay.empiric.api.client.studio;

import xyz.volcanobay.empiric.client.studio.StudioDocument;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.ui.widget.SchemaForm;

import java.util.List;

/**
 * Where a {@link FieldEditor} is asked for a body.
 *
 * @param form     the form the field is in, for building nested fields the usual way
 * @param document the file being edited
 * @param context  the Studio window
 * @param path     the field's path in the document
 * @param schema   the field's resolved schema
 */
public record FieldContext(SchemaForm form, StudioDocument document, StudioContext context, List<String> path, Schema schema) {
}
