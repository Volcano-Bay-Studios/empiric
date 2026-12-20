package xyz.volcanobay.empiric.api.ui;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4fc;

/**
 * A canvas that can draw a 3D scene into a rectangle, with its own camera, such as a model preview or an editor
 * viewport.
 */
public interface SceneCanvas {

    /**
     * Draws a scene into the rectangle. The draw gets a pose stack in camera space, so it applies the camera's view
     * itself, and anything vanilla, Empiric models included, drawn with it shows. The rectangle has its own depth, cleared
     * before and after, so the scene can't hide widgets drawn later.
     *
     * @param projection from camera space to the rectangle's clip space, usually a perspective with the rectangle's
     *                   aspect ratio
     */
    void scene(float x, float y, float width, float height, Matrix4fc projection, SceneDraw draw);

    @FunctionalInterface
    interface SceneDraw {

        void draw(PoseStack pose, MultiBufferSource buffers);
    }
}
