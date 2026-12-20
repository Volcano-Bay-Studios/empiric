package xyz.volcanobay.empiric.content;

import com.google.gson.JsonObject;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Helpers for packs empiric writes to disk.
 */
public final class GeneratedPacks {

    private GeneratedPacks() {
    }

    /**
     * Deletes a folder and everything in it, doing nothing if it doesn't exist.
     */
    public static void deleteTree(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(folder)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    /**
     * Writes {@code pack.mcmeta} into a pack folder, with the pack format of the running game for {@code type}.
     */
    public static void writeMeta(Path folder, String description, PackType type) throws IOException {
        int format = SharedConstants.getCurrentVersion().getPackVersion(type);
        JsonObject pack = new JsonObject();
        pack.addProperty("description", description);
        pack.addProperty("pack_format", format);
        JsonObject meta = new JsonObject();
        meta.add("pack", pack);
        Files.writeString(folder.resolve("pack.mcmeta"), meta.toString());
    }

    /**
     * A pack read from a folder, or null if its metadata can't be read.
     */
    public static Pack folderPack(String id, String title, PackSource source, Path folder, PackType type, Pack.Position position, boolean fixed) {
        PackLocationInfo location = new PackLocationInfo(id, Component.literal(title), source, Optional.empty());
        return Pack.readMetaAndCreate(location, new PathPackResources.PathResourcesSupplier(folder), type, new PackSelectionConfig(true, position, fixed));
    }
}
