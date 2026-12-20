package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.sound.music.Pitch;
import xyz.volcanobay.empiric.core.sound.music.Scale;
import xyz.volcanobay.empiric.core.sound.music.SongDocument;
import xyz.volcanobay.empiric.core.ui.ContextEntry;
import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.UiCanvas;
import xyz.volcanobay.empiric.core.ui.UiPoint;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.widget.ContextMenu;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * The notes of one clip on a grid of pitch against time. Dragging on empty space draws a note, dragging a note moves it,
 * its right edge sets its length, and right click opens a menu. Shift+drag selects a box. The strip along the bottom sets how
 * hard each note is played.
 */
final class PianoRoll extends Widget implements MusicEditorView.EditTarget {

    private static final int KEYS = 38;
    private static final int RULER = 13;
    private static final int VELOCITY = 36;
    private static final int EDGE = 4;
    private static final int FOLLOW_MARGIN = 16;
    private static final int KEY_Q = 81;
    private static final int KEY_D = 68;
    private static final int IN_SCALE = 0xFF1C2027;
    private static final int OUT_OF_SCALE = 0xFF121419;
    private static final int ROOT_ROW = 0xFF232A36;
    private static final int LINE = 0xFF252931;
    private static final int BEAT_LINE = 0xFF2F343E;
    private static final int BAR_LINE = 0xFF454B58;
    private static final int WHITE_KEY = 0xFFD8DCE3;
    private static final int BLACK_KEY = 0xFF2A2D34;
    private static final int KEY_LINE = 0xFF8A8F99;
    private static final int SELECTED = 0xFFFFFFFF;
    private static final int BOX = 0x405B8DEF;
    private static final int BOX_EDGE = 0xFF8FC1F0;
    private static final int STRIP = 0xFF101216;
    private static final int PAST_END = 0x90101216;
    private static final float SMALL = 0.75f;
    private static final double MIN_ZOOM = 6;
    private static final double MAX_ZOOM = 240;
    private static final double ZOOM_STEP = 1.2;
    private static final int MIN_ROW = 5;
    private static final int MAX_ROW = 22;
    private static final double SCROLL_PIXELS = 30;
    private static final int HIGHEST = 127;
    private static final boolean[] BLACK = {false, true, false, true, false, false, true, false, true, false, true, false};
    private static final List<MusicSong.Note> CLIPBOARD = new ArrayList<>();

    private enum Mode {
        NONE, MOVE, RESIZE, BOX, VELOCITY, PAN, KEYBOARD, SEEK, LOOP
    }

    private final MusicEditorView view;
    private final TreeSet<Integer> selection = new TreeSet<>();
    private List<MusicSong.Note> known = List.of();
    private List<MusicSong.Note> base = List.of();
    private String clipId;
    private Mode mode = Mode.NONE;
    private double zoom = 32;
    private int rowHeight = 9;
    private double scrollBeat;
    private double topPitch = 84;
    private double grabBeat;
    private int grabPitch;
    private double boxX;
    private double boxY;
    private double pointerX;
    private double pointerY;
    private double cursorBeat;
    private int lastKey = -1;

    PianoRoll(MusicEditorView view) {
        this.view = view;
    }

    @Override
    protected boolean interactive() {
        return true;
    }

    @Override
    public boolean focusable() {
        return true;
    }

    /** Shows a clip. Opening a different one clears the selection and centres on its notes. */
    void open(String id) {
        if (id != null && id.equals(clipId)) {
            return;
        }
        clipId = id;
        selection.clear();
        scrollBeat = 0;
        MusicSong.Clip clip = clip();
        known = clip == null ? List.of() : clip.notes();
        if (clip != null && !clip.notes().isEmpty()) {
            int low = HIGHEST;
            int high = 0;
            for (MusicSong.Note note : clip.notes()) {
                low = Math.min(low, note.pitch());
                high = Math.max(high, note.pitch());
            }
            topPitch = Math.min(HIGHEST, (low + high) / 2.0 + Math.max(6, gridHeight() / (2.0 * rowHeight)));
        }
    }

    private int gridHeight() {
        return Math.max(1, height() - RULER - VELOCITY);
    }

    private SongDocument document() {
        return view.document();
    }

    private MusicSong.Clip clip() {
        MusicSong.Clip clip = clipId == null || document() == null ? null : document().clip(clipId);
        return clip == null || clip.isAudio() ? null : clip;
    }

    private boolean showsAudio() {
        MusicSong.Clip clip = clipId == null || document() == null ? null : document().clip(clipId);
        return clip != null && clip.isAudio();
    }

    private List<MusicSong.Note> notes() {
        MusicSong.Clip clip = clip();
        if (clip == null) {
            known = List.of();
            selection.clear();
            return known;
        }
        if (clip.notes() != known) {
            known = clip.notes();
            selection.removeIf(index -> index >= known.size());
        }
        return known;
    }

    private void apply(List<MusicSong.Note> notes) {
        document().setNotes(clipId, notes);
        MusicSong.Clip clip = clip();
        known = clip == null ? List.of() : clip.notes();
    }

    /** Where a beat is drawn, across this widget. */
    public int screenX(double beat) {
        return xOf(beat);
    }

    private int xOf(double beat) {
        return KEYS + (int) Math.round((beat - scrollBeat) * zoom);
    }

    private double beatAt(double x) {
        return scrollBeat + (x - KEYS) / zoom;
    }

    private int yOf(int pitch) {
        return RULER + (int) Math.round((topPitch - pitch) * rowHeight);
    }

    private int pitchAt(double y) {
        return Math.max(0, Math.min(HIGHEST, (int) Math.ceil(topPitch - (y - RULER) / rowHeight)));
    }

    private double snap(double beat) {
        double step = view.snap();
        return Math.max(0, Math.round(beat / step) * step);
    }

    private double snapDown(double beat) {
        double step = view.snap();
        return Math.max(0, Math.floor(beat / step + 1e-9) * step);
    }

    private int keyed(int pitch) {
        if (!view.inKey()) {
            return Math.max(0, Math.min(HIGHEST, pitch));
        }
        Scale scale = Scale.named(document().song().scale());
        if (scale == null) {
            return Math.max(0, Math.min(HIGHEST, pitch));
        }
        return Math.max(0, Math.min(HIGHEST, scale.snap(root(document().song()), pitch)));
    }

    private static int root(MusicSong song) {
        try {
            return Pitch.parse(song.key());
        } catch (IllegalArgumentException e) {
            return 60;
        }
    }

    private int noteAt(double x, double y) {
        List<MusicSong.Note> notes = notes();
        int pitch = pitchAt(y);
        double beat = beatAt(x);
        for (int i = notes.size() - 1; i >= 0; i--) {
            MusicSong.Note note = notes.get(i);
            if (note.pitch() == pitch && beat >= note.beat() && beat < note.beat() + note.length()) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected boolean pointerDown(double x, double y, int button) {
        if (clip() == null) {
            return false;
        }
        view.activate(this);
        pointerX = x;
        pointerY = y;
        if (button == Keys.MIDDLE_BUTTON) {
            mode = Mode.PAN;
            return true;
        }
        if (y >= height() - VELOCITY) {
            if (button == Keys.LEFT_BUTTON && x >= KEYS) {
                document().beginGesture();
                mode = Mode.VELOCITY;
                dragVelocity(x, y);
            }
            return true;
        }
        if (button == Keys.LEFT_BUTTON && x >= KEYS && Math.abs(x - xOf(clip().length())) <= EDGE && (y < RULER || noteAt(x, y) < 0)) {
            document().beginGesture();
            mode = Mode.LOOP;
            return true;
        }
        if (y < RULER) {
            if (button == Keys.LEFT_BUTTON && x >= KEYS) {
                mode = Mode.SEEK;
                scrubTo(x);
            }
            return true;
        }
        if (x < KEYS) {
            if (button == Keys.LEFT_BUTTON) {
                mode = Mode.KEYBOARD;
                sound(pitchAt(y));
            }
            return true;
        }
        int hit = noteAt(x, y);
        if (button == Keys.RIGHT_BUTTON) {
            openMenu(x, y, hit);
            return true;
        }
        if (button != Keys.LEFT_BUTTON) {
            return false;
        }
        boolean shift = root0Shift();
        if (hit < 0 && shift) {
            mode = Mode.BOX;
            boxX = x;
            boxY = y;
            selection.clear();
            return true;
        }
        document().beginGesture();
        if (hit >= 0) {
            grabNote(hit, x, y, shift);
        } else {
            drawNote(x, y);
        }
        return true;
    }

    private boolean root0Shift() {
        return root() != null && Keys.shift(root().modifiers());
    }

    private void grabNote(int hit, double x, double y, boolean shift) {
        if (shift) {
            if (!selection.remove(hit)) {
                selection.add(hit);
            }
        } else if (!selection.contains(hit)) {
            selection.clear();
            selection.add(hit);
        }
        base = new ArrayList<>(notes());
        MusicSong.Note note = base.get(hit);
        grabBeat = beatAt(x);
        grabPitch = pitchAt(y);
        mode = x >= xOf(note.beat() + note.length()) - EDGE ? Mode.RESIZE : Mode.MOVE;
        sound(note.pitch());
    }

    private void drawNote(double x, double y) {
        selection.clear();
        double beat = snapDown(beatAt(x));
        int pitch = keyed(pitchAt(y));
        List<MusicSong.Note> notes = new ArrayList<>(notes());
        double length = view.noteLength();
        for (int stacked : stack(pitch)) {
            selection.add(notes.size());
            notes.add(new MusicSong.Note(beat, length, stacked, view.noteVelocity()));
        }
        apply(notes);
        base = new ArrayList<>(notes);
        grabBeat = beat + length;
        grabPitch = pitch;
        mode = Mode.RESIZE;
        sound(pitch);
    }

    private List<Integer> stack(int pitch) {
        int size = view.chordSize();
        Scale scale = Scale.named(document().song().scale());
        if (size <= 1 || scale == null) {
            return List.of(pitch);
        }
        int songRoot = root(document().song());
        int snapped = scale.snap(songRoot, pitch);
        int degree = 0;
        while (scale.note(songRoot, degree) < snapped) {
            degree++;
        }
        while (scale.note(songRoot, degree) > snapped) {
            degree--;
        }
        List<Integer> chord = new ArrayList<>();
        for (int note : scale.chord(songRoot, degree, size)) {
            if (note <= HIGHEST) {
                chord.add(note);
            }
        }
        return chord;
    }

    private void sound(int pitch) {
        if (pitch == lastKey) {
            return;
        }
        lastKey = pitch;
        view.previewPitch(pitch);
    }

    private void scrubTo(double x) {
        MusicSong.Clip clip = clip();
        cursorBeat = Math.max(0, Math.min(clip.length() - view.snap(), snap(beatAt(x))));
        view.scrub(view.songBeatInClip(cursorBeat));
    }

    private void pasteAtPlayhead() {
        double head = view.clipPlayhead();
        paste(head >= 0 ? snap(head) : cursorBeat);
        if (!view.isSounding()) {
            view.scrub(view.songBeatInClip(cursorBeat));
            view.endScrub();
        }
    }

    private void openMenu(double x, double y, int hit) {
        List<ContextEntry> entries = new ArrayList<>();
        double beat = snap(beatAt(x));
        if (hit >= 0) {
            if (!selection.contains(hit)) {
                selection.clear();
                selection.add(hit);
            }
            entries.add(ContextEntry.of("Copy", this::copySelection));
            entries.add(ContextEntry.of("Cut", () -> {
                copySelection();
                deleteSelection();
            }));
            entries.add(ContextEntry.of("Duplicate", this::duplicateSelection));
            entries.add(ContextEntry.SEPARATOR);
            entries.add(ContextEntry.of("Octave up", () -> transpose(12)));
            entries.add(ContextEntry.of("Octave down", () -> transpose(-12)));
            entries.add(ContextEntry.of("Quantize", "Q", this::quantize));
            entries.add(ContextEntry.of("Make legato", this::legato));
            entries.add(ContextEntry.of("Reverse", this::reverse));
            entries.add(ContextEntry.SEPARATOR);
            entries.add(ContextEntry.of("Delete", this::deleteSelection));
        } else {
            selection.clear();
            if (!CLIPBOARD.isEmpty()) {
                entries.add(ContextEntry.of("Paste here", () -> paste(beat)));
            }
            entries.add(ContextEntry.of("Select all", () -> {
                for (int i = 0; i < notes().size(); i++) {
                    selection.add(i);
                }
            }));
            if (!notes().isEmpty()) {
                entries.add(ContextEntry.of("Quantize all", "Q", this::quantize));
            }
        }
        UiPoint at = toRoot(x, y);
        root().openPopup(new ContextMenu(entries), at.x(), at.y());
    }

    @Override
    protected void pointerDrag(double x, double y, double dx, double dy, int button) {
        pointerX = x;
        pointerY = y;
        switch (mode) {
            case MOVE -> dragMove(x, y);
            case RESIZE -> dragResize(x);
            case BOX -> updateBox(x, y);
            case VELOCITY -> dragVelocity(x, y);
            case PAN -> {
                scrollBeat = Math.max(0, scrollBeat - dx / zoom);
                topPitch = clampTop(topPitch + dy / rowHeight);
            }
            case KEYBOARD -> sound(pitchAt(y));
            case SEEK -> scrubTo(x);
            case LOOP -> {
                double length = Math.max(view.snap(), snap(beatAt(x)));
                if (length != clip().length()) {
                    document().setClipLength(clipId, length);
                }
            }
            default -> {
            }
        }
    }

    private void dragMove(double x, double y) {
        double step = view.snap();
        double beats = Math.round((beatAt(x) - grabBeat) / step) * step;
        int pitches = pitchAt(y) - grabPitch;
        double earliest = Double.MAX_VALUE;
        for (int index : selection) {
            earliest = Math.min(earliest, base.get(index).beat());
        }
        beats = Math.max(beats, -earliest);
        List<MusicSong.Note> notes = new ArrayList<>(base);
        for (int index : selection) {
            MusicSong.Note note = base.get(index);
            notes.set(index, new MusicSong.Note(note.beat() + beats, note.length(), keyed(note.pitch() + pitches), note.velocity()));
        }
        apply(notes);
        if (!selection.isEmpty()) {
            sound(notes.get(selection.first()).pitch());
        }
    }

    private void dragResize(double x) {
        double step = view.snap();
        double change = Math.round((beatAt(x) - grabBeat) / step) * step;
        List<MusicSong.Note> notes = new ArrayList<>(base);
        for (int index : selection) {
            MusicSong.Note note = base.get(index);
            notes.set(index, new MusicSong.Note(note.beat(), Math.max(step, note.length() + change), note.pitch(), note.velocity()));
        }
        apply(notes);
    }

    private void updateBox(double x, double y) {
        selection.clear();
        double fromBeat = beatAt(Math.min(x, boxX));
        double toBeat = beatAt(Math.max(x, boxX));
        int high = pitchAt(Math.min(y, boxY));
        int low = pitchAt(Math.max(y, boxY));
        List<MusicSong.Note> notes = notes();
        for (int i = 0; i < notes.size(); i++) {
            MusicSong.Note note = notes.get(i);
            if (note.pitch() >= low && note.pitch() <= high && note.beat() < toBeat && note.beat() + note.length() > fromBeat) {
                selection.add(i);
            }
        }
    }

    private void dragVelocity(double x, double y) {
        double velocity = Math.max(0.02, Math.min(1, (height() - 2 - y) / (VELOCITY - 4)));
        List<MusicSong.Note> notes = new ArrayList<>(notes());
        boolean changed = false;
        for (int i = 0; i < notes.size(); i++) {
            MusicSong.Note note = notes.get(i);
            boolean aimed = Math.abs(xOf(note.beat()) - x) <= 3;
            if (aimed && (selection.isEmpty() || selection.contains(i)) && note.velocity() != velocity) {
                notes.set(i, new MusicSong.Note(note.beat(), note.length(), note.pitch(), velocity));
                changed = true;
            }
        }
        if (changed) {
            apply(notes);
        }
    }

    @Override
    protected void pointerUp(double x, double y, int button) {
        if (mode == Mode.SEEK) {
            view.endScrub();
        }
        if (mode == Mode.MOVE || mode == Mode.RESIZE || mode == Mode.VELOCITY || mode == Mode.LOOP) {
            document().endGesture();
        }
        mode = Mode.NONE;
        lastKey = -1;
    }

    @Override
    protected boolean key(int key, int modifiers) {
        return editKey(key, modifiers);
    }

    @Override
    public boolean editKey(int key, int modifiers) {
        if (clip() == null) {
            return false;
        }
        boolean control = Keys.control(modifiers);
        if (key == Keys.DELETE || key == Keys.BACKSPACE) {
            deleteSelection();
            return true;
        }
        if (control && key == Keys.A) {
            selection.clear();
            for (int i = 0; i < notes().size(); i++) {
                selection.add(i);
            }
            return true;
        }
        if (control && key == Keys.C) {
            copySelection();
            return true;
        }
        if (control && key == Keys.X) {
            copySelection();
            deleteSelection();
            return true;
        }
        if (control && key == Keys.V) {
            pasteAtPlayhead();
            return true;
        }
        if (control && key == KEY_D) {
            duplicateSelection();
            return true;
        }
        if (!control && key == KEY_Q) {
            quantize();
            return true;
        }
        if (selection.isEmpty()) {
            return false;
        }
        if (key == Keys.UP || key == Keys.DOWN) {
            int direction = key == Keys.UP ? 1 : -1;
            transpose(Keys.shift(modifiers) ? direction * 12 : direction);
            return true;
        }
        if (key == Keys.LEFT || key == Keys.RIGHT) {
            nudge(key == Keys.RIGHT ? view.snap() : -view.snap());
            return true;
        }
        return false;
    }

    private List<Integer> targets() {
        List<MusicSong.Note> notes = notes();
        List<Integer> indexes = new ArrayList<>(selection);
        if (indexes.isEmpty()) {
            for (int i = 0; i < notes.size(); i++) {
                indexes.add(i);
            }
        }
        return indexes;
    }

    /** Lines the selected notes, or all of them, up with the grid. */
    private void quantize() {
        double step = view.snap();
        List<MusicSong.Note> notes = new ArrayList<>(notes());
        for (int index : targets()) {
            MusicSong.Note note = notes.get(index);
            double length = Math.max(step, Math.round(note.length() / step) * step);
            notes.set(index, new MusicSong.Note(Math.round(note.beat() / step) * step, length, note.pitch(), note.velocity()));
        }
        apply(notes);
    }

    /** Stretches each selected note to reach the next one. */
    private void legato() {
        List<MusicSong.Note> notes = new ArrayList<>(notes());
        List<Integer> indexes = targets();
        for (int index : indexes) {
            MusicSong.Note note = notes.get(index);
            double next = Double.MAX_VALUE;
            for (int other : indexes) {
                double beat = notes.get(other).beat();
                if (beat > note.beat() + 1e-6) {
                    next = Math.min(next, beat);
                }
            }
            if (next != Double.MAX_VALUE) {
                notes.set(index, new MusicSong.Note(note.beat(), next - note.beat(), note.pitch(), note.velocity()));
            }
        }
        apply(notes);
    }

    /** Plays the selected notes backwards in the same space. */
    private void reverse() {
        List<MusicSong.Note> notes = new ArrayList<>(notes());
        List<Integer> indexes = targets();
        double first = Double.MAX_VALUE;
        double last = 0;
        for (int index : indexes) {
            first = Math.min(first, notes.get(index).beat());
            last = Math.max(last, notes.get(index).beat() + notes.get(index).length());
        }
        for (int index : indexes) {
            MusicSong.Note note = notes.get(index);
            notes.set(index, new MusicSong.Note(first + last - note.beat() - note.length(), note.length(), note.pitch(), note.velocity()));
        }
        apply(notes);
    }

    /** Scrolls so the playhead stays on screen. */
    void follow(double beat) {
        int x = xOf(beat);
        if (x < KEYS || x > width() - FOLLOW_MARGIN) {
            scrollBeat = Math.max(0, beat - 1);
        }
    }

    /** Zooms so the whole clip fits. */
    void fit() {
        if (clip() != null) {
            zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, (width() - KEYS - FOLLOW_MARGIN) / clip().length()));
            scrollBeat = 0;
        }
    }

    private void deleteSelection() {
        if (selection.isEmpty()) {
            return;
        }
        List<MusicSong.Note> notes = new ArrayList<>(notes());
        for (int index : selection.descendingSet()) {
            notes.remove(index);
        }
        selection.clear();
        apply(notes);
    }

    private void copySelection() {
        if (selection.isEmpty()) {
            return;
        }
        CLIPBOARD.clear();
        double first = Double.MAX_VALUE;
        for (int index : selection) {
            first = Math.min(first, notes().get(index).beat());
        }
        for (int index : selection) {
            MusicSong.Note note = notes().get(index);
            CLIPBOARD.add(new MusicSong.Note(note.beat() - first, note.length(), note.pitch(), note.velocity()));
        }
    }

    private void paste(double at) {
        if (CLIPBOARD.isEmpty()) {
            return;
        }
        List<MusicSong.Note> notes = new ArrayList<>(notes());
        selection.clear();
        double end = at;
        for (MusicSong.Note note : CLIPBOARD) {
            selection.add(notes.size());
            notes.add(new MusicSong.Note(at + note.beat(), note.length(), note.pitch(), note.velocity()));
            end = Math.max(end, at + note.beat() + note.length());
        }
        apply(notes);
        cursorBeat = snap(end);
    }

    private void duplicateSelection() {
        if (selection.isEmpty()) {
            return;
        }
        double first = Double.MAX_VALUE;
        double last = 0;
        for (int index : selection) {
            MusicSong.Note note = notes().get(index);
            first = Math.min(first, note.beat());
            last = Math.max(last, note.beat() + note.length());
        }
        double step = view.snap();
        double span = Math.ceil((last - first) / step - 1e-9) * step;
        List<MusicSong.Note> notes = new ArrayList<>(notes());
        TreeSet<Integer> copies = new TreeSet<>();
        for (int index : selection) {
            MusicSong.Note note = notes.get(index);
            copies.add(notes.size());
            notes.add(new MusicSong.Note(note.beat() + span, note.length(), note.pitch(), note.velocity()));
        }
        selection.clear();
        selection.addAll(copies);
        apply(notes);
    }

    private void transpose(int amount) {
        List<MusicSong.Note> notes = new ArrayList<>(notes());
        for (int index : selection) {
            MusicSong.Note note = notes.get(index);
            int pitch = note.pitch() + amount;
            if (view.inKey() && Math.abs(amount) == 1) {
                int moved = keyed(pitch);
                while (moved == note.pitch() && pitch > 0 && pitch < HIGHEST) {
                    pitch += amount;
                    moved = keyed(pitch);
                }
                pitch = moved;
            }
            notes.set(index, new MusicSong.Note(note.beat(), note.length(), Math.max(0, Math.min(HIGHEST, pitch)), note.velocity()));
        }
        apply(notes);
    }

    private void nudge(double amount) {
        List<MusicSong.Note> notes = new ArrayList<>(notes());
        for (int index : selection) {
            if (notes.get(index).beat() + amount < 0) {
                return;
            }
        }
        for (int index : selection) {
            MusicSong.Note note = notes.get(index);
            notes.set(index, new MusicSong.Note(note.beat() + amount, note.length(), note.pitch(), note.velocity()));
        }
        apply(notes);
    }

    private double clampTop(double top) {
        double visible = gridHeight() / (double) rowHeight;
        return Math.max(Math.min(HIGHEST + 1, visible - 1), Math.min(HIGHEST + 1, top));
    }

    @Override
    protected boolean scroll(double x, double y, double amountX, double amountY) {
        if (clip() == null) {
            return false;
        }
        int modifiers = root() == null ? 0 : root().modifiers();
        if (Keys.control(modifiers)) {
            if (x < KEYS) {
                rowHeight = Math.max(MIN_ROW, Math.min(MAX_ROW, rowHeight + (int) Math.signum(amountY)));
                topPitch = clampTop(topPitch);
                return true;
            }
            double anchor = beatAt(x);
            zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * Math.pow(ZOOM_STEP, amountY)));
            scrollBeat = Math.max(0, anchor - (x - KEYS) / zoom);
            return true;
        }
        double sideways = Keys.shift(modifiers) ? amountX + amountY : amountX;
        if (sideways != 0) {
            scrollBeat = Math.max(0, scrollBeat - sideways * SCROLL_PIXELS / zoom);
        }
        if (!Keys.shift(modifiers) && amountY != 0) {
            topPitch = clampTop(topPitch + amountY * 2);
        }
        return true;
    }

    @Override
    protected void draw(UiCanvas canvas, float partialTick) {
        canvas.fill(0, 0, width(), height(), color("editor_canvas"));
        MusicSong.Clip clip = clip();
        if (clip == null) {
            String message = showsAudio() ? "This clip plays a recording. Trim, split and fade it in the timeline" : "Click a clip in the timeline to edit its notes";
            canvas.centeredText(message, width() / 2, height() / 2 - 4, color("editor_label"), false);
            return;
        }
        MusicSong song = document().song();
        int gridBottom = height() - VELOCITY;
        canvas.pushClip(0, 0, width(), height());
        canvas.pushClip(KEYS, RULER, Math.max(0, width() - KEYS), Math.max(0, gridBottom - RULER));
        drawRows(canvas, song, gridBottom);
        drawGrid(canvas, song, gridBottom);
        int end = xOf(clip.length());
        if (end < width()) {
            canvas.fill(Math.max(KEYS, end), RULER, width(), gridBottom, PAST_END);
        }
        drawNotes(canvas, gridBottom);
        if (mode == Mode.BOX) {
            int x0 = (int) Math.min(pointerX, boxX);
            int y0 = (int) Math.min(pointerY, boxY);
            int x1 = (int) Math.max(pointerX, boxX);
            int y1 = (int) Math.max(pointerY, boxY);
            canvas.fill(x0, y0, x1, y1, BOX);
            canvas.outline(x0, y0, x1 - x0, y1 - y0, BOX_EDGE);
        }
        canvas.popClip();
        drawRuler(canvas, song);
        drawKeyboard(canvas, song, gridBottom);
        drawVelocity(canvas, gridBottom);
        int loopEnd = xOf(clip.length());
        if (loopEnd >= KEYS && loopEnd < width()) {
            canvas.fill(loopEnd, RULER, loopEnd + 1, gridBottom, color("editor_highlight"));
            canvas.fill(loopEnd - 2, 0, loopEnd + 3, RULER, color("editor_highlight"));
        }
        double head = view.clipPlayhead();
        if (head >= 0) {
            int x = xOf(head);
            if (x >= KEYS) {
                canvas.fill(x, 0, x + 1, height(), color("editor_playhead"));
            }
        }
        canvas.popClip();
    }

    private boolean inScale(MusicSong song, int pitch) {
        Scale scale = Scale.named(song.scale());
        return scale == null || scale.snap(root(song), pitch) == pitch;
    }

    private void drawRows(UiCanvas canvas, MusicSong song, int gridBottom) {
        int songRoot = root(song);
        int top = Math.min(HIGHEST, (int) Math.ceil(topPitch));
        for (int pitch = top; pitch >= 0; pitch--) {
            int y = yOf(pitch);
            if (y >= gridBottom) {
                break;
            }
            boolean rootRow = Math.floorMod(pitch - songRoot, 12) == 0;
            int color = rootRow ? ROOT_ROW : inScale(song, pitch) ? IN_SCALE : OUT_OF_SCALE;
            canvas.fill(KEYS, y, width(), y + rowHeight, color);
            canvas.fill(KEYS, y + rowHeight - 1, width(), y + rowHeight, LINE);
        }
    }

    private void drawGrid(UiCanvas canvas, MusicSong song, int gridBottom) {
        double step = view.snap();
        while (step * zoom < 5) {
            step *= 2;
        }
        int beats = Math.max(1, song.beatsPerBar());
        long first = (long) Math.floor(scrollBeat / step);
        long last = (long) Math.ceil(beatAt(width()) / step);
        for (long i = first; i <= last; i++) {
            double beat = i * step;
            int x = xOf(beat);
            boolean whole = Math.abs(beat - Math.rint(beat)) < 1e-6;
            boolean bar = whole && Math.floorMod(Math.round(beat), (long) beats) == 0;
            canvas.fill(x, RULER, x + 1, gridBottom, bar ? BAR_LINE : whole ? BEAT_LINE : LINE);
        }
    }

    private void drawNotes(UiCanvas canvas, int gridBottom) {
        int color = view.selectedTrackColor();
        for (MusicSong.Note note : view.rollGenerated()) {
            int y = yOf(note.pitch());
            int x0 = xOf(note.beat());
            int x1 = Math.max(x0 + 2, xOf(note.beat() + note.length()));
            if (y < gridBottom && y + rowHeight >= RULER && x1 >= KEYS && x0 <= width()) {
                canvas.fill(x0, y, x1, y + rowHeight - 1, SongTimeline.mix(color, color("editor_canvas"), 0.72f));
                canvas.outline(x0, y, x1 - x0, rowHeight - 1, SongTimeline.mix(color, color("editor_canvas"), 0.25f));
            }
        }
        List<MusicSong.Note> notes = notes();
        for (int i = 0; i < notes.size(); i++) {
            MusicSong.Note note = notes.get(i);
            int y = yOf(note.pitch());
            if (y >= gridBottom || y + rowHeight < RULER) {
                continue;
            }
            int x0 = xOf(note.beat());
            int x1 = Math.max(x0 + 2, xOf(note.beat() + note.length()));
            if (x1 < KEYS || x0 > width()) {
                continue;
            }
            int body = SongTimeline.mix(color, color("editor_canvas"), 0.45f * (1 - (float) note.velocity()));
            canvas.fill(x0, y, x1, y + rowHeight - 1, body);
            canvas.fill(x1 - 2, y, x1, y + rowHeight - 1, SongTimeline.mix(body, SELECTED, 0.35f));
            if (selection.contains(i)) {
                canvas.outline(x0, y, x1 - x0, rowHeight - 1, SELECTED);
            }
        }
    }

    private void drawRuler(UiCanvas canvas, MusicSong song) {
        canvas.fill(0, 0, width(), RULER, 0xFF20232B);
        canvas.fill(0, RULER - 1, width(), RULER, LINE);
        canvas.pushClip(KEYS, 0, Math.max(0, width() - KEYS), RULER);
        int beats = Math.max(1, song.beatsPerBar());
        int firstBar = (int) Math.floor(scrollBeat / beats);
        int lastBar = (int) Math.ceil(beatAt(width()) / beats);
        int every = zoom * beats >= 22 ? 1 : zoom * beats >= 11 ? 2 : 4;
        for (int bar = firstBar; bar <= lastBar; bar++) {
            if (bar % every == 0) {
                int x = xOf(bar * (double) beats);
                canvas.fill(x, 0, x + 1, RULER, color("editor_label"));
                canvas.text(String.valueOf(bar + 1), x + 2, 3, color("editor_label"), false, SMALL);
            }
        }
        int cursor = xOf(cursorBeat);
        canvas.fill(cursor - 1, RULER - 3, cursor + 2, RULER - 1, BOX_EDGE);
        canvas.popClip();
    }

    private void drawKeyboard(UiCanvas canvas, MusicSong song, int gridBottom) {
        canvas.pushClip(0, RULER, KEYS, Math.max(0, gridBottom - RULER));
        canvas.fill(0, RULER, KEYS, gridBottom, WHITE_KEY);
        int top = Math.min(HIGHEST, (int) Math.ceil(topPitch));
        for (int pitch = top; pitch >= 0; pitch--) {
            int y = yOf(pitch);
            if (y >= gridBottom) {
                break;
            }
            int semitone = Math.floorMod(pitch, 12);
            if (BLACK[semitone]) {
                canvas.fill(0, y, KEYS - 12, y + rowHeight, BLACK_KEY);
            } else {
                canvas.fill(0, y + rowHeight - 1, KEYS, y + rowHeight, KEY_LINE);
            }
            if (semitone == 0 && rowHeight >= 7) {
                canvas.text(Pitch.name(pitch), KEYS - 16, y + 1, 0xFF30343C, false, SMALL);
            }
        }
        canvas.popClip();
    }

    private void drawVelocity(UiCanvas canvas, int gridBottom) {
        canvas.fill(0, gridBottom, width(), height(), STRIP);
        canvas.fill(0, gridBottom, width(), gridBottom + 1, BAR_LINE);
        canvas.text("Hit", 4, gridBottom + 4, color("editor_label"), false, SMALL);
        canvas.pushClip(KEYS, gridBottom, Math.max(0, width() - KEYS), VELOCITY);
        int color = view.selectedTrackColor();
        for (MusicSong.Note note : view.rollGenerated()) {
            int bar = (int) Math.round(note.velocity() * (VELOCITY - 4));
            canvas.fill(xOf(note.beat()), height() - 2 - bar, xOf(note.beat()) + 1, height() - 2, SongTimeline.mix(color, STRIP, 0.5f));
        }
        List<MusicSong.Note> notes = notes();
        for (int i = 0; i < notes.size(); i++) {
            MusicSong.Note note = notes.get(i);
            int x = xOf(note.beat());
            int bar = (int) Math.round(note.velocity() * (VELOCITY - 4));
            canvas.fill(x, height() - 2 - bar, x + 2, height() - 2, selection.contains(i) ? SELECTED : color);
        }
        canvas.popClip();
    }
}
