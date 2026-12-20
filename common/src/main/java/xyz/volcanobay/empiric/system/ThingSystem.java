package xyz.volcanobay.empiric.system;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.event.EmpiricEvents;
import xyz.volcanobay.empiric.api.move.BlockCarrier;
import xyz.volcanobay.empiric.api.move.BlockMove;
import xyz.volcanobay.empiric.api.event.ThingEvents;
import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.api.part.PartOctEntity;
import xyz.volcanobay.empiric.api.part.Piece;
import xyz.volcanobay.empiric.api.part.module.PortSpec;
import xyz.volcanobay.empiric.api.thing.BlockThings;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingDocks;
import xyz.volcanobay.empiric.api.thing.ThingPorts;
import xyz.volcanobay.empiric.api.thing.ThingRoot;
import xyz.volcanobay.empiric.api.thing.Things;
import xyz.volcanobay.empiric.client.ClientLookup;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.registry.Register;
import xyz.volcanobay.empiric.oct.FullOctBlockEntity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

public final class ThingSystem {

    private static final List<Map<UUID, Thing>> INDEX = List.of(new HashMap<>(), new HashMap<>());
    private static final Set<Thing> FRESH = Collections.newSetFromMap(new IdentityHashMap<>());
    // Grid things whose blocks are being copied somewhere else. The old block's removal leaves them alone
    private static final Set<Thing> CARRIED = Collections.newSetFromMap(new IdentityHashMap<>());
    // Ids of carried things whose copy wasn't live yet when the move finished, told they moved once it is
    private static final Set<UUID> ARRIVING = new HashSet<>();
    private static boolean refreshing;

    /**
     * Keeps grid things whole when their blocks move, such as when Sable assembles them into a sub-level. Before the
     * move they go dormant, so their modules are in the block's saved data and their ids are free for the copy, and the
     * old block doesn't drop them. After it they raise {@link ThingEvents.PortsMoved} with {@code MOVED} where they
     * arrived.
     */
    @Register("things")
    public static final BlockCarrier<List<Thing>> CARRIER = BlockCarrier.of(ThingSystem::carry, ThingSystem::carried);

    private ThingSystem() {
    }

    public static @Nullable Thing find(Side side, UUID id) {
        if (side == Side.NONE) {
            return null;
        }
        Thing thing = INDEX.get(side.ordinal()).get(id);
        if (thing == null && side == Side.CLIENT && !refreshing) {
            thing = refreshHeld(id);
        }
        return thing;
    }

    /**
     * A thing a module sync names may be held by a player whose stack arrived this tick, before the client's held
     * things were brought up to date, so that is done now.
     */
    private static @Nullable Thing refreshHeld(UUID id) {
        Level level = ClientLookup.level();
        if (level == null) {
            return null;
        }
        refreshing = true;
        try {
            HeldThings.tick(Side.CLIENT, level.players());
        } finally {
            refreshing = false;
        }
        return INDEX.get(Side.CLIENT.ordinal()).get(id);
    }

    public static List<Thing> loaded(Side side) {
        if (side == Side.NONE) {
            return List.of();
        }
        return new ArrayList<>(INDEX.get(side.ordinal()).values());
    }

    public static void clear(Side side) {
        HeldThings.clear(side);
        Things.invalidateViews();
        INDEX.get(side.ordinal()).clear();
        if (side == Side.SERVER) {
            FRESH.clear();
            CARRIED.clear();
            ARRIVING.clear();
        }
    }

    /**
     * @return The id, or a new one if a live thing already has it on the server
     */
    public static UUID claim(Side side, UUID id) {
        if (side == Side.SERVER && INDEX.get(side.ordinal()).containsKey(id)) {
            return UUID.randomUUID();
        }
        return id;
    }

    public static void goLive(Thing top, ThingRoot root) {
        if (top.parent() == null) {
            top.setRoot(root);
        }
        Side side = root.level().isClientSide ? Side.CLIENT : Side.SERVER;
        Map<UUID, Thing> index = INDEX.get(side.ordinal());
        for (Thing thing : flatten(top)) {
            if (thing.isLive()) {
                continue;
            }
            index.put(thing.id(), thing);
            thing.setLive(true);
            byte[] pending = thing.pending();
            thing.setPending(null);
            WorldModuleSystem.withLevel(root.level(), () -> {
                if (pending != null && side == Side.SERVER) {
                    WorldModuleSystem.decode(thing, pending);
                }
                EmpiricCore.modules().applyRules(thing);
                if (side == Side.SERVER) {
                    GraphBehaviors.started(thing);
                }
                return null;
            });
            if (side == Side.SERVER && thing.hasModules()) {
                FRESH.add(thing);
            }
        }
        if (side == Side.SERVER && !ARRIVING.isEmpty() && ARRIVING.remove(top.id())) {
            portsMoved(top, ThingEvents.PortsMoved.Cause.MOVED);
        }
        if (side == Side.CLIENT) {
            ModuleSyncSystem.replayWaiting();
        }
    }

    /**
     * Sends the modules of things that went live this tick to the players watching them. It runs after the module flush,
     * so the root's new shape reaches the client first and the client has built the thing by then. A thing that moved
     * keeps its id, so a sync sent before the shape would land on the client's old copy of it.
     */
    public static void syncFresh() {
        if (FRESH.isEmpty()) {
            return;
        }
        List<Thing> fresh = new ArrayList<>(FRESH);
        FRESH.clear();
        for (Thing thing : fresh) {
            Collection<ServerPlayer> viewers = thing.isLive() ? thing.viewers() : null;
            if (viewers == null) {
                continue;
            }
            for (ServerPlayer player : viewers) {
                ModuleSyncSystem.syncTo(player, thing);
            }
        }
    }

    public static void goDormant(Thing top) {
        for (Thing thing : flatten(top)) {
            if (!thing.isLive()) {
                continue;
            }
            Side side = thing.side();
            if (thing.hasModules()) {
                if (side == Side.SERVER) {
                    thing.setPending(WorldModuleSystem.encodeAll(thing, ModuleType::persists));
                }
                EmpiricCore.modules().unload(thing);
            }
            remove(thing, side);
        }
        top.setRoot(null);
    }

    public static void destroy(Thing top) {
        destroy(top, true);
    }

    /**
     * @param announce Whether live things on the server with ports get {@link ThingEvents.PortsMoved} with
     *                 {@code DESTROYED} first, which packing turns off since it announced itself
     */
    public static void destroy(Thing top, boolean announce) {
        if (announce && top.isLive() && top.side() == Side.SERVER) {
            portsMoved(top, ThingEvents.PortsMoved.Cause.DESTROYED);
        }
        ThingDocks.undockAll(top);
        for (Thing thing : flatten(top)) {
            Side side = thing.side();
            if (thing.hasModules()) {
                EmpiricCore.modules().detachAll(thing);
                thing.modules().clearDormant();
            }
            thing.setPending(null);
            remove(thing, side);
        }
        top.setRoot(null);
    }

    public static void release(Thing top) {
        removeAll(top);
    }

    public static void tick(Thing top) {
        if (top.children().isEmpty()) {
            ticked(top);
            return;
        }
        for (Thing thing : flatten(top)) {
            ticked(thing);
        }
    }

    public static void forEachSyncable(Thing top, Consumer<Thing> action) {
        for (Thing thing : flatten(top)) {
            if (thing.isLive() && thing.hasModules()) {
                action.accept(thing);
            }
        }
    }

    public static void chunkSent(ServerPlayer player, LevelChunk chunk, Consumer<Thing> sync) {
        if (INDEX.get(Side.SERVER.ordinal()).isEmpty()) {
            return;
        }
        for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
            if (!(blockEntity instanceof FullOctBlockEntity full)) {
                continue;
            }
            for (int octant = 0; octant < 8; octant++) {
                if (!(full.getOctEntity(octant) instanceof PartOctEntity entity)) {
                    continue;
                }
                for (Piece piece : entity.pieces()) {
                    syncLive(piece.thing, sync);
                }
            }
        }
    }

    private static void syncLive(Thing thing, Consumer<Thing> sync) {
        if (thing.isLive() && thing.hasModules()) {
            sync.accept(thing);
        }
        List<Thing> children = thing.children();
        for (int i = children.size() - 1; i >= 0; i--) {
            syncLive(children.get(i), sync);
        }
    }

    private static void removeAll(Thing thing) {
        remove(thing, thing.side());
        List<Thing> children = thing.children();
        for (int i = children.size() - 1; i >= 0; i--) {
            removeAll(children.get(i));
        }
    }

    private static void ticked(Thing thing) {
        if (!thing.hasModules()) {
            return;
        }
        if (thing.type().ticks()) {
            EmpiricEvents.raise(thing, new ThingEvents.Ticked(thing));
        }
    }

    /**
     * Raises {@link ThingEvents.PortsMoved} on the thing and each of its descendants that has ports and modules.
     */
    public static void portsMoved(Thing top, ThingEvents.PortsMoved.Cause cause) {
        for (Thing thing : flatten(top)) {
            if (!thing.hasModules()) {
                continue;
            }
            List<PortSpec> ports = ThingPorts.all(thing.type());
            if (!ports.isEmpty()) {
                EmpiricEvents.raise(thing, new ThingEvents.PortsMoved(thing, ports, cause));
            }
        }
    }

    /**
     * @return Whether the thing's block is being copied to a new place, so removing the old block mustn't drop it
     */
    public static boolean isCarried(Thing thing) {
        return CARRIED.contains(thing);
    }

    private static @Nullable List<Thing> carry(Level level, Set<BlockPos> blocks) {
        if (level.isClientSide) {
            return null;
        }
        List<Thing> carried = new ArrayList<>();
        for (BlockPos pos : blocks) {
            Thing block = BlockThings.find(level, pos);
            if (block != null) {
                goDormant(block);
                CARRIED.add(block);
                carried.add(block);
            }
            if (!(level.getBlockEntity(pos) instanceof FullOctBlockEntity full)) {
                continue;
            }
            for (int octant = 0; octant < 8; octant++) {
                if (!(full.getOctEntity(octant) instanceof PartOctEntity entity)) {
                    continue;
                }
                for (Piece piece : entity.pieces()) {
                    goDormant(piece.thing);
                    CARRIED.add(piece.thing);
                    carried.add(piece.thing);
                }
            }
        }
        return carried.isEmpty() ? null : carried;
    }

    private static void carried(BlockMove move, List<Thing> carried) {
        for (Thing old : carried) {
            CARRIED.remove(old);
            Thing arrived = INDEX.get(Side.SERVER.ordinal()).get(old.id());
            if (arrived != null && arrived != old && arrived.isLive()) {
                portsMoved(arrived, ThingEvents.PortsMoved.Cause.MOVED);
            } else {
                ARRIVING.add(old.id());
            }
        }
    }

    private static void remove(Thing thing, Side side) {
        for (Map<UUID, Thing> index : INDEX) {
            if (side != Side.NONE && index != INDEX.get(side.ordinal())) {
                continue;
            }
            if (index.get(thing.id()) == thing) {
                index.remove(thing.id());
            }
        }
        thing.setLive(false);
    }

    private static List<Thing> flatten(Thing top) {
        if (top.children().isEmpty()) {
            return List.of(top);
        }
        List<Thing> things = new ArrayList<>();
        Deque<Thing> pending = new ArrayDeque<>();
        pending.push(top);
        while (!pending.isEmpty()) {
            Thing thing = pending.pop();
            things.add(thing);
            for (Thing child : thing.children()) {
                pending.push(child);
            }
        }
        return things;
    }
}
