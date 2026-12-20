package xyz.volcanobay.empiric.client.studio.preview.builtin;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewContributor;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewPose;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewScene;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewTools;
import xyz.volcanobay.empiric.api.model.ModelPose;
import xyz.volcanobay.empiric.api.model.ModelStates;
import xyz.volcanobay.empiric.api.model.ModelStatesSpec;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.Label;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Plays the model states of the model states modules, and gives the pose and look the model is shown in. While a state
 * shows and nothing plays, {@link ModelPiecesPreview} outlines the model's groups so their pose in the state can be set.
 */
public final class ModelStatesPreview implements PreviewContributor {

    private static final List<String> STATE_MODULES = List.of(ModelStates.CONFIG_MODULE);

    private static final class State {
        private Widget bar;
        private ModelStatesSpec states;
        private String module;
        private List<String> names = List.of();
        // -1 shows the pieces at rest, without any state
        private int shown = -1;
        private int from = -1;
        private long playStart;
    }

    private State state(PreviewScene scene) {
        return scene.state(this, State::new);
    }

    @Override
    public void tools(PreviewScene scene, PreviewTools tools) {
        state(scene).bar = tools.bar();
    }

    @Override
    public void collect(PreviewScene scene, Consumer<PreviewItem> out) {
        if (scene.mode() == PreviewScene.Mode.ENTITY) {
            return;
        }
        readStates(scene, state(scene));
    }

    @Override
    public @Nullable PreviewPose pose(PreviewScene scene) {
        State state = state(scene);
        if (scene.mode() == PreviewScene.Mode.ENTITY || state.states == null) {
            return null;
        }
        return PreviewPose.of(modelPose(state), playing(state) ? ModelStates.lookAt(state.states, state.from, state.shown, progress(state)) : state.states.look(state.shown));
    }

    // While a change plays the pieces move every frame, and once it ends the groups come back for editing
    @Override
    public boolean live(PreviewScene scene) {
        State state = state(scene);
        if (scene.mode() == PreviewScene.Mode.ENTITY || state.states == null || state.from < 0 || state.shown < 0) {
            return false;
        }
        if (!playing(state)) {
            state.from = -1;
        }
        return true;
    }

    /**
     * The path of a group's pose in the shown state, or null when no state is being edited.
     *
     * @param group the group's pose key, {@code <piece>/<group>} or the plain group path for the part's own model
     */
    @Nullable List<String> groupPath(PreviewScene scene, String group) {
        State state = state(scene);
        if (state.module == null || state.shown < 0 || playing(state)) {
            return null;
        }
        return List.of("modules", state.module, "states", Integer.toString(state.shown), "pose", group);
    }

    private void readStates(PreviewScene scene, State state) {
        DataNode effective = scene.effective();
        DataNode modules = effective.isObject() ? effective.get("modules") : null;
        ModelStatesSpec found = null;
        String module = null;
        for (String id : STATE_MODULES) {
            DataNode node = modules != null && modules.isObject() ? modules.get(id) : null;
            if (node != null && node.isObject()) {
                try {
                    found = ModelStatesSpec.read(node);
                    module = id;
                } catch (RuntimeException e) {
                    found = null;
                }
                break;
            }
        }
        List<String> names = new ArrayList<>();
        if (found != null) {
            DataNode list = modules.get(module).get("states");
            if (list != null && list.isArray()) {
                for (int i = 0; i < list.elements().size(); i++) {
                    DataNode name = list.elements().get(i).isObject() ? list.elements().get(i).get("name") : null;
                    names.add(name == null || name.isNull() || name.asString().isEmpty() ? "state " + (i + 1) : name.asString());
                }
            }
        }
        state.states = found;
        state.module = module;
        if (!names.equals(state.names)) {
            state.names = names;
            if (state.shown >= names.size()) {
                state.shown = -1;
            }
            fillBar(scene, state);
        }
    }

    private void fillBar(PreviewScene scene, State state) {
        Widget bar = state.bar;
        if (bar == null) {
            return;
        }
        bar.clear();
        if (state.names.isEmpty()) {
            return;
        }
        bar.add(new Label("States").textColor("text_dim"));
        bar.add(stateButton(scene, state, "Rest", -1));
        for (int i = 0; i < state.names.size(); i++) {
            bar.add(stateButton(scene, state, state.names.get(i), i));
        }
    }

    private Button stateButton(PreviewScene scene, State state, String title, int index) {
        Button button = new Button(title).onPress(() -> show(scene, state, index));
        button.watch(() -> state.shown == index, on -> button.flat(!on));
        button.flat(state.shown != index);
        if (index >= 0) {
            button.hint("Plays the change to this state. While it shows, the model's groups can be turned and moved to set its pose");
        }
        return button;
    }

    private void show(PreviewScene scene, State state, int index) {
        if (index == state.shown) {
            return;
        }
        state.from = state.shown;
        state.shown = index;
        state.playStart = System.currentTimeMillis();
        scene.rebuild();
    }

    private static boolean playing(State state) {
        return state.states != null && state.shown >= 0 && state.from >= 0 && progress(state) < 1;
    }

    private static float progress(State state) {
        long length = Math.max(1, state.states.duration()) * 50L;
        return Math.min(1, (System.currentTimeMillis() - state.playStart) / (float) length);
    }

    private static ModelPose modelPose(State state) {
        if (state.states == null || state.shown < 0 || state.shown >= state.states.size()) {
            return ModelPose.NONE;
        }
        if (playing(state)) {
            return ModelStates.poseAt(state.states, state.from, state.shown, progress(state));
        }
        return state.states.pose(state.shown);
    }
}
