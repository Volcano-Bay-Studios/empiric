package xyz.volcanobay.empiric.content.replay;

import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.mixin.ServerCommonPacketListenerAccessor;
import xyz.volcanobay.empiric.networking.packet.ReplayPackets;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Sends the runtime registry entries to joining players before the loader syncs registry ids, and sends online players
 * back through that step after a structural edit.
 */
public final class ReplaySyncServer {

    public static final ConfigurationTask.Type TASK = new ConfigurationTask.Type(Empiric.MODID + ":replay");
    private static final Set<UUID> RECONFIGURING = Collections.synchronizedSet(new HashSet<>());
    private static BiConsumer<ServerConfigurationPacketListenerImpl, Consumer<ConfigurationTask>> loaderSync = (listener, tasks) -> {
    };

    private ReplaySyncServer() {
    }

    /**
     * Each loader sets how its own registry id sync is queued for a player going through configuration again.
     */
    public static void setLoaderRegistrySync(BiConsumer<ServerConfigurationPacketListenerImpl, Consumer<ConfigurationTask>> sync) {
        loaderSync = sync;
    }

    public static void loaderRegistrySync(ServerConfigurationPacketListenerImpl listener, Consumer<ConfigurationTask> tasks) {
        loaderSync.accept(listener, tasks);
    }

    /**
     * Queues the replay for a joining player when there is something to replay. Each loader calls this before its
     * registry id sync.
     */
    public static void configure(ServerConfigurationPacketListenerImpl listener, Consumer<ConfigurationTask> tasks) {
        if (RegistryReplay.entries().isEmpty() && RegistryReplay.removedKeys().isEmpty()) {
            return;
        }
        Connection connection = ((ServerCommonPacketListenerAccessor) listener).empiric$connection();
        if (connection.isMemoryConnection()) {
            return;
        }
        tasks.accept(new Task());
    }

    public static void handle(ReplayPackets.Done packet, Consumer<Component> disconnect, Runnable finish) {
        if (packet.error().isEmpty()) {
            finish.run();
            return;
        }
        disconnect.accept(Component.literal("Your game couldn't add this server's registry entries: " + packet.error()));
    }

    /**
     * Sends every remote player back through configuration, so they get entries made since they joined. They see a
     * short loading screen and keep their place in the world.
     *
     * @return how many players were sent back
     */
    public static int reconfigure(MinecraftServer server) {
        int count = 0;
        for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
            if (((ServerCommonPacketListenerAccessor) player.connection).empiric$connection().isMemoryConnection()) {
                continue;
            }
            RECONFIGURING.add(player.getUUID());
            player.connection.switchToConfig();
            count++;
        }
        return count;
    }

    /**
     * Whether this listener belongs to a player that {@link #reconfigure} sent back. Clears the mark.
     */
    public static boolean isReconfiguring(ServerConfigurationPacketListenerImpl listener) {
        return RECONFIGURING.contains(listener.getOwner().getId());
    }

    public static boolean reconfiguring(ServerConfigurationPacketListenerImpl listener) {
        return RECONFIGURING.remove(listener.getOwner().getId());
    }

    private record Task() implements ConfigurationTask {

        @Override
        public void start(Consumer<Packet<?>> packets) {
            packets.accept(new ClientboundCustomPayloadPacket(new ReplayPackets.Entries(RegistryReplay.toJson().toString())));
        }

        @Override
        public Type type() {
            return TASK;
        }
    }
}
