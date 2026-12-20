package xyz.volcanobay.empiric.system;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.VisibleForTesting;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import xyz.volcanobay.empiric.api.atmosphere.flow.OutdoorWake;
import xyz.volcanobay.empiric.api.atmosphere.flow.RoomField;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.network.NetworkAttachment;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.networking.packet.FlowOverlayS2CPacket;

import java.util.*;

/**
 * Streams the cells of awake rooms to players viewing the flow debug view, a few times a second.
 */
public final class FlowOverlaySystem {

    public static final int RADIUS = 64;
    /**
     * The most cells sent to one viewer at a time.
     */
    public static final int CELL_LIMIT = 4096;
    private static final int INTERVAL = 5;
    /**
     * The speed in m/s at which the velocity view is brightest and its arrows longest.
     */
    public static final double FAST = 5;

    private static final Map<UUID, Mode> VIEWS = new HashMap<>();
    private static int timer;

    private FlowOverlaySystem() {
    }

    public static void show(ServerPlayer player, Mode mode) {
        VIEWS.put(player.getUUID(), mode);
        refresh(player, mode);
    }

    public static boolean hide(ServerPlayer player) {
        if (VIEWS.remove(player.getUUID()) == null) {
            return false;
        }
        PacketTarget.player(player).trySend(FlowOverlayS2CPacket.hidden());
        return true;
    }

    public static void tick(MinecraftServer server) {
        if (VIEWS.isEmpty()) {
            return;
        }
        if (++timer < INTERVAL) {
            return;
        }
        timer = 0;
        Iterator<Map.Entry<UUID, Mode>> views = VIEWS.entrySet().iterator();
        while (views.hasNext()) {
            Map.Entry<UUID, Mode> entry = views.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                views.remove();
                continue;
            }
            refresh(player, entry.getValue());
        }
    }

    /**
     * The fields of a level's awake rooms and of its outdoor wakes.
     */
    static List<RoomField> fields(ServerLevel level) {
        List<RoomField> fields = new ArrayList<>();
        for (NetworkAttachment attachment : AtmosphereSystem.ATMOSPHERE.get(level).attachments()) {
            if (attachment.modules().get(AtmosphereSystem.ATMOSPHERE.moduleType()) instanceof AtmosphereNetwork room && room.flowField() != null) {
                fields.add(room.flowField());
            }
        }
        for (OutdoorWake wake : OutdoorWakeSystem.wakes(level)) {
            fields.add(wake.field());
        }
        return fields;
    }

    private static void refresh(ServerPlayer player, Mode mode) {
        List<FlowOverlayS2CPacket.Cell> cells = new ArrayList<>();
        Map<RoomField, double[]> shownValues = new IdentityHashMap<>();
        for (Nearby near : nearest(fields(player.serverLevel()), new Vector3d(player.getX(), player.getY(), player.getZ()))) {
            RoomField field = near.field();
            int cell = near.cell();
            double[] velocities = mode == Mode.VELOCITY ? field.wind() : null;
            double[] values = shownValues.computeIfAbsent(field, key -> values(key, mode, velocities));
            int value = (int) Math.round(Math.max(0, Math.min(1, values[cell])) * 255);
            if (velocities == null) {
                cells.add(new FlowOverlayS2CPacket.Cell(near.x(), near.y(), near.z(), near.mask(), value, 0, 0, 0, near.span()));
            } else {
                double vx = velocities[cell * 3];
                double vy = velocities[cell * 3 + 1];
                double vz = velocities[cell * 3 + 2];
                double scale = shown(Math.sqrt(vx * vx + vy * vy + vz * vz));
                cells.add(new FlowOverlayS2CPacket.Cell(near.x(), near.y(), near.z(), near.mask(), value, quantize(vx * scale), quantize(vy * scale), quantize(vz * scale), near.span()));
            }
        }
        PacketTarget.player(player).trySend(new FlowOverlayS2CPacket(true, mode.ordinal(), cells));
    }

    /**
     * The cells within {@link #RADIUS} blocks of a position in blocks, nearest first, at most {@link #CELL_LIMIT}. A large
     * cell counts once, so a big wake can't crowd out the air around the viewer.
     */
    @VisibleForTesting
    public static List<Nearby> nearest(List<RoomField> fields, Vector3dc position) {
        List<Nearby> found = new ArrayList<>();
        double px = position.x() * 2;
        double py = position.y() * 2;
        double pz = position.z() * 2;
        double range = RADIUS * 2.0;
        for (RoomField field : fields) {
            field.forEachWholeCell((cell, x, y, z, mask, span) -> {
                double size = span * 4.0;
                double gapX = Math.max(0, Math.max(x - px, px - x - size));
                double gapY = Math.max(0, Math.max(y - py, py - y - size));
                double gapZ = Math.max(0, Math.max(z - pz, pz - z - size));
                if (gapX <= range && gapY <= range && gapZ <= range) {
                    found.add(new Nearby(field, cell, x, y, z, mask, span, gapX * gapX + gapY * gapY + gapZ * gapZ));
                }
            });
        }
        found.sort(Comparator.comparingDouble(Nearby::distance));
        return found.size() > CELL_LIMIT ? new ArrayList<>(found.subList(0, CELL_LIMIT)) : found;
    }

    /**
     * A cell near a viewer.
     *
     * @param x        The oct at the cell's low corner
     * @param span     The cell's size in 4³-oct blocks per axis
     * @param distance The squared distance to the cell in octs, 0 from inside it
     */
    public record Nearby(RoomField field, int cell, long x, long y, long z, long mask, int span, double distance) {
    }

    /**
     * Each cell's value for the mode, from 0 to 1.
     */
    private static double[] values(RoomField field, Mode mode, double[] velocities) {
        int count = field.cellCount();
        double[] values = new double[count];
        switch (mode) {
            case POCKETS -> {
                for (int cell = 0; cell < count; cell++) {
                    values[cell] = (cell * 0.618034) % 1;
                }
            }
            case VELOCITY -> {
                for (int cell = 0; cell < count; cell++) {
                    double x = velocities[cell * 3];
                    double y = velocities[cell * 3 + 1];
                    double z = velocities[cell * 3 + 2];
                    double speed = Math.sqrt(x * x + y * y + z * z);
                    values[cell] = speed * shown(speed);
                }
            }
            case PRESSURE -> {
                double mean = 0;
                for (int cell = 0; cell < count; cell++) {
                    mean += field.pressure(cell) / count;
                }
                double spread = 1;
                for (int cell = 0; cell < count; cell++) {
                    spread = Math.max(spread, Math.abs(field.pressure(cell) - mean));
                }
                for (int cell = 0; cell < count; cell++) {
                    values[cell] = 0.5 + 0.5 * (field.pressure(cell) - mean) / spread;
                }
            }
            case TEMPERATURE -> {
                double low = Double.POSITIVE_INFINITY;
                double high = Double.NEGATIVE_INFINITY;
                for (int cell = 0; cell < count; cell++) {
                    low = Math.min(low, field.temperature(cell));
                    high = Math.max(high, field.temperature(cell));
                }
                double span = Math.max(1, high - low);
                for (int cell = 0; cell < count; cell++) {
                    values[cell] = (field.temperature(cell) - low) / span;
                }
            }
        }
        return values;
    }

    /**
     * What a velocity is multiplied by to show it. The view goes by the square root of the speed, so a slow draught
     * still reads while 5 m/s fills the scale. Directions are kept.
     */
    private static double shown(double speed) {
        return speed > 1.0E-9 ? Math.sqrt(Math.min(1, speed / FAST)) / speed : 0;
    }

    private static int quantize(double shown) {
        return (int) Math.round(Math.max(-1, Math.min(1, shown)) * 127);
    }

    /**
     * What the debug view colours cells by. Pockets gives every cell its own colour, velocity goes from dark to
     * yellow at 5 m/s on a square root scale with arrows averaged over about a second, pressure from blue below the room's mean to red above it, and temperature from blue at the
     * room's coldest to red at its warmest.
     */
    public enum Mode {
        POCKETS,
        VELOCITY,
        PRESSURE,
        TEMPERATURE
    }
}
