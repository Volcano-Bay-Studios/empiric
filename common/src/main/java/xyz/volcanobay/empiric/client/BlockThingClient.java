package xyz.volcanobay.empiric.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.model.EmpiricModel;
import xyz.volcanobay.empiric.api.model.ModelPieces;
import xyz.volcanobay.empiric.api.model.ModelStates;
import xyz.volcanobay.empiric.api.part.client.PartRenderer;
import xyz.volcanobay.empiric.api.thing.BlockThingRoot;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.client.model.ModelClock;

public final class BlockThingClient {

    private static final double RENDER_DISTANCE = 64;

    private BlockThingClient() {
    }

    public static void render(PoseStack pose, Vec3 camera) {
        Level level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        for (BlockThingRoot root : BlockThingRoot.clientRoots()) {
            Thing top = root.thing();
            if (top == null || top.children().isEmpty() && top.type().pieces().isEmpty() || root.level() != level) {
                continue;
            }
            BlockPos pos = root.pos();
            if (camera.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > RENDER_DISTANCE * RENDER_DISTANCE) {
                continue;
            }
            pose.pushPose();
            pose.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
            Matrix4f frame = root.toBlockMatrix(top);
            pose.mulPose(frame.setTranslation(frame.m30() / 16f, frame.m31() / 16f, frame.m32() / 16f));
            int light = LevelRenderer.getLightColor(level, pos.above());
            if (!top.type().pieces().isEmpty()) {
                ModelPieces.render(top.type().pieces(), pose, light, OverlayTexture.NO_OVERLAY, EmpiricModel.NO_TINT, ModelStates.look(top, ModelClock.partialTick()));
            }
            PartRenderer.renderChildren(top, pose, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }
}
