package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.sound.SoundFormat;
import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.UiCanvas;
import xyz.volcanobay.empiric.core.ui.Widget;

import java.util.Arrays;
import java.util.Locale;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/**
 * A rendered sound as a waveform with a time scale, a moving playhead and a scrollbar. Clicking or dragging moves
 * the playhead. The wheel zooms around the pointer, and Shift with the wheel, a sideways trackpad swipe, the scrollbar
 * or a right drag move through the sound.
 */
public final class SoundWaveform extends Widget {

    private static final int BORDER = 0xFF3A3F4B;
    private static final int GRID = 0xFF23272F;
    private static final int CENTRE = 0xFF3A3F4B;
    private static final int WAVE = 0xFF4A7099;
    private static final int WAVE_CORE = 0xFF8FC1F0;
    private static final int BAR_TRACK = 0xFF1D2026;
    private static final int BAR_THUMB = 0xFF565B66;
    private static final int BAR_HEIGHT = 5;
    private static final int MIN_THUMB = 8;
    private static final int TAIL_CHECK = SoundFormat.SAMPLE_RATE / 10;
    private static final float LABEL_SCALE = 0.75f;
    private static final float AUDIBLE = 0.005f;
    private static final float MAX_DISPLAY_GAIN = 10;
    private static final double ZOOM_STEP = 1.25;
    private static final double SCROLL_COLUMNS = 40;
    private static final double MIN_VIEW = 48;
    private static final int MIN_FIT = SoundFormat.SAMPLE_RATE / 50;
    private static final double[] STEPS_MS = {0.1, 0.2, 0.5, 1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000};
    private static final int MAX_DIVISIONS = 8;

    private float[] samples = new float[0];
    private float peak;
    private int audibleEnd;
    private double viewStart;
    private double viewLength = 1;
    private boolean userView;
    private boolean following;
    private boolean draggingBar;
    private boolean panning;
    private boolean scrubbing;
    private boolean sounding;
    private int length;
    private long cursor;
    private LongConsumer onSeek = sample -> {
    };
    private LongSupplier head = () -> -1;

    @Override
    protected boolean interactive() {
        return true;
    }

    void samples(float[] samples) {
        this.samples = samples;
        length = samples.length;
        peak = 0;
        scan(0);
        cursor = Math.max(0, Math.min(cursor, length - 1));
        if (userView) {
            clampView();
        } else {
            double pagedTo = following ? viewStart : 0;
            fit();
            viewStart = pagedTo;
            clampView();
        }
    }

    /** Adds more of the sound to the end, keeping the view where it is. */
    void append(float[] more) {
        int from = length;
        if (from + more.length > samples.length) {
            samples = Arrays.copyOf(samples, Math.max(from + more.length, samples.length * 2));
        }
        System.arraycopy(more, 0, samples, from, more.length);
        length = from + more.length;
        scan(from);
    }

    private void scan(int from) {
        for (int i = from; i < length; i++) {
            peak = Math.max(peak, Math.abs(samples[i]));
        }
        int last = 0;
        float threshold = peak * AUDIBLE;
        for (int i = length - 1; i >= 0; i--) {
            if (Math.abs(samples[i]) > threshold) {
                last = i;
                break;
            }
        }
        sounding = length > 0 && last >= length - TAIL_CHECK;
        audibleEnd = sounding ? length : Math.min(length, Math.max(MIN_FIT, last + last / 6));
    }

    /** How many samples have been rendered. */
    int length() {
        return length;
    }

    /** Whether the sound is still audible at the end of what has been rendered, so there is more to show. */
    boolean sounding() {
        return sounding;
    }

    /** The sample just past the end of the view. */
    long viewEnd() {
        return (long) Math.ceil(viewStart + viewLength);
    }

    /** Where playback starts from when nothing is playing. */
    public long cursor() {
        return cursor;
    }

    /** Moves the resting playhead. */
    public void cursor(long sample) {
        cursor = Math.max(0, Math.min(sample, Math.max(0, length - 1)));
    }

    /** Sets what runs when the user finishes moving the playhead. */
    void onSeek(LongConsumer onSeek) {
        this.onSeek = onSeek;
    }

    /** The first sample of the part that looping repeats. */
    long loopStart() {
        return (long) viewStart;
    }

    /** The end of the part that looping repeats, which is what's in view, stopping where the sound goes silent. */
    long loopEnd() {
        long end = Math.min(viewEnd(), audibleEnd);
        return end > loopStart() ? end : viewEnd();
    }

    /** Clears the view and playhead for a new sound. */
    void reset() {
        cursor = 0;
        following = false;
        fit();
    }

    /** Sets where the playhead comes from, in samples, with a negative value hiding it. */
    void head(LongSupplier head) {
        this.head = head;
    }

    /** Sets whether the view pages along with the playhead. A manual zoom or scroll turns this off. */
    void follow(boolean follow) {
        following = follow;
    }

    /** Frames the audible part of the sound. */
    public void fit() {
        userView = false;
        viewStart = 0;
        viewLength = Math.max(1, audibleEnd);
    }

    /** The first sample in view. */
    public double viewStart() {
        return viewStart;
    }

    /** How many samples are in view. */
    public double viewLength() {
        return viewLength;
    }

    /**
     * Zooms around a column of the waveform.
     *
     * @param amount above 0 zooms in and below 0 zooms out
     */
    public void zoomAt(double column, double amount) {
        if (length == 0 || amount == 0) {
            return;
        }
        double fraction = column / columns();
        double anchor = viewStart + fraction * viewLength;
        double factor = StrictMath.pow(ZOOM_STEP, -amount);
        viewLength = Math.max(Math.min(MIN_VIEW, length), Math.min(length, viewLength * factor));
        viewStart = anchor - fraction * viewLength;
        userView = true;
        following = false;
        clampView();
    }

    /** Moves the view by a number of columns, where positive moves later in the sound. */
    public void panColumns(double columns) {
        viewStart += columns * viewLength / columns();
        userView = true;
        following = false;
        clampView();
    }

    private void clampView() {
        viewLength = Math.max(1, Math.min(Math.max(1, length), viewLength));
        viewStart = Math.max(0, Math.min(length - viewLength, viewStart));
    }

    private int columns() {
        return Math.max(1, width() - 2);
    }

    private int waveHeight() {
        return Math.max(1, height() - BAR_HEIGHT - 1);
    }

    /** Where the audible part of the sound ends, in samples. */
    int audibleEnd() {
        return audibleEnd;
    }

    float peak() {
        return peak;
    }

    @Override
    protected boolean scroll(double x, double y, double amountX, double amountY) {
        int modifiers = root() == null ? 0 : root().modifiers();
        if (Keys.shift(modifiers)) {
            panColumns(-(amountX + amountY) * SCROLL_COLUMNS);
        } else if (Keys.control(modifiers) || !isTrackpad(amountX, amountY)) {
            zoomAt(x - 1, amountY);
        } else if (Math.abs(amountX) >= Math.abs(amountY)) {
            panColumns(-amountX * SCROLL_COLUMNS);
        } else {
            zoomAt(x - 1, amountY);
        }
        return true;
    }

    private void moveCursor(double x) {
        cursor((long) (viewStart + Math.max(0, Math.min(1, (x - 1) / columns())) * viewLength));
    }

    @Override
    protected boolean pointerDown(double x, double y, int button) {
        if (button != Keys.LEFT_BUTTON) {
            panning = true;
            return true;
        }
        if (y < waveHeight()) {
            scrubbing = true;
            moveCursor(x);
            return true;
        }
        draggingBar = true;
        if (length > 0) {
            double thumb = viewLength / length * columns();
            double left = viewStart / length * columns();
            if (x - 1 < left || x - 1 > left + thumb) {
                viewStart = (x - 1) / columns() * length - viewLength / 2;
                userView = true;
                following = false;
                clampView();
            }
        }
        return true;
    }

    @Override
    protected void pointerDrag(double x, double y, double dx, double dy, int button) {
        if (scrubbing) {
            moveCursor(x);
        } else if (draggingBar) {
            panColumns(dx * length / viewLength);
        } else if (panning) {
            panColumns(-dx);
        }
    }

    @Override
    protected void pointerUp(double x, double y, int button) {
        if (scrubbing) {
            scrubbing = false;
            onSeek.accept(cursor);
        }
        draggingBar = false;
        panning = false;
    }

    @Override
    protected int contentWidth() {
        return 200;
    }

    @Override
    protected int contentHeight() {
        return 60;
    }

    @Override
    protected void draw(UiCanvas canvas, float partialTick) {
        int width = width();
        int height = height();
        int waveBottom = waveHeight();
        canvas.fill(0, 0, width, height, BORDER);
        canvas.fill(1, 1, width - 1, waveBottom, color("editor_canvas"));
        canvas.fill(1, waveBottom, width - 1, height - 1, BAR_TRACK);
        int middle = waveBottom / 2;
        if (length == 0 || width <= 2) {
            canvas.fill(1, middle, width - 1, middle + 1, CENTRE);
            return;
        }
        long played = head.getAsLong();
        int at = (int) Math.min(length - 1, scrubbing || played < 0 ? cursor : played);
        if (played >= 0 && !scrubbing && following && (at < viewStart || at >= viewStart + viewLength)) {
            viewStart = at;
            clampView();
        }
        drawScale(canvas, waveBottom);
        canvas.fill(1, middle, width - 1, middle + 1, CENTRE);
        drawWave(canvas, middle, Math.max(1, middle - 3));
        drawBar(canvas, waveBottom, height);
        if (at >= viewStart && at < viewStart + viewLength) {
            int x = 1 + (int) ((at - viewStart) / viewLength * columns());
            canvas.fill(x, 1, x + 1, waveBottom, color("editor_playhead"));
            canvas.fill(x - 2, 1, x + 3, 2, color("editor_playhead"));
            canvas.fill(x - 1, 2, x + 2, 3, color("editor_playhead"));
        }
        String level = String.format(Locale.ROOT, "peak %.2f", peak);
        int levelWidth = Math.round(font().width(level) * LABEL_SCALE);
        canvas.text(level, width - levelWidth - 4, 3, peak >= 0.99f ? color("editor_warning") : color("editor_label"), false, LABEL_SCALE);
    }

    private void drawWave(UiCanvas canvas, int middle, int reach) {
        int columns = columns();
        float gain = peak > 0 ? Math.min(MAX_DISPLAY_GAIN, 1 / peak) : 1;
        double perColumn = viewLength / columns;
        for (int column = 0; column < columns; column++) {
            double start = viewStart + column * perColumn;
            int from = Math.min(length - 1, (int) start);
            int to = Math.min(length, Math.max(from + 1, (int) Math.ceil(start + perColumn) + 1));
            float low = samples[from];
            float high = samples[from];
            double power = 0;
            for (int i = from; i < to; i++) {
                low = Math.min(low, samples[i]);
                high = Math.max(high, samples[i]);
                power += samples[i] * samples[i];
            }
            int top = middle - Math.round(Math.min(1, high * gain) * reach);
            int bottom = middle - Math.round(Math.max(-1, low * gain) * reach);
            boolean clipped = high >= 0.99f || low <= -0.99f;
            canvas.fill(column + 1, top, column + 2, Math.max(top + 1, bottom + 1), clipped ? color("editor_warning") : WAVE);
            int core = Math.round(Math.min(1, (float) StrictMath.sqrt(power / (to - from)) * gain) * reach);
            int coreTop = Math.max(top, middle - core);
            int coreBottom = Math.min(bottom, middle + core);
            if (!clipped && coreBottom > coreTop) {
                canvas.fill(column + 1, coreTop, column + 2, coreBottom + 1, WAVE_CORE);
            }
        }
    }

    private void drawBar(UiCanvas canvas, int top, int bottom) {
        int columns = columns();
        int thumb = Math.max(MIN_THUMB, (int) (viewLength / length * columns));
        double room = length - viewLength;
        int left = room <= 0 ? 0 : (int) (viewStart / room * (columns - thumb));
        canvas.fill(left + 1, top + 1, Math.min(columns, left + thumb) + 1, bottom - 2, draggingBar ? WAVE_CORE : BAR_THUMB);
    }

    private void drawScale(UiCanvas canvas, int bottom) {
        double toMs = 1000.0 / SoundFormat.SAMPLE_RATE;
        double startMs = viewStart * toMs;
        double lengthMs = viewLength * toMs;
        double step = STEPS_MS[STEPS_MS.length - 1];
        for (double candidate : STEPS_MS) {
            if (lengthMs / candidate <= MAX_DIVISIONS) {
                step = candidate;
                break;
            }
        }
        int labelY = bottom - Math.round(font().lineHeight() * LABEL_SCALE) - 1;
        for (long tick = (long) Math.ceil(startMs / step); tick * step < startMs + lengthMs; tick++) {
            double ms = tick * step;
            int x = 1 + (int) ((ms - startMs) / lengthMs * columns());
            canvas.fill(x, 1, x + 1, bottom, GRID);
            canvas.text(timeLabel(ms, step), x + 2, labelY, color("editor_label"), false, LABEL_SCALE);
        }
    }

    private static String timeLabel(double ms, double step) {
        if (step >= 100) {
            return String.format(Locale.ROOT, "%.1f s", ms / 1000);
        }
        return step < 1 ? String.format(Locale.ROOT, "%.1f ms", ms) : String.format(Locale.ROOT, "%.0f ms", ms);
    }
}
