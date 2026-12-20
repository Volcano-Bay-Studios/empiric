package xyz.volcanobay.empiric.client.studio;

import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.client.ui.WidgetScreen;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.data.JsonNodes;
import xyz.volcanobay.empiric.networking.packet.StudioC2SPacket;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The client half of Empiric Studio. Requests go to the server with a number, and the reply with that number goes to
 * the callback. Messages without one are events: opening Studio, or a file another editor changed.
 */
public final class StudioClient {

    private static final Map<Long, Consumer<DataNode>> WAITING = new HashMap<>();
    private static long next = 1;
    private static StudioView view;

    private StudioClient() {
    }

    public static void init() {
        EmpiricStudio.register();
    }

    public static void handle(String json) {
        DataNode message;
        try {
            message = JsonNodes.toNode(JsonParser.parseString(json));
        } catch (RuntimeException e) {
            return;
        }
        long req = message.getNumber("req", 0);
        if (req != 0) {
            Consumer<DataNode> callback = WAITING.remove(req);
            if (callback != null) {
                callback.accept(message);
            }
            return;
        }
        switch (message.getString("event", "")) {
            case "open" -> open(message);
            case "changed" -> {
                if (isOpen()) {
                    view.changed(message.getString("pack", ""), message.getString("path", ""), (int) message.getNumber("pending", 0));
                }
            }
            case "uploaded" -> {
                if (isOpen()) {
                    view.uploaded(message.getString("path", ""), message.getString("error", ""));
                }
            }
            case "reloaded" -> {
                if (isOpen()) {
                    view.reloaded(message.getString("error", ""), (int) message.getNumber("pending", 0));
                }
            }
            default -> {
            }
        }
    }

    private static boolean isOpen() {
        return view != null && Minecraft.getInstance().screen instanceof WidgetScreen screen && screen.content() == view;
    }

    private static void open(DataNode message) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!isOpen()) {
            StudioView opened = new StudioView(() -> minecraft.setScreen(null));
            view = opened;
            minecraft.setScreen(new WidgetScreen(Component.literal("Empiric Studio"), opened, () -> closed(opened)));
        }
        String pack = message.getString("pack", "");
        String path = message.getString("path", "");
        if (!pack.isEmpty() && !path.isEmpty()) {
            view.open(pack, path);
        }
        DataNode create = message.get("create");
        if (create != null && create.isObject()) {
            view.create(create.getString("category", ""), create.getString("id", ""), create.get("content"));
        }
    }

    private static void closed(StudioView closed) {
        if (view != closed) {
            return;
        }
        view = null;
        WAITING.clear();
        DataNode action = DataNode.object();
        action.put("action", DataNode.of("close"));
        PacketTarget.server().send(new StudioC2SPacket(JsonNodes.toJson(action).toString()));
    }

    /**
     * Sends a request and calls back with the reply on the client thread.
     */
    public static void request(DataNode action, Consumer<DataNode> reply) {
        long id = next++;
        action.put("req", DataNode.of(id));
        if (reply != null) {
            WAITING.put(id, reply);
        }
        PacketTarget.server().send(new StudioC2SPacket(JsonNodes.toJson(action).toString()));
    }

    public static StudioView view() {
        return isOpen() ? view : null;
    }
}
