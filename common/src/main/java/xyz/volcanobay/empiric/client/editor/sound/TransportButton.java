package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.ui.UiCanvas;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.Draw;

/**
 * A square button with a pixel-drawn icon, for media controls and opening folders.
 */
final class TransportButton extends Button {

    enum Icon {
        PLAY, PAUSE, STOP, RESTART, LOOP, FOLDER
    }

    private static final int SIZE = 18;
    private static final int HALF = 4;
    private static final int LENGTH = 8;

    private Icon icon;
    private boolean active;

    TransportButton(Icon icon, Runnable action) {
        super("", action);
        this.icon = icon;
    }

    void icon(Icon icon) {
        this.icon = icon;
    }

    void active(boolean active) {
        this.active = active;
    }

    @Override
    protected int contentWidth() {
        return SIZE;
    }

    @Override
    protected int contentHeight() {
        return SIZE;
    }

    @Override
    protected void draw(UiCanvas canvas, float partialTick) {
        String fill = isPressed() || active ? "accent" : isHovered() && isEnabled() ? "widget_hover" : "widget";
        Draw.box(canvas, theme(), fill, isFocused() ? "focus" : "widget_border", 0, 0, width(), height());
        int color = color(isEnabled() ? "text" : "text_dim");
        int x = width() / 2;
        int y = height() / 2;
        switch (icon) {
            case PLAY -> triangle(canvas, x + 4, y, -1, color);
            case PAUSE -> {
                canvas.fill(x - 4, y - HALF, x - 1, y + HALF + 1, color);
                canvas.fill(x + 1, y - HALF, x + 4, y + HALF + 1, color);
            }
            case STOP -> canvas.fill(x - HALF, y - HALF, x + HALF, y + HALF, color);
            case RESTART -> {
                canvas.fill(x - 6, y - HALF, x - 4, y + HALF + 1, color);
                triangle(canvas, x - 3, y, 1, color);
            }
            case FOLDER -> {
                canvas.fill(x - 6, y - 5, x - 1, y - 3, color);
                canvas.fill(x - 6, y - 3, x + 6, y - 2, color);
                canvas.fill(x - 6, y - 2, x - 5, y + 5, color);
                canvas.fill(x + 5, y - 2, x + 6, y + 5, color);
                canvas.fill(x - 6, y + 4, x + 6, y + 5, color);
                canvas.fill(x - 4, y, x + 6, y + 1, color);
            }
            case LOOP -> {
                canvas.fill(x - 6, y - 4, x + 2, y - 2, color);
                canvas.fill(x - 6, y - 4, x - 4, y + 1, color);
                canvas.fill(x - 2, y + 2, x + 6, y + 4, color);
                canvas.fill(x + 4, y - 1, x + 6, y + 4, color);
                for (int i = 0; i < 4; i++) {
                    canvas.fill(x + 2 + i, y - 6 + i, x + 3 + i, y - i, color);
                    canvas.fill(x - 3 - i, y + i, x - 2 - i, y + 6 - i, color);
                }
            }
        }
    }

    private static void triangle(UiCanvas canvas, int tip, int y, int direction, int color) {
        for (int i = 0; i < LENGTH; i++) {
            int reach = (i * HALF + LENGTH / 2) / (LENGTH - 1);
            int column = tip + direction * i;
            canvas.fill(column, y - reach, column + 1, y + reach + 1, color);
        }
    }
}
