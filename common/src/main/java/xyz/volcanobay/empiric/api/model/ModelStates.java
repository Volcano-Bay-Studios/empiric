package xyz.volcanobay.empiric.api.model;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.EmpiricApi;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.client.model.ModelClock;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Gives renderers the look a block or thing is in, from its {@link ModelStatesModule}. The look follows the state
 * as it changes, so draw with it every frame.
 */
public final class ModelStates {

    /**
     * The id of {@link ModelStatesConfig}, the key a prototype gives its states under.
     */
    public static final String CONFIG_MODULE = "empiric:model_states";
    /**
     * The id of {@link ThingModelStates}, which holds the state a thing shows.
     */
    public static final String STATE_MODULE = "empiric:model_state";
    /**
     * The field a behavior graph writes, with a state's name or index, to change the state of a thing.
     */
    public static final String STATE_FIELD = STATE_MODULE + ".state";

    private static final Set<ResourceLocation> ITEM_MODELS = Collections.synchronizedSet(new TreeSet<>());

    private ModelStates() {
    }

    public static void bootstrap() {
        EmpiricApi.subscribe(Empiric.MODID, ThingModelStates.TYPE);
        EmpiricApi.subscribe(Empiric.MODID, BlockModelStates.TYPE);
    }

    /**
     * Notes the models of the model states in a prototype, which registers the models they name and makes
     * {@link #itemModelIds()} include the item models. The data loader calls it for every prototype it reads.
     *
     * @param prototype the resolved prototype file
     */
    public static void collect(DataNode prototype) {
        DataNode modules = prototype.isObject() ? prototype.getObject("modules") : null;
        if (modules == null) {
            return;
        }
        DataNode node = modules.getObject(CONFIG_MODULE);
        if (node == null) {
            return;
        }
        ModelStatesSpec spec = ModelStatesSpec.read(node);
        for (int i = 0; i < spec.size(); i++) {
            ResourceLocation itemModel = spec.itemModel(i);
            if (itemModel != null) {
                ITEM_MODELS.add(itemModel);
            }
        }
    }

    /**
     * @return The item model ids that states of prototypes name, as far as the data loader has read them. The loaders
     * ask for these to be baked.
     */
    public static List<ResourceLocation> itemModelIds() {
        synchronized (ITEM_MODELS) {
            return new ArrayList<>(ITEM_MODELS);
        }
    }

    /**
     * @return The states of the thing's type, or null if it has none
     */
    public static @Nullable ModelStatesSpec spec(Thing thing) {
        ModelStatesConfig config = ModelStatesConfig.TYPE.get(thing.type());
        return config == null ? null : config.statesSpec();
    }

    /**
     * Works on either side, and on the copy of a thing that {@link xyz.volcanobay.empiric.api.thing.Things#view} gives
     * for an item stack. A thing with no module is taken to be in the first state.
     *
     * @return The index of the state shown now, without any easing, or -1 if the thing has no model states
     */
    public static int activeState(Thing thing) {
        ThingModelStates module = thing.hasModules() ? ThingModelStates.TYPE.get(thing) : null;
        if (module != null) {
            return module.shownState();
        }
        ModelStatesSpec spec = spec(thing);
        if (spec == null || spec.size() == 0) {
            return -1;
        }
        return 0;
    }

    /**
     * @return The name of the state shown now, see {@link #activeState}, or null if the thing has no model states or
     * shows no named state
     */
    public static @Nullable String activeStateName(Thing thing) {
        ModelStatesSpec spec = spec(thing);
        int index = activeState(thing);
        return spec == null || index < 0 || index >= spec.size() ? null : spec.states().get(index).name;
    }

    /**
     * @return The vanilla item model the thing's shown state gives its item, or null for the item's own model
     */
    public static @Nullable ResourceLocation itemModel(Thing thing) {
        ModelStatesSpec spec = spec(thing);
        return spec == null ? null : spec.itemModel(activeState(thing));
    }

    /**
     * Client only.
     *
     * @return The animated look of the thing, or {@link ModelLook#NONE} if it has no model states
     */
    public static ModelLook look(Thing thing, float partialTick) {
        if (!thing.hasModules()) {
            return ModelLook.NONE;
        }
        ThingModelStates module = ThingModelStates.TYPE.get(thing);
        return module == null ? ModelLook.NONE : module.look(ModelClock.now(partialTick));
    }

    /**
     * Client only.
     *
     * @return The animated look of the block, or {@link ModelLook#NONE} if it has no model states
     */
    public static ModelLook look(Level level, BlockPos pos, float partialTick) {
        BlockModelStates module = BlockModelStates.TYPE.get(level, pos);
        return module == null ? ModelLook.NONE : module.look(ModelClock.now(partialTick));
    }

    /**
     * The pose part way through a change, with no world needed.
     *
     * @param from     the index of the state it leaves, or an index that isn't a state for the model at rest
     * @param to       the index of the state it goes to
     * @param progress 0 to 1 through the change, which the spec's easing is applied to
     */
    public static ModelPose poseAt(ModelStatesSpec states, int from, int to, float progress) {
        return states.pose(from).lerp(states.pose(to), states.ease(progress));
    }

    /**
     * Like {@link #poseAt}, with the models and hidden groups of the state it leaves until the change is half way and
     * then those of the state it goes to.
     */
    public static ModelLook lookAt(ModelStatesSpec states, int from, int to, float progress) {
        return states.dress(poseAt(states, from, to, progress), progress < 0.5f ? from : to);
    }
}
