package xyz.volcanobay.empiric.api.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.content.DataHosts;
import xyz.volcanobay.empiric.core.entry.DataEntry;
import xyz.volcanobay.empiric.core.entry.DataEntryType;
import xyz.volcanobay.empiric.core.registry.Register;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Creative tabs from data. Files in {@code data/<namespace>/creative_tabs} are synced like other data entries:
 * <pre>{@code
 * {
 *   "title": "itemGroup.mymod.tools",
 *   "fallback": "My Tools",
 *   "icon": "minecraft:diamond",
 *   "tab": "minecraft:op_blocks",
 *   "items": ["mymod:a", "#mymod:some_item_tag"]
 * }
 * }</pre>
 * All fields are optional. A file with a {@code title} defines a new tab with the id of the file. Only files of mods
 * can define tabs for now, because registries are frozen when a datapack loads.
 * <p>
 * {@code items} are added in order to the tab named by {@code tab}, which is the tab of the file itself by default.
 * They can be item ids, item tags or content ids, and they can go into any tab, including vanilla ones. A prototype can
 * also add its own item to tabs with {@code host.item.tab}, a tab id or a list of them.
 * <p>
 * An item with an explicit tab is left out of Empiric's content tab, unless it is added to {@code empiric:content}.
 */
public final class CreativeTabs {

    @Register
    public static final DataEntryType<CreativeTabFile> TYPE = new DataEntryType<>("empiric:creative_tabs", CreativeTabFile.class, CreativeTabFile::new);

    private static final Set<String> WARNED = new HashSet<>();

    private static volatile Cache cache;
    private static volatile int version;

    private CreativeTabs() {
    }

    public static void bootstrap() {
        TYPE.onReload(CreativeTabs::drop);
        Prototypes.TYPE.onReload(CreativeTabs::drop);
    }

    /**
     * The stacks data adds to a tab, in order. The list is empty if there are none.
     */
    public static List<ItemStack> allocations(ResourceKey<CreativeModeTab> tab) {
        List<ItemStack> stacks = cache().stacks.get(tab.location());
        return stacks == null ? List.of() : stacks;
    }

    /**
     * Whether an item or content id is added to a tab by data.
     */
    public static boolean allocated(String itemOrContentId) {
        return cache().tabs.containsKey(itemOrContentId);
    }

    /**
     * A number that changes each time the allocations are recomputed.
     */
    public static int version() {
        return version;
    }

    private static synchronized void drop() {
        cache = null;
        version++;
    }

    private static Cache cache() {
        Cache current = cache;
        if (current != null) {
            return current;
        }
        synchronized (CreativeTabs.class) {
            if (cache == null) {
                cache = compute();
            }
            return cache;
        }
    }

    private static Cache compute() {
        Cache result = new Cache();
        for (DataEntry<CreativeTabFile> entry : TYPE.entries()) {
            CreativeTabFile file = entry.value();
            ResourceLocation id = ResourceLocation.tryParse(entry.id());
            if (id == null) {
                continue;
            }
            if (file.title != null && !BuiltInRegistries.CREATIVE_MODE_TAB.containsKey(id) && WARNED.add(entry.id())) {
                Empiric.LOGGER.warn("Creative tab {} can't be defined by a datapack yet, new tabs only come from mod data. Its items are still added", id);
            }
            ResourceLocation tab = file.tab == null ? id : ResourceLocation.tryParse(file.tab);
            if (tab == null) {
                continue;
            }
            for (String item : file.items) {
                if (!item.startsWith("#")) {
                    result.add(tab, item, stack(item));
                    continue;
                }
                ResourceLocation tag = ResourceLocation.tryParse(item.substring(1));
                if (tag == null) {
                    continue;
                }
                for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(TagKey.create(Registries.ITEM, tag))) {
                    result.add(tab, BuiltInRegistries.ITEM.getKey(holder.value()).toString(), new ItemStack(holder.value()));
                }
            }
        }
        for (DataSettings settings : DataHosts.all()) {
            JsonObject item = settings.section(DataSettings.ITEM);
            JsonElement tabs = item == null ? null : item.get("tab");
            if (tabs == null) {
                continue;
            }
            List<JsonElement> elements = tabs.isJsonArray() ? tabs.getAsJsonArray().asList() : List.of(tabs);
            for (JsonElement element : elements) {
                result.addHost(settings.id().toString(), element.getAsString());
            }
        }
        return result;
    }

    private static ItemStack stack(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        if (location == null) {
            return ItemStack.EMPTY;
        }
        Item item = BuiltInRegistries.ITEM.getOptional(location).orElse(Items.AIR);
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    private static final class Cache {

        final Map<ResourceLocation, List<ItemStack>> stacks = new HashMap<>();
        final Map<String, Set<ResourceLocation>> tabs = new HashMap<>();

        void add(ResourceLocation tab, String id, ItemStack stack) {
            if (stack.isEmpty()) {
                Empiric.LOGGER.debug("Creative tab {} lists {}, which doesn't exist", tab, id);
                return;
            }
            stacks.computeIfAbsent(tab, key -> new ArrayList<>()).add(stack);
            tabs.computeIfAbsent(id, key -> new HashSet<>()).add(tab);
        }

        void addHost(String id, String tab) {
            ResourceLocation location = ResourceLocation.tryParse(tab);
            if (location != null) {
                add(location, id, stack(id));
            }
        }
    }
}
