package xyz.volcanobay.empiric.api.graph;

import xyz.volcanobay.empiric.core.circuit.CircuitNode;
import xyz.volcanobay.empiric.core.circuit.Circuit;

import java.util.Map;

/**
 * Builds the graph that makes one field follow another through a {@code map} node, such as a model state that follows
 * a switch. It is a {@code field_in} node, a {@code map} node and a {@code field_out} node, linked in a row.
 * <p>
 * The {@code map} node holds one setting per input value, named {@link #CASE} and the value as text, such as
 * {@code case.true}, whose setting is what comes out. {@link #DEFAULT} is what comes out for any other value.
 */
public final class FollowField {

    public static final String CASE = "case.";
    public static final String DEFAULT = "default";

    private static final float GAP = 200;
    private static final float ROW = 120;

    private FollowField() {
    }

    /**
     * Adds the three nodes to a graph, below what it already has.
     *
     * @param from     the field to read, as {@code namespace:module.field}
     * @param outcomes what comes out of the map for each value of the field as text
     * @param fallback what comes out for a value that {@code outcomes} lacks
     * @param to       the field to write, as {@code namespace:module.field}, such as {@code empiric:model_state.state}
     */
    public static void add(Circuit graph, String from, Map<String, String> outcomes, String fallback, String to) {
        float y = 0;
        for (CircuitNode node : graph.nodes) {
            y = Math.max(y, node.y + ROW);
        }
        CircuitNode in = graph.add("field_in", 0, y);
        in.set("field", from);
        CircuitNode map = graph.add("map", GAP, y);
        for (Map.Entry<String, String> outcome : outcomes.entrySet()) {
            map.set(CASE + outcome.getKey(), outcome.getValue());
        }
        map.set(DEFAULT, fallback);
        CircuitNode out = graph.add("field_out", GAP * 2, y);
        out.set("field", to);
        graph.connect(in.id, "value", map.id, "in");
        graph.connect(map.id, "out", out.id, "in");
    }
}
