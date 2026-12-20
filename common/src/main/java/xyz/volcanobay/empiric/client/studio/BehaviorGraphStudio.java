package xyz.volcanobay.empiric.client.studio;

import xyz.volcanobay.empiric.api.client.studio.FieldContext;
import xyz.volcanobay.empiric.api.client.studio.StudioContext;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.bind.Property;
import xyz.volcanobay.empiric.core.ui.layout.Align;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.layout.Insets;
import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.Cycle;
import xyz.volcanobay.empiric.core.ui.widget.DataTreeEditor;
import xyz.volcanobay.empiric.core.ui.widget.Label;
import xyz.volcanobay.empiric.core.ui.widget.SchemaForm;
import xyz.volcanobay.empiric.core.ui.widget.TextField;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class BehaviorGraphStudio {

    static final String TYPE = "empiric:behaviors";
    static final String CATEGORY = "behaviors";
    static final String PANEL = "graph";

    private static final int FILE_HEIGHT = 420;
    private static final int PREVIEW_HEIGHT = 150;
    private static final Map<String, List<String>> SOURCES = new HashMap<>();

    private BehaviorGraphStudio() {
    }

    static void graphSource(String typeId, List<String> path) {
        SOURCES.put(typeId, List.copyOf(path));
    }

    static List<String> graphPath(StudioDocument document) {
        return document == null ? null : SOURCES.get(document.type());
    }

    static DataNode graphOf(StudioDocument document) {
        List<String> path = graphPath(document);
        return path == null ? null : DataNode.at(document.content(), path);
    }

    static DataNode emptyGraph() {
        DataNode node = DataNode.object();
        node.put("nodes", DataNode.array());
        node.put("links", DataNode.array());
        return node;
    }

    static Widget createFile(StudioDocument document, StudioContext context) {
        Widget column = new Widget().layout(FlexLayout.column(4).align(Align.STRETCH));
        column.add(new Label("A behavior graph prototypes can share. Name it in the empiric:behavior type module with a ref.").textColor("text_dim").wrap(true));
        BehaviorGraphEditor editor = new BehaviorGraphEditor(document, context, List.of(), false, () -> context.showPanel(PANEL));
        editor.height(Length.px(FILE_HEIGHT));
        column.add(editor);
        return column;
    }

    static Widget panel(StudioContext context) {
        return new Panel(context);
    }

    static Widget card(FieldContext field) {
        Widget card = new Widget().layout(FlexLayout.column(2).align(Align.STRETCH));
        StudioDocument document = field.document();
        StudioContext context = field.context();
        List<String> path = field.path();
        DataNode own = DataNode.at(document.content(), path);
        if (own == null || !own.isObject()) {
            card.add(new Label("Set by a parent. Override it to change the graph in this prototype.").textColor("text_dim").wrap(true));
            if (document.writable()) {
                card.add(new Button("Override here").onPress(() -> {
                    DataNode inherited = document.inherited() == null ? null : DataNode.at(document.inherited(), path);
                    document.set(path, inherited != null && inherited.isObject() ? inherited.copy() : emptyGraph());
                }));
            }
            return card;
        }
        boolean shared = own.get("ref") != null;
        Widget modeRow = new Widget().layout(FlexLayout.row(6).align(Align.CENTER));
        modeRow.add(new Label("Graph").textColor("text_dim").width(Length.px(120)));
        Cycle<Integer> mode = Cycle.indexed("Inline graph", "Shared file");
        mode.hint("An inline graph is part of this prototype. A shared file can be used by many prototypes");
        mode.bind(new Property<>() {
            @Override
            public Integer get() {
                DataNode module = DataNode.at(document.content(), path);
                return module != null && module.isObject() && module.get("ref") != null ? 1 : 0;
            }

            @Override
            public void set(Integer value) {
                document.set(SchemaForm.append(path, "ref"), value == 1 ? DataNode.of("") : null);
            }

            @Override
            public boolean writable() {
                return document.writable();
            }
        });
        modeRow.add(mode);
        card.add(modeRow);
        if (shared) {
            sharedRow(card, document, context, path);
        } else {
            inlineRows(card, document, context, path);
        }
        return card;
    }

    private static void inlineRows(Widget card, StudioDocument document, StudioContext context, List<String> path) {
        BehaviorGraphEditor preview = new BehaviorGraphEditor(document, context, path, true, null);
        preview.height(Length.px(PREVIEW_HEIGHT));
        card.add(preview);
        Button edit = new Button("Edit graph").icon("icon.prototype").onPress(() -> context.showPanel(PANEL));
        edit.hint("Opens the graph in the large Graph panel");
        card.add(edit);
    }

    private static void sharedRow(Widget card, StudioDocument document, StudioContext context, List<String> path) {
        Widget row = new Widget().layout(FlexLayout.row(3).align(Align.CENTER));
        row.add(new Label("File").textColor("text_dim").width(Length.px(120)));
        Schema.Ref behaviors = new Schema.Ref(TYPE);
        List<String> refPath = SchemaForm.append(path, "ref");
        TextField ref = new TextField().placeholder("namespace:graph");
        ref.completer(context.completer(refPath, behaviors)).completeOnFocus(true);
        ref.hint("The id of a file in data/<namespace>/behaviors");
        ref.bind(Property.of(() -> refOf(document, path), value -> document.set(refPath, DataNode.of(value))));
        ref.width(Length.FILL);
        row.add(ref);
        Button open = new Button("Open").onPress(() -> context.openEntry(CATEGORY, refOf(document, path)));
        open.hint("Opens that file in Studio");
        row.add(open);
        card.add(row);
        card.add(new Label("The shared file's graph is used instead of the inline one.").textColor("text_dim").wrap(true));
    }

    private static String refOf(StudioDocument document, List<String> path) {
        DataNode module = DataNode.at(document.content(), path);
        return module != null && module.isObject() ? module.getString("ref", "") : "";
    }

    private static final class Panel extends Widget {

        private final StudioContext context;
        private StudioDocument shownDocument;
        private String shape = null;

        Panel(StudioContext context) {
            this.context = context;
            layout(FlexLayout.column(4).align(Align.STRETCH));
            fill();
            padding(Insets.of(4));
        }

        @Override
        protected void tick() {
            StudioDocument document = context.current();
            String next = shapeOf(document);
            if (document != shownDocument || !next.equals(shape)) {
                shownDocument = document;
                shape = next;
                rebuild(document);
            }
        }

        private static String shapeOf(StudioDocument document) {
            if (document == null) {
                return "";
            }
            String shape = document.path() + "|" + document.pack() + "|" + document.type() + "|" + document.writable();
            List<String> path = graphPath(document);
            if (path != null && !path.isEmpty()) {
                DataNode module = DataNode.at(document.content(), path);
                shape += "|" + (module == null ? "none" : module.isObject() ? module.getString("ref", "") : "bad");
            }
            return shape;
        }

        private void rebuild(StudioDocument document) {
            clear();
            if (document == null || document.binary) {
                message("Open a prototype or a behaviors file to edit its graph.");
                return;
            }
            List<String> path = graphPath(document);
            if (path == null) {
                message("This file has no behavior graph. Open a prototype or a behaviors file.");
                return;
            }
            if (path.isEmpty()) {
                add(new BehaviorGraphEditor(document, context, path, false, null));
                return;
            }
            DataNode module = DataNode.at(document.content(), path);
            if (module == null || !module.isObject()) {
                message("This prototype has no behavior graph.");
                if (document.writable()) {
                    add(new Button("Add a behaviour graph").onPress(() -> document.set(path, emptyGraph())));
                }
                return;
            }
            String ref = module.getString("ref", "");
            if (!ref.isEmpty()) {
                message("This prototype uses the shared graph " + ref + ".");
                add(new Button("Open " + ref).onPress(() -> context.openEntry(CATEGORY, ref)));
                return;
            }
            add(new BehaviorGraphEditor(document, context, path, false, null));
        }

        private void message(String text) {
            add(new Label(text).textColor("text_dim").wrap(true));
        }
    }
}
