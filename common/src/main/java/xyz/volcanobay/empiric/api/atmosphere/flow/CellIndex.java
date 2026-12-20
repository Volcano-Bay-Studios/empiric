package xyz.volcanobay.empiric.api.atmosphere.flow;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;

/**
 * Which 2 m cells a set of cells of any size covers, costing a few entries per cell however large the cell is.
 */
@ApiStatus.Internal
public final class CellIndex {

    private static final int LEVELS = Integer.numberOfTrailingZeros(WakeScaling.LARGEST) + 1;

    private final LongOpenHashSet[] leaves = new LongOpenHashSet[LEVELS];
    private final LongOpenHashSet[] touched = new LongOpenHashSet[LEVELS];

    public CellIndex() {
        for (int level = 0; level < LEVELS; level++) {
            leaves[level] = new LongOpenHashSet();
            touched[level] = new LongOpenHashSet();
        }
    }

    public CellIndex(List<FlowCell> fragments) {
        this();
        for (FlowCell fragment : fragments) {
            add(fragment.cellX(), fragment.cellY(), fragment.cellZ(), fragment.span());
        }
    }

    /**
     * Adds a cell by its low corner and size in cells.
     */
    public void add(long x, long y, long z, int span) {
        int level = Integer.numberOfTrailingZeros(span);
        leaves[level].add(CellKeys.key(x, y, z));
        for (int up = level; up < LEVELS; up++) {
            touched[up].add(CellKeys.corner(x, y, z, 1 << up));
        }
    }

    /**
     * Whether any cell shares a 2 m cell with the aligned cube of {@code size} cells around a cell.
     */
    public boolean touches(long x, long y, long z, int size) {
        int level = Integer.numberOfTrailingZeros(size);
        if (touched[level].contains(CellKeys.corner(x, y, z, size))) {
            return true;
        }
        for (int up = level + 1; up < LEVELS; up++) {
            if (leaves[up].contains(CellKeys.corner(x, y, z, 1 << up))) {
                return true;
            }
        }
        return false;
    }

}
