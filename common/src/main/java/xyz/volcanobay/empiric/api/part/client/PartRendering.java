package xyz.volcanobay.empiric.api.part.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.model.EmpiricModel;
import xyz.volcanobay.empiric.api.model.ModelPieces;
import xyz.volcanobay.empiric.api.model.ModelLook;
import xyz.volcanobay.empiric.api.model.ModelPose;
import xyz.volcanobay.empiric.api.model.RenderOrder;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.Piece;
import xyz.volcanobay.empiric.api.part.module.Shapes;

import java.util.List;

public final class PartRendering {

    /**
     * Blocks every piece is drawn above its spot, off the surface it stands on.
     */
    public static final float LIFT = 0.002f;
    /**
     * Pixels each piece is drawn short of its box on its sides and top, so touching pieces never share a plane.
     */
    public static final float INSET = 0.03f;
    /**
     * {@link RenderOrder} layers of a translucent part's back and front faces; what's inside it goes between.
     */
    public static final int LAYER_BACK = 0;
    public static final int LAYER_FRONT = 3;

    private static BlockPos current;
    private static int ghost = 0xFFFFFFFF;

    private PartRendering() {
    }

    /**
     * @return The block whose pieces are being drawn, in whose pixels a {@link PieceRenderer} gets its piece; null outside a placed block's draw
     */
    public static @Nullable BlockPos currentBlock() {
        return current;
    }

    public static void setCurrentBlock(@Nullable BlockPos pos) {
        current = pos;
    }

    /**
     * @param pose At the piece's minimum corner in its own frame
     * @param tint ARGB
     */
    public static void renderModel(PartType type, PoseStack pose, int light, int overlay, int tint) {
        renderModel(type, pose, light, overlay, tint, ModelLook.NONE);
    }

    /**
     * Draws the part's model and its stitched {@code host.models} pieces, with their groups moved by the pose and no
     * model swaps or hidden groups.
     *
     * @deprecated Use {@link #renderModel(PartType, PoseStack, int, int, int, ModelLook)}
     */
    @Deprecated
    public static void renderModel(PartType type, PoseStack pose, int light, int overlay, int tint, ModelPose modelPose) {
        renderModel(type, pose, light, overlay, tint, ModelLook.of(modelPose));
    }

    /**
     * Draws the part's model and its stitched {@code host.models} pieces, with their groups moved and some left out by the look.
     *
     * @param look see {@link ModelPieces#render} for how pieces are addressed. The part's own model is addressed by plain group paths.
     *             If the look has a model, it is drawn in place of the part's own
     */
    public static void renderModel(PartType type, PoseStack pose, int light, int overlay, int tint, ModelLook look) {
        renderBase(type, pose, light, overlay, tint, look);
        if (!type.pieces().isEmpty()) {
            ModelPieces.render(type.pieces(), pose, light, overlay, tinted(tint), look);
        }
    }

    private static void renderBase(PartType type, PoseStack pose, int light, int overlay, int tint, ModelLook look) {
        EmpiricModel model = look.model() != null ? look.model() : type.model();
        if (model == null) {
            if (type.pieces().isEmpty()) {
                renderBoxes(type, pose, light, overlay);
            }
            return;
        }
        tint = tinted(tint);
        pose.pushPose();
        if (PartModules.OPAQUE.get(type) != null) {
            toModel(pose, type, model);
            model.render(pose, light, overlay, tint, look);
        } else {
            Vector3f centre = centre(type, pose);
            toModel(pose, type, model);
            model.render(pose, light, overlay, tint, new RenderOrder(centre, LAYER_BACK, RenderOrder.Cull.BACK_FACES_ONLY), look);
            model.render(pose, light, overlay, tint, new RenderOrder(centre, LAYER_FRONT, RenderOrder.Cull.FRONT_FACES_ONLY), look);
        }
        pose.popPose();
    }

    /**
     * Draws a part that has no model as its shapes, or its whole box, each one textured like its particle block, so a
     * part defined in data shows up before it gets a model.
     *
     * @param pose At the piece's minimum corner in its own frame
     */
    public static void renderBoxes(PartType type, PoseStack pose, int light, int overlay) {
        Shapes shapes = PartModules.SHAPES.get(type);
        List<AABB> boxes = shapes == null || shapes.boxes().isEmpty() ? List.of(new AABB(0, 0, 0, type.width(), type.height(), type.depth())) : shapes.boxes();
        Minecraft minecraft = Minecraft.getInstance();
        MultiBufferSource buffers = minecraft.renderBuffers().bufferSource();
        BlockState state = type.particles();
        for (AABB box : boxes) {
            pose.pushPose();
            pose.translate(box.minX / 16 + INSET / 16, box.minY / 16, box.minZ / 16 + INSET / 16);
            pose.scale((float) (box.getXsize() - 2 * INSET) / 16, (float) (box.getYsize() - INSET) / 16, (float) (box.getZsize() - 2 * INSET) / 16);
            minecraft.getBlockRenderer().renderSingleBlock(state, pose, buffers, light, overlay);
            pose.popPose();
        }
    }

    /**
     * Sets the ARGB every colour a {@link PieceRenderer} draws is multiplied by while a ghost is drawn; white for normal drawing.
     */
    public static void setGhost(int argb) {
        ghost = argb;
    }

    /**
     * @return The colour with the current ghost tint applied, for renderers that draw more than the model
     */
    public static int tinted(int argb) {
        if (ghost == 0xFFFFFFFF) {
            return argb;
        }
        int alpha = (argb >>> 24) * (ghost >>> 24) / 255;
        int red = ((argb >> 16) & 0xFF) * ((ghost >> 16) & 0xFF) / 255;
        int green = ((argb >> 8) & 0xFF) * ((ghost >> 8) & 0xFF) / 255;
        int blue = (argb & 0xFF) * (ghost & 0xFF) / 255;
        return alpha << 24 | red << 16 | green << 8 | blue;
    }

    public static void shrink(PoseStack pose, PartType type) {
        float width = type.width();
        float height = type.height();
        float depth = type.depth();
        pose.translate(INSET / 16, 0, INSET / 16);
        pose.scale((width - 2 * INSET) / width, (height - INSET) / height, (depth - 2 * INSET) / depth);
    }

    /**
     * Moves from the piece's corner to its model's origin; OBJ models are exported centred on their footprint.
     */
    public static void toModel(PoseStack pose, PartType type) {
        toModel(pose, type, type.model());
    }

    /**
     * Like {@link #toModel(PoseStack, PartType)} for a model that isn't the part's own, such as one a model state gives.
     */
    public static void toModel(PoseStack pose, PartType type, @Nullable EmpiricModel model) {
        if (model != null && model.isObj()) {
            pose.translate(type.width() / 32f, 0, type.depth() / 32f);
        }
    }

    /**
     * @return The middle of a piece, camera relative, with the pose at its minimum corner
     */
    public static Vector3f centre(PartType type, PoseStack pose) {
        return pose.last().pose().transformPosition(type.width() / 32f, type.height() / 32f, type.depth() / 32f, new Vector3f());
    }

    /**
     * Moves from the block's corner to the piece's own frame.
     */
    public static void toPiece(PoseStack pose, Piece piece) {
        Matrix4f matrix = piece.toBlockMatrix();
        pose.translate(matrix.m30() / 16f, matrix.m31() / 16f, matrix.m32() / 16f);
        pose.mulPose(matrix.getNormalizedRotation(new Quaternionf()));
    }
}
