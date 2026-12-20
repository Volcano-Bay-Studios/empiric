package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.data.DataException;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.data.value.DataObject;
import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.sound.music.NoteGenerator;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.Checkbox;
import xyz.volcanobay.empiric.core.ui.widget.Dropdown;
import xyz.volcanobay.empiric.core.ui.widget.NumberField;
import xyz.volcanobay.empiric.core.ui.widget.Slider;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Builds the controls for a generated clip. */
final class GeneratorPanel {

    private final MusicEditorView view;

    GeneratorPanel(MusicEditorView view) {
        this.view = view;
    }

    void buildGenerator(String clipId, MusicSong.Clip clip) {
        NoteGenerator.Settings settings;
        try {
            settings = NoteGenerator.Settings.read(clipId, clip.melody());
        } catch (DataException e) {
            view.clipPage.add(MusicEditorView.note(e.getMessage()));
            return;
        }
        String[] names = new String[MusicEditorView.PRESETS.size() + 1];
        names[0] = "Choose a preset";
        for (int i = 0; i < MusicEditorView.PRESETS.size(); i++) {
            names[i + 1] = MusicEditorView.PRESETS.get(i).name();
        }
        Dropdown<Integer> preset = Dropdown.indexed(names);
        preset.setValue(0);
        preset.hint("A starting point. Everything below can then be changed");
        preset.onChange(value -> {
            MusicSong.Clip current = view.document().clip(clipId);
            if (current != null && value > 0) {
                view.document().setClip("", new MusicSong.Clip(clipId, current.name(), current.length(), current.notes(), MusicEditorView.presetObject(MusicEditorView.PRESETS.get(value - 1), current.melody()), current.automation()));
                view.inspectorDirty = true;
            }
        });
        view.clipPage.add(MusicEditorView.row("Preset", preset));
        view.clipPage.add(new Button("Try another idea", () -> {
            MusicSong.Clip current = view.document().clip(clipId);
            if (current != null) {
                setMelody(clipId, "idea", DataNode.of(current.melody().getInt("idea", 0) + 1));
                view.inspectorDirty = true;
            }
        }).hint("Writes a different part with the same settings"));
        if (settings.idea() > 0) {
            view.clipPage.add(new Button("Back to idea " + settings.idea(), () -> {
                setMelody(clipId, "idea", DataNode.of(settings.idea() - 1));
                view.inspectorDirty = true;
            }).hint("Returns to the part before this one"));
        }
        view.clipPage.add(new Button("Turn into notes", () -> bake(clipId)).hint("Replaces the generator with the notes showing now, so you can edit them by hand"));
        view.clipPage.add(MusicEditorView.row("Part", choice(clipId, "style", NoteGenerator.STYLES, settings.style(), true, "What kind of part to write")));
        view.clipPage.add(MusicEditorView.heading("Rhythm"));
        List<Double> rates = List.of(2.0, 1.0, 0.5, 0.25, 0.125, 1.0 / 3);
        Dropdown<Double> rate = new Dropdown<>(Double.class, rates);
        rate.labels(GeneratorPanel::rateName);
        rate.setValue(rates.contains(settings.step()) ? settings.step() : Double.valueOf(0.5));
        rate.hint("The smallest step notes can land on");
        rate.onChange(value -> setMelody(clipId, "step", DataNode.of(value)));
        view.clipPage.add(MusicEditorView.row("Grid", rate));
        boolean heldChords = settings.style().equals("chords") && settings.pattern().equals("held");
        if (!heldChords) {
            view.clipPage.add(MusicEditorView.row("Feel", choice(clipId, "rhythm", NoteGenerator.RHYTHMS, settings.rhythm(), true, "Natural favours strong beats. Euclidean spreads notes evenly. Offbeat avoids the beat")));
            view.clipPage.add(slider(clipId, "Density", "density", settings.density(), "How many of the steps play"));
            if (settings.rhythm().equals("natural")) {
                view.clipPage.add(slider(clipId, "Syncopation", "syncopation", settings.syncopation(), "Moves notes away from the strong beats"));
            }
            if (settings.rhythm().equals("euclidean")) {
                view.clipPage.add(view.clipRow(clipId, "Rotate", "rotate", settings.rotate(), whole(clipId, "rotate", settings.rotate(), -16, 16)));
            }
            view.clipPage.add(slider(clipId, "Swing", "swing", settings.swing(), "Delays every other step for a bouncing feel"));
        }
        Slider gate = new Slider(0.05, 1.5, 0.01);
        gate.setValue(settings.gate());
        gate.hint("How long notes ring. 1 reaches the next note");
        gate.onChange(value -> setMelody(clipId, "gate", DataNode.of(value)));
        view.clipPage.add(view.clipRow(clipId, "Note length", "gate", settings.gate(), gate));
        view.clipPage.add(slider(clipId, "Humanize", "humanize", settings.humanize(), "Varies how hard each note is played"));
        buildStyleControls(clipId, settings);
        view.clipPage.add(MusicEditorView.heading("Range"));
        view.clipPage.add(view.clipRow(clipId, "Lowest", "low", settings.low(), whole(clipId, "low", settings.low(), -28, 35)));
        view.clipPage.add(view.clipRow(clipId, "Highest", "high", settings.high(), whole(clipId, "high", settings.high(), -28, 35)));
        view.clipPage.add(view.clipRow(clipId, "Centre", "start", settings.center(), whole(clipId, "start", settings.center(), -28, 35)));
        view.clipPage.add(view.clipRow(clipId, "Octave", "octave", settings.octave(), whole(clipId, "octave", settings.octave(), -3, 3)));
        Slider velocity = new Slider(0.05, 1, 0.01);
        velocity.setValue(settings.velocity());
        velocity.onChange(value -> setMelody(clipId, "velocity", DataNode.of(value)));
        view.clipPage.add(view.clipRow(clipId, "Strength", "velocity", settings.velocity(), velocity));
        view.clipPage.add(slider(clipId, "Accent", "accent", settings.accent(), "How much harder strong beats are played"));
        Slider lift = new Slider(-14, 14, 1);
        lift.setValue(settings.stateHeight());
        lift.hint("Moves the whole part up or down by this many scale steps");
        lift.onChange(value -> setMelody(clipId, "lift", DataNode.of(value)));
        view.clipPage.add(view.clipRow(clipId, "Lift", "lift", settings.stateHeight(), lift));
        view.clipPage.add(MusicEditorView.note("Press a diamond beside any setting to change it over the song or follow a game state."));
    }

    void buildStyleControls(String clipId, NoteGenerator.Settings settings) {
        switch (settings.style()) {
            case "melody" -> {
                view.clipPage.add(MusicEditorView.heading("Melody"));
                view.clipPage.add(MusicEditorView.row("Form", choice(clipId, "form", NoteGenerator.FORMS, settings.form(), false, "The order phrases come back in. AABA states an idea twice, contrasts, then returns")));
                view.clipPage.add(MusicEditorView.row("Shape", choice(clipId, "shape", NoteGenerator.SHAPES, settings.shape(), false, "The rise and fall of each phrase")));
                view.clipPage.add(view.clipRow(clipId, "Phrase bars", "motif", settings.motif(), whole(clipId, "motif", settings.motif(), 1, 8)));
                view.clipPage.add(view.clipRow(clipId, "Largest jump", "move", settings.leap(), whole(clipId, "move", settings.leap(), 1, 7)));
                view.clipPage.add(slider(clipId, "Chord notes", "chord_tones", settings.chordTones(), "More sounds safe and settled. Less wanders more"));
                view.clipPage.add(slider(clipId, "Tension", "tension", settings.tension(), "Leans on a note beside the chord before resolving"));
                view.clipPage.add(slider(clipId, "Variation", "variation", settings.variation(), "How much a phrase changes when it returns"));
                view.clipPage.add(slider(clipId, "Breathing", "breathe", settings.breathe(), "The silence at the end of each phrase"));
                Checkbox resolve = new Checkbox("Phrases come to rest", settings.resolve());
                resolve.hint("Ends phrases on a held chord note");
                resolve.onChange(value -> setMelody(clipId, "resolve", DataNode.of(value)));
                view.clipPage.add(resolve);
            }
            case "arpeggio" -> {
                view.clipPage.add(MusicEditorView.heading("Arpeggio"));
                view.clipPage.add(MusicEditorView.row("Order", choice(clipId, "pattern", NoteGenerator.ARPEGGIOS, settings.pattern(), false, "The order the chord's notes play in")));
                view.clipPage.add(view.clipRow(clipId, "Chord notes", "chord_size", settings.chordSize(), whole(clipId, "chord_size", settings.chordSize(), 2, 6)));
                view.clipPage.add(view.clipRow(clipId, "Octaves", "octaves", settings.octaves(), whole(clipId, "octaves", settings.octaves(), 1, 4)));
            }
            case "chords" -> {
                view.clipPage.add(MusicEditorView.heading("Chords"));
                view.clipPage.add(MusicEditorView.row("Play", choice(clipId, "pattern", NoteGenerator.CHORD_PATTERNS, settings.pattern(), true, "Held lasts until the chord changes. Rhythm uses the settings above")));
                view.clipPage.add(view.clipRow(clipId, "Chord notes", "chord_size", settings.chordSize(), whole(clipId, "chord_size", settings.chordSize(), 2, 6)));
                view.clipPage.add(slider(clipId, "Spread", "spread", settings.spread(), "Opens the chord and adds a low root"));
                view.clipPage.add(slider(clipId, "Strum", "strum", settings.strum(), "Starts the notes one after another"));
            }
            case "bass" -> {
                view.clipPage.add(MusicEditorView.heading("Bass"));
                view.clipPage.add(MusicEditorView.row("Pattern", choice(clipId, "pattern", NoteGenerator.BASS_PATTERNS, settings.pattern(), false, "How the bass moves around each chord")));
            }
            default -> {
            }
        }
    }

    static String rateName(double step) {
        if (step == 2) {
            return "Half note";
        }
        if (step == 1) {
            return "Beat";
        }
        if (step == 0.5) {
            return "1/2 beat";
        }
        if (step == 0.25) {
            return "1/4 beat";
        }
        return step == 0.125 ? "1/8 beat" : "Triplet";
    }

    Dropdown<String> choice(String clipId, String key, List<String> options, String current, boolean rebuild, String hint) {
        List<String> values = new ArrayList<>(options);
        if (!values.contains(current)) {
            values.add(current);
        }
        Dropdown<String> dropdown = new Dropdown<>(String.class, values);
        dropdown.labels(value -> value.length() <= 4 && value.equals(value.toUpperCase(Locale.ROOT)) ? value : MusicEditorView.pretty(value));
        dropdown.setValue(current);
        dropdown.hint(hint);
        dropdown.onChange(value -> {
            MusicSong.Clip clip = view.document().clip(clipId);
            if (clip == null) {
                return;
            }
            DataNode node = clip.melody().node().copy();
            node.put(key, DataNode.of(value));
            if (key.equals("style")) {
                node.remove("pattern");
            }
            view.document().setClip("melody_" + key, new MusicSong.Clip(clipId, clip.name(), clip.length(), clip.notes(), DataObject.of(node), clip.automation()));
            if (rebuild) {
                view.inspectorDirty = true;
            }
        });
        return dropdown;
    }

    Widget slider(String clipId, String label, String key, double value, String hint) {
        Slider slider = new Slider(0, 1, 0.01);
        slider.setValue(value);
        slider.hint(hint);
        slider.onChange(amount -> setMelody(clipId, key, DataNode.of(amount)));
        return view.clipRow(clipId, label, key, value, slider);
    }

    NumberField whole(String clipId, String key, int value, int min, int max) {
        NumberField field = MusicEditorView.number(value, 1, min, max, amount -> setMelody(clipId, key, DataNode.of(amount.intValue())));
        field.integer(true);
        return field;
    }

    void setMelody(String clipId, String key, DataNode value) {
        MusicSong.Clip current = view.document().clip(clipId);
        if (current == null) {
            return;
        }
        DataNode melody = current.melody().node().copy();
        melody.put(key, value);
        view.document().setClip("melody_" + key, new MusicSong.Clip(clipId, current.name(), current.length(), current.notes(), DataObject.of(melody), current.automation()));
    }

    /** Replaces a clip's generator with the notes it is showing now. */
    public void bake(String clipId) {
        MusicSong.Clip clip = view.document().clip(clipId);
        if (clip == null) {
            return;
        }
        List<MusicSong.Note> notes = new ArrayList<>(clip.notes());
        notes.addAll(view.rollGenerated());
        view.document().setClip("", new MusicSong.Clip(clipId, clip.name(), clip.length(), notes, DataObject.EMPTY, clip.automation()));
        view.inspectorDirty = true;
    }
}
