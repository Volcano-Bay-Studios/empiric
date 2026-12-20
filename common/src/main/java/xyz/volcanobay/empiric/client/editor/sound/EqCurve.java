package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.data.value.DataObject;
import xyz.volcanobay.empiric.core.sound.fx.Effects;
import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.UiCanvas;
import xyz.volcanobay.empiric.core.ui.Widget;

/**
 * An EQ's frequency curve. Low notes are on the left and high notes on the right. Each dot is one band, where up is
 * louder and down is quieter. The track's live sound is drawn behind it.
 */
final class EqCurve extends Widget {

    private static final double MIN_HZ = 20;
    private static final double MAX_HZ = 20000;
    private static final double FLOOR_DB = -72;
    private static final int POINTS = 96;
    private static final int GRAB = 9;
    private static final int GRID = 0xFF262A33;
    private static final int ZERO = 0xFF3C4250;
    private static final int LIVE = 0xFF2F4A5C;
    private static final double[] MARKS = {100, 1000, 10000};

    private final EffectChainEditor editor;
    private final int index;
    private final double[] frequencies = new double[POINTS];
    private final double[] response = new double[POINTS];
    private final double[] live = new double[POINTS];
    private final double[] measured = new double[POINTS];
    private int dragging = -1;
    private int ticks;

    EqCurve(EffectChainEditor editor, int index) {
        this.editor = editor;
        this.index = index;
        for (int i = 0; i < POINTS; i++) {
            frequencies[i] = MIN_HZ * Math.pow(MAX_HZ / MIN_HZ, i / (POINTS - 1.0));
            live[i] = FLOOR_DB;
        }
    }

    @Override
    protected boolean interactive() {
        return true;
    }

    private double xOf(double frequency) {
        return width() * Math.log(frequency / MIN_HZ) / Math.log(MAX_HZ / MIN_HZ);
    }

    private double frequencyAt(double x) {
        double amount = Math.max(0, Math.min(1, x / Math.max(1, width())));
        return MIN_HZ * Math.pow(MAX_HZ / MIN_HZ, amount);
    }

    private double yOf(double decibels) {
        return height() * (0.5 - decibels / (2 * Effects.EQ_RANGE));
    }

    private double gainAt(double y) {
        double amount = (0.5 - y / Math.max(1, height())) * 2 * Effects.EQ_RANGE;
        return Math.max(-Effects.EQ_RANGE, Math.min(Effects.EQ_RANGE, amount));
    }

    private double bandFrequency(DataObject params, int band) {
        Effects.Param param = Effects.type("empiric:eq").params().get((band - 1) * 3);
        return params.getDouble("f" + band, param.fallback());
    }

    private int bandAt(double x, double y) {
        DataObject params = editor.params(index);
        int best = -1;
        double bestDistance = GRAB * GRAB;
        for (int band = 1; band <= Effects.EQ_BANDS; band++) {
            double dx = xOf(bandFrequency(params, band)) - x;
            double dy = yOf(params.getDouble("g" + band, 0)) - y;
            double distance = dx * dx + dy * dy;
            if (distance <= bestDistance) {
                bestDistance = distance;
                best = band;
            }
        }
        return best;
    }

    @Override
    protected boolean pointerDown(double x, double y, int button) {
        int band = bandAt(x, y);
        if (band < 0) {
            return true;
        }
        if (button == Keys.RIGHT_BUTTON) {
            editor.setParams(index, new String[]{"g" + band}, new double[]{0});
        } else if (button == Keys.LEFT_BUTTON) {
            dragging = band;
        }
        return true;
    }

    @Override
    protected void pointerDrag(double x, double y, double dx, double dy, int button) {
        if (dragging > 0) {
            editor.setParams(index, new String[]{"f" + dragging, "g" + dragging}, new double[]{frequencyAt(x), gainAt(y)});
        }
    }

    @Override
    protected void pointerUp(double x, double y, int button) {
        if (dragging > 0) {
            editor.selectBand(dragging);
        }
        dragging = -1;
    }

    @Override
    protected boolean scroll(double x, double y, double amountX, double amountY) {
        int band = bandAt(x, y);
        if (band < 0 || amountY == 0) {
            return false;
        }
        double width = editor.params(index).getDouble("q" + band, 0.9) * (amountY > 0 ? 1.15 : 1 / 1.15);
        editor.setParams(index, new String[]{"q" + band}, new double[]{Math.max(0.2, Math.min(10, width))});
        return true;
    }

    @Override
    protected void tick() {
        super.tick();
        ticks++;
        if (ticks % 2 != 0) {
            return;
        }
        boolean sounding = editor.spectrum(frequencies, measured);
        for (int i = 0; i < POINTS; i++) {
            double target = sounding ? measured[i] : FLOOR_DB;
            live[i] = target > live[i] ? target : live[i] + (target - live[i]) * 0.3;
        }
    }

    @Override
    protected void draw(UiCanvas canvas, float partialTick) {
        int w = width();
        int h = height();
        canvas.fill(0, 0, w, h, color("editor_canvas"));
        canvas.pushClip(0, 0, w, h);
        for (int i = 0; i < POINTS - 1; i++) {
            int x0 = (int) xOf(frequencies[i]);
            int x1 = Math.max(x0 + 1, (int) xOf(frequencies[i + 1]));
            double level = Math.max(0, 1 - live[i] / FLOOR_DB);
            canvas.fill(x0, (int) (h * (1 - level)), x1, h, LIVE);
        }
        for (double mark : MARKS) {
            int x = (int) xOf(mark);
            canvas.fill(x, 0, x + 1, h, GRID);
        }
        int zero = (int) yOf(0);
        canvas.fill(0, zero, w, zero + 1, ZERO);
        DataObject params = editor.params(index);
        Effects.eqCurve(params, frequencies, response);
        for (int i = 0; i < POINTS - 1; i++) {
            canvas.line((float) xOf(frequencies[i]), (float) yOf(response[i]), (float) xOf(frequencies[i + 1]), (float) yOf(response[i + 1]), 1.5f, color("editor_playhead"));
        }
        for (int band = 1; band <= Effects.EQ_BANDS; band++) {
            int x = (int) xOf(bandFrequency(params, band));
            int y = (int) yOf(params.getDouble("g" + band, 0));
            canvas.fill(x - 3, y - 3, x + 3, y + 3, band == dragging || band == editor.eqBand() ? color("editor_playhead") : color("editor_text"));
        }
        canvas.popClip();
    }
}
