package xyz.volcanobay.empiric.system;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.network.*;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.network.RegionGraph;
import xyz.volcanobay.empiric.core.network.SectionKeys;
import xyz.volcanobay.empiric.core.network.VoxelSection;
import xyz.volcanobay.empiric.networking.packet.NetworkOverlayS2CPacket;

import java.util.*;

/**
 * Streams network members to players viewing a network overlay, resending whenever what they'd
 * see changes.
 */
public final class NetworkOverlaySystem {

    public static final int RADIUS = 96;
    public static final int MEMBER_LIMIT = 32768;
    private static final int INTERVAL = 10;

    private static final Map<UUID, Map<NetworkType<?>, View>> VIEWS = new HashMap<>();
    private static int timer;

    private NetworkOverlaySystem() {
    }

    /**
     * Shows a player the networks of a type around them, or only the one at {@code focus}.
     *
     * @return how many members are shown now
     */
    public static int show(ServerPlayer player, NetworkType<?> type, @Nullable OctPos focus) {
        View view = new View(focus);
        VIEWS.computeIfAbsent(player.getUUID(), key -> new HashMap<>()).put(type, view);
        return refresh(player, type, view);
    }

    public static boolean hide(ServerPlayer player, NetworkType<?> type) {
        Map<NetworkType<?>, View> views = VIEWS.get(player.getUUID());
        if (views == null || views.remove(type) == null) {
            return false;
        }
        if (views.isEmpty()) {
            VIEWS.remove(player.getUUID());
        }
        PacketTarget.player(player).trySend(NetworkOverlayS2CPacket.hidden(type.id().toString()));
        return true;
    }

    /**
     * Resends everything a player views, after their client dropped its level.
     */
    public static void playerReady(ServerPlayer player) {
        Map<NetworkType<?>, View> views = VIEWS.get(player.getUUID());
        if (views != null) {
            views.values().forEach(view -> view.sent = null);
        }
    }

    public static void tick(MinecraftServer server) {
        if (VIEWS.isEmpty() || ++timer < INTERVAL) {
            return;
        }
        timer = 0;
        Iterator<Map.Entry<UUID, Map<NetworkType<?>, View>>> players = VIEWS.entrySet().iterator();
        while (players.hasNext()) {
            Map.Entry<UUID, Map<NetworkType<?>, View>> entry = players.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                players.remove();
                continue;
            }
            entry.getValue().forEach((type, view) -> refresh(player, type, view));
        }
    }

    private static int refresh(ServerPlayer player, NetworkType<?> type, View view) {
        List<NetworkOverlayS2CPacket.Network> networks = collect(player, type, view.focus);
        int members = networks.stream().mapToInt(NetworkOverlayS2CPacket.Network::octCount).sum();
        Map<Integer, Set<NetworkOverlayS2CPacket.Cell>> snapshot = new HashMap<>();
        for (NetworkOverlayS2CPacket.Network network : networks) {
            snapshot.put(network.id(), new HashSet<>(network.cells()));
        }
        if (!snapshot.equals(view.sent)) {
            view.sent = snapshot;
            PacketTarget.player(player).trySend(new NetworkOverlayS2CPacket(type.id().toString(), true, networks));
        }
        return members;
    }

    private static List<NetworkOverlayS2CPacket.Network> collect(ServerPlayer player, NetworkType<?> type, @Nullable OctPos focus) {
        NetworkSpace<?> map = type.get(player.serverLevel());
        List<NetworkOverlayS2CPacket.Network> networks = new ArrayList<>();
        int[] budget = {MEMBER_LIMIT};
        if (focus != null) {
            NetworkModule network = map.getNetwork(focus);
            if (network != null) {
                add(networks, player, network, budget);
            }
            return networks;
        }
        for (NetworkAttachment attachment : map.attachments()) {
            NetworkModule network = attachment.modules().get(type.moduleType());
            if (network != null && budget[0] > 0) {
                add(networks, player, network, budget);
            }
        }
        return networks;
    }

    private static void add(List<NetworkOverlayS2CPacket.Network> networks, ServerPlayer player, NetworkModule network, int[] budget) {
        double px = player.getX() * 2;
        double py = player.getY() * 2;
        double pz = player.getZ() * 2;
        double range = RADIUS * 2.0;
        List<NetworkOverlayS2CPacket.Cell> cells = new ArrayList<>();
        network.forEachFragment((node, section, cell, mask) -> {
            long baseX = SectionKeys.x(section) * 32L;
            long baseY = SectionKeys.y(section) * 32L;
            long baseZ = SectionKeys.z(section) * 32L;
            int first = cell == RegionGraph.WHOLE ? 0 : cell;
            int last = cell == RegionGraph.WHOLE ? VoxelSection.CELLS - 1 : cell;
            for (int index = first; index <= last; index++) {
                long x = baseX + (index & 7) * 4L;
                long y = baseY + (index >> 6) * 4L;
                long z = baseZ + (index >> 3 & 7) * 4L;
                if (budget[0] <= 0) {
                    return;
                }
                if (Math.abs(x + 2 - px) <= range && Math.abs(y + 2 - py) <= range && Math.abs(z + 2 - pz) <= range) {
                    cells.add(new NetworkOverlayS2CPacket.Cell(x, y, z, mask));
                    budget[0] -= Long.bitCount(mask);
                }
            }
        });
        if (!cells.isEmpty()) {
            networks.add(new NetworkOverlayS2CPacket.Network(network.id(), cells));
        }
    }

    private static final class View {

        private final OctPos focus;
        private Map<Integer, Set<NetworkOverlayS2CPacket.Cell>> sent;

        View(@Nullable OctPos focus) {
            this.focus = focus;
        }
    }
}
