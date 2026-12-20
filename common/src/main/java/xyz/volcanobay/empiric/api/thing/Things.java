package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.event.EmpiricEvents;
import xyz.volcanobay.empiric.api.event.ThingEvents;
import xyz.volcanobay.empiric.api.part.PartItem;
import xyz.volcanobay.empiric.api.part.PartOctEntity;
import xyz.volcanobay.empiric.api.part.Piece;
import xyz.volcanobay.empiric.api.part.Spot;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.module.HoldMode;
import xyz.volcanobay.empiric.api.part.module.RackUnits;
import xyz.volcanobay.empiric.api.part.module.SlotKind;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.client.ClientLookup;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.registry.EmpiricDataComponents;
import xyz.volcanobay.empiric.system.ThingSystem;
import xyz.volcanobay.empiric.system.WorldModuleSystem;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Finding things, and turning them into item stacks and back.
 */
public final class Things {

    // How deep the current thread is in move, so the inner links and removals don't announce their ports.
    private static final ThreadLocal<int[]> MOVING = ThreadLocal.withInitial(() -> new int[1]);

    private static final ThreadLocal<int[]> FILLING = ThreadLocal.withInitial(() -> new int[1]);
    private static final int MAX_FILL_DEPTH = 8;

    private static final int MAX_VIEWS = 64;
    private static final Map<ViewKey, Thing> VIEWS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<ViewKey, Thing> eldest) {
            return size() > MAX_VIEWS;
        }
    };

    private static final Map<IdentityKey, Thing> RECENT_VIEWS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<IdentityKey, Thing> eldest) {
            return size() > MAX_VIEWS;
        }
    };

    private record ViewKey(PartType type, CompoundTag tag) {
    }

    private record IdentityKey(PartType type, CompoundTag tag) {

        @Override
        public boolean equals(Object other) {
            return other instanceof IdentityKey key && key.type == type && key.tag == tag;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(tag) * 31 + type.hashCode();
        }
    }

    private static final int MAX_TAG_BYTES = 65536;
    private static final double EPSILON = 1.0E-3;

    private Things() {
    }

    /**
     * @return The live thing with the id in the level's side, or null
     */
    public static @Nullable Thing find(Level level, UUID id) {
        return ThingSystem.find(level.isClientSide ? Side.CLIENT : Side.SERVER, id);
    }

    /**
     * The state of the thing a stack of a part item stands for, without taking it out of the stack. If a live thing on
     * the level's side has the id the stack carries, that thing is returned. Otherwise the result is a detached copy
     * decoded from the stack's saved thing state, which is shared by every stack with the same state. Treat it as
     * read-only and don't keep it. It isn't live, it has no level, and it doesn't follow later changes to the stack. Its
     * count is the one the state saved rather than the stack's count.
     * <p>
     * A stack of a part item that carries no state gives a detached thing with no modules.
     *
     * @param level decides which side's live things are searched, may be null to only decode
     * @return The thing, or null if the stack isn't of a part item
     */
    public static @Nullable Thing view(ItemStack stack, @Nullable Level level) {
        if (!(stack.getItem() instanceof PartItem item)) {
            return null;
        }
        CompoundTag tag = stack.get(EmpiricDataComponents.THING.get());
        if (tag != null && level != null && tag.hasUUID("id")) {
            Thing live = find(level, tag.getUUID("id"));
            if (live != null) {
                return live;
            }
        }
        PartType type = item.type();
        CompoundTag state = tag == null ? new CompoundTag() : tag;
        IdentityKey recentKey = tag == null ? null : new IdentityKey(type, tag);
        ViewKey key = new ViewKey(type, state);
        synchronized (VIEWS) {
            if (recentKey != null) {
                Thing recent = RECENT_VIEWS.get(recentKey);
                if (recent != null) {
                    return recent;
                }
            }
            Thing cached = VIEWS.get(key);
            if (cached != null) {
                if (recentKey != null) {
                    RECENT_VIEWS.put(recentKey, cached);
                }
                return cached;
            }
        }
        HolderLookup.Provider registries = level == null ? serverRegistries() : level.registryAccess();
        Thing thing = new Thing(state.hasUUID("id") ? state.getUUID("id") : UUID.randomUUID(), type, type.newStack());
        ThingCodec.read(state, thing, Side.SERVER, registries == null ? RegistryAccess.EMPTY : registries);
        decodeModules(thing);
        if (registries != null) {
            synchronized (VIEWS) {
                VIEWS.put(new ViewKey(type, state.copy()), thing);
                if (recentKey != null) {
                    RECENT_VIEWS.put(recentKey, thing);
                }
            }
        }
        return thing;
    }

    /**
     * Forgets the things {@link #view} decoded. It is called when a world is left, and a mod can call it when module
     * data it decodes changes.
     */
    public static void invalidateViews() {
        synchronized (VIEWS) {
            VIEWS.clear();
            RECENT_VIEWS.clear();
        }
    }

    private static void decodeModules(Thing top) {
        Deque<Thing> pending = new ArrayDeque<>();
        pending.push(top);
        while (!pending.isEmpty()) {
            Thing thing = pending.pop();
            byte[] bytes = thing.pending();
            thing.setPending(null);
            if (bytes != null) {
                WorldModuleSystem.decode(thing, bytes);
            }
            for (Thing child : thing.children()) {
                pending.push(child);
            }
        }
    }

    /**
     * Turns the thing into an item stack and removes it from the world. The stack carries the thing's modules and
     * children in its {@code empiric:thing} component, and has none if the thing is plain. The thing is destroyed, so
     * don't use it afterwards.
     *
     * @return The stack to give out, empty if the thing's type has no item
     */
    public static ItemStack pack(Thing thing) {
        ThingSystem.portsMoved(thing, ThingEvents.PortsMoved.Cause.PACKED);
        ThingDocks.undockAll(thing);
        ItemStack stack = thing.stack().copyWithCount(thing.count());
        if (!stack.isEmpty()) {
            snapshot(thing, stack);
        }
        ThingSystem.destroy(thing, false);
        return stack;
    }

    /**
     * Writes the thing's state into the {@code empiric:thing} component of a stack, leaving the thing where it is. A
     * plain thing writes nothing, unless the stack already carries one, which then gets the thing's id alone. The
     * component is only set when it changes.
     */
    public static void snapshot(Thing thing, ItemStack stack) {
        boolean carries = thing.hasModules() || thing.pending() != null || !thing.children().isEmpty();
        CompoundTag old = stack.get(EmpiricDataComponents.THING.get());
        if (!carries && old == null) {
            return;
        }
        CompoundTag tag = carries ? ThingCodec.write(thing, registries(thing.level() == null ? Side.SERVER : thing.side())) : new CompoundTag();
        tag.putUUID("id", thing.id());
        if (tag.sizeInBytes() > MAX_TAG_BYTES) {
            Empiric.LOGGER.warn("{} is too big to keep its state in an item, keeping only its id", thing);
            tag = new CompoundTag();
            tag.putUUID("id", thing.id());
        }
        if (!tag.equals(old)) {
            stack.set(EmpiricDataComponents.THING.get(), tag);
        }
    }

    /**
     * Builds a thing that is not in the world yet from a stack of a part item. A stack that carries a thing keeps its
     * id unless a live thing has it, and then the new thing gets a fresh one. Its modules load when it goes live.
     */
    public static Thing unpack(ItemStack stack, Side side) {
        if (!(stack.getItem() instanceof PartItem item)) {
            throw new IllegalArgumentException(stack.getItem() + " isn't a part item");
        }
        PartType type = item.type();
        CompoundTag tag = stack.get(EmpiricDataComponents.THING.get());
        ItemStack plain = stack.copyWithCount(1);
        plain.remove(EmpiricDataComponents.THING.get());
        UUID id = tag != null && tag.hasUUID("id") ? tag.getUUID("id") : UUID.randomUUID();
        Thing thing = new Thing(ThingSystem.claim(side, id), type, plain);
        if (tag != null) {
            ThingCodec.read(tag, thing, side, registries(side));
        } else if (side == Side.SERVER) {
            fill(thing);
        }
        thing.setCount(stack.getCount());
        return thing;
    }

    static void fill(Thing thing) {
        int[] depth = FILLING.get();
        if (depth[0] >= MAX_FILL_DEPTH) {
            Empiric.LOGGER.warn("{} fills its slots too deep, stopping", thing.type().id());
            return;
        }
        depth[0]++;
        try {
            for (SlotSpec spec : ThingSlots.all(thing.type())) {
                if (!spec.fill.isEmpty()) {
                    fillSlot(thing, spec);
                }
            }
        } finally {
            depth[0]--;
        }
    }

    private static void fillSlot(Thing thing, SlotSpec spec) {
        ResourceLocation id = ResourceLocation.tryParse(spec.fill);
        Item item = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (!(item instanceof PartItem)) {
            Empiric.LOGGER.warn("Slot {} of {} is filled with {}, which isn't a part item", spec.id, thing.type().id(), spec.fill);
            return;
        }
        Thing child = unpack(new ItemStack(item), Side.SERVER);
        if (!insert(thing, child, spec.id, Pose.IDENTITY)) {
            Empiric.LOGGER.warn("Slot {} of {} couldn't take {}", spec.id, thing.type().id(), spec.fill);
        }
    }

    /**
     * Why something is being taken out of a slot.
     */
    public enum RemoveReason {
        PLAYER,
        SYSTEM,
        FORCED
    }

    /**
     * @return Whether the child could be put into the slot of the parent at the pose. That takes a described slot that
     * accepts the child, a child that is not in the world or another thing, room for it, and no module of the parent
     * cancelling {@link ThingEvents.Inserting}.
     */
    public static boolean canInsert(Thing parent, Thing child, String slot, Pose pose) {
        return child.parent() == null && child.root() == null && canHold(parent, child, slot, pose);
    }

    /**
     * {@link #canInsert} without asking that the child be free, for a child that is about to move there.
     */
    static boolean canHold(Thing parent, Thing child, String slot, Pose pose) {
        SlotSpec spec = ThingSlots.get(parent.type(), slot);
        if (spec == null || !accepts(spec, child)) {
            return false;
        }
        for (Thing ancestor = parent; ancestor != null; ancestor = ancestor.parent()) {
            if (ancestor == child) {
                return false;
            }
        }
        List<Thing> others = new ArrayList<>(parent.children(slot));
        others.remove(child);
        if (spec.capacity > 0 && others.size() >= spec.capacity) {
            return false;
        }
        if (!fits(spec, child, pose, others)) {
            return false;
        }
        if (parent.hasModules()) {
            return !EmpiricEvents.raise(parent, new ThingEvents.Inserting(parent, child, slot, pose)).isCancelled();
        }
        return true;
    }

    /**
     * Puts the child into the slot of the parent if {@link #canInsert} allows it. If the parent is in the world, the
     * child is too afterwards.
     *
     * @return Whether it was put in
     */
    public static boolean insert(Thing parent, Thing child, String slot, Pose pose) {
        if (!canInsert(parent, child, slot, pose)) {
            return false;
        }
        link(parent, child, slot, pose);
        return true;
    }

    static void link(Thing parent, Thing child, String slot, Pose pose) {
        child.link(parent, slot, pose);
        if (parent.hasModules()) {
            EmpiricEvents.raise(parent, new ThingEvents.ChildAdded(parent, child, slot));
        }
        boolean hadModules = child.hasModules();
        if (hadModules) {
            EmpiricEvents.raise(child, new ThingEvents.ParentChanged(child, null, parent));
        }
        ThingRoot root = parent.root();
        if (root != null && parent.isLive()) {
            ThingSystem.goLive(child, root);
        }
        // A thing fresh from a stack only gets its modules by going live, so it hears of its parent then
        if (!hadModules && child.hasModules()) {
            EmpiricEvents.raise(child, new ThingEvents.ParentChanged(child, null, parent));
        }
        changed(root);
        if (MOVING.get()[0] == 0) {
            ThingSystem.portsMoved(child, ThingEvents.PortsMoved.Cause.MOVED);
        }
    }

    /**
     * Takes the child out of the slot it is in. The slot's hold decides who can, and the parent's modules can cancel
     * it unless it is forced. The child's modules stay, so the caller can put it somewhere else or pack it.
     *
     * @return Whether it was taken out
     */
    public static boolean remove(Thing child, RemoveReason reason) {
        Thing parent = child.parent();
        if (parent == null) {
            return false;
        }
        if (!lets(child.slotSpec(), reason)) {
            return false;
        }
        String slot = child.slot();
        if (reason != RemoveReason.FORCED && parent.hasModules()) {
            if (EmpiricEvents.raise(parent, new ThingEvents.Removing(parent, child, slot, reason)).isCancelled()) {
                return false;
            }
        }
        ThingRoot root = parent.root();
        ThingSystem.release(child);
        child.unlink();
        if (parent.hasModules()) {
            EmpiricEvents.raise(parent, new ThingEvents.ChildRemoved(parent, child, slot));
        }
        if (child.hasModules()) {
            EmpiricEvents.raise(child, new ThingEvents.ParentChanged(child, parent, null));
        }
        changed(root);
        if (MOVING.get()[0] == 0) {
            ThingSystem.portsMoved(child, ThingEvents.PortsMoved.Cause.MOVED);
        }
        return true;
    }

    static boolean lets(@Nullable SlotSpec spec, RemoveReason reason) {
        if (spec == null || reason == RemoveReason.FORCED) {
            return true;
        }
        return spec.hold != HoldMode.LOCKED && !(spec.hold == HoldMode.LATCHED && reason == RemoveReason.PLAYER);
    }

    /**
     * @return Where the thing is now, or null if it is not in the world
     */
    public static @Nullable ThingPlace where(Thing thing) {
        if (thing.parent() != null) {
            return new ThingPlace.InSlot(thing.parent(), thing.slot(), thing.pose());
        }
        ThingRoot root = thing.root();
        if (root instanceof EntityThingRoot body) {
            String point = body.slotOf(thing);
            return point == null ? null : new ThingPlace.OnBody(body.entity(), point, thing.pose());
        }
        if (root instanceof HandRoot hand) {
            return new ThingPlace.InHand(hand.player(), hand.hand());
        }
        if (root instanceof BlockThingRoot block) {
            return new ThingPlace.AsBlock(block.level(), block.pos());
        }
        if (root instanceof PartOctEntity grid) {
            Piece piece = grid.find(thing.id());
            return piece == null || grid.level() == null ? null : new ThingPlace.InGrid(grid.level(), piece.spot(grid.pos()));
        }
        return null;
    }

    /**
     * Moves a thing from where it is to another place in one step, keeping the same object, id, modules and children.
     * It is checked first that the thing may leave and that the place takes it, and if putting it there fails anyway,
     * it goes back where it was. It is never copied or lost. A thing held in a hand moves only if its stack is one.
     *
     * @param reason Who moves it, which the hold of the slot or point it leaves decides on
     * @return Whether it moved
     */
    public static boolean move(Thing thing, ThingPlace to, RemoveReason reason) {
        int[] moving = MOVING.get();
        moving[0]++;
        boolean moved;
        try {
            moved = moveNow(thing, to, reason);
        } finally {
            moving[0]--;
        }
        if (moved && moving[0] == 0) {
            ThingSystem.portsMoved(thing, ThingEvents.PortsMoved.Cause.MOVED);
        }
        return moved;
    }

    private static boolean moveNow(Thing thing, ThingPlace to, RemoveReason reason) {
        if (!canMove(thing, to, reason)) {
            return false;
        }
        ThingPlace from = where(thing);
        Level level = to.level();
        if (!from.leave(thing, reason)) {
            return false;
        }
        if (to.put(thing, false)) {
            return true;
        }
        if (!from.put(thing, true)) {
            Empiric.LOGGER.error("{} couldn't go back after a failed move, dropping it", thing);
            if (level.isClientSide) {
                ThingSystem.destroy(thing);
            } else {
                ThingDrops.drop(level, Vec3.atCenterOf(from.anchor() == null ? BlockPos.ZERO : from.anchor()), thing);
            }
        }
        return false;
    }

    /**
     * @return Whether {@link #move} would move the thing there now, short of a module cancelling it
     */
    public static boolean canMove(Thing thing, ThingPlace to, RemoveReason reason) {
        ThingPlace from = where(thing);
        Level level = to.level();
        return from != null && level != null && level == thing.level() && from.mayLeave(thing, reason) && to.takes(thing);
    }

    private static void changed(@Nullable ThingRoot root) {
        if (root != null && !root.level().isClientSide) {
            root.changed();
        }
    }

    static boolean accepts(SlotSpec spec, Thing child) {
        return ThingAttachments.accepts(spec, child.type(), child.stack());
    }

    static boolean fits(SlotSpec spec, Thing child, Pose pose, List<Thing> others) {
        if (spec.kind == SlotKind.SOCKET) {
            return true;
        }
        if (spec.stack) {
            others = List.of();
        }
        if (spec.unitHeight > 0) {
            int start = unitStart(spec, pose);
            int end = start + units(child);
            if (start < 0 || end > (int) Math.floor(spec.height / spec.unitHeight)) {
                return false;
            }
            for (Thing other : others) {
                int otherStart = unitStart(spec, other.pose());
                if (start < otherStart + units(other) && otherStart < end) {
                    return false;
                }
            }
            return true;
        }
        AABB box = boxOf(child, pose);
        if (box.minX < -EPSILON || box.minZ < -EPSILON || box.maxX > spec.width + EPSILON || box.maxZ > spec.depth + EPSILON) {
            return false;
        }
        if (spec.kind == SlotKind.SURFACE) {
            if (Math.abs(box.minY) > EPSILON) {
                return false;
            }
        } else if (box.minY < -EPSILON || box.maxY > spec.height + EPSILON) {
            return false;
        }
        AABB shrunk = box.deflate(EPSILON);
        for (Thing other : others) {
            if (shrunk.intersects(boxOf(other, other.pose()).deflate(EPSILON))) {
                return false;
            }
        }
        return true;
    }

    private static int unitStart(SlotSpec spec, Pose pose) {
        return Math.round(pose.position().y() / spec.unitHeight);
    }

    private static int units(Thing thing) {
        RackUnits units = PartModules.RACK_UNITS.get(thing.type());
        return units == null ? 1 : Math.max(1, units.units);
    }

    private static AABB boxOf(Thing thing, Pose pose) {
        Matrix4f matrix = pose.matrix();
        Vector3f corner = new Vector3f();
        AABB bounds = null;
        for (int i = 0; i < 8; i++) {
            matrix.transformPosition((i & 1) == 0 ? 0 : thing.type().width(), (i & 2) == 0 ? 0 : thing.boxHeight(),
                    (i & 4) == 0 ? 0 : thing.type().depth(), corner);
            AABB point = new AABB(corner.x, corner.y, corner.z, corner.x, corner.y, corner.z);
            bounds = bounds == null ? point : bounds.minmax(point);
        }
        return bounds;
    }

    /**
     * Runs the writer with {@link #save} leaving out the saved module bytes, which is what packets to clients carry.
     */
    public static <T> T forSync(Supplier<T> writer) {
        return ThingCodec.forSync(writer);
    }

    /**
     * Writes the state of a thing and its children, which is what a part saves with it.
     */
    public static CompoundTag save(Thing thing, HolderLookup.Provider registries) {
        return ThingCodec.write(thing, registries);
    }

    /**
     * Reads what {@link #save} wrote onto a thing, keeping the children it already has where their ids match.
     */
    public static void load(CompoundTag tag, Thing thing, Side side, HolderLookup.Provider registries) {
        ThingCodec.read(tag, thing, side, registries);
    }

    /**
     * Writes a top-level thing with its id, type and stack, for a root to save. Root-specific keys can be added to the
     * tag afterwards.
     */
    public static void writeTop(Thing thing, CompoundTag tag, HolderLookup.Provider registries) {
        ThingCodec.writeTop(thing, tag, registries);
    }

    /**
     * Reads what {@link #writeTop} wrote into a thing, which is the one {@code existing} gives for the saved id if
     * there is one, or a new one. The thing is not put in a root.
     *
     * @param existing Finds a thing the root already has by id, or returns null
     * @return The thing, or null if the saved type is unknown or the id is missing
     */
    public static @Nullable Thing readTop(CompoundTag tag, Side side, HolderLookup.Provider registries, Function<UUID, @Nullable Thing> existing) {
        return ThingCodec.readTop(tag, side, registries, existing);
    }

    private static @Nullable HolderLookup.Provider serverRegistries() {
        MinecraftServer server = WorldModuleSystem.server();
        return server == null ? null : server.registryAccess();
    }

    private static HolderLookup.Provider registries(Side side) {
        if (side == Side.CLIENT) {
            return ClientLookup.level().registryAccess();
        }
        MinecraftServer server = WorldModuleSystem.server();
        return server == null ? RegistryAccess.EMPTY : server.registryAccess();
    }
}
