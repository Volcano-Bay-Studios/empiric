package xyz.volcanobay.empiric.api.atmosphere.flow;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.core.flow.GasField;

import java.util.ArrayList;
import java.util.List;

/**
 * A patch of open air that flows, such as the air around a breached room while it vents or in front of a fan outdoors.
 * Its field is the record of the gas in its cells. Where it meets the rest of the open air, gas trades with still air at
 * the planet's pressure, which falls with height. It grows where its gas moves out of it or carries something the open
 * air doesn't, and gives up cells that have gone back to plain open air, so it follows the flow. It goes back to plain
 * open air once nothing drives it and it has been still for a while.
 * <p>
 * A wake keeps its identity while it is rebuilt for a new shape, in the background. Its field keeps running until the
 * new one takes over, so {@link #field} changes between ticks.
 */
public final class OutdoorWake {

    private RoomField field;
    private WakeShape shape;
    private double[] ambientPressure;
    private int[] edges;
    private double ambientKelvin;
    private double ambientMoles;
    private double baseHeight;
    private LongOpenHashSet chunks;
    private double vented;
    private int age;
    private int nextFit;
    private boolean rebuild;
    private final Long2IntOpenHashMap anchors = new Long2IntOpenHashMap();
    private final Long2IntOpenHashMap quiet = new Long2IntOpenHashMap();
    private final List<RoomField> extraSeeds = new ArrayList<>();
    private final List<FlowCell> extraFragments = new ArrayList<>();
    private final List<OutdoorWake> absorbed = new ArrayList<>();
    private CellIndex cells = new CellIndex();

    OutdoorWake(RoomField field, WakeShape shape, double[] ambientPressure, int[] edges, double ambientKelvin, double ambientMoles, double baseHeight) {
        set(field, shape, ambientPressure, edges, ambientKelvin, ambientMoles, baseHeight);
    }

    /**
     * A wake whose first field is still being built.
     */
    @ApiStatus.Internal
    public OutdoorWake() {
        this.shape = new WakeShape(List.of(), new double[0], List.of());
        this.ambientPressure = new double[0];
        this.edges = new int[0];
        this.chunks = new LongOpenHashSet();
        this.baseHeight = Double.NaN;
    }

    private void set(RoomField field, WakeShape shape, double[] ambientPressure, int[] edges, double ambientKelvin, double ambientMoles, double baseHeight) {
        this.field = field;
        this.shape = shape;
        this.ambientPressure = ambientPressure;
        this.edges = edges;
        this.ambientKelvin = ambientKelvin;
        this.ambientMoles = ambientMoles;
        this.baseHeight = baseHeight;
        this.chunks = new LongOpenHashSet();
        for (FlowCell fragment : shape.fragments()) {
            long highX = Math.floorDiv(fragment.cellX() + fragment.span() - 1, 8L);
            long highZ = Math.floorDiv(fragment.cellZ() + fragment.span() - 1, 8L);
            for (long x = Math.floorDiv(fragment.cellX(), 8L); x <= highX; x++) {
                for (long z = Math.floorDiv(fragment.cellZ(), 8L); z <= highZ; z++) {
                    chunks.add(chunkKey(x, z));
                }
            }
        }
        this.cells = new CellIndex(shape.fragments());
    }

    /**
     * The running field, or null while the wake's first field is being built.
     */
    @Nullable
    public RoomField field() {
        return field;
    }

    @ApiStatus.Internal
    public WakeShape shape() {
        return shape;
    }

    @ApiStatus.Internal
    public int[] edges() {
        return edges;
    }

    /**
     * The temperature of still open air around the wake.
     */
    public double ambientKelvin() {
        return ambientKelvin;
    }

    /**
     * The height in m at which the wake's still open air is at the ambient pressure, NaN before its first field.
     */
    @ApiStatus.Internal
    public double baseHeight() {
        return baseHeight;
    }

    /**
     * Each chunk the wake has cells in, as {@code ChunkPos.asLong} packs them.
     */
    @ApiStatus.Internal
    public LongOpenHashSet chunks() {
        return chunks;
    }

    /**
     * Which blocks the wake's cells cover.
     */
    @ApiStatus.Internal
    public CellIndex cells() {
        return cells;
    }

    /**
     * How many cells the wake has.
     */
    public int cellCount() {
        return shape.fragments().size();
    }

    /**
     * Steps the gas and counts what left through the edge. Touches nothing but the wake.
     */
    @ApiStatus.Internal
    public void step(double dt, GasField.Settings settings) {
        field.step(dt, settings);
        GasField gas = field.gas();
        for (int edge : edges) {
            for (int s = 0; s < gas.speciesCount(); s++) {
                vented += gas.crossed(edge, s);
            }
        }
    }

    /**
     * Moles that have left the wake into the rest of the open air, less what came in.
     */
    public double vented() {
        return vented;
    }

    /**
     * Moles the wake holds over what still open air would hold in its cells.
     */
    public double excess() {
        if (field == null) {
            return 0;
        }
        double total = 0;
        for (int cell = 0; cell < field.cellCount(); cell++) {
            total += field.gas().moles(cell);
        }
        return total - ambientMoles;
    }

    /**
     * The moles still open air holds in one of the wake's cells.
     */
    private double ambientMoles(int cell) {
        return ambientPressure[cell] * field.volume(cell) / (GasField.R * ambientKelvin);
    }

    /**
     * Moles over still open air that this wake's field holds in octs another field leaves out, which go to the open air
     * when that field takes over.
     */
    @ApiStatus.Internal
    public double excessOutside(RoomField next) {
        if (field == null) {
            return 0;
        }
        double[] covered = field.coveredBy(next);
        double total = 0;
        for (int cell = 0; cell < covered.length; cell++) {
            total += (1 - covered[cell]) * (field.gas().moles(cell) - ambientMoles(cell));
        }
        return total;
    }

    /**
     * Hands over to a newly built body, whose field already took the gas in. Gas left out of it counts as vented.
     *
     * @param dropped Moles over still open air that the old fields held where the new one has no cells
     */
    @ApiStatus.Internal
    public void takeOver(OutdoorWake built, double dropped) {
        double base = Double.isNaN(baseHeight) ? built.baseHeight : baseHeight;
        set(built.field, built.shape, built.ambientPressure, built.edges, built.ambientKelvin, built.ambientMoles, base);
        vented += dropped;
    }

    /**
     * Takes in what another wake vented, as it merges into this one.
     */
    @ApiStatus.Internal
    public void addVented(double moles) {
        vented += moles;
    }

    /**
     * Ticks since the wake was made. Moves on once a tick.
     */
    @ApiStatus.Internal
    public int age() {
        return age;
    }

    @ApiStatus.Internal
    public void age(int ticks) {
        age += ticks;
    }

    /**
     * The age before which this wake shouldn't work out its shape again.
     */
    public int nextFit() {
        return nextFit;
    }

    public void setNextFit(int age) {
        nextFit = age;
    }

    /**
     * Keeps a cell from being given up and the wake from ending, for {@code ticks} from now. Keyed by cell.
     */
    @ApiStatus.Internal
    public void anchor(long cellKey, int ticks) {
        int until = age + ticks;
        if (anchors.get(cellKey) < until) {
            anchors.put(cellKey, until);
        }
    }

    @ApiStatus.Internal
    public boolean anchored(long cellKey) {
        return anchors.get(cellKey) > age;
    }

    /**
     * Whether anything still drives the wake, and drops the anchors that ran out.
     */
    @ApiStatus.Internal
    public boolean anchored() {
        anchors.long2IntEntrySet().removeIf(entry -> entry.getIntValue() <= age);
        return !anchors.isEmpty();
    }

    /**
     * The blocks that something drives or drove lately, by key.
     */
    @ApiStatus.Internal
    public LongSet anchorKeys() {
        return anchors.keySet();
    }

    @ApiStatus.Internal
    public int anchorCount() {
        return anchors.size();
    }

    @ApiStatus.Internal
    public void takeAnchors(OutdoorWake other) {
        for (Long2IntMap.Entry entry : other.anchors.long2IntEntrySet()) {
            anchor(entry.getLongKey(), entry.getIntValue() - other.age);
        }
    }

    /**
     * For each cell, by key, how many ticks it has been back to plain open air, negative while new.
     */
    @ApiStatus.Internal
    public Long2IntOpenHashMap quiet() {
        return quiet;
    }

    /**
     * Whether the wake's shape should be worked out again, such as after the open air around it changed.
     */
    @ApiStatus.Internal
    public boolean wantsRebuild() {
        return rebuild;
    }

    @ApiStatus.Internal
    public void setRebuild(boolean rebuild) {
        this.rebuild = rebuild;
    }

    /**
     * Fields whose gas the next build takes in, such as a breached room's or a wake merging into this one.
     */
    @ApiStatus.Internal
    public List<RoomField> extraSeeds() {
        return extraSeeds;
    }

    /**
     * Cells the next build adds, such as a breached room's.
     */
    @ApiStatus.Internal
    public List<FlowCell> extraFragments() {
        return extraFragments;
    }

    /**
     * Wakes merged into this one whose gas the next build takes in.
     */
    @ApiStatus.Internal
    public List<OutdoorWake> absorbed() {
        return absorbed;
    }

    private static long chunkKey(long x, long z) {
        return x & 0xFFFFFFFFL | (z & 0xFFFFFFFFL) << 32;
    }
}
