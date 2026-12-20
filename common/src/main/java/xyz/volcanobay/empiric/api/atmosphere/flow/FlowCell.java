package xyz.volcanobay.empiric.api.atmosphere.flow;

/**
 * One cell of a room's or a wake's flow field. The members of one 4³-oct cell that connect inside it, or a larger
 * cell of fully open air.
 *
 * @param cellX The low corner, in cells of 4 octs each
 * @param mask  The members, one bit per oct as {@code OctreeMasks} numbers them, all set for a larger cell
 * @param span  How many 4-oct cells the cell spans on each axis, a power of 2 up to {@link WakeScaling#LARGEST}, aligned to that size
 */
public record FlowCell(long cellX, long cellY, long cellZ, long mask, int span) {

    public FlowCell(long cellX, long cellY, long cellZ, long mask) {
        this(cellX, cellY, cellZ, mask, 1);
    }
}
