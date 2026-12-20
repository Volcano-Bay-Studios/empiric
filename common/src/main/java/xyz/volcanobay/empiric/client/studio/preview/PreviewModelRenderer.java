package xyz.volcanobay.empiric.client.studio.preview;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemStack;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewPose;
import xyz.volcanobay.empiric.api.model.EmpiricModel;
import xyz.volcanobay.empiric.api.model.ModelLook;
import xyz.volcanobay.empiric.api.model.ModelPieces;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.PartTypes;
import xyz.volcanobay.empiric.api.part.Piece;
import xyz.volcanobay.empiric.api.part.client.PartRenderers;
import xyz.volcanobay.empiric.api.part.client.PieceRenderer;
import xyz.volcanobay.empiric.api.thing.Thing;

import java.util.UUID;

/**
 * Draws the Preview's part, block or entity in blocks, in the pose its contributors give.
 */
public final class PreviewModelRenderer {

    private Thing previewThing;

    public void draw(PreviewSceneBuilder scene, PoseStack pose, MultiBufferSource buffers) {
        int light = LightTexture.FULL_BRIGHT;
        PartType type = scene.type();
        if (scene.entity() != null) {
            Minecraft.getInstance().getEntityRenderDispatcher().render(scene.entity(), 0.5, 0, 0.5, 0, 0, pose, buffers, light);
            return;
        }
        PreviewPose shown = scene.pose();
        ModelLook look = shown == null ? ModelLook.NONE : shown.look();
        if (scene.block() != null && type.model() == null) {
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(scene.block(), pose, buffers, light, OverlayTexture.NO_OVERLAY);
            ModelPieces.render(type.pieces(), pose, light, OverlayTexture.NO_OVERLAY, EmpiricModel.NO_TINT, look);
            return;
        }
        PieceRenderer renderer = PartRenderers.of(type);
        if (renderer != PartRenderers.MODEL) {
            renderer.render(Piece.viewOf(previewThing(type)), pose, light, OverlayTexture.NO_OVERLAY, true);
            ModelPieces.render(type.pieces(), pose, light, OverlayTexture.NO_OVERLAY, EmpiricModel.NO_TINT, look);
            return;
        }
        PartRenderers.draw(previewThing(type), pose, buffers, light, OverlayTexture.NO_OVERLAY, look);
    }

    // A thing of the edited type in its default state, for renderers that draw from a thing, such as a mod drawing the
    // part's item. The stack comes from the registered type with the same id, since the edited type isn't registered
    private Thing previewThing(PartType type) {
        if (previewThing == null || previewThing.type() != type) {
            PartType registered = PartTypes.get(type.id());
            ItemStack stack = registered == null ? ItemStack.EMPTY : registered.newStack();
            previewThing = new Thing(new UUID(0, 0), type, stack);
        }
        return previewThing;
    }
}
