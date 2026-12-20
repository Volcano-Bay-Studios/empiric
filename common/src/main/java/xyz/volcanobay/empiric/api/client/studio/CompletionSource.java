package xyz.volcanobay.empiric.api.client.studio;

import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.ui.widget.Completion;

import java.util.List;

/**
 * Makes the suggestions for a kind of text field, registered with {@link Studio#completion} for a schema format or with
 * {@link Studio#completionFallback}.
 */
public interface CompletionSource {

    /**
     * A completer for the field, or null when this source has nothing for it. The completer is kept while the field is
     * shown, so read anything that can change, such as the current document, when it completes.
     */
    Completion.Completer create(StudioContext context, List<String> path, Schema schema);
}
