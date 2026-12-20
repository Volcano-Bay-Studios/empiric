package xyz.volcanobay.empiric.api.action;

import xyz.volcanobay.empiric.api.thing.FieldCondition;
import xyz.volcanobay.empiric.core.data.DataBuffer;
import xyz.volcanobay.empiric.core.data.DataContext;
import xyz.volcanobay.empiric.core.data.DataException;
import xyz.volcanobay.empiric.core.data.Spec;
import xyz.volcanobay.empiric.core.data.SpecRegistry;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.data.schema.SchemaContext;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.data.value.DataObject;
import xyz.volcanobay.empiric.core.data.value.ValueSpecs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ActionSetSpec implements Spec<ActionSet> {

    private static final String INPUT = "input";
    private static final String WHEN = "when";

    static boolean isReserved(String key) {
        return key.equals(INPUT) || key.equals(WHEN);
    }

    @Override
    public void write(DataBuffer buffer, ActionSet value, DataContext context) {
        DataNode node = DataNode.object();
        for (ActionSpec action : value.actions().values()) {
            if (action.when().isEmpty() && action.extras().entries().isEmpty() && !action.input().isEmpty()) {
                node.put(action.id(), DataNode.of(action.input()));
                continue;
            }
            DataNode entry = DataNode.object();
            if (!action.input().isEmpty()) {
                entry.put(INPUT, DataNode.of(action.input()));
            }
            if (!action.when().isEmpty()) {
                entry.put(WHEN, DataNode.of(action.when()));
            }
            for (Map.Entry<String, DataNode> extra : action.extras().entries().entrySet()) {
                entry.put(extra.getKey(), extra.getValue().copy());
            }
            node.put(action.id(), entry);
        }
        if (buffer.structured()) {
            buffer.putNode(node);
        } else {
            ValueSpecs.DATA_OBJECT.write(buffer, DataObject.of(node), context);
        }
    }

    @Override
    public ActionSet read(DataBuffer buffer, DataContext context) {
        DataNode node = buffer.structured() ? buffer.takeNode() : ValueSpecs.DATA_OBJECT.read(buffer, context).node();
        if (node == null || node.isNull()) {
            return new ActionSet(Map.of());
        }
        if (!node.isObject()) {
            throw new DataException("Expected an object of actions by id but found " + node);
        }
        List<String> problems = context.get(DataContext.PROBLEMS);
        Map<String, ActionSpec> actions = new LinkedHashMap<>();
        for (Map.Entry<String, DataNode> entry : node.entries().entrySet()) {
            String id = entry.getKey();
            DataNode value = entry.getValue();
            if (value == null || value.isNull()) {
                continue;
            }
            ActionSpec action = readAction(id, value, problems);
            if (action != null) {
                actions.put(id, action);
            }
        }
        return new ActionSet(Collections.unmodifiableMap(actions));
    }

    private static ActionSpec readAction(String id, DataNode value, List<String> problems) {
        if (value.kind() == DataNode.Kind.STRING) {
            String input = value.asString().trim();
            checkInput(id, input, problems);
            return new ActionSpec(id, input, "", DataNode.object(), Map.of());
        }
        if (!value.isObject()) {
            report(problems, id + ": expected the name of an input or an object but found " + value);
            return null;
        }
        String input = text(value, INPUT, id, problems);
        String when = text(value, WHEN, id, problems);
        checkInput(id, input, problems);
        checkWhen(id, when, problems);
        DataNode extras = DataNode.object();
        Map<String, Object> parsed = new LinkedHashMap<>();
        for (Map.Entry<String, DataNode> entry : value.entries().entrySet()) {
            String key = entry.getKey();
            if (isReserved(key)) {
                continue;
            }
            extras.put(key, entry.getValue().copy());
            Class<?> type = Actions.extensions().type(key);
            if (type == null || entry.getValue().isNull()) {
                continue;
            }
            List<String> local = new ArrayList<>();
            Object read = Actions.extensions().read(type, entry.getValue(), local);
            for (String line : local) {
                report(problems, id + "." + key + (line.startsWith(":") ? "" : ".") + line);
            }
            if (read != null) {
                parsed.put(key, read);
            }
        }
        return new ActionSpec(id, input, when, extras, Collections.unmodifiableMap(parsed));
    }

    private static String text(DataNode value, String key, String id, List<String> problems) {
        DataNode found = value.get(key);
        if (found == null || found.isNull()) {
            return "";
        }
        if (found.kind() != DataNode.Kind.STRING) {
            report(problems, id + "." + key + ": expected a string but found " + found);
            return "";
        }
        return found.asString().trim();
    }

    private static void checkInput(String id, String input, List<String> problems) {
        if (!input.isEmpty() && !Actions.isInput(input)) {
            report(problems, id + "." + INPUT + ": no input named " + input + " is registered");
        }
    }

    private static void checkWhen(String id, String when, List<String> problems) {
        String problem = FieldCondition.parse(when).problem();
        if (problem != null) {
            report(problems, id + "." + WHEN + ": " + problem);
        }
    }

    private static void report(List<String> problems, String line) {
        if (problems != null) {
            problems.add(line);
        }
    }

    @Override
    public Schema describe(SchemaContext context) {
        List<Schema.Field> fields = new ArrayList<>();
        fields.add(new Schema.Field(INPUT, List.of(), new Schema.Choice(Actions.inputs()), "The input that runs the action. Leave it out for an action only code runs"));
        fields.add(new Schema.Field(WHEN, List.of(), new Schema.Text("field_ref"), "A field of a module that must be true for the action to run, like mymod:module.field. Start it with ! to need false"));
        for (Map.Entry<String, Class<?>> extension : Actions.extensions().all().entrySet()) {
            Schema schema;
            try {
                schema = context.describe(Actions.extensions().spec(extension.getValue()));
            } catch (RuntimeException e) {
                schema = Schema.RAW;
            }
            fields.add(new Schema.Field(extension.getKey(), schema));
        }
        Schema.Obj action = new Schema.Obj("Action", "Written as just the input name when it only needs an input", fields, Schema.RAW, null);
        return new Schema.MapOf(new Schema.Text(""), action);
    }

    /**
     * Registers the spec of {@link ActionSet}. Empiric's plugin calls it in the spec step, before any data type is bound.
     */
    public static void register(SpecRegistry specs) {
        specs.register(ActionSet.class, new ActionSetSpec());
    }
}
