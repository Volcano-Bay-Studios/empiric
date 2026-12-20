package xyz.volcanobay.empiric.api.atmosphere.flow;

import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.objects.Reference2DoubleMap;
import it.unimi.dsi.fastutil.objects.Reference2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import xyz.volcanobay.empiric.api.atmosphere.GasConstants;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.atmosphere.volume.ItemVolume;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalComponent;
import xyz.volcanobay.empiric.api.chemistry.ChemicalReaction;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.chemistry.requirement.HeatReactionRequirement;
import xyz.volcanobay.empiric.api.chemistry.sim.Reactions;
import xyz.volcanobay.empiric.api.oct.OctLevel;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.flow.GasField;
import xyz.volcanobay.empiric.core.network.RegionGraph;
import xyz.volcanobay.empiric.core.network.SectionKeys;
import xyz.volcanobay.empiric.core.network.VoxelSection;
import xyz.volcanobay.empiric.core.spatial.OctreeMasks;
import xyz.volcanobay.empiric.system.FlowSystem;

import java.util.*;
import java.util.function.Consumer;

/**
 * The gas of an awake room, spread over its cells. A cell is one fragment of the room's network, the octs of one
 * 4³-oct block of space (2 m across) that connect inside it. The room's {@link Volume} stays the record of what the room
 * holds. The field only says where in the room it is, and takes in what is added to or taken from the volume by
 * spreading it evenly. Only gas is spread, liquids and solids stay in the volume.
 * <p>
 * The gas a room held when it woke moves as one background mixture, which is far cheaper than moving each gas on its
 * own. Gas added after that, in one spot or evenly, is tracked as its own species on top of the background.
 */
public final class RoomField {

    private static final double OCT_VOLUME = 0.125;
    private static final double OCT_FACE = 0.25;
    private static final double OCT = 0.5;
    private static final int BACKGROUND = 0;
    private static final double TRACE = 1.0E-12;
    private static final double PORT_DISTANCE = 1;
    private static final int MAX_SPAN = WakeScaling.LARGEST;
    private static final int[] FORWARD = {OctreeMasks.PX, OctreeMasks.PY, OctreeMasks.PZ};

    private final GasField gas;
    private final Long2IntOpenHashMap firstFragment;
    private final int[] nextFragment;
    private final long[] masks;
    private final long[] keys;
    private final byte[] faceAxes;
    @Nullable
    private final byte[] spans;
    private CellIndex cellIndex;
    private final List<Chemical> tracked = new ArrayList<>();
    private final Reference2IntOpenHashMap<Chemical> index = new Reference2IntOpenHashMap<>();
    private final Reference2DoubleOpenHashMap<Chemical> background = new Reference2DoubleOpenHashMap<>();
    private final Reference2DoubleOpenHashMap<Chemical> committed = new Reference2DoubleOpenHashMap<>();
    private final Map<Object, Port> ports = new LinkedHashMap<>();
    private int[] sideFaces;
    private final Int2IntOpenHashMap sides = new Int2IntOpenHashMap();
    private double committedKelvin;
    private int quietTicks;
    private double[] wind;
    private int chemistryTicks;
    private int lastSubsteps;

    private RoomField(GasField gas, Long2IntOpenHashMap firstFragment, int[] nextFragment, long[] masks, long[] keys, byte[] faceAxes, @Nullable byte[] spans) {
        this.gas = gas;
        this.faceAxes = faceAxes;
        this.spans = spans;
        this.keys = keys;
        this.firstFragment = firstFragment;
        this.nextFragment = nextFragment;
        this.masks = masks;
        index.defaultReturnValue(-1);
    }

    /**
     * Takes what building a room's field needs from the world, which is its cells and, while {@code SEALING} is on, how much of
     * each cell open blocks leave to gas, along with a copy of its volume and the fields it had before a reshape. Main
     * thread only. {@link Snapshot#build} then makes the field on any thread.
     */
    @ApiStatus.Internal
    public static Snapshot snapshot(AtmosphereNetwork room) {
        RegionGraph graph = room.space().graph();
        OctLevel octLevel = OctLevel.get(room.level());
        boolean sealing = FlowSystem.SEALING.isEnabled();
        LongArrayList cellKeys = new LongArrayList();
        LongArrayList fragmentMasks = new LongArrayList();
        DoubleArrayList openOcts = new DoubleArrayList();
        room.forEachFragment((node, key, cell, mask) -> {
            VoxelSection section = graph.section(SectionKeys.x(key), SectionKeys.y(key), SectionKeys.z(key));
            boolean mixed = sealing && section.uniformClass() != AtmosphereVoxels.NETWORK_OPEN;
            int first = cell == RegionGraph.WHOLE ? 0 : cell;
            int last = cell == RegionGraph.WHOLE ? VoxelSection.CELLS - 1 : cell;
            for (int c = first; c <= last; c++) {
                long cellX = SectionKeys.x(key) * 8L + (c & 7);
                long cellY = SectionKeys.y(key) * 8L + (c >> 6);
                long cellZ = SectionKeys.z(key) * 8L + (c >> 3 & 7);
                cellKeys.add(CellKeys.key(cellX, cellY, cellZ));
                fragmentMasks.add(mask);
                openOcts.add(mixed ? openOcts(section, octLevel, cellX, cellY, cellZ, mask) : Long.bitCount(mask));
            }
        });
        List<RoomField> previous = new ArrayList<>(room.previousFlowFields());
        if (room.flowField() != null) {
            previous.add(room.flowField());
        }
        return new Snapshot(cellKeys.toLongArray(), fragmentMasks.toLongArray(), openOcts.toDoubleArray(), room.getVolume().clone(), List.copyOf(previous));
    }

    /**
     * How many octs of a fragment gas has, counting a porous block's octs by the share it leaves open. Main thread only.
     */
    @ApiStatus.Internal
    public static double openOcts(RegionGraph graph, OctLevel octLevel, long cellX, long cellY, long cellZ, long mask) {
        if (!FlowSystem.SEALING.isEnabled()) {
            return Long.bitCount(mask);
        }
        VoxelSection section = graph.section((int) Math.floorDiv(cellX, 8L), (int) Math.floorDiv(cellY, 8L), (int) Math.floorDiv(cellZ, 8L));
        if (section == null || section.uniformClass() == AtmosphereVoxels.NETWORK_OPEN) {
            return Long.bitCount(mask);
        }
        return openOcts(section, octLevel, cellX, cellY, cellZ, mask);
    }

    private static double openOcts(VoxelSection section, OctLevel octLevel, long cellX, long cellY, long cellZ, long mask) {
        double open = 0;
        long bits = mask;
        while (bits != 0) {
            int bit = Long.numberOfTrailingZeros(bits);
            bits &= bits - 1;
            long x = cellX * 4 + (bit & 3);
            long y = cellY * 4 + (bit >> 4);
            long z = cellZ * 4 + (bit >> 2 & 3);
            if (section.memberClass((int) Math.floorMod(x, 32L), (int) Math.floorMod(y, 32L), (int) Math.floorMod(z, 32L)) == AtmosphereVoxels.NETWORK_OPEN) {
                open += 1;
            } else {
                open += AtmosphereVoxels.gasFraction(octLevel.getBlockState(new OctPos(x, y, z)));
            }
        }
        return open;
    }

    /**
     * Builds a field from a snapshot. A room that was reshaped while awake gets only its cells and faces here, and takes
     * its gas from the fields it had before in {@link Snapshot#finish}. Otherwise it fills with the room's gas at rest.
     * Touches nothing but the snapshot, so it may run off the main thread.
     */
    private static RoomField build(Snapshot snapshot) {
        RoomField field = assemble(snapshot.keys, snapshot.masks, snapshot.open, null);
        if (snapshot.previous.isEmpty()) {
            field.fillFrom(snapshot.volume);
        }
        return field;
    }

    /**
     * Builds the cells and faces of a field, with no gas in it yet.
     *
     * @param spans Each cell's size in 4-oct cells per axis, or null when all are 1
     */
    private static RoomField assemble(long[] keys, long[] masks, double[] open, @Nullable byte[] spans) {
        int fragments = masks.length;
        double[] volumes = new double[fragments];
        double[] centreX = new double[fragments];
        double[] centreY = new double[fragments];
        double[] centreZ = new double[fragments];
        for (int i = 0; i < fragments; i++) {
            long key = keys[i];
            double sumX = 0;
            double sumY = 0;
            double sumZ = 0;
            long bits = masks[i];
            while (bits != 0) {
                int bit = Long.numberOfTrailingZeros(bits);
                bits &= bits - 1;
                sumX += (bit & 3) + 0.5;
                sumY += (bit >> 4) + 0.5;
                sumZ += (bit >> 2 & 3) + 0.5;
            }
            int count = Long.bitCount(masks[i]);
            volumes[i] = Math.max(1.0E-4, open[i] * OCT_VOLUME);
            int span = spans == null ? 1 : spans[i];
            centreX[i] = (CellKeys.x(key) * 4 + sumX / count * span) * OCT;
            centreY[i] = (CellKeys.y(key) * 4 + sumY / count * span) * OCT;
            centreZ[i] = (CellKeys.z(key) * 4 + sumZ / count * span) * OCT;
        }
        Long2IntOpenHashMap firstFragment = new Long2IntOpenHashMap(fragments);
        firstFragment.defaultReturnValue(-1);
        int[] nextFragment = new int[fragments];
        GasField.Builder builder = GasField.builder();
        if (spans != null) {
            builder.weighByArea();
        }
        IntArrayList touching = new IntArrayList();
        ByteArrayList axes = new ByteArrayList();
        IntArrayList faceFrom = new IntArrayList();
        IntArrayList faceTo = new IntArrayList();
        DoubleArrayList faceDistance = new DoubleArrayList();
        for (int i = 0; i < fragments; i++) {
            builder.cell(volumes[i], centreY[i]);
            nextFragment[i] = firstFragment.put(keys[i], i);
        }
        for (int i = 0; i < fragments; i++) {
            long key = keys[i];
            for (int axis = 0; axis < 3; axis++) {
                int direction = FORWARD[axis];
                long plane = OctreeMasks.facePlane(masks[i], direction);
                if (plane == 0) {
                    continue;
                }
                int span = spans == null ? 1 : spans[i];
                touching.clear();
                for (int u = 0; u < span; u++) {
                    for (int v = 0; v < span; v++) {
                        long x = CellKeys.x(key) + (axis == 0 ? span : u);
                        long y = CellKeys.y(key) + (axis == 1 ? span : axis == 0 ? u : v);
                        long z = CellKeys.z(key) + (axis == 2 ? span : v);
                        collect(firstFragment, nextFragment, masks, spans, x, y, z, plane, OctreeMasks.opposite(direction), touching, 0);
                    }
                }
                for (int t = 0; t < touching.size(); t += 2) {
                    int j = touching.getInt(t);
                    int shared = touching.getInt(t + 1);
                    double[] centres = axis == 0 ? centreX : axis == 1 ? centreY : centreZ;
                    double distance = Math.max(OCT, centres[j] - centres[i]);
                    builder.face(i, j, shared * OCT_FACE, distance);
                    axes.add((byte) axis);
                    faceFrom.add(i);
                    faceTo.add(j);
                    faceDistance.add(distance);
                }
            }
        }
        pairFaces(builder, fragments, axes, faceFrom, faceTo, faceDistance);
        return new RoomField(builder.build(), firstFragment, nextFragment, masks, keys, axes.toByteArray(), spans);
    }

    /**
     * Adds the cells holding part of one 4³-oct block to a list of cell and shared oct count pairs, adding to a cell's
     * count when it is already listed.
     *
     * @param mask The octs to compare, or with {@code side} at least 0, a face plane to compare to that side of each cell
     * @param from Where in the list a cell found here may already be
     */
    private static void collect(Long2IntOpenHashMap first, int[] next, long[] masks, @Nullable byte[] spans, long x, long y, long z, long mask, int side, IntArrayList found, int from) {
        int largest = spans == null ? 1 : MAX_SPAN;
        for (int size = 1; size <= largest; size *= 2) {
            long key = CellKeys.key(Math.floorDiv(x, size) * size, Math.floorDiv(y, size) * size, Math.floorDiv(z, size) * size);
            for (int j = first.get(key); j >= 0; j = next[j]) {
                if ((spans == null ? 1 : spans[j]) != size) {
                    continue;
                }
                int shared = Long.bitCount(mask & (side >= 0 ? OctreeMasks.facePlane(masks[j], side) : masks[j]));
                if (shared == 0) {
                    continue;
                }
                int at = from;
                while (at < found.size() && found.getInt(at) != j) {
                    at += 2;
                }
                if (at < found.size()) {
                    found.set(at + 1, found.getInt(at + 1) + shared);
                } else {
                    found.add(j);
                    found.add(shared);
                }
            }
        }
    }

    /**
     * Fills a list with the cells of another field that share octs with a cell, as cell and shared oct count pairs.
     */
    private void overlap(int cell, RoomField other, IntArrayList found) {
        found.clear();
        int span = span(cell);
        if (span == 1) {
            collect(other.firstFragment, other.nextFragment, other.masks, other.spans, CellKeys.x(keys[cell]), CellKeys.y(keys[cell]), CellKeys.z(keys[cell]), masks[cell], -1, found, 0);
            return;
        }
        overlapCube(other, other.cellIndex(), CellKeys.x(keys[cell]), CellKeys.y(keys[cell]), CellKeys.z(keys[cell]), span, found);
    }

    /**
     * Adds the cells of another field inside an aligned cube of open air. Skips whatever the other field doesn't reach,
     * so a large cell costs about as much as the cells it overlaps.
     */
    private static void overlapCube(RoomField other, CellIndex index, long x, long y, long z, int size, IntArrayList found) {
        if (!index.touches(x, y, z, size)) {
            return;
        }
        if (size == 1) {
            collect(other.firstFragment, other.nextFragment, other.masks, other.spans, x, y, z, -1L, -1, found, found.size());
            return;
        }
        for (int larger = size; larger <= MAX_SPAN; larger *= 2) {
            long key = CellKeys.key(Math.floorDiv(x, larger) * larger, Math.floorDiv(y, larger) * larger, Math.floorDiv(z, larger) * larger);
            for (int j = other.firstFragment.get(key); j >= 0; j = other.nextFragment[j]) {
                if (other.span(j) == larger) {
                    found.add(j);
                    found.add(64 * size * size * size);
                    return;
                }
            }
        }
        int half = size / 2;
        for (int corner = 0; corner < 8; corner++) {
            overlapCube(other, index, x + (corner & 1) * half, y + (corner >> 1 & 1) * half, z + (corner >> 2 & 1) * half, half, found);
        }
    }

    private CellIndex cellIndex() {
        if (cellIndex == null) {
            cellIndex = new CellIndex();
            for (int cell = 0; cell < keys.length; cell++) {
                cellIndex.add(CellKeys.x(keys[cell]), CellKeys.y(keys[cell]), CellKeys.z(keys[cell]), span(cell));
            }
        }
        return cellIndex;
    }

    /**
     * How many 4-oct cells a cell spans on each axis.
     */
    private int span(int cell) {
        return spans == null ? 1 : spans[cell];
    }

    /**
     * How many octs a cell holds.
     */
    private int octs(int cell) {
        int span = span(cell);
        return Long.bitCount(masks[cell]) * span * span * span;
    }

    /**
     * The cells' sizes, or null when every cell is the smallest size.
     */
    @Nullable
    private static byte[] spans(List<FlowCell> fragments) {
        boolean scaled = false;
        byte[] spans = new byte[fragments.size()];
        for (int i = 0; i < spans.length; i++) {
            spans[i] = (byte) fragments.get(i).span();
            scaled |= spans[i] > 1;
        }
        return scaled ? spans : null;
    }

    /**
     * Fills the field with a volume's gas at rest, as its background mixture.
     */
    private void fillFrom(Volume volume) {
        double total = 0;
        for (ChemicalComponent component : volume.getChemicalComponentsList().values()) {
            double amount = component.getAmount(Volume.State.GAS);
            if (amount > 0) {
                background.put(component.chemical, amount);
                committed.put(component.chemical, amount);
                total += amount;
            }
        }
        for (Reference2DoubleMap.Entry<Chemical> entry : background.reference2DoubleEntrySet()) {
            entry.setValue(total > 0 ? entry.getDoubleValue() / total : 0);
        }
        gas.addSpecies(GasConstants.AIR_MOLAR_MASS, GasConstants.AIR_MOLAR_CV);
        mixBackground();
        double kelvin = volume.getTemperature() > 0 ? volume.getTemperature() : 293.15;
        gas.fill(new double[]{total}, kelvin, GasField.Settings.DEFAULT.gravity());
        committedKelvin = volume.getTemperature();
    }

    /**
     * A field over cells given one by one, holding a volume's gas at rest. Main thread or any, it touches nothing else.
     * Stands in for a sleeping room whose gas has to go somewhere cell by cell, such as into a wake when it is breached.
     */
    @ApiStatus.Internal
    public static RoomField resting(List<FlowCell> fragments, Volume volume) {
        long[] keys = new long[fragments.size()];
        long[] masks = new long[fragments.size()];
        double[] open = new double[fragments.size()];
        for (int i = 0; i < keys.length; i++) {
            FlowCell fragment = fragments.get(i);
            keys[i] = CellKeys.key(fragment.cellX(), fragment.cellY(), fragment.cellZ());
            masks[i] = fragment.mask();
            open[i] = Long.bitCount(fragment.mask()) * Math.pow(fragment.span(), 3);
        }
        RoomField field = assemble(keys, masks, open, spans(fragments));
        field.fillFrom(volume);
        return field;
    }

    /**
     * Builds the cells of an outdoor wake, every one still open air from {@code ambient}. The pressure falls with height
     * from the ambient pressure at {@code baseHeight}, which stays the same through a wake's rebuilds so a cell holds
     * the same open air whatever shape the wake has. Each edge face trades with still open air at its height. Touches
     * nothing but its arguments, so it may run off the main thread. {@link #takeSeeds} then moves the gas in.
     *
     * @param baseHeight In m, or NaN to take the mean height of the cells
     */
    @ApiStatus.Internal
    public static OutdoorWake assembleWake(WakeShape shape, Volume ambient, double baseHeight) {
        int count = shape.fragments().size();
        long[] keys = new long[count];
        long[] masks = new long[count];
        for (int i = 0; i < count; i++) {
            FlowCell fragment = shape.fragments().get(i);
            keys[i] = CellKeys.key(fragment.cellX(), fragment.cellY(), fragment.cellZ());
            masks[i] = fragment.mask();
        }
        RoomField field = assemble(keys, masks, shape.open(), spans(shape.fragments()));
        double total = 0;
        for (ChemicalComponent component : ambient.getChemicalComponentsList().values()) {
            double amount = component.getAmount(Volume.State.GAS);
            if (amount > 0) {
                field.background.put(component.chemical, amount);
                total += amount;
            }
        }
        for (Reference2DoubleMap.Entry<Chemical> entry : field.background.reference2DoubleEntrySet()) {
            entry.setValue(total > 0 ? entry.getDoubleValue() / total : 0);
        }
        field.gas.addSpecies(GasConstants.AIR_MOLAR_MASS, GasConstants.AIR_MOLAR_CV);
        field.mixBackground();
        double kelvin = ambient.getTemperature() > 0 ? ambient.getTemperature() : 293.15;
        double gravity = GasField.Settings.DEFAULT.gravity();
        double base = baseHeight;
        if (Double.isNaN(base)) {
            double weighted = 0;
            double space = 0;
            for (int cell = 0; cell < count; cell++) {
                weighted += field.gas.height(cell) * field.gas.volume(cell);
                space += field.gas.volume(cell);
            }
            base = space > 0 ? weighted / space : 0;
        }
        field.gas.setMoles(0, BACKGROUND, 1);
        double molarMass = field.gas.density(0) * field.gas.volume(0);
        double scale = molarMass * gravity / (GasField.R * kelvin);
        double[] pressure = new double[count];
        double moles = 0;
        for (int cell = 0; cell < count; cell++) {
            pressure[cell] = ambient.getGasPressure() * Math.exp(-scale * (field.gas.height(cell) - base));
            double amount = pressure[cell] * field.gas.volume(cell) / (GasField.R * kelvin);
            field.gas.setMoles(cell, BACKGROUND, amount);
            field.gas.setTemperature(cell, kelvin);
            moles += amount;
        }
        int[] edges = new int[shape.edges().size()];
        for (int i = 0; i < edges.length; i++) {
            WakeShape.Edge edge = shape.edges().get(i);
            int cell = edge.fragment();
            double reach = 4 * OCT * field.span(cell);
            double rise = edge.direction() == OctreeMasks.PY ? reach : edge.direction() == OctreeMasks.NY ? -reach : 0;
            edges[i] = field.gas.addBoundary(cell, edge.octs() * OCT_FACE, reach, rise);
            field.sides.put(edges[i], edge.direction());
            field.lineUp(edges[i], cell, edge.direction(), -1);
            field.gas.setBoundaryFree(edges[i], true);
            field.gas.setReservoir(edges[i], pressure[cell] - field.gas.density(cell) * gravity * rise, kelvin, new double[]{1});
        }
        field.committedKelvin = kelvin;
        return new OutdoorWake(field, shape, pressure, edges, kelvin, moles, base);
    }

    /**
     * Takes the gas and its motion over from the fields a wake is built from, as they are now, where their cells overlap
     * this one's. Main thread only.
     */
    @ApiStatus.Internal
    public void takeSeeds(List<RoomField> seeds) {
        if (seeds.isEmpty()) {
            return;
        }
        seed(seeds);
        inheritMotion(seeds);
    }

    /**
     * For each of this field's cells, the share of its octs that another field's cells hold.
     */
    @ApiStatus.Internal
    public double[] coveredBy(RoomField other) {
        double[] covered = new double[masks.length];
        IntArrayList found = new IntArrayList();
        for (int cell = 0; cell < masks.length; cell++) {
            overlap(cell, other, found);
            int shared = 0;
            for (int t = 1; t < found.size(); t += 2) {
                shared += found.getInt(t);
            }
            covered[cell] = (double) shared / Math.max(1, octs(cell));
        }
        return covered;
    }

    /**
     * Swaps the open air in each cell for the seeds' gas where their cells overlap it, octs for octs.
     */
    private void seed(List<RoomField> seeds) {
        IntArrayList found = new IntArrayList();
        for (int cell = 0; cell < masks.length; cell++) {
            int octs = octs(cell);
            int covered = 0;
            double heat = 0;
            Map<Chemical, Double> arriving = new HashMap<>();
            for (RoomField seed : seeds) {
                overlap(cell, seed, found);
                for (int t = 0; t < found.size(); t += 2) {
                    int j = found.getInt(t);
                    int shared = found.getInt(t + 1);
                    double share = (double) shared / seed.octs(j);
                    covered += shared;
                    double mixture = seed.gas.moles(j, BACKGROUND) * share;
                    for (Reference2DoubleMap.Entry<Chemical> entry : seed.background.reference2DoubleEntrySet()) {
                        arriving.merge(entry.getKey(), mixture * entry.getDoubleValue(), Double::sum);
                    }
                    for (Chemical chemical : seed.tracked) {
                        double amount = seed.gas.moles(j, seed.index.getInt(chemical)) * share;
                        if (amount > 0) {
                            arriving.merge(chemical, amount, Double::sum);
                        }
                    }
                    heat += seed.gas.heatCapacity(j) * seed.gas.temperature(j) * share;
                }
            }
            if (covered == 0) {
                continue;
            }
            double keep = (double) Math.max(0, octs - covered) / octs;
            double kept = gas.heatCapacity(cell) * keep * gas.temperature(cell);
            double[] amounts = toSpecies(arriving);
            for (int s = 0; s < gas.speciesCount(); s++) {
                gas.setMoles(cell, s, gas.moles(cell, s) * keep + (s < amounts.length ? amounts[s] : 0));
            }
            double capacity = gas.heatCapacity(cell);
            if (capacity > 0) {
                gas.setTemperature(cell, (kept + heat) / capacity);
            }
        }
    }

    /**
     * Swaps a room's gas, where this field's cells hold its octs, for what those cells hold. The room's volume is taken
     * to be filled evenly, so it loses the share of its gas that space would hold. Main thread only.
     */
    @ApiStatus.Internal
    public void replaceShare(Volume volume, OctTest inside) {
        double space = 0;
        double heat = 0;
        double capacity = 0;
        Map<Chemical, Double> held = new HashMap<>();
        for (int cell = 0; cell < masks.length; cell++) {
            double share = share(cell, inside);
            if (share <= 0) {
                continue;
            }
            space += gas.volume(cell) * share;
            heat += gas.heatCapacity(cell) * gas.temperature(cell) * share;
            capacity += gas.heatCapacity(cell) * share;
            double mixture = gas.moles(cell, BACKGROUND) * share;
            for (Reference2DoubleMap.Entry<Chemical> entry : background.reference2DoubleEntrySet()) {
                held.merge(entry.getKey(), mixture * entry.getDoubleValue(), Double::sum);
            }
            for (Chemical chemical : tracked) {
                held.merge(chemical, gas.moles(cell, index.getInt(chemical)) * share, Double::sum);
            }
        }
        if (space <= 0 || capacity <= 0) {
            return;
        }
        double fraction = Math.min(1, space / Math.max(1.0E-6, volume.getGasSpace()));
        for (ChemicalComponent component : new ArrayList<>(volume.getChemicalComponentsList().values())) {
            double moles = component.getAmount(Volume.State.GAS) * fraction;
            if (moles > 0) {
                volume.addChemical(component.chemical, -moles, Volume.State.GAS);
            }
        }
        double kelvin = heat / capacity;
        for (Map.Entry<Chemical, Double> entry : held.entrySet()) {
            if (entry.getValue() > 0) {
                mixIn(volume, entry.getKey(), entry.getValue(), kelvin);
            }
        }
    }

    /**
     * Adds gas of several kinds to a cell at one temperature, as much of it as fits going into the background.
     */
    @ApiStatus.Internal
    public void mixInto(int cell, Map<Chemical, Double> gases, double kelvin) {
        double[] amounts = toSpecies(gases);
        for (int s = 0; s < amounts.length; s++) {
            if (amounts[s] > 0) {
                gas.add(cell, s, amounts[s], kelvin);
            }
        }
    }

    /**
     * Every gas the field holds, in its background mixture or tracked on its own.
     */
    public Set<Chemical> chemicals() {
        Set<Chemical> chemicals = new HashSet<>(background.keySet());
        chemicals.addAll(tracked);
        return chemicals;
    }

    /**
     * The share of a cell's gas that is tracked on top of the background mixture.
     */
    public double trackedShare(int cell) {
        double all = gas.moles(cell);
        if (all <= 0) {
            return 0;
        }
        double tracked = all - gas.moles(cell, BACKGROUND);
        return tracked / all;
    }

    /**
     * Whether any of the field's cells holds an oct for which the test passes, checking one oct of each cell.
     */
    @ApiStatus.Internal
    public boolean overlaps(OctTest test) {
        for (int cell = 0; cell < masks.length; cell++) {
            int bit = Long.numberOfTrailingZeros(masks[cell]);
            int span = span(cell);
            for (int dx = 0; dx < span; dx++) {
                for (int dy = 0; dy < span; dy++) {
                    for (int dz = 0; dz < span; dz++) {
                        if (test.test((CellKeys.x(keys[cell]) + dx) * 4 + (bit & 3), (CellKeys.y(keys[cell]) + dy) * 4 + (bit >> 4), (CellKeys.z(keys[cell]) + dz) * 4 + (bit >> 2 & 3))) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /**
     * Each cell as a fragment, for a wake's seeds.
     */
    @ApiStatus.Internal
    public List<FlowCell> fragments() {
        List<FlowCell> fragments = new ArrayList<>(masks.length);
        for (int cell = 0; cell < masks.length; cell++) {
            fragments.add(new FlowCell(CellKeys.x(keys[cell]), CellKeys.y(keys[cell]), CellKeys.z(keys[cell]), masks[cell], span(cell)));
        }
        return fragments;
    }

    /**
     * Pairs each face with the faces on its axis that sit beside it, one cell over on another axis, when both cells on
     * one side are joined to both on the other. Shear between paired faces is damped, never across a wall.
     */
    private static void pairFaces(GasField.Builder builder, int fragments, ByteArrayList axes, IntArrayList from, IntArrayList to, DoubleArrayList distances) {
        int faces = axes.size();
        int[] firstOut = new int[fragments * 3];
        Arrays.fill(firstOut, -1);
        int[] nextOut = new int[faces];
        for (int face = 0; face < faces; face++) {
            int slot = from.getInt(face) * 3 + axes.getByte(face);
            nextOut[face] = firstOut[slot];
            firstOut[slot] = face;
        }
        for (int face = 0; face < faces; face++) {
            int axis = axes.getByte(face);
            int a = from.getInt(face);
            int b = to.getInt(face);
            for (int next = firstOut[b * 3 + axis]; next >= 0; next = nextOut[next]) {
                builder.line(face, next, 0.5 * (distances.getDouble(face) + distances.getDouble(next)));
            }
            for (int across = 0; across < 3; across++) {
                if (across == axis) {
                    continue;
                }
                for (int step = firstOut[a * 3 + across]; step >= 0; step = nextOut[step]) {
                    int besideA = to.getInt(step);
                    for (int other = firstOut[besideA * 3 + axis]; other >= 0; other = nextOut[other]) {
                        int join = joining(firstOut, nextOut, to, b * 3 + across, to.getInt(other));
                        if (join >= 0) {
                            builder.pair(face, other, distances.getDouble(step), step, join);
                        }
                    }
                }
            }
        }
    }

    private static int joining(int[] firstOut, int[] nextOut, IntArrayList to, int slot, int fragment) {
        for (int face = firstOut[slot]; face >= 0; face = nextOut[face]) {
            if (to.getInt(face) == fragment) {
                return face;
            }
        }
        return -1;
    }

    /**
     * The widest face on one side of a cell, or -1.
     */
    private int faceOn(int cell, int direction) {
        if (sideFaces == null) {
            int[] index = new int[masks.length * 6];
            Arrays.fill(index, -1);
            for (int face = 0; face < faceAxes.length; face++) {
                int axis = faceAxes[face] * 2;
                int forward = gas.faceA(face) * 6 + axis + 1;
                int backward = gas.faceB(face) * 6 + axis;
                if (index[forward] < 0 || gas.faceArea(face) > gas.faceArea(index[forward])) {
                    index[forward] = face;
                }
                if (index[backward] < 0 || gas.faceArea(face) > gas.faceArea(index[backward])) {
                    index[backward] = face;
                }
            }
            sideFaces = index;
        }
        return sideFaces[cell * 6 + direction];
    }

    /**
     * Lines a boundary up with the faces it trades momentum with.
     */
    private void lineUp(int boundary, int cell, int direction, int link) {
        int front = link >= 0 ? faceOn(link, direction) : -1;
        gas.setBoundaryLine(boundary, faceOn(cell, OctreeMasks.opposite(direction)), front, (direction & 1) == 1 ? 1 : -1);
    }

    /**
     * Takes the gas of earlier fields of the room. Each old cell hands its gas and heat to the new cells sharing its
     * octs, by oct count. Octs no old cell held get the old fields' mean density and temperature. The result is then
     * brought in line with the volume as usual.
     */
    private void inherit(List<RoomField> previous, Volume volume) {
        double backgroundTotal = 0;
        for (RoomField old : previous) {
            double total = old.gas.totalMoles(BACKGROUND);
            backgroundTotal += total;
            for (Reference2DoubleMap.Entry<Chemical> entry : old.background.reference2DoubleEntrySet()) {
                background.addTo(entry.getKey(), entry.getDoubleValue() * total);
            }
        }
        for (Reference2DoubleMap.Entry<Chemical> entry : background.reference2DoubleEntrySet()) {
            entry.setValue(backgroundTotal > 0 ? entry.getDoubleValue() / backgroundTotal : 0);
        }
        gas.addSpecies(GasConstants.AIR_MOLAR_MASS, GasConstants.AIR_MOLAR_CV);
        mixBackground();
        List<int[]> mapping = new ArrayList<>(previous.size());
        for (RoomField old : previous) {
            int[] to = new int[old.gas.speciesCount()];
            to[BACKGROUND] = BACKGROUND;
            for (Chemical chemical : old.tracked) {
                to[old.index.getInt(chemical)] = trackedIndex(chemical);
            }
            mapping.add(to);
        }
        int speciesCount = gas.speciesCount();
        double[] meanDensity = new double[speciesCount];
        double oldVolume = 0;
        double oldEnergy = 0;
        double oldCapacity = 0;
        for (int p = 0; p < previous.size(); p++) {
            RoomField old = previous.get(p);
            int[] to = mapping.get(p);
            for (int cell = 0; cell < old.gas.cellCount(); cell++) {
                oldVolume += old.gas.volume(cell);
                oldCapacity += old.gas.heatCapacity(cell);
                for (int s = 0; s < to.length; s++) {
                    meanDensity[to[s]] += old.gas.moles(cell, s);
                }
            }
            oldEnergy += old.gas.energy();
        }
        for (int s = 0; s < speciesCount; s++) {
            meanDensity[s] = oldVolume > 0 ? meanDensity[s] / oldVolume : 0;
        }
        double meanKelvin = oldCapacity > 0 ? oldEnergy / oldCapacity : volume.getTemperature();
        double[] amounts = new double[speciesCount];
        IntArrayList found = new IntArrayList();
        for (int cell = 0; cell < masks.length; cell++) {
            Arrays.fill(amounts, 0);
            double heat = 0;
            int covered = 0;
            int octs = octs(cell);
            for (int p = 0; p < previous.size(); p++) {
                RoomField old = previous.get(p);
                int[] to = mapping.get(p);
                overlap(cell, old, found);
                for (int t = 0; t < found.size(); t += 2) {
                    int j = found.getInt(t);
                    int shared = found.getInt(t + 1);
                    double share = (double) shared / old.octs(j);
                    covered += shared;
                    for (int s = 0; s < to.length; s++) {
                        amounts[to[s]] += old.gas.moles(j, s) * share;
                    }
                    heat += old.gas.heatCapacity(j) * old.gas.temperature(j) * share;
                }
            }
            for (int s = 0; s < speciesCount; s++) {
                gas.setMoles(cell, s, amounts[s]);
            }
            double coveredCapacity = gas.heatCapacity(cell);
            double filled = gas.volume(cell) * Math.max(0, octs - covered) / octs;
            for (int s = 0; s < speciesCount; s++) {
                gas.setMoles(cell, s, amounts[s] + meanDensity[s] * filled);
            }
            double capacity = gas.heatCapacity(cell);
            gas.setTemperature(cell, capacity > 0 ? (heat + (capacity - coveredCapacity) * meanKelvin) / capacity : meanKelvin);
        }
        for (Reference2DoubleMap.Entry<Chemical> entry : background.reference2DoubleEntrySet()) {
            committed.addTo(entry.getKey(), entry.getDoubleValue() * gas.totalMoles(BACKGROUND));
        }
        for (Chemical chemical : tracked) {
            committed.addTo(chemical, gas.totalMoles(index.getInt(chemical)));
        }
        double capacity = 0;
        for (int cell = 0; cell < masks.length; cell++) {
            capacity += gas.heatCapacity(cell);
        }
        double kelvin = volume.getTemperature();
        if (capacity > 0 && kelvin > 0) {
            gas.shiftTemperature(kelvin - gas.energy() / capacity);
        }
        committedKelvin = kelvin;
        reconcile(volume);
        inheritMotion(previous);
    }

    /**
     * Carries the moving gas of the fields this one replaces over to it, so a room keeps flowing through a reshape and
     * a breached room's gas keeps going in the wake that takes it over. A
     * face between two cells that were already joined keeps its velocity. A new face takes the mean of its two cells'
     * old velocities along its axis, and each cell takes the old wind of the octs it shares with the old cells. A port or
     * wake edge keeps the velocity of the old one on the same side of the same cell, or else takes its cell's old wind
     * out through it.
     */
    private void inheritMotion(List<RoomField> previous) {
        double[] carried = new double[masks.length * 3];
        int[] shared = new int[masks.length];
        IntArrayList found = new IntArrayList();
        for (RoomField old : previous) {
            double[] oldWind = old.wind();
            for (int cell = 0; cell < masks.length; cell++) {
                overlap(cell, old, found);
                for (int t = 0; t < found.size(); t += 2) {
                    int j = found.getInt(t);
                    int octs = found.getInt(t + 1);
                    for (int axis = 0; axis < 3; axis++) {
                        carried[cell * 3 + axis] += oldWind[j * 3 + axis] * octs;
                    }
                    shared[cell] += octs;
                }
            }
        }
        for (int cell = 0; cell < masks.length; cell++) {
            if (shared[cell] > 0) {
                for (int axis = 0; axis < 3; axis++) {
                    carried[cell * 3 + axis] /= shared[cell];
                }
            }
        }
        List<Long2IntOpenHashMap> oldFaces = new ArrayList<>(previous.size());
        for (RoomField old : previous) {
            oldFaces.add(old.faceIndex());
        }
        for (int face = 0; face < faceAxes.length; face++) {
            int a = gas.faceA(face);
            int b = gas.faceB(face);
            int axis = faceAxes[face];
            double velocity = Double.NaN;
            for (int p = 0; p < previous.size(); p++) {
                velocity = previous.get(p).faceBetween(oldFaces.get(p), keys[a], masks[a], span(a), keys[b], masks[b], span(b), axis);
                if (!Double.isNaN(velocity)) {
                    break;
                }
            }
            if (Double.isNaN(velocity)) {
                velocity = 0.5 * (carried[a * 3 + axis] + carried[b * 3 + axis]);
            }
            if (velocity != 0) {
                gas.setVelocity(face, velocity);
            }
        }
        Long2DoubleOpenHashMap oldSides = new Long2DoubleOpenHashMap();
        for (RoomField old : previous) {
            for (Int2IntMap.Entry entry : old.sides.int2IntEntrySet()) {
                int id = entry.getIntKey();
                if (old.gas.hasBoundary(id) && old.gas.boundaryLink(id) < 0) {
                    oldSides.put(sideKey(old.keys[old.gas.boundaryCell(id)], old.span(old.gas.boundaryCell(id)), entry.getIntValue()), old.gas.boundaryVelocity(id));
                }
            }
        }
        for (Int2IntMap.Entry entry : sides.int2IntEntrySet()) {
            int id = entry.getIntKey();
            if (!gas.hasBoundary(id) || gas.boundaryLink(id) >= 0) {
                continue;
            }
            int cell = gas.boundaryCell(id);
            int direction = entry.getIntValue();
            long key = sideKey(keys[cell], span(cell), direction);
            double velocity = oldSides.containsKey(key) ? oldSides.get(key) : carried[cell * 3 + (direction >> 1)] * ((direction & 1) == 1 ? 1 : -1);
            if (velocity != 0) {
                gas.setBoundaryVelocity(id, velocity);
            }
        }
        wind = carried;
    }

    /**
     * A key for a cell's side, from the cell's key and size and an {@link OctreeMasks} direction.
     */
    private static long sideKey(long cellKey, int span, int direction) {
        return (cellKey * 6 + direction) * (WakeScaling.LARGEST + 1) + span;
    }

    /**
     * The velocity of this field's face along an axis between a fragment of the first cell overlapping {@code maskA}
     * and one of the second overlapping {@code maskB}, both of the given sizes, or NaN when there is none.
     */
    private double faceBetween(Long2IntOpenHashMap faces, long keyA, long maskA, int spanA, long keyB, long maskB, int spanB, int axis) {
        for (int ja = firstFragment.get(keyA); ja >= 0; ja = nextFragment[ja]) {
            if ((masks[ja] & maskA) == 0 || span(ja) != spanA) {
                continue;
            }
            for (int jb = firstFragment.get(keyB); jb >= 0; jb = nextFragment[jb]) {
                if ((masks[jb] & maskB) == 0 || span(jb) != spanB) {
                    continue;
                }
                int face = faces.get(faceKey(ja, jb, axis));
                if (face >= 0) {
                    return gas.velocity(face);
                }
            }
        }
        return Double.NaN;
    }

    /**
     * Each face by the two cells it joins and its axis, as {@link #faceKey} gives them.
     */
    private Long2IntOpenHashMap faceIndex() {
        Long2IntOpenHashMap faces = new Long2IntOpenHashMap(faceAxes.length);
        faces.defaultReturnValue(-1);
        for (int face = 0; face < faceAxes.length; face++) {
            faces.put(faceKey(gas.faceA(face), gas.faceB(face), faceAxes[face]), face);
        }
        return faces;
    }

    private static long faceKey(int a, int b, int axis) {
        return ((long) a * 3 + axis) << 32 | b & 0xFFFFFFFFL;
    }

    /**
     * Shares the gas of a room that is splitting by where the field holds it, after the volume was split by size.
     * Each gas moves between the two volumes so that the new room gets what its cells hold, and each side takes the
     * temperature of its own cells. Main thread only.
     *
     * @param inSplit Whether an oct went to the new room
     */
    @ApiStatus.Internal
    public void shareSplit(Volume ours, Volume theirs, OctTest inSplit) {
        double[] weights = new double[masks.length];
        for (int cell = 0; cell < masks.length; cell++) {
            weights[cell] = share(cell, inSplit);
        }
        Set<Chemical> chemicals = new HashSet<>(ours.getChemicalComponentsList().keySet());
        chemicals.addAll(theirs.getChemicalComponentsList().keySet());
        for (Chemical chemical : chemicals) {
            double fieldTotal = 0;
            double fieldIn = 0;
            for (int cell = 0; cell < masks.length; cell++) {
                double moles = moles(cell, chemical);
                fieldTotal += moles;
                fieldIn += moles * weights[cell];
            }
            if (fieldTotal <= 0) {
                continue;
            }
            double have = theirs.getChemicalAmount(chemical, Volume.State.GAS);
            double total = ours.getChemicalAmount(chemical, Volume.State.GAS) + have;
            double move = Math.max(-have, Math.min(total - have, total * fieldIn / fieldTotal - have));
            if (move != 0) {
                theirs.addChemical(chemical, move, Volume.State.GAS);
                ours.addChemical(chemical, -move, Volume.State.GAS);
            }
        }
        double capacityIn = 0;
        double energyIn = 0;
        double capacityOut = 0;
        double energyOut = 0;
        for (int cell = 0; cell < masks.length; cell++) {
            double capacity = gas.heatCapacity(cell);
            double energy = capacity * gas.temperature(cell);
            capacityIn += capacity * weights[cell];
            energyIn += energy * weights[cell];
            capacityOut += capacity * (1 - weights[cell]);
            energyOut += energy * (1 - weights[cell]);
        }
        if (capacityIn <= 0 || capacityOut <= 0) {
            return;
        }
        double offset = ours.getTemperature() - (energyIn + energyOut) / (capacityIn + capacityOut);
        theirs.setTemperature(energyIn / capacityIn + offset);
        ours.setTemperature(energyOut / capacityOut + offset);
    }

    /**
     * The share of a cell's octs that pass the test. Checks the first and last oct, and every oct when they differ.
     */
    private double share(int cell, OctTest test) {
        long key = keys[cell];
        long mask = masks[cell];
        int span = span(cell);
        if (span > 1) {
            int size = span * 4;
            int inside = 0;
            for (int x = 0; x < size; x++) {
                for (int y = 0; y < size; y++) {
                    for (int z = 0; z < size; z++) {
                        if (test.test(CellKeys.x(key) * 4 + x, CellKeys.y(key) * 4 + y, CellKeys.z(key) * 4 + z)) {
                            inside++;
                        }
                    }
                }
            }
            return (double) inside / (size * size * size);
        }
        int first = Long.numberOfTrailingZeros(mask);
        int last = 63 - Long.numberOfLeadingZeros(mask);
        boolean firstIn = test.test(CellKeys.x(key) * 4 + (first & 3), CellKeys.y(key) * 4 + (first >> 4), CellKeys.z(key) * 4 + (first >> 2 & 3));
        boolean lastIn = test.test(CellKeys.x(key) * 4 + (last & 3), CellKeys.y(key) * 4 + (last >> 4), CellKeys.z(key) * 4 + (last >> 2 & 3));
        if (firstIn == lastIn) {
            return firstIn ? 1 : 0;
        }
        int inside = 0;
        long bits = mask;
        while (bits != 0) {
            int bit = Long.numberOfTrailingZeros(bits);
            bits &= bits - 1;
            if (test.test(CellKeys.x(key) * 4 + (bit & 3), CellKeys.y(key) * 4 + (bit >> 4), CellKeys.z(key) * 4 + (bit >> 2 & 3))) {
                inside++;
            }
        }
        return (double) inside / Long.bitCount(mask);
    }

    /**
     * Sets the background species' molar mass and heat capacity from its mixture.
     */
    private void mixBackground() {
        double mass = 0;
        double capacity = 0;
        for (Reference2DoubleMap.Entry<Chemical> entry : background.reference2DoubleEntrySet()) {
            mass += entry.getDoubleValue() * molarMass(entry.getKey());
            capacity += entry.getDoubleValue() * heatCapacity(entry.getKey());
        }
        gas.setSpecies(BACKGROUND, background.isEmpty() ? GasConstants.AIR_MOLAR_MASS : mass, background.isEmpty() ? GasConstants.AIR_MOLAR_CV : capacity);
    }

    private static double molarMass(Chemical chemical) {
        return Math.max(1.0E-4, chemical.getMolecularWeight() / 1000);
    }

    private static double heatCapacity(Chemical chemical) {
        return Math.max(1, chemical.getHeatCapacity(Volume.State.GAS));
    }

    /**
     * The field species tracking a gas on its own, taking it out of the background mixture first when it is part of
     * it. Each cell keeps its moles and heat, so nothing moves.
     */
    private int promote(Chemical chemical) {
        int s = trackedIndex(chemical);
        double share = background.removeDouble(chemical);
        if (share <= 0) {
            return s;
        }
        for (int cell = 0; cell < masks.length; cell++) {
            double mixture = gas.moles(cell, BACKGROUND);
            gas.setMoles(cell, s, gas.moles(cell, s) + mixture * share);
            gas.setMoles(cell, BACKGROUND, mixture * (1 - share));
        }
        double rest = 1 - share;
        for (Reference2DoubleMap.Entry<Chemical> entry : background.reference2DoubleEntrySet()) {
            entry.setValue(rest > 0 ? entry.getDoubleValue() / rest : 0);
        }
        mixBackground();
        return s;
    }

    /**
     * Runs the given reactions in every cell that holds all the reactants of one of them, as a volume of its own at the
     * cell's temperature, stirred by how fast the cell's gas moves. Gas made or used up stays in the cell, liquids and
     * solids made go to the room's volume, and the room's volume takes every change. Main thread only.
     *
     * @param reactions Reactions whose reactants are all gases, without electrolysis
     * @param stirred   The speed in m/s at which a cell counts as fully stirred
     * @return Whether anything reacted
     */
    @ApiStatus.Internal
    public boolean react(Volume room, List<ChemicalReaction> reactions, double dt, double stirred) {
        if (reactions.isEmpty()) {
            return false;
        }
        double[] speeds = speeds();
        Map<Chemical, double[]> changes = new HashMap<>();
        double joules = 0;
        Set<Chemical> present = new HashSet<>(background.keySet());
        present.addAll(tracked);
        for (int cell = 0; cell < masks.length; cell++) {
            if (!holdsReactants(cell, reactions)) {
                continue;
            }
            Volume scratch = new ItemVolume(gas.volume(cell) * 1000);
            double before = gas.temperature(cell);
            scratch.setTemperature(before);
            Set<Chemical> involved = new HashSet<>();
            for (Chemical chemical : present) {
                double moles = moles(cell, chemical);
                if (moles > TRACE) {
                    scratch.addChemical(chemical, moles, Volume.State.GAS);
                    involved.add(chemical);
                }
            }
            if (!Reactions.step(scratch, Math.min(1, speeds[cell] / stirred), dt)) {
                continue;
            }
            joules += scratch.heatCapacity() * (scratch.getTemperature() - before);
            involved.addAll(scratch.getChemicalComponentsList().keySet());
            for (Chemical chemical : involved) {
                double gasChange = scratch.getChemicalAmount(chemical, Volume.State.GAS) - moles(cell, chemical);
                double[] change = changes.computeIfAbsent(chemical, key -> new double[3]);
                if (Math.abs(gasChange) > TRACE) {
                    int s = promote(chemical);
                    gas.setMoles(cell, s, gas.moles(cell, s) + gasChange);
                    change[Volume.State.GAS.ordinal()] += gasChange;
                }
                change[Volume.State.LIQUID.ordinal()] += scratch.getChemicalAmount(chemical, Volume.State.LIQUID);
                change[Volume.State.SOLID.ordinal()] += scratch.getChemicalAmount(chemical, Volume.State.SOLID);
            }
            gas.setTemperature(cell, scratch.getTemperature());
            present.addAll(scratch.getChemicalComponentsList().keySet());
        }
        if (changes.isEmpty()) {
            return false;
        }
        for (Map.Entry<Chemical, double[]> entry : changes.entrySet()) {
            for (Volume.State state : Volume.State.values()) {
                double change = entry.getValue()[state.ordinal()];
                if (change != 0) {
                    room.addChemical(entry.getKey(), change, state);
                }
            }
            committed.addTo(entry.getKey(), entry.getValue()[Volume.State.GAS.ordinal()]);
        }
        room.addHeat(joules);
        committedKelvin = room.getTemperature();
        return true;
    }

    /**
     * Counts a tick, and says whether the reactions are due, every {@code interval} ticks of this field.
     */
    @ApiStatus.Internal
    public boolean chemistryDue(int interval) {
        if (++chemistryTicks < interval) {
            return false;
        }
        chemistryTicks = 0;
        return true;
    }

    /**
     * Whether some reaction might run in a cell, because the cell is inside its temperature range and holds all its reactants.
     * The other requirements are left to the reaction engine.
     */
    private boolean holdsReactants(int cell, List<ChemicalReaction> reactions) {
        double celsius = gas.temperature(cell) - 273.15;
        for (ChemicalReaction reaction : reactions) {
            HeatReactionRequirement heat = reaction.getRequirements().getHeat();
            if (heat != null && (celsius < heat.getMinimumHeat() || celsius > heat.getMaximumHeat())) {
                continue;
            }
            boolean all = true;
            for (String id : reaction.getReactants().keySet()) {
                Chemical chemical = ChemicalRegistry.getChemical(id);
                if (chemical == null || moles(cell, chemical) <= TRACE) {
                    all = false;
                    break;
                }
            }
            if (all) {
                return true;
            }
        }
        return false;
    }

    /**
     * The field species tracking a gas on top of the background, adding it with none of it yet when it's new.
     */
    private int trackedIndex(Chemical chemical) {
        int found = index.getInt(chemical);
        if (found >= 0) {
            return found;
        }
        int added = gas.addSpecies(molarMass(chemical), heatCapacity(chemical));
        tracked.add(chemical);
        index.put(chemical, added);
        return added;
    }

    /**
     * Brings the field in line with the room's volume. Gas the volume gained since the last call is spread over every
     * cell, gas it lost is taken from every cell in proportion, and a change of the volume's temperature moves every
     * cell's temperature by as much. Main thread only.
     */
    @ApiStatus.Internal
    public void reconcile(Volume volume) {
        double kelvin = volume.getTemperature();
        double shift = kelvin - committedKelvin;
        if (Math.abs(shift) > 1.0E-9) {
            gas.shiftTemperature(shift);
        }
        committedKelvin = kelvin;
        for (Map.Entry<Chemical, ChemicalComponent> entry : volume.getChemicalComponentsList().entrySet()) {
            if (entry.getValue().getAmount(Volume.State.GAS) > 0 && !committed.containsKey(entry.getKey())) {
                committed.put(entry.getKey(), 0);
            }
        }
        for (Chemical chemical : new ArrayList<>(committed.keySet())) {
            double now = volume.getChemicalAmount(chemical, Volume.State.GAS);
            double change = now - committed.getDouble(chemical);
            double tolerance = 1.0E-12 * Math.max(1, now);
            if (change > tolerance) {
                gas.addEverywhere(trackedIndex(chemical), change, kelvin);
            } else if (change < -tolerance) {
                take(chemical, -change);
            }
            committed.put(chemical, now);
        }
    }

    /**
     * Takes a gas out of every cell in proportion, from its own species first, then from the background.
     */
    private void take(Chemical chemical, double amount) {
        int s = index.getInt(chemical);
        double left = amount;
        if (s >= 0) {
            double own = Math.min(left, gas.totalMoles(s));
            gas.remove(s, own);
            left -= own;
        }
        double share = background.getDouble(chemical);
        double total = gas.totalMoles(BACKGROUND);
        if (left <= 0 || share <= 0 || total <= 0) {
            return;
        }
        double removed = Math.min(left, total * share);
        double kept = total - removed;
        if (kept <= 1.0E-12 * total) {
            gas.scaleSpecies(BACKGROUND, 0);
            background.clear();
            mixBackground();
            return;
        }
        for (Reference2DoubleMap.Entry<Chemical> entry : background.reference2DoubleEntrySet()) {
            double moles = total * entry.getDoubleValue() - (entry.getKey() == chemical ? removed : 0);
            entry.setValue(Math.max(0, moles) / kept);
        }
        gas.scaleSpecies(BACKGROUND, kept / total);
        mixBackground();
    }

    /**
     * Puts gas into one cell. The caller has already added it to the room's volume, which then held {@code kelvin}
     * after mixing. Main thread only.
     */
    @ApiStatus.Internal
    public void inject(int cell, Chemical chemical, double moles, double arriving, double kelvin) {
        gas.add(cell, trackedIndex(chemical), moles, arriving);
        committed.addTo(chemical, moles);
        committedKelvin = kelvin;
    }

    /**
     * Puts heat into one cell. The caller has already added it to the room's volume, which then held {@code kelvin}.
     */
    @ApiStatus.Internal
    public void heat(int cell, double joules, double kelvin) {
        gas.addHeat(cell, joules);
        committedKelvin = kelvin;
    }

    /**
     * Drives a cell's gas out through its faces on one side, like a fan. Every face of the cell towards
     * {@code direction} moves at least {@code speed}. When the cell is closed on that side, its faces behind it draw gas
     * in at that speed instead, which then leaves to the sides as it would from a fan blowing at a wall. Main thread only.
     *
     * @param speed In m/s
     * @return How many faces were driven, 0 when the cell has no neighbour along that axis
     */
    public int push(int cell, Direction direction, double speed) {
        int axis = direction.getAxis().ordinal();
        boolean positive = direction.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        int pushed = 0;
        for (int face = 0; face < faceAxes.length; face++) {
            if (faceAxes[face] != axis) {
                continue;
            }
            if (positive && gas.faceA(face) == cell) {
                gas.push(face, speed);
                pushed++;
            } else if (!positive && gas.faceB(face) == cell) {
                gas.push(face, -speed);
                pushed++;
            }
        }
        if (pushed > 0) {
            return pushed;
        }
        for (int face = 0; face < faceAxes.length; face++) {
            if (faceAxes[face] != axis) {
                continue;
            }
            if (positive && gas.faceB(face) == cell) {
                gas.push(face, speed);
                pushed++;
            } else if (!positive && gas.faceA(face) == cell) {
                gas.push(face, -speed);
                pushed++;
            }
        }
        return pushed;
    }

    /**
     * Adds momentum to a cell's gas, as a jet blowing into it does. Each axis' share goes to the cell's faces on that
     * axis, both sides, which all change velocity by that share over the mass of gas they carry together. No face goes
     * faster than the speed of sound in the cell. An axis with no faces loses its share to the walls. Main thread only.
     *
     * @param impulse In N·s, which is kg·m/s
     * @return The share of the impulse that went into the gas, in N·s
     */
    public Vector3d kick(int cell, Vector3dc impulse) {
        Vector3d applied = new Vector3d();
        double density = gas.density(cell);
        double limit = density > 0 ? Math.sqrt(GasField.Settings.DEFAULT.gamma() * gas.pressure(cell) / density) : 0;
        for (int axis = 0; axis < 3; axis++) {
            double share = impulse.get(axis);
            if (share == 0) {
                continue;
            }
            double mass = 0;
            for (int face = 0; face < faceAxes.length; face++) {
                if (faceAxes[face] == axis && (gas.faceA(face) == cell || gas.faceB(face) == cell)) {
                    mass += gas.faceMass(face);
                }
            }
            if (mass <= 0) {
                continue;
            }
            for (int face = 0; face < faceAxes.length; face++) {
                if (faceAxes[face] == axis && (gas.faceA(face) == cell || gas.faceB(face) == cell)) {
                    gas.kick(face, share / mass, limit);
                }
            }
            applied.setComponent(axis, share);
        }
        return applied;
    }

    /**
     * Takes a share of every gas out of one cell. The caller takes the same moles out of the room's volume, so the two
     * stay in step. Main thread only.
     *
     * @param fraction Share of the cell's gas to take, from 0 to 1
     * @return Moles taken of each gas
     */
    public Map<Chemical, Double> drain(int cell, double fraction) {
        Map<Chemical, Double> taken = new HashMap<>();
        double share = Math.max(0, Math.min(1, fraction));
        if (share <= 0) {
            return taken;
        }
        double mixture = gas.moles(cell, BACKGROUND);
        if (mixture > 0) {
            for (Reference2DoubleMap.Entry<Chemical> entry : background.reference2DoubleEntrySet()) {
                taken.merge(entry.getKey(), mixture * share * entry.getDoubleValue(), Double::sum);
            }
            gas.setMoles(cell, BACKGROUND, mixture * (1 - share));
        }
        for (Chemical chemical : tracked) {
            int s = index.getInt(chemical);
            double moles = gas.moles(cell, s);
            if (moles > 0) {
                taken.merge(chemical, moles * share, Double::sum);
                gas.setMoles(cell, s, moles * (1 - share));
            }
        }
        for (Map.Entry<Chemical, Double> entry : taken.entrySet()) {
            committed.addTo(entry.getKey(), -entry.getValue());
        }
        return taken;
    }

    /**
     * Takes up to {@code moles} of one gas out of a cell. The caller takes what this returns out of the room's volume.
     * Main thread only.
     *
     * @return The moles taken, less than asked when the cell holds less
     */
    public double take(int cell, Chemical chemical, double moles) {
        if (moles <= 0 || moles(cell, chemical) <= 0) {
            return 0;
        }
        int s = promote(chemical);
        double amount = Math.min(moles, gas.moles(cell, s));
        gas.setMoles(cell, s, gas.moles(cell, s) - amount);
        committed.addTo(chemical, -amount);
        return amount;
    }

    /**
     * A cell's gas space in m³.
     */
    public double volume(int cell) {
        return gas.volume(cell);
    }

    /**
     * The cell holding an oct, or -1 when the oct isn't part of the room.
     */
    public int cellAt(long x, long y, long z) {
        long cellX = Math.floorDiv(x, 4);
        long cellY = Math.floorDiv(y, 4);
        long cellZ = Math.floorDiv(z, 4);
        long bit = CellKeys.octBit(x, y, z);
        int largest = spans == null ? 1 : MAX_SPAN;
        for (int size = 1; size <= largest; size *= 2) {
            long key = CellKeys.corner(cellX, cellY, cellZ, size);
            for (int i = firstFragment.get(key); i >= 0; i = nextFragment[i]) {
                if (span(i) == size && (masks[i] & bit) != 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    /**
     * Visits every cell once, with the oct at its low corner, its octs per block as a mask, and its size in blocks.
     */
    public void forEachWholeCell(WholeCellVisitor visitor) {
        for (int cell = 0; cell < masks.length; cell++) {
            long key = keys[cell];
            visitor.visit(cell, CellKeys.x(key) * 4, CellKeys.y(key) * 4, CellKeys.z(key) * 4, masks[cell], span(cell));
        }
    }

    /**
     * Visits every 4³-oct block of every cell with the oct at the block's low corner and the cell's octs there as a mask.
     * A larger cell is visited once per block, under the same cell index.
     */
    public void forEachCell(CellVisitor visitor) {
        for (int cell = 0; cell < masks.length; cell++) {
            long key = keys[cell];
            int span = span(cell);
            for (int dx = 0; dx < span; dx++) {
                for (int dy = 0; dy < span; dy++) {
                    for (int dz = 0; dz < span; dz++) {
                        visitor.visit(cell, (CellKeys.x(key) + dx) * 4, (CellKeys.y(key) + dy) * 4, (CellKeys.z(key) + dz) * 4, masks[cell]);
                    }
                }
            }
        }
    }

    /**
     * The fastest speed through any face of each cell in the last step, in m/s.
     */
    public double[] speeds() {
        double[] speeds = new double[gas.cellCount()];
        gas.cellSpeeds(speeds);
        return speeds;
    }

    /**
     * Each cell's gas velocity in m/s, as x, y and z at {@code 3 * cell}: per axis, the mean of the velocities through the
     * cell's faces on that axis.
     */
    public double[] velocities() {
        return velocities(false);
    }

    /**
     * Each cell's wind in m/s, laid out like {@link #velocities()}: the velocity averaged over about the last second, so
     * sloshing and ringing cancel out and only steady currents are left. This is what pushes entities and what the
     * velocity view draws.
     */
    public double[] wind() {
        return wind != null ? wind : velocities(true);
    }

    /**
     * Moves the wind a share of the way towards the last step's velocities. Main thread, once a tick.
     */
    @ApiStatus.Internal
    public void blendWind(double blend) {
        double[] latest = velocities(true);
        if (wind == null || wind.length != latest.length) {
            wind = latest;
            return;
        }
        for (int i = 0; i < wind.length; i++) {
            wind[i] += (latest[i] - wind[i]) * blend;
        }
    }

    /**
     * Each cell's gas velocity like {@link #velocities()}, from the faces' velocities averaged over the last step's
     * substeps when {@code mean} is set, which leaves out sound ringing faster than a tick. Openings and a wake's edges
     * count like faces on their side, so the gas at a vent or a hole is seen going through it.
     */
    public double[] velocities(boolean mean) {
        double[] velocities = new double[masks.length * 3];
        double[] counts = new double[masks.length * 3];
        for (int face = 0; face < faceAxes.length; face++) {
            int axis = faceAxes[face];
            double velocity = mean ? gas.meanVelocity(face) : gas.velocity(face);
            double weight = spans == null ? 1 : gas.faceArea(face);
            int a = gas.faceA(face) * 3 + axis;
            int b = gas.faceB(face) * 3 + axis;
            velocities[a] += velocity * weight;
            velocities[b] += velocity * weight;
            counts[a] += weight;
            counts[b] += weight;
        }
        for (Int2IntMap.Entry entry : sides.int2IntEntrySet()) {
            int boundary = entry.getIntKey();
            if (!gas.hasBoundary(boundary)) {
                continue;
            }
            int direction = entry.getIntValue();
            double outward = mean ? gas.meanBoundaryVelocity(boundary) : gas.boundaryVelocity(boundary);
            int i = gas.boundaryCell(boundary) * 3 + direction / 2;
            double weight = spans == null ? 1 : gas.boundaryArea(boundary);
            velocities[i] += (direction % 2 == 1 ? 1 : -1) * outward * weight;
            counts[i] += weight;
        }
        for (int i = 0; i < velocities.length; i++) {
            if (counts[i] > 0) {
                velocities[i] /= counts[i];
            }
        }
        return velocities;
    }

    public int cellCount() {
        return gas.cellCount();
    }

    public int faceCount() {
        return gas.faceCount();
    }

    /**
     * A cell's pressure in Pa.
     */
    public double pressure(int cell) {
        return gas.pressure(cell);
    }

    /**
     * A cell's temperature in K.
     */
    public double temperature(int cell) {
        return gas.temperature(cell);
    }

    public double moles(int cell, Chemical chemical) {
        int s = index.getInt(chemical);
        return gas.moles(cell, BACKGROUND) * background.getDouble(chemical) + (s < 0 ? 0 : gas.moles(cell, s));
    }

    /**
     * The share of a cell's gas moles that are the given chemical.
     */
    public double fraction(int cell, Chemical chemical) {
        double all = gas.moles(cell);
        return all > 0 ? moles(cell, chemical) / all : 0;
    }

    public double totalMoles(Chemical chemical) {
        int s = index.getInt(chemical);
        return gas.totalMoles(BACKGROUND) * background.getDouble(chemical) + (s < 0 ? 0 : gas.totalMoles(s));
    }

    /**
     * How many species the field moves, the background mixture and each gas tracked on top of it.
     */
    public int speciesCount() {
        return gas.speciesCount();
    }

    /**
     * The heat held by the field's gas, {@code Σ n·c·T} in J.
     */
    public double energy() {
        return gas.energy();
    }

    /**
     * The fastest flow through any face in the last step, in m/s.
     */
    public double maxSpeed() {
        return gas.maxSpeed();
    }

    public int lastSubsteps() {
        return lastSubsteps;
    }

    /**
     * Steps the gas. Touches nothing but the field, so it may run off the main thread.
     */
    @ApiStatus.Internal
    public void step(double dt, GasField.Settings settings) {
        lastSubsteps = gas.step(dt, settings);
    }

    /**
     * Counts a tick towards sleep, and says whether the room has been still long enough to sleep.
     */
    @ApiStatus.Internal
    public boolean readyToSleep(double speed, int ticks) {
        quietTicks = gas.maxSpeed() < speed ? quietTicks + 1 : 0;
        return quietTicks >= ticks;
    }

    /**
     * Carries on counting the ticks the fields this one replaces have been still, from the least still of them.
     */
    @ApiStatus.Internal
    public void keepQuiet(List<RoomField> previous) {
        int least = Integer.MAX_VALUE;
        for (RoomField old : previous) {
            least = Math.min(least, old.quietTicks);
        }
        quietTicks = previous.isEmpty() ? 0 : least;
    }

    /**
     * Keeps the room awake for at least another full settling period.
     */
    @ApiStatus.Internal
    public void stir() {
        quietTicks = 0;
    }

    @ApiStatus.Internal
    public GasField gas() {
        return gas;
    }

    /**
     * Moves every cell's temperature by the change of the room's volume since the field last saw it, as
     * {@link #reconcile} does, but up to a temperature the volume had earlier. Main thread only.
     */
    @ApiStatus.Internal
    public void reconcileKelvin(double kelvin) {
        double shift = kelvin - committedKelvin;
        if (Math.abs(shift) > 1.0E-9) {
            gas.shiftTemperature(shift);
        }
        committedKelvin = kelvin;
    }

    /**
     * The opening a key names, opened on a cell when it is new. Marks it declared for this tick, and openings not declared
     * again by the next {@link #closeUndeclared} close. Main thread only.
     *
     * @param area Open area in m², already multiplied by the discharge coefficient
     */
    @ApiStatus.Internal
    public Port port(Object key, int cell, Direction side, double area, double fan) {
        Port port = ports.get(key);
        if (port == null) {
            port = new Port(gas.addBoundary(cell, area, PORT_DISTANCE, 0), cell);
            ports.put(key, port);
            sides.put(port.boundary, direction(side));
            lineUp(port.boundary, cell, direction(side), -1);
        } else {
            gas.setBoundaryArea(port.boundary, area);
        }
        gas.setFan(port.boundary, fan);
        port.fan = fan;
        port.declared = true;
        return port;
    }

    /**
     * Whether an opening, such as a vent or a fan, is on a cell. Wake edges don't count.
     */
    public boolean hasPort(int cell) {
        for (Port port : ports.values()) {
            if (port.cell == cell) {
                return true;
            }
        }
        return false;
    }

    private static int direction(Direction side) {
        return switch (side) {
            case WEST -> OctreeMasks.NX;
            case EAST -> OctreeMasks.PX;
            case DOWN -> OctreeMasks.NY;
            case UP -> OctreeMasks.PY;
            case NORTH -> OctreeMasks.NZ;
            case SOUTH -> OctreeMasks.PZ;
        };
    }

    /**
     * Whether a fan runs in any opening, which holds a pressure difference with the gas still.
     */
    @ApiStatus.Internal
    public boolean hasFan() {
        for (Port port : ports.values()) {
            if (port.fan != 0) {
                return true;
            }
        }
        return false;
    }

    @ApiStatus.Internal
    public Collection<Port> ports() {
        return ports.values();
    }

    /**
     * Closes every opening not declared since the last call, and clears the marks. Main thread only.
     */
    @ApiStatus.Internal
    public void closeUndeclared() {
        Iterator<Port> iterator = ports.values().iterator();
        while (iterator.hasNext()) {
            Port port = iterator.next();
            if (!port.declared) {
                gas.removeBoundary(port.boundary);
                sides.remove(port.boundary);
                iterator.remove();
            } else {
                port.declared = false;
            }
        }
    }

    /**
     * Puts a space of its own, such as a pipe or another room, behind an opening. Main thread only.
     */
    @ApiStatus.Internal
    public void ghostSpace(Port port, Map<Chemical, Double> contents, double kelvin, double volume) {
        gas.setGhost(port.boundary, toSpecies(contents), kelvin, volume);
    }

    /**
     * Puts another cell of this field behind an opening, such as the far side of a fan inside the room. Gas through it
     * moves between the two cells within each substep and never leaves the room. Main thread only.
     */
    @ApiStatus.Internal
    public void link(Port port, int cell) {
        gas.setLink(port.boundary, cell);
        lineUp(port.boundary, port.cell, sides.get(port.boundary), cell);
    }

    /**
     * Puts a reservoir no flow changes behind an opening, such as the open air or a vacuum. Main thread only.
     */
    @ApiStatus.Internal
    public void ghostReservoir(Port port, double pressure, double kelvin, Map<Chemical, Double> composition) {
        gas.setReservoir(port.boundary, pressure, kelvin, toSpecies(composition));
    }

    /**
     * Settles what crossed an opening in the last step into the room's volume. Gas that left the field leaves the
     * volume, gas that came in joins it at the temperature it arrived with. Main thread only.
     *
     * @return Moles of each gas that left the room, negative for gas that came in
     */
    @ApiStatus.Internal
    public Map<Chemical, Double> settle(Port port, Volume volume) {
        int boundary = port.boundary;
        if (gas.boundaryLink(boundary) >= 0) {
            double out = 0;
            for (int s = 0; s < gas.speciesCount(); s++) {
                out += gas.crossed(boundary, s);
            }
            port.out = out;
            port.arrivingKelvin = gas.ghostTemperature(boundary);
            port.cellKelvin = gas.temperature(port.cell);
            return Map.of();
        }
        Map<Chemical, Double> moved = new HashMap<>();
        double mixture = gas.crossed(boundary, BACKGROUND);
        if (mixture != 0) {
            for (Reference2DoubleMap.Entry<Chemical> entry : background.reference2DoubleEntrySet()) {
                moved.merge(entry.getKey(), mixture * entry.getDoubleValue(), Double::sum);
            }
        }
        for (Chemical chemical : tracked) {
            double amount = gas.crossed(boundary, index.getInt(chemical));
            if (amount != 0) {
                moved.merge(chemical, amount, Double::sum);
            }
        }
        double arriving = gas.ghostTemperature(boundary);
        double out = 0;
        for (Map.Entry<Chemical, Double> entry : moved.entrySet()) {
            double amount = entry.getValue();
            if (amount > 0) {
                double taken = Math.min(amount, volume.getChemicalAmount(entry.getKey(), Volume.State.GAS));
                volume.addChemical(entry.getKey(), -taken, Volume.State.GAS);
            } else if (amount < 0) {
                mixIn(volume, entry.getKey(), -amount, arriving);
            }
            committed.addTo(entry.getKey(), -amount);
            out += amount;
        }
        committedKelvin = volume.getTemperature();
        port.out = out;
        port.arrivingKelvin = arriving;
        port.cellKelvin = gas.temperature(port.cell);
        return moved;
    }

    /**
     * Closes an opening until it is set again, when nothing is on its far side. Main thread only.
     */
    @ApiStatus.Internal
    public void shut(Port port) {
        gas.setBoundaryArea(port.boundary, 0);
    }

    /**
     * The speed of the gas through an opening in the last step, in m/s, positive out of the room.
     */
    public double speed(Port port) {
        return gas.meanBoundaryVelocity(port.boundary);
    }

    /**
     * Turns gas amounts into this field's species. As much as fits the background mixture goes into it, and only what
     * is left over is tracked on its own, so plain air doesn't add a species per gas.
     */
    private double[] toSpecies(Map<Chemical, Double> contents) {
        double mixture = Double.POSITIVE_INFINITY;
        for (Reference2DoubleMap.Entry<Chemical> entry : background.reference2DoubleEntrySet()) {
            if (entry.getDoubleValue() > 0) {
                mixture = Math.min(mixture, contents.getOrDefault(entry.getKey(), 0.0) / entry.getDoubleValue());
            }
        }
        if (!Double.isFinite(mixture)) {
            mixture = 0;
        }
        Map<Chemical, Double> rest = new HashMap<>();
        for (Map.Entry<Chemical, Double> entry : contents.entrySet()) {
            double left = entry.getValue() - mixture * background.getDouble(entry.getKey());
            if (left > TRACE * Math.max(1, entry.getValue())) {
                rest.put(entry.getKey(), left);
                trackedIndex(entry.getKey());
            }
        }
        double[] amounts = new double[gas.speciesCount()];
        amounts[BACKGROUND] = mixture;
        for (Map.Entry<Chemical, Double> entry : rest.entrySet()) {
            amounts[index.getInt(entry.getKey())] = entry.getValue();
        }
        return amounts;
    }

    /**
     * Adds gas to a volume at its own temperature, mixing the two by heat capacity.
     */
    @ApiStatus.Internal
    public static void mixIn(Volume volume, Chemical chemical, double moles, double kelvin) {
        double capacity = volume.heatCapacity();
        double incoming = moles * chemical.getHeatCapacity(Volume.State.GAS);
        double before = volume.getTemperature();
        volume.addChemical(chemical, moles, Volume.State.GAS);
        volume.setTemperature(capacity + incoming > 0 ? (capacity * before + incoming * kelvin) / (capacity + incoming) : kelvin);
    }

    /**
     * One opening of the room, a boundary face of its field.
     */
    @ApiStatus.Internal
    public static final class Port {

        private final int boundary;
        private final int cell;
        private boolean declared;
        private double fan;
        private double out;
        private double arrivingKelvin;
        private double cellKelvin;
        private Opening.Target target;

        private Port(int boundary, int cell) {
            this.boundary = boundary;
            this.cell = cell;
        }

        public int cell() {
            return cell;
        }

        /**
         * Moles that left the room through the opening in the last settled step, negative when gas came in.
         */
        public double out() {
            return out;
        }

        /**
         * The temperature of the gas that came in during the last settled step.
         */
        public double arrivingKelvin() {
            return arrivingKelvin;
        }

        /**
         * The temperature of the room's cell at the opening when the last step was settled.
         */
        public double cellKelvin() {
            return cellKelvin;
        }

        /**
         * What the far side settles into, as set by whoever opened it.
         */
        @Nullable
        public Opening.Target target() {
            return target;
        }

        public void setTarget(@Nullable Opening.Target target) {
            this.target = target;
        }
    }

    /**
     * What a room's field is built from, taken on the main thread by {@link #snapshot}. The field is built on a worker
     * and handed to the room a tick later. Edits that need a cell wait here until then.
     */
    @ApiStatus.Internal
    public static final class Snapshot {

        private final long[] keys;
        private final long[] masks;
        private final double[] open;
        private final Volume volume;
        private final List<RoomField> previous;
        private final List<Edit> edits = new ArrayList<>();
        private Long2IntOpenHashMap firstFragment;
        private int[] nextFragment;
        private volatile RoomField built;

        private Snapshot(long[] keys, long[] masks, double[] open, Volume volume, List<RoomField> previous) {
            this.keys = keys;
            this.masks = masks;
            this.open = open;
            this.volume = volume;
            this.previous = previous;
        }

        /**
         * Builds the field. Touches nothing but the snapshot, so it may run off the main thread.
         */
        public void build() {
            if (built == null) {
                built = RoomField.build(this);
            }
        }

        public boolean isBuilt() {
            return built != null;
        }

        /**
         * The fields the room had when this was taken, whose gas and motion the built field carries on.
         */
        public List<RoomField> replaces() {
            return previous;
        }

        /**
         * The built field, or null before {@link #build}.
         */
        @Nullable
        public RoomField field() {
            return built;
        }

        /**
         * Whether the room held an oct when the snapshot was taken. Main thread only.
         */
        public boolean contains(long x, long y, long z) {
            if (firstFragment == null) {
                firstFragment = new Long2IntOpenHashMap(keys.length);
                firstFragment.defaultReturnValue(-1);
                nextFragment = new int[keys.length];
                for (int i = 0; i < keys.length; i++) {
                    nextFragment[i] = firstFragment.put(keys[i], i);
                }
            }
            long key = CellKeys.key(Math.floorDiv(x, 4), Math.floorDiv(y, 4), Math.floorDiv(z, 4));
            long bit = OctreeMasks.bit((int) Math.floorMod(x, 4L), (int) Math.floorMod(y, 4L), (int) Math.floorMod(z, 4L));
            for (int i = firstFragment.get(key); i >= 0; i = nextFragment[i]) {
                if ((masks[i] & bit) != 0) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Keeps an edit for the field until it is built. The room's volume had {@code kelvin} just before the edit,
         * so the field is brought to that temperature before the edit runs.
         */
        public void queue(double kelvin, Consumer<RoomField> edit) {
            edits.add(new Edit(kelvin, edit));
        }

        /**
         * Takes the gas and its motion over from the fields this one replaces, as they are now, then runs the queued
         * edits on the built field in order and brings it in line with the volume. The old fields may have kept
         * running while this one was built. Main thread only.
         */
        public RoomField finish(Volume current) {
            RoomField field = built;
            if (!previous.isEmpty()) {
                field.inherit(previous, current);
            }
            for (Edit edit : edits) {
                field.reconcileKelvin(edit.kelvin);
                edit.edit.accept(field);
            }
            edits.clear();
            field.reconcile(current);
            return field;
        }

        private record Edit(double kelvin, Consumer<RoomField> edit) {
        }
    }

    @FunctionalInterface
    public interface OctTest {

        boolean test(long x, long y, long z);
    }

    @FunctionalInterface
    public interface CellVisitor {

        void visit(int cell, long x, long y, long z, long mask);
    }

    @FunctionalInterface
    public interface WholeCellVisitor {

        void visit(int cell, long x, long y, long z, long mask, int span);
    }
}
