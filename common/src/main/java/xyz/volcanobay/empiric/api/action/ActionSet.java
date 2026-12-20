package xyz.volcanobay.empiric.api.action;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The actions a type of thing has by id, in the order data gives them. {@link ActionsModule} holds them.
 */
public record ActionSet(Map<String, ActionSpec> actions) {

    public @Nullable ActionSpec get(String id) {
        return actions.get(id);
    }

    /**
     * @return The actions bound to the input, in order
     */
    public List<ActionSpec> boundTo(String input) {
        List<ActionSpec> bound = new ArrayList<>();
        for (ActionSpec action : actions.values()) {
            if (action.input().equals(input)) {
                bound.add(action);
            }
        }
        return bound;
    }
}
