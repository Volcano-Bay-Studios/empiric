package xyz.volcanobay.empiric.api.model;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.DataContext;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.data.tree.TreeDataBuffer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The named states of a model, how long a change between them takes and how it eases. This is what the
 * {@code empiric:model_states} module holds, and it needs no world.
 * <p>
 * A state can also swap the part's model, give another item model and hide or show groups. These swap at once when a
 * change passes half way, as they can't ease.
 */
public final class ModelStatesSpec {

    public static final String LINEAR = "linear";
    public static final String EASE_IN_OUT = "ease_in_out";
    public static final int DEFAULT_DURATION = 10;

    private final List<ModelStateEntry> states;
    private final List<ModelPose> poses = new ArrayList<>();
    private final List<EmpiricModel> models = new ArrayList<>();
    private final List<ResourceLocation> itemModels = new ArrayList<>();
    private final List<Set<String>> hidden = new ArrayList<>();
    private final Set<String> restHidden = new LinkedHashSet<>();
    private final List<ModelLook> looks = new ArrayList<>();
    private final ModelLook restLook;
    private final int duration;
    private final String easing;

    /**
     * Registers the models the states name, so give states while the mod initialises or the data loads.
     */
    public ModelStatesSpec(List<ModelStateEntry> states, int duration, String easing) {
        this.states = List.copyOf(states);
        this.duration = Math.max(1, duration);
        this.easing = easing;
        Set<String> everShown = new LinkedHashSet<>();
        for (ModelStateEntry state : states) {
            ModelPose pose = ModelPose.NONE;
            for (Map.Entry<String, PoseEntry> entry : state.pose.entrySet()) {
                pose = pose.with(entry.getKey(), entry.getValue().transform());
            }
            poses.add(pose);
            ResourceLocation model = state.model.isEmpty() ? null : ResourceLocation.tryParse(state.model);
            models.add(model == null ? null : EmpiricModels.register(model));
            itemModels.add(state.itemModel.isEmpty() ? null : ResourceLocation.tryParse(state.itemModel));
            everShown.addAll(state.show);
        }
        restHidden.addAll(everShown);
        for (ModelStateEntry state : states) {
            Set<String> hiddenHere = new LinkedHashSet<>(everShown);
            hiddenHere.removeAll(state.show);
            hiddenHere.addAll(state.hide);
            hidden.add(hiddenHere);
        }
        restLook = dress(ModelPose.NONE, -1);
        for (int i = 0; i < poses.size(); i++) {
            looks.add(dress(poses.get(i), i));
        }
    }

    /**
     * Reads {@code {"states": [{"name": "open", "pose": {"door": {"yaw": -90}}, "model": "mod:open", "item_model": "mod:item/open", "hide": ["lid"], "show": ["cap"]}], "duration": 10, "easing": "linear"}.
     */
    public static ModelStatesSpec read(DataNode node) {
        ModelStatesData data = new ModelStatesData();
        if (node.isObject()) {
            DataContext context = EmpiricCore.specs().context(Encoding.KEYED).with(DataContext.PROBLEMS, new ArrayList<>());
            EmpiricCore.specs().spec(ModelStatesData.class).update(TreeDataBuffer.reader(node), data, context);
        }
        return new ModelStatesSpec(data.states, data.duration, data.easing);
    }

    public int size() {
        return states.size();
    }

    public List<ModelStateEntry> states() {
        return states;
    }

    public int duration() {
        return duration;
    }

    /**
     * @return The index of the state with the name, or -1
     */
    public int indexOf(String name) {
        for (int i = 0; i < states.size(); i++) {
            if (states.get(i).name.equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * @return The pose of the state, or {@link ModelPose#NONE} for an index that isn't a state
     */
    public ModelPose pose(int state) {
        return state >= 0 && state < poses.size() ? poses.get(state) : ModelPose.NONE;
    }

    /**
     * @return The look of the state, which is its pose, the groups it hides and the models it gives. This is what to
     * draw for a state that is shown and not changing. An index that isn't a state gives the model at rest, with only
     * the groups that some state shows hidden.
     */
    public ModelLook look(int state) {
        return state >= 0 && state < looks.size() ? looks.get(state) : restLook;
    }

    /**
     * @param pose  the pose of a change part way, which the look is built around
     * @param state the index of the state whose hidden groups and models are used
     */
    public ModelLook dress(ModelPose pose, int state) {
        Set<String> hiddenHere = state >= 0 && state < hidden.size() ? hidden.get(state) : restHidden;
        return new ModelLook(pose, state >= 0 && state < models.size() ? models.get(state) : null, state >= 0 && state < itemModels.size() ? itemModels.get(state) : null, hiddenHere);
    }

    /**
     * @return The model the state draws instead of the part's own, or null
     */
    public @Nullable EmpiricModel model(int state) {
        return state >= 0 && state < models.size() ? models.get(state) : null;
    }

    /**
     * @return The vanilla item model the state gives the part's item, or null
     */
    public @Nullable ResourceLocation itemModel(int state) {
        return state >= 0 && state < itemModels.size() ? itemModels.get(state) : null;
    }

    /**
     * @param progress 0 to 1 through the change, which is eased
     */
    public float ease(float progress) {
        float t = Math.clamp(progress, 0f, 1f);
        return easing.equals(EASE_IN_OUT) ? t * t * (3 - 2 * t) : t;
    }
}
