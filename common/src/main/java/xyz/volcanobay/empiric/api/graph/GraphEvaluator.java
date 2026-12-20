package xyz.volcanobay.empiric.api.graph;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.thing.FieldRef;
import xyz.volcanobay.empiric.core.circuit.NodeEvaluator;
import xyz.volcanobay.empiric.core.circuit.NodeRun;

/**
 * What a node type does when a behavior graph runs it, with the thing it runs on. Register one for a node type id with
 * {@link GraphBehaviors#register}. One evaluator serves every node of its type on every thing, so it keeps no state of
 * its own. Anything a node must remember goes through {@link GraphNodeRun#setState}, and any change to the world goes
 * through {@link GraphNodeRun#later}, because server graphs run in parallel.
 */
public interface GraphEvaluator extends NodeEvaluator {

    /**
     * Runs the node. When {@link GraphNodeRun#isActive} is false only the node's outputs are being read, so it must not
     * change state or have effects.
     */
    void evaluate(GraphNodeRun run);

    @Override
    default void evaluate(NodeRun run) {
        evaluate((GraphNodeRun) run);
    }

    /**
     * @param prepared What {@link #prepare} gave
     * @return The field of the thing whose changes run this node, or null
     */
    default @Nullable FieldRef watchedField(@Nullable Object prepared) {
        return null;
    }

    @Override
    default Object watched(Object prepared) {
        return watchedField(prepared);
    }
}
