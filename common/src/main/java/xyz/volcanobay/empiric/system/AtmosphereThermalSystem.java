package xyz.volcanobay.empiric.system;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.Level;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.CellKeys;
import xyz.volcanobay.empiric.api.atmosphere.flow.RoomField;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.atmosphere.volume.AtmosphereVolume;
import xyz.volcanobay.empiric.api.chemistry.sim.CellHeat;
import xyz.volcanobay.empiric.api.temperature.TemperatureSection;
import xyz.volcanobay.empiric.api.temperature.ThermalMaterials;
import xyz.volcanobay.empiric.core.spatial.OctreeMasks;
import xyz.volcanobay.empiric.core.spatial.SpatialPos;

import java.util.*;

/**
 * Heat moving between the air of a sealed room and the blocks around it. Only runs while both the temperature and atmosphere systems are subscribed.
 * Blocks hand heat to the air and the air hands it to the other walls, and from there the temperature system carries it through the blocks and out into the world.
 */
public final class AtmosphereThermalSystem {

    /**
     * Heat capacity of one mole of gas in J/(mol K).
     */
    public static final double GAS_HEAT_CAPACITY = 29;
    /**
     * The most of a volume's temperature gap a single face may close, so the air can't overshoot the blocks.
     */
    private static final double MAX_FRACTION = 0.5;
    /**
     * The convection coefficient between a room's air and the walls in W/(m2 K), the same in every level. Open air faces use the level's environment instead.
     */
    public static final double INDOOR_CONVECTION = 5;
    /**
     * The temperature change in K the wall heat of one exchange must make in some 2 m block of a sleeping room's air to wake its gas flow.
     */
    public static final double WAKE_KELVIN = 0.5;
    /**
     * How much moving air speeds up a wall's convection under {@code WALL_HEATING}, as {@code k} in
     * {@code h = INDOOR_CONVECTION * (1 + k * sqrt(|v|))} with the speed of the air cell beside the wall in m/s.
     */
    public static final double FORCED_CONVECTION = 1;
    private static final double BLOCK_VOLUME = 8;

    private AtmosphereThermalSystem() {
    }

    /**
     * Tells the temperature solver that the members of an atmosphere network changed, so it looks up which faces touch room air again.
     */
    public static void roomsChanged() {
        RoomAir.changed();
    }

    public static boolean isActive() {
        return TemperatureSystem.TEMPERATURE.isEnabled() && AtmosphereSystem.ATMOSPHERE.isEnabled();
    }

    /**
     * Moves heat between a sealed volume and every block touching it that holds heat, as convection through each touching face using {@link #INDOOR_CONVECTION}.
     * One call covers a second of real time (20 ticks) times the level's time scale. Every face is worked out against the air's temperature at the start, so the result doesn't depend on the order of the faces.
     * A cell takes at most half of its own gap per call however many faces touch the room, so light materials can't overshoot at high time scales.
     * Cells take the exact heat, with no rounding. The temperature solver leaves these faces out of its open air surface loss, so they aren't counted twice.
     * <p>
     * Under {@code WALL_HEATING}, while the room's gas flows, each face trades heat with the air cell next to it rather than the whole room, faster
     * as that air moves ({@link #FORCED_CONVECTION}). A sleeping room wakes when the heat would change some cell's temperature by more than
     * {@link #WAKE_KELVIN}, as next to lava or a fire, and stays awake while it keeps doing so.
     *
     * @return whether the volume's temperature changed
     */
    public static boolean exchange(AtmosphereNetwork network) {
        if (!isActive() || network.isWorldAtmosphere()) {
            return false;
        }
        AtmosphereVolume volume = network.getVolume();
        double capacity = volume.getStateTotal(Volume.State.GAS) * GAS_HEAT_CAPACITY;
        if (capacity <= 0 || volume.getTemperature() <= 0) {
            return false;
        }
        Level level = network.level();
        double before = volume.getTemperature();
        boolean perCell = FlowSystem.WALL_HEATING.isEnabled();
        RoomField field = perCell ? network.flowField() : null;
        double[] velocities = field == null ? null : field.velocities(true);
        Views views = new Views(level);
        Map<SpatialPos, Contact> cells = new LinkedHashMap<>();
        double face = INDOOR_CONVECTION * ThermalMaterials.CELL_AREA;
        double seconds = 20 * 0.05 * TemperatureSystem.timeScale(level);
        network.forEachBoundary((x, y, z, direction) -> {
            TemperatureSection section = views.at(x, y, z);
            int index = TemperatureSection.indexOf(x, y, z);
            double cell = section != null ? section.heatCapacity(index) : TemperatureSystem.heatCapacity(level, x, y, z);
            if (cell <= 0) {
                return;
            }
            SpatialPos member = new SpatialPos(x - step(direction, OctreeMasks.PX, OctreeMasks.NX), y - step(direction, OctreeMasks.PY, OctreeMasks.NY), z - step(direction, OctreeMasks.PZ, OctreeMasks.NZ));
            int airCell = field == null ? -1 : field.cellAt(member.x(), member.y(), member.z());
            Contact contact = cells.computeIfAbsent(new SpatialPos(x, y, z), key -> new Contact(cell));
            contact.conductance += airCell >= 0 ? face * (1 + FORCED_CONVECTION * Math.sqrt(speed(velocities, airCell))) : face;
            contact.air += airCell >= 0 ? field.temperature(airCell) : before;
            contact.members.add(member);
        });
        if (cells.isEmpty() || seconds <= 0) {
            return false;
        }
        double conductance = 0;
        for (Contact contact : cells.values()) {
            contact.conductance = Math.min(contact.conductance, MAX_FRACTION * contact.capacity / seconds);
            conductance += contact.conductance;
        }
        double scale = Math.min(1, capacity * MAX_FRACTION / (conductance * seconds));
        double heat = 0;
        for (Map.Entry<SpatialPos, Contact> entry : cells.entrySet()) {
            SpatialPos pos = entry.getKey();
            Contact contact = entry.getValue();
            TemperatureSection section = views.at(pos.x(), pos.y(), pos.z());
            int index = TemperatureSection.indexOf(pos.x(), pos.y(), pos.z());
            double cell = section != null ? section.kelvin(index) : TemperatureSystem.kelvin(level, pos.x(), pos.y(), pos.z());
            contact.flow = scale * contact.conductance * seconds * (contact.air / contact.members.size() - cell);
            heat += contact.flow;
            if (section != null) {
                CellHeat.apply(section, index, contact.flow, 0, 0);
            } else {
                CellHeat.apply(level, pos.x(), pos.y(), pos.z(), contact.flow, 0, 0);
            }
        }
        double temperature = Math.max(0.01, before - heat / capacity);
        if (perCell) {
            spread(network, cells.values(), capacity, temperature);
        }
        if (temperature != before) {
            volume.setTemperature(temperature);
            return true;
        }
        return false;
    }

    /**
     * Hands each face's heat to the room's air cell next to it, or to the field being built, waking the room first when the heat would warm or cool some 2 m block of its
     * air by more than {@link #WAKE_KELVIN}.
     */
    private static void spread(AtmosphereNetwork network, Collection<Contact> contacts, double capacity, double temperature) {
        Long2DoubleOpenHashMap blocks = new Long2DoubleOpenHashMap();
        for (Contact contact : contacts) {
            double share = -contact.flow / contact.members.size();
            for (SpatialPos member : contact.members) {
                blocks.addTo(CellKeys.ofOct(member.x(), member.y(), member.z()), share);
            }
        }
        double gasVolume = network.getVolume().getGasSpace();
        double blockCapacity = gasVolume > 0 ? capacity * BLOCK_VOLUME / gasVolume : capacity;
        double largest = 0;
        for (double joules : blocks.values()) {
            largest = Math.max(largest, Math.abs(joules));
        }
        boolean uneven = largest > WAKE_KELVIN * blockCapacity;
        RoomField field = network.flowField();
        if (field == null && uneven) {
            RoomFlowSystem.wake(network);
        }
        if (field != null) {
            heatCells(field, contacts, temperature, uneven);
            return;
        }
        RoomField.Snapshot pending = network.pendingFlow();
        if (pending != null) {
            List<Contact> kept = List.copyOf(contacts);
            pending.queue(network.getVolume().getTemperature(), built -> heatCells(built, kept, temperature, uneven));
        }
    }

    /**
     * Hands each face's heat to the air cell next to it. The room's volume holds {@code temperature} after.
     */
    private static void heatCells(RoomField field, Collection<Contact> contacts, double temperature, boolean uneven) {
        for (Contact contact : contacts) {
            double share = -contact.flow / contact.members.size();
            for (SpatialPos member : contact.members) {
                int cell = field.cellAt(member.x(), member.y(), member.z());
                if (cell >= 0) {
                    field.heat(cell, share, temperature);
                }
            }
        }
        if (uneven) {
            field.stir();
        }
    }

    private static double speed(double[] velocities, int cell) {
        double x = velocities[cell * 3];
        double y = velocities[cell * 3 + 1];
        double z = velocities[cell * 3 + 2];
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static int step(int direction, int positive, int negative) {
        return direction == positive ? 1 : direction == negative ? -1 : 0;
    }

    private static final class Contact {

        private final double capacity;
        private final List<SpatialPos> members = new ArrayList<>(2);
        private double conductance;
        private double air;
        private double flow;

        private Contact(double capacity) {
            this.capacity = capacity;
        }
    }

    private static final class Views {

        private final Level level;
        private final Long2ObjectOpenHashMap<TemperatureSection> sections = new Long2ObjectOpenHashMap<>();

        Views(Level level) {
            this.level = level;
        }

        TemperatureSection at(long x, long y, long z) {
            int blockY = (int) Math.floorDiv(y, 2L);
            if (blockY < level.getMinBuildHeight() || blockY >= level.getMaxBuildHeight()) {
                return null;
            }
            int chunkX = (int) Math.floorDiv(x, 32L);
            int chunkZ = (int) Math.floorDiv(z, 32L);
            int sectionIndex = level.getSectionIndex(blockY);
            long key = ((long) chunkX & 0x3FFFFFFL) << 38 | ((long) chunkZ & 0x3FFFFFFL) << 12 | sectionIndex;
            TemperatureSection section = sections.get(key);
            if (section == null) {
                section = TemperatureSystem.section(level, chunkX, sectionIndex, chunkZ, false);
                if (section != null) {
                    sections.put(key, section);
                }
            }
            return section;
        }
    }
}
