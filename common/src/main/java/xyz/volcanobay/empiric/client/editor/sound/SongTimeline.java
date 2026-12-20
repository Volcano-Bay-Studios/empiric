package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.sound.SoundFormat;
import xyz.volcanobay.empiric.core.sound.music.Modulators;
import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.sound.music.SongDocument;
import xyz.volcanobay.empiric.core.ui.ContextEntry;
import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.UiCanvas;
import xyz.volcanobay.empiric.core.ui.UiPoint;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.widget.ContextMenu;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The song as rows of instruments with clips laid along them. Dragging on an empty row draws a new clip. Clips drag to
 * move, their right edge sets how long they last, and Ctrl+drag copies them, and right click opens a menu. The wheel zooms, and Shift+wheel
 * or a sideways swipe moves along the song.
 */
final class SongTimeline extends Widget implements MusicEditorView.EditTarget {

    static final int[] TRACK_COLORS = {0xFF5B8DEF, 0xFFE58F5B, 0xFF62C98B, 0xFFC77BE0, 0xFFE5C95B, 0xFF5BC7D6, 0xFFE5737F, 0xFF9AA5E8};
    private static final int HEADER = 104;
    private static final int KEY_D = 68;
    private static final int SECTION_STRIP = 11;
    private static final int RULER = 13;
    private static final int TOP = SECTION_STRIP + RULER;
    private static final int ROW = 26;
    private static final int CURVE_LANE = 18;
    private static final int CURVE_BACKGROUND = 0xFF12141A;
    private static final int[] CURVE_COLORS = {0xFFE5C95B, 0xFF62C98B, 0xFF6FA8E5, 0xFFE5737F};
    private static final int EDGE = 5;
    private static final int LEFT_EDGE = 3;
    private static final int KEY_B = 66;
    private static final int FOLLOW_MARGIN = 16;
    private static final int MUTE_SIZE = 11;
    private static final int ROW_ALT = 0xFF181B21;
    private static final int HEADER_COLOR = 0xFF20232B;
    private static final int HEADER_SELECTED = 0xFF2F3542;
    private static final int BAR_LINE = 0xFF343945;
    private static final int SECTION = 0xFF3B4254;
    private static final float SMALL = 0.75f;
    private static final double MIN_ZOOM = 2;
    private static final double MAX_ZOOM = 64;
    private static final double ZOOM_STEP = 1.2;
    private static final double SCROLL_PIXELS = 30;

    private enum Mode {
        NONE, MOVE, REPEAT, NEW_CLIP, SEEK, PAN, TRIM
    }

    private final MusicEditorView view;
    private double zoom = 10;
    private double scrollBeat;
    private int scrollRow;
    private Mode mode = Mode.NONE;
    private int dragIndex = -1;
    private double grabOffset;
    private double newStart;
    private boolean linkedEdge;
    private double menuBeat;
    private MusicSong.Placement copied;
    private MusicSong lanesFor;
    private int[] lanes = new int[0];
    private int[] rowLanes = new int[0];

    SongTimeline(MusicEditorView view) {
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

    /** Where a beat is drawn, across this widget. */
    public int screenX(double beat) {
        return xOf(beat);
    }

    private int xOf(double beat) {
        return HEADER + (int) Math.round((beat - scrollBeat) * zoom);
    }

    private double beatAt(double x) {
        return scrollBeat + (x - HEADER) / zoom;
    }

    /** Gives clips that overlap on a track their own lane, so none hides another. */
    private void layoutLanes() {
        MusicSong song = document().song();
        if (song == lanesFor) {
            return;
        }
        lanesFor = song;
        lanes = new int[song.placements().size()];
        rowLanes = new int[song.tracks().size()];
        for (int row = 0; row < rowLanes.length; row++) {
            String track = song.tracks().get(row).id();
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < lanes.length; i++) {
                if (song.placements().get(i).track().equals(track)) {
                    order.add(i);
                }
            }
            order.sort(Comparator.comparingDouble(i -> song.placements().get(i).beat()));
            List<Double> ends = new ArrayList<>();
            for (int index : order) {
                MusicSong.Placement placement = song.placements().get(index);
                MusicSong.Clip clip = document().clip(placement.clip());
                double end = placement.beat() + placement.span(clip == null ? 0 : clip.length());
                int lane = 0;
                while (lane < ends.size() && ends.get(lane) > placement.beat() + 1e-9) {
                    lane++;
                }
                if (lane == ends.size()) {
                    ends.add(end);
                } else {
                    ends.set(lane, end);
                }
                lanes[index] = lane;
            }
            rowLanes[row] = Math.max(1, ends.size());
        }
    }

    private int rowHeight(int row) {
        return rowLanes[row] * ROW + (hasCurveLane(row) ? CURVE_LANE : 0);
    }

    private boolean hasCurveLane(int row) {
        List<MusicSong.Track> tracks = document().song().tracks();
        return view.showsCurves() && row < tracks.size() && !curvesOf(tracks.get(row)).isEmpty();
    }

    private static List<MusicSong.Automation> curvesOf(MusicSong.Track track) {
        List<MusicSong.Automation> curves = new ArrayList<>();
        for (MusicSong.Automation automation : track.automation()) {
            if (isDrawable(automation)) {
                curves.add(automation);
            }
        }
        for (MusicSong.Effect effect : track.effects()) {
            for (MusicSong.Automation automation : effect.automation()) {
                if (isDrawable(automation)) {
                    curves.add(automation);
                }
            }
        }
        return curves;
    }

    private static boolean isDrawable(MusicSong.Automation automation) {
        return automation.state().isEmpty() ? !automation.points().isEmpty()
                : Modulators.isModulator(automation.state()) && !Modulators.isFollower(automation.state());
    }

    private void drawCurves(UiCanvas canvas, MusicSong song) {
        if (!view.showsCurves()) {
            return;
        }
        for (int row = scrollRow; row < song.tracks().size(); row++) {
            if (!hasCurveLane(row)) {
                continue;
            }
            int bottom = yOf(row) + rowHeight(row) - 2;
            int top = bottom - CURVE_LANE + 3;
            if (top >= height()) {
                break;
            }
            canvas.fill(HEADER, top - 1, width(), bottom + 1, CURVE_BACKGROUND);
            List<MusicSong.Automation> curves = curvesOf(song.tracks().get(row));
            for (int c = 0; c < curves.size(); c++) {
                drawCurve(canvas, curves.get(c), top, bottom, CURVE_COLORS[c % CURVE_COLORS.length]);
            }
        }
    }

    private void drawCurve(UiCanvas canvas, MusicSong.Automation curve, int top, int bottom, int color) {
        double low = curve.low();
        double high = curve.high();
        if (curve.state().isEmpty()) {
            low = Double.MAX_VALUE;
            high = -Double.MAX_VALUE;
            for (MusicSong.Point point : curve.points()) {
                low = Math.min(low, point.value());
                high = Math.max(high, point.value());
            }
        }
        double range = Math.abs(high - low) < 1e-9 ? 1 : high - low;
        for (int x = HEADER; x < width(); x += 2) {
            double value = curve.valueAt(beatAt(x), name -> 0);
            double amount = Math.abs(high - low) < 1e-9 ? 0.5 : (value - low) / range;
            int y = bottom - (int) Math.round(amount * (bottom - top));
            canvas.fill(x, y, x + 2, y + 1, color);
        }
    }

    private int yOf(int row) {
        layoutLanes();
        int y = TOP;
        for (int i = scrollRow; i < row && i < rowLanes.length; i++) {
            y += rowHeight(i);
        }
        for (int i = row; i < scrollRow && i < rowLanes.length; i++) {
            y -= rowHeight(i);
        }
        return y;
    }

    private int rowAt(double y) {
        layoutLanes();
        if (y < TOP) {
            return scrollRow - 1;
        }
        int top = TOP;
        for (int row = scrollRow; row < rowLanes.length; row++) {
            top += rowHeight(row);
            if (y < top) {
                return row;
            }
        }
        return rowLanes.length;
    }

    private int beatsPerBar() {
        return Math.max(1, document().song().beatsPerBar());
    }

    private double snapBar(double beat, boolean fine) {
        double step = fine ? 1 : beatsPerBar();
        return Math.max(0, Math.round(beat / step) * step);
    }

    private boolean fine() {
        return root() != null && Keys.shift(root().modifiers());
    }

    private boolean control() {
        return root() != null && Keys.control(root().modifiers());
    }

    private int placementAt(double x, double y) {
        MusicSong song = document().song();
        int row = rowAt(y);
        if (row < 0 || row >= song.tracks().size()) {
            return -1;
        }
        int lane = (int) Math.floor((y - yOf(row)) / ROW);
        String track = song.tracks().get(row).id();
        double beat = beatAt(x);
        for (int i = song.placements().size() - 1; i >= 0; i--) {
            MusicSong.Placement placement = song.placements().get(i);
            MusicSong.Clip clip = document().clip(placement.clip());
            if (clip != null && lanes[i] == lane && placement.track().equals(track) && beat >= placement.beat() && beat < placement.beat() + placement.span(clip.length())) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected boolean pointerDown(double x, double y, int button) {
        if (button == Keys.LEFT_BUTTON && x >= HEADER && y >= TOP) {
            int curveRow = rowAt(y);
            if (curveRow >= 0 && hasCurveLane(curveRow) && y >= yOf(curveRow) + rowHeight(curveRow) - CURVE_LANE) {
                view.openTrackKeyframes(document().song().tracks().get(curveRow).id());
                return true;
            }
        }
        if (document() == null) {
            return false;
        }
        view.activate(this);
        if (button == Keys.MIDDLE_BUTTON) {
            mode = Mode.PAN;
            return true;
        }
        if (button == Keys.RIGHT_BUTTON) {
            openMenu(x, y);
            return true;
        }
        if (y < TOP) {
            if (button == Keys.LEFT_BUTTON && x >= HEADER) {
                mode = Mode.SEEK;
                view.scrub(snapBar(beatAt(x), true));
            }
            return true;
        }
        int row = rowAt(y);
        MusicSong song = document().song();
        if (x < HEADER) {
            if (row == song.tracks().size() && y < yOf(row) + ROW && button == Keys.LEFT_BUTTON) {
                view.addTrack();
                return true;
            }
            if (row >= 0 && row < song.tracks().size() && button == Keys.LEFT_BUTTON) {
                MusicSong.Track track = song.tracks().get(row);
                if (x >= HEADER - MUTE_SIZE - 3) {
                    view.toggleMute(track.id());
                } else if (x >= HEADER - 2 * MUTE_SIZE - 5) {
                    view.toggleSolo(track.id());
                }
                view.selectTrack(track.id());
            }
            return true;
        }
        if (row < 0 || row >= song.tracks().size()) {
            return true;
        }
        int hit = placementAt(x, y);
        if (button != Keys.LEFT_BUTTON) {
            return false;
        }
        String trackId = song.tracks().get(row).id();
        document().beginGesture();
        if (hit >= 0) {
            startDrag(hit, x);
        } else if (control() && view.selectedClip() != null) {
            int placed = document().place(trackId, view.selectedClip(), snapBar(beatAt(x), fine()));
            view.select(placed);
            dragIndex = placed;
            grabOffset = 0;
            mode = Mode.MOVE;
        } else if (song.tracks().get(row).sound().isEmpty() && song.tracks().get(row).pads().isEmpty()) {
            document().endGesture();
            view.chooseAudio(trackId, snapBar(beatAt(x), fine()));
        } else {
            newStart = Math.floor(Math.max(0, beatAt(x)) / beatsPerBar()) * beatsPerBar();
            String clip = document().addClip(beatsPerBar());
            dragIndex = document().place(trackId, clip, newStart);
            view.select(dragIndex);
            mode = Mode.NEW_CLIP;
        }
        return true;
    }

    private void openMenu(double x, double y) {
        List<ContextEntry> entries = new ArrayList<>();
        MusicSong song = document().song();
        int row = rowAt(y);
        double beat = snapBar(beatAt(x), false);
        menuBeat = snapBar(beatAt(x), true);
        if (y < TOP) {
            if (x >= HEADER) {
                double exact = snapBar(beatAt(x), true);
                entries.add(ContextEntry.of("Play from here", () -> view.playFrom(exact)));
                entries.add(ContextEntry.of("Add part here", () -> view.addSectionAt(exact)));
            }
        } else if (row < 0 || row >= song.tracks().size()) {
            entries.add(ContextEntry.of("Add track", view::addTrack));
            entries.add(ContextEntry.of("Add audio track", view::addAudioTrack));
        } else if (x < HEADER) {
            trackEntries(entries, song.tracks().get(row));
        } else {
            int hit = placementAt(x, y);
            if (hit >= 0) {
                view.select(hit);
                clipEntries(entries, hit);
            } else {
                emptyEntries(entries, song.tracks().get(row).id(), beat);
            }
        }
        if (!entries.isEmpty()) {
            UiPoint at = toRoot(x, y);
            root().openPopup(new ContextMenu(entries), at.x(), at.y());
        }
    }

    private void trackEntries(List<ContextEntry> entries, MusicSong.Track track) {
        view.selectTrack(track.id());
        entries.add(ContextEntry.of(view.isSoloed(track.id()) ? "Unsolo" : "Solo", () -> view.toggleSolo(track.id())));
        entries.add(ContextEntry.of(track.muted() ? "Unmute" : "Mute", () -> view.toggleMute(track.id())));
        entries.add(ContextEntry.of("Add track", view::addTrack));
        entries.add(ContextEntry.of("Add audio track", view::addAudioTrack));
        entries.add(ContextEntry.of("Move up", () -> document().moveTrack(track.id(), -1)));
        entries.add(ContextEntry.of("Move down", () -> document().moveTrack(track.id(), 1)));
        entries.add(ContextEntry.SEPARATOR);
        entries.add(ContextEntry.of("Remove track", () -> view.removeTrack(track.id())));
    }

    private void clipEntries(List<ContextEntry> entries, int index) {
        MusicSong.Placement placement = document().song().placements().get(index);
        MusicSong.Clip clip = document().clip(placement.clip());
        double span = placement.span(clip.length());
        double end = placement.beat() + span;
        entries.add(ContextEntry.of("Play from here", () -> view.playFrom(placement.beat())));
        entries.add(ContextEntry.of("Copy", () -> copied = placement));
        entries.add(ContextEntry.of("Place again after this", () -> view.select(document().place(placement.track(), placement.clip(), end))));
        entries.add(ContextEntry.of("Repeat once more", () -> document().setPlacement(index, placement.withSpan(span + clip.length()))));
        if (Math.abs(span - clip.length()) > 1e-6) {
            entries.add(ContextEntry.of("Fit to one loop", () -> document().setPlacement(index, placement.withSpan(clip.length()))));
        }
        double cut = menuBeat;
        if (cut > placement.beat() && cut < end) {
            entries.add(ContextEntry.of("Split here", () -> view.select(document().splitPlacement(index, cut))));
        }
        double head = view.playheadBeat();
        if (head > placement.beat() && head < end && Math.abs(head - cut) > 1e-6) {
            entries.add(ContextEntry.of("Split at playhead", () -> view.select(document().splitPlacement(index, head))));
        }
        entries.add(ContextEntry.of("Make separate copy", () -> view.makeSeparate(index)));
        entries.add(ContextEntry.SEPARATOR);
        entries.add(ContextEntry.of("Remove from timeline", () -> view.removePlacement(index)));
        entries.add(ContextEntry.of("Delete clip everywhere", () -> view.deleteClip(placement.clip())));
    }

    private void emptyEntries(List<ContextEntry> entries, String track, double beat) {
        entries.add(ContextEntry.of("New clip here", () -> {
            String clip = document().addClip(beatsPerBar());
            view.select(document().place(track, clip, beat));
        }));
        entries.add(ContextEntry.of("Add audio here...", () -> view.chooseAudio(track, beat)));
        if (copied != null && document().clip(copied.clip()) != null) {
            entries.add(ContextEntry.of("Paste here", () -> pasteCopied(copied, track, beat)));
        }
        String selected = view.selectedClip();
        if (selected != null && document().clip(selected) != null) {
            entries.add(ContextEntry.of("Place " + document().clip(selected).name() + " here", () -> view.select(document().place(track, selected, beat))));
        }
        entries.add(ContextEntry.SEPARATOR);
        entries.add(ContextEntry.of("Play from here", () -> view.playFrom(beat)));
        entries.add(ContextEntry.of("Add part here", () -> view.addSectionAt(beat)));
    }

    void clearClipboard() {
        copied = null;
    }

    private void pasteCopied(MusicSong.Placement source, String track, double beat) {
        if (document().clip(source.clip()) == null) {
            return;
        }
        document().beginGesture();
        int index = document().place(track, source.clip(), beat);
        document().setPlacement(index, source.at(track, beat));
        document().endGesture();
        view.select(index);
    }

    private double endOf(MusicSong.Placement placement) {
        MusicSong.Clip clip = document().clip(placement.clip());
        return placement.beat() + placement.span(clip == null ? 0 : clip.length());
    }

    private MusicSong.Placement selected() {
        int index = view.selectedPlacement();
        return index < 0 || index >= document().song().placements().size() ? null : document().song().placements().get(index);
    }

    private void startDrag(int hit, double x) {
        MusicSong.Placement placement = document().song().placements().get(hit);
        MusicSong.Clip clip = document().clip(placement.clip());
        int right = xOf(placement.beat() + placement.span(clip.length()));
        if (x <= xOf(placement.beat()) + LEFT_EDGE && right - xOf(placement.beat()) > 2 * EDGE) {
            dragIndex = hit;
            mode = Mode.TRIM;
            view.select(hit);
            return;
        }
        if (x >= right - EDGE) {
            linkedEdge = placement.offset() == 0 && Math.abs(placement.span(clip.length()) - clip.length()) < 1e-6;
            dragIndex = hit;
            mode = Mode.REPEAT;
            view.select(hit);
            return;
        }
        dragIndex = hit;
        if (control()) {
            dragIndex = document().place(placement.track(), placement.clip(), placement.beat());
            document().setPlacement(dragIndex, placement);
        }
        grabOffset = beatAt(x) - placement.beat();
        mode = Mode.MOVE;
        view.select(dragIndex);
    }

    @Override
    protected void pointerDrag(double x, double y, double dx, double dy, int button) {
        switch (mode) {
            case PAN -> {
                scrollBeat = Math.max(0, scrollBeat - dx / zoom);
            }
            case SEEK -> view.scrub(snapBar(beatAt(x), true));
            case MOVE -> dragMove(x, y);
            case REPEAT -> dragRepeat(x);
            case TRIM -> document().trimPlacement(dragIndex, snapBar(beatAt(x), fine()));
            case NEW_CLIP -> dragNewClip(x);
            default -> {
            }
        }
    }

    private void dragMove(double x, double y) {
        MusicSong song = document().song();
        MusicSong.Placement placement = song.placements().get(dragIndex);
        int row = Math.max(0, Math.min(song.tracks().size() - 1, rowAt(y)));
        double beat = snapBar(beatAt(x) - grabOffset, fine());
        document().setPlacement(dragIndex, placement.at(song.tracks().get(row).id(), beat));
    }

    private void dragRepeat(double x) {
        MusicSong.Placement placement = document().song().placements().get(dragIndex);
        double step = fine() ? 1 : beatsPerBar();
        double span = Math.max(step, Math.round((beatAt(x) - placement.beat()) / step) * step);
        document().resizePlacement(dragIndex, span, linkedEdge);
    }

    private void dragNewClip(double x) {
        MusicSong.Placement placement = document().song().placements().get(dragIndex);
        MusicSong.Clip clip = document().clip(placement.clip());
        int bars = Math.max(1, (int) Math.ceil((beatAt(x) - newStart) / beatsPerBar()));
        double length = bars * (double) beatsPerBar();
        if (length != clip.length()) {
            document().setClip("", clip.withLength(length));
        }
    }

    @Override
    protected void pointerUp(double x, double y, int button) {
        if (mode == Mode.SEEK) {
            view.endScrub();
        }
        if (mode == Mode.MOVE || mode == Mode.REPEAT || mode == Mode.NEW_CLIP || mode == Mode.TRIM) {
            document().endGesture();
            view.placementsChanged();
        }
        mode = Mode.NONE;
    }

    @Override
    protected boolean key(int key, int modifiers) {
        return editKey(key, modifiers);
    }

    @Override
    public boolean editKey(int key, int modifiers) {
        MusicSong.Placement placement = selected();
        if (Keys.control(modifiers)) {
            if (key == Keys.V && copied != null) {
                String track = view.selectedTrack() != null ? view.selectedTrack() : copied.track();
                double beat = snapBar(view.playheadBeat(), true);
                pasteCopied(copied, track, beat);
                if (!view.isSounding()) {
                    view.scrub(endOf(document().song().placements().get(view.selectedPlacement())));
                    view.endScrub();
                }
                return true;
            }
            if (placement == null) {
                return false;
            }
            if (key == Keys.C) {
                copied = placement;
                return true;
            }
            if (key == Keys.X) {
                copied = placement;
                view.removePlacement(view.selectedPlacement());
                return true;
            }
            if (key == KEY_D) {
                pasteCopied(placement, placement.track(), endOf(placement));
                return true;
            }
            return false;
        }
        if (key == KEY_B && placement != null) {
            int second = document().splitPlacement(view.selectedPlacement(), view.playheadBeat());
            if (second >= 0) {
                view.select(second);
            }
            return true;
        }
        if ((key == Keys.DELETE || key == Keys.BACKSPACE) && placement != null) {
            view.removePlacement(view.selectedPlacement());
            return true;
        }
        if (placement != null && (key == Keys.LEFT || key == Keys.RIGHT)) {
            double step = Keys.shift(modifiers) ? 1 : beatsPerBar();
            double beat = Math.max(0, placement.beat() + (key == Keys.RIGHT ? step : -step));
            document().setPlacement(view.selectedPlacement(), placement.at(placement.track(), beat));
            return true;
        }
        if (placement != null && (key == Keys.UP || key == Keys.DOWN)) {
            List<MusicSong.Track> tracks = document().song().tracks();
            for (int i = 0; i < tracks.size(); i++) {
                int target = i + (key == Keys.DOWN ? 1 : -1);
                if (tracks.get(i).id().equals(placement.track()) && target >= 0 && target < tracks.size()) {
                    document().setPlacement(view.selectedPlacement(), placement.at(tracks.get(target).id(), placement.beat()));
                    view.selectTrack(tracks.get(target).id());
                    break;
                }
            }
            return true;
        }
        return false;
    }

    /** Scrolls so the playhead stays on screen. */
    void follow(double beat) {
        int x = xOf(beat);
        if (x < HEADER || x > width() - FOLLOW_MARGIN) {
            scrollBeat = Math.max(0, beat - beatsPerBar());
        }
    }

    /** Zooms so the whole song fits. */
    void fit() {
        double end = beatsPerBar();
        for (MusicSong.Placement placement : document().song().placements()) {
            end = Math.max(end, endOf(placement));
        }
        zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, (width() - HEADER - FOLLOW_MARGIN) / end));
        scrollBeat = 0;
    }

    @Override
    protected boolean scroll(double x, double y, double amountX, double amountY) {
        if (document() == null) {
            return false;
        }
        if (x < HEADER) {
            int rows = document().song().tracks().size();
            scrollRow = Math.max(0, Math.min(Math.max(0, rows - 1), scrollRow - (int) Math.signum(amountY)));
            return true;
        }
        boolean shift = fine();
        double sideways = shift ? amountX + amountY : amountX;
        if (sideways != 0) {
            scrollBeat = Math.max(0, scrollBeat - sideways * SCROLL_PIXELS / zoom);
        }
        if (!shift && amountY != 0) {
            double anchor = beatAt(x);
            zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * Math.pow(ZOOM_STEP, amountY)));
            scrollBeat = Math.max(0, anchor - (x - HEADER) / zoom);
        }
        return true;
    }

    @Override
    protected void draw(UiCanvas canvas, float partialTick) {
        canvas.fill(0, 0, width(), height(), color("editor_canvas"));
        if (document() == null) {
            return;
        }
        canvas.pushClip(0, 0, width(), height());
        view.updateFlashes();
        MusicSong song = document().song();
        int beats = beatsPerBar();
        drawRows(canvas, song);
        drawGrid(canvas, beats);
        canvas.pushClip(HEADER, TOP, Math.max(0, width() - HEADER), Math.max(0, height() - TOP));
        for (int i = 0; i < song.placements().size(); i++) {
            drawPlacement(canvas, song, i);
        }
        drawCurves(canvas, song);
        canvas.popClip();
        drawRuler(canvas, song, beats);
        drawHeaders(canvas, song);
        double playing = view.playheadBeat();
        if (playing >= 0) {
            int head = xOf(playing);
            if (head >= HEADER) {
                canvas.fill(head, SECTION_STRIP, head + 1, height(), color("editor_playhead"));
            }
        }
        canvas.popClip();
    }

    private void drawRows(UiCanvas canvas, MusicSong song) {
        for (int row = scrollRow; row < song.tracks().size(); row++) {
            int y = yOf(row);
            if (y >= height()) {
                break;
            }
            int bottom = y + rowHeight(row);
            if (row % 2 == 1) {
                canvas.fill(HEADER, y, width(), bottom, ROW_ALT);
            }
            canvas.fill(HEADER, bottom - 1, width(), bottom, color("editor_line"));
        }
    }

    private void drawGrid(UiCanvas canvas, int beats) {
        int first = (int) Math.floor(scrollBeat);
        int last = (int) Math.ceil(beatAt(width()));
        boolean showBeats = zoom >= 6;
        for (int beat = first; beat <= last; beat++) {
            boolean bar = beat % beats == 0;
            if (!bar && !showBeats) {
                continue;
            }
            int x = xOf(beat);
            if (x >= HEADER) {
                canvas.fill(x, TOP, x + 1, height(), bar ? BAR_LINE : color("editor_line"));
            }
        }
    }

    private void drawPlacement(UiCanvas canvas, MusicSong song, int index) {
        MusicSong.Placement placement = song.placements().get(index);
        MusicSong.Clip clip = document().clip(placement.clip());
        int row = trackRow(song, placement.track());
        if (clip == null || row < scrollRow) {
            return;
        }
        int y = yOf(row) + lanes[index] * ROW + 1;
        int x0 = xOf(placement.beat());
        double span = placement.span(clip.length());
        int x1 = xOf(placement.beat() + span);
        if (x1 < HEADER || x0 > width() || y >= height()) {
            return;
        }
        int color = TRACK_COLORS[row % TRACK_COLORS.length];
        boolean muted = view.isSilenced(song.tracks().get(row)) || !view.conditionMet(placement);
        int body = muted ? mix(color, color("editor_canvas"), 0.75f) : mix(color, color("editor_canvas"), 0.55f);
        canvas.fill(x0, y, x1, y + ROW - 2, body);
        canvas.fill(x0, y, x1, y + 1, muted ? body : color);
        int detail = muted ? mix(color, color("editor_canvas"), 0.4f) : color;
        if (clip.isAudio()) {
            drawWaveform(canvas, song, placement, clip, x0, x1, y, detail);
        } else {
            drawMiniNotes(canvas, index, placement, clip, y, detail);
        }
        for (int repeat = (int) Math.floor(placement.offset() / clip.length() + 1e-6) + 1; placement.origin() + repeat * clip.length() < placement.beat() + span - 1e-6; repeat++) {
            int divider = xOf(placement.origin() + repeat * clip.length());
            canvas.fill(divider, y, divider + 1, y + ROW - 2, mix(color, color("editor_canvas"), 0.25f));
        }
        int labelX = Math.max(x0, HEADER) + 2;
        canvas.text(clip.name(), labelX, y + 2, color("editor_text"), false, SMALL);
        String condition = view.conditionText(placement);
        if (!condition.isEmpty()) {
            canvas.text(condition, labelX + Math.round(canvas.font().width(clip.name()) * SMALL) + 6, y + 2, color("editor_playhead"), false, SMALL);
        }
        if (index == view.selectedPlacement()) {
            canvas.outline(x0, y, x1 - x0, ROW - 2, color("editor_text"));
        }
    }

    private void drawWaveform(UiCanvas canvas, MusicSong song, MusicSong.Placement placement, MusicSong.Clip clip, int x0, int x1, int y, int color) {
        float[] peaks = AudioPeaks.of(clip.audio());
        if (peaks == null) {
            canvas.text("Recording " + clip.audio() + " isn't loaded", Math.max(x0, HEADER) + 2, y + 11, color("editor_label"), false, SMALL);
            return;
        }
        double samplesPerBeat = 60.0 / song.bpm() * SoundFormat.SAMPLE_RATE;
        double start = placement.beat();
        double end = start + placement.span(clip.length());
        int middle = y + 10 + (ROW - 13) / 2;
        int reach = (ROW - 13) / 2;
        int left = Math.max(x0, HEADER);
        int right = Math.min(x1, width());
        for (int x = left; x < right; x++) {
            double from = Math.max(start, beatAt(x));
            double to = Math.min(end, beatAt(x + 1));
            if (to <= from) {
                continue;
            }
            int pass = (int) Math.floor((from - placement.origin()) / clip.length() + 1e-9);
            double passStart = placement.origin() + pass * clip.length();
            long first = Math.round((from - passStart) * samplesPerBeat);
            long last = Math.round((to - passStart) * samplesPerBeat);
            float level = AudioPeaks.peak(peaks, first, Math.max(first + 1, last)) * (float) (placement.volume() * fadeAt(placement, start, end, from));
            int height = Math.min(reach, Math.round(level * reach));
            canvas.fill(x, middle - height, x + 1, middle + height + 1, color);
        }
    }

    private static double fadeAt(MusicSong.Placement placement, double start, double end, double beat) {
        double level = 1;
        if (placement.fadeIn() > 0) {
            level *= Math.min(1, Math.max(0, (beat - start) / placement.fadeIn()));
        }
        if (placement.fadeOut() > 0) {
            level *= Math.min(1, Math.max(0, (end - beat) / placement.fadeOut()));
        }
        return level;
    }

    private void drawMiniNotes(UiCanvas canvas, int index, MusicSong.Placement placement, MusicSong.Clip clip, int y, int color) {
        double limit = placement.beat() + placement.span(clip.length());
        double origin = placement.origin();
        int firstPass = Math.max((int) Math.floor(placement.offset() / clip.length() + 1e-6), (int) Math.floor((scrollBeat - origin) / clip.length()));
        int low = Integer.MAX_VALUE;
        int high = Integer.MIN_VALUE;
        for (int pass = firstPass; origin + pass * clip.length() < limit - 1e-6 && xOf(origin + pass * clip.length()) <= width(); pass++) {
            for (MusicSong.Note note : view.passNotes(index, pass)) {
                low = Math.min(low, note.pitch());
                high = Math.max(high, note.pitch());
            }
        }
        if (low > high) {
            return;
        }
        int area = ROW - 13;
        int range = Math.max(1, high - low);
        for (int pass = firstPass; origin + pass * clip.length() < limit - 1e-6; pass++) {
            double offset = origin + pass * clip.length();
            if (xOf(offset) > width()) {
                return;
            }
            for (MusicSong.Note note : view.passNotes(index, pass)) {
                double at = offset + note.beat();
                if (note.beat() >= clip.length() || at < placement.beat() - 1e-6 || at >= limit) {
                    continue;
                }
                int x0 = xOf(at);
                int x1 = Math.max(x0 + 1, xOf(Math.min(limit, offset + Math.min(clip.length(), note.beat() + note.length()))));
                int noteY = y + 10 + (high - note.pitch()) * area / range;
                canvas.fill(x0, noteY, x1, noteY + 1, color);
            }
        }
    }

    private void drawRuler(UiCanvas canvas, MusicSong song, int beats) {
        canvas.fill(0, 0, width(), TOP, HEADER_COLOR);
        canvas.fill(0, TOP - 1, width(), TOP, color("editor_line"));
        canvas.pushClip(HEADER, 0, Math.max(0, width() - HEADER), TOP);
        for (MusicSong.Section section : song.sections()) {
            int x0 = xOf(section.bar() * (double) beats);
            int x1 = xOf((section.bar() + section.bars()) * (double) beats);
            canvas.fill(x0, 1, x1 - 1, SECTION_STRIP, SECTION);
            canvas.text(section.name(), x0 + 2, 2, color("editor_text"), false, SMALL);
        }
        int firstBar = (int) Math.floor(scrollBeat / beats);
        int lastBar = (int) Math.ceil(beatAt(width()) / beats);
        int every = zoom * beats >= 22 ? 1 : zoom * beats >= 11 ? 2 : 4;
        for (int bar = firstBar; bar <= lastBar; bar++) {
            if (bar % every == 0) {
                int x = xOf(bar * (double) beats);
                canvas.fill(x, SECTION_STRIP, x + 1, TOP, color("editor_label"));
                canvas.text(String.valueOf(bar + 1), x + 2, SECTION_STRIP + 3, color("editor_label"), false, SMALL);
            }
        }
        canvas.popClip();
    }

    private void drawHeaders(UiCanvas canvas, MusicSong song) {
        canvas.fill(0, TOP, HEADER, height(), HEADER_COLOR);
        canvas.fill(HEADER - 1, 0, HEADER, height(), color("editor_line"));
        canvas.text("Tracks", 4, 7, color("editor_label"), false, SMALL);
        canvas.pushClip(0, TOP, HEADER, Math.max(0, height() - TOP));
        for (int row = scrollRow; row < song.tracks().size(); row++) {
            int y = yOf(row);
            if (y >= height()) {
                break;
            }
            MusicSong.Track track = song.tracks().get(row);
            if (track.id().equals(view.selectedTrack())) {
                canvas.fill(0, y, HEADER - 1, y + ROW, HEADER_SELECTED);
            }
            float flash = view.flash(track.id());
            int stripe = TRACK_COLORS[row % TRACK_COLORS.length];
            canvas.fill(0, y, 3 + Math.round(flash * 2), y + rowHeight(row) - 1, flash > 0 ? mix(stripe, 0xFFFFFFFF, flash * 0.85f) : stripe);
            canvas.fill(0, y + rowHeight(row) - 1, HEADER - 1, y + ROW, color("editor_line"));
            canvas.text(fit(canvas, track.name(), HEADER - 2 * MUTE_SIZE - 16), 7, y + 4, track.muted() ? color("editor_label") : color("editor_text"), false);
            String sound = track.sound().substring(track.sound().indexOf(':') + 1);
            canvas.text(fit(canvas, sound, (int) ((HEADER - 2 * MUTE_SIZE - 16) / SMALL)), 7, y + 15, color("editor_label"), false, SMALL);
            int muteX = HEADER - MUTE_SIZE - 3;
            int muteY = y + (ROW - MUTE_SIZE) / 2;
            canvas.fill(muteX, muteY, muteX + MUTE_SIZE, muteY + MUTE_SIZE, track.muted() ? color("editor_warning") : color("editor_line"));
            canvas.text("M", muteX + 3, muteY + 2, track.muted() ? color("editor_canvas") : color("editor_label"), false);
            int soloX = muteX - MUTE_SIZE - 2;
            boolean solo = view.isSoloed(track.id());
            canvas.fill(soloX, muteY, soloX + MUTE_SIZE, muteY + MUTE_SIZE, solo ? color("editor_playhead") : color("editor_line"));
            canvas.text("S", soloX + 3, muteY + 2, solo ? color("editor_canvas") : color("editor_label"), false);
        }
        int addY = yOf(song.tracks().size());
        if (addY < height()) {
            canvas.fill(0, addY, HEADER - 1, addY + ROW - 1, HEADER_SELECTED);
            canvas.centeredText("+ Add track", (HEADER - 1) / 2, addY + 9, color("editor_text"), false);
        }
        canvas.popClip();
    }

    private static String fit(UiCanvas canvas, String text, int width) {
        if (canvas.font().width(text) <= width) {
            return text;
        }
        String shortened = text;
        while (!shortened.isEmpty() && canvas.font().width(shortened + "..") > width) {
            shortened = shortened.substring(0, shortened.length() - 1);
        }
        return shortened + "..";
    }

    private static int trackRow(MusicSong song, String id) {
        for (int i = 0; i < song.tracks().size(); i++) {
            if (song.tracks().get(i).id().equals(id)) {
                return i;
            }
        }
        return -1;
    }

    static int mix(int color, int other, float amount) {
        int r = Math.round(((color >> 16) & 0xFF) * (1 - amount) + ((other >> 16) & 0xFF) * amount);
        int g = Math.round(((color >> 8) & 0xFF) * (1 - amount) + ((other >> 8) & 0xFF) * amount);
        int b = Math.round((color & 0xFF) * (1 - amount) + (other & 0xFF) * amount);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }
}
