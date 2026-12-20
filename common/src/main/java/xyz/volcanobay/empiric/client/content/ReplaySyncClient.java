package xyz.volcanobay.empiric.client.content;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.content.replay.RegistryReplay;
import xyz.volcanobay.empiric.content.replay.ReplayKinds;
import xyz.volcanobay.empiric.content.replay.ReplayEntry;
import xyz.volcanobay.empiric.mixin.client.content.EntityRenderersAccessor;
import xyz.volcanobay.empiric.networking.packet.ReplayPackets;

import java.util.List;

/**
 * Makes the server's runtime registry entries on this client while it joins, then reloads resources so their models
 * and renderers exist before the world loads.
 */
public final class ReplaySyncClient {

    private ReplaySyncClient() {
    }

    public static void handle(ReplayPackets.Entries packet, ContentSyncClient.Link link) {
        List<ReplayEntry> added;
        try {
            JsonObject json = JsonParser.parseString(packet.json()).getAsJsonObject();
            added = RegistryReplay.apply(RegistryReplay.entriesFromJson(json));
            RegistryReplay.setRemoved(RegistryReplay.removedFromJson(json));
        } catch (RuntimeException e) {
            Empiric.LOGGER.error("Couldn't replay the server's registry entries", e);
            link.send(new ReplayPackets.Done(String.valueOf(e.getMessage())));
            return;
        }
        for (ReplayEntry entry : added) {
            if (entry.registry().equals(Registries.ENTITY_TYPE.location())) {
                EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(entry.id());
                if (entry.kind().equals(ReplayKinds.DATA_ENTITY)) {
                    DataAssets.registerRenderers();
                } else {
                    EntityRenderersAccessor.empiric$providers().putIfAbsent(type, NoopRenderer::new);
                }
            }
        }
        if (added.isEmpty()) {
            link.send(new ReplayPackets.Done(""));
            return;
        }
        Empiric.LOGGER.info("Replayed {} registry entries from the server, reloading resources", added.size());
        Minecraft.getInstance().reloadResourcePacks().whenComplete((ignored, error) -> link.send(new ReplayPackets.Done(error == null ? "" : String.valueOf(error.getMessage()))));
    }
}
