package xyz.volcanobay.empiric.client.inspector;

import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.ui.ContextEntry;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.layout.Align;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.layout.Insets;
import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.widget.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Shows the modules on one thing with an editor for each, and lets the player attach, detach, apply prototypes and
 * jump to related things. Edits show at once and are sent to the server, whose next snapshot confirms them.
 */
public class InspectorView extends Panel {

    private final Consumer<DataNode> send;
    private final Runnable close;
    private final Widget header = new Widget().layout(FlexLayout.column(3).align(Align.STRETCH));
    private final ScrollPanel body = new ScrollPanel().fill();
    private final Label problems = new Label("").wrap(true).textColor("error");
    private DataNode snapshot = DataNode.object();
    private String structure = null;

    public InspectorView(Consumer<DataNode> send, Runnable close) {
        this.send = send;
        this.close = close;
        style("panel", "panel_border");
        fill();
        padding(Insets.of(6));
        layout(FlexLayout.column(4).align(Align.STRETCH));
        body.content().layout(FlexLayout.column(4).align(Align.STRETCH));
        add(header);
        add(problems);
        add(body);
    }

    public DataNode snapshot() {
        return snapshot;
    }

    public void accept(DataNode next) {
        snapshot = next;
        DataNode list = next.get("problems");
        if (list != null && list.isArray()) {
            List<String> lines = new ArrayList<>();
            for (DataNode problem : list.elements()) {
                lines.add(problem.asString());
            }
            problems.setValue(String.join("\n", lines));
        }
        String nextStructure = structureOf(next);
        if (!nextStructure.equals(structure)) {
            structure = nextStructure;
            rebuild();
        }
    }

    private static String structureOf(DataNode snapshot) {
        StringBuilder builder = new StringBuilder();
        for (String key : List.of("title", "prototype", "addable", "prototypes", "related")) {
            DataNode value = snapshot.get(key);
            builder.append(value == null ? "" : value.toString()).append('|');
        }
        DataNode modules = snapshot.get("modules");
        if (modules != null && modules.isObject()) {
            builder.append(modules.entries().keySet());
        }
        return builder.toString();
    }

    private void rebuild() {
        header.clear();
        Widget titleRow = new Widget().layout(FlexLayout.row(4).align(Align.CENTER));
        titleRow.add(new Label(snapshot.getString("title", "")).width(Length.FILL));
        titleRow.add(new Button("Close").onPress(close));
        header.add(titleRow);

        Widget related = new Widget().layout(FlexLayout.row(3).align(Align.CENTER));
        related.add(new Label("Look at"));
        DataNode relatedList = snapshot.get("related");
        if (relatedList != null && relatedList.isArray()) {
            for (DataNode entry : relatedList.elements()) {
                DataNode target = entry.get("target");
                related.add(new Button(entry.get("label").asString()).onPress(() -> {
                    DataNode action = action("open");
                    action.put("target", target);
                    send.accept(action);
                }));
            }
        }
        header.add(related);

        Widget actions = new Widget().layout(FlexLayout.row(3).align(Align.CENTER));
        List<String> addable = snapshot.getStrings("addable");
        if (!addable.isEmpty()) {
            Dropdown<String> modules = new Dropdown<>(String.class, addable);
            modules.setValue(addable.get(0));
            actions.add(modules);
            actions.add(new Button("Attach").onPress(() -> {
                DataNode action = action("attach");
                action.put("module", DataNode.of(modules.value()));
                send.accept(action);
            }));
        }
        List<String> prototypes = snapshot.getStrings("prototypes");
        if (!prototypes.isEmpty()) {
            Dropdown<String> chosen = new Dropdown<>(String.class, prototypes);
            String current = snapshot.getString("prototype", "");
            chosen.setValue(prototypes.contains(current) ? current : prototypes.get(0));
            actions.add(chosen);
            Button apply = new Button("Apply prototype").onPress(() -> {
                DataNode action = action("prototype");
                action.put("id", DataNode.of(chosen.value()));
                send.accept(action);
            });
            apply.hint("Attach the prototype's modules that aren't here yet");
            actions.add(apply);
        }
        header.add(actions);
        if (!snapshot.getString("prototype", "").isEmpty()) {
            header.add(new Label("Prototype: " + snapshot.getString("prototype", "")).textColor("text_dim"));
        }

        body.content().clear();
        DataNode modules = snapshot.get("modules");
        if (modules == null || !modules.isObject() || modules.entries().isEmpty()) {
            body.add(new Label("No modules here").textColor("text_dim"));
            return;
        }
        for (Map.Entry<String, DataNode> entry : modules.entries().entrySet()) {
            body.add(module(entry.getKey()));
        }
    }

    private Widget module(String id) {
        Section section = new Section(id);
        section.contextEntry(ContextEntry.of("Detach " + id, () -> {
            DataNode action = action("detach");
            action.put("module", DataNode.of(id));
            send.accept(action);
        }));
        section.add(new DataTreeEditor(new DataTreeEditor.Source() {
            @Override
            public DataNode shown() {
                DataNode modules = snapshot.get("modules");
                return modules == null || !modules.isObject() ? null : modules.get(id);
            }

            @Override
            public void set(List<String> path, DataNode value) {
                if (path.isEmpty() || value == null) {
                    return;
                }
                DataNode edited = DataNode.with(shown(), path, value);
                DataNode modules = snapshot.get("modules");
                modules.put(id, edited);
                String field = path.get(0);
                DataNode values = DataNode.object();
                values.put(field, edited.get(field));
                DataNode action = action("set");
                action.put("module", DataNode.of(id));
                action.put("values", values);
                send.accept(action);
            }
        }));
        return section;
    }

    private static DataNode action(String kind) {
        DataNode action = DataNode.object();
        action.put("action", DataNode.of(kind));
        return action;
    }
}
