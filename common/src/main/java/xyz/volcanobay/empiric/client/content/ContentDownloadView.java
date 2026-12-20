package xyz.volcanobay.empiric.client.content;

import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.layout.Align;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.layout.Insets;
import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.widget.*;

import java.util.Locale;

/**
 * The progress screen of a content download. It names the file being fetched and says when code is being updated.
 */
class ContentDownloadView extends Panel {

    private static final int WIDTH = 320;

    private final Label current = new Label("").wrap(true).textColor("text_dim");
    private final ProgressBar bar = new ProgressBar(0, 1);

    ContentDownloadView(boolean updatingCode, Runnable cancel) {
        style("panel", "panel_border");
        fill();
        padding(Insets.of(10));
        layout(FlexLayout.column(6).align(Align.CENTER));
        Widget box = new Widget().layout(FlexLayout.column(6).align(Align.STRETCH)).width(Length.px(WIDTH));
        box.add(new Label("Downloading server content"));
        if (updatingCode) {
            box.add(new Label("⚠ Updating custom code").textColor("warning"));
        }
        bar.format(value -> String.format(Locale.ROOT, "%.0f%%", value * 100));
        box.add(bar);
        box.add(current);
        Widget buttons = new Widget().layout(FlexLayout.row(4).align(Align.CENTER));
        buttons.add(new Button("Cancel").onPress(cancel));
        box.add(buttons);
        add(box);
    }

    /**
     * @param file the file now downloading, or null to keep the last one
     */
    void update(String file, double fraction) {
        if (file != null) {
            current.setValue(file);
        }
        bar.setValue(fraction);
    }
}
