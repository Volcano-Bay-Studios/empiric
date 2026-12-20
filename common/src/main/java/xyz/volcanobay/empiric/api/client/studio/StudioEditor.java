package xyz.volcanobay.empiric.api.client.studio;

import xyz.volcanobay.empiric.client.studio.StudioDocument;
import xyz.volcanobay.empiric.core.ui.Widget;

/**
 * A dedicated editor for the files of one data type, registered with {@link Studio#editor}. Every file also has a JSON
 * view, which Studio adds itself.
 */
public interface StudioEditor {

    /**
     * Makes the editor for a document. It reads and writes through the document, and asks the context for anything else.
     * Studio calls this again whenever the editor has to be rebuilt.
     */
    Widget create(StudioDocument document, StudioContext context);
}
