package xyz.volcanobay.empiric.client.studio.preview.builtin;

import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewContributor;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewPose;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewScene;
import xyz.volcanobay.empiric.api.content.ModelPiece;
import xyz.volcanobay.empiric.api.model.EmpiricModel;
import xyz.volcanobay.empiric.api.model.ModelGroup;
import xyz.volcanobay.empiric.api.model.ModelPose;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.studio.preview.PreviewEdits;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;
import xyz.volcanobay.empiric.model.GroupChain;

import java.util.List;
import java.util.function.Consumer;

/**
 * Outlines the host's model pieces in the shown pose, each followed by its groups while a model state is edited, and
 * then the groups of the part's own model.
 */
public final class ModelPiecesPreview implements PreviewContributor {

    private static final int PIECE_COLOR = 0xFF7CE38B;
    private static final int GROUP_COLOR = 0xFFE3D27C;

    private final ModelStatesPreview states;

    public ModelPiecesPreview(ModelStatesPreview states) {
        this.states = states;
    }

    // Pieces are drawn in blocks, so their frames go through blocks to get to pixels
    @Override
    public void collect(PreviewScene scene, Consumer<PreviewItem> out) {
        if (scene.mode() == PreviewScene.Mode.ENTITY) {
            return;
        }
        PartType type = scene.type();
        List<ModelPiece> pieces = type.pieces();
        PreviewPose shown = scene.pose();
        ModelPose pose = shown == null ? ModelPose.NONE : shown.pose();
        boolean editingState = states.groupPath(scene, "") != null;
        for (int i = 0; i < pieces.size(); i++) {
            ModelPiece piece = pieces.get(i);
            Matrix4f blocks = pose.get(piece.id).matrix(piece.pivot).mul(piece.transform().matrix(piece.pivot));
            Matrix4f frame = new Matrix4f().scale(16).mul(blocks).scale(1 / 16f);
            List<ModelGroup> groups;
            try {
                groups = piece.empiricModel().groups();
            } catch (RuntimeException e) {
                groups = List.of();
            }
            AABB bounds = null;
            for (ModelGroup group : groups) {
                bounds = bounds == null ? group.bounds() : bounds.minmax(group.bounds());
            }
            String name = piece.id.isEmpty() ? "piece " + (i + 1) : piece.id;
            out.accept(new PreviewItem(List.of("host", "models", Integer.toString(i)), "model " + name, frame,
                    bounds == null ? new AABB(0, 0, 0, 16, 16, 16) : bounds, PIECE_COLOR, PreviewEdits.PIECE, new Vector3f(piece.pivot)));
            if (!editingState || piece.id.isEmpty()) {
                continue;
            }
            collectGroups(scene, out, groups, blocks, pose.under(piece.id), piece.id + "/");
        }
        EmpiricModel base = type.model();
        if (editingState && base != null) {
            Matrix4f blocks = new Matrix4f();
            if (base.isObj()) {
                blocks.translate(type.width() / 32f, 0, type.depth() / 32f);
            }
            List<ModelGroup> groups;
            try {
                groups = base.groups();
            } catch (RuntimeException e) {
                groups = List.of();
            }
            collectGroups(scene, out, groups, blocks, pose, "");
        }
    }

    private void collectGroups(PreviewScene scene, Consumer<PreviewItem> out, List<ModelGroup> groups, Matrix4f blocks, ModelPose pose, String prefix) {
        int[] parents = new int[groups.size()];
        for (int g = 0; g < groups.size(); g++) {
            parents[g] = -1;
            for (int other = 0; other < g; other++) {
                if (groups.get(other).path().equals(groups.get(g).parent())) {
                    parents[g] = other;
                }
            }
        }
        Matrix4f[] chain = GroupChain.matrices(groups, parents, pose);
        for (int g = 0; g < groups.size(); g++) {
            ModelGroup group = groups.get(g);
            Matrix4f groupFrame = new Matrix4f().scale(16).mul(blocks).mul(chain[g]).scale(1 / 16f);
            List<String> path = states.groupPath(scene, prefix + group.path());
            out.accept(new PreviewItem(path, "group " + prefix + group.path(), groupFrame, group.bounds(), GROUP_COLOR, PreviewEdits.GROUP, new Vector3f(group.pivot())));
        }
    }
}
