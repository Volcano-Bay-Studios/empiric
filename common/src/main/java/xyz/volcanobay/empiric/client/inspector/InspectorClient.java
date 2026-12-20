package xyz.volcanobay.empiric.client.inspector;

import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.client.ui.WidgetScreen;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.data.JsonNodes;
import xyz.volcanobay.empiric.networking.packet.InspectC2SPacket;

/**
 * The client half of the module inspector. A snapshot from the server opens the inspector screen or refreshes the open
 * one, and actions go back as JSON.
 */
public final class InspectorClient {

    private static InspectorView view;

    private InspectorClient() {
    }

    public static void handle(String json) {
        DataNode snapshot;
        try {
            snapshot = JsonNodes.toNode(JsonParser.parseString(json));
        } catch (RuntimeException e) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (view != null && minecraft.screen instanceof WidgetScreen screen && screen.content() == view) {
            view.accept(snapshot);
            return;
        }
        InspectorView opened = new InspectorView(InspectorClient::send, () -> minecraft.setScreen(null));
        opened.accept(snapshot);
        view = opened;
        minecraft.setScreen(new WidgetScreen(Component.literal("Inspector"), opened, () -> closed(opened)));
    }

    private static void closed(InspectorView closed) {
        if (view != closed) {
            return;
        }
        view = null;
        DataNode action = DataNode.object();
        action.put("action", DataNode.of("close"));
        send(action);
    }

    static void send(DataNode action) {
        PacketTarget.server().send(new InspectC2SPacket(JsonNodes.toJson(action).toString()));
    }
}
