package xyz.volcanobay.empiric.api.model;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The transforms of some groups of a model, by group path. A group that isn't in the pose stays where it rests.
 * A pose never changes, so {@link #with} and {@link #lerp} give new ones.
 * <p>
 * See {@link ModelLook} for a pose together with hidden groups and model swaps.
 */
public final class ModelPose {

    public static final ModelPose NONE = new ModelPose(Map.of());

    private final Map<String, GroupTransform> transforms;

    private ModelPose(Map<String, GroupTransform> transforms) {
        this.transforms = transforms;
    }

    public ModelPose with(String path, GroupTransform transform) {
        Map<String, GroupTransform> copy = new HashMap<>(transforms);
        copy.put(path, transform);
        return new ModelPose(Collections.unmodifiableMap(copy));
    }

    /**
     * @return The group's transform, or {@link GroupTransform#IDENTITY} if the pose doesn't have it
     */
    public GroupTransform get(String path) {
        return transforms.getOrDefault(path, GroupTransform.IDENTITY);
    }

    public boolean isEmpty() {
        return transforms.isEmpty();
    }

    public Set<String> paths() {
        return transforms.keySet();
    }

    /**
     * The transforms of the groups under {@code prefix}, keyed by what follows {@code prefix/}. A pose of a piece of a
     * stitched model is found this way.
     */
    public ModelPose under(String prefix) {
        if (transforms.isEmpty()) {
            return this;
        }
        String start = prefix + "/";
        Map<String, GroupTransform> found = new HashMap<>();
        for (Map.Entry<String, GroupTransform> entry : transforms.entrySet()) {
            if (entry.getKey().startsWith(start)) {
                found.put(entry.getKey().substring(start.length()), entry.getValue());
            }
        }
        return found.isEmpty() ? NONE : new ModelPose(Collections.unmodifiableMap(found));
    }

    /**
     * Blends over every group either pose has, where a group one pose lacks counts as unmoved.
     */
    public ModelPose lerp(ModelPose other, float t) {
        Set<String> paths = new HashSet<>(transforms.keySet());
        paths.addAll(other.transforms.keySet());
        Map<String, GroupTransform> blended = new HashMap<>();
        for (String path : paths) {
            blended.put(path, get(path).lerp(other.get(path), t));
        }
        return new ModelPose(Collections.unmodifiableMap(blended));
    }
}
