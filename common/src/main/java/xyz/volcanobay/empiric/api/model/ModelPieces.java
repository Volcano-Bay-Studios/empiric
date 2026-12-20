package xyz.volcanobay.empiric.api.model;

import com.mojang.blaze3d.vertex.PoseStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.content.ModelPiece;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.DataContext;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.data.Spec;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.data.tree.TreeDataBuffer;
import xyz.volcanobay.empiric.data.LegacyRotations;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads and draws the stitched models of a prototype's {@code host.models}.
 */
public final class ModelPieces {

    private ModelPieces() {
    }

    /**
     * Reads the list. A piece without a model is left out. Each model is registered, so read pieces while the mod
     * initialises, before the first resource load.
     *
     * @param hostModels the {@code models} array of a host, or null
     * @return The pieces in order, which is empty if there are none
     */
    public static List<ModelPiece> read(@Nullable DataNode hostModels) {
        return read(hostModels, "");
    }

    /**
     * Reads the list like {@link #read(DataNode)}. The old {@code rotation} array of a piece is still read for now and
     * logged once as deprecated, under the owner's name.
     *
     * @param owner the id of the prototype the models are from
     */
    public static List<ModelPiece> read(@Nullable DataNode hostModels, String owner) {
        hostModels = LegacyRotations.models(hostModels, owner);
        List<ModelPiece> pieces = new ArrayList<>();
        if (hostModels == null || !hostModels.isArray()) {
            return pieces;
        }
        DataContext context = EmpiricCore.specs().context(Encoding.KEYED).with(DataContext.PROBLEMS, new ArrayList<>());
        Spec<ModelPiece> spec = EmpiricCore.specs().spec(ModelPiece.class);
        for (DataNode node : hostModels.elements()) {
            if (!node.isObject() || node.getString("model", "").isEmpty()) {
                continue;
            }
            ModelPiece piece = spec.update(TreeDataBuffer.reader(node), new ModelPiece(), context);
            if (piece.id.isEmpty()) {
                piece.id = piece.model;
            }
            piece.empiricModel();
            pieces.add(piece);
        }
        return pieces;
    }

    /**
     * Queues every piece. The pose stack is at the corner of the part or block, one unit a block, as the pieces are in
     * its pixels.
     *
     * @param modelPose addresses a whole piece as {@code <pieceId>} and a group inside it as {@code <pieceId>/<groupPath>}
     */
    public static void render(List<ModelPiece> pieces, PoseStack pose, int light, int overlay, int tint, ModelPose modelPose) {
        render(pieces, pose, light, overlay, tint, ModelLook.of(modelPose));
    }

    /**
     * Queues every piece like {@link #render(List, PoseStack, int, int, int, ModelPose)}, without the pieces and groups
     * the look hides. A hidden piece is named by its id and a hidden group inside it by {@code <pieceId>/<groupPath>}.
     * The look's models are not used.
     */
    public static void render(List<ModelPiece> pieces, PoseStack pose, int light, int overlay, int tint, ModelLook look) {
        ModelPose modelPose = look.pose();
        for (ModelPiece piece : pieces) {
            if (look.hidden().contains(piece.id)) {
                continue;
            }
            pose.pushPose();
            GroupTransform posed = modelPose.get(piece.id);
            GroupTransform rest = piece.transform();
            if (!posed.isIdentity() || !rest.isIdentity()) {
                Matrix4f matrix = posed.matrix(piece.pivot).mul(rest.matrix(piece.pivot));
                pose.last().pose().mul(matrix);
                pose.last().normal().mul(matrix.normal(new Matrix3f()));
            }
            ModelLook inside = look.under(piece.id);
            EmpiricModel model = piece.empiricModel();
            if (piece.group.isEmpty()) {
                model.render(pose, light, overlay, tint, inside);
            } else {
                model.part(piece.group).render(pose, light, overlay, tint, inside);
            }
            pose.popPose();
        }
    }
}
