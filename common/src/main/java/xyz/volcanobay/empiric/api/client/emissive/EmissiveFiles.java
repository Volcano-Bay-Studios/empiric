package xyz.volcanobay.empiric.api.client.emissive;

import net.minecraft.resources.ResourceLocation;

/**
 * The file convention for emissive maps. A sprite {@code ns:block/lamp}, read from
 * {@code ns:textures/block/lamp.png}, glows where {@code ns:textures/block/lamp_e.png} has alpha. Safe to use on a
 * server, since it touches no client classes.
 */
public final class EmissiveFiles {

    public static final String SUFFIX = "_e";

    private EmissiveFiles() {
    }

    /**
     * @param spriteId a sprite name as the block atlas knows it, like {@code minecraft:block/stone}
     * @return the emissive map's resource path, like {@code minecraft:textures/block/stone_e.png}
     */
    public static ResourceLocation emissiveFile(ResourceLocation spriteId) {
        return spriteId.withPath(path -> "textures/" + path + SUFFIX + ".png");
    }

    /**
     * An emissive map has to be exactly as big as the sprite's whole image, with every frame of an animated sprite
     * stacked the same way.
     *
     * @return whether a map of this size fits a sprite image of the base size
     */
    public static boolean fits(int width, int height, int baseWidth, int baseHeight) {
        return width == baseWidth && height == baseHeight;
    }
}
