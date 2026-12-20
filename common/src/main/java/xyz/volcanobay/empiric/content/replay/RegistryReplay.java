package xyz.volcanobay.empiric.content.replay;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.block.BlockTypes;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.mixin.content.IdMapperAccessor;
import xyz.volcanobay.empiric.mixin.content.MappedRegistryAccessor;
import xyz.volcanobay.empiric.system.WorldModuleSystem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Registers entries into the built-in registries after they froze, the same way on the server and on joining clients.
 * <p>
 * Entries can't really leave a registry while the game runs, so {@link #remove} only marks them removed. Placed blocks
 * of a removed entry turn into air, its entities are discarded and its item stacks count as empty. A restart drops it
 * for real.
 */
public final class RegistryReplay {

    private static final Set<ResourceKey<? extends Registry<?>>> INTRUSIVE = Set.of(Registries.BLOCK, Registries.ITEM, Registries.ENTITY_TYPE,
            Registries.BLOCK_ENTITY_TYPE, Registries.FLUID, Registries.GAME_EVENT);
    private static final Map<ResourceKey<?>, ReplayEntry> ENTRIES = new LinkedHashMap<>();
    private static final Set<ResourceKey<?>> REMOVED_KEYS = new LinkedHashSet<>();
    private static final Set<Object> REMOVED = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Map<BlockState, BlockState> RESTRUCTURED = new IdentityHashMap<>();
    private static final List<Block> RESTRUCTURED_BLOCKS = new ArrayList<>();
    private static volatile boolean anyRemoved;
    private static boolean remoteRemovals;

    private RegistryReplay() {
    }

    /**
     * Every entry made at runtime on this side, in the order they were made.
     */
    public static synchronized List<ReplayEntry> entries() {
        return List.copyOf(ENTRIES.values());
    }

    /**
     * Offers an entry that is already registered, such as a block made at startup from a mod's data, to joining
     * clients that lack it.
     */
    public static synchronized void declare(ReplayEntry entry) {
        ResourceKey<Registry<Object>> registry = ResourceKey.createRegistryKey(entry.registry());
        ENTRIES.putIfAbsent(ResourceKey.create(registry, entry.id()), entry);
    }

    public static synchronized Set<ResourceKey<?>> removedKeys() {
        return Set.copyOf(REMOVED_KEYS);
    }

    /**
     * Registers each entry whose id isn't in its registry yet. An entry that already exists comes back if it was
     * removed, and is brought up to date through {@link ReplayKind#update} when its data changed. Blocks that changed
     * their states are renumbered, and placed ones in loaded server chunks are remapped.
     *
     * @return the entries that were newly registered or changed
     * @throws IllegalArgumentException if an entry names an unknown kind or registry
     */
    public static synchronized List<ReplayEntry> apply(List<ReplayEntry> entries) {
        List<ReplayEntry> added = new ArrayList<>();
        List<MappedRegistry<?>> opened = new ArrayList<>();
        List<Block> blocks = new ArrayList<>();
        try {
            for (ReplayEntry entry : entries) {
                Registry<?> registry = BuiltInRegistries.REGISTRY.get(entry.registry());
                ReplayKind<?> kind = ReplayKinds.get(entry.kind());
                if (registry == null || kind == null || !kind.registry().location().equals(entry.registry())) {
                    throw new IllegalArgumentException("Can't replay " + entry.id() + " of kind " + entry.kind() + " into " + entry.registry());
                }
                ResourceKey<?> key = ResourceKey.create(registry.key(), entry.id());
                if (registry.containsKey(entry.id())) {
                    Object existing = registry.get(entry.id());
                    restore(key, existing);
                    ReplayEntry known = ENTRIES.get(key);
                    if (known != null && known.data().equals(entry.data())) {
                        continue;
                    }
                    ENTRIES.put(key, entry);
                    if (update(kind, existing, entry)) {
                        added.add(entry);
                    }
                    continue;
                }
                open(registry, opened);
                Object value = kind.create(entry);
                register(registry, entry.id(), value);
                ENTRIES.put(key, entry);
                added.add(entry);
                if (value instanceof Block block) {
                    blocks.add(block);
                }
            }
        } finally {
            for (MappedRegistry<?> registry : opened) {
                close(registry);
            }
        }
        blocks.addAll(RESTRUCTURED_BLOCKS);
        if (!blocks.isEmpty()) {
            rebuildStateIds();
        }
        for (Block block : blocks) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                state.initCache();
            }
        }
        if (!RESTRUCTURED.isEmpty()) {
            Map<BlockState, BlockState> remap = new IdentityHashMap<>(RESTRUCTURED);
            RESTRUCTURED.clear();
            RESTRUCTURED_BLOCKS.clear();
            BlockTypes.clear();
            MinecraftServer server = WorldModuleSystem.server();
            if (server != null) {
                remap(remap);
            }
        }
        return added;
    }

    @SuppressWarnings("unchecked")
    private static boolean update(ReplayKind<?> kind, Object value, ReplayEntry entry) {
        return ((ReplayKind<Object>) kind).update(value, entry);
    }

    /**
     * Notes that a block rebuilt its states from changed data, mapping each old state to its new one. Called from a
     * {@link ReplayKind#update} while {@link #apply} runs, which then renumbers the states and remaps placed blocks.
     */
    public static synchronized void restructure(Block block, Map<BlockState, BlockState> remap) {
        RESTRUCTURED_BLOCKS.add(block);
        RESTRUCTURED.putAll(remap);
    }

    /**
     * Numbers every block state again in registry order, the same way a client does after the registry id sync. Some
     * loaders only append states when a registry freezes, which would leave the server's ids out of step. The ids are
     * rewritten in place, so other threads never see an empty map.
     */
    @SuppressWarnings("unchecked")
    private static void rebuildStateIds() {
        IdMapperAccessor<BlockState> accessor = (IdMapperAccessor<BlockState>) Block.BLOCK_STATE_REGISTRY;
        List<BlockState> values = accessor.empiric$values();
        int id = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                if (id < values.size()) {
                    values.set(id, state);
                } else {
                    values.add(state);
                }
                accessor.empiric$ids().put(state, id);
                id++;
            }
        }
        while (values.size() > id) {
            values.removeLast();
        }
        accessor.empiric$ids().keySet().removeIf(state -> {
            int index = accessor.empiric$ids().getInt(state);
            return index >= values.size() || values.get(index) != state;
        });
        accessor.empiric$setNextId(id);
    }

    /**
     * Marks every runtime entry with this id removed, in all registries, and clears it from loaded chunks.
     *
     * @return how many entries were marked
     */
    public static int remove(ResourceLocation id) {
        int count = 0;
        synchronized (RegistryReplay.class) {
            for (ResourceKey<?> key : ENTRIES.keySet()) {
                if (!key.location().equals(id) || REMOVED_KEYS.contains(key)) {
                    continue;
                }
                Registry<?> registry = BuiltInRegistries.REGISTRY.get(key.registry());
                Object value = registry.containsKey(id) ? registry.get(id) : null;
                if (value != null) {
                    REMOVED_KEYS.add(key);
                    REMOVED.add(value);
                    count++;
                }
            }
            anyRemoved = !REMOVED.isEmpty();
        }
        MinecraftServer server = WorldModuleSystem.server();
        if (count > 0 && server != null) {
            sweep(server);
        }
        return count;
    }

    /**
     * Whether this registry value was removed while the game runs. Fast when nothing was removed.
     */
    public static boolean isRemoved(Object value) {
        return anyRemoved && REMOVED.contains(value);
    }

    /**
     * Sets the removed entries to the ones a server listed, for a client joining it.
     */
    public static synchronized void setRemoved(Set<ResourceKey<?>> keys) {
        REMOVED_KEYS.clear();
        REMOVED.clear();
        for (ResourceKey<?> key : keys) {
            Registry<?> registry = BuiltInRegistries.REGISTRY.get(key.registry());
            Object value = registry == null || !registry.containsKey(key.location()) ? null : registry.get(key.location());
            if (value != null) {
                REMOVED_KEYS.add(key);
                REMOVED.add(value);
            }
        }
        anyRemoved = !REMOVED.isEmpty();
        remoteRemovals = true;
    }

    /**
     * Forgets the removals a remote server sent, once the client leaves it.
     */
    public static synchronized void clientLeft() {
        if (remoteRemovals) {
            REMOVED_KEYS.clear();
            REMOVED.clear();
            anyRemoved = false;
            remoteRemovals = false;
        }
    }

    public static JsonObject toJson() {
        JsonObject json = new JsonObject();
        JsonArray entries = new JsonArray();
        for (ReplayEntry entry : entries()) {
            entries.add(entry.toJson());
        }
        JsonArray removed = new JsonArray();
        for (ResourceKey<?> key : removedKeys()) {
            JsonObject item = new JsonObject();
            item.addProperty("registry", key.registry().toString());
            item.addProperty("id", key.location().toString());
            removed.add(item);
        }
        json.add("entries", entries);
        json.add("removed", removed);
        return json;
    }

    public static List<ReplayEntry> entriesFromJson(JsonObject json) {
        List<ReplayEntry> entries = new ArrayList<>();
        for (JsonElement element : json.getAsJsonArray("entries")) {
            entries.add(ReplayEntry.fromJson(element.getAsJsonObject()));
        }
        return entries;
    }

    public static Set<ResourceKey<?>> removedFromJson(JsonObject json) {
        Set<ResourceKey<?>> keys = new LinkedHashSet<>();
        for (JsonElement element : json.getAsJsonArray("removed")) {
            JsonObject item = element.getAsJsonObject();
            ResourceKey<Registry<Object>> registry = ResourceKey.createRegistryKey(ResourceLocation.parse(item.get("registry").getAsString()));
            keys.add(ResourceKey.create(registry, ResourceLocation.parse(item.get("id").getAsString())));
        }
        return keys;
    }

    public static void chunkLoaded(LevelChunk chunk) {
        if (!anyRemoved || !(chunk.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ChunkPos pos = chunk.getPos();
        level.getServer().execute(() -> {
            LevelChunk loaded = level.getChunkSource().getChunkNow(pos.x, pos.z);
            if (loaded != null) {
                clearChunk(level, loaded);
            }
        });
    }

    public static void entityLoaded(Entity entity) {
        if (isRemoved(entity.getType()) && entity.level() instanceof ServerLevel level) {
            level.getServer().execute(entity::discard);
        }
    }

    private static void sweep(MinecraftServer server) {
        WorldModuleSystem.forEachChunk(Side.SERVER, attachment -> {
            if (attachment.chunk().getLevel() instanceof ServerLevel level) {
                clearChunk(level, attachment.chunk());
            }
        });
        for (ServerLevel level : server.getAllLevels()) {
            List<Entity> doomed = new ArrayList<>();
            for (Entity entity : level.getAllEntities()) {
                if (isRemoved(entity.getType())) {
                    doomed.add(entity);
                }
            }
            for (Entity entity : doomed) {
                entity.discard();
            }
        }
    }

    private static void remap(Map<BlockState, BlockState> remap) {
        WorldModuleSystem.forEachChunk(Side.SERVER, attachment -> {
            if (attachment.chunk().getLevel() instanceof ServerLevel level) {
                remapChunk(level, attachment.chunk(), remap);
            }
        });
    }

    /**
     * Swaps old states for new ones without block updates, so modules and neighbours don't see a removal, then tells
     * watching players and the light engine.
     */
    private static void remapChunk(ServerLevel level, LevelChunk chunk, Map<BlockState, BlockState> remap) {
        LevelChunkSection[] sections = chunk.getSections();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int index = 0; index < sections.length; index++) {
            LevelChunkSection section = sections[index];
            if (section.hasOnlyAir() || !section.maybeHas(remap::containsKey)) {
                continue;
            }
            int baseY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index));
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState mapped = remap.get(section.getBlockState(x, y, z));
                        if (mapped == null) {
                            continue;
                        }
                        section.setBlockState(x, y, z, mapped, false);
                        pos.set(chunk.getPos().getMinBlockX() + x, baseY + y, chunk.getPos().getMinBlockZ() + z);
                        level.getChunkSource().blockChanged(pos);
                        level.getChunkSource().getLightEngine().checkBlock(pos);
                    }
                }
            }
        }
        chunk.setUnsaved(true);
    }

    private static void clearChunk(ServerLevel level, LevelChunk chunk) {
        LevelChunkSection[] sections = chunk.getSections();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int index = 0; index < sections.length; index++) {
            LevelChunkSection section = sections[index];
            if (section.hasOnlyAir() || !section.maybeHas(state -> isRemoved(state.getBlock()))) {
                continue;
            }
            int baseY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index));
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        if (isRemoved(section.getBlockState(x, y, z).getBlock())) {
                            pos.set(chunk.getPos().getMinBlockX() + x, baseY + y, chunk.getPos().getMinBlockZ() + z);
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
        }
    }

    private static void restore(ResourceKey<?> key, Object value) {
        if (REMOVED_KEYS.remove(key)) {
            REMOVED.remove(value);
            anyRemoved = !REMOVED.isEmpty();
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void register(Registry registry, ResourceLocation id, Object value) {
        Registry.register(registry, id, value);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void open(Registry<?> registry, List<MappedRegistry<?>> opened) {
        if (!(registry instanceof MappedRegistry<?> mapped) || opened.contains(mapped)) {
            return;
        }
        MappedRegistryAccessor accessor = (MappedRegistryAccessor) mapped;
        if (!accessor.empiric$frozen()) {
            return;
        }
        accessor.empiric$setFrozen(false);
        if (INTRUSIVE.contains(mapped.key()) && accessor.empiric$intrusiveHolders() == null) {
            accessor.empiric$setIntrusiveHolders(new IdentityHashMap<>());
        }
        opened.add(mapped);
    }

    @SuppressWarnings("rawtypes")
    private static void close(MappedRegistry<?> registry) {
        Map holders = ((MappedRegistryAccessor) registry).empiric$intrusiveHolders();
        if (holders != null && !holders.isEmpty()) {
            Empiric.LOGGER.warn("Dropping {} unregistered values made while replaying into {}", holders.size(), registry.key().location());
            holders.clear();
        }
        registry.freeze();
    }
}
