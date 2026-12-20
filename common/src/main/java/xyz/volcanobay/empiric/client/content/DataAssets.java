package xyz.volcanobay.empiric.client.content;

import xyz.volcanobay.empiric.mixin.client.content.ItemBlockRenderTypesAccessor;
import net.minecraft.client.renderer.RenderType;
import com.google.gson.JsonObject;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.content.DataPartItem;
import xyz.volcanobay.empiric.content.DataHosts;
import xyz.volcanobay.empiric.content.GeneratedPacks;
import xyz.volcanobay.empiric.api.content.DataSettings;
import xyz.volcanobay.empiric.api.content.DataSpawnItem;
import xyz.volcanobay.empiric.api.content.FacingFrames;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.api.block.BlockTypes;
import xyz.volcanobay.empiric.api.block.client.BlockModelHooks;
import xyz.volcanobay.empiric.mixin.client.content.EntityRenderersAccessor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Client assets made for registered data blocks, items and entities. These are a blockstate file and an item model for each, in
 * a pack below every mod's own, so a mod that ships its own files wins. A blockstate draws the prototype's
 * {@code model} (and {@code model_off} while unlit) turned to its facing, or else its {@code appearance} block's model.
 */
public final class DataAssets {

    private static final String PACK_ID = "empiric/data_assets";

    private DataAssets() {
    }

    private static Path folder() {
        return ContentSyncClient.folder().resolve("generated-assets");
    }

    /**
     * Writes the pack again and offers it to the client's pack repository, on every resource reload so blocks replayed
     * from a server are included.
     */
    public static void addPacks(Consumer<Pack> packs) {
        Path folder = folder();
        try {
            if (!write(folder)) {
                return;
            }
        } catch (IOException e) {
            Empiric.LOGGER.error("Couldn't write the data block assets", e);
            return;
        }
        Pack pack = GeneratedPacks.folderPack(PACK_ID, "Data block assets", PackSource.BUILT_IN, folder, PackType.CLIENT_RESOURCES, Pack.Position.BOTTOM, false);
        if (pack != null) {
            packs.accept(pack);
        }
    }

    /**
     * Gives every data entity type that has no renderer yet the data entity renderer.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void registerRenderers() {
        for (EntityType<?> type : DataHosts.entityTypes()) {
            EntityRenderersAccessor.empiric$providers().putIfAbsent(type, (EntityRendererProvider) DataEntityRenderer::new);
        }
    }

    /**
     * Puts the block in the chunk layer its host or type modules name, or back in the solid layer.
     */
    private static void assignRenderType(DataBlock block) {
        String name = block.settings().string(DataSettings.BLOCK, "render_type", null);
        for (BlockHooks hook : BlockTypes.hooks(block)) {
            if (name != null) {
                break;
            }
            if (hook instanceof BlockModelHooks model) {
                name = model.renderType(block);
            }
        }
        RenderType type = switch (name == null ? "solid" : name) {
            case "cutout" -> RenderType.cutout();
            case "cutout_mipped" -> RenderType.cutoutMipped();
            case "translucent" -> RenderType.translucent();
            default -> null;
        };
        if (type == null) {
            ItemBlockRenderTypesAccessor.empiric$typeByBlock().remove(block);
        } else {
            ItemBlockRenderTypesAccessor.empiric$typeByBlock().put(block, type);
        }
    }

    private static boolean write(Path folder) throws IOException {
        GeneratedPacks.deleteTree(folder);
        boolean any = false;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (block instanceof DataBlock data) {
                writeBlock(folder, data);
                assignRenderType(data);
                any = true;
            }
        }
        for (Item item : BuiltInRegistries.ITEM) {
            if (item instanceof DataSpawnItem) {
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
                JsonObject model = new JsonObject();
                model.addProperty("parent", "minecraft:item/generated");
                JsonObject textures = new JsonObject();
                textures.addProperty("layer0", "minecraft:item/egg");
                model.add("textures", textures);
                write(folder, id.getNamespace(), "models/item/" + id.getPath() + ".json", model);
                any = true;
            }
        }
        for (Item item : BuiltInRegistries.ITEM) {
            if (item instanceof DataPartItem part) {
                writePart(folder, BuiltInRegistries.ITEM.getKey(item), part.settings());
                any = true;
            }
        }
        if (any) {
            GeneratedPacks.writeMeta(folder, "Data block assets", PackType.CLIENT_RESOURCES);
        }
        return any;
    }

    private static void writePart(Path folder, ResourceLocation id, DataSettings settings) throws IOException {
        String model = settings.string(DataSettings.PART, "model", null);
        JsonObject json = new JsonObject();
        if (model != null && !model.endsWith(".obj")) {
            json.addProperty("parent", model);
        } else {
            ResourceLocation particles = ResourceLocation.parse(settings.string(DataSettings.PART, "particles", "minecraft:stone"));
            json.addProperty("parent", "minecraft:item/generated");
            JsonObject textures = new JsonObject();
            textures.addProperty("layer0", particles.getNamespace() + ":block/" + particles.getPath());
            json.add("textures", textures);
        }
        write(folder, id.getNamespace(), "models/item/" + id.getPath() + ".json", json);
    }

    private static void writeBlock(Path folder, DataBlock block) throws IOException {
        DataSettings settings = block.settings();
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
        String model = settings.string(DataSettings.BLOCK, DataSettings.MODEL, null);
        String modelOff = settings.string(DataSettings.BLOCK, DataSettings.MODEL_OFF, model);
        if (model == null) {
            ResourceLocation appearance = ResourceLocation.parse(settings.appearance());
            model = appearance.getNamespace() + ":block/" + appearance.getPath();
            modelOff = model;
        }
        JsonObject blockstate = null;
        String itemModel = model;
        for (BlockHooks hook : BlockTypes.hooks(block)) {
            if (!(hook instanceof BlockModelHooks modelHooks)) {
                continue;
            }
            if (blockstate == null) {
                blockstate = modelHooks.blockstate(block, model, modelOff);
            }
            String hookItemModel = modelHooks.itemModel(block, model);
            if (hookItemModel != null && itemModel.equals(model)) {
                itemModel = hookItemModel;
            }
        }
        if (blockstate == null) {
            blockstate = plainBlockstate(block, model, modelOff);
        }
        write(folder, id.getNamespace(), "blockstates/" + id.getPath() + ".json", blockstate);
        JsonObject item = new JsonObject();
        item.addProperty("parent", itemModel);
        write(folder, id.getNamespace(), "models/item/" + id.getPath() + ".json", item);
    }

    private static JsonObject plainBlockstate(DataBlock block, String model, String modelOff) {
        JsonObject variants = new JsonObject();
        Direction[] facings = block.faces() ? Direction.values() : new Direction[]{null};
        for (Direction facing : facings) {
            for (boolean lit : new boolean[]{false, true}) {
                String key = (facing == null ? "" : "facing=" + facing.getSerializedName() + ",") + "lit=" + lit;
                JsonObject variant = new JsonObject();
                variant.addProperty("model", lit ? model : modelOff);
                if (facing != null && facing != Direction.UP) {
                    variant.addProperty("x", FacingFrames.xDegrees(facing));
                    int y = FacingFrames.yDegrees(facing);
                    if (y != 0) {
                        variant.addProperty("y", y);
                    }
                }
                variants.add(key, variant);
            }
        }
        JsonObject blockstate = new JsonObject();
        blockstate.add("variants", variants);
        return blockstate;
    }

    private static void write(Path folder, String namespace, String path, JsonObject json) throws IOException {
        Path file = folder.resolve("assets").resolve(namespace).resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, json.toString());
    }
}
