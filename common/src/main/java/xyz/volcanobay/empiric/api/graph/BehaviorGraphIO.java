package xyz.volcanobay.empiric.api.graph;

import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.data.tree.TreeDataBuffer;
import xyz.volcanobay.empiric.core.circuit.Circuit;

/**
 * Turns behavior graphs into data and back, as written in {@code behaviors} files and in the inline form of the
 * {@code empiric:behavior} type module.
 */
public final class BehaviorGraphIO {

    private BehaviorGraphIO() {
    }

    /**
     * Reads a graph from an object with {@code nodes} and {@code links}. A null or empty object gives an empty graph.
     *
     * @throws RuntimeException if the data isn't a graph
     */
    public static Circuit read(DataNode node) {
        if (node == null || node.isNull()) {
            return new Circuit();
        }
        return EmpiricCore.specs().read(TreeDataBuffer.reader(node), Circuit.class, Encoding.KEYED);
    }

    /**
     * @return The graph as an object with {@code nodes} and {@code links}
     */
    public static DataNode write(Circuit graph) {
        TreeDataBuffer writer = TreeDataBuffer.writer();
        EmpiricCore.specs().write(writer, graph, Encoding.KEYED);
        DataNode node = writer.result();
        node.remove(TreeDataBuffer.VERSION_KEY);
        return node;
    }
}
