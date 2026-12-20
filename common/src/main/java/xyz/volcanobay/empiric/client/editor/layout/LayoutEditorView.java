package xyz.volcanobay.empiric.client.editor.layout;

import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.ui.ContextEntry;
import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.UiCanvas;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.blueprint.BlueprintNode;
import xyz.volcanobay.empiric.core.ui.blueprint.WidgetType;
import xyz.volcanobay.empiric.core.ui.blueprint.WidgetTypes;
import xyz.volcanobay.empiric.core.ui.layout.*;
import xyz.volcanobay.empiric.core.ui.widget.*;

import java.util.*;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The layout editor, built from widgets.
 * <p>
 * Shortcuts: control Z undoes, control Y or control shift Z redoes, and Delete removes the selected widget while the
 * tree or the preview has focus.
 */
public final class LayoutEditorView extends Panel {

    private final EditorEnvironment environment;
    private final Widget page = new Widget().fill();
    private LayoutDocument document;
    private Module<?> module;
    private TreeView<BlueprintNode> tree;
    private LayoutPreviewPane previewPane;
    private LayoutPropertiesPane propertiesPane;
    private Predicate<WidgetType<?>> typeFilter = type -> true;
    private BiPredicate<String, String> propertyFilter = (type, name) -> true;
    private Consumer<BlueprintNode> changed;
    private int sentVersion;
    private int quiet;

    /**
     * An editor that only ever shows trees given to {@link #embed}.
     */
    public static LayoutEditorView embedded(EditorEnvironment environment) {
        return new LayoutEditorView(environment);
    }

    private LayoutEditorView(EditorEnvironment environment) {
        this.environment = environment;
        style("panel", "panel_border");
        fill();
        padding(Insets.of(4));
        layout(FlexLayout.column(0).align(Align.STRETCH));
        add(page);
        page.layout(FlexLayout.column(3).align(Align.STRETCH));
    }

    public EditorEnvironment environment() {
        return environment;
    }

    public LayoutDocument document() {
        return document;
    }

    public Module<?> module() {
        return module;
    }

    public void module(Module<?> module) {
        this.module = module;
    }

    public TreeView<BlueprintNode> tree() {
        return tree;
    }

    public PreviewCanvas previewCanvas() {
        return previewPane == null ? null : previewPane.canvas();
    }

    public ScrollPanel propertiesPane() {
        return propertiesPane;
    }

    /**
     * Opens one tree for a mod that stores layouts itself: no browser, no files. {@code types} limits the widget types
     * that can be added or chosen, {@code properties} says which properties a widget type shows (type id, property name), and {@code changed} gets the tree shortly after each edit.
     */
    public void embed(String id, BlueprintNode root, int previewWidth, int previewHeight, Predicate<WidgetType<?>> types, BiPredicate<String, String> properties, Consumer<BlueprintNode> changed) {
        this.typeFilter = types;
        this.propertyFilter = properties;
        this.changed = changed;
        show(new LayoutDocument(id, "", root));
        sentVersion = document.version();
        quiet = 0;
        previewPane.canvas().previewSize(previewWidth, previewHeight);
        previewPane.canvas().fit();
    }

    boolean shows(String type, String property) {
        return propertyFilter.test(type, property);
    }

    boolean allowed(WidgetType<?> type) {
        return typeFilter.test(type);
    }

    private void show(LayoutDocument document) {
        this.document = document;
        page.clear();
        page.add(toolbar());
        Widget body = new Widget().fill().layout(FlexLayout.row(0).align(Align.STRETCH));
        tree = treePane();
        tree.width(Length.px(130));
        previewPane = new LayoutPreviewPane(this);
        previewPane.fill();
        propertiesPane = new LayoutPropertiesPane(this);
        propertiesPane.width(Length.px(190));
        body.add(tree);
        body.add(new Splitter(tree, true).limits(60, 600));
        body.add(previewPane);
        body.add(new Splitter(propertiesPane, false).limits(120, 600));
        body.add(propertiesPane);
        page.add(body);
        tree.select(document.selected());
    }

    private Widget toolbar() {
        Widget row = new Widget().layout(FlexLayout.row(3).align(Align.CENTER));
        Label name = new TitleLabel(document.id()).width(Length.FILL);
        name.watch(() -> document == null ? "" : document.id(), name::setValue);
        Button undo = new Button("Undo", this::undo);
        undo.hint("Undo the last change (Ctrl+Z)");
        undo.watch(() -> document != null && document.canUndo(), undo::enabled);
        undo.enabled(false);
        Button redo = new Button("Redo", this::redo);
        redo.hint("Redo what was undone (Ctrl+Y or Ctrl+Shift+Z)");
        redo.watch(() -> document != null && document.canRedo(), redo::enabled);
        redo.enabled(false);
        row.add(name);
        row.add(undo);
        row.add(redo);
        return row;
    }

    public void undo() {
        if (document != null) {
            document.undo();
        }
    }

    public void redo() {
        if (document != null) {
            document.redo();
        }
    }

    private TreeView<BlueprintNode> treePane() {
        TreeView<BlueprintNode> view = new TreeView<>(() -> document == null ? null : document.root(), BlueprintNode::children);
        view.label(node -> node.describe() + (WidgetTypes.get(node.type()) == null ? " (unknown type)" : ""));
        view.labelColor(node -> WidgetTypes.get(node.type()) == null ? "error" : "text");
        view.menu(this::nodeMenu);
        view.onDrop(node -> document != null && node != document.root(), (moved, onto) -> LayoutEdits.canMove(document, moved, onto),
                (moved, onto) -> LayoutEdits.move(document, moved, onto));
        view.onSelect(node -> {
            if (document != null) {
                document.select(node);
            }
        });
        view.hints(node -> "Drag onto another widget to move it: into a container, or just before anything else. Right click for more.");
        return view;
    }

    private List<ContextEntry> nodeMenu(BlueprintNode node) {
        if (document == null) {
            return List.of();
        }
        LayoutDocument document = this.document;
        BlueprintNode parent = document.parentOf(node);
        List<ContextEntry> entries = new ArrayList<>();
        if (LayoutEdits.isContainer(node)) {
            entries.add(ContextEntry.submenu("Add child", "Add a new widget inside this one, at the end",
                    () -> typeMenu(false, type -> LayoutEdits.insert(document, node, node.children().size(), type))));
        }
        if (parent != null) {
            entries.add(ContextEntry.submenu("Insert before", "Add a new widget just before this one",
                    () -> typeMenu(false, type -> LayoutEdits.insert(document, parent, parent.children().indexOf(node), type))));
            entries.add(ContextEntry.submenu("Insert after", "Add a new widget just after this one",
                    () -> typeMenu(false, type -> LayoutEdits.insert(document, parent, parent.children().indexOf(node) + 1, type))));
        }
        entries.add(ContextEntry.submenu("Wrap in", "Put this widget inside a new container, in its place",
                () -> typeMenu(true, type -> LayoutEdits.wrap(document, node, type))));
        if (parent != null) {
            int index = parent.children().indexOf(node);
            entries.add(ContextEntry.SEPARATOR);
            entries.add(ContextEntry.of("Move up", "Move before the previous sibling", () -> LayoutEdits.shift(document, node, -1))
                    .enabledWhen(() -> index > 0));
            entries.add(ContextEntry.of("Move down", "Move after the next sibling", () -> LayoutEdits.shift(document, node, 1))
                    .enabledWhen(() -> index < parent.children().size() - 1));
            entries.add(ContextEntry.of("Duplicate", "Copy this widget and everything in it, just after it", () -> LayoutEdits.duplicate(document, node)));
            entries.add(ContextEntry.of("Delete", "Remove this widget and everything in it (Del)", () -> LayoutEdits.delete(document, node)));
        }
        return entries;
    }

    /**
     * The widget types by category, each choosing a type when clicked.
     */
    private List<ContextEntry> typeMenu(boolean containersOnly, Consumer<String> chosen) {
        Map<String, List<WidgetType<?>>> categories = new LinkedHashMap<>();
        for (WidgetType<?> type : WidgetTypes.all()) {
            if (typeFilter.test(type) && (!containersOnly || type.isContainer())) {
                categories.computeIfAbsent(type.category(), key -> new ArrayList<>()).add(type);
            }
        }
        List<ContextEntry> entries = new ArrayList<>();
        for (Map.Entry<String, List<WidgetType<?>>> category : categories.entrySet()) {
            List<WidgetType<?>> types = category.getValue();
            entries.add(ContextEntry.submenu(category.getKey(), null, () -> {
                List<ContextEntry> items = new ArrayList<>();
                for (WidgetType<?> type : types) {
                    String hint = type.isContainer() ? "A " + type.id() + ", which can hold other widgets" : "A " + type.id();
                    items.add(ContextEntry.of(type.id(), hint, () -> chosen.accept(type.id())));
                }
                return items;
            }));
        }
        return entries;
    }

    /**
     * Handles the editor's shortcuts, whatever has focus. Returns whether the key was used.
     */
    public boolean shortcut(int key, int modifiers) {
        if (document == null) {
            return false;
        }
        boolean control = Keys.control(modifiers);
        boolean shift = Keys.shift(modifiers);
        if (control && key == Keys.Z) {
            if (shift) {
                redo();
            } else {
                undo();
            }
            return true;
        }
        if (control && key == Keys.Y) {
            redo();
            return true;
        }
        if (key == Keys.DELETE && document.selected() != document.root() && deleteAllowed()) {
            LayoutEdits.delete(document, document.selected());
            return true;
        }
        return false;
    }

    /**
     * Delete only removes widgets while focus isn't in something that edits text or values.
     */
    private boolean deleteAllowed() {
        Widget focused = root() == null ? null : root().focused();
        if (focused == null) {
            return true;
        }
        PreviewCanvas canvas = previewCanvas();
        if (canvas != null && focused == canvas) {
            return !canvas.interact();
        }
        return tree != null && inside(focused, tree);
    }

    private static boolean inside(Widget widget, Widget container) {
        for (Widget current = widget; current != null; current = current.parent()) {
            if (current == container) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected boolean key(int key, int modifiers) {
        return shortcut(key, modifiers);
    }

    @Override
    protected void tick() {
        if (module != null && !module.isAttached()) {
            module = null;
        }
        if (document != null && tree != null && tree.selected() != document.selected()) {
            tree.select(document.selected());
        }
        if (changed != null && document != null && document.version() != sentVersion && ++quiet >= 5) {
            sentVersion = document.version();
            quiet = 0;
            changed.accept(document.root());
        }
    }

    /**
     * A label that shows its hint when the pointer rests on it.
     */
    private static final class TitleLabel extends Label {

        TitleLabel(String text) {
            super(text);
        }

        @Override
        protected boolean interactive() {
            return true;
        }
    }
}
