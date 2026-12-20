package xyz.volcanobay.empiric.model;

import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.model.ModelGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A parsed model, split into named parts. Faces that belong to no named part are in {@link #DEFAULT_PART}.
 * The groups say how the parts nest and where they pivot. A part with no group is a top level one with a pivot at the origin.
 */
public record ParsedGeometry(Map<String, List<ModelFace>> parts, List<ModelGroup> groups) {

    public static final String DEFAULT_PART = "";

    /**
     * Makes a flat group of each named part, with its pivot at the origin and the box around its faces.
     */
    public static ParsedGeometry flat(Map<String, List<ModelFace>> parts) {
        List<ModelGroup> groups = new ArrayList<>();
        for (Map.Entry<String, List<ModelFace>> entry : parts.entrySet()) {
            if (entry.getKey().equals(DEFAULT_PART)) {
                continue;
            }
            Vector3f min = new Vector3f(Float.MAX_VALUE);
            Vector3f max = new Vector3f(-Float.MAX_VALUE);
            for (ModelFace face : entry.getValue()) {
                for (ModelVertex vertex : face.vertices()) {
                    min.min(vertex.position());
                    max.max(vertex.position());
                }
            }
            AABB bounds = min.x > max.x ? new AABB(0, 0, 0, 0, 0, 0) : new AABB(min.x * 16, min.y * 16, min.z * 16, max.x * 16, max.y * 16, max.z * 16);
            groups.add(new ModelGroup(entry.getKey(), null, new Vector3f(), new Vector3f(), bounds));
        }
        return new ParsedGeometry(parts, groups);
    }

    public int faceCount() {
        int count = 0;
        for (List<ModelFace> faces : parts.values()) {
            count += faces.size();
        }
        return count;
    }
}
