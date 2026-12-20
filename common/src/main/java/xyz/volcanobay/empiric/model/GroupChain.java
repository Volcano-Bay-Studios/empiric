package xyz.volcanobay.empiric.model;

import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.model.GroupTransform;
import xyz.volcanobay.empiric.api.model.ModelGroup;
import xyz.volcanobay.empiric.api.model.ModelPose;

import java.util.List;

public final class GroupChain {

    private GroupChain() {
    }

    public static Matrix4f[] matrices(List<ModelGroup> groups, int[] parents, ModelPose pose) {
        Matrix4f[] matrices = new Matrix4f[groups.size()];
        for (int i = 0; i < matrices.length; i++) {
            ModelGroup group = groups.get(i);
            Matrix4f local = new Matrix4f();
            GroupTransform transform = pose.get(group.path());
            if (!transform.isIdentity()) {
                local.mul(transform.matrix(group.pivot()));
            }
            if (!group.rotation().equals(0, 0, 0)) {
                local.mul(GroupTransform.rotation(group.rotation().x(), group.rotation().y(), group.rotation().z()).matrix(group.pivot()));
            }
            matrices[i] = parents[i] < 0 ? local : new Matrix4f(matrices[parents[i]]).mul(local);
        }
        return matrices;
    }
}
