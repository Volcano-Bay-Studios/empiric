package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.UiCanvas;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.layout.Length;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** The two tabs at the top of the editor, which switch between working on a song and working on a sound. */
final class WorkspaceTabs extends Widget {

    static final int TAB_WIDTH = 64;
    private static final int HEIGHT = 15;
    private static final int ACTIVE = 0xFF343A47;
    private static final int IDLE = 0xFF1C1F26;

    private final BooleanSupplier soundShown;
    private final Consumer<Boolean> change;

    WorkspaceTabs(BooleanSupplier soundShown, Consumer<Boolean> change) {
        this.soundShown = soundShown;
        this.change = change;
        width(Length.FILL);
        height(Length.px(HEIGHT));
    }

    @Override
    protected boolean interactive() {
        return true;
    }

    @Override
    protected boolean pointerDown(double x, double y, int button) {
        if (button != Keys.LEFT_BUTTON || x >= TAB_WIDTH * 2) {
            return false;
        }
        change.accept(x >= TAB_WIDTH);
        return true;
    }

    @Override
    protected void draw(UiCanvas canvas, float partialTick) {
        boolean sound = soundShown.getAsBoolean();
        drawTab(canvas, 0, "Song", !sound);
        drawTab(canvas, TAB_WIDTH, "Sound", sound);
    }

    private void drawTab(UiCanvas canvas, int x, String label, boolean active) {
        canvas.fill(x, 0, x + TAB_WIDTH - 1, HEIGHT, active ? ACTIVE : IDLE);
        if (active) {
            canvas.fill(x, HEIGHT - 2, x + TAB_WIDTH - 1, HEIGHT, color("editor_playhead"));
        }
        canvas.text(label, x + 8, 3, active ? color("editor_text") : color("editor_label"), false);
    }
}
