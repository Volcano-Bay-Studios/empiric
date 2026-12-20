package xyz.volcanobay.empiric.api.atmosphere.flow;

import xyz.volcanobay.empiric.core.spatial.OctreeMasks;

/**
 * Keys for flow cells. A cell is 4³ octs (2 m) and its coordinates are in cells, so cell (1, 0, 0) starts at oct
 * (4, 0, 0). A key packs a cell's coordinates the same way {@link net.minecraft.core.BlockPos#asLong} packs a block's.
 * A larger cell of {@code span} cells a side is keyed by its low corner, which is a multiple of its span.
 */
public final class CellKeys {

    private CellKeys() {
    }

    public static long key(long x, long y, long z) {
        return (x & 0x3FFFFFFL) << 38 | (z & 0x3FFFFFFL) << 12 | y & 0xFFFL;
    }

    public static long x(long key) {
        return key >> 38;
    }

    public static long y(long key) {
        return key << 52 >> 52;
    }

    public static long z(long key) {
        return key << 26 >> 38;
    }

    /**
     * The key of the cell of {@code span} cells a side that holds a cell.
     */
    public static long corner(long x, long y, long z, int span) {
        return key(Math.floorDiv(x, span) * span, Math.floorDiv(y, span) * span, Math.floorDiv(z, span) * span);
    }

    /**
     * The key of the 2 m cell holding an oct.
     */
    public static long ofOct(long octX, long octY, long octZ) {
        return key(Math.floorDiv(octX, 4L), Math.floorDiv(octY, 4L), Math.floorDiv(octZ, 4L));
    }

    /**
     * An oct's bit in the mask of the 2 m cell holding it.
     */
    public static long octBit(long octX, long octY, long octZ) {
        return OctreeMasks.bit((int) Math.floorMod(octX, 4L), (int) Math.floorMod(octY, 4L), (int) Math.floorMod(octZ, 4L));
    }

    /**
     * How far a step in one of the six directions moves along an axis, -1, 0 or 1.
     */
    public static int step(int direction, int axis) {
        if (direction >> 1 != axis) {
            return 0;
        }
        return (direction & 1) == 1 ? 1 : -1;
    }
}
