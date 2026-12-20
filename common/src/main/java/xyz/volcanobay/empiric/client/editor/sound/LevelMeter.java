package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.ui.UiCanvas;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.layout.Length;

/** A small bar showing how loud a track is right now. Green is safe, yellow is loud, and red is close to distorting. */
final class LevelMeter extends Widget {

    private static final int WIDTH = 34;
    private static final int HEIGHT = 7;
    private static final double FLOOR_DB = -48;
    private static final double LOUD_DB = -12;
    private static final double HOT_DB = -3;
    private static final int SAFE = 0xFF62C98B;
    private static final int LOUD = 0xFFE5C95B;
    private static final int HOT = 0xFFE5737F;

    private final MusicEditorView view;
    private final String track;
    private float level;

    LevelMeter(MusicEditorView view, String track) {
        this.view = view;
        this.track = track;
        width(Length.px(WIDTH));
        height(Length.px(HEIGHT));
        hint("How loud this track is. Red means it is close to distorting");
    }

    @Override
    protected void tick() {
        super.tick();
        level = view.environment().trackLevel(track);
    }

    private int xOf(double decibels) {
        return (int) Math.round(WIDTH * Math.max(0, Math.min(1, 1 - decibels / FLOOR_DB)));
    }

    @Override
    protected void draw(UiCanvas canvas, float partialTick) {
        canvas.fill(0, 0, WIDTH, HEIGHT, color("editor_canvas"));
        if (level <= 0) {
            return;
        }
        double decibels = 20 * Math.log10(level);
        int end = xOf(decibels);
        int loud = xOf(LOUD_DB);
        int hot = xOf(HOT_DB);
        canvas.fill(0, 0, Math.min(end, loud), HEIGHT, SAFE);
        if (end > loud) {
            canvas.fill(loud, 0, Math.min(end, hot), HEIGHT, LOUD);
        }
        if (end > hot) {
            canvas.fill(hot, 0, end, HEIGHT, HOT);
        }
    }
}
