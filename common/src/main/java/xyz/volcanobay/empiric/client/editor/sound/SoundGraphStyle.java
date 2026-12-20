package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.ui.UiCanvas;
import xyz.volcanobay.empiric.core.ui.graph.GraphNodeStyle;
import xyz.volcanobay.empiric.core.ui.graph.NodeGraphView;
import xyz.volcanobay.empiric.core.ui.graph.NodeWidget;

import java.util.function.IntPredicate;

/**
 * The sound editor's graph look, a quiet dark canvas with node headers coloured by what the node does.
 */
final class SoundGraphStyle implements GraphNodeStyle {

    private static final int CANVAS = 0xFF14161B;
    private static final int MINOR_LINE = 0xFF1A1D23;
    private static final int MAJOR_LINE = 0xFF23272F;
    private static final int BODY = 0xFF23262E;
    private static final int BORDER = 0xFF3A3F4B;
    private static final int SELECTED = 0xFFE8EDF5;
    private static final int MAJOR_EVERY = 5;

    private final IntPredicate off;

    SoundGraphStyle() {
        this(node -> false);
    }

    /** @param off whether a node is bypassed, which greys its header */
    SoundGraphStyle(IntPredicate off) {
        this.off = off;
    }

    private static int headerColor(String category) {
        return switch (category) {
            case "Graph" -> 0xFF3B6FB5;
            case "Oscillators" -> 0xFF8A5FBF;
            case "Noise" -> 0xFF6B7380;
            case "Filters" -> 0xFF2F8F83;
            case "Envelopes" -> 0xFFB9822E;
            case "Delays" -> 0xFFB35C7A;
            case "Maths" -> 0xFF4B5563;
            case "Samples" -> 0xFF5E8F3E;
            case "Effects" -> 0xFF9A6B3F;
            default -> 0xFF565B66;
        };
    }

    @Override
    public void drawBackground(UiCanvas canvas, NodeGraphView view) {
        canvas.fill(0, 0, view.width(), view.height(), CANVAS);
        float step = view.grid() * view.zoom();
        int every = 1;
        while (step * every < 8) {
            every *= 2;
        }
        float spacing = step * every;
        int firstX = (int) Math.ceil(-view.panX() / spacing);
        int firstY = (int) Math.ceil(-view.panY() / spacing);
        for (int i = firstX; view.panX() + i * spacing < view.width(); i++) {
            int x = (int) (view.panX() + i * spacing);
            canvas.fill(x, 0, x + 1, view.height(), Math.floorMod(i * every, MAJOR_EVERY) == 0 ? MAJOR_LINE : MINOR_LINE);
        }
        for (int i = firstY; view.panY() + i * spacing < view.height(); i++) {
            int y = (int) (view.panY() + i * spacing);
            canvas.fill(0, y, view.width(), y + 1, Math.floorMod(i * every, MAJOR_EVERY) == 0 ? MAJOR_LINE : MINOR_LINE);
        }
    }

    @Override
    public void drawNode(UiCanvas canvas, NodeWidget node) {
        int width = node.width();
        int height = node.height();
        int title = node.titleHeight();
        int border = node.selected() ? SELECTED : BORDER;
        canvas.fill(0, 0, width, height, border);
        canvas.fill(1, 1, width - 1, height - 1, BODY);
        canvas.fill(1, 1, width - 1, title, off.test(node.nodeId()) ? 0xFF3A3D45 : headerColor(node.type().category()));
        int textY = (title - node.font().lineHeight()) / 2 + 1;
        canvas.text(node.font().trim(node.type().title(), width - NodeWidget.PAD * 2), NodeWidget.PAD, textY, 0xFFFFFFFF, true);
        drawPorts(canvas, node, node.inputs(), true);
        drawPorts(canvas, node, node.type().outputs(), false);
    }
}
