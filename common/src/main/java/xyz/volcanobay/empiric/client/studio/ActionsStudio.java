package xyz.volcanobay.empiric.client.studio;

import xyz.volcanobay.empiric.api.client.studio.FieldContext;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.layout.Align;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.layout.Insets;
import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.SchemaForm;
import xyz.volcanobay.empiric.core.ui.widget.Section;
import xyz.volcanobay.empiric.core.ui.widget.TextField;

import java.util.List;
import java.util.Map;

final class ActionsStudio {

    private ActionsStudio() {
    }

    static Widget body(FieldContext context) {
        SchemaForm form = context.form();
        StudioDocument document = context.document();
        List<String> actionsPath = context.path();
        Schema schema = context.schema();
        Schema.Obj action = schema instanceof Schema.MapOf map && form.document().resolve(map.value()) instanceof Schema.Obj object ? object : null;
        if (action == null) {
            return null;
        }
        Widget card = new Widget().layout(FlexLayout.column(2).align(Align.STRETCH));
        Schema.Field input = action.field("input");
        Schema inputSchema = input == null ? Schema.TEXT : input.schema();
        DataNode shown = form.effective(actionsPath);
        if (shown != null && shown.isObject()) {
            for (Map.Entry<String, DataNode> entry : shown.entries().entrySet()) {
                DataNode value = entry.getValue();
                if (value == null || value.isNull()) {
                    continue;
                }
                String id = entry.getKey();
                List<String> path = SchemaForm.append(actionsPath, id);
                Runnable remove = () -> document.remove(path);
                if (value.kind() == DataNode.Kind.STRING) {
                    Widget row = new Widget().layout(FlexLayout.row(3).align(Align.CENTER));
                    Widget editor = form.field(path, id, "Only binds an input. Expand it to add a condition or extension settings", inputSchema);
                    editor.width(Length.FILL);
                    row.add(editor);
                    if (document.writable()) {
                        row.add(Button.tool("icon.add", "Expand to the full form", () -> {
                            DataNode full = DataNode.object();
                            full.put("input", value.copy());
                            document.set(path, full);
                        }));
                        row.add(Button.tool("icon.delete", "Remove this action", remove));
                    }
                    card.add(row);
                    continue;
                }
                Section item = new Section(id);
                if (document.writable()) {
                    item.action(Button.tool("icon.delete", "Remove this action", remove));
                }
                form.fields(item.body(), path, action);
                item.body().padding(new Insets(8, 2, 0, 2));
                card.add(item);
            }
        }
        if (!document.writable()) {
            return card;
        }
        TextField add = new TextField().placeholder("Add an action...");
        add.hint("Type the new action's id and press Enter");
        add.onSubmit(text -> {
            String id = text.trim();
            DataNode current = form.effective(actionsPath);
            if (id.isEmpty() || current != null && current.isObject() && current.get(id) != null && !current.get(id).isNull()) {
                return;
            }
            document.set(SchemaForm.append(actionsPath, id), DataNode.object());
            add.setText("");
        });
        add.width(Length.FILL);
        card.add(add);
        return card;
    }
}
