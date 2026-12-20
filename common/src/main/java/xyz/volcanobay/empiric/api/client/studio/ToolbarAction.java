package xyz.volcanobay.empiric.api.client.studio;

import xyz.volcanobay.empiric.client.studio.StudioDocument;
import xyz.volcanobay.empiric.core.ui.Widget;

/**
 * A button or other widget on the toolbar of open files, registered with {@link Studio#toolbar}.
 */
public interface ToolbarAction {

    /**
     * The widget for this document's toolbar, or null to add nothing for it. Called whenever the toolbar is rebuilt.
     */
    Widget create(StudioDocument document, StudioContext context);
}
