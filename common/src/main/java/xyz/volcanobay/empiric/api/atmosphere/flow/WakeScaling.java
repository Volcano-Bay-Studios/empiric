package xyz.volcanobay.empiric.api.atmosphere.flow;

import it.unimi.dsi.fastutil.longs.*;
import org.jetbrains.annotations.ApiStatus;
import xyz.volcanobay.empiric.core.spatial.OctreeMasks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.LongConsumer;

/**
 * Picks the size of a wake's cells. Open air is claimed in whole 8 m groups where it can be, and only air near blocks is
 * looked at block by block. Fully open air starts in the largest cells that fit, then the cells with the fastest and
 * most sheared wind split until the cell budget runs out, so detail follows a stream along its length and calm air stays
 * coarse. Cells beside each other differ by at most one size.
 */
@ApiStatus.Internal
public final class WakeScaling {

    /**
     * A cell splits while its wind speed plus the difference from its neighbours' wind is more than this in m/s.
     */
    public static final double REFINE_CHANGE = 0.5;
    /**
     * The largest cell, in 2 m blocks per axis.
     */
    public static final int LARGEST = 16;
    /**
     * The size in blocks of the groups a wake claims open air by.
     */
    public static final int GROUP = 4;
    /**
     * The share of a wake's cell budget refining may fill. The rest stays free, so air past the stream's front can
     * still join at the next fit instead of finding the budget already spent on detail.
     */
    public static final double REFINE_SHARE = 0.75;

    private static final double HOLD = 2;
    private static final int FULL_OCTS = 64;
    private static final int GROUP_BLOCKS = GROUP * GROUP * GROUP;
    private static final int GROUP_FACE_OCTS = GROUP * GROUP * 16;
    private static final int SPLIT_COST = 7;
    private static final int[] DIRECTIONS = {OctreeMasks.NX, OctreeMasks.PX, OctreeMasks.NY, OctreeMasks.PY, OctreeMasks.NZ, OctreeMasks.PZ};

    private WakeScaling() {
    }

    /**
     * The open air a wake's shape is fitted to. Read on the builder thread.
     */
    public interface Air {

        /**
         * Visits the member mask of each open fragment of a block.
         */
        void forEachOpen(long x, long y, long z, LongConsumer visitor);

        /**
         * How many octs of a fragment hold gas.
         */
        double openOcts(long x, long y, long z, long mask);

        /**
         * Whether every oct of the group with this low corner is plain open air.
         */
        boolean wholeGroup(long x, long y, long z);
    }

    /**
     * How much detail the air of a running wake needs, kept per cell and summed up the sizes, so asking about a region
     * doesn't walk its blocks.
     */
    public static final class Detail {

        private static final int LEVELS = Integer.numberOfTrailingZeros(LARGEST) + 1;

        private final Long2DoubleOpenHashMap[] at = new Long2DoubleOpenHashMap[LEVELS];
        private final Long2DoubleOpenHashMap[] below = new Long2DoubleOpenHashMap[LEVELS];

        public Detail() {
            for (int level = 0; level < LEVELS; level++) {
                at[level] = new Long2DoubleOpenHashMap();
                below[level] = new Long2DoubleOpenHashMap();
            }
        }

        /**
         * Notes a cell's wind speed plus change in m/s.
         */
        public void add(long x, long y, long z, int span, double busy) {
            int level = Integer.numberOfTrailingZeros(span);
            long own = CellKeys.key(x, y, z);
            at[level].put(own, Math.max(at[level].get(own), busy));
            for (int up = level + 1; up < LEVELS; up++) {
                int size = 1 << up;
                long tile = CellKeys.key(Math.floorDiv(x, size) * size, Math.floorDiv(y, size) * size, Math.floorDiv(z, size) * size);
                below[up].put(tile, Math.max(below[up].get(tile), busy));
            }
        }

        /**
         * The most detail any air in an aligned cube needs.
         */
        public double most(long x, long y, long z, int span) {
            long corner = CellKeys.key(x, y, z);
            int level = Integer.numberOfTrailingZeros(span);
            double most = Math.max(at[level].get(corner), below[level].get(corner));
            for (int up = level + 1; up < LEVELS; up++) {
                most = Math.max(most, at[up].get(low(corner, 1 << up)));
            }
            return most;
        }

        private void offer(PriorityQueue<Leaf> queue, long corner, int span) {
            int level = Integer.numberOfTrailingZeros(span);
            double same = at[level].get(corner);
            double finer = below[level].get(corner);
            double most = Math.max(same, finer);
            double held = Math.max(same, finer * HOLD);
            for (int up = level + 1; up < LEVELS; up++) {
                double larger = at[up].get(low(corner, 1 << up));
                most = Math.max(most, larger);
                held = Math.max(held, larger);
            }
            if (held >= REFINE_CHANGE) {
                queue.add(new Leaf(corner, span, most * span));
            }
        }
    }

    /**
     * The shape of a wake's open air, in cells of several sizes.
     *
     * @param seeds    The cells the wake should hold. The air connected to them in their 8 m groups joins them.
     * @param limit    The most cells the result may have. Refining stops at {@link #REFINE_SHARE} of it.
     * @param maxCover The most blocks of air to try to cover. Less is covered when that can't fit the limit.
     */
    public static WakeShape fit(Air air, List<FlowCell> seeds, Detail detail, int limit, int maxCover) {
        LongOpenHashSet groups = groups(seeds);
        int cover = Math.max(limit, maxCover);
        while (true) {
            Claims claims = new Claims(air, groups, cover);
            claims.flood(seeds);
            WakeShape shape = scale(air, claims, detail, limit);
            if (shape != null) {
                return shape;
            }
            cover = Math.max(limit, cover * 3 / 4);
        }
    }

    private static LongOpenHashSet groups(List<FlowCell> seeds) {
        LongOpenHashSet groups = new LongOpenHashSet();
        for (FlowCell seed : seeds) {
            long fromX = Math.floorDiv(seed.cellX(), GROUP) * GROUP;
            long fromY = Math.floorDiv(seed.cellY(), GROUP) * GROUP;
            long fromZ = Math.floorDiv(seed.cellZ(), GROUP) * GROUP;
            for (long x = fromX; x < seed.cellX() + seed.span(); x += GROUP) {
                for (long y = fromY; y < seed.cellY() + seed.span(); y += GROUP) {
                    for (long z = fromZ; z < seed.cellZ() + seed.span(); z += GROUP) {
                        groups.add(CellKeys.key(x, y, z));
                    }
                }
            }
        }
        return groups;
    }

    private static WakeShape scale(Air air, Claims claims, Detail detail, int limit) {
        Long2ByteOpenHashMap leaves = new Long2ByteOpenHashMap();
        Long2ObjectOpenHashMap<LongArrayList> partMasks = new Long2ObjectOpenHashMap<>();
        LongOpenHashSet fullBlocks = new LongOpenHashSet();
        LongOpenHashSet partGroups = new LongOpenHashSet();
        List<Placed> placed = new ArrayList<>();
        int cells = 0;
        for (FlowCell part : claims.parts) {
            long block = CellKeys.key(part.cellX(), part.cellY(), part.cellZ());
            partGroups.add(low(block, GROUP));
            double open = air.openOcts(part.cellX(), part.cellY(), part.cellZ(), part.mask());
            if (part.mask() == -1L && open >= FULL_OCTS) {
                fullBlocks.add(block);
            } else {
                leaves.put(block, (byte) 1);
                partMasks.computeIfAbsent(block, key -> new LongArrayList()).add(part.mask());
                placed.add(new Placed(part, open));
                cells++;
            }
        }
        cells += mergeBlocks(fullBlocks, leaves);
        cells += mergeGroups(claims.whole, leaves);
        cells += grade(leaves);
        if (cells > limit) {
            return null;
        }
        refine(leaves, detail, cells, Math.max(cells, (int) (limit * REFINE_SHARE)));
        for (Long2ByteMap.Entry leaf : leaves.long2ByteEntrySet()) {
            long key = leaf.getLongKey();
            int span = leaf.getByteValue();
            if (span > 1 || !partMasks.containsKey(key)) {
                placed.add(new Placed(new FlowCell(CellKeys.x(key), CellKeys.y(key), CellKeys.z(key), -1L, span), (double) FULL_OCTS * span * span * span));
            }
        }
        placed.sort(Comparator.<Placed>comparingLong(entry -> entry.fragment.cellX())
                .thenComparingLong(entry -> entry.fragment.cellY())
                .thenComparingLong(entry -> entry.fragment.cellZ())
                .thenComparingLong(entry -> entry.fragment.mask())
                .thenComparingInt(entry -> entry.fragment.span()));
        List<FlowCell> fragments = new ArrayList<>(placed.size());
        double[] open = new double[placed.size()];
        for (int i = 0; i < open.length; i++) {
            fragments.add(placed.get(i).fragment);
            open[i] = placed.get(i).open;
        }
        return new WakeShape(fragments, open, edges(air, fragments, leaves, partMasks, partGroups));
    }

    private static int mergeBlocks(LongOpenHashSet full, Long2ByteOpenHashMap leaves) {
        Long2IntOpenHashMap pairs = new Long2IntOpenHashMap();
        for (long key : full) {
            pairs.addTo(low(key, 2), 1);
        }
        int cells = 0;
        for (long key : full) {
            long corner = low(key, 2);
            if (pairs.get(corner) == 8) {
                if (leaves.put(corner, (byte) 2) == 0) {
                    cells++;
                }
            } else {
                leaves.put(key, (byte) 1);
                cells++;
            }
        }
        return cells;
    }

    private static int mergeGroups(LongOpenHashSet whole, Long2ByteOpenHashMap leaves) {
        LongOpenHashSet eights = complete(whole, 8);
        LongOpenHashSet sixteens = complete(eights, LARGEST);
        int cells = 0;
        for (long key : whole) {
            long eight = low(key, 8);
            long sixteen = low(key, LARGEST);
            long corner = sixteens.contains(sixteen) ? sixteen : eights.contains(eight) ? eight : key;
            int span = corner == key && !eights.contains(eight) ? GROUP : sixteens.contains(sixteen) ? LARGEST : 8;
            if (leaves.put(corner, (byte) span) == 0) {
                cells++;
            }
        }
        return cells;
    }

    private static LongOpenHashSet complete(LongOpenHashSet children, int span) {
        Long2IntOpenHashMap counts = new Long2IntOpenHashMap();
        for (long key : children) {
            counts.addTo(low(key, span), 1);
        }
        LongOpenHashSet parents = new LongOpenHashSet();
        for (Long2IntMap.Entry entry : counts.long2IntEntrySet()) {
            if (entry.getIntValue() == 8) {
                parents.add(entry.getLongKey());
            }
        }
        return parents;
    }

    /**
     * Splits cells until none is beside one less than half its size, and returns how many cells that added.
     */
    private static int grade(Long2ByteOpenHashMap leaves) {
        int added = 0;
        boolean changed = true;
        while (changed) {
            changed = false;
            for (long corner : leaves.keySet().toLongArray()) {
                int span = leaves.get(corner);
                if (span >= GROUP && besideFiner(leaves, corner, span)) {
                    split(leaves, corner, span / 2);
                    added += SPLIT_COST;
                    changed = true;
                }
            }
        }
        return added;
    }

    private static void refine(Long2ByteOpenHashMap leaves, Detail detail, int start, int limit) {
        int cells = start;
        PriorityQueue<Leaf> queue = new PriorityQueue<>(Comparator.comparingDouble(Leaf::score).reversed());
        for (Long2ByteMap.Entry leaf : leaves.long2ByteEntrySet()) {
            if (leaf.getByteValue() > 1) {
                detail.offer(queue, leaf.getLongKey(), leaf.getByteValue());
            }
        }
        LongOpenHashSet splits = new LongOpenHashSet();
        while (!queue.isEmpty()) {
            Leaf next = queue.poll();
            if (leaves.get(next.key) != next.span) {
                continue;
            }
            splits.clear();
            planSplit(leaves, next.key, splits);
            if (cells + SPLIT_COST * splits.size() > limit) {
                continue;
            }
            for (long key : splits) {
                int child = leaves.get(key) / 2;
                split(leaves, key, child);
                cells += SPLIT_COST;
                if (child > 1) {
                    for (int corner = 0; corner < 8; corner++) {
                        long at = CellKeys.key(CellKeys.x(key) + (corner & 1) * child, CellKeys.y(key) + (corner >> 1 & 1) * child, CellKeys.z(key) + (corner >> 2 & 1) * child);
                        detail.offer(queue, at, child);
                    }
                }
            }
        }
    }

    /**
     * Adds a cell and every neighbour that would end up more than one size larger than its halves.
     */
    private static void planSplit(Long2ByteOpenHashMap leaves, long corner, LongOpenHashSet splits) {
        if (!splits.add(corner)) {
            return;
        }
        int span = leaves.get(corner);
        for (int axis = 0; axis < 3; axis++) {
            for (int side = 0; side < 2; side++) {
                long beside = beside(corner, axis, side == 0 ? -1 : span, 0, 0);
                int other = leafAt(leaves, CellKeys.x(beside), CellKeys.y(beside), CellKeys.z(beside));
                if (other > span) {
                    planSplit(leaves, low(beside, other), splits);
                }
            }
        }
    }

    private static boolean besideFiner(Long2ByteOpenHashMap leaves, long corner, int span) {
        int step = Math.max(1, span / 4);
        for (int axis = 0; axis < 3; axis++) {
            for (int side = 0; side < 2; side++) {
                int across = side == 0 ? -1 : span;
                for (int u = 0; u < span; u += step) {
                    for (int v = 0; v < span; v += step) {
                        long beside = beside(corner, axis, across, u, v);
                        int other = leafAt(leaves, CellKeys.x(beside), CellKeys.y(beside), CellKeys.z(beside));
                        if (other != 0 && other < span / 2) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static List<WakeShape.Edge> edges(Air air, List<FlowCell> cells, Long2ByteOpenHashMap leaves, Long2ObjectOpenHashMap<LongArrayList> partMasks, LongOpenHashSet partGroups) {
        List<WakeShape.Edge> edges = new ArrayList<>();
        for (int i = 0; i < cells.size(); i++) {
            FlowCell cell = cells.get(i);
            int index = i;
            for (int direction : DIRECTIONS) {
                int span = cell.span();
                long x = cell.cellX() + (long) CellKeys.step(direction, 0) * span;
                long y = cell.cellY() + (long) CellKeys.step(direction, 1) * span;
                long z = cell.cellZ() + (long) CellKeys.step(direction, 2) * span;
                if (span > 1) {
                    int octs = exposed(air, leaves, partMasks, partGroups, x, y, z, span, direction);
                    if (octs > 0) {
                        edges.add(new WakeShape.Edge(index, direction, octs));
                    }
                    continue;
                }
                long plane = OctreeMasks.facePlane(cell.mask(), direction);
                if (plane == 0) {
                    continue;
                }
                int opposite = OctreeMasks.opposite(direction);
                air.forEachOpen(x, y, z, mask -> {
                    int shared = Long.bitCount(plane & OctreeMasks.facePlane(mask, opposite));
                    if (shared > 0 && !claimed(leaves, partMasks, x, y, z, mask)) {
                        edges.add(new WakeShape.Edge(index, direction, shared));
                    }
                });
            }
        }
        return edges;
    }

    /**
     * How many oct faces on the near side of a cube, entered going in {@code direction}, open onto air the wake left out.
     */
    private static int exposed(Air air, Long2ByteOpenHashMap leaves, Long2ObjectOpenHashMap<LongArrayList> partMasks, LongOpenHashSet partGroups, long x, long y, long z, int size, int direction) {
        int held = leafAt(leaves, x, y, z);
        if (held >= size && (size > 1 || !partMasks.containsKey(CellKeys.key(x, y, z)))) {
            return 0;
        }
        if (size == 1) {
            int opposite = OctreeMasks.opposite(direction);
            long plane = OctreeMasks.facePlane(-1L, direction);
            int[] total = new int[1];
            air.forEachOpen(x, y, z, mask -> {
                if (!claimed(leaves, partMasks, x, y, z, mask)) {
                    total[0] += Long.bitCount(plane & OctreeMasks.facePlane(mask, opposite));
                }
            });
            return total[0];
        }
        if (size == GROUP && held == 0 && !partGroups.contains(CellKeys.key(x, y, z)) && air.wholeGroup(x, y, z)) {
            return GROUP_FACE_OCTS;
        }
        int half = size / 2;
        int axis = direction >> 1;
        int near = (direction & 1) == 1 ? 0 : half;
        int total = 0;
        for (int u = 0; u < 2; u++) {
            for (int v = 0; v < 2; v++) {
                long childX = x + (axis == 0 ? near : u * half);
                long childY = y + (axis == 1 ? near : axis == 0 ? u * half : v * half);
                long childZ = z + (axis == 2 ? near : v * half);
                total += exposed(air, leaves, partMasks, partGroups, childX, childY, childZ, half, direction);
            }
        }
        return total;
    }

    private static boolean claimed(Long2ByteOpenHashMap leaves, Long2ObjectOpenHashMap<LongArrayList> partMasks, long x, long y, long z, long mask) {
        LongArrayList parts = partMasks.get(CellKeys.key(x, y, z));
        if (parts == null) {
            return leafAt(leaves, x, y, z) > 0;
        }
        for (int i = 0; i < parts.size(); i++) {
            if ((parts.getLong(i) & mask) != 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * The size of the cell holding a block, or 0 when none does.
     */
    private static int leafAt(Long2ByteOpenHashMap leaves, long x, long y, long z) {
        for (int size = 1; size <= LARGEST; size *= 2) {
            long corner = CellKeys.key(Math.floorDiv(x, size) * size, Math.floorDiv(y, size) * size, Math.floorDiv(z, size) * size);
            if (leaves.get(corner) == size) {
                return size;
            }
        }
        return 0;
    }

    private static void split(Long2ByteOpenHashMap leaves, long corner, int child) {
        for (int i = 0; i < 8; i++) {
            leaves.put(CellKeys.key(CellKeys.x(corner) + (i & 1) * child, CellKeys.y(corner) + (i >> 1 & 1) * child, CellKeys.z(corner) + (i >> 2 & 1) * child), (byte) child);
        }
    }

    private static long beside(long corner, int axis, int across, int u, int v) {
        long bx = CellKeys.x(corner) + (axis == 0 ? across : u);
        long by = CellKeys.y(corner) + (axis == 1 ? across : axis == 0 ? u : v);
        long bz = CellKeys.z(corner) + (axis == 2 ? across : v);
        return CellKeys.key(bx, by, bz);
    }

    private static long low(long key, int span) {
        return CellKeys.corner(CellKeys.x(key), CellKeys.y(key), CellKeys.z(key), span);
    }

    /**
     * The air a wake claims, as whole groups and, near blocks, single fragments.
     */
    private static final class Claims {

        private final Air air;
        private final LongOpenHashSet groups;
        private final int cover;
        private final LongOpenHashSet whole = new LongOpenHashSet();
        private final List<FlowCell> parts = new ArrayList<>();
        private final Long2ObjectOpenHashMap<LongArrayList> byBlock = new Long2ObjectOpenHashMap<>();
        private final List<FlowCell> queue = new ArrayList<>();
        private int cost;

        private Claims(Air air, LongOpenHashSet groups, int cover) {
            this.air = air;
            this.groups = groups;
            this.cover = cover;
        }

        private void flood(List<FlowCell> seeds) {
            for (FlowCell seed : seeds) {
                seed(seed);
            }
            for (int i = 0; i < queue.size(); i++) {
                FlowCell next = queue.get(i);
                if (next.span() == GROUP) {
                    expandGroup(next);
                } else {
                    expandPart(next);
                }
            }
        }

        private void seed(FlowCell seed) {
            int span = seed.span();
            if (span >= GROUP) {
                for (int dx = 0; dx < span; dx += GROUP) {
                    for (int dy = 0; dy < span; dy += GROUP) {
                        for (int dz = 0; dz < span; dz += GROUP) {
                            seedGroup(seed.cellX() + dx, seed.cellY() + dy, seed.cellZ() + dz);
                        }
                    }
                }
                return;
            }
            for (int dx = 0; dx < span; dx++) {
                for (int dy = 0; dy < span; dy++) {
                    for (int dz = 0; dz < span; dz++) {
                        long x = seed.cellX() + dx;
                        long y = seed.cellY() + dy;
                        long z = seed.cellZ() + dz;
                        if (!claimGroup(Math.floorDiv(x, GROUP) * GROUP, Math.floorDiv(y, GROUP) * GROUP, Math.floorDiv(z, GROUP) * GROUP)) {
                            air.forEachOpen(x, y, z, mask -> {
                                if ((mask & seed.mask()) != 0) {
                                    claimPart(x, y, z, mask);
                                }
                            });
                        }
                    }
                }
            }
        }

        private void seedGroup(long x, long y, long z) {
            if (claimGroup(x, y, z)) {
                return;
            }
            for (int dx = 0; dx < GROUP; dx++) {
                for (int dy = 0; dy < GROUP; dy++) {
                    for (int dz = 0; dz < GROUP; dz++) {
                        long bx = x + dx;
                        long by = y + dy;
                        long bz = z + dz;
                        air.forEachOpen(bx, by, bz, mask -> claimPart(bx, by, bz, mask));
                    }
                }
            }
        }

        private void expandGroup(FlowCell group) {
            for (int direction : DIRECTIONS) {
                long x = group.cellX() + (long) CellKeys.step(direction, 0) * GROUP;
                long y = group.cellY() + (long) CellKeys.step(direction, 1) * GROUP;
                long z = group.cellZ() + (long) CellKeys.step(direction, 2) * GROUP;
                if (!groups.contains(CellKeys.key(x, y, z)) || claimGroup(x, y, z)) {
                    continue;
                }
                int axis = direction >> 1;
                int near = (direction & 1) == 1 ? 0 : GROUP - 1;
                int opposite = OctreeMasks.opposite(direction);
                for (int u = 0; u < GROUP; u++) {
                    for (int v = 0; v < GROUP; v++) {
                        long bx = x + (axis == 0 ? near : u);
                        long by = y + (axis == 1 ? near : axis == 0 ? u : v);
                        long bz = z + (axis == 2 ? near : v);
                        air.forEachOpen(bx, by, bz, mask -> {
                            if (OctreeMasks.facePlane(mask, opposite) != 0) {
                                claimPart(bx, by, bz, mask);
                            }
                        });
                    }
                }
            }
        }

        private void expandPart(FlowCell part) {
            for (int direction : DIRECTIONS) {
                long plane = OctreeMasks.facePlane(part.mask(), direction);
                if (plane == 0) {
                    continue;
                }
                long x = part.cellX() + CellKeys.step(direction, 0);
                long y = part.cellY() + CellKeys.step(direction, 1);
                long z = part.cellZ() + CellKeys.step(direction, 2);
                long groupX = Math.floorDiv(x, GROUP) * GROUP;
                long groupY = Math.floorDiv(y, GROUP) * GROUP;
                long groupZ = Math.floorDiv(z, GROUP) * GROUP;
                if (!groups.contains(CellKeys.key(groupX, groupY, groupZ)) || claimGroup(groupX, groupY, groupZ)) {
                    continue;
                }
                int opposite = OctreeMasks.opposite(direction);
                air.forEachOpen(x, y, z, mask -> {
                    if ((plane & OctreeMasks.facePlane(mask, opposite)) != 0) {
                        claimPart(x, y, z, mask);
                    }
                });
            }
        }

        /**
         * Claims a whole group, returning false when it isn't all open air or doesn't fit the cover.
         */
        private boolean claimGroup(long x, long y, long z) {
            long key = CellKeys.key(x, y, z);
            if (whole.contains(key)) {
                return true;
            }
            if (!air.wholeGroup(x, y, z) || cost + GROUP_BLOCKS > cover) {
                return false;
            }
            whole.add(key);
            queue.add(new FlowCell(x, y, z, -1L, GROUP));
            cost += GROUP_BLOCKS;
            return true;
        }

        private void claimPart(long x, long y, long z, long mask) {
            if (cost >= cover) {
                return;
            }
            LongArrayList masks = byBlock.computeIfAbsent(CellKeys.key(x, y, z), key -> new LongArrayList(1));
            for (int i = 0; i < masks.size(); i++) {
                if ((masks.getLong(i) & mask) != 0) {
                    return;
                }
            }
            masks.add(mask);
            FlowCell part = new FlowCell(x, y, z, mask);
            parts.add(part);
            queue.add(part);
            cost++;
        }
    }

    private record Placed(FlowCell fragment, double open) {
    }

    private record Leaf(long key, int span, double score) {
    }
}
