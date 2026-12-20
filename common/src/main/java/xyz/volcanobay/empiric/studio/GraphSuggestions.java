package xyz.volcanobay.empiric.studio;

import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.api.thing.ModuleFields;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.layout.FieldLayout;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.module.ModuleType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Lists of the values behavior graph nodes can name, for editors to suggest while someone types.
 */
public final class GraphSuggestions {

    private static final Map<String, Function<DataNode, List<String>>> SOURCES = new LinkedHashMap<>();

    private GraphSuggestions() {
    }

    /**
     * Makes the events a type module names show up in {@link #events}. Sources are asked in registration order, after the
     * built-in events and before the ones the graph fires. Call it during mod setup.
     *
     * @param moduleId The id of the type module
     * @param source   Gets the module's data from the prototype and returns the event names it adds
     */
    public static synchronized void eventSource(String moduleId, Function<DataNode, List<String>> source) {
        SOURCES.put(moduleId, source);
    }

    private static synchronized List<Map.Entry<String, Function<DataNode, List<String>>>> sources() {
        return new ArrayList<>(SOURCES.entrySet());
    }

    /**
     * Every field a field_in or field_out node can use, as {@code module.field} references with the field's kind
     * ({@code bool}, {@code number} or {@code text}).
     *
     * @param preferred Module type ids whose fields come first, such as the modules of the prototype being edited
     * @return The references in suggestion order, each with its kind
     */
    public static Map<String, String> fields(Collection<String> preferred) {
        Map<String, String> found = new LinkedHashMap<>();
        Set<String> order = new LinkedHashSet<>(preferred);
        for (ModuleType<?, ?> type : EmpiricCore.modules().types()) {
            order.add(type.id());
        }
        for (String moduleId : order) {
            ModuleType<?, ?> type = EmpiricCore.modules().type(moduleId);
            if (type == null) {
                continue;
            }
            for (FieldLayout layout : type.spec().layout().fields()) {
                String kind = ModuleFields.kind(moduleId, layout.id());
                if (kind != null) {
                    found.put(moduleId + "." + layout.id(), kind);
                }
            }
        }
        return found;
    }

    /**
     * The event names an event_in or event_out node of a graph can use. These are the built-in ones, a
     * events registered with {@link #eventSource}, such as {@code control:<id>} for each control in the prototype's
     * {@code empiric:controls} module and {@code action:<id>} for each action in its {@code empiric:actions} module, and
     * the events that event_out nodes of the graph fire.
     *
     * @param modules The {@code modules} object of the prototype, or null
     * @param graph  The graph as data with {@code nodes}, or null
     */
    public static List<String> events(DataNode modules, DataNode graph) {
        Set<String> names = new LinkedHashSet<>(GraphBehaviors.EVENTS);
        if (modules != null && modules.isObject()) {
            for (Map.Entry<String, Function<DataNode, List<String>>> source : sources()) {
                DataNode node = modules.get(source.getKey());
                if (node != null) {
                    names.addAll(source.getValue().apply(node));
                }
            }
        }
        names.addAll(firedEvents(graph));
        return new ArrayList<>(names);
    }

    /**
     * The event names the event_out nodes of a graph fire, in node order.
     */
    public static List<String> firedEvents(DataNode graph) {
        List<String> names = new ArrayList<>();
        DataNode nodes = graph != null && graph.isObject() ? graph.get("nodes") : null;
        if (nodes == null || !nodes.isArray()) {
            return names;
        }
        for (DataNode node : nodes.elements()) {
            if (!node.isObject() || !node.getString("type", "").equals("event_out")) {
                continue;
            }
            DataNode values = node.get("values");
            String event = values != null && values.isObject() ? values.getString("event", "") : "";
            if (!event.isEmpty() && !names.contains(event)) {
                names.add(event);
            }
        }
        return names;
    }
}
