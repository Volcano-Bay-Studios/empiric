package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.Dropdown;
import java.util.ArrayList;
import java.util.List;
import xyz.volcanobay.empiric.core.ui.Widget;

/** Holds the note recording and MIDI keyboard settings. */
final class RecordPanel {

    private final MusicEditorView view;
    private final Widget page;
    private List<String> devices;

    RecordPanel(MusicEditorView view, Widget page) {
        this.view = view;
        this.page = page;
    }

    void build() {
        page.clear();
        page.add(MusicEditorView.note("Select a clip and press R or tick Rec. The song plays and what you press is written into the clip. One Ctrl+Z undoes the whole take."));
        page.add(MusicEditorView.note("Keys A S D F G H J K are white notes, W E T Y U are black notes, and Z and X change octave."));
        page.add(view.quantizeBox);
        if (devices == null) {
            devices = view.environment.midiInputs();
        }
        List<String> inputs = new ArrayList<>();
        inputs.add("");
        inputs.addAll(devices);
        if (!inputs.contains(view.midiInput)) {
            view.midiInput = "";
        }
        Dropdown<String> device = new Dropdown<>(String.class, inputs);
        device.labels(value -> value.isEmpty() ? "No MIDI keyboard" : value);
        device.setValue(view.midiInput);
        device.onChange(value -> {
            view.midiInput = value;
            if (value.isEmpty()) {
                view.environment.closeMidiInput();
            } else if (!view.environment.openMidiInput(value, view::midiKey)) {
                view.midiInput = "";
                view.message = "Couldn't open " + value;
                view.updateStatus();
                view.inspectorDirty = true;
            }
        });
        page.add(MusicEditorView.row("MIDI keyboard", device));
        page.add(new Button("Look for keyboards", () -> {
            devices = null;
            view.inspectorDirty = true;
        }));
    }
}
