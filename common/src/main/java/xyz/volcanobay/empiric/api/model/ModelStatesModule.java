package xyz.volcanobay.empiric.api.model;

import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.behavior.NetworkBehavior;
import xyz.volcanobay.empiric.api.thing.NamedFieldValues;
import xyz.volcanobay.empiric.core.attachment.Attachment;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Which of its type's {@link ModelStatesConfig} states a block or thing shows, and the easing from one to the next when
 * {@link #state} changes. It attaches by itself to every block and thing whose type has model states. Renderers read the
 * animated pose with {@link ModelStates}.
 * <p>
 * A behavior graph picks the state. Writing the field {@code empiric:model_state.state} with a state's name sets that
 * state, so a {@code field_in} node of another field can go through a {@code map} node into a {@code field_out} node:
 * <pre>{@code
 * "empiric:behavior": {
 *   "nodes": [
 *     {"id": 1, "type": "field_in", "values": {"field": "mod:switch.on"}},
 *     {"id": 2, "type": "map", "values": {"case.true": "on", "case.false": "off", "default": "off"}},
 *     {"id": 3, "type": "field_out", "values": {"field": "empiric:model_state.state"}}
 *   ],
 *   "links": [
 *     {"from": 1, "output": "value", "to": 2, "input": "in"},
 *     {"from": 2, "output": "out", "to": 3, "input": "in"}
 *   ]
 * }
 * }</pre>
 * The graph runs on the server and on clients, and {@link #state} is saved with the thing, so item stacks show it too.
 */
public abstract class ModelStatesModule<A extends Attachment> extends Module<A> implements NetworkBehavior, NamedFieldValues {

    /**
     * The index of the state shown. An index that isn't a state shows the model at rest.
     */
    @Data
    public int state;
    /**
     * Shows the second state while on. A graph picks the state through {@link #state} instead.
     *
     * @deprecated Write {@link #state} instead. Saved data with this on becomes state 1 when it loads.
     */
    @Deprecated(forRemoval = true) // Remove after 0.2.17
    @Data
    public boolean open;
    private static final Set<String> WARNED = new HashSet<>();
    private static final ModelStatesSpec NONE = new ModelStatesSpec(List.of(), ModelStatesSpec.DEFAULT_DURATION, ModelStatesSpec.LINEAR);
    private int target;
    private int fromIndex = -1;
    private ModelPose from = ModelPose.NONE;
    private double changedAt;
    private boolean started;

    /**
     * @return The states of the module's type, or none when it is detached or its type has none
     */
    public ModelStatesSpec statesSpec() {
        A attachment = attachment();
        ModelStatesConfig config = attachment == null ? null : ModelStatesConfig.TYPE.get(typeOf(attachment));
        return config == null ? NONE : config.statesSpec();
    }

    /**
     * The block state or part type whose {@link ModelStatesConfig} the module follows.
     */
    protected abstract Object typeOf(A attachment);

    /**
     * @return The index of the state being shown or eased to, which is {@link #state}, or the second
     * state while the deprecated {@link #open} is on
     */
    @SuppressWarnings("removal")
    public int shownState() {
        return open ? 1 : state;
    }

    @Override
    @SuppressWarnings("removal")
    protected void onLoad() {
        if (open) {
            open = false;
            state = 1;
            if (WARNED.add(type().id())) {
                Empiric.LOGGER.warn("{} was saved with open on, which is now state 1. Write state instead, as open will be removed", type().id());
            }
        }
    }

    @Override
    public @Nullable Integer valueOfName(String field, String name) {
        int index = field.equals("state") ? statesSpec().indexOf(name) : -1;
        return index < 0 ? null : index;
    }

    /**
     * Gives the look at a time on the client, easing from where the model was when the state last changed. The first
     * call shows the current state at once. The models and hidden groups of the state it leaves are used until the
     * change is half way, and then those of the state it goes to.
     *
     * @param time in ticks, and increasing
     */
    public ModelLook look(double time) {
        return look(statesSpec(), time);
    }

    /**
     * Like {@link #look(double)}, with the states given.
     */
    public ModelLook look(ModelStatesSpec current, double time) {
        int shown = shownState();
        if (!started) {
            started = true;
            target = shown;
            fromIndex = shown;
            changedAt = Double.NEGATIVE_INFINITY;
        } else if (shown != target) {
            double sinceChange = (time - changedAt) / current.duration();
            from = blend(current, time);
            fromIndex = sinceChange < 0.5 ? fromIndex : target;
            target = shown;
            changedAt = time;
        }
        double progress = (time - changedAt) / current.duration();
        if (progress >= 1) {
            return current.look(target);
        }
        return current.dress(blend(current, time), progress < 0.5 ? fromIndex : target);
    }

    private ModelPose blend(ModelStatesSpec current, double time) {
        ModelPose end = current.pose(target);
        double progress = (time - changedAt) / current.duration();
        if (progress >= 1) {
            return end;
        }
        return from.lerp(end, current.ease((float) progress));
    }

    // Players change the state through controls, which the server applies, never by sending the field
    @Override
    public boolean acceptClientUpdate(ServerPlayer player, String field) {
        return false;
    }
}
