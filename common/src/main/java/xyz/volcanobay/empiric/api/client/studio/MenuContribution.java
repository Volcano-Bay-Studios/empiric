package xyz.volcanobay.empiric.api.client.studio;

import xyz.volcanobay.empiric.core.ui.ContextEntry;

import java.util.List;

/**
 * Entries added to a menu of Studio's menu bar, registered with {@link Studio#menu}.
 */
public interface MenuContribution {

    /**
     * The entries to show, called each time the menu opens.
     */
    List<ContextEntry> entries(StudioContext context);
}
