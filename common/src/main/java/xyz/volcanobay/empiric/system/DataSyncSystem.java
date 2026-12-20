package xyz.volcanobay.empiric.system;

import com.google.gson.JsonParser;
import net.minecraft.server.MinecraftServer;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.entry.DataEntry;
import xyz.volcanobay.empiric.core.entry.DataEntryType;
import xyz.volcanobay.empiric.data.JsonNodes;
import xyz.volcanobay.empiric.networking.packet.DataEntriesS2CPacket;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class DataSyncSystem {

    private DataSyncSystem() {
    }

    public static List<DataEntriesS2CPacket> packets() {
        List<DataEntriesS2CPacket> packets = new ArrayList<>();
        for (DataEntryType<?> type : EmpiricCore.data().types()) {
            packets.add(new DataEntriesS2CPacket(DataEntriesS2CPacket.ENTRIES, type.id(), encode(type)));
        }
        return packets;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Map<String, String> encode(DataEntryType type) {
        Map<String, String> encoded = new LinkedHashMap<>();
        for (DataEntry<?> entry : (Iterable<DataEntry<?>>) type.entries()) {
            DataNode node = type.write(entry.value());
            if (entry.extras() != null) {
                entry.extras().entries().forEach(node::put);
            }
            encoded.put(entry.id(), JsonNodes.toJson(node).toString());
        }
        return encoded;
    }

    /**
     * @return Whether the receiver could take them
     */
    public static boolean syncTo(PacketTarget sink) {
        for (DataEntriesS2CPacket packet : packets()) {
            if (!sink.trySend(packet)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Sends one type's entries to every player.
     */
    public static void broadcast(DataEntryType<?> type) {
        MinecraftServer server = WorldModuleSystem.server();
        if (server == null) {
            return;
        }
        DataEntriesS2CPacket packet = new DataEntriesS2CPacket(DataEntriesS2CPacket.ENTRIES, type.id(), encode(type));
        PacketTarget.everyone(server).send(packet);
    }

    public static void broadcast() {
        MinecraftServer server = WorldModuleSystem.server();
        if (server == null) {
            return;
        }
        syncTo(PacketTarget.everyone(server));
    }

    public static void apply(DataEntriesS2CPacket packet) {
        DataEntryType<?> type = EmpiricCore.data().type(packet.target());
        if (type == null) {
            Empiric.LOGGER.warn("The server sent data for unknown entry type {}", packet.target());
            return;
        }
        Map<String, DataNode> files = new LinkedHashMap<>();
        packet.entries().forEach((id, json) -> files.put(id, JsonNodes.toNode(JsonParser.parseString(json))));
        type.load(files).forEach((id, error) -> Empiric.LOGGER.error("Couldn't load synced {} entry {}: {}", type.id(), id, error.getMessage()));
        type.problems().forEach((id, lines) -> lines.forEach(line -> Empiric.LOGGER.warn("Problem in synced {} entry {}, {}", type.id(), id, line)));
    }
}
