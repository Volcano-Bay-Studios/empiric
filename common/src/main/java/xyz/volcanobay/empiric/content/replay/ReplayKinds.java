package xyz.volcanobay.empiric.content.replay;

import com.google.gson.JsonObject;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.content.DataBlockItem;
import xyz.volcanobay.empiric.api.content.DataPartItem;
import xyz.volcanobay.empiric.api.content.DataSettings;
import xyz.volcanobay.empiric.api.content.DataSpawnItem;
import xyz.volcanobay.empiric.api.part.PartTypes;
import xyz.volcanobay.empiric.api.thing.BlockThings;
import xyz.volcanobay.empiric.content.DataHosts;
import xyz.volcanobay.empiric.content.DataParts;
import xyz.volcanobay.empiric.content.DataTabs;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Function;

/**
 * The kinds of runtime registry entries, by id. Other mods may register their own kinds, which must exist on the
 * client too.
 */
public final class ReplayKinds {

    private static final Map<ResourceLocation, ReplayKind<?>> KINDS = new LinkedHashMap<>();

    public static final ResourceLocation BLOCK = Empiric.id("block");
    public static final ResourceLocation BLOCK_ITEM = Empiric.id("block_item");
    public static final ResourceLocation ENTITY = Empiric.id("entity");
    public static final ResourceLocation DATA_BLOCK = Empiric.id("data_block");
    public static final ResourceLocation DATA_BLOCK_ITEM = Empiric.id("data_block_item");
    public static final ResourceLocation DATA_ENTITY = Empiric.id("data_entity");
    public static final ResourceLocation DATA_SPAWN_ITEM = Empiric.id("data_spawn_item");
    public static final ResourceLocation DATA_PART_ITEM = Empiric.id("data_part_item");
    public static final ResourceLocation DATA_TAB = Empiric.id("data_tab");

    static {
        register(BLOCK, kind(Registries.BLOCK, entry -> new Block(blockProperties(entry.data()))));
        register(BLOCK_ITEM, kind(Registries.ITEM, entry -> new BlockItem(BuiltInRegistries.BLOCK.get(ResourceLocation.parse(entry.data().get("block").getAsString())), new Item.Properties())));
        register(ENTITY, kind(Registries.ENTITY_TYPE, entry -> EntityType.Builder.<ReplayEntity>of(ReplayEntity::new, MobCategory.MISC)
                .sized(number(entry.data(), DataSettings.WIDTH, (float) DataSettings.DEFAULT_ENTITY_SIZE), number(entry.data(), DataSettings.HEIGHT, (float) DataSettings.DEFAULT_ENTITY_SIZE))
                .build(entry.id().toString())));
        register(DATA_BLOCK, kind(Registries.BLOCK, entry -> DataHosts.createBlock(settings(entry)), ReplayKinds::updateBlock));
        register(DATA_BLOCK_ITEM, kind(Registries.ITEM, entry -> new DataBlockItem((DataBlock) BuiltInRegistries.BLOCK.get(entry.id()), settings(entry))));
        register(DATA_ENTITY, kind(Registries.ENTITY_TYPE, entry -> DataHosts.createEntity(settings(entry))));
        register(DATA_PART_ITEM, kind(Registries.ITEM, entry -> DataParts.createItem(settings(entry)), ReplayKinds::updatePart));
        register(DATA_TAB, kind(Registries.CREATIVE_MODE_TAB, entry -> DataTabs.create(entry.id(), entry.data().getAsJsonObject("tab"))));
        register(DATA_SPAWN_ITEM, kind(Registries.ITEM, entry -> new DataSpawnItem(settings(entry), () -> BuiltInRegistries.ENTITY_TYPE.get(entry.id()))));
    }

    /**
     * Rebuilds a data block whose settings changed, so its states follow the new type modules and host.
     */
    private static boolean updateBlock(Block block, ReplayEntry entry) {
        DataSettings settings = settings(entry);
        if (!(block instanceof DataBlock data) || data.settings().equals(settings)) {
            return false;
        }
        RegistryReplay.restructure(data, data.rebuild(settings));
        BlockThings.replace(block, settings.blockThing() ? DataParts.createBlockType(settings) : null);
        return true;
    }

    private static boolean updatePart(Item item, ReplayEntry entry) {
        DataSettings settings = settings(entry);
        if (!(item instanceof DataPartItem part) || part.settings().equals(settings)) {
            return false;
        }
        part.update(settings);
        PartTypes.replace(DataParts.create(settings));
        return true;
    }

    private static DataSettings settings(ReplayEntry entry) {
        JsonObject modules = entry.data().has("modules") ? entry.data().getAsJsonObject("modules") : new JsonObject();
        return new DataSettings(entry.id(), entry.data().getAsJsonObject("host"), modules);
    }

    private ReplayKinds() {
    }

    public static void register(ResourceLocation id, ReplayKind<?> kind) {
        KINDS.put(id, kind);
    }

    public static ReplayKind<?> get(ResourceLocation id) {
        return KINDS.get(id);
    }

    private static BlockBehaviour.Properties blockProperties(JsonObject data) {
        BlockBehaviour.Properties properties = BlockBehaviour.Properties.of().strength(number(data, "strength", 1.5f));
        int light = (int) number(data, "light", 0);
        if (light > 0) {
            properties.lightLevel(state -> light);
        }
        return properties;
    }

    private static float number(JsonObject data, String key, float fallback) {
        return data.has(key) ? data.get(key).getAsFloat() : fallback;
    }

    private static <T> ReplayKind<T> kind(ResourceKey<? extends Registry<T>> registry, Function<ReplayEntry, T> factory) {
        return kind(registry, factory, (value, entry) -> false);
    }

    private static <T> ReplayKind<T> kind(ResourceKey<? extends Registry<T>> registry, Function<ReplayEntry, T> factory, BiPredicate<T, ReplayEntry> updater) {
        return new ReplayKind<>() {
            @Override
            public boolean update(T value, ReplayEntry entry) {
                return updater.test(value, entry);
            }

            @Override
            public ResourceKey<? extends Registry<T>> registry() {
                return registry;
            }

            @Override
            public T create(ReplayEntry entry) {
                return factory.apply(entry);
            }
        };
    }
}
