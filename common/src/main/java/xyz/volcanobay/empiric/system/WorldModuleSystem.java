package xyz.volcanobay.empiric.system;

import xyz.volcanobay.empiric.studio.StudioSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import xyz.volcanobay.empiric.content.ContentPackages;
import xyz.volcanobay.empiric.api.attachment.*;
import xyz.volcanobay.empiric.api.behavior.BlockChangeBehavior;
import xyz.volcanobay.empiric.api.behavior.EmpiricBehaviors;
import xyz.volcanobay.empiric.api.module.SaveHook;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.api.thing.EntityThingRoot;
import xyz.volcanobay.empiric.api.thing.EntityThings;
import xyz.volcanobay.empiric.client.ClientLookup;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.attachment.Attachment;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleSystem;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.content.replay.RegistryReplay;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.data.EmpiricBuffers;
import xyz.volcanobay.empiric.ext.ChunkExtension;
import xyz.volcanobay.empiric.networking.packet.ModuleSyncS2CPacket;
import xyz.volcanobay.empiric.persistent.ModuleSavedData;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class WorldModuleSystem {

    public static final String TAG = "empiric:modules";
    public static final String THINGS_TAG = "empiric:things";

    private static final ThreadLocal<Level> CONTEXT = new ThreadLocal<>();
    private static final List<Set<BlockEntityAttachment>> BLOCK_ENTITIES = List.of(
            Collections.newSetFromMap(new IdentityHashMap<>()),
            Collections.newSetFromMap(new IdentityHashMap<>()));
    private static final List<Set<ChunkAttachment>> CHUNKS = List.of(
            Collections.newSetFromMap(new IdentityHashMap<>()),
            Collections.newSetFromMap(new IdentityHashMap<>()));
    private static volatile MinecraftServer server;

    private WorldModuleSystem() {
    }

    public static MinecraftServer server() {
        return server;
    }

    public static void serverStarting(MinecraftServer server) {
        WorldModuleSystem.server = server;
        ContentPackages.invalidate();
        EmpiricBuffers.registries(server.registryAccess());
        TemperatureConfig.load(server);
    }

    public static Level keyLevel(Side side) {
        if (side == Side.CLIENT) {
            return ClientLookup.level();
        }
        return side == Side.SERVER ? CONTEXT.get() : null;
    }

    public static <T> T withLevel(Level level, Supplier<T> action) {
        Level previous = CONTEXT.get();
        CONTEXT.set(level);
        try {
            return action.get();
        } finally {
            CONTEXT.set(previous);
        }
    }

    public static void serverStopped() {
        StudioSystem.serverStopped();
        ThermalSolver.shutdown();
        EmpiricCore.modules().unloadSide(Side.SERVER);
        EmpiricCore.modules().releaseUses();
        ServerAttachment.reset(Side.SERVER);
        DebugSubscriptionSystem.clear();
        UiSystem.clear();
        TrackingSystem.clear();
        NetworkSystem.clear();
        EntityDropSystem.clear();
        SubLevelModuleSystem.clear();
        BLOCK_ENTITIES.get(Side.SERVER.ordinal()).clear();
        CHUNKS.get(Side.SERVER.ordinal()).clear();
        ThingSystem.clear(Side.SERVER);
        server = null;
    }

    public static void clientLevelChanged(Level level) {
        EmpiricCore.modules().unloadSide(Side.CLIENT);
        ServerAttachment.reset(Side.CLIENT);
        BLOCK_ENTITIES.get(Side.CLIENT.ordinal()).clear();
        CHUNKS.get(Side.CLIENT.ordinal()).clear();
        ThingSystem.clear(Side.CLIENT);
        if (level == null) {
            RegistryReplay.clientLeft();
        }
        if (level != null) {
            EmpiricBuffers.registries(level.registryAccess());
            EmpiricCore.modules().applyRules(LevelAttachment.of(level));
            EmpiricCore.modules().applyRules(ServerAttachment.of(Side.CLIENT));
        }
    }

    public static void loadLevel(ServerLevel level) {
        ModuleSystem modules = EmpiricCore.modules();
        LevelAttachment attachment = LevelAttachment.of(level);
        ModuleSavedData data = ModuleSavedData.get(level);
        if (level.dimension() == Level.OVERWORLD) {
            byte[] statics = data.takeStatics();
            if (statics != null) {
                modules.loadStatics(EmpiricBuffers.buffer(statics), modules.specs().context(Encoding.KEYED));
            }
            ServerAttachment global = ServerAttachment.of(Side.SERVER);
            byte[] saved = data.takeServer();
            if (saved != null) {
                decode(global, saved);
            }
            modules.applyRules(global);
        }
        byte[] bytes = data.takeLoaded();
        if (bytes != null) {
            decode(attachment, bytes);
        }
        modules.applyRules(attachment);
        data.loadNetworks();
    }

    public static void unloadLevel(Level level) {
        NetworkSystem.unload(level);
        EmpiricCore.modules().unload(LevelAttachment.of(level));
    }

    public static byte[] encode(Attachment attachment) {
        return encodeAll(attachment, ModuleType::persists);
    }

    public static byte[] encodeAll(Attachment attachment, Predicate<ModuleType<?, ?>> filter) {
        ModuleSystem modules = EmpiricCore.modules();
        RegistryFriendlyByteBuf buffer = EmpiricBuffers.create();
        List<SaveHook> hooks = new ArrayList<>();
        attachment.modules().forEach(module -> {
            if (module instanceof SaveHook hook && filter.test(module.type())) {
                hooks.add(hook);
                hook.beforeSave();
            }
        });
        try {
            modules.save(attachment, EmpiricBuffers.of(buffer), modules.specs().context(Encoding.KEYED), filter);
        } finally {
            for (SaveHook hook : hooks) {
                hook.afterSave();
            }
        }
        return EmpiricBuffers.bytes(buffer);
    }

    /**
     * Reads modules saved by {@link #encodeAll} onto an attachment.
     */
    public static void decode(Attachment attachment, byte[] bytes) {
        ModuleSystem modules = EmpiricCore.modules();
        modules.load(attachment, EmpiricBuffers.buffer(bytes), modules.specs().context(Encoding.KEYED));
    }

    /**
     * Replaces an attachment's modules with ones saved by {@link #encodeAll}, runs the auto-attach rules and sends the
     * new modules to the clients that see them.
     */
    public static void replace(Attachment attachment, byte[] bytes) {
        ModuleSystem modules = EmpiricCore.modules();
        modules.detachAll(attachment);
        attachment.modules().clearDormant();
        decode(attachment, bytes);
        modules.applyRules(attachment);
        attachment.modules().forEach(WorldModuleSystem::syncReplaced);
    }

    private static void syncReplaced(Module<?> module) {
        PacketTarget target = module.type().synced() ? ModuleSyncSystem.target(module) : null;
        if (target == null) {
            return;
        }
        for (ModuleSyncS2CPacket packet : ModuleSyncS2CPacket.full(module)) {
            target.trySend(packet);
        }
    }

    public static byte[] encodeStatics() {
        ModuleSystem modules = EmpiricCore.modules();
        RegistryFriendlyByteBuf buffer = EmpiricBuffers.create();
        modules.saveStatics(EmpiricBuffers.of(buffer), modules.specs().context(Encoding.KEYED));
        return EmpiricBuffers.bytes(buffer);
    }

    public static void save(PersistentAttachment attachment, CompoundTag tag) {
        if (attachment instanceof EntityAttachment entity) {
            saveThings(entity, tag);
        }
        if (!attachment.isActive()) {
            byte[] pending = attachment.pending();
            if (pending != null) {
                tag.putByteArray(TAG, pending);
            } else {
                tag.remove(TAG);
            }
            return;
        }
        if (attachment.modules().isEmpty()) {
            tag.remove(TAG);
            return;
        }
        Predicate<ModuleType<?, ?>> filter = attachment instanceof EntityAttachment entity ? EntityDropSystem.saveFilter(entity) : ModuleType::persists;
        tag.putByteArray(TAG, encodeAll(attachment, filter));
    }

    private static void saveThings(EntityAttachment attachment, CompoundTag tag) {
        EntityThingRoot root = attachment.thingRoot();
        if (root == null || root.isEmpty()) {
            tag.remove(THINGS_TAG);
            return;
        }
        tag.put(THINGS_TAG, root.save(attachment.level().registryAccess()));
    }

    private static void readThings(EntityAttachment attachment, CompoundTag tag) {
        if (!tag.contains(THINGS_TAG)) {
            return;
        }
        EntityThings.of(attachment.entity()).load(tag.getList(THINGS_TAG, Tag.TAG_COMPOUND), attachment.isActive(), attachment.level().registryAccess());
    }

    public static void copy(PersistentAttachment source, PersistentAttachment target, Predicate<ModuleType<?, ?>> filter) {
        decode(target, encodeAll(source, filter));
    }

    public static void read(PersistentAttachment attachment, CompoundTag tag) {
        if (tag.contains(TAG)) {
            attachment.pending(tag.getByteArray(TAG));
            if (attachment.isActive()) {
                activatePending(attachment);
            }
        }
        if (attachment instanceof EntityAttachment entity) {
            readThings(entity, tag);
        }
    }

    private static void activatePending(PersistentAttachment attachment) {
        byte[] pending = attachment.takePending();
        if (pending != null) {
            decode(attachment, pending);
        }
    }

    static void activate(PersistentAttachment attachment) {
        if (attachment.isActive() || attachment.side() == Side.NONE) {
            return;
        }
        attachment.active(true);
        activatePending(attachment);
        EmpiricCore.modules().applyRules(attachment);
    }

    public static void entityLoaded(Entity entity) {
        RegistryReplay.entityLoaded(entity);
        EntityAttachment attachment = EntityAttachment.of(entity);
        activate(attachment);
        if (attachment.thingRoot() != null) {
            attachment.thingRoot().goLiveAll();
        }
    }

    public static void entityUnloaded(Entity entity) {
        EntityAttachment attachment = EntityAttachment.of(entity);
        if (!attachment.isActive()) {
            return;
        }
        if (EntityDropSystem.held(attachment)) {
            attachment.active(false);
            return;
        }
        Entity.RemovalReason reason = entity.getRemovalReason();
        EntityThingRoot things = attachment.thingRoot();
        if (reason != null && reason.shouldDestroy()) {
            EmpiricCore.modules().detachAll(attachment);
            if (things != null) {
                things.destroyAll();
            }
        } else if (reason == Entity.RemovalReason.CHANGED_DIMENSION && entity instanceof ServerPlayer player) {
            EntityDropSystem.changingLevel(player);
            EmpiricCore.modules().unload(attachment);
        } else {
            EmpiricCore.modules().unload(attachment);
        }
        if (things != null && (reason == null || !reason.shouldDestroy())) {
            things.goDormantAll();
        }
        attachment.active(false);
    }

    public static void blockEntityLoaded(BlockEntity blockEntity) {
        BlockEntityAttachment attachment = BlockEntityAttachment.of(blockEntity);
        if (attachment.isActive() || blockEntity.getLevel() == null) {
            return;
        }
        BLOCK_ENTITIES.get(attachment.side().ordinal()).add(attachment);
        activate(attachment);
    }

    public static void blockEntityUnloaded(BlockEntity blockEntity) {
        BlockEntityAttachment attachment = BlockEntityAttachment.of(blockEntity);
        if (!attachment.isActive()) {
            return;
        }
        BLOCK_ENTITIES.get(attachment.side().ordinal()).remove(attachment);
        if (!attachment.modules().isEmpty()) {
            attachment.pending(encodeAll(attachment, ModuleType::persists));
        }
        EmpiricCore.modules().unload(attachment);
        attachment.active(false);
    }

    public static void blockEntityDestroyed(BlockEntity blockEntity) {
        BlockEntityAttachment attachment = BlockEntityAttachment.of(blockEntity);
        if (attachment.isActive()) {
            EmpiricCore.modules().detachAll(attachment);
        }
    }

    public static void forEachBlockEntity(Side side, Consumer<BlockEntityAttachment> action) {
        if (side == Side.NONE) {
            return;
        }
        for (BlockEntityAttachment attachment : List.copyOf(BLOCK_ENTITIES.get(side.ordinal()))) {
            action.accept(attachment);
        }
    }

    public static void saveChunk(ChunkAccess chunk, CompoundTag tag) {
        LevelChunk full = chunk instanceof ImposterProtoChunk imposter ? imposter.getWrapped() : chunk instanceof LevelChunk levelChunk ? levelChunk : null;
        if (full != null) {
            ChunkAttachment attachment = ChunkAttachment.of(full);
            save(attachment, tag);
            SpatialModuleStore.saveAll(attachment, tag);
            return;
        }
        ChunkExtension extension = (ChunkExtension) chunk;
        if (extension.empiric$pending() != null) {
            tag.putByteArray(TAG, extension.empiric$pending());
        }
        CompoundTag pendingSpatial = extension.empiric$pendingSpatial();
        if (pendingSpatial != null) {
            for (String key : pendingSpatial.getAllKeys()) {
                tag.put(key, pendingSpatial.get(key));
            }
        }
    }

    public static void readChunk(ProtoChunk chunk, CompoundTag tag) {
        byte[] bytes = tag.contains(TAG) ? tag.getByteArray(TAG) : null;
        CompoundTag spatial = SpatialModuleStore.readAll(tag);
        if (bytes == null && spatial == null) {
            return;
        }
        if (chunk instanceof ImposterProtoChunk imposter) {
            ChunkAttachment attachment = ChunkAttachment.of(imposter.getWrapped());
            attachment.pending(bytes);
            attachment.pendingSpatial(spatial);
        } else {
            ((ChunkExtension) chunk).empiric$pending(bytes);
            ((ChunkExtension) chunk).empiric$pendingSpatial(spatial);
        }
    }

    public static void promoteChunk(ProtoChunk proto, LevelChunk chunk) {
        ChunkExtension extension = (ChunkExtension) proto;
        ChunkAttachment attachment = ChunkAttachment.of(chunk);
        if (extension.empiric$pending() != null) {
            attachment.pending(extension.empiric$pending());
            extension.empiric$pending(null);
        }
        if (extension.empiric$pendingSpatial() != null) {
            attachment.pendingSpatial(extension.empiric$pendingSpatial());
            extension.empiric$pendingSpatial(null);
        }
    }

    public static void chunkLoaded(LevelChunk chunk) {
        ChunkAttachment attachment = ChunkAttachment.of(chunk);
        if (attachment.isActive()) {
            return;
        }
        CHUNKS.get(attachment.side().ordinal()).add(attachment);
        activate(attachment);
        SpatialModuleStore.loadAll(attachment);
        NetworkSystem.chunkLoaded(chunk);
        RegistryReplay.chunkLoaded(chunk);
    }

    public static void chunkUnloaded(LevelChunk chunk) {
        ChunkAttachment attachment = ChunkAttachment.of(chunk);
        if (!attachment.isActive()) {
            return;
        }
        NetworkSystem.chunkUnloaded(chunk);
        CHUNKS.get(attachment.side().ordinal()).remove(attachment);
        CompoundTag spatial = new CompoundTag();
        SpatialModuleStore.saveAll(attachment, spatial);
        if (!spatial.isEmpty()) {
            attachment.pendingSpatial(spatial);
        }
        if (!attachment.modules().isEmpty()) {
            attachment.pending(encodeAll(attachment, ModuleType::persists));
        }
        SpatialModuleStore.unloadAll(attachment);
        EmpiricCore.modules().unload(attachment);
        attachment.active(false);
    }

    public static void forEachChunk(Side side, Consumer<ChunkAttachment> action) {
        if (side == Side.NONE) {
            return;
        }
        for (ChunkAttachment attachment : List.copyOf(CHUNKS.get(side.ordinal()))) {
            action.accept(attachment);
        }
    }

    public static void blockChanged(Level level, BlockPos pos, BlockState oldState, BlockState newState) {
        BlockModuleSystem.blockChanged(level, pos, oldState, newState);
        OctModuleSystem.blockChanged(level, pos, oldState, newState);
        OctMultiblockSystem.blockChanged(level, pos, oldState, newState);
        if (!level.isClientSide) {
            TemperatureSystem.blockChanged(level, pos);
            PassabilitySystem.blockChanged(level, pos);
            NetworkSystem.blockChanged(level, pos);
        }
        ModuleSystem modules = EmpiricCore.modules();
        Side side = level.isClientSide ? Side.CLIENT : Side.SERVER;
        if (modules.count(side, EmpiricBehaviors.BLOCK_CHANGE) == 0) {
            return;
        }
        modules.forEach(side, EmpiricBehaviors.BLOCK_CHANGE, (BlockChangeBehavior behavior) -> {
            if (levelOf((Module<?>) behavior) == level) {
                behavior.onBlockChanged(pos, oldState, newState);
            }
        });
    }

    public static Level levelOf(Module<?> module) {
        return ModuleSyncSystem.rootAttachment(module) instanceof WorldAttachment world ? world.level() : null;
    }
}
