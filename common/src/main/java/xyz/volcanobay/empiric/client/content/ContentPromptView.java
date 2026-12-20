package xyz.volcanobay.empiric.client.content;

import xyz.volcanobay.empiric.core.content.ContentCategory;
import xyz.volcanobay.empiric.core.content.ContentFile;
import xyz.volcanobay.empiric.core.content.ContentManifest;
import xyz.volcanobay.empiric.core.content.ContentTrust;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.bind.Property;
import xyz.volcanobay.empiric.core.ui.layout.Align;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.layout.Insets;
import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.widget.*;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * The screen shown while joining a server with content, either the sync prompt or, for code, the warning. It lists what
 * would download, with every id under "More info", and asks the player to trust the server, disconnect, or (when all of
 * it is optional) go on without it.
 */
class ContentPromptView extends Panel {

    private static final int WIDTH = 320;

    private final BiConsumer<ContentTrust.Choice, Boolean> answer;
    private boolean always;
    private boolean answered;

    /**
     * @param answer gets the choice, or null for disconnect, and whether "always" was ticked
     */
    ContentPromptView(ContentManifest manifest, boolean code, BiConsumer<ContentTrust.Choice, Boolean> answer) {
        this.answer = answer;
        style("panel", "panel_border");
        fill();
        padding(Insets.of(10));
        layout(FlexLayout.column(6).align(Align.CENTER));

        Widget box = new Widget().layout(FlexLayout.column(6).align(Align.STRETCH)).width(Length.px(WIDTH));
        if (code) {
            box.add(new Label("⚠ This mod has custom code content!").textColor("warning"));
            box.add(new Label("This will run custom code on your computer. Code is sanitized but is not guaranteed to be safe.").wrap(true).textColor("warning"));
        } else {
            box.add(new Label("This server has custom content that needs to be synchronised!").wrap(true));
        }
        box.add(new Label(summaryLine(manifest, code)).wrap(true).textColor("text_dim"));

        Section more = new Section("More info").open(false);
        Map<String, List<String>> details = manifest.details();
        details.forEach((category, names) -> {
            if (code && !category.equals(ContentCategory.CODE.label())) {
                return;
            }
            more.add(new Label(category + ": " + String.join(", ", names)).wrap(true));
        });
        ScrollPanel scroll = new ScrollPanel().height(Length.px(110));
        scroll.add(more);
        box.add(scroll);

        Checkbox remember = new Checkbox("Always use this option on this server");
        remember.bind(Property.of(() -> always, value -> always = value));
        box.add(remember);

        Widget buttons = new Widget().layout(FlexLayout.row(4).align(Align.CENTER));
        buttons.add(new Button("Trust This Server").onPress(() -> answer(ContentTrust.Choice.TRUST)));
        buttons.add(new Button("Disconnect").onPress(() -> answer(null)));
        if (manifest.allOptional()) {
            buttons.add(new Button("Proceed without sync").onPress(() -> answer(ContentTrust.Choice.SKIP)));
        }
        box.add(buttons);
        add(box);
    }

    private static String summaryLine(ContentManifest manifest, boolean code) {
        StringBuilder line = new StringBuilder();
        for (Map.Entry<ContentCategory, List<ContentFile>> entry : manifest.byCategory().entrySet()) {
            if (code && entry.getKey() != ContentCategory.CODE) {
                continue;
            }
            long size = entry.getValue().stream().mapToLong(ContentFile::size).sum();
            if (!line.isEmpty()) {
                line.append(", ");
            }
            line.append(entry.getKey().label()).append(" (").append(entry.getValue().size()).append(entry.getValue().size() == 1 ? " file, " : " files, ").append(size(size)).append(')');
        }
        manifest.summary().forEach((key, names) -> {
            if (!code) {
                line.append(line.isEmpty() ? "" : ", ").append(key).append(" (").append(names.size()).append(')');
            }
        });
        return "Downloads " + line + ". Total " + size(manifest.totalSize()) + ".";
    }

    static String size(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        }
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024));
    }

    boolean answered() {
        return answered;
    }

    private void answer(ContentTrust.Choice choice) {
        if (answered) {
            return;
        }
        answered = true;
        answer.accept(choice, always);
    }
}
