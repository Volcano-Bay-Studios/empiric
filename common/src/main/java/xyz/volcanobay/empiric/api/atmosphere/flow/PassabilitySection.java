package xyz.volcanobay.empiric.api.atmosphere.flow;

import xyz.volcanobay.empiric.core.spatial.OctreeMasks;

/**
 * Which octs of one chunk section gas can pass through. A snapshot never changes once built, so it is safe to read
 * from any thread. A block change produces a new snapshot instead.
 *
 * <p>The 32³ octs of a section are split into 8³ cells of 4³ octs. Cell {@code c} is {@code cx | cz << 3 | cy << 6},
 * and inside a cell each oct is the bit {@link OctreeMasks#index(int, int, int)}.
 *
 * <p>The open mask holds every oct gas flows through, which is air plus {@link AtmosphereVoxels#POROUS} octs. The
 * porous and seep masks only exist while {@code FlowSystem.SEALING} is subscribed and the section has such octs.
 */
public final class PassabilitySection {

    public static final int CELLS = 512;
    public static final int OCTS = 32 * 32 * 32;

    public static final PassabilitySection UNIFORM_OPEN = new PassabilitySection(null, null, null, true);
    public static final PassabilitySection UNIFORM_SOLID = new PassabilitySection(null, null, null, false);

    private final long[] open;
    private final long[] porous;
    private final long[] seep;
    private final boolean uniformOpen;

    private PassabilitySection(long[] open, long[] porous, long[] seep, boolean uniformOpen) {
        this.open = open;
        this.porous = porous;
        this.seep = seep;
        this.uniformOpen = uniformOpen;
    }

    /**
     * A section with the given open octs and no porous or semi-sealed octs. See {@link #of(long[], long[], long[])}.
     */
    public static PassabilitySection of(long[] open) {
        return of(open, null, null);
    }

    /**
     * A section from one mask per cell. {@code porous} and {@code seep} may be null when the section has none of those
     * octs. Returns a shared uniform section when every oct is plain air or no oct is open or semi-sealed. The arrays are
     * kept, so don't change them afterwards.
     */
    public static PassabilitySection of(long[] open, long[] porous, long[] seep) {
        porous = emptyToNull(porous);
        seep = emptyToNull(seep);
        boolean anyOpen = false;
        boolean allOpen = true;
        for (long mask : open) {
            anyOpen |= mask != 0;
            allOpen &= mask == OctreeMasks.ALL;
        }
        if (allOpen && porous == null) {
            return UNIFORM_OPEN;
        }
        if (!anyOpen && seep == null) {
            return UNIFORM_SOLID;
        }
        return new PassabilitySection(open, porous, seep, false);
    }

    private static long[] emptyToNull(long[] masks) {
        if (masks == null) {
            return null;
        }
        for (long mask : masks) {
            if (mask != 0) {
                return masks;
            }
        }
        return null;
    }

    public static int cell(int cellX, int cellY, int cellZ) {
        return cellX | cellZ << 3 | cellY << 6;
    }

    public boolean isUniform() {
        return open == null;
    }

    public boolean isUniformOpen() {
        return open == null && uniformOpen;
    }

    public boolean isUniformSolid() {
        return open == null && !uniformOpen;
    }

    /**
     * The octs of cell {@code cell} that gas flows through, as an {@link OctreeMasks} mask.
     */
    public long cellMask(int cell) {
        if (open == null) {
            return uniformOpen ? OctreeMasks.ALL : 0;
        }
        return open[cell];
    }

    /**
     * The {@link AtmosphereVoxels#POROUS} octs of a cell. They are also in {@link #cellMask}.
     */
    public long porousMask(int cell) {
        return porous == null ? 0 : porous[cell];
    }

    /**
     * The {@link AtmosphereVoxels#SEEP} octs of a cell. They aren't in {@link #cellMask}.
     */
    public long seepMask(int cell) {
        return seep == null ? 0 : seep[cell];
    }

    public boolean hasPorous() {
        return porous != null;
    }

    public boolean hasSeep() {
        return seep != null;
    }

    /**
     * Whether gas flows through the oct at section-local coordinates (each 0 to 31).
     */
    public boolean isOpen(int x, int y, int z) {
        return (cellMask(cell(x >> 2, y >> 2, z >> 2)) & OctreeMasks.bit(x & 3, y & 3, z & 3)) != 0;
    }

    public boolean isPorous(int x, int y, int z) {
        return (porousMask(cell(x >> 2, y >> 2, z >> 2)) & OctreeMasks.bit(x & 3, y & 3, z & 3)) != 0;
    }

    public boolean isSeep(int x, int y, int z) {
        return (seepMask(cell(x >> 2, y >> 2, z >> 2)) & OctreeMasks.bit(x & 3, y & 3, z & 3)) != 0;
    }

    public int openCount() {
        if (open == null) {
            return uniformOpen ? OCTS : 0;
        }
        int count = 0;
        for (long mask : open) {
            count += Long.bitCount(mask);
        }
        return count;
    }

    /**
     * The memory held by this snapshot's arrays, in bytes. Uniform sections hold none.
     */
    public long memoryBytes() {
        return bytes(open) + bytes(porous) + bytes(seep);
    }

    private static long bytes(long[] masks) {
        return masks == null ? 0 : 16 + masks.length * 8L;
    }
}
