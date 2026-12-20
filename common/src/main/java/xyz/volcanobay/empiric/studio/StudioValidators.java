package xyz.volcanobay.empiric.studio;

import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.RegistryOps;
import net.minecraft.tags.TagFile;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.storage.loot.LootDataType;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.data.JsonNodes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Checks vanilla files with the codec the game reads them with, so their errors show while editing instead of in the
 * log after a reload.
 */
public final class StudioValidators {

    private static Map<String, Codec<?>> codecs;

    private StudioValidators() {
    }

    private static synchronized Map<String, Codec<?>> codecs() {
        if (codecs == null) {
            Map<String, Codec<?>> map = new HashMap<>();
            map.put(Registries.elementsDirPath(Registries.RECIPE), Recipe.CODEC);
            map.put(Registries.elementsDirPath(Registries.ADVANCEMENT), Advancement.CODEC);
            map.put(Registries.elementsDirPath(LootDataType.TABLE.registryKey()), LootDataType.TABLE.codec());
            map.put(Registries.elementsDirPath(LootDataType.PREDICATE.registryKey()), LootDataType.PREDICATE.codec());
            map.put(Registries.elementsDirPath(LootDataType.MODIFIER.registryKey()), LootDataType.MODIFIER.codec());
            List<RegistryDataLoader.RegistryData<?>> dynamic = new ArrayList<>(RegistryDataLoader.WORLDGEN_REGISTRIES);
            dynamic.addAll(RegistryDataLoader.DIMENSION_REGISTRIES);
            for (RegistryDataLoader.RegistryData<?> data : dynamic) {
                map.put(Registries.elementsDirPath(data.key()), data.elementCodec());
            }
            codecs = map;
        }
        return codecs;
    }

    /**
     * Whether files in the category have a codec to check them.
     */
    public static boolean has(String category) {
        return category.startsWith("tags/") || codecs().containsKey(category);
    }

    /**
     * What's wrong with the file, empty when it reads.
     */
    public static List<String> check(HolderLookup.Provider registries, String category, DataNode content) {
        Codec<?> codec = category.startsWith("tags/") ? TagFile.CODEC : codecs().get(category);
        if (codec == null) {
            return List.of();
        }
        JsonElement json = JsonNodes.toJson(content);
        DataResult<?> result;
        try {
            result = codec.parse(RegistryOps.create(JsonOps.INSTANCE, registries), json);
        } catch (RuntimeException e) {
            return List.of(e.getMessage() == null ? e.toString() : e.getMessage());
        }
        return result.error().map(error -> List.of(error.message())).orElse(List.of());
    }
}
