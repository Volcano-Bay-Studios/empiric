package xyz.volcanobay.empiric.content;

import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PackResources;
import com.google.gson.JsonParser;
import java.util.HashMap;
import java.nio.charset.StandardCharsets;
import java.io.Reader;
import java.io.InputStreamReader;
import java.io.IOException;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.content.DataBlockItem;
import xyz.volcanobay.empiric.api.content.DataEntity;
import xyz.volcanobay.empiric.api.content.DataHostTypes;
import xyz.volcanobay.empiric.api.content.DataSettings;
import xyz.volcanobay.empiric.api.content.DataSpawnItem;
import xyz.volcanobay.empiric.api.model.ModelStates;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.api.thing.BlockThings;
import xyz.volcanobay.empiric.content.replay.RegistryReplay;
import xyz.volcanobay.empiric.content.replay.ReplayEntry;
import xyz.volcanobay.empiric.content.replay.ReplayKinds;
import xyz.volcanobay.empiric.content.replay.ReplaySyncServer;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.entry.DataInheritance;
import xyz.volcanobay.empiric.data.JsonNodes;
import xyz.volcanobay.empiric.platform.Platform;
import xyz.volcanobay.empiric.system.WorldModuleSystem;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Registers a real block, item and entity type for each prototype with a host in a mod's own data, at startup, and for
 * those in world datapacks when data loads, so a block made in Studio on a running server becomes a real block. A
 * prototype naming a module type that doesn't exist (such as a debug module outside a dev run) is skipped.
 *
 * <p>Entries of mods other than empiric are offered to joining clients through {@link RegistryReplay}, so a player
 * without the mod gets the same blocks, and the mod's assets through the content download.
 */
public final class DataHosts {

    private static final Map<ResourceLocation, DataSettings> REGISTERED = new LinkedHashMap<>();
    private static final Set<EntityType<?>> ENTITY_TYPES = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> REGISTER_WARNED = ConcurrentHashMap.newKeySet();
    private static final List<Runnable> CHANGE_LISTENERS = new CopyOnWriteArrayList<>();

    private DataHosts() {
    }

    public static Collection<DataSettings> all() {
        return Collections.unmodifiableCollection(REGISTERED.values());
    }

    /**
     * Every data entity type made so far, at startup or replayed from a server.
     */
    public static Set<EntityType<?>> entityTypes() {
        return Collections.unmodifiableSet(ENTITY_TYPES);
    }

    public static DataSettings get(ResourceLocation id) {
        return REGISTERED.get(id);
    }

    /**
     * Whether a prototype became a registered block, item or entity.
     */
    public static boolean isRegistered(String id) {
        ResourceLocation location = id == null ? null : ResourceLocation.tryParse(id);
        return location != null && REGISTERED.containsKey(location);
    }

    public static void register() {
        scan(null).forEach((id, found) -> {
            if (found.mod() == null) {
                return;
            }
            try {
                register(found.mod(), found.settings());
            } catch (RuntimeException e) {
                Empiric.LOGGER.warn("Couldn't register prototype {} of {}: {}", id, found.mod().id(), e.getMessage());
            }
        });
        if (!REGISTERED.isEmpty()) {
            Empiric.LOGGER.info("Registered {} prototypes from mod data as blocks, items and entities", REGISTERED.size());
        }
    }

    /**
     * @param mod the mod the prototype comes from, or null for a world datapack
     */
    private record Found(Platform.ModSource mod, DataSettings settings) {
    }

    /**
     * Reads every registrable prototype in the data of mods that use empiric and, when {@code manager} isn't null, in
     * the world's datapacks, which win over mods. Parents may come from any of them.
     */
    private static Map<ResourceLocation, Found> scan(ResourceManager manager) {
        Map<String, DataNode> sources = new TreeMap<>();
        Map<String, Platform.ModSource> owners = new HashMap<>();
        for (Platform.ModSource mod : Platform.mods()) {
            if (!ModData.readable(mod)) {
                continue;
            }
            read(mod.data()).forEach((id, node) -> {
                sources.put(id, node);
                owners.put(id, mod);
            });
        }
        if (manager != null) {
            readWorldPacks(manager).forEach((id, node) -> {
                sources.put(id, node);
                owners.remove(id);
            });
        }
        Map<ResourceLocation, Found> found = new LinkedHashMap<>();
        if (sources.isEmpty()) {
            return found;
        }
        DataInheritance.Result resolved = DataInheritance.resolve(sources);
        resolved.errors().forEach((id, error) -> Empiric.LOGGER.warn("Couldn't resolve prototype {}: {}", id, error.getMessage()));
        for (Map.Entry<String, DataNode> entry : resolved.nodes().entrySet()) {
            if (!DataInheritance.isAbstract(entry.getValue())) {
                ModelStates.collect(entry.getValue());
            }
            ResourceLocation id = ResourceLocation.tryParse(entry.getKey());
            DataSettings settings = id == null ? null : settingsOf(id, entry.getValue());
            if (settings != null) {
                found.put(id, new Found(owners.get(entry.getKey()), settings));
            }
        }
        return found;
    }

    /**
     * The prototypes in the world's datapacks, later packs winning.
     */
    private static Map<String, DataNode> readWorldPacks(ResourceManager manager) {
        Map<String, DataNode> found = new TreeMap<>();
        String directory = Prototypes.TYPE.directory();
        for (PackResources pack : manager.listPacks().toList()) {
            if (pack.location().source() != PackSource.WORLD) {
                continue;
            }
            for (String namespace : pack.getNamespaces(PackType.SERVER_DATA)) {
                pack.listResources(PackType.SERVER_DATA, namespace, directory, (location, supplier) -> {
                    String path = location.getPath();
                    if (!path.endsWith(".json")) {
                        return;
                    }
                    String id = location.getNamespace() + ":" + path.substring(directory.length() + 1, path.length() - ".json".length());
                    try (Reader reader = new InputStreamReader(supplier.get(), StandardCharsets.UTF_8)) {
                        found.put(id, JsonNodes.toNode(JsonParser.parseReader(reader)));
                    } catch (IOException | RuntimeException e) {
                        Empiric.LOGGER.warn("Couldn't read prototype {} in {}: {}", id, pack.packId(), e.getMessage());
                    }
                });
            }
        }
        return found;
    }

    /**
     * Brings the registered blocks, items and entities in line with mod data and the world's datapacks after a data
     * reload on the server. New
     * prototypes register, changed ones rebuild (remapping placed blocks), and ones that are gone are removed, which
     * turns their placed blocks into air. Remote players go back through joining to pick the changes up. Runs before
     * the reload sends tags, so players are already reconfiguring when ids change.
     *
     * @return whether anything changed
     */
    public static synchronized boolean reload(ResourceManager manager) {
        Map<ResourceLocation, Found> found = scan(manager);
        List<ReplayEntry> changes = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Found> entry : found.entrySet()) {
            DataSettings old = REGISTERED.get(entry.getKey());
            if (old == null || !old.equals(entry.getValue().settings())) {
                changes.addAll(entries(entry.getValue().settings()));
            }
        }
        List<ResourceLocation> gone = new ArrayList<>();
        for (Map.Entry<ResourceLocation, DataSettings> entry : REGISTERED.entrySet()) {
            if (!found.containsKey(entry.getKey())) {
                gone.add(entry.getKey());
            }
        }
        if (changes.isEmpty() && gone.isEmpty()) {
            return false;
        }
        int applied = 0;
        try {
            applied = RegistryReplay.apply(changes).size();
            for (ReplayEntry change : changes) {
                REGISTERED.put(change.id(), found.get(change.id()).settings());
            }
        } catch (RuntimeException e) {
            Empiric.LOGGER.error("Couldn't apply changed prototypes from mod data", e);
        }
        int removed = 0;
        for (ResourceLocation id : gone) {
            for (ReplayEntry entry : entries(REGISTERED.remove(id))) {
                RegistryReplay.declare(entry);
            }
            removed += RegistryReplay.remove(id);
        }
        Empiric.LOGGER.info("Mod data changed: {} registry entries added or rebuilt, {} removed", applied, removed);
        MinecraftServer server = WorldModuleSystem.server();
        if (server != null && applied + removed > 0) {
            ReplaySyncServer.reconfigure(server);
        }
        if (applied + removed > 0) {
            for (Runnable listener : CHANGE_LISTENERS) {
                listener.run();
            }
        }
        return applied + removed > 0;
    }

    /**
     * Runs after {@link #reload} changed registry entries. A singleplayer client shares the server's entries and isn't
     * sent back through joining, so it reloads its resources here.
     */
    public static void onChange(Runnable listener) {
        CHANGE_LISTENERS.add(listener);
    }

    /**
     * The settings of a prototype that should register, or null when it is abstract, has no host, or names a
     * module type that doesn't exist.
     */
    private static DataSettings settingsOf(ResourceLocation id, DataNode node) {
        DataNode host = node.get("host");
        if (DataInheritance.isAbstract(node) || host == null || !host.isObject() || host.entries().isEmpty()) {
            return null;
        }
        DataNode register = host.get("register");
        if (register != null && !register.isNull() && !register.asBoolean() && REGISTER_WARNED.add(id)) {
            Empiric.LOGGER.warn("{} sets host.register to false, which does nothing now. Every prototype with a host registers", id);
        }
        DataNode modules = node.get("modules");
        if (modules != null && modules.isObject()) {
            for (String module : modules.entries().keySet()) {
                if (EmpiricCore.modules().type(module) == null) {
                    Empiric.LOGGER.debug("Not registering prototype {}: module type {} doesn't exist", id, module);
                    return null;
                }
            }
        }
        JsonObject hostJson = JsonNodes.toJson(host).getAsJsonObject();
        JsonObject modulesJson = new JsonObject();
        if (modules != null && modules.isObject()) {
            for (Map.Entry<String, DataNode> module : modules.entries().entrySet()) {
                if (TypeAttachment.isTypeModule(module.getKey())) {
                    modulesJson.add(module.getKey(), JsonNodes.toJson(module.getValue()));
                }
            }
        }
        return new DataSettings(id, hostJson, modulesJson);
    }

    /**
     * The registry entries a prototype makes, in the order they have to register.
     */
    private static List<ReplayEntry> entries(DataSettings settings) {
        ResourceLocation id = settings.id();
        JsonObject data = new JsonObject();
        data.add("host", settings.host());
        data.add("modules", settings.modules());
        List<ReplayEntry> entries = new ArrayList<>();
        if (settings.has(DataSettings.BLOCK)) {
            entries.add(new ReplayEntry(Registries.BLOCK.location(), id, ReplayKinds.DATA_BLOCK, data));
            entries.add(new ReplayEntry(Registries.ITEM.location(), id, ReplayKinds.DATA_BLOCK_ITEM, data));
        }
        if (settings.has(DataSettings.ENTITY)) {
            entries.add(new ReplayEntry(Registries.ENTITY_TYPE.location(), id, ReplayKinds.DATA_ENTITY, data));
            if (!settings.has(DataSettings.BLOCK)) {
                entries.add(new ReplayEntry(Registries.ITEM.location(), id, ReplayKinds.DATA_SPAWN_ITEM, data));
            }
        }
        if (settings.has(DataSettings.PART)) {
            entries.add(new ReplayEntry(Registries.ITEM.location(), id, ReplayKinds.DATA_PART_ITEM, data));
        }
        return entries;
    }

    private static void register(Platform.ModSource mod, DataSettings settings) {
        ResourceLocation id = settings.id();
        boolean replayed = !mod.id().equals(Empiric.MODID);
        Supplier<DataBlock> block = null;
        Supplier<EntityType<DataEntity>> type = null;
        for (ReplayEntry entry : entries(settings)) {
            ResourceLocation kind = entry.kind();
            if (kind.equals(ReplayKinds.DATA_BLOCK)) {
                block = Platform.registrar(Registries.BLOCK, id.getNamespace()).register(id.getPath(), () -> createBlock(settings));
            } else if (kind.equals(ReplayKinds.DATA_BLOCK_ITEM)) {
                Supplier<DataBlock> blockSupplier = block;
                Platform.registrar(Registries.ITEM, id.getNamespace()).register(id.getPath(), () -> new DataBlockItem(blockSupplier.get(), settings));
            } else if (kind.equals(ReplayKinds.DATA_ENTITY)) {
                type = Platform.registrar(Registries.ENTITY_TYPE, id.getNamespace()).register(id.getPath(), () -> createEntity(settings));
            } else if (kind.equals(ReplayKinds.DATA_SPAWN_ITEM)) {
                Supplier<EntityType<DataEntity>> typeSupplier = type;
                Platform.registrar(Registries.ITEM, id.getNamespace()).register(id.getPath(), () -> new DataSpawnItem(settings, typeSupplier));
            } else if (kind.equals(ReplayKinds.DATA_PART_ITEM)) {
                Platform.registrar(Registries.ITEM, id.getNamespace()).register(id.getPath(), () -> DataParts.createItem(settings));
            }
            if (replayed) {
                RegistryReplay.declare(entry);
            }
        }
        REGISTERED.put(id, settings);
    }

    /**
     * Builds a data block with the base type its settings name, or the default type if no mod registered that one.
     */
    public static DataBlock createBlock(DataSettings settings) {
        ResourceLocation type = settings.type(DataSettings.BLOCK);
        Function<DataSettings, ? extends DataBlock> factory = DataHostTypes.block(type);
        if (factory == null) {
            Empiric.LOGGER.warn("Data block {} names the unknown block type {}, using the default", settings.id(), type);
            factory = DataHostTypes.block(DataHostTypes.DEFAULT);
        }
        DataBlock block = factory.apply(settings);
        if (settings.blockThing()) {
            BlockThings.register(block, DataParts.createBlockType(settings));
        }
        return block;
    }

    @SuppressWarnings("unchecked")
    public static EntityType<DataEntity> createEntity(DataSettings settings) {
        ResourceLocation type = settings.type(DataSettings.ENTITY);
        EntityType.EntityFactory<? extends DataEntity> factory = DataHostTypes.entity(type);
        if (factory == null) {
            Empiric.LOGGER.warn("Data entity {} names the unknown entity type {}, using the default", settings.id(), type);
            factory = DataHostTypes.entity(DataHostTypes.DEFAULT);
        }
        float width = (float) settings.number(DataSettings.ENTITY, DataSettings.WIDTH, DataSettings.DEFAULT_ENTITY_SIZE);
        float height = (float) settings.number(DataSettings.ENTITY, DataSettings.HEIGHT, DataSettings.DEFAULT_ENTITY_SIZE);
        EntityType<DataEntity> built = EntityType.Builder.of((EntityType.EntityFactory<DataEntity>) factory, MobCategory.MISC).sized(width, height)
                .clientTrackingRange(10).build(settings.id().toString());
        ENTITY_TYPES.add(built);
        return built;
    }

    /**
     * Every prototype file under {@code data/<namespace>/<prototype directory>/}, by id.
     */
    private static Map<String, DataNode> read(Path data) {
        Map<String, DataNode> found = new TreeMap<>();
        for (Map.Entry<String, JsonElement> entry : ModData.readJson(data, Prototypes.TYPE.directory(), "prototype").entrySet()) {
            try {
                found.put(entry.getKey(), JsonNodes.toNode(entry.getValue()));
            } catch (RuntimeException e) {
                Empiric.LOGGER.warn("Couldn't read prototype {}: {}", entry.getKey(), e.getMessage());
            }
        }
        return found;
    }

    /**
     * The block a registered prototype became, or null.
     */
    public static Block block(String id) {
        return registered(BuiltInRegistries.BLOCK, id);
    }

    /**
     * The item a registered prototype became, or null.
     */
    public static Item item(String id) {
        return registered(BuiltInRegistries.ITEM, id);
    }

    private static <T> T registered(Registry<T> registry, String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        if (location == null || !REGISTERED.containsKey(location)) {
            return null;
        }
        return registry.getOptional(location).orElse(null);
    }
}
