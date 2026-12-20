package xyz.volcanobay.empiric.client.emissive;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.client.emissive.EmissiveTextures;

import java.util.List;

public final class EmissiveItemLayer {

    private EmissiveItemLayer() {
    }

    public static void render(BakedModel model, PoseStack poseStack, MultiBufferSource buffers) {
        if (!EmissiveTextures.drawsFallback() || !EmissiveItemRenderType.ready() || GlowTarget.missing()) {
            return;
        }
        RandomSource random = RandomSource.create();
        PoseStack.Pose pose = poseStack.last();
        VertexConsumer consumer = null;
        for (Direction direction : Direction.values()) {
            random.setSeed(42L);
            consumer = emit(model.getQuads(null, direction, random), pose, buffers, consumer);
        }
        random.setSeed(42L);
        emit(model.getQuads(null, null, random), pose, buffers, consumer);
    }

    @Nullable
    private static VertexConsumer emit(List<BakedQuad> quads, PoseStack.Pose pose, MultiBufferSource buffers, @Nullable VertexConsumer consumer) {
        for (BakedQuad quad : quads) {
            if (!EmissiveTextures.has(quad.getSprite())) {
                continue;
            }
            if (consumer == null) {
                consumer = buffers.getBuffer(EmissiveItemRenderType.get());
            }
            consumer.putBulkData(pose, quad, 1, 1, 1, 1, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        }
        return consumer;
    }
}
