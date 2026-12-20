package xyz.volcanobay.empiric.system;

import com.google.gson.JsonParser;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.data.JsonNodes;

import java.util.List;
import java.util.function.Function;

final class ToolSessions {

    private ToolSessions() {
    }

    static DataNode parse(ServerPlayer player, String json) {
        if (!player.hasPermissions(2)) {
            return null;
        }
        try {
            return JsonNodes.toNode(JsonParser.parseString(json));
        } catch (RuntimeException e) {
            return null;
        }
    }

    static String toJson(DataNode snapshot, List<String> problems) {
        if (problems != null) {
            DataNode list = DataNode.array();
            for (String problem : problems) {
                list.add(DataNode.of(problem));
            }
            snapshot.put("problems", list);
        }
        return JsonNodes.toJson(snapshot).toString();
    }

    static boolean send(ServerPlayer player, String json, int maxLength, Function<String, CustomPacketPayload> packet) {
        if (json.length() > maxLength) {
            return false;
        }
        PacketTarget.player(player).trySend(packet.apply(json));
        return true;
    }
}
