package xyz.volcanobay.empiric.neoforge.content;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import xyz.volcanobay.empiric.client.content.ContentSyncClient;
import xyz.volcanobay.empiric.client.content.ReplaySyncClient;
import xyz.volcanobay.empiric.networking.packet.ContentPackets;
import xyz.volcanobay.empiric.networking.packet.ReplayPackets;

/**
 * The client handlers of the content download. They run on the client thread.
 */
final class NeoContentClient {

    private NeoContentClient() {
    }

    static void manifest(ContentPackets.Manifest payload, IPayloadContext context) {
        ContentSyncClient.handleManifest(payload, link(context));
    }

    static void replay(ReplayPackets.Entries payload, IPayloadContext context) {
        ReplaySyncClient.handle(payload, link(context));
    }

    private static ContentSyncClient.Link link(IPayloadContext context) {
        return new ContentSyncClient.Link() {
            @Override
            public void send(CustomPacketPayload reply) {
                context.reply(reply);
            }

            @Override
            public void disconnect(Component reason) {
                context.connection().disconnect(reason);
            }
        };
    }

    static void chunk(ContentPackets.Chunk payload, IPayloadContext context) {
        ContentSyncClient.handleChunk(payload);
    }
}
