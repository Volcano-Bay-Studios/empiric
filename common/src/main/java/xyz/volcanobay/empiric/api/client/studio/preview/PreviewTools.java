package xyz.volcanobay.empiric.api.client.studio.preview;

import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.widget.Button;

/**
 * Where a {@link PreviewContributor} adds its controls to one Preview.
 */
public interface PreviewTools {

    /**
     * Adds a button to the Preview's toolbar, after the gizmo tools and the buttons added before it.
     *
     * @return the button, for setting a hint or watching state
     */
    Button button(String title, String hint, Runnable action);

    /**
     * Adds an empty row under the toolbar that belongs to the contributor. Fill and clear it whenever the scene changes.
     * An empty row takes no space.
     */
    Widget bar();
}
