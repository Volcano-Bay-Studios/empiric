package xyz.volcanobay.empiric.client.emissive;

import com.mojang.blaze3d.platform.NativeImage;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.server.packs.resources.ResourceMetadata;
import org.jetbrains.annotations.Nullable;

public final class EmissiveSprite implements AutoCloseable {

    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final int columns;
    private final NativeImage[] levels;
    @Nullable
    private final int[] frameIndices;
    @Nullable
    private final int[] frameTimes;
    private final boolean interpolated;
    @Nullable
    private NativeImage[] blended;
    private int uploadedIndex = -1;

    private EmissiveSprite(TextureAtlasSprite sprite, NativeImage[] levels, @Nullable int[] frameIndices, @Nullable int[] frameTimes, boolean interpolated) {
        this.x = sprite.getX();
        this.y = sprite.getY();
        this.width = sprite.contents().width();
        this.height = sprite.contents().height();
        this.columns = Math.max(1, levels[0].getWidth() / width);
        this.levels = levels;
        this.frameIndices = frameIndices;
        this.frameTimes = frameTimes;
        this.interpolated = interpolated;
    }

    // Same frame list as vanilla SpriteContents builds, so frame numbers from its ticker line up.
    public static EmissiveSprite create(TextureAtlasSprite sprite, NativeImage[] levels, ResourceMetadata metadata) {
        AnimationMetadataSection animation = metadata.getSection(AnimationMetadataSection.SERIALIZER).orElse(AnimationMetadataSection.EMPTY);
        int width = sprite.contents().width();
        int height = sprite.contents().height();
        int count = (levels[0].getWidth() / width) * (levels[0].getHeight() / height);
        IntArrayList indices = new IntArrayList();
        IntArrayList times = new IntArrayList();
        animation.forEachFrame((index, time) -> {
            indices.add(index);
            times.add(time);
        });
        if (indices.isEmpty()) {
            for (int i = 0; i < count; i++) {
                indices.add(i);
                times.add(animation.getDefaultFrameTime());
            }
        } else {
            for (int i = indices.size() - 1; i >= 0; i--) {
                if (times.getInt(i) <= 0 || indices.getInt(i) < 0 || indices.getInt(i) >= count) {
                    indices.removeInt(i);
                    times.removeInt(i);
                }
            }
        }
        if (indices.size() <= 1) {
            return new EmissiveSprite(sprite, levels, null, null, false);
        }
        return new EmissiveSprite(sprite, levels, indices.toIntArray(), times.toIntArray(), animation.isInterpolatedFrames());
    }

    public void uploadFirstFrame() {
        if (frameIndices == null) {
            upload(levels, 0, 0);
            return;
        }
        uploadFrame(frameIndices[0]);
    }

    public void tick(int frame, int subFrame) {
        if (frameIndices == null || frameTimes == null || frame < 0 || frame >= frameIndices.length) {
            return;
        }
        int index = frameIndices[frame];
        if (subFrame == 0) {
            if (index != uploadedIndex) {
                uploadFrame(index);
            }
            return;
        }
        if (!interpolated) {
            return;
        }
        int next = frameIndices[(frame + 1) % frameIndices.length];
        if (index != next) {
            uploadBlend(index, next, 1.0 - (double) subFrame / frameTimes[frame]);
        }
    }

    private void uploadFrame(int index) {
        upload(levels, (index % columns) * width, (index / columns) * height);
        uploadedIndex = index;
    }

    private void uploadBlend(int from, int to, double delta) {
        if (blended == null) {
            blended = new NativeImage[levels.length];
            for (int level = 0; level < levels.length; level++) {
                blended[level] = new NativeImage(width >> level, height >> level, false);
            }
        }
        for (int level = 0; level < levels.length; level++) {
            int levelWidth = width >> level;
            int levelHeight = height >> level;
            int fromX = (from % columns) * width >> level;
            int fromY = (from / columns) * height >> level;
            int toX = (to % columns) * width >> level;
            int toY = (to / columns) * height >> level;
            for (int py = 0; py < levelHeight; py++) {
                for (int px = 0; px < levelWidth; px++) {
                    int a = levels[level].getPixelRGBA(fromX + px, fromY + py);
                    int b = levels[level].getPixelRGBA(toX + px, toY + py);
                    blended[level].setPixelRGBA(px, py, mix(a, b, delta));
                }
            }
        }
        upload(blended, 0, 0);
        uploadedIndex = -1;
    }

    private static int mix(int a, int b, double delta) {
        int result = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int channel = (int) (delta * (a >>> shift & 0xFF) + (1.0 - delta) * (b >>> shift & 0xFF));
            result |= channel << shift;
        }
        return result;
    }

    private void upload(NativeImage[] images, int frameX, int frameY) {
        for (int level = 0; level < images.length; level++) {
            images[level].upload(level, x >> level, y >> level, frameX >> level, frameY >> level, width >> level, height >> level, images.length > 1, false);
        }
    }

    @Override
    public void close() {
        for (NativeImage image : levels) {
            image.close();
        }
        if (blended != null) {
            for (NativeImage image : blended) {
                image.close();
            }
            blended = null;
        }
    }
}
