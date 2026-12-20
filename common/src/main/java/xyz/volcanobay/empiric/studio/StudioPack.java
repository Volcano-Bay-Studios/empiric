package xyz.volcanobay.empiric.studio;

import net.minecraft.server.packs.PackResources;

import java.nio.file.Path;

/**
 * A place Studio shows files from: a world datapack, a mod, or vanilla.
 *
 * @param id         {@code world/<folder>}, {@code mod/<modid>} or {@code vanilla}
 * @param kind       {@code world}, {@code source} (a mod's source resources in development), {@code mod} or {@code vanilla}
 * @param dataRoot   the folder holding namespaces of data, or null when it can only be listed through {@code resources}
 * @param assetsRoot the folder holding namespaces of assets, or null
 * @param writeRoot  the folder holding {@code data} and {@code assets} that saves go to, or null when read-only
 * @param resources  the pack as the server reads it, or null
 */
public record StudioPack(String id, String title, String kind, Path dataRoot, Path assetsRoot, Path writeRoot, PackResources resources) {

    public boolean writable() {
        return writeRoot != null;
    }
}
