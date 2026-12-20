package xyz.volcanobay.empiric.fabric.content;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.impl.registry.sync.RegistrySyncManager;
import net.minecraft.resources.ResourceLocation;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.content.ContentSyncServer;
import xyz.volcanobay.empiric.content.replay.ReplaySyncServer;
import xyz.volcanobay.empiric.mixin.ServerCommonPacketListenerAccessor;
import xyz.volcanobay.empiric.networking.packet.ContentPackets;
import xyz.volcanobay.empiric.networking.packet.ReplayPackets;

/**
 * Runs the content download while players join, through Fabric's configuration networking.
 */
public final class FabricContentSync {

    private FabricContentSync() {
    }

    public static void register() {
        PayloadTypeRegistry.configurationS2C().register(ContentPackets.Manifest.TYPE, ContentPackets.Manifest.CODEC);
        PayloadTypeRegistry.configurationS2C().register(ContentPackets.Chunk.TYPE, ContentPackets.Chunk.CODEC);
        PayloadTypeRegistry.configurationC2S().register(ContentPackets.Action.TYPE, ContentPackets.Action.CODEC);
        PayloadTypeRegistry.playS2C().register(ContentPackets.Manifest.TYPE, ContentPackets.Manifest.CODEC);
        PayloadTypeRegistry.playS2C().register(ContentPackets.Chunk.TYPE, ContentPackets.Chunk.CODEC);
        PayloadTypeRegistry.playC2S().register(ContentPackets.Action.TYPE, ContentPackets.Action.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ContentPackets.Action.TYPE, (payload, context) ->
                context.server().execute(() -> ContentSyncServer.handle(context.player().connection, payload, () -> {
                })));
        ServerConfigurationNetworking.registerGlobalReceiver(ContentPackets.Action.TYPE, (payload, context) ->
                context.server().execute(() -> ContentSyncServer.handle(context.networkHandler(), payload,
                        () -> context.networkHandler().completeTask(ContentSyncServer.TASK))));
        PayloadTypeRegistry.configurationS2C().register(ReplayPackets.Entries.TYPE, ReplayPackets.Entries.CODEC);
        PayloadTypeRegistry.configurationC2S().register(ReplayPackets.Done.TYPE, ReplayPackets.Done.CODEC);
        ServerConfigurationNetworking.registerGlobalReceiver(ReplayPackets.Done.TYPE, (payload, context) ->
                context.server().execute(() -> ReplaySyncServer.handle(payload, context.networkHandler()::disconnect,
                        () -> context.networkHandler().completeTask(ReplaySyncServer.TASK))));
        ResourceLocation replayPhase = Empiric.id("replay");
        ServerConfigurationConnectionEvents.BEFORE_CONFIGURE.addPhaseOrdering(replayPhase, Event.DEFAULT_PHASE);
        ServerConfigurationConnectionEvents.BEFORE_CONFIGURE.register(replayPhase, (handler, server) -> {
            if (ServerConfigurationNetworking.canSend(handler, ReplayPackets.Entries.TYPE)) {
                ReplaySyncServer.configure(handler, handler::addTask);
            }
        });
        ReplaySyncServer.setLoaderRegistrySync((listener, tasks) -> RegistrySyncManager.configureClient(listener, ((ServerCommonPacketListenerAccessor) listener).empiric$server()));
        ServerConfigurationConnectionEvents.CONFIGURE.register((handler, server) -> {
            if (ServerConfigurationNetworking.canSend(handler, ContentPackets.Manifest.TYPE)) {
                ContentSyncServer.configure(handler, handler::addTask);
            }
        });
    }
}
