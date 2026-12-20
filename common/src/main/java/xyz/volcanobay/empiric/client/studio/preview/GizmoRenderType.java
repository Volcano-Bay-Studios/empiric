package xyz.volcanobay.empiric.client.studio.preview;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;

final class GizmoRenderType extends RenderType {

    private static final RenderType INSTANCE = new GizmoRenderType();

    private GizmoRenderType() {
        super("empiric_gizmo", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, SMALL_BUFFER_SIZE, false, false, GizmoRenderType::setup, GizmoRenderType::clear);
    }

    static RenderType get() {
        return INSTANCE;
    }

    private static void setup() {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        TRANSLUCENT_TRANSPARENCY.setupRenderState();
        NO_DEPTH_TEST.setupRenderState();
        NO_CULL.setupRenderState();
        COLOR_WRITE.setupRenderState();
    }

    private static void clear() {
        COLOR_WRITE.clearRenderState();
        NO_CULL.clearRenderState();
        NO_DEPTH_TEST.clearRenderState();
        TRANSLUCENT_TRANSPARENCY.clearRenderState();
    }
}
