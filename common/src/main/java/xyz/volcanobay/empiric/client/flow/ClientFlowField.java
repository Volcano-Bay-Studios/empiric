package xyz.volcanobay.empiric.client.flow;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.util.RandomSource;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.atmosphere.flow.CellKeys;
import xyz.volcanobay.empiric.networking.packet.FlowFieldS2CPacket;

import java.util.ArrayList;
import java.util.List;

/**
 * The gas velocity and open octs of the flow cells near the player, as the server last sent them, for things that move
 * with the gas on the client. Positions are in blocks and velocities in m/s.
 *
 * <p>An oct inside a sent cell is open when one of the cell's pockets has it. Anywhere else the gas isn't simulated, and
 * the {@link Solid} test given at construction decides what blocks movement there.
 */
public final class ClientFlowField {

    private static final int UPDATE_TICKS = 5;
    private static final double MAX_STEP = 0.25;
    private static final double EDGE = 1.0E-4;
    private static final int LARGEST = 16;

    private final Long2ObjectOpenHashMap<Pocket[]> cells = new Long2ObjectOpenHashMap<>();
    private final Solid solid;
    private int age;

    public ClientFlowField(Solid solid) {
        this.solid = solid;
    }

    /**
     * Replaces the cells with a new update. Velocities blend from what was shown into the new ones over a few ticks.
     */
    public void update(List<FlowFieldS2CPacket.Cell> update) {
        float t = blend();
        Long2ObjectOpenHashMap<List<Pocket>> next = new Long2ObjectOpenHashMap<>();
        for (FlowFieldS2CPacket.Cell cell : update) {
            long key = CellKeys.key(Math.floorDiv(cell.x(), 4L), Math.floorDiv(cell.y(), 4L), Math.floorDiv(cell.z(), 4L));
            Pocket pocket = new Pocket(cell.x(), cell.y(), cell.z(), cell.mask(), cell.span());
            pocket.opening = cell.opening();
            Pocket old = find(cells.get(key), cell.mask(), cell.span());
            if (old == null) {
                old = pocketAt(pocket.center.x, pocket.center.y, pocket.center.z);
            }
            if (old == null) {
                pocket.from.set(cell.vx(), cell.vy(), cell.vz());
            } else {
                old.from.lerp(old.to, t, pocket.from);
            }
            pocket.to.set(cell.vx(), cell.vy(), cell.vz());
            next.computeIfAbsent(key, ignored -> new ArrayList<>()).add(pocket);
        }
        cells.clear();
        for (Long2ObjectOpenHashMap.Entry<List<Pocket>> entry : next.long2ObjectEntrySet()) {
            cells.put(entry.getLongKey(), entry.getValue().toArray(Pocket[]::new));
        }
        age = 0;
    }

    public void clear() {
        cells.clear();
        age = 0;
    }

    public boolean isEmpty() {
        return cells.isEmpty();
    }

    public void tick() {
        if (age < UPDATE_TICKS) {
            age++;
        }
    }

    /**
     * Whether a position is in a sent cell with an opening, such as a vent or a fan, taking gas out of it.
     */
    public boolean hasOpening(Vector3dc pos) {
        Pocket pocket = pocketAt(pos.x(), pos.y(), pos.z());
        return pocket != null && pocket.opening;
    }

    /**
     * Whether a position is in the open air of a sent cell.
     */
    public boolean contains(Vector3dc pos) {
        return pocketAt(pos.x(), pos.y(), pos.z()) != null;
    }

    /**
     * The gas velocity at a position, blended between the nearest cells without blending through walls.
     *
     * @return false, leaving {@code out} unchanged, when the position isn't in a sent cell's open air
     */
    public boolean sample(Vector3dc pos, Vector3d out) {
        Pocket own = pocketAt(pos.x(), pos.y(), pos.z());
        if (own == null) {
            return false;
        }
        float t = blend();
        double gx = pos.x() / 2 - 0.5;
        double gy = pos.y() / 2 - 0.5;
        double gz = pos.z() / 2 - 0.5;
        long baseX = (long) Math.floor(gx);
        long baseY = (long) Math.floor(gy);
        long baseZ = (long) Math.floor(gz);
        double fx = gx - baseX;
        double fy = gy - baseY;
        double fz = gz - baseZ;
        Vector3f velocity = new Vector3f();
        double sumX = 0;
        double sumY = 0;
        double sumZ = 0;
        double total = 0;
        for (int corner = 0; corner < 8; corner++) {
            int dx = corner & 1;
            int dy = corner >> 1 & 1;
            int dz = corner >> 2 & 1;
            long cellX = baseX + dx;
            long cellY = baseY + dy;
            long cellZ = baseZ + dz;
            Pocket pocket = own.covers(cellX, cellY, cellZ) ? own : nearest(cellX, cellY, cellZ, pos);
            if (pocket == null) {
                continue;
            }
            double weight = (dx == 1 ? fx : 1 - fx) * (dy == 1 ? fy : 1 - fy) * (dz == 1 ? fz : 1 - fz);
            pocket.from.lerp(pocket.to, t, velocity);
            sumX += velocity.x * weight;
            sumY += velocity.y * weight;
            sumZ += velocity.z * weight;
            total += weight;
        }
        if (total <= 1.0E-9) {
            own.from.lerp(own.to, t, velocity);
            out.set(velocity.x, velocity.y, velocity.z);
            return true;
        }
        out.set(sumX / total, sumY / total, sumZ / total);
        return true;
    }

    /**
     * Cuts a move from {@code pos} so it stops at the first closed oct on each axis, moving one axis at a time in steps
     * of at most a quarter block. An axis that hits something stays stopped for the rest of the move, while the others
     * carry on, so a point blown into a floor slides along it.
     *
     * @param displacement the move in blocks, replaced by the part that can be made
     */
    public void clip(Vector3dc pos, Vector3d displacement) {
        double longest = Math.max(Math.abs(displacement.x), Math.max(Math.abs(displacement.y), Math.abs(displacement.z)));
        if (longest == 0) {
            return;
        }
        int steps = Math.max(1, (int) Math.ceil(longest / MAX_STEP));
        double stepX = displacement.x / steps;
        double stepY = displacement.y / steps;
        double stepZ = displacement.z / steps;
        double x = pos.x();
        double y = pos.y();
        double z = pos.z();
        boolean stoppedX = stepX == 0;
        boolean stoppedY = stepY == 0;
        boolean stoppedZ = stepZ == 0;
        for (int step = 0; step < steps; step++) {
            if (!stoppedX) {
                if (passable(x + stepX, y, z)) {
                    x += stepX;
                } else {
                    x = face(x, stepX);
                    stoppedX = true;
                }
            }
            if (!stoppedY) {
                if (passable(x, y + stepY, z)) {
                    y += stepY;
                } else {
                    y = face(y, stepY);
                    stoppedY = true;
                }
            }
            if (!stoppedZ) {
                if (passable(x, y, z + stepZ)) {
                    z += stepZ;
                } else {
                    z = face(z, stepZ);
                    stoppedZ = true;
                }
            }
        }
        displacement.set(x - pos.x(), y - pos.y(), z - pos.z());
    }

    /**
     * Whether a point can be moved into, which is any open oct of a sent cell or, outside the sent cells, whatever isn't solid.
     */
    public boolean passable(double x, double y, double z) {
        long octX = (long) Math.floor(x * 2);
        long octY = (long) Math.floor(y * 2);
        long octZ = (long) Math.floor(z * 2);
        if (find(octX, octY, octZ) != null) {
            return true;
        }
        return !sent(Math.floorDiv(octX, 4L), Math.floorDiv(octY, 4L), Math.floorDiv(octZ, 4L)) && !solid.isSolid(x, y, z);
    }

    /**
     * A random point inside a random open oct of a sent cell whose gas moves at least {@code minSpeed} m/s, within
     * {@code range} blocks of {@code around} on each axis.
     *
     * @return false when there's no such cell
     */
    public boolean randomPoint(Vector3dc around, double range, double minSpeed, RandomSource random, Vector3d out) {
        float t = blend();
        Vector3f velocity = new Vector3f();
        List<Pocket> candidates = new ArrayList<>();
        long total = 0;
        for (Pocket[] pockets : cells.values()) {
            for (Pocket pocket : pockets) {
                double reach = range + (pocket.span > 1 ? pocket.span : 0);
                if (Math.abs(pocket.center.x - around.x()) > reach || Math.abs(pocket.center.y - around.y()) > reach || Math.abs(pocket.center.z - around.z()) > reach) {
                    continue;
                }
                if (pocket.from.lerp(pocket.to, t, velocity).length() >= minSpeed) {
                    candidates.add(pocket);
                    total += pocket.octs();
                }
            }
        }
        if (candidates.isEmpty()) {
            return false;
        }
        long pickOct = random.nextLong() >>> 1;
        pickOct %= total;
        Pocket pocket = candidates.getLast();
        for (Pocket candidate : candidates) {
            pickOct -= candidate.octs();
            if (pickOct < 0) {
                pocket = candidate;
                break;
            }
        }
        if (pocket.span > 1) {
            double width = pocket.span * 2.0;
            out.set(clamp(pocket.x * 0.5 + random.nextDouble() * width, pocket.x * 0.5, width, around.x(), range),
                    clamp(pocket.y * 0.5 + random.nextDouble() * width, pocket.y * 0.5, width, around.y(), range),
                    clamp(pocket.z * 0.5 + random.nextDouble() * width, pocket.z * 0.5, width, around.z(), range));
            return true;
        }
        int pick = random.nextInt(Long.bitCount(pocket.mask));
        long bits = pocket.mask;
        for (int i = 0; i < pick; i++) {
            bits &= bits - 1;
        }
        int bit = Long.numberOfTrailingZeros(bits);
        out.set((pocket.x + (bit & 3) + random.nextDouble()) * 0.5, (pocket.y + (bit >> 4) + random.nextDouble()) * 0.5, (pocket.z + (bit >> 2 & 3) + random.nextDouble()) * 0.5);
        return true;
    }

    private static double clamp(double value, double low, double width, double around, double range) {
        double min = Math.max(low, around - range);
        double max = Math.min(low + width - EDGE, around + range);
        return Math.max(min, Math.min(max, value));
    }

    private float blend() {
        return Math.min(1f, age / (float) UPDATE_TICKS);
    }

    private Pocket pocketAt(double x, double y, double z) {
        return find((long) Math.floor(x * 2), (long) Math.floor(y * 2), (long) Math.floor(z * 2));
    }

    private Pocket find(long octX, long octY, long octZ) {
        long cellX = Math.floorDiv(octX, 4L);
        long cellY = Math.floorDiv(octY, 4L);
        long cellZ = Math.floorDiv(octZ, 4L);
        long bit = CellKeys.octBit(octX, octY, octZ);
        for (int span = 1; span <= LARGEST; span *= 2) {
            Pocket[] pockets = cells.get(CellKeys.corner(cellX, cellY, cellZ, span));
            if (pockets == null) {
                continue;
            }
            for (Pocket pocket : pockets) {
                if (pocket.span == span && (pocket.mask & bit) != 0) {
                    return pocket;
                }
            }
        }
        return null;
    }

    private boolean sent(long cellX, long cellY, long cellZ) {
        for (int span = 1; span <= LARGEST; span *= 2) {
            Pocket[] pockets = cells.get(CellKeys.corner(cellX, cellY, cellZ, span));
            if (pockets == null) {
                continue;
            }
            for (Pocket pocket : pockets) {
                if (pocket.span == span) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Pocket find(Pocket[] pockets, long mask, int span) {
        if (pockets == null) {
            return null;
        }
        for (Pocket pocket : pockets) {
            if (pocket.mask == mask && pocket.span == span) {
                return pocket;
            }
        }
        return null;
    }

    private Pocket nearest(long cellX, long cellY, long cellZ, Vector3dc pos) {
        for (int span = 1; span <= LARGEST; span *= 2) {
            Pocket[] pockets = cells.get(CellKeys.corner(cellX, cellY, cellZ, span));
            if (pockets == null) {
                continue;
            }
            Pocket best = null;
            double bestDistance = Double.MAX_VALUE;
            for (Pocket pocket : pockets) {
                double distance = pocket.center.distanceSquared(pos);
                if (pocket.span == span && distance < bestDistance) {
                    best = pocket;
                    bestDistance = distance;
                }
            }
            if (best != null) {
                return best;
            }
        }
        return null;
    }

    private static double face(double coordinate, double step) {
        if (step > 0) {
            return (Math.floor(coordinate * 2) + 1) * 0.5 - EDGE;
        }
        return Math.floor(coordinate * 2) * 0.5 + EDGE;
    }

    /**
     * What blocks movement outside the sent cells.
     */
    @FunctionalInterface
    public interface Solid {

        boolean isSolid(double x, double y, double z);
    }

    private static final class Pocket {

        private final long x;
        private final long y;
        private final long z;
        private final long mask;
        private final int span;
        private final Vector3d center = new Vector3d();
        private final Vector3f from = new Vector3f();
        private final Vector3f to = new Vector3f();
        private boolean opening;

        private Pocket(long x, long y, long z, long mask, int span) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.mask = mask;
            this.span = span;
            double sumX = 0;
            double sumY = 0;
            double sumZ = 0;
            long bits = mask;
            while (bits != 0) {
                int bit = Long.numberOfTrailingZeros(bits);
                bits &= bits - 1;
                sumX += bit & 3;
                sumY += bit >> 4;
                sumZ += bit >> 2 & 3;
            }
            int count = Math.max(1, Long.bitCount(mask));
            center.set((x + (sumX / count + 0.5) * span) * 0.5, (y + (sumY / count + 0.5) * span) * 0.5, (z + (sumZ / count + 0.5) * span) * 0.5);
        }

        private boolean covers(long cellX, long cellY, long cellZ) {
            long lowX = Math.floorDiv(x, 4L);
            long lowY = Math.floorDiv(y, 4L);
            long lowZ = Math.floorDiv(z, 4L);
            return cellX >= lowX && cellX < lowX + span && cellY >= lowY && cellY < lowY + span && cellZ >= lowZ && cellZ < lowZ + span;
        }

        private long octs() {
            return (long) Long.bitCount(mask) * span * span * span;
        }
    }
}
