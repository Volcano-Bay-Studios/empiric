package xyz.volcanobay.empiric.system;

import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.ints.Int2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.*;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.atmosphere.volume.AtmosphereVolume;
import xyz.volcanobay.empiric.api.attachment.EmpiricAttachments;
import xyz.volcanobay.empiric.api.network.NetworkSpace;
import xyz.volcanobay.empiric.api.oct.OctLevel;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.flow.GasField;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.network.RegionGraph;
import xyz.volcanobay.empiric.core.network.SectionKeys;
import xyz.volcanobay.empiric.core.network.VoxelSection;
import xyz.volcanobay.empiric.core.spatial.OctreeMasks;
import xyz.volcanobay.empiric.core.system.ForkJoinExecutor;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.LongConsumer;
import java.util.function.DoubleFunction;
import java.util.function.Supplier;

/**
 * Flowing patches of open air. A breached room's gas spreads into one through the hole, an opening from a room to the
 * open air flows into one, and gas, heat or a push put into open air makes one. Each is stepped once a tick with the
 * rooms. It grows where gas moves out through its edge or carries something still open air doesn't, gives up cells
 * that have gone back to plain open air, and ends once nothing drives it and it is still.
 * <p>
 * A wake that changes shape keeps running while its new field is built in the background, and the new field takes the
 * gas and its motion over on the main thread once built. The new shape is worked out in that build too, from a copy of
 * the open air around the wake. Changes while a build runs wait for the next one.
 */
public final class OutdoorWakeSystem {

    /**
     * How many cells out from its seeds a new wake reaches into the open air, 2 m each. It grows from there.
     */
    public static final int WAKE_RADIUS = 2;
    /**
     * How many cells a wake may run on under cover, past {@link #WAKE_RADIUS}. A wake only ends under the open sky, since
     * its edge is held at ambient like open air, and an edge under a roof would draw the gas into the room's corners.
     */
    public static final int COVERED_REACH = 16;
    /**
     * The most cells one wake has.
     */
    public static final int MAX_WAKE_CELLS = 4096;
    /**
     * The most cells all of a level's wakes have together.
     */
    public static final int MAX_LEVEL_CELLS = 4096;
    /**
     * The speed in m/s under which a wake counts as still. It is far above a room's, since the open air at a wake's edge
     * is held at a pressure that only matches the solver's own balance to a few hundredths of a pascal, which keeps a
     * faint draught going through it for good.
     */
    public static final double STILL_SPEED = 0.25;
    /**
     * How often in ticks a wake checks whether to grow or give up cells.
     */
    public static final int ADAPT_INTERVAL = 5;
    /**
     * Gas leaving through an edge faster than this in m/s grows the wake past it. The wind in the edge's cell toward it
     * counts too, since a current that reaches the edge at the open air's pressure would otherwise stop there. It claims
     * the whole 8 m block past the edge, so the new air can start in large cells.
     */
    public static final double GROW_SPEED = 0.5;
    /**
     * Gas leaving through an edge faster than this in m/s grows the wake past it when it carries more than
     * {@link #GROW_FRACTION} of tracked gas or is more than {@link #GROW_KELVIN} off the open air's temperature.
     */
    public static final double CARRY_SPEED = 0.05;
    public static final double GROW_FRACTION = 1.0E-3;
    public static final double GROW_KELVIN = 2;
    /**
     * A cell on a wake's edge is given up once its wind has stayed under this in m/s, its tracked gas under
     * {@link #EVICT_FRACTION} and its temperature within {@link #EVICT_KELVIN} of the open air's for
     * {@link RoomFlowSystem#SLEEP_TICKS}. Each is under its growing threshold, so a cell isn't grown and given up in turn.
     */
    public static final double EVICT_SPEED = 0.15;
    public static final double EVICT_FRACTION = 2.0E-4;
    public static final double EVICT_KELVIN = 0.5;
    /**
     * How long in ticks a new cell is kept before it may be given up.
     */
    public static final int GRACE_TICKS = 20;
    /**
     * How long in ticks a cell that something drives keeps the wake from giving it up or ending.
     */
    public static final int ANCHOR_TICKS = 40;
    /**
     * How often in ticks a wake picks its cell sizes again when nothing else changed its shape.
     */
    public static final int RESIZE_INTERVAL = 20;
    /**
     * How many 2 m blocks a wake may cover per cell of its budget.
     */
    public static final int COVER_SHARE = 256;
    /**
     * The most 2 m blocks one wake covers.
     */
    public static final int MAX_COVER = 1 << 20;

    private static final double CARRYING_ACTIVITY = 8;
    private static final int GROW_BLOCK = WakeScaling.GROUP;
    private static final int FIT_CELLS_PER_TICK = 512;
    private static final int MIN_RESERVED_CELLS = 256;
    private static final long TOP_LAYER = 0xFFFF000000000000L;
    private static final double AMBIENT_SPACE = 1000;
    private static int levelCellLimit = MAX_LEVEL_CELLS;
    private static final int[] DIRECTIONS = {OctreeMasks.NX, OctreeMasks.PX, OctreeMasks.NY, OctreeMasks.PY, OctreeMasks.NZ, OctreeMasks.PZ};
    private static final Map<OutdoorWake, Build> BUILDS = new IdentityHashMap<>();
    private static final Set<Level> RESHAPED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final ForkJoinExecutor EXECUTOR = new ForkJoinExecutor();
    private static final ExecutorService BUILDER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "empiric-wake-builder");
        thread.setDaemon(true);
        return thread;
    });

    private OutdoorWakeSystem() {
    }

    /**
     * Keeps the gas of a room that merged into open air, to spread into a wake over its cells next tick. A sleeping room
     * stands in as its gas at rest over its cells, when it is small enough to have kept them.
     */
    @ApiStatus.Internal
    public static void breach(AtmosphereNetwork room) {
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, room.level());
        if (module == null) {
            return;
        }
        List<RoomField> seeds = new ArrayList<>();
        if (room.flowField() != null) {
            seeds.add(room.flowField());
        }
        seeds.addAll(room.previousFlowFields());
        if (seeds.isEmpty() && room.shape() != null && !room.shape().isEmpty()) {
            seeds.add(RoomField.resting(room.shape(), room.getVolume()));
        }
        if (!seeds.isEmpty()) {
            module.breaches().add(seeds);
        }
    }

    /**
     * Asks for a wake around an oct of open air from next tick, for something driving the air there.
     */
    @ApiStatus.Internal
    public static void request(Level level, OctPos oct) {
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, level);
        if (module != null) {
            module.requests().add(oct);
        }
    }

    /**
     * Marks a wake's cell at an oct as driven, so the wake keeps it and doesn't end for {@link #ANCHOR_TICKS}.
     */
    @ApiStatus.Internal
    public static void drive(OutdoorWake wake, OctPos oct) {
        wake.anchor(CellKeys.ofOct(oct.getLongX(), oct.getLongY(), oct.getLongZ()), ANCHOR_TICKS);
    }

    /**
     * Marks a level's open air reshaped, so its wakes check their cells next tick.
     */
    @ApiStatus.Internal
    public static void reshaped(Level level) {
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, level);
        if (module != null && !module.wakes().isEmpty()) {
            RESHAPED.add(level);
        }
    }

    /**
     * Hands a room that was sealed off the open air the wakes that held its octs, so the room starts with the gas they
     * held there rather than plain open air.
     */
    @ApiStatus.Internal
    public static void resealed(AtmosphereNetwork room) {
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, room.level());
        if (module == null) {
            return;
        }
        for (OutdoorWake wake : module.wakes()) {
            if (wake.field() != null && wake.field().overlaps(room::contains)) {
                room.resealedFrom(wake.field());
            }
        }
    }

    /**
     * The running wake holding an oct, or null.
     */
    @Nullable
    public static OutdoorWake at(Level level, OctPos pos) {
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, level);
        if (module == null) {
            return null;
        }
        for (OutdoorWake wake : module.wakes()) {
            if (wake.field() != null && wake.field().cellAt(pos.getLongX(), pos.getLongY(), pos.getLongZ()) >= 0) {
                return wake;
            }
        }
        return null;
    }

    /**
     * A level's running wakes.
     */
    public static List<OutdoorWake> wakes(Level level) {
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, level);
        if (module == null) {
            return List.of();
        }
        List<OutdoorWake> running = new ArrayList<>(module.wakes().size());
        for (OutdoorWake wake : module.wakes()) {
            if (wake.field() != null) {
                running.add(wake);
            }
        }
        return running;
    }

    /**
     * Whether a wake's next field is being built.
     */
    public static boolean building(OutdoorWake wake) {
        return BUILDS.containsKey(wake);
    }

    /**
     * How many cells a level's wakes have together.
     */
    public static int cellCount(Level level) {
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, level);
        return module == null ? 0 : cells(module.wakes());
    }

    /**
     * Hands built fields over, makes the wakes asked for since last tick, ends those that are done, starts builds for
     * those whose shape should change and steps the rest. Main thread.
     */
    public static void tick(ServerLevel level) {
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, level);
        if (module == null) {
            return;
        }
        List<List<RoomField>> breaches = module.takeBreaches();
        List<OctPos> requests = module.takeRequests();
        boolean reshaped = RESHAPED.remove(level);
        List<OutdoorWake> wakes = module.wakes();
        if (breaches.isEmpty() && requests.isEmpty() && wakes.isEmpty()) {
            return;
        }
        NetworkSpace<AtmosphereNetwork> space = AtmosphereSystem.ATMOSPHERE.get(level);
        space.flush();
        RegionGraph graph = space.graph();
        if (graph == null) {
            clear();
            return;
        }
        DoubleFunction<Volume> ambient = height -> ambient(level, height);
        finish(wakes, false);
        if (reshaped) {
            for (OutdoorWake wake : wakes) {
                wake.setRebuild(true);
            }
        }
        if (!breaches.isEmpty()) {
            for (List<RoomField> seeds : breaches) {
                List<FlowCell> fragments = new ArrayList<>();
                for (RoomField seed : seeds) {
                    fragments.addAll(seed.fragments());
                }
                WakeShape shape = flood(level, space, graph, fragments, WAKE_RADIUS, room(wakes, fragments.size()));
                OutdoorWake wake = place(level, space, graph, wakes, shape, seeds, ambient);
                if (wake != null) {
                    for (FlowCell fragment : fragments) {
                        wake.anchor(CellKeys.key(fragment.cellX(), fragment.cellY(), fragment.cellZ()), ANCHOR_TICKS);
                    }
                }
            }
        }
        if (!requests.isEmpty()) {
            for (OctPos oct : requests) {
                OutdoorWake found = containing(wakes, oct);
                if (found != null) {
                    drive(found, oct);
                    continue;
                }
                if (!isOpenAir(space, graph, oct)) {
                    continue;
                }
                long mask = OctreeMasks.bit((int) Math.floorMod(oct.getLongX(), 4L), (int) Math.floorMod(oct.getLongY(), 4L), (int) Math.floorMod(oct.getLongZ(), 4L));
                List<FlowCell> fragments = List.of(new FlowCell(Math.floorDiv(oct.getLongX(), 4L), Math.floorDiv(oct.getLongY(), 4L), Math.floorDiv(oct.getLongZ(), 4L), mask));
                OutdoorWake wake = place(level, space, graph, wakes, flood(level, space, graph, fragments, WAKE_RADIUS, room(wakes, 1)), List.of(), ambient);
                if (wake != null) {
                    drive(wake, oct);
                }
            }
        }
        Iterator<OutdoorWake> iterator = wakes.iterator();
        while (iterator.hasNext()) {
            OutdoorWake wake = iterator.next();
            wake.age(1);
            if (wake.field() == null) {
                if (!BUILDS.containsKey(wake)) {
                    iterator.remove();
                }
                continue;
            }
            if (!loaded(level, wake) || !wake.anchored() && wake.field().readyToSleep(STILL_SPEED, RoomFlowSystem.SLEEP_TICKS)) {
                iterator.remove();
                BUILDS.remove(wake);
            }
        }
        for (OutdoorWake wake : new ArrayList<>(wakes)) {
            if (wake.field() != null && !BUILDS.containsKey(wake) && wakes.contains(wake)) {
                adapt(level, space, graph, wakes, wake, ambient);
            }
        }
        if (wakes.isEmpty()) {
            return;
        }
        List<Runnable> tasks = new ArrayList<>(wakes.size());
        for (OutdoorWake wake : wakes) {
            if (wake.field() != null) {
                tasks.add(() -> wake.step(RoomFlowSystem.DT, GasField.Settings.DEFAULT));
            }
        }
        EXECUTOR.start(tasks).run();
    }

    /**
     * Waits for every field being built for a level's wakes and hands it over now, as a later tick would. Main thread.
     */
    @VisibleForTesting
    public static void awaitBuilds(Level level) {
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, level);
        if (module != null) {
            finish(module.wakes(), true);
        }
    }

    static void blendWind(double blend) {
        EmpiricAttachments.LEVEL.forEachLoaded(Side.SERVER, attachment -> {
            FlowModule module = FlowSystem.FLOW.get(attachment);
            if (module == null) {
                return;
            }
            for (OutdoorWake wake : module.wakes()) {
                if (wake.field() != null) {
                    wake.field().blendWind(blend);
                }
            }
        });
    }

    /**
     * Sets how many cells all of a level's wakes may have together, {@link #MAX_LEVEL_CELLS} unless a test lowers it.
     */
    @VisibleForTesting
    public static void limitLevelCells(int cells) {
        levelCellLimit = cells;
    }

    /**
     * Drops every wake, as when {@code FLOW} is switched off.
     */
    @ApiStatus.Internal
    public static void clear() {
        EmpiricAttachments.LEVEL.forEachLoaded(Side.SERVER, attachment -> {
            FlowModule module = FlowSystem.FLOW.get(attachment);
            if (module == null) {
                return;
            }
            module.wakes().clear();
            module.breaches().clear();
            module.requests().clear();
        });
        BUILDS.clear();
        RESHAPED.clear();
    }

    /**
     * Lets go of the field builds of wakes that are dropped.
     */
    @ApiStatus.Internal
    public static void forget(List<OutdoorWake> wakes) {
        for (OutdoorWake wake : wakes) {
            BUILDS.remove(wake);
        }
    }

    /**
     * How many wakes a level has, counting those whose first field is still being built.
     */
    @VisibleForTesting
    public static int count(Level level) {
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, level);
        return module == null ? 0 : module.wakes().size();
    }

    /**
     * Puts a new shape of open air into a wake. It becomes a wake of its own, or goes into the wakes it overlaps, which
     * merge into one, so open air is never in two wakes.
     *
     * @return The wake that will hold it, or null when the shape is empty
     */
    @Nullable
    private static OutdoorWake place(ServerLevel level, NetworkSpace<AtmosphereNetwork> space, RegionGraph graph, List<OutdoorWake> wakes, WakeShape shape, List<RoomField> seeds, DoubleFunction<Volume> ambient) {
        if (shape.fragments().isEmpty()) {
            return null;
        }
        LongOpenHashSet keys = keys(shape);
        OutdoorWake target = null;
        for (OutdoorWake wake : new ArrayList<>(wakes)) {
            if (!overlaps(wake, keys, 1)) {
                continue;
            }
            if (target == null) {
                target = wake;
            } else {
                absorb(target, wake, wakes);
            }
        }
        if (target == null) {
            target = new OutdoorWake();
            wakes.add(target);
            target.extraSeeds().addAll(seeds);
            start(wakes, target, shape, ambient);
            return target;
        }
        target.extraFragments().addAll(shape.fragments());
        target.extraSeeds().addAll(seeds);
        target.setRebuild(true);
        return target;
    }

    /**
     * Merges one wake into another. Its gas, cells and anchors go into the other's next build.
     */
    private static void absorb(OutdoorWake into, OutdoorWake other, List<OutdoorWake> wakes) {
        wakes.remove(other);
        Build build = BUILDS.remove(other);
        if (build != null) {
            into.extraSeeds().addAll(build.seeds);
            into.extraFragments().addAll(build.planned);
            into.absorbed().addAll(build.absorbed);
        }
        into.extraSeeds().addAll(other.extraSeeds());
        into.extraFragments().addAll(other.extraFragments());
        into.absorbed().addAll(other.absorbed());
        if (other.field() != null) {
            into.absorbed().add(other);
        }
        into.addVented(other.vented());
        into.takeAnchors(other);
        into.setRebuild(true);
    }

    /**
     * Works out where a running wake should grow and which cells it should give up, every {@link #ADAPT_INTERVAL}
     * ticks, and starts a build when its shape changes or was asked to change.
     */
    private static void adapt(ServerLevel level, NetworkSpace<AtmosphereNetwork> space, RegionGraph graph, List<OutdoorWake> wakes, OutdoorWake wake, DoubleFunction<Volume> ambient) {
        List<FlowCell> grow = new ArrayList<>();
        IntOpenHashSet evict = new IntOpenHashSet();
        if (wake.age() % ADAPT_INTERVAL == 0) {
            measure(level, wakes, wake, grow, evict);
        }
        boolean merged = !wake.extraFragments().isEmpty() || !wake.absorbed().isEmpty() || !wake.extraSeeds().isEmpty();
        boolean resize = wake.age() % RESIZE_INTERVAL == 0;
        if (grow.isEmpty() && evict.isEmpty() && !merged && !wake.wantsRebuild() && !resize) {
            return;
        }
        if (!merged && !wake.wantsRebuild() && wake.age() < wake.nextFit()) {
            return;
        }
        List<FlowCell> fragments = new ArrayList<>();
        List<FlowCell> current = wake.shape().fragments();
        for (int cell = 0; cell < current.size(); cell++) {
            if (!evict.contains(cell)) {
                fragments.add(current.get(cell));
            }
        }
        fragments.addAll(wake.extraFragments());
        for (OutdoorWake other : wake.absorbed()) {
            fragments.addAll(other.shape().fragments());
        }
        int room = Math.max(1, Math.min(MAX_WAKE_CELLS, levelCellLimit - (cells(wakes) - wake.cellCount())));
        int limit = Math.min(room, Math.max(MIN_RESERVED_CELLS, Math.max(wake.cellCount(), fragments.size()) * 2));
        WakeScaling.Detail detail = new WakeScaling.Detail();
        fillDetail(wake, detail);
        List<FlowCell> seeds = byNeed(fragments, grow, detail);
        CapturedAir air = CapturedAir.capture(space, level, seeds);
        WakeShape keepIf = evict.isEmpty() && !merged ? wake.shape() : null;
        int cover = Math.max(limit, Math.min(MAX_COVER, limit * COVER_SHARE));
        begin(wake, seeds, new CellIndex(seeds), limit, () -> WakeScaling.fit(air, seeds, detail, limit, cover), keepIf, ambient);
    }

    /**
     * A wake's cells in the order a tight budget should keep them, busy air first, then where it grows, then calm air.
     */
    private static List<FlowCell> byNeed(List<FlowCell> held, List<FlowCell> grow, WakeScaling.Detail detail) {
        List<Need> needs = new ArrayList<>(held.size());
        for (FlowCell fragment : held) {
            needs.add(new Need(fragment, detail.most(fragment.cellX(), fragment.cellY(), fragment.cellZ(), fragment.span())));
        }
        needs.sort(Comparator.comparingDouble(Need::busy).reversed());
        List<FlowCell> ordered = new ArrayList<>(held.size() + grow.size());
        int next = 0;
        while (next < needs.size() && needs.get(next).busy >= WakeScaling.REFINE_CHANGE) {
            ordered.add(needs.get(next).fragment);
            next++;
        }
        ordered.addAll(grow);
        for (; next < needs.size(); next++) {
            ordered.add(needs.get(next).fragment);
        }
        return ordered;
    }

    private record Need(FlowCell fragment, double busy) {
    }

    /**
     * Notes how much detail each of a wake's blocks needs, its wind speed plus how far that differs from its neighbours'.
     */
    private static void fillDetail(OutdoorWake wake, WakeScaling.Detail detail) {
        RoomField field = wake.field();
        GasField gas = field.gas();
        double[] wind = field.wind();
        List<FlowCell> cells = wake.shape().fragments();
        double[] change = new double[cells.size()];
        for (int face = 0; face < gas.faceCount(); face++) {
            int a = gas.faceA(face);
            int b = gas.faceB(face);
            double dx = wind[a * 3] - wind[b * 3];
            double dy = wind[a * 3 + 1] - wind[b * 3 + 1];
            double dz = wind[a * 3 + 2] - wind[b * 3 + 2];
            double difference = Math.sqrt(dx * dx + dy * dy + dz * dz);
            change[a] = Math.max(change[a], difference);
            change[b] = Math.max(change[b], difference);
        }
        for (int cell = 0; cell < cells.size(); cell++) {
            FlowCell fragment = cells.get(cell);
            double busy = change[cell] + Math.sqrt(wind[cell * 3] * wind[cell * 3] + wind[cell * 3 + 1] * wind[cell * 3 + 1] + wind[cell * 3 + 2] * wind[cell * 3 + 2]);
            if (field.trackedShare(cell) > GROW_FRACTION || Math.abs(field.temperature(cell) - wake.ambientKelvin()) > GROW_KELVIN) {
                busy = Math.max(busy, CARRYING_ACTIVITY);
            }
            detail.add(fragment.cellX(), fragment.cellY(), fragment.cellZ(), fragment.span(), busy);
        }
        for (long key : wake.anchorKeys()) {
            detail.add(CellKeys.x(key), CellKeys.y(key), CellKeys.z(key), 1, Double.MAX_VALUE);
        }
    }

    /**
     * Finds the open air past each edge the gas crosses fast enough, or crosses carrying gas or heat still open air
     * doesn't have, and the cells on the edge that have gone back to plain open air. A wake grown into merges in.
     */
    private static void measure(ServerLevel level, List<OutdoorWake> wakes, OutdoorWake wake, List<FlowCell> grow, IntOpenHashSet evict) {
        RoomField field = wake.field();
        WakeShape shape = wake.shape();
        GasField gas = field.gas();
        double[] wind = field.wind();
        int cells = shape.fragments().size();
        boolean[] boundary = new boolean[cells];
        boolean[] source = new boolean[cells];
        LongOpenHashSet targets = new LongOpenHashSet();
        LongOpenHashSet seen = new LongOpenHashSet();
        List<Growth> growth = new ArrayList<>();
        for (int i = 0; i < shape.edges().size(); i++) {
            WakeShape.Edge edge = shape.edges().get(i);
            int cell = edge.fragment();
            boundary[cell] = true;
            double toward = wind[cell * 3 + (edge.direction() >> 1)] * ((edge.direction() & 1) == 1 ? 1 : -1);
            double edgeOut = gas.meanBoundaryVelocity(wake.edges()[i]);
            double out = Math.abs(toward) > Math.abs(edgeOut) ? toward : edgeOut;
            boolean carries = out > CARRY_SPEED && (field.trackedShare(cell) > GROW_FRACTION || Math.abs(field.temperature(cell) - wake.ambientKelvin()) > GROW_KELVIN);
            if (out <= GROW_SPEED && !carries) {
                continue;
            }
            source[cell] = true;
            FlowCell from = shape.fragments().get(cell);
            int span = from.span();
            int axis = edge.direction() >> 1;
            int across = (edge.direction() & 1) == 1 ? span : -1;
            int stride = span >= GROW_BLOCK ? GROW_BLOCK : 1;
            for (int u = 0; u < span; u += stride) {
                for (int v = 0; v < span; v += stride) {
                    long x = from.cellX() + (axis == 0 ? across : u);
                    long y = from.cellY() + (axis == 1 ? across : axis == 0 ? u : v);
                    long z = from.cellZ() + (axis == 2 ? across : v);
                    if (span > 1 && field.cellAt(x * 4, y * 4, z * 4) >= 0) {
                        continue;
                    }
                    targets.add(CellKeys.key(Math.floorDiv(x, GROW_BLOCK) * GROW_BLOCK, Math.floorDiv(y, GROW_BLOCK) * GROW_BLOCK, Math.floorDiv(z, GROW_BLOCK) * GROW_BLOCK));
                    if (seen.add(CellKeys.key(x, y, z))) {
                        long mask = span > 1 ? -1L : OctreeMasks.face(OctreeMasks.opposite(edge.direction()));
                        growth.add(new Growth(new FlowCell(x, y, z, mask), out));
                    }
                }
            }
        }
        for (OutdoorWake other : new ArrayList<>(wakes)) {
            if (other != wake && overlaps(other, targets, GROW_BLOCK)) {
                absorb(wake, other, wakes);
            }
        }
        LongOpenHashSet busyBlocks = new LongOpenHashSet();
        LongOpenHashSet edgeBlocks = new LongOpenHashSet();
        boolean[] calm = new boolean[cells];
        CellIndex driven = new CellIndex();
        for (long key : wake.anchorKeys()) {
            driven.add(CellKeys.x(key), CellKeys.y(key), CellKeys.z(key), 1);
        }
        for (int cell = 0; cell < cells; cell++) {
            FlowCell fragment = shape.fragments().get(cell);
            long key = CellKeys.key(fragment.cellX(), fragment.cellY(), fragment.cellZ());
            double speed = Math.sqrt(wind[cell * 3] * wind[cell * 3] + wind[cell * 3 + 1] * wind[cell * 3 + 1] + wind[cell * 3 + 2] * wind[cell * 3 + 2]);
            boolean plain = speed < EVICT_SPEED && field.trackedShare(cell) < EVICT_FRACTION && Math.abs(field.temperature(cell) - wake.ambientKelvin()) < EVICT_KELVIN;
            int was = wake.quiet().getOrDefault(key, 0);
            int quiet = plain ? was + ADAPT_INTERVAL : Math.min(0, was);
            wake.quiet().put(key, quiet);
            calm[cell] = !source[cell] && quiet >= RoomFlowSystem.SLEEP_TICKS && !driven.touches(fragment.cellX(), fragment.cellY(), fragment.cellZ(), fragment.span()) && !covered(level, fragment);
            if (!calm[cell]) {
                busyBlocks.add(growBlock(fragment));
            }
            if (boundary[cell]) {
                edgeBlocks.add(growBlock(fragment));
            }
        }
        for (int cell = 0; cell < cells; cell++) {
            long block = growBlock(shape.fragments().get(cell));
            if (edgeBlocks.contains(block) && !busyBlocks.contains(block)) {
                evict.add(cell);
            }
        }
        growth.sort(Comparator.comparingDouble(Growth::speed).reversed());
        for (Growth next : growth) {
            grow.add(next.fragment());
        }
    }

    /**
     * The key of the aligned 8 m block a cell is in. A wake claims and gives up open air by these.
     */
    private static long growBlock(FlowCell fragment) {
        return CellKeys.key(Math.floorDiv(fragment.cellX(), GROW_BLOCK) * GROW_BLOCK, Math.floorDiv(fragment.cellY(), GROW_BLOCK) * GROW_BLOCK, Math.floorDiv(fragment.cellZ(), GROW_BLOCK) * GROW_BLOCK);
    }

    /**
     * Starts building a wake's field for a shape in the background, with the gas waiting for it.
     */
    private static void start(List<OutdoorWake> wakes, OutdoorWake wake, WakeShape shape, DoubleFunction<Volume> ambient) {
        if (shape.fragments().isEmpty()) {
            wakes.remove(wake);
            return;
        }
        begin(wake, shape.fragments(), new CellIndex(shape.fragments()), shape.fragments().size(), () -> shape, null, ambient);
    }

    /**
     * Starts a wake's next build, which works out its shape and then its field.
     *
     * @param planned  The cells it is expected to hold, for a wake merging in before the build ends
     * @param reserved The cells to count for it in the level's budget until it ends
     * @param keepIf   The shape to keep, building nothing, if the new one has the same cells
     */
    private static void begin(OutdoorWake wake, List<FlowCell> planned, CellIndex cells, int reserved, Supplier<WakeShape> shaping, @Nullable WakeShape keepIf, DoubleFunction<Volume> ambient) {
        List<RoomField> seeds = new ArrayList<>(wake.extraSeeds());
        List<OutdoorWake> absorbed = new ArrayList<>(wake.absorbed());
        wake.extraSeeds().clear();
        wake.extraFragments().clear();
        wake.absorbed().clear();
        wake.setRebuild(false);
        double base = wake.baseHeight();
        Volume copy = ambient.apply(Double.isNaN(base) ? meanHeight(planned) : base);
        CompletableFuture<Built> body = CompletableFuture.supplyAsync(() -> {
            WakeShape shape = shaping.get();
            if (shape.fragments().isEmpty() || keepIf != null && shape.sameCells(keepIf)) {
                return new Built(shape, null);
            }
            return new Built(shape, RoomField.assembleWake(shape, copy, base));
        }, BUILDER);
        BUILDS.put(wake, new Build(planned, cells, reserved, seeds, absorbed, body));
    }

    /**
     * Hands each wake whose field was built over to it. The new field takes the gas and motion of the running one, of the
     * wakes merged in and of any other seeds, as they are now. With {@code wait}, waits for builds still running.
     */
    private static void finish(List<OutdoorWake> wakes, boolean wait) {
        for (OutdoorWake wake : new ArrayList<>(wakes)) {
            Build build = BUILDS.get(wake);
            if (build == null || !wait && !build.body.isDone()) {
                continue;
            }
            BUILDS.remove(wake);
            Built result;
            try {
                result = build.body.join();
            } catch (CompletionException exception) {
                Empiric.LOGGER.error("Building an outdoor wake failed", exception);
                if (wake.field() == null) {
                    wakes.remove(wake);
                }
                continue;
            }
            OutdoorWake built = result.wake();
            int pause = result.shape().fragments().size() / FIT_CELLS_PER_TICK;
            if (built == null) {
                if (result.shape().fragments().isEmpty()) {
                    wakes.remove(wake);
                } else {
                    wake.setNextFit(wake.age() + Math.max(pause, RESIZE_INTERVAL));
                }
                continue;
            }
            RoomField next = built.field();
            List<RoomField> seeds = new ArrayList<>();
            if (wake.field() != null) {
                seeds.add(wake.field());
            }
            seeds.addAll(build.seeds);
            double dropped = wake.excessOutside(next);
            for (OutdoorWake other : build.absorbed) {
                if (other.field() != null) {
                    seeds.add(other.field());
                    dropped += other.excessOutside(next);
                }
            }
            next.takeSeeds(seeds);
            next.keepQuiet(seeds);
            Long2IntOpenHashMap quiet = new Long2IntOpenHashMap();
            for (FlowCell fragment : built.shape().fragments()) {
                long key = CellKeys.key(fragment.cellX(), fragment.cellY(), fragment.cellZ());
                quiet.put(key, wake.quiet().containsKey(key) ? wake.quiet().get(key) : -GRACE_TICKS);
            }
            wake.quiet().clear();
            wake.quiet().putAll(quiet);
            wake.takeOver(built, dropped);
            wake.setNextFit(wake.age() + pause);
        }
    }

    /**
     * The wake holding an oct, running or with its first field still being built, or null.
     */
    @Nullable
    private static OutdoorWake containing(List<OutdoorWake> wakes, OctPos oct) {
        long blockX = Math.floorDiv(oct.getLongX(), 4L);
        long blockY = Math.floorDiv(oct.getLongY(), 4L);
        long blockZ = Math.floorDiv(oct.getLongZ(), 4L);
        for (OutdoorWake wake : wakes) {
            if (wake.field() != null && wake.field().cellAt(oct.getLongX(), oct.getLongY(), oct.getLongZ()) >= 0) {
                return wake;
            }
            Build build = BUILDS.get(wake);
            if (build != null && build.cells.touches(blockX, blockY, blockZ, 1)) {
                return wake;
            }
        }
        return null;
    }

    /**
     * Whether a wake, running or being built, has a cell in any of the aligned cubes of {@code size} blocks at these keys.
     */
    private static boolean overlaps(OutdoorWake wake, LongOpenHashSet cubes, int size) {
        Build build = BUILDS.get(wake);
        for (long cube : cubes) {
            long x = CellKeys.x(cube);
            long y = CellKeys.y(cube);
            long z = CellKeys.z(cube);
            if (build != null && build.cells.touches(x, y, z, size) || wake.field() != null && wake.cells().touches(x, y, z, size)) {
                return true;
            }
        }
        return false;
    }

    private static LongOpenHashSet keys(WakeShape shape) {
        LongOpenHashSet keys = new LongOpenHashSet(shape.fragments().size());
        for (FlowCell fragment : shape.fragments()) {
            int span = fragment.span();
            for (int dx = 0; dx < span; dx++) {
                for (int dy = 0; dy < span; dy++) {
                    for (int dz = 0; dz < span; dz++) {
                        keys.add(CellKeys.key(fragment.cellX() + dx, fragment.cellY() + dy, fragment.cellZ() + dz));
                    }
                }
            }
        }
        return keys;
    }

    private record Growth(FlowCell fragment, double speed) {
    }

    private static int cells(List<OutdoorWake> wakes) {
        int total = 0;
        for (OutdoorWake wake : wakes) {
            Build build = BUILDS.get(wake);
            total += Math.max(wake.cellCount(), build == null ? 0 : build.reserved);
        }
        return total;
    }

    /**
     * How many cells a new wake may have, at least {@code least} so its seeds always fit.
     */
    private static int room(List<OutdoorWake> wakes, int least) {
        return Math.min(MAX_WAKE_CELLS, Math.max(least, levelCellLimit - cells(wakes)));
    }

    /**
     * The open air reachable from the seed fragments within {@code radius} cells, the seeds' own cells first, as fragments
     * of the graph, at most {@code limit} of them. Faces to open air past it are its edges.
     */
    private static WakeShape flood(ServerLevel level, NetworkSpace<AtmosphereNetwork> space, RegionGraph graph, List<FlowCell> seeds, int radius, int limit) {
        LiveAir air = new LiveAir(space, graph, OctLevel.get(level));
        Long2ObjectOpenHashMap<IntArrayList> byCell = new Long2ObjectOpenHashMap<>();
        List<FlowCell> fragments = new ArrayList<>();
        IntArrayList depths = new IntArrayList();
        IntArrayList steps = new IntArrayList();
        LongOpenHashSet full = new LongOpenHashSet();
        for (FlowCell seed : seeds) {
            air.forEachOpen(seed.cellX(), seed.cellY(), seed.cellZ(), mask -> {
                if ((mask & seed.mask()) != 0 && fragments.size() < limit && find(byCell, fragments, seed.cellX(), seed.cellY(), seed.cellZ(), mask) < 0) {
                    add(byCell, fragments, depths, new FlowCell(seed.cellX(), seed.cellY(), seed.cellZ(), mask), 0);
                    steps.add(0);
                    if (mask == -1L) {
                        full.add(CellKeys.key(seed.cellX(), seed.cellY(), seed.cellZ()));
                    }
                }
            });
        }
        for (int i = 0; i < fragments.size() && fragments.size() < limit; i++) {
            FlowCell fragment = fragments.get(i);
            int depth = depths.getInt(i);
            int travelled = steps.getInt(i);
            if (radius == 0 || travelled >= radius + COVERED_REACH || depth >= radius && !covered(level, fragment)) {
                continue;
            }
            for (int direction : DIRECTIONS) {
                long plane = OctreeMasks.facePlane(fragment.mask(), direction);
                if (plane == 0) {
                    continue;
                }
                long x = fragment.cellX() + CellKeys.step(direction, 0);
                long y = fragment.cellY() + CellKeys.step(direction, 1);
                long z = fragment.cellZ() + CellKeys.step(direction, 2);
                long neighbour = CellKeys.key(x, y, z);
                if (full.contains(neighbour)) {
                    continue;
                }
                air.forEachOpen(x, y, z, mask -> {
                    if ((plane & OctreeMasks.facePlane(mask, OctreeMasks.opposite(direction))) != 0 && fragments.size() < limit && find(byCell, fragments, x, y, z, mask) < 0) {
                        FlowCell next = new FlowCell(x, y, z, mask);
                        add(byCell, fragments, depths, next, covered(level, next) ? depth : depth + 1);
                        steps.add(travelled + 1);
                        if (mask == -1L) {
                            full.add(neighbour);
                        }
                    }
                });
            }
        }
        List<WakeShape.Edge> edges = new ArrayList<>();
        double[] gas = new double[fragments.size()];
        for (int i = 0; i < fragments.size(); i++) {
            FlowCell fragment = fragments.get(i);
            gas[i] = air.openOcts(fragment.cellX(), fragment.cellY(), fragment.cellZ(), fragment.mask());
            int index = i;
            for (int direction : DIRECTIONS) {
                long plane = OctreeMasks.facePlane(fragment.mask(), direction);
                if (plane == 0) {
                    continue;
                }
                long x = fragment.cellX() + CellKeys.step(direction, 0);
                long y = fragment.cellY() + CellKeys.step(direction, 1);
                long z = fragment.cellZ() + CellKeys.step(direction, 2);
                if (full.contains(CellKeys.key(x, y, z))) {
                    continue;
                }
                air.forEachOpen(x, y, z, mask -> {
                    int shared = Long.bitCount(plane & OctreeMasks.facePlane(mask, OctreeMasks.opposite(direction)));
                    if (shared > 0 && find(byCell, fragments, x, y, z, mask) < 0) {
                        edges.add(new WakeShape.Edge(index, direction, shared));
                    }
                });
            }
        }
        return new WakeShape(fragments, gas, edges);
    }

    /**
     * Whether every oct of a cell's fragment has a block that stops motion somewhere above it.
     */
    @ApiStatus.Internal
    public static boolean covered(Level level, FlowCell fragment) {
        int span = fragment.span();
        for (int dx = 0; dx < span; dx++) {
            for (int dy = span - 1; dy < span; dy++) {
                for (int dz = 0; dz < span; dz++) {
                    long bits = span > 1 ? TOP_LAYER : fragment.mask();
                    while (bits != 0) {
                        int bit = Long.numberOfTrailingZeros(bits);
                        bits &= bits - 1;
                        int x = (int) Math.floorDiv((fragment.cellX() + dx) * 4 + (bit & 3), 2L);
                        int y = (int) Math.floorDiv((fragment.cellY() + dy) * 4 + (bit >> 4), 2L);
                        int z = (int) Math.floorDiv((fragment.cellZ() + dz) * 4 + (bit >> 2 & 3), 2L);
                        if (y >= level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)) {
                            return false;
                        }
                    }
                }
            }
        }
        return true;
    }

    private static void add(Long2ObjectOpenHashMap<IntArrayList> byCell, List<FlowCell> fragments, IntArrayList depths, FlowCell fragment, int depth) {
        byCell.computeIfAbsent(CellKeys.key(fragment.cellX(), fragment.cellY(), fragment.cellZ()), key -> new IntArrayList()).add(fragments.size());
        fragments.add(fragment);
        depths.add(depth);
    }

    private static int find(Long2ObjectOpenHashMap<IntArrayList> byCell, List<FlowCell> fragments, long x, long y, long z, long mask) {
        IntArrayList found = byCell.get(CellKeys.key(x, y, z));
        if (found == null) {
            return -1;
        }
        for (int i = 0; i < found.size(); i++) {
            if ((fragments.get(found.getInt(i)).mask() & mask) != 0) {
                return found.getInt(i);
            }
        }
        return -1;
    }

    private static boolean isOpen(NetworkSpace<AtmosphereNetwork> space, RegionGraph graph, Int2BooleanOpenHashMap open, int node) {
        int component = graph.nodeComponent(node);
        if (!open.containsKey(component)) {
            open.put(component, space.isOpen(component));
        }
        return open.get(component);
    }

    private static boolean isOpenAir(NetworkSpace<AtmosphereNetwork> space, RegionGraph graph, OctPos oct) {
        int component = graph.componentAt(oct.getLongX(), oct.getLongY(), oct.getLongZ());
        return component >= 0 && space.isOpen(component);
    }

    private static boolean loaded(ServerLevel level, OutdoorWake wake) {
        for (long chunk : wake.chunks()) {
            if (!level.hasChunk((int) chunk, (int) (chunk >> 32))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Still open air of a level at a height in blocks, its pressure, temperature and mixture.
     */
    private static Volume ambient(Level level, double height) {
        AtmosphereVolume volume = new AtmosphereVolume();
        volume.updateVolume(AMBIENT_SPACE);
        volume.fill(AtmosphereSystem.ambientAt(level, height));
        return volume;
    }

    /**
     * The mean height of cells in blocks, weighted by their open octs.
     */
    private static double meanHeight(List<FlowCell> cells) {
        double weighted = 0;
        double total = 0;
        for (FlowCell cell : cells) {
            double size = Long.bitCount(cell.mask()) * Math.pow(cell.span(), 3);
            weighted += size * (cell.cellY() + 0.5 * cell.span()) * 2;
            total += size;
        }
        return total > 0 ? weighted / total : 0;
    }

    /**
     * A wake's next field, being built in the background.
     *
     * @param planned  The cells it is expected to hold
     * @param cells    Those cells, so a wake whose first field isn't built yet can be found
     * @param reserved The cells it counts for in the level's budget until it ends
     * @param seeds    Fields besides the running one whose gas the new field takes in
     * @param absorbed Wakes merged in whose running fields the new field takes the gas of
     */
    private record Build(List<FlowCell> planned, CellIndex cells, int reserved, List<RoomField> seeds,
                         List<OutdoorWake> absorbed, CompletableFuture<Built> body) {
    }

    /**
     * What a build made, with a null wake when the shape is empty or kept.
     */
    private record Built(WakeShape shape, @Nullable OutdoorWake wake) {
    }

    /**
     * Open air read straight from the graph. Main thread only.
     */
    private static final class LiveAir {

        private final NetworkSpace<AtmosphereNetwork> space;
        private final RegionGraph graph;
        private final OctLevel octLevel;
        private final Int2BooleanOpenHashMap open = new Int2BooleanOpenHashMap();

        private LiveAir(NetworkSpace<AtmosphereNetwork> space, RegionGraph graph, OctLevel octLevel) {
            this.space = space;
            this.graph = graph;
            this.octLevel = octLevel;
        }

        private void forEachOpen(long x, long y, long z, LongConsumer visitor) {
            graph.forEachCellFragment(x, y, z, (node, mask) -> {
                if (isOpen(space, graph, open, node)) {
                    visitor.accept(mask);
                }
            });
        }

        private double openOcts(long x, long y, long z, long mask) {
            return RoomField.openOcts(graph, octLevel, x, y, z, mask);
        }
    }

    /**
     * A copy of the open air in the sections around some cells, safe to read on any thread.
     */
    private static final class CapturedAir implements WakeScaling.Air {

        private static final CapturedSection WHOLE = new CapturedSection(null, null, null, 0xFF);

        private final Long2ObjectOpenHashMap<CapturedSection> sections = new Long2ObjectOpenHashMap<>();

        /**
         * Copies every section within reach of the 8 m blocks the fragments are in, and one cell past them. Main thread.
         */
        private static CapturedAir capture(NetworkSpace<AtmosphereNetwork> space, ServerLevel level, List<FlowCell> fragments) {
            LongOpenHashSet keys = new LongOpenHashSet();
            for (FlowCell fragment : fragments) {
                int span = fragment.span();
                long fromX = sectionOf(Math.floorDiv(fragment.cellX(), GROW_BLOCK) * GROW_BLOCK - 1);
                long fromY = sectionOf(Math.floorDiv(fragment.cellY(), GROW_BLOCK) * GROW_BLOCK - 1);
                long fromZ = sectionOf(Math.floorDiv(fragment.cellZ(), GROW_BLOCK) * GROW_BLOCK - 1);
                long toX = sectionOf(Math.floorDiv(fragment.cellX() + span - 1, GROW_BLOCK) * GROW_BLOCK + GROW_BLOCK);
                long toY = sectionOf(Math.floorDiv(fragment.cellY() + span - 1, GROW_BLOCK) * GROW_BLOCK + GROW_BLOCK);
                long toZ = sectionOf(Math.floorDiv(fragment.cellZ() + span - 1, GROW_BLOCK) * GROW_BLOCK + GROW_BLOCK);
                for (long x = fromX; x <= toX; x++) {
                    for (long y = fromY; y <= toY; y++) {
                        for (long z = fromZ; z <= toZ; z++) {
                            keys.add(SectionKeys.pack((int) x, (int) y, (int) z));
                        }
                    }
                }
            }
            space.fillGaps(keys);
            RegionGraph graph = space.graph();
            LiveAir live = new LiveAir(space, graph, OctLevel.get(level));
            CapturedAir air = new CapturedAir();
            for (long key : keys) {
                CapturedSection section = copy(live, graph, SectionKeys.x(key), SectionKeys.y(key), SectionKeys.z(key));
                if (section != null) {
                    air.sections.put(key, section);
                }
            }
            return air;
        }

        @Nullable
        private static CapturedSection copy(LiveAir live, RegionGraph graph, int sectionX, int sectionY, int sectionZ) {
            VoxelSection section = graph.section(sectionX, sectionY, sectionZ);
            if (section == null) {
                return null;
            }
            if (section.isFull() && section.uniformClass() == AtmosphereVoxels.NETWORK_OPEN) {
                LongArrayList found = new LongArrayList(1);
                live.forEachOpen(sectionX * 8L, sectionY * 8L, sectionZ * 8L, found::add);
                return found.isEmpty() ? null : WHOLE;
            }
            int[] start = new int[VoxelSection.CELLS + 1];
            LongArrayList masks = new LongArrayList();
            DoubleArrayList open = new DoubleArrayList();
            for (int cell = 0; cell < VoxelSection.CELLS; cell++) {
                long x = sectionX * 8L + (cell & 7);
                long y = sectionY * 8L + (cell >> 6);
                long z = sectionZ * 8L + (cell >> 3 & 7);
                live.forEachOpen(x, y, z, mask -> {
                    masks.add(mask);
                    open.add(live.openOcts(x, y, z, mask));
                });
                start[cell + 1] = masks.size();
            }
            if (masks.isEmpty()) {
                return null;
            }
            long[] maskArray = masks.toLongArray();
            double[] openArray = open.toDoubleArray();
            int whole = 0;
            for (int group = 0; group < 8; group++) {
                if (isWhole(start, maskArray, openArray, group)) {
                    whole |= 1 << group;
                }
            }
            return new CapturedSection(start, maskArray, openArray, whole);
        }

        private static boolean isWhole(int[] start, long[] masks, double[] open, int group) {
            int lowX = (group & 1) * GROW_BLOCK;
            int lowZ = (group >> 1 & 1) * GROW_BLOCK;
            int lowY = (group >> 2 & 1) * GROW_BLOCK;
            for (int dx = 0; dx < GROW_BLOCK; dx++) {
                for (int dy = 0; dy < GROW_BLOCK; dy++) {
                    for (int dz = 0; dz < GROW_BLOCK; dz++) {
                        int cell = lowX + dx | lowZ + dz << 3 | lowY + dy << 6;
                        int first = start[cell];
                        if (start[cell + 1] - first != 1 || masks[first] != OctreeMasks.ALL || open[first] < Long.SIZE) {
                            return false;
                        }
                    }
                }
            }
            return true;
        }

        private static long sectionOf(long cell) {
            return Math.floorDiv(cell, 8L);
        }

        private static int cellIndex(long x, long y, long z) {
            return (int) Math.floorMod(x, 8L) | (int) Math.floorMod(z, 8L) << 3 | (int) Math.floorMod(y, 8L) << 6;
        }

        @Nullable
        private CapturedSection at(long x, long y, long z) {
            return sections.get(SectionKeys.pack((int) sectionOf(x), (int) sectionOf(y), (int) sectionOf(z)));
        }

        @Override
        public void forEachOpen(long x, long y, long z, LongConsumer visitor) {
            CapturedSection section = at(x, y, z);
            if (section == null) {
                return;
            }
            if (section.start == null) {
                visitor.accept(OctreeMasks.ALL);
                return;
            }
            int cell = cellIndex(x, y, z);
            for (int i = section.start[cell]; i < section.start[cell + 1]; i++) {
                visitor.accept(section.masks[i]);
            }
        }

        @Override
        public boolean wholeGroup(long x, long y, long z) {
            CapturedSection section = at(x, y, z);
            if (section == null) {
                return false;
            }
            int group = (int) Math.floorMod(x, 8L) >> 2 | ((int) Math.floorMod(z, 8L) >> 2) << 1 | ((int) Math.floorMod(y, 8L) >> 2) << 2;
            return (section.wholeGroups >> group & 1) != 0;
        }

        @Override
        public double openOcts(long x, long y, long z, long mask) {
            CapturedSection section = at(x, y, z);
            if (section != null && section.start != null) {
                int cell = cellIndex(x, y, z);
                for (int i = section.start[cell]; i < section.start[cell + 1]; i++) {
                    if (section.masks[i] == mask) {
                        return section.open[i];
                    }
                }
            }
            return Long.bitCount(mask);
        }
    }

    /**
     * The open fragments of a section by cell, with null arrays when the whole section is open air, and which of its 8 groups are all open air as bits.
     */
    private record CapturedSection(int @Nullable [] start, long @Nullable [] masks, double @Nullable [] open,
                                   int wholeGroups) {
    }
}
