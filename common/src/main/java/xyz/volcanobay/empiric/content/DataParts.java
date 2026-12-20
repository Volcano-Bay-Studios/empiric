package xyz.volcanobay.empiric.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.content.DataPartItem;
import xyz.volcanobay.empiric.api.content.DataSettings;
import xyz.volcanobay.empiric.api.content.ModelPiece;
import xyz.volcanobay.empiric.api.model.EmpiricModels;
import xyz.volcanobay.empiric.api.model.ModelPieces;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.PartTypes;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.data.JsonNodes;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the part types and items of prototypes that have a {@code part} host section. The server and a client replaying
 * its registry both build through here, so they get equal types.
 */
public final class DataParts {

    private DataParts() {
    }

    /**
     * Builds the part type a prototype describes. Type modules that can't be read are logged and left out.
     *
     * @throws IllegalArgumentException if the part has no part section or its {@code size} is not three numbers
     */
    public static PartType create(DataSettings settings) {
        ResourceLocation id = settings.id();
        JsonObject part = settings.section(DataSettings.PART);
        if (part == null) {
            throw new IllegalArgumentException("the part of " + id + " needs a part section");
        }
        int width = DataSettings.DEFAULT_PART_SIZE;
        int height = DataSettings.DEFAULT_PART_SIZE;
        int depth = DataSettings.DEFAULT_PART_SIZE;
        if (part.has(DataSettings.SIZE)) {
            if (!part.get(DataSettings.SIZE).isJsonArray() || part.getAsJsonArray(DataSettings.SIZE).size() != 3) {
                throw new IllegalArgumentException("the part of " + id + " needs a size of [width, height, depth] in pixels");
            }
            JsonArray size = part.getAsJsonArray(DataSettings.SIZE);
            width = size.get(0).getAsInt();
            height = size.get(1).getAsInt();
            depth = size.get(2).getAsInt();
        }
        PartType.Builder builder = PartType.builder(id, width, height, depth)
                .item(() -> BuiltInRegistries.ITEM.get(id));
        String particles = settings.string(DataSettings.PART, "particles", null);
        if (particles != null) {
            ResourceLocation block = ResourceLocation.parse(particles);
            builder.particles(() -> BuiltInRegistries.BLOCK.getOptional(block).orElse(Blocks.STONE).defaultBlockState());
        }
        String model = settings.string(DataSettings.PART, "model", null);
        if (model != null) {
            builder.model(EmpiricModels.register(ResourceLocation.parse(model)));
        }
        builder.pieces(pieces(settings));
        builder.fills(settings.fill());
        return build(builder, settings);
    }

    /**
     * Builds the 16 by 16 by 16 part type of a data block that is a block thing, with the prototype's type modules, and
     * registers it so things of it can load.
     */
    public static PartType createBlockType(DataSettings settings) {
        ResourceLocation id = settings.id();
        PartType type = build(PartType.builder(id, 16, 16, 16).item(() -> BuiltInRegistries.ITEM.get(id)).pieces(pieces(settings)), settings);
        return PartTypes.replace(type);
    }

    private static List<ModelPiece> pieces(DataSettings settings) {
        return settings.host().has("models") ? ModelPieces.read(JsonNodes.toNode(settings.host().get("models")), settings.id().toString()) : List.of();
    }

    // Type modules that can't be read are logged and left out
    private static PartType build(PartType.Builder builder, DataSettings settings) {
        List<String> problems = new ArrayList<>();
        PartType type = builder.types(JsonNodes.toNode(settings.modules()), problems).build();
        type.types();
        for (String problem : problems) {
            Empiric.LOGGER.warn("Part {}: {}", settings.id(), problem);
        }
        return type;
    }

    /**
     * Builds and registers the part type, and makes the item that places it.
     */
    public static DataPartItem createItem(DataSettings settings) {
        PartType type = create(settings);
        PartTypes.replace(type);
        return new DataPartItem(settings, () -> {
            PartType current = PartTypes.get(settings.id());
            return current == null ? type : current;
        });
    }
}
