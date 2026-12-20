package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.ui.ContextEntry;
import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.Dropdown;
import xyz.volcanobay.empiric.core.ui.widget.Slider;
import xyz.volcanobay.empiric.core.ui.widget.TextField;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/** Edits a drum track's pads and the step grid controls. */
final class DrumKitPanel {

    private final MusicEditorView view;

    DrumKitPanel(MusicEditorView view) {
        this.view = view;
    }

    static List<MusicSong.Pad> defaultKit() {
        String[][] drums = {{"49", "Crash", "crash"}, {"51", "Ride", "ride"}, {"46", "Open hat", "open_hat"}, {"42", "Closed hat", "closed_hat"},
                {"70", "Shaker", "shaker"}, {"45", "Tom", "tom"}, {"39", "Clap", "clap"}, {"37", "Rim", "rim"}, {"38", "Snare", "snare"}, {"36", "Kick", "kick"}};
        List<MusicSong.Pad> pads = new ArrayList<>();
        for (String[] drum : drums) {
            pads.add(new MusicSong.Pad(Integer.parseInt(drum[0]), drum[1], Empiric.id("music/" + drum[2]).toString(), 1));
        }
        return pads;
    }

    /** The clip the step grid edits, which is the selected clip when it sits on the selected track. */
    String kitClip() {
        if (view.selectedClip == null || view.selectedTrack == null || view.document().clip(view.selectedClip) == null) {
            return null;
        }
        for (MusicSong.Placement placement : view.document().song().placements()) {
            if (placement.track().equals(view.selectedTrack) && placement.clip().equals(view.selectedClip)) {
                return view.selectedClip;
            }
        }
        return null;
    }

    void followKitClip() {
        MusicSong.Track track = view.selectedTrack == null ? null : view.document().track(view.selectedTrack);
        if (track == null || track.pads().isEmpty() || !view.dock.isShowing("steps") || kitClip() != null) {
            return;
        }
        List<MusicSong.Placement> placements = view.document().song().placements();
        for (int i = 0; i < placements.size(); i++) {
            if (placements.get(i).track().equals(view.selectedTrack)) {
                view.select(i);
                return;
            }
        }
    }

    /** Gives the selected kit track a one bar clip to paint in. */
    void addKitClip() {
        if (view.selectedTrack != null) {
            String clip = view.document().addClip(Math.max(1, view.document().song().beatsPerBar()));
            view.select(view.document().place(view.selectedTrack, clip, 0));
        }
    }

    /** The note of the drum being edited, or -1. */
    int selectedPad() {
        return view.selectedPad;
    }

    /** Picks which drum the bar above the grid edits. */
    void selectPad(int pitch) {
        if (pitch != view.selectedPad) {
            view.selectedPad = pitch;
            view.padFamily = null;
            view.inspectorDirty = true;
        }
    }

    MusicSong.Track kitTrack() {
        MusicSong.Track track = view.selectedTrack == null ? null : view.document().track(view.selectedTrack);
        return track == null || track.pads().isEmpty() ? null : track;
    }

    void changePad(int pitch, String mergeAs, UnaryOperator<MusicSong.Pad> change) {
        MusicSong.Track track = kitTrack();
        if (track == null) {
            return;
        }
        List<MusicSong.Pad> pads = new ArrayList<>(track.pads());
        for (int i = 0; i < pads.size(); i++) {
            if (pads.get(i).pitch() == pitch) {
                pads.set(i, change.apply(pads.get(i)));
            }
        }
        view.document().setTrack(mergeAs, track.withPads(List.copyOf(pads)));
    }

    /** Changes what a drum plays, keeping a custom name and renaming one that was just the old sound's name. */
    public void setPadSound(int pitch, String sound) {
        changePad(pitch, "", pad -> {
            boolean automatic = pad.name().equals(MusicEditorView.pretty(MusicEditorView.shortSound(pad.sound())));
            return new MusicSong.Pad(pad.pitch(), automatic ? MusicEditorView.pretty(MusicEditorView.shortSound(sound)) : pad.name(), sound, pad.volume());
        });
        view.previewPitch(pitch);
        view.inspectorDirty = true;
    }

    /** Adds a drum to the selected kit on the first free note. */
    public void addPad() {
        MusicSong.Track track = kitTrack();
        if (track == null) {
            return;
        }
        Set<Integer> used = new HashSet<>();
        Set<String> sounds = new HashSet<>();
        for (MusicSong.Pad pad : track.pads()) {
            used.add(pad.pitch());
            sounds.add(pad.sound());
        }
        int pitch = 35;
        while (pitch < 128 && used.contains(pitch)) {
            pitch++;
        }
        if (pitch >= 128) {
            view.message = "This kit has a drum on every note";
            view.updateStatus();
            return;
        }
        String sound = Empiric.id("music/kick").toString();
        for (String name : MusicEditorView.FAMILIES.get("Drums")) {
            String candidate = Empiric.id("music/" + name).toString();
            if (!sounds.contains(candidate)) {
                sound = candidate;
                break;
            }
        }
        List<MusicSong.Pad> pads = new ArrayList<>(track.pads());
        pads.add(new MusicSong.Pad(pitch, MusicEditorView.pretty(MusicEditorView.shortSound(sound)), sound, 1));
        view.document().setTrack("", track.withPads(List.copyOf(pads)));
        selectPad(pitch);
        view.inspectorDirty = true;
    }

    /** Removes a drum and its hits from clips only this track uses. One undo restores both. */
    public void removePad(int pitch) {
        MusicSong.Track track = kitTrack();
        if (track == null) {
            return;
        }
        if (track.pads().size() == 1) {
            view.message = "A kit needs at least one drum";
            view.updateStatus();
            return;
        }
        List<MusicSong.Pad> pads = new ArrayList<>(track.pads());
        pads.removeIf(pad -> pad.pitch() == pitch);
        view.document().beginGesture();
        view.document().setTrack("", track.withPads(List.copyOf(pads)));
        Set<String> own = new HashSet<>();
        Set<String> shared = new HashSet<>();
        for (MusicSong.Placement placement : view.document().song().placements()) {
            (placement.track().equals(track.id()) ? own : shared).add(placement.clip());
        }
        own.removeAll(shared);
        for (String id : own) {
            MusicSong.Clip clip = view.document().clip(id);
            if (clip == null) {
                continue;
            }
            List<MusicSong.Note> notes = new ArrayList<>(clip.notes());
            if (notes.removeIf(note -> note.pitch() == pitch)) {
                view.document().setNotes(id, notes);
            }
        }
        view.document().endGesture();
        view.selectedPad = pads.getFirst().pitch();
        view.padFamily = null;
        view.inspectorDirty = true;
    }

    /** Moves a drum up or down the grid. */
    public void movePad(int pitch, int offset) {
        MusicSong.Track track = kitTrack();
        if (track == null) {
            return;
        }
        List<MusicSong.Pad> pads = new ArrayList<>(track.pads());
        for (int i = 0; i < pads.size(); i++) {
            if (pads.get(i).pitch() == pitch) {
                int target = i + offset;
                if (target >= 0 && target < pads.size()) {
                    pads.add(target, pads.remove(i));
                    view.document().setTrack("", track.withPads(List.copyOf(pads)));
                }
                return;
            }
        }
    }

    /** The sounds a drum can switch to, grouped by family. */
    List<ContextEntry> padSoundEntries(int pitch) {
        List<ContextEntry> families = new ArrayList<>();
        List<String> all = MusicEditorView.instruments();
        for (Map.Entry<String, List<String>> family : MusicEditorView.FAMILIES.entrySet()) {
            families.add(ContextEntry.submenu(family.getKey(), "", () -> {
                List<ContextEntry> sounds = new ArrayList<>();
                for (String sound : all) {
                    if (family.getKey().equals(MusicEditorView.familyOf(sound))) {
                        sounds.add(ContextEntry.of(MusicEditorView.pretty(MusicEditorView.shortSound(sound)), () -> setPadSound(pitch, sound)));
                    }
                }
                return sounds;
            }));
        }
        return families;
    }

    void buildStepBar() {
        view.stepBar.clear();
        view.stepEditors.clear();
        MusicSong.Track track = kitTrack();
        if (track == null) {
            return;
        }
        MusicSong.Pad chosen = track.pads().getFirst();
        for (MusicSong.Pad pad : track.pads()) {
            if (pad.pitch() == view.selectedPad) {
                chosen = pad;
            }
        }
        view.selectedPad = chosen.pitch();
        int pitch = chosen.pitch();
        TextField name = new TextField(chosen.name());
        name.width(Length.fill(1));
        name.hint("This drum's name");
        name.onChange(value -> changePad(pitch, "pad_name_" + pitch, pad -> new MusicSong.Pad(pad.pitch(), value, pad.sound(), pad.volume())));
        view.stepBar.add(name);
        String family = view.padFamily != null ? view.padFamily : MusicEditorView.familyOf(chosen.sound());
        List<String> familyNames = new ArrayList<>(MusicEditorView.FAMILIES.keySet());
        familyNames.add(MusicEditorView.ALL_SOUNDS);
        Dropdown<String> familyPicker = new Dropdown<>(String.class, familyNames);
        familyPicker.width(Length.fill(1));
        familyPicker.setValue(family);
        familyPicker.hint("Narrows the sound list to one kind of instrument");
        familyPicker.onChange(value -> {
            view.padFamily = value;
            view.inspectorDirty = true;
        });
        view.stepBar.add(familyPicker);
        List<String> sounds = new ArrayList<>();
        for (String candidate : MusicEditorView.instruments()) {
            if (family.equals(MusicEditorView.ALL_SOUNDS) || family.equals(MusicEditorView.familyOf(candidate))) {
                sounds.add(candidate);
            }
        }
        if (!sounds.contains(chosen.sound())) {
            sounds.add(chosen.sound());
        }
        Dropdown<String> sound = new Dropdown<>(String.class, sounds);
        sound.width(Length.fill(1));
        sound.labels(value -> MusicEditorView.pretty(MusicEditorView.shortSound(value)));
        sound.setValue(chosen.sound());
        sound.hint("What this drum plays");
        sound.onChange(value -> setPadSound(pitch, value));
        view.stepBar.add(sound);
        Slider level = new Slider(0, 1.5, 0.01);
        level.width(Length.fill(1));
        level.setValue(chosen.volume());
        level.hint("How loud this drum is");
        level.onChange(value -> changePad(pitch, "pad_volume_" + pitch, pad -> new MusicSong.Pad(pad.pitch(), pad.name(), pad.sound(), value)));
        view.stepBar.add(level);
        Keyframes.Target padLevel = view.padTarget(track.id(), chosen);
        view.stepBar.add(view.keyframes.marker(padLevel));
        view.keyframes.lock(level, padLevel);
        view.keyframes.addOpenEditor(view.stepEditors, padLevel);
        view.stepBar.add(new Button("Up", () -> movePad(pitch, -1)).hint("Move this drum up"));
        view.stepBar.add(new Button("Down", () -> movePad(pitch, 1)).hint("Move this drum down"));
        view.stepBar.add(new Button("Add", this::addPad).hint("Add a new drum to the kit"));
        view.stepBar.add(new Button("Remove", () -> removePad(pitch)).hint("Remove this drum and its hits"));
    }
}
