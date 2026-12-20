package xyz.volcanobay.empiric.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.content.CreativeTabs;
import xyz.volcanobay.empiric.content.replay.RegistryReplay;
import xyz.volcanobay.empiric.content.replay.ReplayEntry;
import xyz.volcanobay.empiric.content.replay.ReplayKinds;
import xyz.volcanobay.empiric.platform.Platform;

import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/**
 * Registers the creative tabs that mod data defines. See {@link CreativeTabs}.
 */
public final class DataTabs {

    private DataTabs() {
    }

    public static void register() {
        for (Platform.ModSource mod : Platform.mods()) {
            if (!ModData.readable(mod)) {
                continue;
            }
            for (Map.Entry<String, JsonObject> entry : read(mod.data()).entrySet()) {
                JsonObject json = entry.getValue();
                if (!json.has("title")) {
                    continue;
                }
                ResourceLocation id = ResourceLocation.parse(entry.getKey());
                Platform.registrar(Registries.CREATIVE_MODE_TAB, id.getNamespace()).register(id.getPath(), () -> create(id, json));
                if (!mod.id().equals(Empiric.MODID)) {
                    JsonObject data = new JsonObject();
                    data.add("tab", json);
                    RegistryReplay.declare(new ReplayEntry(Registries.CREATIVE_MODE_TAB.location(), id, ReplayKinds.DATA_TAB, data));
                }
            }
        }
    }

    /**
     * An empty tab with the look a tab file describes. Its items come from {@link CreativeTabs}.
     */
    public static CreativeModeTab create(ResourceLocation id, JsonObject json) {
        String title = json.get("title").getAsString();
        String fallback = json.has("fallback") ? json.get("fallback").getAsString() : title;
        ResourceLocation icon = json.has("icon") ? ResourceLocation.tryParse(json.get("icon").getAsString()) : null;
        return CreativeModeTab.builder(CreativeModeTab.Row.TOP, 0)
                .title(Component.translatableWithFallback(title, fallback))
                .icon(() -> new ItemStack(icon == null ? Items.BARRIER : BuiltInRegistries.ITEM.getOptional(icon).orElse(Items.BARRIER)))
                .displayItems((parameters, output) -> {
                })
                .build();
    }

    private static Map<String, JsonObject> read(Path data) {
        Map<String, JsonObject> found = new TreeMap<>();
        for (Map.Entry<String, JsonElement> entry : ModData.readJson(data, CreativeTabs.TYPE.directory(), "creative tab").entrySet()) {
            if (entry.getValue().isJsonObject()) {
                found.put(entry.getKey(), entry.getValue().getAsJsonObject());
            } else {
                Empiric.LOGGER.warn("Couldn't read creative tab {}: not an object", entry.getKey());
            }
        }
        return found;
    }
}
