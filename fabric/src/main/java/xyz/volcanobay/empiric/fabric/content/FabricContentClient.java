package xyz.volcanobay.empiric.fabric.content;

import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.client.content.ContentSyncClient;
import xyz.volcanobay.empiric.client.content.ReplaySyncClient;
import xyz.volcanobay.empiric.networking.packet.ContentPackets;
import xyz.volcanobay.empiric.networking.packet.ReplayPackets;

/**
 * The client handlers of the content download, moved onto the client thread.
 */
public final class FabricContentClient {

    private FabricContentClient() {
    }

    public static void register() {
        ClientConfigurationNetworking.registerGlobalReceiver(ContentPackets.Manifest.TYPE, (payload, context) ->
                context.client().execute(() -> ContentSyncClient.handleManifest(payload, link(context))));
        ClientConfigurationNetworking.registerGlobalReceiver(ReplayPackets.Entries.TYPE, (payload, context) ->
                context.client().execute(() -> ReplaySyncClient.handle(payload, link(context))));
        ClientConfigurationNetworking.registerGlobalReceiver(ContentPackets.Chunk.TYPE, (payload, context) ->
                context.client().execute(() -> ContentSyncClient.handleChunk(payload)));
        ClientPlayNetworking.registerGlobalReceiver(ContentPackets.Manifest.TYPE, (payload, context) ->
                context.client().execute(() -> ContentSyncClient.handleManifest(payload, playLink(context))));
        ClientPlayNetworking.registerGlobalReceiver(ContentPackets.Chunk.TYPE, (payload, context) ->
                context.client().execute(() -> ContentSyncClient.handleChunk(payload)));
    }

    private static ContentSyncClient.Link playLink(ClientPlayNetworking.Context context) {
        return new ContentSyncClient.Link() {
            @Override
            public void send(CustomPacketPayload reply) {
                context.responseSender().sendPacket(reply);
            }

            @Override
            public void disconnect(Component reason) {
                context.responseSender().disconnect(reason);
            }
        };
    }

    private static ContentSyncClient.Link link(ClientConfigurationNetworking.Context context) {
        return new ContentSyncClient.Link() {
            @Override
            public void send(CustomPacketPayload reply) {
                context.responseSender().sendPacket(reply);
            }

            @Override
            public void disconnect(Component reason) {
                context.responseSender().disconnect(reason);
            }
        };
    }
}
