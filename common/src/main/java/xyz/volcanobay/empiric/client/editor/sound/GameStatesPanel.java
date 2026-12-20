package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.data.value.DataObject;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.Slider;
import xyz.volcanobay.empiric.core.ui.widget.TextField;
import java.util.Locale;
import xyz.volcanobay.empiric.core.ui.Widget;

/** Edits the game states a song reacts to. */
final class GameStatesPanel {

    private final MusicEditorView view;
    private final Widget page;

    GameStatesPanel(MusicEditorView view, Widget page) {
        this.view = view;
        this.page = page;
    }

    void build() {
        page.clear();
        page.add(MusicEditorView.note("Game states are values from 0 to 1, like danger, that code sets while the song plays. Move a slider to hear how the song reacts."));
        TextField newName = new TextField();
        newName.placeholder("New state name");
        newName.onSubmit(this::addState);
        page.add(newName);
        page.add(new Button("Add state", () -> addState(newName.text())));
        DataObject states = view.document().song().states();
        for (String state : states.keys()) {
            Slider slider = new Slider(0, 1, 0.01);
            slider.setValue((double) view.liveStates.getOrDefault(state, (float) states.getDouble(state, 0)));
            slider.onChange(value -> {
                view.liveStates.put(state, value.floatValue());
                view.stateVersion++;
                view.environment.setState(state, value.floatValue());
                view.captureState(state, value.floatValue());
            });
            page.add(MusicEditorView.row(state, slider));
            page.add(new Button("Use as starting value", () -> setStateDefault(state)));
            page.add(new Button("Remove " + state, () -> removeState(state)));
        }
    }

    void addState(String raw) {
        String name = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]+", "_");
        if (name.isEmpty() || view.document().song().states().has(name)) {
            return;
        }
        DataNode states = view.document().song().states().node().copy();
        states.put(name, DataNode.of(0.0));
        view.document().setStates("", DataObject.of(states));
        view.liveStates.put(name, 0f);
        view.inspectorDirty = true;
    }

    void setStateDefault(String state) {
        DataNode states = view.document().song().states().node().copy();
        states.put(state, DataNode.of((double) view.liveStates.getOrDefault(state, 0f)));
        view.document().setStates("state_default", DataObject.of(states));
    }

    void removeState(String state) {
        DataNode states = DataNode.object();
        DataObject current = view.document().song().states();
        for (String name : current.keys()) {
            if (!name.equals(state)) {
                states.put(name, DataNode.of(current.getDouble(name, 0)));
            }
        }
        view.document().setStates("", DataObject.of(states));
        view.liveStates.remove(state);
        view.inspectorDirty = true;
    }
}
