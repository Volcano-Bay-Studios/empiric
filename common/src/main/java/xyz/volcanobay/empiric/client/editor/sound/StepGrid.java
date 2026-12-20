package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.sound.music.SongDocument;
import xyz.volcanobay.empiric.core.ui.ContextEntry;
import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.UiCanvas;
import xyz.volcanobay.empiric.core.ui.UiPoint;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.widget.ContextMenu;

import java.util.ArrayList;
import java.util.List;

/**
 * A drum machine view of the open clip. Each row is one drum of the selected kit and each cell is one step of the grid.
 * Click or drag to paint hits, right click to erase them, and Shift+click a hit to change how hard it plays.
 */
final class StepGrid extends Widget implements MusicEditorView.EditTarget {

    private static final int LABEL = 66;
    private static final int RULER = 12;
    private static final int MIN_ROW = 11;
    private static final int MAX_ROW = 20;
    private static final double EPSILON = 1e-6;
    private static final double[] STRENGTHS = {0.45, 0.75, 1};
    private static final int LABEL_BACK = 0xFF1C1F26;
    private static final int LABEL_SELECTED = 0xFF343A47;
    private static final int CELL = 0xFF262A33;
    private static final int CELL_BEAT = 0xFF313642;
    private static final int CELL_BAR = 0xFF3C4250;

    private final MusicEditorView view;
    private boolean painting;
    private boolean paintOn;
    private boolean seeking;
    private int scrollRow;

    StepGrid(MusicEditorView view) {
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

    private SongDocument document() {
        return view.document();
    }

    private MusicSong.Clip clip() {
        String id = view.drumKitPanel.kitClip();
        return id == null ? null : document().clip(id);
    }

    private List<MusicSong.Pad> pads() {
        MusicSong.Track track = document() == null || view.selectedTrack() == null ? null : document().track(view.selectedTrack());
        return track == null ? List.of() : track.pads();
    }

    private int steps(MusicSong.Clip clip) {
        return Math.max(1, (int) Math.ceil(clip.length() / view.snap() - EPSILON));
    }

    private int rowHeight(int rows) {
        return Math.max(MIN_ROW, Math.min(MAX_ROW, (height() - RULER) / Math.max(1, rows)));
    }

    private int maxScroll(int rows) {
        return Math.max(0, rows - Math.max(1, (height() - RULER) / rowHeight(rows)));
    }

    private int rowAt(double y, int rows) {
        return (int) Math.floor((y - RULER) / rowHeight(rows)) + Math.min(scrollRow, maxScroll(rows));
    }

    private int cellX(int step, int steps) {
        return LABEL + (int) Math.round(step * (width() - LABEL) / (double) steps);
    }

    private int stepAt(double x, int steps) {
        return Math.max(0, Math.min(steps - 1, (int) Math.floor((x - LABEL) * steps / (width() - LABEL))));
    }

    private int noteIndex(List<MusicSong.Note> notes, int pitch, double beat) {
        double half = view.snap() / 2;
        for (int i = 0; i < notes.size(); i++) {
            MusicSong.Note note = notes.get(i);
            if (note.pitch() == pitch && note.beat() >= beat - EPSILON && note.beat() < beat + half) {
                return i;
            }
        }
        return -1;
    }

    /** Sets whether a drum plays on a step. */
    void setStep(int pitch, int step, boolean on) {
        MusicSong.Clip clip = clip();
        if (clip == null) {
            return;
        }
        double beat = step * view.snap();
        List<MusicSong.Note> notes = new ArrayList<>(clip.notes());
        int found = noteIndex(notes, pitch, beat);
        if (on == found >= 0) {
            return;
        }
        if (on) {
            notes.add(new MusicSong.Note(beat, view.snap() * 0.9, pitch, STRENGTHS[1]));
        } else {
            notes.remove(found);
        }
        document().setNotes(clip.id(), notes);
    }

    private void cycleStrength(MusicSong.Clip clip, int found) {
        List<MusicSong.Note> notes = new ArrayList<>(clip.notes());
        MusicSong.Note note = notes.get(found);
        double next = STRENGTHS[0];
        for (double strength : STRENGTHS) {
            if (strength > note.velocity() + 0.01) {
                next = strength;
                break;
            }
        }
        notes.set(found, new MusicSong.Note(note.beat(), note.length(), note.pitch(), next));
        document().setNotes(clip.id(), notes);
    }

    @Override
    protected boolean pointerDown(double x, double y, int button) {
        List<MusicSong.Pad> pads = pads();
        if (pads.isEmpty()) {
            return false;
        }
        view.activate(this);
        MusicSong.Clip clip = clip();
        if (y >= RULER) {
            int row = rowAt(y, pads.size());
            if (row < pads.size() && x < LABEL) {
                return labelDown(pads.get(row), x, y, button);
            }
        }
        if (clip == null) {
            if (button == Keys.LEFT_BUTTON) {
                view.drumKitPanel.addKitClip();
            }
            return true;
        }
        if (y < RULER) {
            if (button == Keys.LEFT_BUTTON && x >= LABEL) {
                seeking = true;
                scrubTo(x, clip);
            }
            return true;
        }
        int row = rowAt(y, pads.size());
        if (row >= pads.size() || x < LABEL || button != Keys.LEFT_BUTTON && button != Keys.RIGHT_BUTTON) {
            return true;
        }
        MusicSong.Pad pad = pads.get(row);
        view.drumKitPanel.selectPad(pad.pitch());
        int step = stepAt(x, steps(clip));
        int found = noteIndex(clip.notes(), pad.pitch(), step * view.snap());
        if (button == Keys.LEFT_BUTTON && found >= 0 && root() != null && Keys.shift(root().modifiers())) {
            cycleStrength(clip, found);
            return true;
        }
        document().beginGesture();
        painting = true;
        paintOn = button == Keys.LEFT_BUTTON && found < 0;
        setStep(pad.pitch(), step, paintOn);
        if (paintOn) {
            view.previewPitch(pad.pitch());
        }
        return true;
    }

    private boolean labelDown(MusicSong.Pad pad, double x, double y, int button) {
        view.drumKitPanel.selectPad(pad.pitch());
        if (button == Keys.LEFT_BUTTON) {
            view.previewPitch(pad.pitch());
        } else if (button == Keys.RIGHT_BUTTON) {
            List<ContextEntry> entries = new ArrayList<>();
            entries.add(ContextEntry.submenu("Change sound", "Pick what this drum plays", () -> view.drumKitPanel.padSoundEntries(pad.pitch())));
            entries.add(ContextEntry.of("Edit this sound", "Open this drum in the Sound tab", () -> view.editSound(pad.sound())));
            entries.add(ContextEntry.of("Move up", () -> view.drumKitPanel.movePad(pad.pitch(), -1)));
            entries.add(ContextEntry.of("Move down", () -> view.drumKitPanel.movePad(pad.pitch(), 1)));
            entries.add(ContextEntry.of("Add drum", view::addPad));
            entries.add(ContextEntry.of("Remove drum", () -> view.drumKitPanel.removePad(pad.pitch())));
            UiPoint at = toRoot(x, y);
            root().openPopup(new ContextMenu(entries), at.x(), at.y());
        }
        return true;
    }

    @Override
    protected void pointerDrag(double x, double y, double dx, double dy, int button) {
        MusicSong.Clip clip = clip();
        List<MusicSong.Pad> pads = pads();
        if (clip == null || pads.isEmpty()) {
            return;
        }
        if (seeking) {
            scrubTo(x, clip);
            return;
        }
        if (painting) {
            int row = Math.max(0, Math.min(pads.size() - 1, rowAt(y, pads.size())));
            setStep(pads.get(row).pitch(), stepAt(x, steps(clip)), paintOn);
        }
    }

    private void scrubTo(double x, MusicSong.Clip clip) {
        double beat = Math.max(0, Math.min(clip.length(), (x - LABEL) * clip.length() / (width() - LABEL)));
        view.scrub(view.songBeatInClip(beat));
    }

    @Override
    protected void pointerUp(double x, double y, int button) {
        if (seeking) {
            view.endScrub();
            seeking = false;
        }
        if (painting) {
            document().endGesture();
            painting = false;
        }
    }

    @Override
    protected boolean scroll(double x, double y, double amountX, double amountY) {
        int limit = maxScroll(pads().size());
        if (limit == 0 || amountY == 0) {
            return false;
        }
        scrollRow = Math.max(0, Math.min(limit, scrollRow - (int) Math.signum(amountY)));
        return true;
    }

    @Override
    protected boolean key(int key, int modifiers) {
        return editKey(key, modifiers);
    }

    @Override
    public boolean editKey(int key, int modifiers) {
        return false;
    }

    @Override
    protected void draw(UiCanvas canvas, float partialTick) {
        canvas.fill(0, 0, width(), height(), color("editor_canvas"));
        List<MusicSong.Pad> pads = pads();
        if (pads.isEmpty()) {
            canvas.text("This track plays one sound. Use Make drum kit in the Track panel to get a step grid.", 6, 6, color("editor_label"), false);
            return;
        }
        MusicSong.Clip clip = clip();
        canvas.pushClip(0, 0, width(), height());
        int rows = rowHeight(pads.size());
        int first = Math.min(scrollRow, maxScroll(pads.size()));
        for (int row = first; row < pads.size(); row++) {
            MusicSong.Pad pad = pads.get(row);
            int y = RULER + (row - first) * rows;
            canvas.fill(0, y, LABEL - 1, y + rows - 1, pad.pitch() == view.drumKitPanel.selectedPad() ? LABEL_SELECTED : LABEL_BACK);
            canvas.text(pad.name(), 3, y + Math.max(0, (rows - 9) / 2), color("editor_text"), false);
            if (clip != null) {
                drawRow(canvas, clip, pad, y, rows);
            }
        }
        if (clip == null) {
            canvas.text("No clip on this track yet. Click here to add one.", LABEL + 6, RULER + 4, color("editor_label"), false);
            canvas.popClip();
            return;
        }
        int steps = steps(clip);
        int beats = Math.max(1, document().song().beatsPerBar());
        for (int bar = 0; bar * beats < clip.length(); bar++) {
            canvas.text(String.valueOf(bar + 1), cellX((int) Math.round(bar * beats / view.snap()), steps) + 2, 2, color("editor_label"), false);
        }
        double head = view.clipPlayhead();
        if (head >= 0) {
            int x = LABEL + (int) Math.round(head * (width() - LABEL) / clip.length());
            canvas.fill(x, 0, x + 1, height(), color("editor_playhead"));
        }
        canvas.popClip();
    }

    private void drawRow(UiCanvas canvas, MusicSong.Clip clip, MusicSong.Pad pad, int y, int rows) {
        int steps = steps(clip);
        int beats = Math.max(1, document().song().beatsPerBar());
        int color = view.selectedTrackColor();
        List<MusicSong.Note> notes = clip.notes();
        for (int step = 0; step < steps; step++) {
            double beat = step * view.snap();
            int x0 = cellX(step, steps);
            int x1 = Math.max(x0 + 2, cellX(step + 1, steps) - 1);
            boolean onBar = Math.abs(beat / beats - Math.rint(beat / beats)) < EPSILON;
            boolean onBeat = Math.abs(beat - Math.rint(beat)) < EPSILON;
            canvas.fill(x0, y, x1, y + rows - 1, onBar ? CELL_BAR : onBeat ? CELL_BEAT : CELL);
            int found = noteIndex(notes, pad.pitch(), beat);
            if (found >= 0) {
                float strength = (float) Math.max(0.3, notes.get(found).velocity());
                canvas.fill(x0 + 1, y + 1, x1 - 1, y + rows - 2, SongTimeline.mix(CELL, color, strength));
            }
        }
    }
}
