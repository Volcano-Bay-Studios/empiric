package xyz.volcanobay.empiric.system;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import xyz.volcanobay.empiric.api.attachment.LevelAttachment;
import xyz.volcanobay.empiric.api.network.*;
import xyz.volcanobay.empiric.client.ClientLookup;
import xyz.volcanobay.empiric.core.module.ModuleSystem;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.spatial.SpatialPos;
import xyz.volcanobay.empiric.networking.packet.ModuleRemoveS2CPacket;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

public final class NetworkSystem {

    private static final List<NetworkType<?>> TYPES = new ArrayList<>();
    private static final List<Dropped> DROPPED = new ArrayList<>();

    private NetworkSystem() {
    }

    static void clear() {
        DROPPED.clear();
    }

    public static <N extends NetworkModule> NetworkType<N> register(ModuleSystem modules, NetworkType<N> type) {
        modules.register(type.moduleType());
        type.assignIndex(TYPES.size());
        TYPES.add(type);
        return type;
    }

    public static List<NetworkType<?>> types() {
        return Collections.unmodifiableList(TYPES);
    }

    public static NetworkType<?> type(int index) {
        return index >= 0 && index < TYPES.size() ? TYPES.get(index) : null;
    }

    public static NetworkType<?> type(String id) {
        for (NetworkType<?> type : TYPES) {
            if (type.id().toString().equals(id)) {
                return type;
            }
        }
        return null;
    }

    public static <N extends NetworkModule> NetworkSpace<N> space(Level level, NetworkType<N> type) {
        return LevelAttachment.of(level).network(type);
    }

    public static void chunkSent(ServerPlayer player, ChunkPos chunk, Consumer<NetworkAttachment> sync) {
        long key = chunk.toLong();
        LevelAttachment.of(player.serverLevel()).forEachNetwork(space -> {
            for (NetworkAttachment attachment : space.attachments()) {
                if (attachment.id() >= 0 && attachment.chunks().contains(key) && attachment.addViewer(player)) {
                    sync.accept(attachment);
                }
            }
        });
    }

    public static void trackingStarted(NetworkAttachment attachment) {
        if (attachment.id() < 0 || !(attachment.level() instanceof ServerLevel level)) {
            return;
        }
        for (ServerPlayer player : level.players()) {
            if (!attachment.isViewer(player) && attachment.tracks(player, Long.MIN_VALUE) && attachment.addViewer(player)) {
                ModuleSyncSystem.syncTo(player, attachment);
            }
        }
    }

    public static void chunkDropped(ServerPlayer player, ChunkPos chunk) {
        DROPPED.add(new Dropped(player, chunk.toLong()));
    }

    public static void processDropped() {
        if (DROPPED.isEmpty()) {
            return;
        }
        List<Dropped> dropped = new ArrayList<>(DROPPED);
        DROPPED.clear();
        for (Dropped entry : dropped) {
            ServerPlayer player = entry.player();
            if (player.isRemoved()) {
                continue;
            }
            LevelAttachment.of(player.serverLevel()).forEachNetwork(space -> {
                for (NetworkAttachment attachment : space.attachments()) {
                    if (!attachment.isViewer(player) || !attachment.chunks().contains(entry.chunk()) || attachment.tracks(player, Long.MIN_VALUE)) {
                        continue;
                    }
                    attachment.removeViewer(player);
                    PacketTarget sink = PacketTarget.player(player);
                    attachment.modules().forEach(module -> sink.trySend(ModuleRemoveS2CPacket.of(module)));
                }
            });
        }
    }

    public static void forgetViewer(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            LevelAttachment.of(level).forEachNetwork(space -> space.attachments().forEach(attachment -> attachment.removeViewer(player)));
        }
    }

    public static void blockChanged(Level level, BlockPos pos) {
        LevelAttachment.of(level).forEachNetwork(space -> space.blockChanged(pos));
    }

    public static void chunkLoaded(LevelChunk chunk) {
        if (!chunk.getLevel().isClientSide()) {
            LevelAttachment.of(chunk.getLevel()).forEachNetwork(space -> space.chunkLoaded(chunk));
        }
    }

    public static void chunkUnloaded(LevelChunk chunk) {
        if (!chunk.getLevel().isClientSide()) {
            LevelAttachment.of(chunk.getLevel()).forEachNetwork(space -> space.chunkUnloaded(chunk));
        }
    }

    /**
     * Applies the block changes of the tick to every network graph.
     */
    public static void flush(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            LevelAttachment.of(level).forEachNetwork(NetworkSpace::flush);
        }
    }

    public static ListTag save(Level level, ListTag unknown) {
        ListTag list = unknown.copy();
        for (NetworkType<?> type : TYPES) {
            for (NetworkSpace.Saved saved : type.get(level).save()) {
                CompoundTag tag = new CompoundTag();
                tag.putString("type", type.id().toString());
                tag.putLong("x", saved.anchor().x());
                tag.putLong("y", saved.anchor().y());
                tag.putLong("z", saved.anchor().z());
                tag.putByteArray("data", saved.data());
                list.add(tag);
            }
        }
        return list;
    }

    public static ListTag load(Level level, ListTag list) {
        ListTag unknown = new ListTag();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag tag = list.getCompound(i);
            NetworkType<?> type = type(tag.getString("type"));
            if (type == null) {
                unknown.add(tag);
                continue;
            }
            SpatialPos anchor = new SpatialPos(tag.getLong("x"), tag.getLong("y"), tag.getLong("z"));
            type.get(level).load(new NetworkSpace.Saved(anchor, tag.getByteArray("data")));
        }
        return unknown;
    }

    public static void unload(Level level) {
        LevelAttachment.of(level).forEachNetwork(NetworkSpace::unload);
    }

    public static void forEach(Side side, Consumer<NetworkAttachment> action) {
        if (side == Side.CLIENT) {
            Level level = ClientLookup.level();
            if (level != null) {
                forEach(level, action);
            }
            return;
        }
        MinecraftServer server = WorldModuleSystem.server();
        if (side == Side.SERVER && server != null) {
            for (ServerLevel level : server.getAllLevels()) {
                forEach(level, action);
            }
        }
    }

    private static void forEach(Level level, Consumer<NetworkAttachment> action) {
        LevelAttachment.of(level).forEachNetwork(space -> space.attachments().forEach(action));
    }

    private record Dropped(ServerPlayer player, long chunk) {
    }
}
