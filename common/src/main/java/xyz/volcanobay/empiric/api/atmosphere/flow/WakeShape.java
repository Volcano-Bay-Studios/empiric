package xyz.volcanobay.empiric.api.atmosphere.flow;

import org.jetbrains.annotations.ApiStatus;

import java.util.List;

/**
 * The cells of an outdoor wake and the faces where it meets the rest of the open air, taken from the world on the main
 * thread.
 *
 * @param fragments Each cell, a fragment of the open air
 * @param open      How many octs of each cell gas has, less than its member count where blocks are porous
 * @param edges     Faces from a cell to open air left out of the wake
 */
@ApiStatus.Internal
public record WakeShape(List<FlowCell> fragments, double[] open, List<Edge> edges) {

    /**
     * @param fragment  The index of the wake's cell
     * @param direction The {@code OctreeMasks} direction from the cell to the air outside the wake
     * @param octs      How many oct faces the two share
     */
    public record Edge(int fragment, int direction, int octs) {
    }

    /**
     * Whether two shapes cover the same cells.
     */
    public boolean sameCells(WakeShape other) {
        return fragments.equals(other.fragments);
    }
}
