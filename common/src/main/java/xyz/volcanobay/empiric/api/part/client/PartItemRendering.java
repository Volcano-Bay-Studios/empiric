package xyz.volcanobay.empiric.api.part.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.part.PartStacking;
import xyz.volcanobay.empiric.api.part.PartType;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Draws an item in the box of a part, which is how a part with no model of its own is drawn.
 */
public final class PartItemRendering {

    private static final float FLAT_SCALE = 1.4f;
    private static final float MIN_EXTENT = 1.0E-4f;
    private static final Set<ResourceLocation> REPORTED = new HashSet<>();
    private static final Map<BakedModel, AABB> BOUNDS = new WeakHashMap<>();

    private PartItemRendering() {
    }

    /**
     * Client only. Draws the stack so it fills the part's box. An item with real geometry is scaled to fit the box and
     * centred in it. A flat item is drawn as a sprite lying in the box, sized by the box's longest side. An item with no
     * model is not drawn, and is logged once.
     *
     * @param pose  at the part's minimum corner, one unit a block, so the box is {@code width / 16} by {@code height / 16}
     *              by {@code depth / 16}
     * @param level used to resolve the item's model, may be null
     */
    public static void renderItem(PartType type, ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light, int overlay, @Nullable Level level) {
        renderItem(type, stack, 1, pose, buffers, light, overlay, level);
    }

    /**
     * Client only. Like {@link #renderItem(PartType, ItemStack, PoseStack, MultiBufferSource, int, int, Level)}, and a part
     * that fills is drawn as {@link PartStacking#layers} layers of its own height, one on top of the other.
     *
     * @param count how many are stacked
     */
    public static void renderItem(PartType type, ItemStack stack, int count, PoseStack pose, MultiBufferSource buffers, int light, int overlay, @Nullable Level level) {
        if (stack.isEmpty()) {
            return;
        }
        int layers = PartStacking.layers(type, count);
        pose.pushPose();
        for (int layer = 0; layer < layers; layer++) {
            renderLayer(type, stack, pose, buffers, light, overlay, level);
            pose.translate(0, type.height() / 16f, 0);
        }
        pose.popPose();
    }

    private static void renderLayer(PartType type, ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light, int overlay, @Nullable Level level) {
        Minecraft minecraft = Minecraft.getInstance();
        BakedModel model = minecraft.getItemRenderer().getModel(stack, level, null, 0);
        if (model == minecraft.getModelManager().getMissingModel()) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (REPORTED.add(id)) {
                Empiric.LOGGER.warn("Item {} has no model, so it isn't drawn in the part {}", id, type.id());
            }
            return;
        }
        float width = type.width();
        float height = type.height();
        float depth = type.depth();
        pose.pushPose();
        pose.translate(width / 32, height / 32, depth / 32);
        if (model.isGui3d()) {
            fit(pose, model, width / 16, height / 16, depth / 16);
            minecraft.getItemRenderer().renderStatic(stack, ItemDisplayContext.NONE, light, overlay, pose, buffers, level, 0);
        } else {
            float size = Math.max(height, Math.max(width, depth)) * FLAT_SCALE / 16;
            pose.mulPose(Axis.YP.rotationDegrees(90));
            pose.mulPose(Axis.ZP.rotationDegrees(135));
            pose.scale(size, size, size);
            minecraft.getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light, overlay, pose, buffers, level, 0);
        }
        pose.popPose();
    }

    /**
     * Forgets the measured sizes of item models. Called when resources reload.
     */
    public static void invalidate() {
        BOUNDS.clear();
    }

    private static void fit(PoseStack pose, BakedModel model, float width, float height, float depth) {
        AABB bounds = bounds(model);
        double scale = Math.min(width / Math.max(bounds.getXsize(), MIN_EXTENT), Math.min(height / Math.max(bounds.getYsize(), MIN_EXTENT), depth / Math.max(bounds.getZsize(), MIN_EXTENT)));
        pose.scale((float) scale, (float) scale, (float) scale);
        pose.translate(0.5 - bounds.getCenter().x, 0.5 - bounds.getCenter().y, 0.5 - bounds.getCenter().z);
    }

    private static AABB bounds(BakedModel model) {
        return BOUNDS.computeIfAbsent(model, PartItemRendering::measure);
    }

    private static AABB measure(BakedModel model) {
        RandomSource random = RandomSource.create(0);
        Vector3d low = new Vector3d(Double.MAX_VALUE);
        Vector3d high = new Vector3d(-Double.MAX_VALUE);
        boolean any = false;
        for (int i = 0; i <= Direction.values().length; i++) {
            Direction side = i == Direction.values().length ? null : Direction.values()[i];
            for (BakedQuad quad : model.getQuads(null, side, random)) {
                int[] data = quad.getVertices();
                for (int vertex = 0; vertex < 4; vertex++) {
                    Vector3d point = new Vector3d(Float.intBitsToFloat(data[vertex * 8]), Float.intBitsToFloat(data[vertex * 8 + 1]), Float.intBitsToFloat(data[vertex * 8 + 2]));
                    low.min(point);
                    high.max(point);
                    any = true;
                }
            }
        }
        return any ? new AABB(low.x, low.y, low.z, high.x, high.y, high.z) : new AABB(0, 0, 0, 1, 1, 1);
    }
}
