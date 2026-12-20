package xyz.volcanobay.empiric.api.block.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.content.DataBlock;

/**
 * Implemented by a block type module to write the blockstate file of the data blocks that have the type module. The
 * first type module of a block that returns a blockstate wins, so a type module that adds state properties can draw
 * them with variants or multipart just like vanilla's own blockstate files. Model ids come from the type module and
 * fall back to the prototype's {@code model} with a suffix, such as {@code _top}.
 */
public interface BlockModelHooks {

    /**
     * The whole blockstate JSON of the block, or null to leave it to the next type module.
     *
     * @param model the prototype's block model, or the model of its appearance block
     * @param modelOff the model to draw while the block is unlit
     */
    @Nullable
    JsonObject blockstate(DataBlock block, String model, String modelOff);

    /**
     * The chunk layer the block draws in, one of {@code solid}, {@code cutout}, {@code cutout_mipped} or {@code
     * translucent}, or null to leave it to the next type module. The host's {@code block.render_type} comes first.
     */
    @Nullable
    default String renderType(DataBlock block) {
        return null;
    }

    /**
     * The model the block's item is drawn with, or null to use the block model.
     */
    @Nullable
    default String itemModel(DataBlock block, String model) {
        return null;
    }

    /**
     * The configured model id, or the base model with the suffix when it is not configured.
     */
    static String id(@Nullable String configured, String model, String suffix) {
        return configured == null || configured.isEmpty() ? model + suffix : configured;
    }

    static JsonObject variant(String model, int x, int y, boolean uvlock) {
        JsonObject variant = new JsonObject();
        variant.addProperty("model", model);
        if (x != 0) {
            variant.addProperty("x", x);
        }
        if (y != 0) {
            variant.addProperty("y", y);
        }
        if (uvlock) {
            variant.addProperty("uvlock", true);
        }
        return variant;
    }

    static JsonObject variants(JsonObject variants) {
        JsonObject blockstate = new JsonObject();
        blockstate.add("variants", variants);
        return blockstate;
    }

    static JsonObject multipart(JsonArray parts) {
        JsonObject blockstate = new JsonObject();
        blockstate.add("multipart", parts);
        return blockstate;
    }

    /**
     * One multipart entry, drawn always when {@code when} is null.
     */
    static JsonObject part(@Nullable JsonObject when, JsonObject apply) {
        JsonObject part = new JsonObject();
        if (when != null) {
            part.add("when", when);
        }
        part.add("apply", apply);
        return part;
    }

    static JsonObject when(String property, String value) {
        JsonObject when = new JsonObject();
        when.addProperty(property, value);
        return when;
    }
}
