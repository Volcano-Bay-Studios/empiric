package xyz.volcanobay.empiric.client.studio.preview;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.studio.preview.PreviewEdit;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;

import java.util.List;

/**
 * Draws the Preview's grid, item outlines and the selected item's handles, in the part's pixels.
 */
public final class PreviewOverlay {

    public static final int SELECTED_COLOR = 0xFF3D8BFF;
    private static final int DRAGGED_COLOR = 0xFFFFFF55;
    private static final int PIVOT_COLOR = 0xFFFFFFFF;
    private static final float HOVER_SHADE = 0.45f;
    private static final float OUTLINE_WIDTH = 0.7f;
    private static final float SHAFT_WIDTH = 0.55f;
    private static final float CONE_LENGTH = 1.9f;
    private static final float CONE_RADIUS = 0.85f;
    private static final float AIM_LENGTH = 5;

    private PreviewOverlay() {
    }

    /**
     * Draws the grid and the outlines of the items that are not selected. This goes before the Empiric models are drawn.
     */
    public static void drawScene(PoseStack pose, MultiBufferSource buffers, PreviewSceneBuilder scene) {
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        grid(pose, lines, scene);
        PreviewItem active = scene.selectedItem();
        for (PreviewItem item : scene.items()) {
            if (item == active) {
                continue;
            }
            pose.pushPose();
            pose.mulPose(item.frame());
            box(pose, lines, item.box(), item.color());
            pose.popPose();
        }
    }

    /**
     * Draws the selected outline, the aim arrows and the handles over everything. This goes after the Empiric models are
     * drawn.
     */
    public static void drawHandles(PoseStack pose, MultiBufferSource buffers, PreviewSceneBuilder scene, PreviewGestures gestures) {
        PreviewItem active = scene.selectedItem();
        Vector3f eye = PreviewGizmo.eye(scene.camera());
        GizmoDraw draw = new GizmoDraw(buffers.getBuffer(GizmoRenderType.get()), pose.last().pose(), eye);
        if (active != null) {
            outline(draw, eye, active);
        }
        for (PreviewItem item : scene.items()) {
            if (item.edit().aims()) {
                aim(draw, eye, item, item == active ? SELECTED_COLOR : item.color());
            }
        }
        if (active != null && scene.document().writable() && active.edit().supports(gestures.tool())) {
            handles(draw, eye, scene, gestures, active);
        }
    }

    private static void grid(PoseStack pose, VertexConsumer lines, PreviewSceneBuilder scene) {
        int extent = Math.max(16, Math.max(scene.type().width(), scene.type().depth()));
        for (int i = 0; i <= extent; i++) {
            int color = i % 16 == 0 ? 0x50FFFFFF : 0x18FFFFFF;
            line(pose, lines, new Vector3f(i, 0, 0), new Vector3f(i, 0, extent), color);
            line(pose, lines, new Vector3f(0, 0, i), new Vector3f(extent, 0, i), color);
        }
    }

    private static void outline(GizmoDraw draw, Vector3f eye, PreviewItem item) {
        AABB box = item.box();
        Vector3f[] corners = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            Vector3f corner = new Vector3f((float) ((i & 1) == 0 ? box.minX : box.maxX), (float) ((i & 2) == 0 ? box.minY : box.maxY), (float) ((i & 4) == 0 ? box.minZ : box.maxZ));
            corners[i] = item.frame().transformPosition(corner);
        }
        float width = OUTLINE_WIDTH * PreviewGizmo.scale(eye, item.frame().transformPosition(new Vector3f((float) box.getCenter().x, (float) box.getCenter().y, (float) box.getCenter().z)));
        for (int i = 0; i < 8; i++) {
            for (int bit = 1; bit < 8; bit <<= 1) {
                if ((i & bit) == 0) {
                    draw.line(corners[i], corners[i | bit], width, SELECTED_COLOR);
                }
            }
        }
    }

    private static void aim(GizmoDraw draw, Vector3f eye, PreviewItem item, int color) {
        Vector3f from = item.frame().transformPosition(new Vector3f());
        Vector3f direction = item.frame().transformDirection(new Vector3f(0, 0, 1)).normalize();
        float scale = PreviewGizmo.scale(eye, from);
        Vector3f tip = new Vector3f(direction).mul(AIM_LENGTH * scale).add(from);
        arrow(draw, from, tip, direction, scale, color);
    }

    private static void arrow(GizmoDraw draw, Vector3f from, Vector3f tip, Vector3f direction, float scale, int color) {
        Vector3f base = new Vector3f(direction).mul(-CONE_LENGTH * scale).add(tip);
        draw.line(from, base, SHAFT_WIDTH * scale, color);
        draw.cone(base, tip, CONE_RADIUS * scale, color);
    }

    private static void handles(GizmoDraw draw, Vector3f eye, PreviewSceneBuilder scene, PreviewGestures gestures, PreviewItem item) {
        PreviewGizmo.Handle dragged = gestures.handle();
        PreviewGizmo.Handle hovered = gestures.hovered();
        List<PreviewGizmo.Handle> handles = PreviewGizmo.handles(item, scene.document().effective(item.path()), gestures.tool());
        if (gestures.tool() == PreviewEdit.Tool.PIVOT && !handles.isEmpty()) {
            Vector3f centre = handles.get(0).from();
            float scale = PreviewGizmo.scale(eye, centre);
            draw.disc(centre, 1.25f * scale, 0xFF202020);
            draw.disc(centre, 0.9f * scale, PIVOT_COLOR);
        }
        for (PreviewGizmo.Handle each : handles) {
            int color = each.color();
            if (matches(dragged, each)) {
                color = DRAGGED_COLOR;
            } else if (dragged == null && matches(hovered, each)) {
                color = GizmoDraw.shade(color, HOVER_SHADE);
            }
            float scale = PreviewGizmo.scale(eye, each.from());
            switch (each.shape()) {
                case ARROW -> {
                    Vector3f tip = new Vector3f(each.axis()).mul(PreviewGizmo.ARROW * scale).add(each.from());
                    arrow(draw, each.from(), tip, each.axis(), scale, color);
                }
                case FACE -> {
                    Vector3f reach = new Vector3f(each.axis()).mul(2.5f * scale);
                    draw.line(new Vector3f(each.from()).sub(reach), new Vector3f(each.from()).add(reach), 0.2f * scale, color);
                    draw.cube(each.from(), PreviewGizmo.CUBE * scale, color);
                }
                case RING -> {
                    List<Vector3f> points = PreviewGizmo.ring(each, 64, scale);
                    for (int i = 0; i + 1 < points.size(); i++) {
                        draw.line(points.get(i), points.get(i + 1), 0.5f * scale, color);
                    }
                }
            }
        }
    }

    private static boolean matches(PreviewGizmo.Handle chosen, PreviewGizmo.Handle each) {
        return chosen != null && chosen.shape() == each.shape() && chosen.index() == each.index();
    }

    private static void box(PoseStack pose, VertexConsumer lines, AABB box, int color) {
        // Corner i has the box's max x when bit 0 is set, max y for bit 1 and max z for bit 2
        Vector3f[] corners = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            corners[i] = new Vector3f((float) ((i & 1) == 0 ? box.minX : box.maxX), (float) ((i & 2) == 0 ? box.minY : box.maxY), (float) ((i & 4) == 0 ? box.minZ : box.maxZ));
        }
        for (int i = 0; i < 8; i++) {
            for (int bit = 1; bit < 8; bit <<= 1) {
                if ((i & bit) == 0) {
                    line(pose, lines, corners[i], corners[i | bit], color);
                }
            }
        }
    }

    private static void line(PoseStack pose, VertexConsumer lines, Vector3f from, Vector3f to, int color) {
        Vector3f normal = new Vector3f(to).sub(from);
        if (normal.lengthSquared() < 1.0E-8) {
            return;
        }
        normal.normalize();
        PoseStack.Pose last = pose.last();
        lines.addVertex(last, from.x, from.y, from.z).setColor(color).setNormal(last, normal.x, normal.y, normal.z);
        lines.addVertex(last, to.x, to.y, to.z).setColor(color).setNormal(last, normal.x, normal.y, normal.z);
    }
}
