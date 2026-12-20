package xyz.volcanobay.empiric.api.network;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongCollection;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.ModuleSystem;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.network.ConnectRule;
import xyz.volcanobay.empiric.core.network.RegionGraph;
import xyz.volcanobay.empiric.core.network.SectionKeys;
import xyz.volcanobay.empiric.core.spatial.SpatialPos;
import xyz.volcanobay.empiric.core.system.ForkJoinExecutor;
import xyz.volcanobay.empiric.system.NetworkSystem;
import xyz.volcanobay.empiric.system.WorldModuleSystem;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ForkJoinPool;

/**
 * The networks of one {@link NetworkType} in one level. On the server it keeps the members of every loaded chunk in a
 * {@link RegionGraph} while the type is enabled, and a network's id is its graph component. A network's module is
 * attached the first time something asks for it, or when it takes over the contents of another network.
 *
 * <p>Changed sections are applied at the end of the tick, or before any query that needs the graph. Network data is saved
 * by anchor, the lowest member oct, and restored when the anchor's chunk loads. A network whose last loaded section
 * unloads is saved the same way.
 */
public final class NetworkSpace<N extends NetworkModule> {

    /**
     * The id of the temporary attachment saved data is read into before merging into a network that already exists.
     */
    public static final int RESTORING = -3;
    private static final int PARALLEL_SECTIONS = 32;
    private static final ForkJoinExecutor EXECUTOR = new ForkJoinExecutor();
    private static final Comparator<SpatialPos> ANCHOR_ORDER = Comparator.comparingLong(SpatialPos::y).thenComparingLong(SpatialPos::x).thenComparingLong(SpatialPos::z);

    private final Level level;
    private final NetworkType<N> type;
    private final Int2ObjectOpenHashMap<NetworkAttachment> attachments = new Int2ObjectOpenHashMap<>();
    private final LongOpenHashSet dirty = new LongOpenHashSet();
    private final LongOpenHashSet restoring = new LongOpenHashSet();
    private final Long2ObjectOpenHashMap<List<Saved>> pending = new Long2ObjectOpenHashMap<>();
    private RegionGraph graph;
    private int generation;
    private boolean flushing;

    public NetworkSpace(Level level, NetworkType<N> type) {
        this.level = level;
        this.type = type;
    }

    public NetworkType<N> type() {
        return type;
    }

    public Level level() {
        return level;
    }

    /**
     * The graph with every change applied, or null on the client or while the type is disabled. Building it the first
     * time reads every loaded chunk.
     */
    @Nullable
    public RegionGraph graph() {
        if (level.isClientSide()) {
            return null;
        }
        if (!type.isEnabled()) {
            if (graph != null) {
                unload();
            }
            return null;
        }
        if (graph == null) {
            graph = new RegionGraph(type.rule(), level.getMinSection(), level.getMaxSection() - 1);
            graph.setListener(this::reshaped);
            generation = type.generation();
            stageLoadedChunks();
            for (long chunk : pending.keySet()) {
                if (level.getChunkSource().getChunkNow(ChunkPos.getX(chunk), ChunkPos.getZ(chunk)) != null) {
                    restoring.add(chunk);
                }
            }
        } else if (generation != type.generation()) {
            generation = type.generation();
            stageLoadedChunks();
        }
        if (!flushing && (!dirty.isEmpty() || !restoring.isEmpty())) {
            apply();
        }
        return graph;
    }

    /**
     * Applies every pending change now, if the graph exists.
     */
    public void flush() {
        if (graph != null) {
            graph();
        }
    }

    public NetworkAttachment attachment(int id) {
        NetworkAttachment attachment = attachments.get(id);
        if (attachment == null) {
            attachment = new NetworkAttachment(this, id);
            attachments.put(id, attachment);
        }
        return attachment;
    }

    @Nullable
    public NetworkAttachment existing(int id) {
        return attachments.get(id);
    }

    public List<NetworkAttachment> attachments() {
        return new ArrayList<>(attachments.values());
    }

    /**
     * The module of a network, attached and updated now if it has none. Null when the type is disabled.
     */
    @Nullable
    public N getNetwork(int id) {
        if (!type.isEnabled()) {
            return null;
        }
        NetworkAttachment attachment = attachment(id);
        N network = attachment.modules().get(type.moduleType());
        if (network == null) {
            network = EmpiricCore.modules().attach(attachment, type.moduleType());
            if (network != null) {
                network.update();
            }
        }
        return network;
    }

    /**
     * The network holding an oct, or null when the oct isn't a member, its chunk isn't loaded or the type is disabled.
     */
    @Nullable
    public N getNetwork(long x, long y, long z) {
        int id = componentAt(x, y, z);
        return id < 0 ? null : getNetwork(id);
    }

    @Nullable
    public N getNetwork(OctPos pos) {
        return getNetwork(pos.getLongX(), pos.getLongY(), pos.getLongZ());
    }

    /**
     * The network holding an oct if its module is already attached, without attaching one.
     */
    @Nullable
    public N existingNetwork(long x, long y, long z) {
        int id = componentAt(x, y, z);
        NetworkAttachment attachment = id < 0 ? null : attachments.get(id);
        return attachment == null ? null : attachment.modules().get(type.moduleType());
    }

    /**
     * The id of the network holding an oct, or -1.
     */
    public int componentAt(long x, long y, long z) {
        RegionGraph current = graph();
        return current == null ? -1 : current.componentAt(x, y, z);
    }

    public long octCount(int id) {
        RegionGraph current = graph();
        return current != null && current.isComponent(id) ? current.componentOcts(id) : 0;
    }

    public boolean isOpen(int id) {
        RegionGraph current = graph();
        return current != null && current.isComponent(id) && type.isOpen(this, id);
    }

    /**
     * Whether a network reaches the sky, the top of the build height.
     */
    public boolean touchesSky(int id) {
        RegionGraph current = graph();
        return current != null && current.isComponent(id) && current.componentSkyNodes(id) > 0;
    }

    /**
     * Whether a network reaches a chunk that isn't loaded, so it may be larger than what is known of it.
     */
    public boolean touchesUnloaded(int id) {
        RegionGraph current = graph();
        return current != null && current.isComponent(id) && current.componentFrontierNodes(id) > 0;
    }

    /**
     * Visits every fragment of a network, the members of one 4³-oct cell that connect inside it, with its graph node,
     * section key, cell and member mask. A node covering a whole section is visited once with {@link RegionGraph#WHOLE}.
     */
    public void forEachFragment(int id, FragmentVisitor visitor) {
        RegionGraph current = graph();
        if (current == null || !current.isComponent(id)) {
            return;
        }
        int[] nodes = current.componentNodes(id).toIntArray();
        for (int node : nodes) {
            long section = current.nodeSection(node);
            current.forEachFragment(node, (cell, mask) -> visitor.visit(node, section, cell, mask));
        }
    }

    /**
     * Visits every member oct of a network. Costs one call per oct, so prefer {@link #forEachFragment} for large networks.
     */
    public void forEachOct(int id, OctVisitor visitor) {
        forEachFragment(id, (node, section, cell, mask) -> visitOcts(section, cell, mask, visitor));
    }

    /**
     * Visits the octs of one fragment, given as by {@link FragmentVisitor}.
     */
    public static void visitOcts(long section, int cell, long mask, OctVisitor visitor) {
        long baseX = (long) SectionKeys.x(section) * 32;
        long baseY = (long) SectionKeys.y(section) * 32;
        long baseZ = (long) SectionKeys.z(section) * 32;
        if (cell == RegionGraph.WHOLE) {
            for (int y = 0; y < 32; y++) {
                for (int z = 0; z < 32; z++) {
                    for (int x = 0; x < 32; x++) {
                        visitor.visit(baseX + x, baseY + y, baseZ + z);
                    }
                }
            }
            return;
        }
        long cellX = baseX + (cell & 7) * 4L;
        long cellY = baseY + (cell >> 6) * 4L;
        long cellZ = baseZ + (cell >> 3 & 7) * 4L;
        long bits = mask;
        while (bits != 0) {
            int bit = Long.numberOfTrailingZeros(bits);
            bits &= bits - 1;
            visitor.visit(cellX + (bit & 3), cellY + (bit >> 4), cellZ + (bit >> 2 & 3));
        }
    }

    /**
     * Visits every face between a member of a network and an oct outside it, with that oct and the direction to it.
     */
    public void forEachBoundary(int id, RegionGraph.BoundaryVisitor visitor) {
        RegionGraph current = graph();
        if (current != null && current.isComponent(id)) {
            current.forEachBoundary(id, visitor);
        }
    }

    /**
     * The chunks a network has members in, as {@link ChunkPos#toLong()} keys.
     */
    public LongOpenHashSet chunks(int id) {
        LongOpenHashSet chunks = new LongOpenHashSet();
        RegionGraph current = graph();
        if (current == null || !current.isComponent(id)) {
            return chunks;
        }
        IntList nodes = current.componentNodes(id);
        for (int i = 0; i < nodes.size(); i++) {
            long section = current.nodeSection(nodes.getInt(i));
            chunks.add(ChunkPos.asLong(SectionKeys.x(section), SectionKeys.z(section)));
        }
        return chunks;
    }

    public void blockChanged(BlockPos pos) {
        if (graph != null) {
            dirty.add(SectionKeys.pack(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getY()), SectionPos.blockToSectionCoord(pos.getZ())));
        }
    }

    public void chunkLoaded(LevelChunk chunk) {
        long key = chunk.getPos().toLong();
        if (pending.containsKey(key)) {
            restoring.add(key);
        }
        if (graph != null) {
            stageChunk(chunk.getPos());
        }
    }

    /**
     * Saves the networks that only the chunk still holds, then drops the chunk from the graph.
     */
    public void chunkUnloaded(LevelChunk chunk) {
        if (graph == null) {
            return;
        }
        RegionGraph current = graph();
        if (current == null) {
            return;
        }
        ChunkPos pos = chunk.getPos();
        IntOpenHashSet components = new IntOpenHashSet();
        for (int sectionY = level.getMinSection(); sectionY < level.getMaxSection(); sectionY++) {
            current.forEachNode(pos.x, sectionY, pos.z, node -> components.add(current.nodeComponent(node)));
        }
        for (int component : components) {
            NetworkAttachment attachment = attachments.get(component);
            if (attachment == null || attachment.modules().isEmpty() || !within(current, component, pos)) {
                continue;
            }
            SpatialPos anchor = anchor(current, component);
            queue(new Saved(anchor, WorldModuleSystem.encode(attachment)));
        }
        for (int sectionY = level.getMinSection(); sectionY < level.getMaxSection(); sectionY++) {
            dirty.remove(SectionKeys.pack(pos.x, sectionY, pos.z));
            current.removeSection(pos.x, sectionY, pos.z);
        }
        restoring.remove(pos.toLong());
        flushing = true;
        try {
            current.flush();
        } finally {
            flushing = false;
        }
    }

    /**
     * Queues saved network data until its anchor's chunk is loaded. Data for an anchor that is already queued replaces
     * it, so loading the same save twice doesn't duplicate it.
     */
    public void load(Saved saved) {
        queue(saved);
        SpatialPos anchor = saved.anchor();
        int chunkX = (int) Math.floorDiv(anchor.x(), 32L);
        int chunkZ = (int) Math.floorDiv(anchor.z(), 32L);
        if (level.getChunkSource().getChunkNow(chunkX, chunkZ) != null) {
            restoring.add(ChunkPos.asLong(chunkX, chunkZ));
        }
    }

    public List<Saved> save() {
        List<Saved> saved = new ArrayList<>();
        RegionGraph current = graph();
        for (List<Saved> entries : pending.values()) {
            saved.addAll(entries);
        }
        if (current == null) {
            return saved;
        }
        for (NetworkAttachment attachment : attachments.values()) {
            if (attachment.id() < 0 || attachment.modules().isEmpty() || !current.isComponent(attachment.id())) {
                continue;
            }
            saved.add(new Saved(anchor(current, attachment.id()), WorldModuleSystem.encode(attachment)));
        }
        return saved;
    }

    /**
     * Drops every module and the graph, as when the level unloads. Saved data that is still queued is kept.
     */
    public void unload() {
        ModuleSystem modules = EmpiricCore.modules();
        for (NetworkAttachment attachment : attachments.values()) {
            modules.unload(attachment);
        }
        attachments.clear();
        graph = null;
        dirty.clear();
        restoring.clear();
    }

    /**
     * Stages every section among {@code sectionKeys} ({@link xyz.volcanobay.empiric.core.network.SectionKeys}) whose
     * chunk is loaded but which the graph doesn't have, so the next {@link #graph()} adds them. Covers chunks whose load
     * never reached the space. Main thread.
     *
     * @return How many sections were missing
     */
    public int fillGaps(LongCollection sectionKeys) {
        if (graph == null) {
            return 0;
        }
        int missing = 0;
        for (long key : sectionKeys) {
            int sectionX = SectionKeys.x(key);
            int sectionY = SectionKeys.y(key);
            int sectionZ = SectionKeys.z(key);
            if (sectionY < level.getMinSection() || sectionY >= level.getMaxSection() || graph.hasSection(sectionX, sectionY, sectionZ)) {
                continue;
            }
            if (level.getChunkSource().getChunkNow(sectionX, sectionZ) != null) {
                dirty.add(key);
                missing++;
            }
        }
        return missing;
    }

    private void stageLoadedChunks() {
        WorldModuleSystem.forEachChunk(Side.SERVER, chunk -> {
            if (chunk.chunk().getLevel() == level) {
                stageChunk(chunk.chunk().getPos());
            }
        });
    }

    private void stageChunk(ChunkPos pos) {
        for (int sectionY = level.getMinSection(); sectionY < level.getMaxSection(); sectionY++) {
            dirty.add(SectionKeys.pack(pos.x, sectionY, pos.z));
        }
    }

    /**
     * Builds the sections of a flush and their graph layouts. A large batch is classified on the main thread, then
     * built on the common pool while the main thread waits, so the chunks can't change under the workers.
     */
    private RegionGraph.Layout[] buildSections(LongArrayList keys, List<LevelChunk> chunks) {
        int count = keys.size();
        RegionGraph.Layout[] built = new RegionGraph.Layout[count];
        if (count < PARALLEL_SECTIONS || ForkJoinPool.getCommonPoolParallelism() < 2) {
            for (int i = 0; i < count; i++) {
                LevelChunk chunk = chunks.get(i);
                built[i] = RegionGraph.layout(VoxelSections.build(type, chunk, chunk.getSectionIndexFromSectionY(SectionKeys.y(keys.getLong(i)))), graph.rule());
            }
            return built;
        }
        VoxelSections.Prepared prepared = new VoxelSections.Prepared();
        for (int i = 0; i < count; i++) {
            LevelChunk chunk = chunks.get(i);
            VoxelSections.prepare(type, chunk, chunk.getSectionIndexFromSectionY(SectionKeys.y(keys.getLong(i))), prepared);
        }
        ConnectRule rule = graph.rule();
        int batches = Math.min(count, ForkJoinPool.getCommonPoolParallelism() * 4);
        List<Runnable> tasks = new ArrayList<>(batches);
        for (int batch = 0; batch < batches; batch++) {
            int from = (int) ((long) count * batch / batches);
            int to = (int) ((long) count * (batch + 1) / batches);
            tasks.add(() -> {
                for (int i = from; i < to; i++) {
                    LevelChunk chunk = chunks.get(i);
                    built[i] = RegionGraph.layout(prepared.build(chunk, chunk.getSectionIndexFromSectionY(SectionKeys.y(keys.getLong(i)))), rule);
                }
            });
        }
        EXECUTOR.start(tasks).run();
        return built;
    }

    private void apply() {
        flushing = true;
        try {
            LongArrayList keys = new LongArrayList();
            List<LevelChunk> sectionChunks = new ArrayList<>();
            LongIterator iterator = dirty.iterator();
            while (iterator.hasNext()) {
                long key = iterator.nextLong();
                int sectionX = SectionKeys.x(key);
                int sectionY = SectionKeys.y(key);
                int sectionZ = SectionKeys.z(key);
                LevelChunk chunk = level.getChunkSource().getChunkNow(sectionX, sectionZ);
                if (chunk == null) {
                    if (graph.hasSection(sectionX, sectionY, sectionZ)) {
                        graph.removeSection(sectionX, sectionY, sectionZ);
                    }
                } else if (sectionY >= level.getMinSection() && sectionY < level.getMaxSection()) {
                    keys.add(key);
                    sectionChunks.add(chunk);
                }
            }
            dirty.clear();
            RegionGraph.Layout[] built = buildSections(keys, sectionChunks);
            for (int i = 0; i < built.length; i++) {
                long key = keys.getLong(i);
                graph.setSection(SectionKeys.x(key), SectionKeys.y(key), SectionKeys.z(key), built[i]);
            }
            graph.flush();
            if (!restoring.isEmpty()) {
                long[] chunks = restoring.toLongArray();
                restoring.clear();
                for (long chunk : chunks) {
                    List<Saved> saved = pending.remove(chunk);
                    if (saved != null) {
                        for (Saved entry : saved) {
                            restore(entry);
                        }
                    }
                }
            }
        } finally {
            flushing = false;
        }
    }

    private void queue(Saved saved) {
        SpatialPos anchor = saved.anchor();
        long key = ChunkPos.asLong((int) Math.floorDiv(anchor.x(), 32L), (int) Math.floorDiv(anchor.z(), 32L));
        List<Saved> queued = pending.computeIfAbsent(key, ignored -> new ArrayList<>());
        queued.removeIf(entry -> entry.anchor().equals(anchor));
        queued.add(saved);
    }

    private void restore(Saved saved) {
        SpatialPos anchor = saved.anchor();
        int id = graph.componentAt(anchor.x(), anchor.y(), anchor.z());
        if (id < 0) {
            Empiric.LOGGER.warn("Dropped saved {} network data, {} {} {} isn't part of a network anymore", type.id(), anchor.x(), anchor.y(), anchor.z());
            return;
        }
        ModuleSystem modules = EmpiricCore.modules();
        NetworkAttachment attachment = attachment(id);
        N existing = attachment.modules().get(type.moduleType());
        if (existing == null) {
            WorldModuleSystem.decode(attachment, saved.data());
            N network = attachment.modules().get(type.moduleType());
            if (network != null) {
                network.update();
            }
            return;
        }
        NetworkAttachment absorbed = new NetworkAttachment(this, RESTORING);
        WorldModuleSystem.decode(absorbed, saved.data());
        N network = absorbed.modules().get(type.moduleType());
        if (network != null) {
            existing.onMerged(network);
        }
        modules.detachAll(absorbed);
        existing.update();
    }

    /**
     * Hands contents between modules after the graph regrouped. A network that took over another network's octs absorbs
     * its module, and a network that split off gets its share from the one that kept the id.
     */
    private void reshaped(RegionGraph.Reshape reshape) {
        Int2ObjectOpenHashMap<N> before = new Int2ObjectOpenHashMap<>();
        for (RegionGraph.Reshape.Group group : reshape.groups()) {
            for (int source : group.sources()) {
                N module = module(source);
                if (module != null) {
                    before.put(source, module);
                }
            }
        }
        for (int id : reshape.removed()) {
            N module = module(id);
            if (module != null) {
                before.put(id, module);
            }
        }
        IntOpenHashSet hadModule = new IntOpenHashSet(before.keySet());
        for (RegionGraph.Reshape.Group group : reshape.groups()) {
            if (module(group.component()) != null) {
                hadModule.add(group.component());
            }
        }
        for (Int2ObjectOpenHashMap.Entry<N> entry : before.int2ObjectEntrySet()) {
            int source = entry.getIntKey();
            N sourceModule = entry.getValue();
            RegionGraph.Reshape.Group primary = primary(reshape, source);
            if (primary == null) {
                continue;
            }
            N home = sourceModule;
            if (primary.component() != source) {
                home = attach(primary.component());
                if (home == null) {
                    continue;
                }
                home.onMerged(sourceModule);
                type.moduleType().fire(home, NetworkEvents.MERGED, sourceModule);
            }
            for (RegionGraph.Reshape.Group group : reshape.groups()) {
                if (group == primary || hadModule.contains(group.component()) || !contains(group.sources(), source)) {
                    continue;
                }
                N split = attach(group.component());
                if (split != null) {
                    home.onSplit(split);
                    type.moduleType().fire(home, NetworkEvents.SPLIT, split);
                }
            }
        }
        ModuleSystem modules = EmpiricCore.modules();
        for (int id : reshape.removed()) {
            NetworkAttachment attachment = attachments.remove(id);
            if (attachment != null) {
                modules.detachAll(attachment);
            }
        }
        for (RegionGraph.Reshape.Group group : reshape.groups()) {
            refresh(group.component());
        }
        for (int id : reshape.changed()) {
            refresh(id);
        }
    }

    private void refresh(int id) {
        NetworkAttachment attachment = attachments.get(id);
        if (attachment == null) {
            return;
        }
        attachment.invalidateChunks();
        N module = attachment.modules().get(type.moduleType());
        if (module != null) {
            module.update();
            type.moduleType().fire(module, NetworkEvents.UPDATED, null);
        }
        NetworkSystem.trackingStarted(attachment);
    }

    /**
     * The group that keeps the source's id, or else the one that took the most of its octs.
     */
    @Nullable
    private static RegionGraph.Reshape.Group primary(RegionGraph.Reshape reshape, int source) {
        RegionGraph.Reshape.Group best = null;
        long bestOcts = -1;
        for (RegionGraph.Reshape.Group group : reshape.groups()) {
            if (group.component() == source) {
                return group;
            }
            int[] sources = group.sources();
            for (int i = 0; i < sources.length; i++) {
                if (sources[i] == source && group.sourceOcts()[i] > bestOcts) {
                    best = group;
                    bestOcts = group.sourceOcts()[i];
                }
            }
        }
        return best;
    }

    @Nullable
    private N module(int id) {
        NetworkAttachment attachment = attachments.get(id);
        return attachment == null ? null : attachment.modules().get(type.moduleType());
    }

    @Nullable
    private N attach(int id) {
        N existing = module(id);
        return existing != null ? existing : EmpiricCore.modules().attach(attachment(id), type.moduleType());
    }

    private static boolean contains(int[] values, int value) {
        for (int candidate : values) {
            if (candidate == value) {
                return true;
            }
        }
        return false;
    }

    private static boolean within(RegionGraph graph, int component, ChunkPos pos) {
        IntList nodes = graph.componentNodes(component);
        for (int i = 0; i < nodes.size(); i++) {
            long section = graph.nodeSection(nodes.getInt(i));
            if (SectionKeys.x(section) != pos.x || SectionKeys.z(section) != pos.z) {
                return false;
            }
        }
        return true;
    }

    /**
     * The lowest member oct of a component, by y, then x, then z.
     */
    private static SpatialPos anchor(RegionGraph graph, int component) {
        SpatialPos[] best = {null};
        IntList nodes = graph.componentNodes(component);
        for (int i = 0; i < nodes.size(); i++) {
            int node = nodes.getInt(i);
            long section = graph.nodeSection(node);
            long baseX = (long) SectionKeys.x(section) * 32;
            long baseY = (long) SectionKeys.y(section) * 32;
            long baseZ = (long) SectionKeys.z(section) * 32;
            graph.forEachFragment(node, (cell, mask) -> {
                if (cell == RegionGraph.WHOLE) {
                    offer(best, new SpatialPos(baseX, baseY, baseZ));
                    return;
                }
                long bits = mask;
                while (bits != 0) {
                    int bit = Long.numberOfTrailingZeros(bits);
                    bits &= bits - 1;
                    offer(best, new SpatialPos(baseX + (cell & 7) * 4L + (bit & 3), baseY + (cell >> 6) * 4L + (bit >> 4), baseZ + (cell >> 3 & 7) * 4L + (bit >> 2 & 3)));
                }
            });
        }
        return best[0];
    }

    private static void offer(SpatialPos[] best, SpatialPos candidate) {
        if (best[0] == null || ANCHOR_ORDER.compare(candidate, best[0]) < 0) {
            best[0] = candidate;
        }
    }

    /**
     * Receives one fragment of a network with its node, section key, cell ({@link RegionGraph#WHOLE} for a whole section) and member mask.
     */
    @FunctionalInterface
    public interface FragmentVisitor {

        void visit(int node, long section, int cell, long mask);
    }

    @FunctionalInterface
    public interface OctVisitor {

        void visit(long x, long y, long z);
    }

    public record Saved(SpatialPos anchor, byte[] data) {
    }
}
