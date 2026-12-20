package xyz.volcanobay.empiric.system;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.attachment.*;
import xyz.volcanobay.empiric.api.behavior.NetworkBehavior;
import xyz.volcanobay.empiric.api.network.NetworkAttachment;
import xyz.volcanobay.empiric.api.network.NetworkSpace;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.api.thing.BlockThingRoot;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.attachment.Attachment;
import xyz.volcanobay.empiric.core.attachment.ModuleAttachment;
import xyz.volcanobay.empiric.core.data.DataBuffer;
import xyz.volcanobay.empiric.core.data.DataContext;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.data.spec.ObjectSpec;
import xyz.volcanobay.empiric.core.module.*;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.data.EmpiricBuffers;
import xyz.volcanobay.empiric.networking.packet.ModuleRemoveS2CPacket;
import xyz.volcanobay.empiric.networking.packet.ModuleSyncC2SPacket;
import xyz.volcanobay.empiric.networking.packet.ModuleSyncS2CPacket;

import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Collection;
import java.util.Iterator;

public final class ModuleSyncSystem {

    private static final long WAIT_MILLIS = 5000;
    private static final int MAX_WAITING = 512;
    // Client packets for thing modules whose thing the client hasn't built yet, oldest first. Client thread only
    private static final ArrayDeque<Waiting> WAITING = new ArrayDeque<>();
    private static boolean replaying;

    private enum Applied {
        DONE,
        NO_THING,
        SKIPPED
    }

    private record Waiting(byte[] data, long time) {
    }

    private ModuleSyncSystem() {
    }

    public static void register() {
        EmpiricCore.modules().listen(ModuleEvents.DETACHED, (module, ignored) -> removed(module));
        EmpiricCore.modules().listen(ModuleEvents.UNLOADED, (module, ignored) -> TrackingSystem.forget(module));
        EmpiricCore.modules().listen(ModuleEvents.SYNCED, (module, ignored) -> {
            if (module instanceof BlockThingRoot root && root.side() == Side.CLIENT) {
                root.build();
            }
        });
    }

    /**
     * Applies a module sync packet's data to the module it points at on {@code side}, attaching it if needed. On a
     * client, a packet for a module of a thing the client hasn't built yet waits a few seconds and is applied when that
     * thing goes live, see {@link #replayWaiting()}.
     */
    public static void apply(byte[] data, Side side) {
        if (applyOnce(data, side) == Applied.NO_THING && side == Side.CLIENT) {
            // A thing's module packets can arrive before the root data the client builds the thing from
            if (WAITING.size() >= MAX_WAITING) {
                WAITING.pollFirst();
            }
            WAITING.addLast(new Waiting(data, System.currentTimeMillis()));
        }
    }

    /**
     * Applies the waiting packets whose things now exist on the client, in the order they came, and forgets ones older
     * than a few seconds. {@link ThingSystem#goLive} calls it on a client.
     */
    public static void replayWaiting() {
        if (WAITING.isEmpty() || replaying) {
            return;
        }
        replaying = true;
        try {
            long oldest = System.currentTimeMillis() - WAIT_MILLIS;
            Iterator<Waiting> waiting = WAITING.iterator();
            while (waiting.hasNext()) {
                Waiting next = waiting.next();
                if (next.time() < oldest || applyOnce(next.data(), Side.CLIENT) != Applied.NO_THING) {
                    waiting.remove();
                }
            }
        } finally {
            replaying = false;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Applied applyOnce(byte[] data, Side side) {
        ModuleSystem modules = EmpiricCore.modules();
        DataBuffer buffer = EmpiricBuffers.buffer(data);
        DataContext context = modules.specs().context(Encoding.PACKED);
        try {
            ModuleSystem.Target target = modules.readTarget(buffer, side, context);
            Attachment attachment = target.attachment();
            ModuleType type = target.type();
            if (attachment == null) {
                return type != null && type.attachmentType() == EmpiricAttachments.THING ? Applied.NO_THING : Applied.SKIPPED;
            }
            Module module = attachment.modules().get(type);
            if (module == null) {
                if (!type.isEnabled()) {
                    return Applied.SKIPPED;
                }
                module = modules.attach(attachment, type);
            }
            ObjectSpec spec = module.spec();
            BitSet fields;
            if (buffer.takeBoolean()) {
                spec.update(buffer, module.data(), context);
                fields = SyncedFields.full(spec).fields();
            } else {
                fields = spec.readDirty(buffer, module.data(), context);
            }
            modules.acceptRemote(module, fields);
            return Applied.DONE;
        } catch (RuntimeException e) {
            Empiric.LOGGER.error("Couldn't apply a module sync", e);
            return Applied.SKIPPED;
        }
    }

    private static void removed(Module<?> module) {
        TrackingSystem.forget(module);
        if (module.attachment().side() != Side.SERVER || !module.type().synced()) {
            return;
        }
        if (module.attachment() instanceof NetworkAttachment attachment && attachment.id() == NetworkSpace.RESTORING) {
            return;
        }
        PacketTarget sink = target(module);
        if (sink != null) {
            sink.trySend(ModuleRemoveS2CPacket.of(module));
        }
    }

    public static PacketTarget target(Module<?> module) {
        return rootAttachment(module) instanceof WorldAttachment world ? world.syncTarget() : null;
    }

    /**
     * The players that get a module, listed from the attachment it is on, or the one its parents are on. Null if that
     * attachment can't list them.
     */
    public static Collection<ServerPlayer> viewers(Module<?> module) {
        return rootAttachment(module) instanceof WorldAttachment world ? world.viewers() : null;
    }

    public static Attachment rootAttachment(Module<?> module) {
        Attachment attachment = module.attachment();
        while (attachment instanceof ModuleAttachment child) {
            attachment = child.parent().attachment();
        }
        return attachment;
    }

    private static void markUnsaved(Module<?> module) {
        if (!module.type().persists()) {
            return;
        }
        Attachment attachment = rootAttachment(module);
        if (attachment instanceof ChunkAttachment chunk) {
            chunk.chunk().setUnsaved(true);
        } else if (attachment instanceof SpatialAttachment spatial && spatial.level() != null) {
            spatial.level().getChunkAt(spatial.blockPos()).setUnsaved(true);
        }
    }

    public static void flush() {
        EmpiricCore.modules().flushDirty(Side.SERVER, (module, dirty) -> {
            markUnsaved(module);
            if (!module.type().synced()) {
                return;
            }
            if (TrackingSystem.isTracked(module)) {
                TrackingSystem.flush(module, dirty);
                return;
            }
            PacketTarget sink = target(module);
            if (sink != null) {
                for (ModuleSyncS2CPacket packet : ModuleSyncS2CPacket.dirty(module, dirty)) {
                    sink.trySend(packet);
                }
            }
        });
    }

    public static void flushClient() {
        EmpiricCore.modules().flushDirty(Side.CLIENT, (module, dirty) -> {
            if (module.type().synced()) {
                PacketTarget.server().send(ModuleSyncC2SPacket.of(module, dirty));
            }
        });
    }

    public static void syncTo(ServerPlayer player, Attachment attachment) {
        if (!attachment.modules().hasModules()) {
            return;
        }
        PacketTarget sink = PacketTarget.player(player);
        attachment.modules().forEach(module -> syncModule(player, sink, module));
    }

    private static void syncModule(ServerPlayer player, PacketTarget sink, Module<?> module) {
        if (module.type().synced()) {
            if (TrackingSystem.isTracked(module)) {
                TrackingSystem.start(module, player);
            } else {
                for (ModuleSyncS2CPacket packet : ModuleSyncS2CPacket.full(module)) {
                    sink.trySend(packet);
                }
                if (module instanceof NetworkBehavior network) {
                    network.onTracked(sink);
                }
            }
        }
        if (module.hasChildren()) {
            module.children().modules().forEach(child -> syncModule(player, sink, child));
        }
    }

    public static void playerJoined(ServerPlayer player) {
        if (!DataSyncSystem.syncTo(PacketTarget.player(player)) || !DebugSubscriptionSystem.syncTo(player)) {
            Empiric.LOGGER.debug("{} can't receive Empiric packets, skipping its sync", player.getGameProfile().getName());
            return;
        }
        playerReady(player);
    }

    public static void playerReady(ServerPlayer player) {
        NetworkSystem.forgetViewer(player);
        NetworkOverlaySystem.playerReady(player);
        syncTo(player, ServerAttachment.of(Side.SERVER));
        syncTo(player, LevelAttachment.of(player.serverLevel()));
        EntityAttachment self = EntityAttachment.of(player);
        if (self.thingRoot() != null) {
            self.thingRoot().sendTo(player);
        }
        syncTo(player, self);
        syncHeld(player, player);
    }

    public static void entityTracked(ServerPlayer player, Entity entity) {
        EntityAttachment attachment = EntityAttachment.of(entity);
        attachment.seen().add(player);
        if (attachment.thingRoot() != null) {
            attachment.thingRoot().sendTo(player);
        }
        syncTo(player, attachment);
        if (entity instanceof Player holder) {
            syncHeld(player, holder);
        }
    }

    // A held thing's live modules only reach players who were watching when they changed, and its stack copy can be
    // stale, so a new watcher is sent them in full
    private static void syncHeld(ServerPlayer player, Player holder) {
        for (InteractionHand hand : InteractionHand.values()) {
            Thing held = HeldThings.get(holder, hand);
            if (held != null) {
                ThingSystem.forEachSyncable(held, thing -> syncTo(player, thing));
            }
        }
    }

    public static void entityUntracked(ServerPlayer player, Entity entity) {
        EntityAttachment.of(entity).seen().remove(player);
    }

    public static void chunkSent(ServerPlayer player, LevelChunk chunk) {
        ChunkAttachment chunkAttachment = ChunkAttachment.of(chunk);
        if (chunkAttachment.isActive()) {
            syncTo(player, chunkAttachment);
            for (SpatialModuleStore<?> store : SpatialModuleStore.stores()) {
                store.forEachIn(chunkAttachment, spatial -> {
                    syncTo(player, spatial);
                    syncBlockThings(player, spatial);
                });
            }
        }
        NetworkSystem.chunkSent(player, chunk.getPos(), attachment -> syncTo(player, attachment));
        for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
            BlockEntityAttachment attachment = BlockEntityAttachment.of(blockEntity);
            if (attachment.isActive()) {
                syncTo(player, attachment);
            }
        }
        ThingSystem.chunkSent(player, chunk, attachment -> syncTo(player, attachment));
    }

    // The modules of the things in a block thing's tree, after the root that carries the tree's shape, like held and
    // body things get when they come into view
    private static void syncBlockThings(ServerPlayer player, Attachment attachment) {
        if (!(attachment instanceof BlockAttachment block) || !BlockThingRoot.TYPE.isEnabled()) {
            return;
        }
        BlockThingRoot root = BlockThingRoot.TYPE.get(block);
        Thing top = root == null ? null : root.thing();
        if (top != null) {
            ThingSystem.forEachSyncable(top, thing -> syncTo(player, thing));
        }
    }
}
