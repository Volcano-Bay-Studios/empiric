package xyz.volcanobay.empiric.api.client.studio;

import xyz.volcanobay.empiric.client.studio.StudioDocument;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.data.schema.SchemaDocument;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.ui.UiTheme;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.widget.Completion;
import xyz.volcanobay.empiric.core.ui.widget.SchemaForm;

import java.util.List;
import java.util.function.Consumer;

/**
 * What a Studio window offers the editors, field editors, panels and preview contributors registered in {@link Studio}.
 * There is one per open Studio window.
 */
public interface StudioContext {

    /**
     * The file shown in the editor, or null when none is open.
     */
    StudioDocument current();

    /**
     * A form that edits the document through its schema, with problems, completion and inheritance hooked up. Fields
     * {@code custom} shows its own way come first, then the field editors registered with {@link Studio#field}.
     *
     * @param custom shows chosen fields a dedicated way, or null
     */
    SchemaForm form(StudioDocument document, SchemaDocument schema, CustomFields custom);

    /**
     * Suggestions for a value of the schema at the path, or null when there are none. See {@link CompletionSource}.
     */
    Completion.Completer completer(List<String> path, Schema schema);

    /**
     * The ids a reference may take, with tags when it allows them. Empty until the server sends them, after which the
     * editor is rebuilt.
     */
    List<String> options(Schema.Ref ref);

    /**
     * Opens the file of the category with this id, such as {@code prototypes} and {@code mymod:drill}. Shows a status
     * message when there is no such file.
     */
    void openEntry(String category, String id);

    /**
     * Brings the panel with this dock id to the front, such as one registered with {@link Studio#panel}.
     */
    void showPanel(String id);

    /**
     * Makes the path the focused one, so the form and the Preview show the same list entry.
     */
    void focus(List<String> path);

    /**
     * The path last focused in the form or picked in the Preview, or null.
     */
    List<String> focusedPath();

    /**
     * Shows a line of text in the status bar.
     */
    void status(String text);

    /**
     * Sends a request to the Studio server and calls back with the reply on the client thread.
     *
     * @param reply called with the reply, or null to ignore it
     */
    void request(DataNode action, Consumer<DataNode> reply);

    /**
     * The data type id of a category, such as {@code empiric:prototypes} for {@code prototypes}, or null.
     */
    String typeOfCategory(String category);

    /**
     * The theme the Studio window draws with, for sprites and colours of widgets built outside it.
     */
    UiTheme theme();

    /**
     * Shows chosen fields of a form a dedicated way.
     */
    interface CustomFields {

        /**
         * The widget for the field in place of the form's own, or null for the usual one.
         */
        Widget field(List<String> path, Schema schema, SchemaForm form);
    }
}
