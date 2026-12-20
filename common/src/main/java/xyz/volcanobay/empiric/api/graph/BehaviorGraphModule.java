package xyz.volcanobay.empiric.api.graph;

import xyz.volcanobay.empiric.core.circuit.CompiledCircuit;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.circuit.CircuitLink;
import xyz.volcanobay.empiric.core.circuit.CircuitNode;
import xyz.volcanobay.empiric.core.circuit.Circuit;

import java.util.ArrayList;
import java.util.List;

/**
 * The {@code empiric:behavior} type module, the behavior graph every thing of the prototype runs. Give the graph inline with
 * {@code "nodes"} and {@code "links"}, or name one from {@code data/<namespace>/behaviors/<id>.json} with
 * {@code "ref"}, which wins over the inline graph.
 */
public class BehaviorGraphModule extends Module<TypeAttachment> {

    /**
     * The id of a graph in the {@code behaviors} data type, or empty to use the inline graph.
     */
    @Data
    public String ref = "";
    @Data
    public List<CircuitNode> nodes = new ArrayList<>();
    @Data
    public List<CircuitLink> links = new ArrayList<>();

    private volatile @Nullable CompiledCircuit compiled;
    private volatile int compiledGeneration = -1;

    public static BehaviorGraphModule of(Circuit graph) {
        BehaviorGraphModule module = new BehaviorGraphModule();
        module.nodes = new ArrayList<>(graph.nodes);
        module.links = new ArrayList<>(graph.links);
        return module;
    }

    public static BehaviorGraphModule of(String ref) {
        BehaviorGraphModule module = new BehaviorGraphModule();
        module.ref = ref;
        return module;
    }

    /**
     * @return The graph this type module names or holds, or null if it names one that isn't loaded
     */
    public @Nullable Circuit graph() {
        if (!ref.isEmpty()) {
            return GraphBehaviors.BEHAVIORS.get(ref);
        }
        Circuit graph = new Circuit();
        graph.nodes = nodes;
        graph.links = links;
        return graph;
    }

    /**
     * Compiles the graph the first time it is asked for, and again when behavior data or node types changed since. A graph
     * that doesn't compile gives null, and is logged once unless it is a named graph, which is logged when it loads.
     *
     * @return The compiled graph, or null if it has problems
     */
    public @Nullable CompiledCircuit compiled() {
        int generation = GraphBehaviors.generation();
        if (compiledGeneration != generation) {
            synchronized (this) {
                if (compiledGeneration != generation) {
                    List<String> problems = new ArrayList<>();
                    compiled = GraphBehaviors.compile(this, problems);
                    compiledGeneration = generation;
                    if (ref.isEmpty() || graph() == null) {
                        for (String problem : problems) {
                            Empiric.LOGGER.warn("Problem in behavior graph, {}", problem);
                        }
                    }
                }
            }
        }
        return compiled;
    }
}
