package xyz.volcanobay.empiric.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.model.ModelGroup;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ModelGroups {

    public static final String SEPARATOR = "/";

    public record Layout(String[] names, List<ModelGroup> groups) {
    }

    private static final class Builder {
        private final String path;
        private final String parent;
        private final Vector3f pivot;
        private final Vector3f rotation;
        private final Vector3f min = new Vector3f(Float.MAX_VALUE);
        private final Vector3f max = new Vector3f(-Float.MAX_VALUE);

        private Builder(String path, String parent, Vector3f pivot, Vector3f rotation) {
            this.path = path;
            this.parent = parent;
            this.pivot = pivot;
            this.rotation = rotation;
        }

        private ModelGroup build() {
            AABB bounds = min.x > max.x ? new AABB(0, 0, 0, 0, 0, 0) : new AABB(min.x, min.y, min.z, max.x, max.y, max.z);
            return new ModelGroup(path, parent, pivot, rotation, bounds);
        }
    }

    private ModelGroups() {
    }

    public static Layout parse(JsonObject json, int count) {
        JsonArray elements = GsonHelper.getAsJsonArray(json, "elements", new JsonArray());
        String[] names = new String[count];
        for (int i = 0; i < count; i++) {
            names[i] = i < elements.size() && elements.get(i).isJsonObject()
                    ? GsonHelper.getAsString(elements.get(i).getAsJsonObject(), "name", ParsedGeometry.DEFAULT_PART)
                    : ParsedGeometry.DEFAULT_PART;
        }
        Map<String, Builder> builders = new LinkedHashMap<>();
        for (JsonElement group : GsonHelper.getAsJsonArray(json, "groups", new JsonArray())) {
            if (group.isJsonObject()) {
                walk(group.getAsJsonObject(), null, elements, names, builders);
            }
        }
        List<ModelGroup> groups = new ArrayList<>();
        for (Builder builder : builders.values()) {
            groups.add(builder.build());
        }
        return new Layout(names, groups);
    }

    private static void walk(JsonObject group, @Nullable String outer, JsonArray elements, String[] names, Map<String, Builder> builders) {
        String own = GsonHelper.getAsString(group, "name", "");
        String path = own.isEmpty() ? outer : outer == null ? own : outer + SEPARATOR + own;
        if (!own.isEmpty()) {
            if (builders.containsKey(path)) {
                String original = path;
                int copy = 2;
                while (builders.containsKey(path)) {
                    String renamed = own + "_" + copy++;
                    path = outer == null ? renamed : outer + SEPARATOR + renamed;
                }
                Empiric.LOGGER.warn("A model has two groups named {}, so the second is named {}", original, path);
            }
            builders.put(path, new Builder(path, outer, vector(group, "origin"), vector(group, "rotation")));
        }
        for (JsonElement child : GsonHelper.getAsJsonArray(group, "children", new JsonArray())) {
            if (child.isJsonObject()) {
                walk(child.getAsJsonObject(), path, elements, names, builders);
            } else if (child.isJsonPrimitive() && path != null) {
                int index = child.getAsInt();
                if (index >= 0 && index < names.length) {
                    names[index] = path;
                    grow(builders.get(path), index < elements.size() ? elements.get(index) : null);
                }
            }
        }
    }

    private static void grow(@Nullable Builder builder, @Nullable JsonElement element) {
        if (builder == null || element == null || !element.isJsonObject()) {
            return;
        }
        Vector3f from = vector(element.getAsJsonObject(), "from");
        Vector3f to = vector(element.getAsJsonObject(), "to");
        builder.min.min(from).min(to);
        builder.max.max(from).max(to);
    }

    private static Vector3f vector(JsonObject object, String key) {
        JsonArray array = GsonHelper.getAsJsonArray(object, key, new JsonArray());
        if (array.size() < 3) {
            return new Vector3f();
        }
        return new Vector3f(array.get(0).getAsFloat(), array.get(1).getAsFloat(), array.get(2).getAsFloat());
    }
}
