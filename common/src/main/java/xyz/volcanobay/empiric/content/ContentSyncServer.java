package xyz.volcanobay.empiric.content;

import com.google.gson.JsonParser;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.core.content.ContentManifest;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.data.JsonNodes;
import xyz.volcanobay.empiric.mixin.ServerCommonPacketListenerAccessor;
import xyz.volcanobay.empiric.networking.packet.ContentPackets;

import java.io.IOException;
import java.io.InputStream;
import net.minecraft.server.packs.resources.IoSupplier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * The server half of the content download. While a player joins, the loader runs a configuration task that sends the
 * manifest and holds the player until the client says it has everything, or that it skips optional content. The client
 * can only fetch files the manifest lists.
 * <p>
 * Players on the same machine (singleplayer, LAN host) skip it, since they read the same folders, unless the
 * {@code empiric.content.syncLocal} system property is true, which is for testing the prompt in a dev client.
 */
public final class ContentSyncServer {

    public static final ConfigurationTask.Type TASK = new ConfigurationTask.Type(Empiric.MODID + ":content");
    private static final Map<Object, Session> SESSIONS = Collections.synchronizedMap(new WeakHashMap<>());

    private ContentSyncServer() {
    }

    private static String pushed;

    private record Session(ContentPackages.Snapshot snapshot, Consumer<CustomPacketPayload> sender, Consumer<Component> disconnect) {

        void disconnect(Component reason) {
            disconnect.accept(reason);
        }
    }

    /**
     * Sends the new manifest to players in the world when a data reload changed the server's content, so they get new
     * or edited assets without rejoining. Called every server tick. It does nothing until data reloads.
     */
    public static void tick(MinecraftServer server) {
        if (!ContentPackages.isStale() && pushed != null) {
            return;
        }
        ContentPackages.Snapshot snapshot = ContentPackages.current();
        String hash = snapshot.manifest().hash();
        if (pushed == null || hash.equals(pushed)) {
            pushed = hash;
            return;
        }
        pushed = hash;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Connection connection = ((ServerCommonPacketListenerAccessor) player.connection).empiric$connection();
            if (connection.isMemoryConnection()) {
                continue;
            }
            Consumer<CustomPacketPayload> sender = payload -> player.connection.send(new ClientboundCustomPayloadPacket(payload));
            SESSIONS.put(player.connection, new Session(snapshot, sender, player.connection::disconnect));
            sender.accept(new ContentPackets.Manifest(JsonNodes.toJson(snapshot.manifest().toNode()).toString()));
        }
    }

    /**
     * Adds the content task for a joining player when the server has content for them. Each loader calls this when it
     * collects configuration tasks.
     */
    public static void configure(ServerConfigurationPacketListenerImpl listener, Consumer<ConfigurationTask> tasks) {
        if (ContentPackages.manifest().isEmpty()) {
            return;
        }
        Connection connection = ((ServerCommonPacketListenerAccessor) listener).empiric$connection();
        if (connection.isMemoryConnection() && !Boolean.getBoolean("empiric.content.syncLocal")) {
            return;
        }
        tasks.accept(new Task(listener));
    }

    private record Task(ServerConfigurationPacketListenerImpl listener) implements ConfigurationTask {

        @Override
        public void start(Consumer<Packet<?>> packets) {
            ContentPackages.Snapshot snapshot = ContentPackages.current();
            Consumer<CustomPacketPayload> sender = payload -> packets.accept(new ClientboundCustomPayloadPacket(payload));
            SESSIONS.put(listener, new Session(snapshot, sender, listener::disconnect));
            sender.accept(new ContentPackets.Manifest(JsonNodes.toJson(snapshot.manifest().toNode()).toString()));
        }

        @Override
        public Type type() {
            return TASK;
        }
    }

    /**
     * Handles a client's request.
     *
     * @param key    the packet listener of the connection
     * @param finish ends the configuration task, so joining goes on
     */
    public static void handle(Object key, ContentPackets.Action packet, Runnable finish) {
        Session session = SESSIONS.get(key);
        if (session == null) {
            return;
        }
        DataNode action;
        try {
            action = JsonNodes.toNode(JsonParser.parseString(packet.json()));
        } catch (RuntimeException e) {
            session.disconnect(Component.literal("Bad content request"));
            return;
        }
        DataNode kind = action.get("action");
        switch (kind == null ? "" : kind.asString()) {
            case "get" -> send(session, action.get("hash") == null ? "" : action.get("hash").asString());
            case "done" -> done(key, session, action.get("choice") == null ? "" : action.get("choice").asString(), finish);
            default -> session.disconnect(Component.literal("Bad content request"));
        }
    }

    private static void send(Session session, String hash) {
        IoSupplier<InputStream> path = session.snapshot().byHash().get(hash);
        if (path == null) {
            session.disconnect(Component.literal("Asked for content the server doesn't have"));
            return;
        }
        try (InputStream in = path.get()) {
            byte[] buffer = new byte[ContentPackets.CHUNK_SIZE];
            int read;
            boolean sent = false;
            while ((read = in.readNBytes(buffer, 0, buffer.length)) > 0) {
                session.sender().accept(new ContentPackets.Chunk(hash, Arrays.copyOf(buffer, read)));
                sent = true;
            }
            if (!sent) {
                session.sender().accept(new ContentPackets.Chunk(hash, new byte[0]));
            }
        } catch (IOException e) {
            Empiric.LOGGER.error("Couldn't send content file {}", hash, e);
            session.disconnect(Component.literal("The server couldn't read its content"));
        }
    }

    private static void done(Object key, Session session, String choice, Runnable finish) {
        ContentManifest manifest = session.snapshot().manifest();
        if (choice.equals("skip") && !manifest.allOptional()) {
            session.disconnect(Component.literal("This server's content is required"));
            return;
        }
        if (!choice.equals("skip") && !choice.equals("trust")) {
            session.disconnect(Component.literal("Bad content request"));
            return;
        }
        SESSIONS.remove(key);
        finish.run();
    }
}
