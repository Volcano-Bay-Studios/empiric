package xyz.volcanobay.empiric.system;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.api.atmosphere.flow.RoomField;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.networking.packet.FlowFieldS2CPacket;

import java.util.*;

/**
 * Sends the flow around a player for flow tracer particles, to players with the tracer view on and to players near a
 * tracer block.
 */
public final class FlowTracerSystem {

    public static final int RADIUS = 64;
    private static final int INTERVAL = 5;
    private static final int BLOCK_TIMEOUT = 10;

    private static final Set<UUID> VIEWERS = new HashSet<>();
    private static final Set<UUID> SENT = new HashSet<>();
    private static final Map<Level, Map<BlockPos, Tracked>> BLOCKS = new WeakHashMap<>();
    private static int timer;

    private FlowTracerSystem() {
    }

    /**
     * Turns the tracer view on or off for a player. Returns whether it is on now.
     */
    public static boolean toggle(ServerPlayer player) {
        if (VIEWERS.remove(player.getUUID())) {
            return false;
        }
        VIEWERS.add(player.getUUID());
        return true;
    }

    /**
     * Keeps a tracer block going for a few more ticks. Server tick.
     */
    public static void keep(Level level, FlowFieldS2CPacket.Source source) {
        BLOCKS.computeIfAbsent(level, key -> new HashMap<>()).put(source.pos().immutable(), new Tracked(source, level.getGameTime()));
    }

    public static void tick(MinecraftServer server) {
        if (++timer < INTERVAL) {
            return;
        }
        timer = 0;
        expireBlocks();
        if (VIEWERS.isEmpty() && SENT.isEmpty() && BLOCKS.isEmpty()) {
            return;
        }
        Map<ServerLevel, List<RoomField>> fields = new HashMap<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            boolean seed = VIEWERS.contains(player.getUUID());
            List<FlowFieldS2CPacket.Source> sources = sources(player);
            if (!seed && sources.isEmpty()) {
                if (SENT.remove(player.getUUID())) {
                    PacketTarget.player(player).trySend(new FlowFieldS2CPacket(false, List.of(), List.of()));
                }
                continue;
            }
            List<RoomField> levelFields = fields.computeIfAbsent(player.serverLevel(), FlowOverlaySystem::fields);
            PacketTarget.player(player).trySend(new FlowFieldS2CPacket(seed, cells(player, levelFields), sources));
            SENT.add(player.getUUID());
        }
    }

    private static List<FlowFieldS2CPacket.Cell> cells(ServerPlayer player, List<RoomField> fields) {
        List<FlowFieldS2CPacket.Cell> cells = new ArrayList<>();
        for (FlowOverlaySystem.Nearby near : FlowOverlaySystem.nearest(fields, new Vector3d(player.getX(), player.getY(), player.getZ()))) {
            double[] wind = near.field().wind();
            int cell = near.cell();
            cells.add(new FlowFieldS2CPacket.Cell(near.x(), near.y(), near.z(), near.mask(), (float) wind[cell * 3], (float) wind[cell * 3 + 1], (float) wind[cell * 3 + 2], near.field().hasPort(cell), near.span()));
        }
        return cells;
    }

    private static List<FlowFieldS2CPacket.Source> sources(ServerPlayer player) {
        Map<BlockPos, Tracked> blocks = BLOCKS.get(player.level());
        if (blocks == null) {
            return List.of();
        }
        List<FlowFieldS2CPacket.Source> sources = new ArrayList<>();
        for (Tracked tracked : blocks.values()) {
            if (tracked.source().pos().closerToCenterThan(player.position(), RADIUS)) {
                sources.add(tracked.source());
            }
        }
        return sources;
    }

    private static void expireBlocks() {
        Iterator<Map.Entry<Level, Map<BlockPos, Tracked>>> levels = BLOCKS.entrySet().iterator();
        while (levels.hasNext()) {
            Map.Entry<Level, Map<BlockPos, Tracked>> entry = levels.next();
            long now = entry.getKey().getGameTime();
            entry.getValue().values().removeIf(tracked -> now - tracked.seen() > BLOCK_TIMEOUT);
            if (entry.getValue().isEmpty()) {
                levels.remove();
            }
        }
    }

    private record Tracked(FlowFieldS2CPacket.Source source, long seen) {
    }
}
