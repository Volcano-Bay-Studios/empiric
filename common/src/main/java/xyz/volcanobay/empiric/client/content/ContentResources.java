package xyz.volcanobay.empiric.client.content;

import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.content.GeneratedPacks;
import xyz.volcanobay.empiric.core.content.ContentCache;
import xyz.volcanobay.empiric.core.content.ContentFile;
import xyz.volcanobay.empiric.core.content.ContentManifest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * The server's assets as a resource pack on the client. It sits above every other pack and can't be turned off, like
 * a server resource pack, but it doesn't depend on the player allowing server packs. It lasts until the player leaves.
 */
public final class ContentResources {

    private static final String PACK_ID = "empiric/server_content";

    private static volatile Set<String> active = Set.of();

    private ContentResources() {
    }

    private static Path folder() {
        return ContentSyncClient.folder().resolve("server-assets");
    }

    /**
     * Puts the manifest's cached assets in the pack and reloads resources if they changed.
     *
     * @return done once resources are reloaded, or right away if nothing changed
     */
    public static CompletableFuture<Void> activate(ContentManifest manifest, ContentCache cache) {
        Set<String> wanted = new HashSet<>();
        List<ContentFile> files = manifest.files().stream().filter(file -> file.path().startsWith("assets/") && cache.has(file.hash())).toList();
        for (ContentFile file : files) {
            wanted.add(file.path() + "=" + file.hash());
        }
        if (wanted.equals(active)) {
            return CompletableFuture.completedFuture(null);
        }
        try {
            Path folder = folder();
            GeneratedPacks.deleteTree(folder);
            Files.createDirectories(folder);
            GeneratedPacks.writeMeta(folder, "Server content", PackType.CLIENT_RESOURCES);
            for (ContentFile file : files) {
                Path target = folder.resolve(file.path()).normalize();
                if (!target.startsWith(folder)) {
                    continue;
                }
                Files.createDirectories(target.getParent());
                Files.copy(cache.path(file.hash()), target);
            }
        } catch (IOException e) {
            Empiric.LOGGER.error("Couldn't set up the server's assets", e);
            return CompletableFuture.completedFuture(null);
        }
        active = Set.copyOf(wanted);
        Empiric.LOGGER.info("Loading {} asset files from the server", files.size());
        return Minecraft.getInstance().reloadResourcePacks();
    }

    /**
     * Drops the server's assets when the player leaves.
     */
    public static void clear() {
        if (active.isEmpty()) {
            return;
        }
        active = Set.of();
        try {
            GeneratedPacks.deleteTree(folder());
        } catch (IOException e) {
            Empiric.LOGGER.warn("Couldn't delete the server's assets", e);
        }
        Minecraft.getInstance().reloadResourcePacks();
    }

    /**
     * Offers the pack to the client's pack repository while it has assets.
     */
    public static void addPacks(Consumer<Pack> packs) {
        Path folder = folder();
        if (active.isEmpty() || !Files.isDirectory(folder)) {
            return;
        }
        Pack pack = GeneratedPacks.folderPack(PACK_ID, "Server content", PackSource.SERVER, folder, PackType.CLIENT_RESOURCES, Pack.Position.TOP, true);
        if (pack != null) {
            packs.accept(pack);
        }
    }
}
