package xyz.volcanobay.empiric.system;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import xyz.volcanobay.empiric.api.atmosphere.GasConstants;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.FlowModule;
import xyz.volcanobay.empiric.api.atmosphere.flow.Opening;
import xyz.volcanobay.empiric.api.atmosphere.flow.OutdoorWake;
import xyz.volcanobay.empiric.api.atmosphere.flow.RoomField;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.atmosphere.volume.ItemVolume;
import xyz.volcanobay.empiric.api.attachment.EmpiricAttachments;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalComponent;
import xyz.volcanobay.empiric.api.chemistry.ChemicalReaction;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.chemistry.sim.VolumeExchange;
import xyz.volcanobay.empiric.api.move.SubLevelSpace;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.flow.GasField;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.system.ForkJoinExecutor;

import java.util.*;
import java.util.concurrent.atomic.LongAccumulator;
import java.util.concurrent.atomic.LongAdder;

/**
 * Gas flow inside sealed rooms, the {@code FLOW} segment. A room sleeps as its single volume until something wakes it,
 * then its gas is spread over its cells and moves by pressure and buoyancy every tick. Once every face has been
 * still for {@link #SLEEP_TICKS} ticks the room sleeps again. Fields are readied on the main thread by
 * {@link #prepare}, then stepped one room per task in parallel by {@link RoomFlowStepSystem} in the late phase. A room
 * that wakes is snapshotted on the main thread and its field built on a worker, handed over the next tick.
 */
public final class RoomFlowSystem {

    /**
     * Seconds of flow per server tick.
     */
    public static final double DT = 0.05;
    /**
     * The face speed in m/s under which a room counts as still.
     */
    public static final double SLEEP_SPEED = 0.02;
    /**
     * How many still ticks in a row put a room to sleep.
     */
    public static final int SLEEP_TICKS = 100;
    /**
     * How many ticks apart the reactions in each cell of an awake room run.
     */
    public static final int CHEMISTRY_INTERVAL = 5;
    /**
     * The speed in m/s at which a cell's gas counts as fully stirred for its reactions.
     */
    public static final double STIRRED_SPEED = 1;
    /**
     * The gas space in m³ of one whole cell, a 4³-oct block of open air, used to scale changes to a sleeping room.
     */
    public static final double CELL_VOLUME = 8;
    /**
     * The pressure difference in Pa across an opening that wakes a sleeping room. Smaller ones trade through its volume.
     */
    public static final double OPENING_WAKE_PASCALS = 50;
    /**
     * Seconds the wind averages the gas velocity over, see {@link RoomField#wind}.
     */
    public static final double WIND_SECONDS = 1;

    private static final double CHOKE = 0.5787;
    private static final double MAX_VOLUME_RATE = 20;

    private static final ForkJoinExecutor EXECUTOR = new ForkJoinExecutor();
    private static final LongAdder ROOMS = new LongAdder();
    private static final LongAdder CELLS = new LongAdder();
    private static final LongAdder FACES = new LongAdder();
    private static final LongAdder BUILT = new LongAdder();
    private static final LongAdder NANOS = new LongAdder();
    private static final LongAccumulator SUBSTEPS = new LongAccumulator(Math::max, 0);
    private static Stats last = new Stats(0, 0, 0, 0, 0, 0);

    private RoomFlowSystem() {
    }

    /**
     * Wakes a room. Its gas spreads over its cells from the next tick on, once its field is built on a worker. Until
     * then, gas and heat put at an oct wait for the field. Outdoor air and rooms on the client never wake, nor does
     * anything while {@code FLOW} is off.
     *
     * @return Whether the room is awake now
     */
    public static boolean wake(AtmosphereNetwork room) {
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, room.level());
        if (module == null || !room.isAttached() || room.isWorldAtmosphere()) {
            return false;
        }
        if (room.flowField() == null && room.pendingFlow() == null) {
            room.setPendingFlow(RoomField.snapshot(room));
        }
        module.awake().add(room);
        return true;
    }

    /**
     * Keeps a room that was reshaped while awake awake, so its next tick builds its new field from the old ones. A room
     * that can't be awake lets them go.
     */
    @ApiStatus.Internal
    public static void resume(AtmosphereNetwork room) {
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, room.level());
        if (module == null || !room.isAttached() || room.isWorldAtmosphere()) {
            room.setFlowField(null);
            return;
        }
        module.awake().add(room);
    }

    /**
     * Puts an awake room back to sleep. Its volume already holds everything, so only the spread is lost.
     */
    public static void sleep(AtmosphereNetwork room) {
        room.setFlowField(null);
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, room.level());
        if (module != null) {
            module.awake().remove(room);
        }
    }

    /**
     * The field of the awake room holding an oct, or null.
     */
    @Nullable
    public static RoomField field(Level level, OctPos pos) {
        AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).existingNetwork(pos.getLongX(), pos.getLongY(), pos.getLongZ());
        if (room != null && room.isWorldAtmosphere()) {
            OutdoorWake wake = OutdoorWakeSystem.at(level, pos);
            return wake == null ? null : wake.field();
        }
        return room == null ? null : room.flowField();
    }

    /**
     * Adds gas to the room holding an oct. It goes into the room's volume as usual, mixing temperatures by heat
     * capacity. When {@code FLOW} is on the room wakes and the gas starts out in the oct's cell, once the room's field
     * is built if it was asleep.
     *
     * @param kelvin The temperature of the incoming gas
     * @return Whether the gas went, or will go, into a cell, false when it only went into the volume or the oct isn't
     * in a room
     */
    public static boolean inject(Level level, OctPos pos, Chemical chemical, double moles, double kelvin) {
        AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(pos);
        OctPos world = outside(level, pos, room);
        if (world != null) {
            return inject(level, world, chemical, moles, kelvin);
        }
        if (room == null) {
            return false;
        }
        if (room.isWorldAtmosphere()) {
            return outdoors(level, pos, (field, cell) -> field.inject(cell, chemical, moles, kelvin, kelvin));
        }
        Volume volume = room.getVolume();
        RoomField field = prepared(room);
        double before = volume.getTemperature();
        if (!volume.isReservoir()) {
            mixIn(volume, chemical, moles, kelvin);
            room.markDirty();
        }
        double mixed = volume.getTemperature();
        return edit(room, field, pos, before, (cellField, cell) -> cellField.inject(cell, chemical, moles, kelvin, mixed));
    }

    /**
     * Adds heat to the room holding an oct, or takes it away when negative. It goes into the room's volume as usual.
     * When {@code FLOW} is on the room wakes and the heat starts out in the oct's cell, once the room's field is built
     * if it was asleep.
     *
     * @return Whether the heat went, or will go, into a cell
     */
    public static boolean heat(Level level, OctPos pos, double joules) {
        AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(pos);
        OctPos world = outside(level, pos, room);
        if (world != null) {
            return heat(level, world, joules);
        }
        if (room == null) {
            return false;
        }
        if (room.isWorldAtmosphere()) {
            return outdoors(level, pos, (field, cell) -> field.heat(cell, joules, field.temperature(cell)));
        }
        if (room.getVolume().isReservoir()) {
            return false;
        }
        RoomField field = prepared(room);
        double before = room.getVolume().getTemperature();
        room.getVolume().addHeat(joules);
        room.markDirty();
        double after = room.getVolume().getTemperature();
        return edit(room, field, pos, before, (cellField, cell) -> cellField.heat(cell, joules, after));
    }

    /**
     * The world oct an edit goes to instead when its oct is open air in a sub-level's plot, so exhaust and heat from
     * blocks on a sub-level act on the world around it. Null for an oct in a room or outside any plot.
     */
    @Nullable
    private static OctPos outside(Level level, OctPos pos, @Nullable AtmosphereNetwork room) {
        if (room != null && !room.isWorldAtmosphere()) {
            return null;
        }
        return SubLevelSpace.toWorld(level, pos);
    }

    /**
     * Runs an edit on the outdoor wake's cell holding an oct of open air, and keeps the wake going. With no wake there
     * yet, asks for one from next tick, so a jet or fan left running in a breached room keeps driving its gas.
     *
     * @return Whether the edit ran
     */
    private static boolean outdoors(Level level, OctPos pos, CellEdit edit) {
        if (!FlowSystem.FLOW.isEnabled() || level.isClientSide()) {
            return false;
        }
        OutdoorWake wake = OutdoorWakeSystem.at(level, pos);
        if (wake == null) {
            OutdoorWakeSystem.request(level, pos);
            return false;
        }
        RoomField field = wake.field();
        int cell = field.cellAt(pos.getLongX(), pos.getLongY(), pos.getLongZ());
        if (cell < 0) {
            return false;
        }
        OutdoorWakeSystem.drive(wake, pos);
        edit.apply(field, cell);
        field.stir();
        return true;
    }

    /**
     * Runs an edit on the cell holding an oct, now when the room's field is up, or once it is built when it is still
     * being built. The volume had {@code kelvin} just before the change the edit adds to the field.
     *
     * @return Whether the oct has a cell, now or in the field being built
     */
    private static boolean edit(AtmosphereNetwork room, @Nullable RoomField field, OctPos pos, double kelvin, CellEdit edit) {
        long x = pos.getLongX();
        long y = pos.getLongY();
        long z = pos.getLongZ();
        if (field != null) {
            int cell = field.cellAt(x, y, z);
            if (cell < 0) {
                return false;
            }
            edit.apply(field, cell);
            field.stir();
            return true;
        }
        RoomField.Snapshot pending = room.pendingFlow();
        if (pending == null || !pending.contains(x, y, z)) {
            return false;
        }
        pending.queue(kelvin, built -> {
            int cell = built.cellAt(x, y, z);
            if (cell >= 0) {
                edit.apply(built, cell);
                built.stir();
            }
        });
        return true;
    }

    /**
     * Blows the gas at an oct along a direction, like a fan or jet. Every face of the oct's cell on that side moves at
     * least {@code speed}. The room wakes. Call it every tick to keep blowing.
     *
     * @param speed In m/s
     * @return Whether a face was driven, false when the room can't wake or the cell has no neighbour on that side
     */
    public static boolean blow(Level level, OctPos pos, Direction direction, double speed) {
        AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(pos);
        OctPos world = outside(level, pos, room);
        if (world != null) {
            Vector3d turned = SubLevelSpace.directionToWorld(level, pos, new Vector3d(direction.getStepX(), direction.getStepY(), direction.getStepZ()));
            return blow(level, world, Direction.getNearest(turned.x, turned.y, turned.z), speed);
        }
        if (room == null) {
            return false;
        }
        if (room.isWorldAtmosphere()) {
            boolean[] pushed = {false};
            outdoors(level, pos, (field, cell) -> pushed[0] = field.push(cell, direction, speed) > 0);
            return pushed[0];
        }
        RoomField field = prepared(room);
        int cell = field == null ? -1 : field.cellAt(pos.getLongX(), pos.getLongY(), pos.getLongZ());
        if (cell < 0 || field.push(cell, direction, speed) == 0) {
            return false;
        }
        field.stir();
        return true;
    }

    /**
     * Adds momentum to the gas at an oct, as a jet blowing into it does, through {@link RoomField#kick}. The room wakes.
     *
     * @param impulse In N·s
     * @return The share that went into the gas, zero when the room can't wake or the oct has no cell yet
     */
    public static Vector3d kick(Level level, OctPos pos, Vector3dc impulse) {
        AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(pos);
        OctPos world = outside(level, pos, room);
        if (world != null) {
            return kick(level, world, SubLevelSpace.directionToWorld(level, pos, new Vector3d(impulse)));
        }
        if (room == null) {
            return new Vector3d();
        }
        if (room.isWorldAtmosphere()) {
            Vector3d applied = new Vector3d();
            outdoors(level, pos, (field, cell) -> applied.set(field.kick(cell, impulse)));
            return applied;
        }
        RoomField field = prepared(room);
        int cell = field == null ? -1 : field.cellAt(pos.getLongX(), pos.getLongY(), pos.getLongZ());
        if (cell < 0) {
            return new Vector3d();
        }
        field.stir();
        return field.kick(cell, impulse);
    }

    /**
     * Takes a share of the gas around an oct out of its room, out of the world. While the room flows it comes out of the
     * oct's cell. Otherwise it comes out of the room's volume, scaled down by the share of the room one cell holds
     * ({@link #CELL_VOLUME}). Outdoor air is never drained.
     *
     * @param fraction Share of the cell's gas to take, from 0 to 1
     * @return The moles taken
     */
    public static double drain(Level level, OctPos pos, double fraction) {
        AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(pos);
        if (room == null || room.getVolume().isReservoir() || fraction <= 0) {
            return 0;
        }
        Volume volume = room.getVolume();
        RoomField field = prepared(room);
        int cell = field == null ? -1 : field.cellAt(pos.getLongX(), pos.getLongY(), pos.getLongZ());
        double total = 0;
        if (cell >= 0) {
            for (Map.Entry<Chemical, Double> entry : field.drain(cell, fraction).entrySet()) {
                volume.addChemical(entry.getKey(), -entry.getValue(), Volume.State.GAS);
                total += entry.getValue();
            }
            field.stir();
        } else {
            double share = Math.min(1, fraction) * Math.min(1, CELL_VOLUME / Math.max(CELL_VOLUME, volume.getGasSpace()));
            for (ChemicalComponent component : new ArrayList<>(volume.getChemicalComponentsList().values())) {
                double moles = component.getAmount(Volume.State.GAS) * share;
                if (moles > 0) {
                    volume.addChemical(component.chemical, -moles, Volume.State.GAS);
                    total += moles;
                }
            }
        }
        if (total > 0) {
            room.markDirty();
        }
        return total;
    }

    /**
     * Takes up to {@code moles} of one gas out of the room holding an oct, from the oct's cell while the room flows.
     * Outdoor air gives any amount without changing.
     *
     * @return The moles taken
     */
    public static double take(Level level, OctPos pos, Chemical chemical, double moles) {
        AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(pos);
        if (room == null || moles <= 0) {
            return 0;
        }
        Volume volume = room.getVolume();
        if (volume.isReservoir()) {
            return volume.getChemicalAmount(chemical, Volume.State.GAS) > 0 ? moles : 0;
        }
        RoomField field = prepared(room);
        int cell = field == null ? -1 : field.cellAt(pos.getLongX(), pos.getLongY(), pos.getLongZ());
        double taken;
        if (cell >= 0) {
            taken = field.take(cell, chemical, moles);
            field.stir();
        } else {
            taken = Math.min(moles, volume.getChemicalAmount(chemical, Volume.State.GAS));
        }
        if (taken > 0) {
            volume.addChemical(chemical, -taken, Volume.State.GAS);
            room.markDirty();
        }
        return taken;
    }

    /**
     * Joins another volume to the gas at an oct through an opening, like a vent, and runs
     * {@link VolumeExchange#equalize} between them for one step. While the room flows the gas comes from and goes into
     * the oct's cell, so a vent fills or empties the space in front of it first. Otherwise it trades with the whole
     * room's volume, or with outdoor air.
     *
     * @param other     The volume on the far side, such as a pipe's
     * @param flow      Rate in 1/s at which the pressure difference closes
     * @param diffusion Rate in 1/s at which the two mixtures blend
     * @param dt        Step in seconds
     * @return Moles of gas that left {@code other}, negative if gas came into it
     */
    public static double exchange(Level level, OctPos pos, Volume other, double flow, double diffusion, double dt) {
        AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(pos);
        if (room == null) {
            return 0;
        }
        Volume volume = room.getVolume();
        RoomField field = volume.isReservoir() ? null : prepared(room);
        int cell = field == null ? -1 : field.cellAt(pos.getLongX(), pos.getLongY(), pos.getLongZ());
        if (cell < 0) {
            double moved = VolumeExchange.equalize(other, volume, flow, diffusion, dt);
            if (!volume.isReservoir() && moved != 0) {
                room.markDirty();
            }
            return moved;
        }
        double arriving = other.getTemperature();
        ItemVolume local = new ItemVolume(field.volume(cell) * 1000);
        local.setTemperature(field.temperature(cell));
        Map<Chemical, Double> before = new HashMap<>();
        for (Chemical chemical : volume.getChemicalComponentsList().keySet()) {
            double moles = field.moles(cell, chemical);
            if (moles > 0) {
                local.addChemical(chemical, moles, Volume.State.GAS);
                before.put(chemical, moles);
            }
        }
        double moved = VolumeExchange.equalize(other, local, flow, diffusion, dt);
        Set<Chemical> changed = new LinkedHashSet<>(before.keySet());
        changed.addAll(local.getChemicalComponentsList().keySet());
        boolean any = false;
        for (Chemical chemical : changed) {
            double change = local.getChemicalAmount(chemical, Volume.State.GAS) - before.getOrDefault(chemical, 0.0);
            if (change > 1.0E-12) {
                mixIn(volume, chemical, change, arriving);
                field.inject(cell, chemical, change, arriving, volume.getTemperature());
                any = true;
            } else if (change < -1.0E-12) {
                double taken = field.take(cell, chemical, -change);
                volume.addChemical(chemical, -taken, Volume.State.GAS);
                any = true;
            }
        }
        if (any) {
            room.markDirty();
            field.stir();
        }
        return moved;
    }

    /**
     * Opens a room's air at an oct to something else for this tick, such as a vent into a pipe or a hole into a vacuum.
     * Call it every tick the opening stays open, from one side only. While the room flows, gas moves through the
     * opening from the oct's cell by the pressure difference, and the room keeps moving while it does. A sleeping room
     * wakes when the difference, with the fan's pressure, is more than {@link #OPENING_WAKE_PASCALS}, and smaller ones
     * trade through its volume. A room stays awake while a fan runs in one of its openings.
     * Outdoor air never wakes and trades through the planet's volume.
     *
     * @param side The side of the oct's cell the opening is on
     * @return Moles of gas that left the room through it in the last tick, negative when gas came in
     */
    public static double open(Level level, OctPos pos, Direction side, Opening opening) {
        AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(pos);
        if (room == null || opening.area() <= 0) {
            return 0;
        }
        RoomField field = room.flowField();
        double imbalance = room.getVolume().getGasPressure() + opening.fan() - farPressure(level, room, opening.target());
        if (field == null && !room.getVolume().isReservoir() && Math.abs(imbalance) > OPENING_WAKE_PASCALS) {
            wake(room);
        }
        if (field == null) {
            return throughVolume(level, room, opening);
        }
        int cell = field.cellAt(pos.getLongX(), pos.getLongY(), pos.getLongZ());
        if (cell < 0) {
            return 0;
        }
        double area = opening.area() * Math.max(0, Math.min(1, opening.dischargeCoefficient()));
        RoomField.Port port = field.port(new PortKey(cell, side, identity(opening.target())), cell, side, area, opening.fan());
        if (port.target() == null) {
            port.setTarget(opening.target());
            refresh(level, room, field, port);
        }
        return port.out();
    }

    /**
     * Closes a room's openings no longer declared and sets what is behind the rest as it is now.
     */
    private static void ports(Level level, AtmosphereNetwork room, RoomField field) {
        field.closeUndeclared();
        for (RoomField.Port port : field.ports()) {
            refresh(level, room, field, port);
        }
    }

    /**
     * Settles what crossed every awake room's openings in this tick's step, on the main thread right after it.
     */
    private static void settlePorts() {
        EmpiricAttachments.LEVEL.forEachLoaded(Side.SERVER, attachment -> {
            FlowModule module = FlowSystem.FLOW.get(attachment);
            if (module == null) {
                return;
            }
            for (AtmosphereNetwork room : new ArrayList<>(module.awake())) {
                RoomField field = room.flowField();
                if (field == null || !room.isAttached()) {
                    continue;
                }
                for (RoomField.Port port : field.ports()) {
                    Map<Chemical, Double> moved = field.settle(port, room.getVolume());
                    if (!moved.isEmpty()) {
                        settleFar(attachment.level(), room, port, moved);
                        room.markDirty();
                    }
                }
            }
        });
    }

    /**
     * Sets what is behind an opening from the far side as it is now.
     */
    private static void refresh(Level level, AtmosphereNetwork room, RoomField field, RoomField.Port port) {
        double kelvin = field.temperature(port.cell());
        switch (port.target()) {
            case Opening.Space space -> {
                Volume far = space.volume();
                field.ghostSpace(port, gases(far), far.getTemperature() > 0 ? far.getTemperature() : kelvin, far.getGasSpace());
            }
            case Opening.Toward toward -> {
                AtmosphereNetwork other = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(toward.oct());
                if (other == room) {
                    int front = field.cellAt(toward.oct().getLongX(), toward.oct().getLongY(), toward.oct().getLongZ());
                    if (front < 0 || front == port.cell()) {
                        field.shut(port);
                        return;
                    }
                    field.link(port, front);
                    return;
                }
                if (other == null) {
                    field.shut(port);
                    return;
                }
                Volume far = other.getVolume();
                RoomField otherField = other.flowField();
                int otherCell = otherField == null ? -1 : otherField.cellAt(toward.oct().getLongX(), toward.oct().getLongY(), toward.oct().getLongZ());
                if (far.isReservoir()) {
                    OutdoorWake wake = OutdoorWakeSystem.at(level, toward.oct());
                    int wakeCell = wake == null ? -1 : wake.field().cellAt(toward.oct().getLongX(), toward.oct().getLongY(), toward.oct().getLongZ());
                    if (wakeCell >= 0) {
                        OutdoorWakeSystem.drive(wake, toward.oct());
                        field.ghostSpace(port, contents(wake.field(), wakeCell), wake.field().temperature(wakeCell), wake.field().volume(wakeCell));
                    } else {
                        OutdoorWakeSystem.request(level, toward.oct());
                        Volume outside = AtmosphereSystem.outsideAt(level, far, AtmosphereSystem.worldHeight(level, toward.oct()));
                        field.ghostReservoir(port, outside.getGasPressure(), outside.getTemperature(), gases(outside));
                    }
                } else if (otherCell >= 0) {
                    field.ghostSpace(port, contents(otherField, otherCell), otherField.temperature(otherCell), otherField.volume(otherCell));
                } else {
                    field.ghostSpace(port, gases(far), far.getTemperature(), far.getGasSpace());
                }
            }
            case Opening.Vacuum vacuum -> field.ghostReservoir(port, 0, kelvin, Map.of());
            case null -> field.shut(port);
        }
    }

    /**
     * Hands the gas that crossed an opening to its far side. Gas with nowhere to go goes back into the room.
     */
    private static void settleFar(Level level, AtmosphereNetwork room, RoomField.Port port, Map<Chemical, Double> moved) {
        switch (port.target()) {
            case Opening.Space space -> trade(space.volume(), null, -1, port, moved);
            case Opening.Toward toward -> {
                AtmosphereNetwork other = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(toward.oct());
                if (other == null || other == room) {
                    trade(room.getVolume(), null, -1, port, moved);
                } else if (other.getVolume().isReservoir()) {
                    OutdoorWake wake = OutdoorWakeSystem.at(level, toward.oct());
                    int wakeCell = wake == null ? -1 : wake.field().cellAt(toward.oct().getLongX(), toward.oct().getLongY(), toward.oct().getLongZ());
                    if (wakeCell >= 0) {
                        trade(null, wake.field(), wakeCell, port, moved);
                        wake.field().stir();
                    }
                } else {
                    RoomField otherField = other.flowField();
                    int otherCell = otherField == null ? -1 : otherField.cellAt(toward.oct().getLongX(), toward.oct().getLongY(), toward.oct().getLongZ());
                    trade(other.getVolume(), otherField, otherCell, port, moved);
                    other.markDirty();
                    if (otherField != null) {
                        otherField.stir();
                    }
                }
            }
            case null, default -> {
            }
        }
    }

    /**
     * Puts gas that left a room into a volume, and takes gas that came in out of it, in its cell too when it flows.
     */
    private static void trade(@Nullable Volume far, @Nullable RoomField field, int cell, RoomField.Port port, Map<Chemical, Double> moved) {
        if (far == null) {
            Map<Chemical, Double> arriving = new HashMap<>();
            for (Map.Entry<Chemical, Double> entry : moved.entrySet()) {
                if (entry.getValue() > 0) {
                    arriving.put(entry.getKey(), entry.getValue());
                } else if (entry.getValue() < 0) {
                    field.take(cell, entry.getKey(), -entry.getValue());
                }
            }
            field.mixInto(cell, arriving, port.cellKelvin());
            return;
        }
        for (Map.Entry<Chemical, Double> entry : moved.entrySet()) {
            Chemical chemical = entry.getKey();
            double amount = entry.getValue();
            if (amount > 0) {
                RoomField.mixIn(far, chemical, amount, port.cellKelvin());
                if (cell >= 0) {
                    field.inject(cell, chemical, amount, port.cellKelvin(), far.getTemperature());
                }
            } else if (amount < 0) {
                double taken = Math.min(-amount, far.getChemicalAmount(chemical, Volume.State.GAS));
                far.addChemical(chemical, -taken, Volume.State.GAS);
                if (cell >= 0) {
                    field.take(cell, chemical, taken);
                }
            }
        }
    }

    /**
     * The gas one cell of a field holds, by chemical.
     */
    private static Map<Chemical, Double> contents(RoomField field, int cell) {
        Map<Chemical, Double> contents = new HashMap<>();
        for (Chemical chemical : field.chemicals()) {
            double moles = field.moles(cell, chemical);
            if (moles > 0) {
                contents.put(chemical, moles);
            }
        }
        return contents;
    }

    /**
     * The pressure on an opening's far side, from volumes only.
     */
    private static double farPressure(Level level, AtmosphereNetwork room, Opening.Target target) {
        return switch (target) {
            case Opening.Space space -> space.volume().getGasPressure();
            case Opening.Vacuum vacuum -> 0;
            case Opening.Toward toward -> {
                AtmosphereNetwork other = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(toward.oct());
                yield other == null || other == room ? room.getVolume().getGasPressure() : far(level, other, toward.oct()).getGasPressure();
            }
        };
    }

    /**
     * Trades gas through an opening between whole volumes, for a room without a field. The difference closes at the rate
     * the opening's flow would close it, {@code ΔP = ½·ρ·v²} capped at choked flow.
     *
     * @return Moles that left the room
     */
    private static double throughVolume(Level level, AtmosphereNetwork room, Opening opening) {
        Volume volume = room.getVolume();
        double area = opening.area() * Math.max(0, Math.min(1, opening.dischargeCoefficient()));
        double moved = 0;
        switch (opening.target()) {
            case Opening.Space space -> moved = -exchangeVolumes(space.volume(), volume, area);
            case Opening.Toward toward -> {
                AtmosphereNetwork other = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(toward.oct());
                if (other != null && other != room) {
                    moved = -exchangeVolumes(far(level, other, toward.oct()), volume, area);
                    if (moved != 0 && !other.getVolume().isReservoir()) {
                        other.markDirty();
                    }
                }
            }
            case Opening.Vacuum vacuum -> {
                if (!volume.isReservoir() && volume.getTemperature() > 0) {
                    double speed = CHOKE * Math.sqrt(GasConstants.AIR_GAMMA * GasConstants.R * volume.getTemperature() / GasConstants.AIR_MOLAR_MASS);
                    double share = Math.min(1, area * speed * DT / Math.max(1.0E-6, volume.getGasSpace()));
                    for (ChemicalComponent component : new ArrayList<>(volume.getChemicalComponentsList().values())) {
                        double moles = component.getAmount(Volume.State.GAS) * share;
                        if (moles > 0) {
                            volume.addChemical(component.chemical, -moles, Volume.State.GAS);
                            moved += moles;
                        }
                    }
                }
            }
        }
        if (moved != 0 && !volume.isReservoir()) {
            room.markDirty();
        }
        return moved;
    }

    /**
     * The volume across an opening into another network, which for open air is the air at the oct's world height.
     */
    private static Volume far(Level level, AtmosphereNetwork other, OctPos oct) {
        Volume volume = other.getVolume();
        return volume.isReservoir() ? AtmosphereSystem.outsideAt(level, volume, AtmosphereSystem.worldHeight(level, oct)) : volume;
    }

    /**
     * Runs {@link VolumeExchange#equalize} at the rate an opening of {@code area} closes the two volumes' difference.
     */
    private static double exchangeVolumes(Volume inner, Volume outer, double area) {
        double kelvin = Math.max(1, Math.max(inner.getTemperature(), outer.getTemperature()));
        double difference = Math.abs(inner.getGasPressure() - outer.getGasPressure());
        double upstream = Math.max(inner.getGasPressure(), outer.getGasPressure());
        double density = Math.max(1.0E-6, upstream * GasConstants.AIR_MOLAR_MASS / (GasField.R * kelvin));
        double speed = Math.min(CHOKE * Math.sqrt(GasConstants.AIR_GAMMA * GasConstants.R * kelvin / GasConstants.AIR_MOLAR_MASS), Math.sqrt(2 * difference / density));
        double smaller = Math.min(inner.isReservoir() ? Double.MAX_VALUE : inner.getGasSpace(), outer.isReservoir() ? Double.MAX_VALUE : outer.getGasSpace());
        double rate = Math.min(MAX_VOLUME_RATE, area * speed / Math.max(1.0E-6, smaller));
        return VolumeExchange.equalize(inner, outer, rate, 0, DT);
    }

    private static Object identity(Opening.Target target) {
        return target instanceof Opening.Space(Volume volume) ? new Same(volume) : target;
    }

    /**
     * Which opening a declaration names, so its flow carries over from tick to tick.
     */
    private record PortKey(int cell, Direction side, Object target) {
    }

    /**
     * Matches one object only, for volumes, whose equality compares contents.
     */
    private record Same(Object object) {

        @Override
        public boolean equals(Object other) {
            return other instanceof Same(Object object1) && object1 == object;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(object);
        }
    }

    private static Map<Chemical, Double> gases(Volume volume) {
        Map<Chemical, Double> gases = new HashMap<>();
        for (ChemicalComponent component : volume.getChemicalComponentsList().values()) {
            double moles = component.getAmount(Volume.State.GAS);
            if (moles > 0) {
                gases.put(component.chemical, moles);
            }
        }
        return gases;
    }

    /**
     * The share of the gas at an oct that is one chemical. It comes from the oct's cell while the room or an outdoor wake
     * flows there, else from the room's volume. 0 outside any room or in an empty one.
     */
    public static double fraction(Level level, OctPos pos, Chemical chemical) {
        AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(pos);
        if (room == null) {
            return 0;
        }
        RoomField field = field(level, pos);
        int cell = field == null ? -1 : field.cellAt(pos.getLongX(), pos.getLongY(), pos.getLongZ());
        if (cell >= 0) {
            return field.fraction(cell, chemical);
        }
        Volume volume = room.getVolume();
        double total = volume.getStateTotal(Volume.State.GAS);
        return total > 0 ? volume.getChemicalAmount(chemical, Volume.State.GAS) / total : 0;
    }

    /**
     * The temperature in K of the gas at an oct, from its cell while the room or an outdoor wake flows there, else from
     * the room's volume. 0
     * outside any room.
     */
    public static double kelvin(Level level, OctPos pos) {
        AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(pos);
        if (room == null) {
            return 0;
        }
        RoomField field = field(level, pos);
        int cell = field == null ? -1 : field.cellAt(pos.getLongX(), pos.getLongY(), pos.getLongZ());
        return cell >= 0 ? field.temperature(cell) : room.getVolume().getTemperature();
    }

    private static void mixIn(Volume volume, Chemical chemical, double moles, double kelvin) {
        RoomField.mixIn(volume, chemical, moles, kelvin);
    }

    /**
     * Wakes a room and brings its field up to date with its volume. Null when it can't wake, or while its field is
     * still being built.
     */
    @Nullable
    private static RoomField prepared(AtmosphereNetwork room) {
        if (!wake(room)) {
            return null;
        }
        RoomField field = room.flowField();
        if (field != null) {
            field.reconcile(room.getVolume());
        }
        return field;
    }

    /**
     * Readies every awake room of a level for this tick's step, on the main thread. A room's field built last tick takes
     * over from the one that kept running meanwhile. A room reshaped since its last snapshot is snapshotted again, so
     * under constant block updates it stays at most one build behind. Still rooms go to sleep, fields are brought in
     * line with their volumes and due reactions run. {@link RoomFlowStepSystem} then steps the fields and builds the
     * snapshots on workers.
     */
    public static void prepare(ServerLevel level) {
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, level);
        if (module == null) {
            return;
        }
        Set<AtmosphereNetwork> rooms = module.awake();
        if (rooms.isEmpty()) {
            return;
        }
        long start = System.nanoTime();
        AtmosphereSystem.ATMOSPHERE.get(level).flush();
        List<ChemicalReaction> reactions = null;
        for (AtmosphereNetwork room : new ArrayList<>(rooms)) {
            if (!room.isAttached() || room.isWorldAtmosphere()) {
                sleep(room);
                continue;
            }
            RoomField.Snapshot pending = room.pendingFlow();
            boolean handedOver = false;
            if (pending != null && pending.isBuilt()) {
                room.takeOver(pending.finish(room.getVolume()), pending.replaces());
                pending = null;
                handedOver = true;
            }
            if (pending == null && (room.flowField() == null || room.wantsRebuild())) {
                room.setPendingFlow(RoomField.snapshot(room));
            }
            RoomField field = room.flowField();
            if (field == null) {
                continue;
            }
            if (!handedOver) {
                ports(level, room, field);
                if (!field.hasFan() && field.readyToSleep(SLEEP_SPEED, SLEEP_TICKS)) {
                    sleep(room);
                    continue;
                }
                field.reconcile(room.getVolume());
            }
            if (!field.chemistryDue(CHEMISTRY_INTERVAL)) {
                continue;
            }
            if (reactions == null) {
                reactions = gasReactions();
            }
            if (field.react(room.getVolume(), present(field, reactions), CHEMISTRY_INTERVAL * DT, STIRRED_SPEED)) {
                room.markDirty();
                field.stir();
            }
        }
        NANOS.add(System.nanoTime() - start);
    }

    /**
     * Steps one room's field by a tick, or builds the field it is waiting for. Touches nothing but the room's field and
     * snapshot, so rooms run in parallel.
     */
    static void step(AtmosphereNetwork room) {
        RoomField.Snapshot pending = room.pendingFlow();
        RoomField field = room.flowField();
        if (pending == null && field == null) {
            return;
        }
        long start = System.nanoTime();
        if (pending != null && !pending.isBuilt()) {
            pending.build();
            BUILT.increment();
        }
        if (field != null) {
            field.step(DT, GasField.Settings.DEFAULT);
            ROOMS.increment();
            CELLS.add(field.cellCount());
            FACES.add(field.faceCount());
            SUBSTEPS.accumulate(field.lastSubsteps());
        }
        NANOS.add(System.nanoTime() - start);
    }

    /**
     * Runs a whole flow tick for one level now, readying and then stepping its rooms, and closes the tick's counts. Wake
     * fields started this tick are handed over at once rather than next tick. Server ticks run the two halves apart, the
     * steps in {@link RoomFlowStepSystem}.
     */
    @VisibleForTesting
    public static void tick(ServerLevel level) {
        OutdoorWakeSystem.tick(level);
        prepare(level);
        OutdoorWakeSystem.awaitBuilds(level);
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, level);
        Set<AtmosphereNetwork> rooms = module == null ? null : module.awake();
        if (rooms != null && !rooms.isEmpty()) {
            List<Runnable> tasks = new ArrayList<>(rooms.size());
            for (AtmosphereNetwork room : rooms) {
                tasks.add(() -> step(room));
            }
            EXECUTOR.start(tasks).run();
        }
        endTick();
    }

    /**
     * Builds every field a level's rooms are waiting for and hands it over now, without stepping, as the next tick
     * would. Main thread.
     */
    @VisibleForTesting
    public static void finishBuilds(ServerLevel level) {
        OutdoorWakeSystem.awaitBuilds(level);
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, level);
        if (module == null) {
            return;
        }
        for (AtmosphereNetwork room : new ArrayList<>(module.awake())) {
            RoomField.Snapshot pending = room.pendingFlow();
            if (pending != null) {
                pending.build();
                room.takeOver(pending.finish(room.getVolume()), pending.replaces());
            }
        }
    }

    /**
     * Closes the tick's counts across every level. Main thread, after the late phase.
     */
    public static void endTick() {
        settlePorts();
        double blend = 1 - Math.exp(-DT / WIND_SECONDS);
        EmpiricAttachments.LEVEL.forEachLoaded(Side.SERVER, attachment -> {
            FlowModule module = FlowSystem.FLOW.get(attachment);
            if (module == null) {
                return;
            }
            for (AtmosphereNetwork room : module.awake()) {
                if (room.flowField() != null) {
                    room.flowField().blendWind(blend);
                }
            }
        });
        OutdoorWakeSystem.blendWind(blend);
        last = new Stats((int) ROOMS.sumThenReset(), (int) CELLS.sumThenReset(), (int) FACES.sumThenReset(), (int) SUBSTEPS.getThenReset(), (int) BUILT.sumThenReset(), NANOS.sumThenReset());
    }

    /**
     * The reactions that can run inside a cell, those whose reactants are all gases and that need no electrolysis.
     */
    private static List<ChemicalReaction> gasReactions() {
        List<ChemicalReaction> reactions = new ArrayList<>();
        for (ChemicalReaction reaction : ChemicalRegistry.getAllReactions()) {
            if (reaction.getRequirements().getElectrolysis() != null || reaction.getReactants().isEmpty()) {
                continue;
            }
            boolean gases = true;
            for (String id : reaction.getReactants().keySet()) {
                Volume.State state = reaction.getReactantState(id);
                Chemical chemical = ChemicalRegistry.getChemical(id);
                if (chemical == null || state != null && state != Volume.State.GAS) {
                    gases = false;
                    break;
                }
            }
            if (gases) {
                reactions.add(reaction);
            }
        }
        return reactions;
    }

    /**
     * The reactions whose reactants the field holds somewhere.
     */
    private static List<ChemicalReaction> present(RoomField field, List<ChemicalReaction> reactions) {
        List<ChemicalReaction> present = new ArrayList<>();
        for (ChemicalReaction reaction : reactions) {
            boolean all = true;
            for (String id : reaction.getReactants().keySet()) {
                if (field.totalMoles(ChemicalRegistry.getChemical(id)) <= 0) {
                    all = false;
                    break;
                }
            }
            if (all) {
                present.add(reaction);
            }
        }
        return present;
    }

    /**
     * Drops every field, as when {@code FLOW} is switched off.
     */
    static void disabled() {
        OutdoorWakeSystem.clear();
        EmpiricAttachments.LEVEL.forEachLoaded(Side.SERVER, attachment -> {
            FlowModule module = FlowSystem.FLOW.get(attachment);
            if (module == null) {
                return;
            }
            for (AtmosphereNetwork room : module.awake()) {
                room.setFlowField(null);
            }
            module.awake().clear();
        });
    }

    /**
     * How many rooms of a level are awake.
     */
    public static int awakeCount(Level level) {
        FlowModule module = FlowSystem.module(FlowSystem.FLOW, level);
        return module == null ? 0 : module.awake().size();
    }

    /**
     * What the last tick did, across every level.
     */
    public static Stats lastTick() {
        return last;
    }

    /**
     * @param rooms    Awake rooms stepped
     * @param cells    Cells across them
     * @param faces    Faces across them
     * @param substeps The most substeps any room took
     * @param built    Fields built for rooms that woke or were reshaped, handed over next tick
     * @param nanos    Time the tick took, adding up the time on every thread
     */
    public record Stats(int rooms, int cells, int faces, int substeps, int built, long nanos) {
    }

    /**
     * A change to one cell of a room's field.
     */
    @FunctionalInterface
    private interface CellEdit {

        void apply(RoomField field, int cell);
    }
}
