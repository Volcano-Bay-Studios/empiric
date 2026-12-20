package xyz.volcanobay.empiric.client.studio;

import xyz.volcanobay.empiric.api.client.studio.StudioContext;
import xyz.volcanobay.empiric.api.graph.BehaviorGraphIO;
import xyz.volcanobay.empiric.api.graph.FollowField;
import xyz.volcanobay.empiric.api.model.ModelStates;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.circuit.Circuit;
import xyz.volcanobay.empiric.core.ui.layout.Align;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.Label;
import xyz.volcanobay.empiric.core.ui.widget.Section;
import xyz.volcanobay.empiric.core.ui.widget.TextField;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class FollowFieldStudio {

    private static final List<String> BEHAVIOR = List.of("modules", "empiric:behavior");
    private static final int FIELD_WIDTH = 160;

    private FollowFieldStudio() {
    }

    static Widget create(StudioDocument document, StudioContext view) {
        Section section = new Section("Follow a field...").icon("icon.trait");
        section.open(false);
        section.hint("Makes the state follow a field of another module, by adding nodes to the behavior graph");
        List<String> names = stateNames(document.effective());
        if (names.isEmpty()) {
            section.add(new Label("Add states first").textColor("text_dim"));
            return section;
        }
        TextField field = new TextField().placeholder("module.field");
        field.completer(view.completer(List.of("field"), new Schema.Text("field_ref"))).completeOnFocus(true);
        field.hint("The field to follow, as namespace:module.field, such as empiric:switch.on");
        field.width(Length.px(FIELD_WIDTH));
        section.add(field);
        List<TextField> values = new ArrayList<>();
        for (String name : names) {
            Widget row = new Widget().layout(FlexLayout.row(3).align(Align.CENTER));
            row.add(new Label(name).textColor("text_dim").width(Length.px(FIELD_WIDTH / 2)));
            TextField value = new TextField().placeholder("when the field is");
            value.hint("The value of the field, as text, that shows the state " + name + ", such as true. Leave empty for none");
            value.width(Length.px(FIELD_WIDTH));
            row.add(value);
            values.add(value);
            section.add(row);
        }
        section.add(new Label("Other values show " + names.get(0)).textColor("text_dim"));
        section.add(new Button("Add to the graph", () -> apply(document, view, field.text().trim(), names, values)));
        return section;
    }

    private static List<String> stateNames(DataNode effective) {
        List<String> names = new ArrayList<>();
        DataNode modules = effective != null && effective.isObject() ? effective.get("modules") : null;
        DataNode module = modules != null && modules.isObject() ? modules.get(ModelStates.CONFIG_MODULE) : null;
        DataNode states = module != null && module.isObject() ? module.get("states") : null;
        if (states == null || !states.isArray()) {
            return names;
        }
        for (int i = 0; i < states.elements().size(); i++) {
            DataNode state = states.elements().get(i);
            DataNode name = state.isObject() ? state.get("name") : null;
            names.add(name == null || name.isNull() || name.asString().isEmpty() ? Integer.toString(i) : name.asString());
        }
        return names;
    }

    private static void apply(StudioDocument document, StudioContext view, String field, List<String> names, List<TextField> values) {
        if (field.isEmpty()) {
            view.status("Name the field to follow");
            return;
        }
        Map<String, String> outcomes = new LinkedHashMap<>();
        for (int i = 0; i < names.size(); i++) {
            String value = values.get(i).text().trim();
            if (!value.isEmpty()) {
                outcomes.put(value, names.get(i));
            }
        }
        DataNode effective = document.effective();
        DataNode modules = effective != null && effective.isObject() ? effective.get("modules") : null;
        DataNode current = modules != null && modules.isObject() ? modules.get(BEHAVIOR.get(1)) : null;
        if (current != null && current.isObject() && !current.getString("ref", "").isEmpty()) {
            view.status("The behavior module names a shared graph, so add a field_in, map and field_out node to that graph instead");
            return;
        }
        document.beginGesture();
        document.set(BEHAVIOR, followed(current, field, outcomes, names.get(0)));
        document.endGesture();
        view.status("Added a graph that sets the state from " + field);
    }

    private static DataNode followed(DataNode current, String field, Map<String, String> outcomes, String fallback) {
        Circuit graph = BehaviorGraphIO.read(current);
        FollowField.add(graph, field, outcomes, fallback, ModelStates.STATE_FIELD);
        return BehaviorGraphIO.write(graph);
    }
}
