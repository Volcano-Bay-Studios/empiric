package xyz.volcanobay.empiric.api.client.emissive;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.MipmapGenerator;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.client.emissive.EmissiveSprite;
import xyz.volcanobay.empiric.mixin.client.emissive.SpriteContentsAccessor;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Emissive textures for the block atlas. A texture {@code foo.png} with a sibling {@code foo_e.png} in the same
 * namespace and folder glows (see {@link EmissiveFiles}). Each pixel of the map multiplies the base texture's colour
 * by its RGB, and its alpha is the strength. A white map glows in the base colour and a coloured map tints the glow.
 * <p>
 * Empiric keeps an emissive atlas that matches the block atlas exactly. It has the same size and mip levels, every map
 * sits at its sprite's rect, and everything else is transparent black. Animated sprites stay on the same frame as the
 * base sprite, including interpolated frames. So a renderer can sample {@link #atlasTexture()} at the same UVs it
 * samples the block atlas with.
 * <p>
 * Unless {@link #setFallbackPass(boolean)} turns it off, Empiric also draws the glow itself in a second full-bright
 * pass, for Empiric models and for items drawn through vanilla item rendering. A mod with its own pipeline that draws
 * the glow should turn the fallback off.
 * <p>
 * Everything here is for the render thread.
 */
public final class EmissiveTextures {

    private static final int CLEAR_TILE = 256;
    private static final Map<SpriteContents, EmissiveSprite> SPRITES = new HashMap<>();
    private static final Set<ResourceLocation> NAMES = new HashSet<>();
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
    private static int texture;
    private static int blockAtlas;
    private static int generation;
    private static boolean fallbackPass = true;
    @Nullable
    private static ResourceLocation glowTarget;

    private EmissiveTextures() {
    }

    /**
     * @return the GL texture id of the emissive atlas. It's 0 before the block atlas is first built, and when no sprite
     * has an emissive map. The id can change when resources reload, so read it again after each rebuild
     */
    public static int atlasTexture() {
        return texture;
    }

    /**
     * @return whether any block atlas sprite has an emissive map
     */
    public static boolean any() {
        return !SPRITES.isEmpty();
    }

    /**
     * @return whether the sprite is on the block atlas and has an emissive map
     */
    public static boolean has(TextureAtlasSprite sprite) {
        return !SPRITES.isEmpty() && SPRITES.containsKey(sprite.contents());
    }

    /**
     * @param spriteId a block atlas sprite name, like {@code minecraft:block/stone}
     * @return whether that sprite has an emissive map
     */
    public static boolean has(ResourceLocation spriteId) {
        return NAMES.contains(spriteId);
    }

    /**
     * Adds a listener that runs on the render thread after each rebuild of the emissive atlas, which happens whenever
     * the block atlas is built. A listener that throws is logged and the rest still run.
     */
    public static void addListener(Runnable listener) {
        LISTENERS.add(listener);
    }

    public static void removeListener(Runnable listener) {
        LISTENERS.remove(listener);
    }

    /**
     * Turns Empiric's own glow pass on or off. It's on by default.
     */
    public static void setFallbackPass(boolean enabled) {
        fallbackPass = enabled;
    }

    public static boolean fallbackPass() {
        return fallbackPass;
    }

    /**
     * Sends Empiric's glow into a Veil framebuffer instead of the main target. Pass null, the default, to draw the glow
     * into the main target as before.
     * <p>
     * The framebuffer is looked up each frame, and the glow is skipped on a frame where it doesn't exist. The glow is
     * added with one-one blending, so clear the framebuffer every frame. Colours are linear. The sRGB texture colours are
     * converted with {@code pow(colour, 2.2)} and then multiplied by the tint, where the source has one, and the emissive alpha. The glow is depth
     * tested with less-or-equal against the depth of the main target, which is copied into the framebuffer before each
     * glow batch, and it doesn't write depth. The framebuffer needs a depth attachment in the same
     * format as the main target.
     * <p>
     * The glow covers Empiric models, items drawn through the item renderer and the solid and cutout blocks of chunks.
     * Block entities are not covered. It only goes into the target while the level is rendering, so items and models
     * drawn in screens and the first person hand use the main target as before. The depth is copied again before each
     * glow batch, and chunk glow is drawn after entities. Sable sub-levels glow only when Sable uses its Fancy render
     * dispatcher, not the Vanilla one. The glow is only drawn while {@link #fallbackPass()} is on.
     *
     * @param framebuffer the name of a Veil framebuffer, or null
     */
    public static void setGlowTarget(@Nullable ResourceLocation framebuffer) {
        glowTarget = framebuffer;
    }

    /**
     * @return the name of the Veil framebuffer the glow is drawn into, or null when it is drawn into the main target
     * @see #setGlowTarget
     */
    @Nullable
    public static ResourceLocation glowTarget() {
        return glowTarget;
    }

    public static int generation() {
        return generation;
    }

    public static boolean drawsFallback() {
        return fallbackPass && texture != 0;
    }

    public static void rebuild(TextureAtlas atlas, SpriteLoader.Preparations preparations) {
        RenderSystem.assertOnRenderThreadOrInit();
        clear();
        ResourceManager resources = Minecraft.getInstance().getResourceManager();
        int mipLevel = preparations.mipLevel();
        for (TextureAtlasSprite sprite : preparations.regions().values()) {
            EmissiveSprite emissive = load(resources, sprite, mipLevel);
            if (emissive != null) {
                SPRITES.put(sprite.contents(), emissive);
                NAMES.add(sprite.contents().name());
            }
        }
        blockAtlas = atlas.getId();
        if (SPRITES.isEmpty()) {
            if (texture != 0) {
                TextureUtil.releaseTextureId(texture);
                texture = 0;
            }
        } else {
            if (texture == 0) {
                texture = TextureUtil.generateTextureId();
            }
            TextureUtil.prepareImage(texture, mipLevel, preparations.width(), preparations.height());
            clearTexture(preparations.width(), preparations.height(), mipLevel);
            for (EmissiveSprite sprite : SPRITES.values()) {
                sprite.uploadFirstFrame();
            }
            GlStateManager._bindTexture(blockAtlas);
            Empiric.LOGGER.info("Built the emissive atlas with {} sprites", SPRITES.size());
        }
        generation++;
        for (Runnable listener : LISTENERS) {
            try {
                listener.run();
            } catch (RuntimeException e) {
                Empiric.LOGGER.error("An emissive atlas listener failed", e);
            }
        }
    }

    public static void tick(SpriteContents contents, int frame, int subFrame) {
        if (!RenderSystem.isOnRenderThread()) {
            RenderSystem.recordRenderCall(() -> tick(contents, frame, subFrame));
            return;
        }
        EmissiveSprite sprite = SPRITES.get(contents);
        if (sprite == null || texture == 0) {
            return;
        }
        GlStateManager._bindTexture(texture);
        sprite.tick(frame, subFrame);
        GlStateManager._bindTexture(blockAtlas);
    }

    @Nullable
    private static EmissiveSprite load(ResourceManager resources, TextureAtlasSprite sprite, int mipLevel) {
        SpriteContents contents = sprite.contents();
        ResourceLocation file = EmissiveFiles.emissiveFile(contents.name());
        Optional<Resource> resource = resources.getResource(file);
        if (resource.isEmpty()) {
            return null;
        }
        NativeImage image;
        try (InputStream stream = resource.get().open()) {
            image = NativeImage.read(stream);
        } catch (IOException e) {
            Empiric.LOGGER.warn("Couldn't read the emissive map {}", file, e);
            return null;
        }
        NativeImage base = ((SpriteContentsAccessor) contents).empiric$originalImage();
        if (!EmissiveFiles.fits(image.getWidth(), image.getHeight(), base.getWidth(), base.getHeight())) {
            Empiric.LOGGER.warn("Skipped the emissive map {}, it's {}x{} but its sprite is {}x{}", file, image.getWidth(), image.getHeight(), base.getWidth(), base.getHeight());
            image.close();
            return null;
        }
        NativeImage[] levels = MipmapGenerator.generateMipLevels(new NativeImage[]{image}, mipLevel);
        return EmissiveSprite.create(sprite, levels, contents.metadata());
    }

    private static void clearTexture(int width, int height, int mipLevel) {
        try (NativeImage empty = new NativeImage(CLEAR_TILE, CLEAR_TILE, true)) {
            for (int level = 0; level <= mipLevel; level++) {
                int levelWidth = width >> level;
                int levelHeight = height >> level;
                for (int tileY = 0; tileY < levelHeight; tileY += CLEAR_TILE) {
                    for (int tileX = 0; tileX < levelWidth; tileX += CLEAR_TILE) {
                        empty.upload(level, tileX, tileY, 0, 0, Math.min(CLEAR_TILE, levelWidth - tileX), Math.min(CLEAR_TILE, levelHeight - tileY), mipLevel > 0, false);
                    }
                }
            }
        }
    }

    private static void clear() {
        for (EmissiveSprite sprite : SPRITES.values()) {
            sprite.close();
        }
        SPRITES.clear();
        NAMES.clear();
    }
}
