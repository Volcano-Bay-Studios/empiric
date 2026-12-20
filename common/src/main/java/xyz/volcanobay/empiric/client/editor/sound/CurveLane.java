package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.UiCanvas;
import xyz.volcanobay.empiric.core.ui.Widget;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Draws and edits a value over the whole song. Click to add a point, drag to move one, and right click to remove one.
 */
final class CurveLane extends Widget {

    private static final int PADDING = 5;
    private static final int GRAB = 6;

    private final MusicEditorView view;
    private final double min;
    private final double max;
    private final Supplier<List<MusicSong.Point>> source;
    private final Consumer<List<MusicSong.Point>> sink;
    private int grabbed = -1;

    CurveLane(MusicEditorView view, double min, double max, Supplier<List<MusicSong.Point>> source, Consumer<List<MusicSong.Point>> sink) {
        this.view = view;
        this.min = min;
        this.max = max;
        this.source = source;
        this.sink = sink;
    }

    @Override
    protected boolean interactive() {
        return true;
    }

    private double xOf(double beat) {
        return PADDING + beat / view.songBeats() * (width() - 2 * PADDING);
    }

    private double yOf(double value) {
        return height() - PADDING - (value - min) / (max - min) * (height() - 2 * PADDING);
    }

    private double beatAt(double x) {
        double beat = (x - PADDING) / Math.max(1, width() - 2 * PADDING) * view.songBeats();
        double step = view.snap();
        return Math.max(0, Math.min(view.songBeats(), Math.round(beat / step) * step));
    }

    private double valueAt(double y) {
        double amount = (height() - PADDING - y) / Math.max(1, height() - 2 * PADDING);
        return min + Math.max(0, Math.min(1, amount)) * (max - min);
    }

    private int pointNear(List<MusicSong.Point> points, double x, double y) {
        for (int i = 0; i < points.size(); i++) {
            MusicSong.Point point = points.get(i);
            if (Math.abs(xOf(point.beat()) - x) <= GRAB && Math.abs(yOf(point.value()) - y) <= GRAB) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected boolean pointerDown(double x, double y, int button) {
        if (view.document() == null) {
            return false;
        }
        List<MusicSong.Point> points = new ArrayList<>(source.get());
        int near = pointNear(points, x, y);
        if (button == Keys.RIGHT_BUTTON) {
            if (near >= 0) {
                points.remove(near);
                sink.accept(points);
            }
            return true;
        }
        if (button != Keys.LEFT_BUTTON) {
            return false;
        }
        view.document().beginGesture();
        if (near >= 0) {
            grabbed = near;
            return true;
        }
        MusicSong.Point added = new MusicSong.Point(beatAt(x), valueAt(y));
        int at = 0;
        while (at < points.size() && points.get(at).beat() <= added.beat()) {
            at++;
        }
        points.add(at, added);
        grabbed = at;
        sink.accept(points);
        return true;
    }

    @Override
    protected void pointerDrag(double x, double y, double dx, double dy, int button) {
        List<MusicSong.Point> points = new ArrayList<>(source.get());
        if (grabbed < 0 || grabbed >= points.size()) {
            return;
        }
        double low = grabbed > 0 ? points.get(grabbed - 1).beat() : 0;
        double high = grabbed < points.size() - 1 ? points.get(grabbed + 1).beat() : view.songBeats();
        points.set(grabbed, new MusicSong.Point(Math.max(low, Math.min(high, beatAt(x))), valueAt(y)));
        sink.accept(points);
    }

    @Override
    protected void pointerUp(double x, double y, int button) {
        if (grabbed >= 0 || button == Keys.LEFT_BUTTON) {
            view.document().endGesture();
        }
        grabbed = -1;
    }

    @Override
    protected void draw(UiCanvas canvas, float partialTick) {
        canvas.fill(0, 0, width(), height(), color("editor_canvas"));
        if (view.document() == null) {
            return;
        }
        canvas.pushClip(0, 0, width(), height());
        int beats = Math.max(1, view.document().song().beatsPerBar());
        for (int bar = 0; bar * beats <= view.songBeats(); bar++) {
            int x = (int) Math.round(xOf(bar * (double) beats));
            canvas.fill(x, 0, x + 1, height(), color("editor_line"));
        }
        List<MusicSong.Point> points = source.get();
        if (points.isEmpty()) {
            canvas.text("Click to add a point", PADDING + 2, PADDING, color("editor_label"), false);
        } else {
            for (int x = PADDING; x < width() - PADDING; x++) {
                double beat = (x - PADDING) / (double) Math.max(1, width() - 2 * PADDING) * view.songBeats();
                int y = (int) Math.round(yOf(MusicSong.Point.valueAt(points, beat)));
                canvas.fill(x, y, x + 1, y + 2, color("editor_highlight"));
            }
            for (MusicSong.Point point : points) {
                int x = (int) Math.round(xOf(point.beat()));
                int y = (int) Math.round(yOf(point.value()));
                canvas.fill(x - 2, y - 2, x + 3, y + 3, color("editor_text"));
            }
        }
        double head = view.playheadBeat();
        if (head >= 0) {
            int x = (int) Math.round(xOf(head));
            canvas.fill(x, 0, x + 1, height(), color("editor_playhead"));
        }
        canvas.popClip();
    }
}
