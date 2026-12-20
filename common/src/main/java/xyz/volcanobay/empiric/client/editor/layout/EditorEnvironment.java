package xyz.volcanobay.empiric.client.editor.layout;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.ui.UiHost;

import java.util.List;

/**
 * What the layout editor needs from outside the widget tree: a host for the preview, and the modules a
 * preview can bind to. The client gives fonts and modules.
 */
public interface EditorEnvironment {

    /**
     * A host for the preview's own widget tree, so it gets fonts and themes but can't close the editor.
     */
    UiHost previewHost();

    /**
     * Modules on this side that some screen is registered for, which the preview can bind to.
     */
    List<Module<?>> modules();
}
