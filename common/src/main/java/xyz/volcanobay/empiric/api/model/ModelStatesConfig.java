package xyz.volcanobay.empiric.api.model;

import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.module.HolderModuleType;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.registry.Register;

import java.util.ArrayList;
import java.util.List;

/**
 * The named states of a type's model, such as {@code closed} and {@code open}, shared by every block and thing made
 * from it. Give it in a prototype's {@code modules}:
 * <pre>{@code
 * "empiric:model_states": {
 *   "states": [{"name": "closed"}, {"name": "open", "pose": {"door": {"yaw": -90}}}],
 *   "duration": 10,
 *   "easing": "ease_in_out"
 * }
 * }</pre>
 * A state can also give {@code model}, {@code item_model}, {@code hide} and {@code show}, see {@link ModelStateEntry}.
 * Each block or thing of the type gets a {@link ModelStatesModule} that holds which state it shows.
 */
public final class ModelStatesConfig extends Module<TypeAttachment> {

    @Register("model_states")
    public static final HolderModuleType<ModelStatesConfig, TypeAttachment, Object> TYPE = HolderModuleType.TYPE.builder(ModelStatesConfig.class, ModelStatesConfig::new).build();

    @Data
    public List<ModelStateEntry> states = new ArrayList<>();
    /**
     * Ticks a change between states takes.
     */
    @Data
    public int duration = ModelStatesSpec.DEFAULT_DURATION;
    @Data
    public String easing = ModelStatesSpec.LINEAR;
    private volatile ModelStatesSpec spec;

    public ModelStatesSpec statesSpec() {
        ModelStatesSpec built = spec;
        if (built == null) {
            built = new ModelStatesSpec(states, duration, easing);
            spec = built;
        }
        return built;
    }
}
