package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.Dropdown;
import java.util.ArrayList;
import java.util.List;
import xyz.volcanobay.empiric.core.ui.Widget;

/** Scripts how game states change while a song plays. */
final class PlaytestPanel {

    private final MusicEditorView view;
    private final Widget page;

    PlaytestPanel(MusicEditorView view, Widget page) {
        this.view = view;
        this.page = page;
    }

    void build() {
        page.clear();
        page.add(MusicEditorView.note("Script how game states change over the song, to hear how it reacts without being in game. Scripts have no effect in game."));
        List<String> states = new ArrayList<>(view.document().song().states().keys());
        if (states.isEmpty()) {
            page.add(MusicEditorView.note("Add a game state in the Game panel first."));
            return;
        }
        if (!states.contains(view.playtestState)) {
            view.playtestState = states.getFirst();
        }
        page.add(view.scriptBox);
        view.captureBox.hint("While playing, moving a slider in the Game panel writes it into this script");
        page.add(view.captureBox);
        Dropdown<String> picker = new Dropdown<>(String.class, states);
        picker.setValue(view.playtestState);
        picker.onChange(value -> {
            view.playtestState = value;
            view.inspectorDirty = true;
        });
        page.add(MusicEditorView.row("Game state", picker));
        String state = view.playtestState;
        CurveLane lane = new CurveLane(view, 0, 1, () -> view.scriptPoints(state), points -> view.setScriptPoints(state, points));
        lane.height(Length.px(MusicEditorView.LANE_HEIGHT));
        lane.width(Length.FILL);
        lane.hint("Click to add a point, drag to move it, right click to remove it");
        page.add(lane);
        page.add(new Button("Clear this line", () -> view.setScriptPoints(state, List.of())));
    }
}
