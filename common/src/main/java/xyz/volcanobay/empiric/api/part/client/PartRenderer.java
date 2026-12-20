package xyz.volcanobay.empiric.api.part.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.oct.OctBlockRenderer;
import xyz.volcanobay.empiric.api.oct.OctLevel;
import xyz.volcanobay.empiric.api.part.DrawOffset;
import xyz.volcanobay.empiric.api.part.PartOctEntity;
import xyz.volcanobay.empiric.api.part.Piece;
import xyz.volcanobay.empiric.api.part.Workspace;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.api.registry.OctRendererFor;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingSlots;

import java.util.List;

@OctRendererFor(PartOctEntity.class)
public class PartRenderer implements OctBlockRenderer<PartOctEntity> {

    @Override
    public void render(PartOctEntity entity, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        int offsetX = (entity.octant() & 1) != 0 ? 8 : 0;
        int offsetY = (entity.octant() & 2) != 0 ? 8 : 0;
        int offsetZ = (entity.octant() & 4) != 0 ? 8 : 0;
        PartRendering.setCurrentBlock(entity.pos());
        try {
            for (Piece piece : entity.pieces()) {
                PlacementPreview.drawn(entity.pos(), piece);
                pose.pushPose();
                pose.translate(-offsetX / 16f, -offsetY / 16f + PartRendering.LIFT, -offsetZ / 16f);
                if (!piece.type.hooks(DrawOffset.class).isEmpty() && entity.level() != null) {
                    Vec3 shift = Workspace.of(OctLevel.get(entity.level()), entity.pos()).drawOffset(piece);
                    pose.translate(shift.x / 16, shift.y / 16, shift.z / 16);
                }
                PartRendering.toPiece(pose, piece);
                PartRenderers.of(piece.type).render(piece, pose, light, overlay, true);
                renderChildren(piece.thing, pose, light, overlay);
                pose.popPose();
            }
        } finally {
            PartRendering.setCurrentBlock(null);
        }
    }

    /**
     * Draws the things in the slots of a thing, and theirs, with the pose at the thing's own minimum corner.
     */
    public static void renderChildren(Thing top, PoseStack pose, int light, int overlay) {
        List<Thing> children = top.children();
        if (children.isEmpty()) {
            return;
        }
        Matrix4f[] locals = new Matrix4f[children.size()];
        for (int i = 0; i < locals.length; i++) {
            Thing child = children.get(i);
            Matrix4f local = child.toParent();
            local.setTranslation(local.m30() / 16f, local.m31() / 16f, local.m32() / 16f);
            locals[i] = local;
            if (hidden(child)) {
                continue;
            }
            pose.pushPose();
            pose.mulPose(local);
            PartRenderers.of(child.type()).render(Piece.viewOf(child), pose, light, overlay, true);
            pose.popPose();
        }
        for (int i = locals.length - 1; i >= 0; i--) {
            Thing child = children.get(i);
            if (!child.children().isEmpty() && !hidden(child)) {
                pose.pushPose();
                pose.mulPose(locals[i]);
                renderChildren(child, pose, light, overlay);
                pose.popPose();
            }
        }
    }

    private static boolean hidden(Thing child) {
        SlotSpec spec = child.slotSpec();
        return spec != null && spec.hidden || ThingSlots.buried(child);
    }
}
