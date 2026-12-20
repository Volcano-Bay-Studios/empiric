package xyz.volcanobay.empiric.api.action;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

import java.util.List;
import java.util.Map;

/**
 * The {@code empiric:actions} type module, the actions a type of thing has. In data the actions are under
 * {@code "actions"}, by id, each the name of its input or an object with {@code input}, {@code when} and extension keys.
 */
public class ActionsModule extends Module<TypeAttachment> {

    @Data
    public ActionSet actions = new ActionSet(Map.of());

    public static ActionsModule of(ActionSet actions) {
        ActionsModule module = new ActionsModule();
        module.actions = actions;
        return module;
    }

    public @Nullable ActionSpec get(String id) {
        return actions.get(id);
    }

    /**
     * @return The actions bound to the input, in order
     */
    public List<ActionSpec> boundTo(String input) {
        return actions.boundTo(input);
    }
}
