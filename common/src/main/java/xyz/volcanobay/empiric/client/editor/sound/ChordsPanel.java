package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.sound.music.Scale;
import xyz.volcanobay.empiric.core.ui.widget.Dropdown;
import xyz.volcanobay.empiric.core.ui.widget.NumberField;
import xyz.volcanobay.empiric.core.ui.widget.TextField;
import java.util.ArrayList;
import java.util.List;
import xyz.volcanobay.empiric.core.ui.Widget;

/** Edits the song's chord progression. */
final class ChordsPanel {

    private final MusicEditorView view;
    private final Widget page;

    ChordsPanel(MusicEditorView view, Widget page) {
        this.view = view;
        this.page = page;
    }

    void build() {
        page.clear();
        page.add(MusicEditorView.note("Chords are the harmony every generated part follows. Hand-drawn notes aren't changed."));
        MusicSong song = view.document().song();
        String[] names = new String[MusicEditorView.PROGRESSIONS.size() + 1];
        names[0] = "Custom";
        int selected = 0;
        for (int i = 0; i < MusicEditorView.PROGRESSIONS.size(); i++) {
            names[i + 1] = MusicEditorView.PROGRESSIONS.get(i).name();
            if (MusicEditorView.PROGRESSIONS.get(i).degrees().equals(song.chords())) {
                selected = i + 1;
            }
        }
        Dropdown<Integer> preset = Dropdown.indexed(names);
        preset.setValue(selected);
        preset.onChange(value -> {
            if (value > 0) {
                view.document().setChords(MusicEditorView.PROGRESSIONS.get(value - 1).degrees(), view.document().song().barsPerChord());
                view.inspectorDirty = true;
            }
        });
        page.add(MusicEditorView.row("Progression", preset));
        StringBuilder written = new StringBuilder();
        for (int degree : song.chords()) {
            written.append(written.isEmpty() ? "" : " ").append(degree + 1);
        }
        TextField custom = new TextField(written.toString());
        custom.hint("Scale steps from 1 to 7, such as 1 6 4 5. Press Enter to apply");
        custom.onSubmit(this::applyChordText);
        page.add(MusicEditorView.row("Chords", custom));
        NumberField bars = MusicEditorView.number(song.barsPerChord(), 1, 1, 16, value -> view.document().setChords(view.document().song().chords(), Math.max(1, value.intValue())));
        bars.integer(true);
        bars.hint("How many bars each chord lasts");
        page.add(MusicEditorView.row("Bars each", bars));
    }

    void applyChordText(String text) {
        List<Integer> chords = new ArrayList<>();
        for (String part : text.trim().split("[ ,]+")) {
            if (!part.matches("\\d+") || part.length() > 2 || Integer.parseInt(part) < 1) {
                view.message = "Chords are scale steps from 1 up, such as 1 6 4 5";
                view.updateStatus();
                return;
            }
            chords.add(Integer.parseInt(part) - 1);
        }
        view.document().setChords(chords, view.document().song().barsPerChord());
        view.inspectorDirty = true;
    }
}
