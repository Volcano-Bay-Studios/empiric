package xyz.volcanobay.empiric.api.part.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.model.EmpiricModel;
import xyz.volcanobay.empiric.api.model.ModelLook;
import xyz.volcanobay.empiric.api.model.ModelPose;
import xyz.volcanobay.empiric.api.model.ModelRenderContext;
import xyz.volcanobay.empiric.api.model.ModelStates;
import xyz.volcanobay.empiric.api.part.PartStacking;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.client.StateItemModels;
import xyz.volcanobay.empiric.client.model.ModelClock;
import xyz.volcanobay.empiric.core.module.ModuleType;

import java.util.ArrayList;
import java.util.List;

/**
 * How each part type is drawn. A type uses the renderer of the first registered type module it has, or else just its
 * model.
 */
public final class PartRenderers {

    private record Entry(ModuleType<?, TypeAttachment> module, PieceRenderer renderer) {
    }

    private static final List<Entry> ENTRIES = new ArrayList<>();

    /**
     * Draws a part's model and {@code host.models} pieces. A part with neither draws its item in its box, see {@link PartItemRendering}.
     */
    public static final PieceRenderer MODEL = (piece, pose, light, overlay, placed) -> draw(piece.thing, pose, Minecraft.getInstance().renderBuffers().bufferSource(), light, overlay,
            ModelStates.look(piece.thing, ModelClock.partialTick()));

    private PartRenderers() {
    }

    /**
     * Client only. What {@link #MODEL} draws, for a caller that has its own buffers and pose. The thing is where the
     * part's state comes from, so a live thing, one from {@link xyz.volcanobay.empiric.api.thing.Things#view} or one
     * a caller built all work, and no stack carrying the state is needed. The item drawn when the part has no model and
     * no pieces is the thing's own stack, and a part that fills is drawn as tall as its count, see {@link PartStacking}.
     *
     * @param pose      at the part's minimum corner in its own frame
     * @param modelPose the transforms of the groups, see {@link PartRendering#renderModel(PartType, PoseStack, int, int, int, ModelLook)}.
     *                  Nothing is hidden or swapped, and the item model is the thing's state's
     */
    public static void draw(Thing thing, PoseStack pose, MultiBufferSource buffers, int light, int overlay, ModelPose modelPose) {
        draw(thing, thing.count(), pose, buffers, light, overlay, ModelLook.of(modelPose));
    }

    /**
     * Client only. Like {@link #draw(Thing, PoseStack, MultiBufferSource, int, int, ModelPose)} with a count of its own,
     * such as the count of the stack the thing was viewed from.
     *
     * @param count how many are stacked, which only matters to a part that fills
     */
    public static void draw(Thing thing, int count, PoseStack pose, MultiBufferSource buffers, int light, int overlay, ModelPose modelPose) {
        draw(thing, count, pose, buffers, light, overlay, ModelLook.of(modelPose));
    }

    /**
     * Client only. Like {@link #draw(Thing, PoseStack, MultiBufferSource, int, int, ModelPose)} with a look.
     *
     * @param look see {@link PartRendering#renderModel(PartType, PoseStack, int, int, int, ModelLook)}. Its model is
     *             drawn instead of the part's, and for a part with none instead of the item. Its item model is the one
     *             the item is drawn with, and the thing's state's if it has none
     */
    public static void draw(Thing thing, PoseStack pose, MultiBufferSource buffers, int light, int overlay, ModelLook look) {
        draw(thing, thing.count(), pose, buffers, light, overlay, look);
    }

    /**
     * Client only. Like {@link #draw(Thing, PoseStack, MultiBufferSource, int, int, ModelLook)} with a count of its own.
     *
     * @param count how many are stacked, which only matters to a part that fills
     */
    public static void draw(Thing thing, int count, PoseStack pose, MultiBufferSource buffers, int light, int overlay, ModelLook look) {
        PartType type = thing.type();
        ItemStack stack = thing.stack();
        if (type.model() == null && look.model() == null && type.pieces().isEmpty() && !stack.isEmpty()) {
            StateItemModels.push(look.itemModel() != null ? look.itemModel() : ModelStates.itemModel(thing));
            try {
                PartItemRendering.renderItem(type, stack, count, pose, buffers, light, overlay, Minecraft.getInstance().level);
            } finally {
                StateItemModels.pop();
            }
            return;
        }
        ModelRenderContext.push(thing);
        try {
            PartRendering.renderModel(type, pose, light, overlay, EmpiricModel.NO_TINT, look);
        } finally {
            ModelRenderContext.pop();
        }
    }

    /**
     * Client only. What {@link #MODEL} draws, for a caller that has its own buffers and pose.
     *
     * @param pose      at the part's minimum corner in its own frame
     * @param stack     the item drawn when the part has no model and no pieces, which may be empty
     * @param modelPose see {@link PartRendering#renderModel(PartType, PoseStack, int, int, int, ModelPose)}
     * @deprecated Use {@link #draw(Thing, PoseStack, MultiBufferSource, int, int, ModelLook)}, which takes the thing the
     * state comes from
     */
    @Deprecated
    public static void draw(PartType type, ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light, int overlay, ModelPose modelPose) {
        if (type.model() == null && type.pieces().isEmpty() && !stack.isEmpty()) {
            StateItemModels.push(null);
            try {
                PartItemRendering.renderItem(type, stack, pose, buffers, light, overlay, Minecraft.getInstance().level);
            } finally {
                StateItemModels.pop();
            }
            return;
        }
        PartRendering.renderModel(type, pose, light, overlay, EmpiricModel.NO_TINT, modelPose);
    }

    public static synchronized void register(ModuleType<?, TypeAttachment> module, PieceRenderer renderer) {
        ENTRIES.add(new Entry(module, renderer));
    }

    public static synchronized PieceRenderer of(PartType type) {
        for (Entry entry : ENTRIES) {
            if (entry.module().get(type.types()) != null) {
                return entry.renderer();
            }
        }
        return MODEL;
    }
}
