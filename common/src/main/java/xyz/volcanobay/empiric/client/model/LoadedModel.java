package xyz.volcanobay.empiric.client.model;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix3fc;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import xyz.volcanobay.empiric.api.model.ModelGroup;
import xyz.volcanobay.empiric.api.model.ModelLook;
import xyz.volcanobay.empiric.model.GroupChain;
import xyz.volcanobay.empiric.model.ModelGroups;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class LoadedModel implements AutoCloseable {

    static final LoadedModel EMPTY = new LoadedModel(Map.of(), new ModelMesh[0], new Node[0], List.of());
    private static final ModelMesh[] NONE = new ModelMesh[0];

    record Node(ModelGroup group, int parent, ModelMesh[] own) {
    }

    @FunctionalInterface
    interface PosedVisitor {
        void visit(String path, ModelMesh[] meshes, Matrix4f pose, Matrix3f normal);
    }

    private final Map<String, ModelMesh[]> parts;
    private final ModelMesh[] all;
    private final Node[] nodes;
    private final List<ModelGroup> groups;
    private final List<ModelGroup> nodeGroups = new ArrayList<>();
    private final int[] parents;
    private final boolean restRotated;

    LoadedModel(Map<String, ModelMesh[]> parts, ModelMesh[] all, Node[] nodes, List<ModelGroup> groups) {
        this.parts = parts;
        this.all = all;
        this.nodes = nodes;
        this.groups = groups;
        this.parents = new int[nodes.length];
        boolean rotated = false;
        for (int i = 0; i < nodes.length; i++) {
            nodeGroups.add(nodes[i].group());
            parents[i] = nodes[i].parent();
            rotated |= !nodes[i].group().rotation().equals(0, 0, 0);
        }
        this.restRotated = rotated;
    }

    boolean hasRestRotation() {
        return restRotated;
    }

    ModelMesh[] meshes(@Nullable String part) {
        if (part == null) {
            return all;
        }
        return parts.getOrDefault(part, NONE);
    }

    void forEachPosed(@Nullable String part, ModelLook look, Matrix4fc base, Matrix3fc baseNormal, PosedVisitor visitor) {
        Matrix4f[] accumulated = GroupChain.matrices(nodeGroups, parents, look.pose());
        Set<String> hidden = look.hidden();
        boolean[] skipped = new boolean[nodes.length];
        for (int i = 0; i < nodes.length; i++) {
            Node node = nodes[i];
            skipped[i] = !hidden.isEmpty() && (hidden.contains(node.group().path()) || parents[i] >= 0 && skipped[parents[i]]);
            if (skipped[i] || node.own().length == 0 || !inside(node.group().path(), part)) {
                continue;
            }
            Matrix4f matrix = new Matrix4f(base).mul(accumulated[i]);
            Matrix3f normal = new Matrix3f(baseNormal).mul(accumulated[i].normal(new Matrix3f()));
            visitor.visit(node.group().path(), node.own(), matrix, normal);
        }
    }

    private static boolean inside(String path, @Nullable String part) {
        return part == null || path.equals(part) || path.startsWith(part + ModelGroups.SEPARATOR);
    }

    Set<String> partNames() {
        return Set.copyOf(parts.keySet());
    }

    List<ModelGroup> groups() {
        return groups;
    }

    int meshCount() {
        return distinct().size();
    }

    int vertices() {
        int total = 0;
        for (ModelMesh mesh : distinct()) {
            total += mesh.vertices();
        }
        return total;
    }

    private Set<ModelMesh> distinct() {
        Set<ModelMesh> meshes = Collections.newSetFromMap(new IdentityHashMap<>());
        Collections.addAll(meshes, all);
        for (ModelMesh[] part : parts.values()) {
            Collections.addAll(meshes, part);
        }
        return meshes;
    }

    @Override
    public void close() {
        for (ModelMesh mesh : distinct()) {
            mesh.close();
        }
    }
}
