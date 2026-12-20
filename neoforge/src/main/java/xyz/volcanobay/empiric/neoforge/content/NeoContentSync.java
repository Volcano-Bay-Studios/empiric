package xyz.volcanobay.empiric.neoforge.content;

import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.network.configuration.SyncRegistries;
import net.neoforged.neoforge.network.payload.FrozenRegistryPayload;
import net.neoforged.neoforge.network.payload.FrozenRegistrySyncCompletedPayload;
import net.neoforged.neoforge.network.payload.FrozenRegistrySyncStartPayload;
import xyz.volcanobay.empiric.content.ContentSyncServer;
import xyz.volcanobay.empiric.content.replay.ReplaySyncServer;
import xyz.volcanobay.empiric.networking.packet.ContentPackets;
import xyz.volcanobay.empiric.networking.packet.ReplayPackets;

/**
 * Runs the content download while players join, through NeoForge's configuration tasks and payloads.
 */
public final class NeoContentSync {

    private static final String VERSION = "1";

    private NeoContentSync() {
    }

    public static void register(IEventBus modEventBus) {
        ReplaySyncServer.setLoaderRegistrySync((listener, tasks) -> {
            if (listener.hasChannel(FrozenRegistrySyncStartPayload.TYPE) && listener.hasChannel(FrozenRegistryPayload.TYPE)
                    && listener.hasChannel(FrozenRegistrySyncCompletedPayload.TYPE) && !listener.getConnection().isMemoryConnection()) {
                tasks.accept(new SyncRegistries());
            }
        });
        modEventBus.addListener((RegisterPayloadHandlersEvent event) -> {
            PayloadRegistrar registrar = event.registrar(VERSION);
            registrar.commonToClient(ContentPackets.Manifest.TYPE, ContentPackets.Manifest.CODEC, NeoContentClient::manifest);
            registrar.commonToClient(ContentPackets.Chunk.TYPE, ContentPackets.Chunk.CODEC, NeoContentClient::chunk);
            registrar.commonToServer(ContentPackets.Action.TYPE, ContentPackets.Action.CODEC, (payload, context) -> {
                boolean joining = context.listener() instanceof ServerConfigurationPacketListenerImpl;
                ContentSyncServer.handle(context.listener(), payload, () -> {
                    if (joining) {
                        context.finishCurrentTask(ContentSyncServer.TASK);
                    }
                });
            });
            registrar.configurationToClient(ReplayPackets.Entries.TYPE, ReplayPackets.Entries.CODEC, NeoContentClient::replay);
            registrar.configurationToServer(ReplayPackets.Done.TYPE, ReplayPackets.Done.CODEC,
                    (payload, context) -> ReplaySyncServer.handle(payload, context::disconnect, () -> context.finishCurrentTask(ReplaySyncServer.TASK)));
        });
        modEventBus.addListener((RegisterConfigurationTasksEvent event) -> {
            if (event.getListener() instanceof ServerConfigurationPacketListenerImpl listener) {
                ContentSyncServer.configure(listener, event::register);
            }
        });
    }
}
