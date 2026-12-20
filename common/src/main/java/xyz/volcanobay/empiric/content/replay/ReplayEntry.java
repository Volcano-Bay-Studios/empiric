package xyz.volcanobay.empiric.content.replay;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

/**
 * One registry entry made at runtime, described well enough that a client can make the same entry.
 *
 * @param registry the registry it belongs to, like {@code minecraft:block}
 * @param id       the entry's id
 * @param kind     the {@link ReplayKind} that builds the value
 * @param data     the kind's settings
 */
public record ReplayEntry(ResourceLocation registry, ResourceLocation id, ResourceLocation kind, JsonObject data) {

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("registry", registry.toString());
        json.addProperty("id", id.toString());
        json.addProperty("kind", kind.toString());
        json.add("data", data);
        return json;
    }

    public static ReplayEntry fromJson(JsonObject json) {
        return new ReplayEntry(ResourceLocation.parse(json.get("registry").getAsString()), ResourceLocation.parse(json.get("id").getAsString()),
                ResourceLocation.parse(json.get("kind").getAsString()), json.has("data") ? json.getAsJsonObject("data") : new JsonObject());
    }
}
