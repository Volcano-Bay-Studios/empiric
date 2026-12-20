package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.attachment.EntityAttachment;
import xyz.volcanobay.empiric.api.event.EmpiricEvents;
import xyz.volcanobay.empiric.api.event.ThingEvents;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.module.PointSpec;
import xyz.volcanobay.empiric.api.part.module.SlotKind;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.networking.packet.EntityThingsS2CPacket;
import xyz.volcanobay.empiric.system.ModuleSyncSystem;
import xyz.volcanobay.empiric.system.ThingSystem;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The things an entity holds, one top thing for each slot name. They are saved with the entity and synced to the players
 * tracking it. Get it with {@link EntityThings#of}.
 */
public final class EntityThingRoot implements ThingRoot {

    private final EntityAttachment attachment;
    private final Map<String, Thing> things = new LinkedHashMap<>();

    EntityThingRoot(EntityAttachment attachment) {
        this.attachment = attachment;
    }

    public Entity entity() {
        return attachment.entity();
    }

    public @Nullable Thing get(String slot) {
        return things.get(slot);
    }

    /**
     * @return The held things by slot name, which can't be changed
     */
    public Map<String, Thing> all() {
        return Collections.unmodifiableMap(things);
    }

    public boolean isEmpty() {
        return things.isEmpty();
    }

    /**
     * @return Whether the thing could be put on the body point at the pose. That takes a {@link BodyPoints} point that
     * is empty and accepts the thing, a thing that is not in a thing or a root, and room for it in a bay or surface.
     */
    public boolean canPut(String slot, Thing thing, Pose pose) {
        return thing.parent() == null && thing.root() == null && canHold(slot, thing, pose);
    }

    /**
     * {@link #canPut} without asking that the thing be free, for a thing that is about to move here.
     */
    boolean canHold(String slot, Thing thing, Pose pose) {
        Thing there = things.get(slot);
        if (there != null && there != thing) {
            return false;
        }
        SlotSpec point = BodyPoints.get(attachment.entity(), slot);
        return point != null && Things.accepts(point, thing) && Things.fits(point, thing, pose, List.of());
    }

    /**
     * Puts a thing back on a point it just left, without asking the point, after a move that failed.
     */
    boolean restore(String slot, Thing thing, Pose pose) {
        if (things.containsKey(slot) || thing.parent() != null || thing.root() != null) {
            return false;
        }
        hold(slot, thing, pose);
        return true;
    }

    /**
     * Puts a thing on a body point at its default pose. See {@link #put(String, Thing, Pose)}.
     */
    public boolean put(String slot, Thing thing) {
        return put(slot, thing, Pose.IDENTITY);
    }

    /**
     * Puts a thing on a body point if {@link #canPut} allows it. The thing goes live if the entity is loaded, and its
     * modules see {@link ThingEvents.EnteredRoot}.
     *
     * @param thing A thing that is not in a thing or a root
     * @param pose  From the point's minimum corner for a bay or surface. Sockets ignore it
     * @return Whether it was put on
     */
    public boolean put(String slot, Thing thing, Pose pose) {
        if (!canPut(slot, thing, pose)) {
            return false;
        }
        hold(slot, thing, pose);
        return true;
    }

    private void hold(String slot, Thing thing, Pose pose) {
        thing.setPose(pose);
        things.put(slot, thing);
        thing.setRoot(this);
        if (attachment.isActive()) {
            ThingSystem.goLive(thing, this);
        }
        if (thing.hasModules() && !level().isClientSide) {
            EmpiricEvents.raise(thing, new ThingEvents.EnteredRoot(thing, this, slot));
        }
        changed();
    }

    /**
     * Takes the thing out of a slot, with its modules kept, so it can be put somewhere else or packed.
     *
     * @return The thing, or null if the slot is empty
     */
    public @Nullable Thing take(String slot) {
        Thing thing = things.remove(slot);
        if (thing == null) {
            return null;
        }
        ThingSystem.release(thing);
        thing.setRoot(null);
        thing.setPose(Pose.IDENTITY);
        if (thing.hasModules() && !level().isClientSide) {
            EmpiricEvents.raise(thing, new ThingEvents.LeftRoot(thing, this, slot));
        }
        changed();
        return thing;
    }

    @Override
    public Level level() {
        return attachment.level();
    }

    @Override
    public BlockPos anchor() {
        return attachment.entity().blockPosition();
    }

    @Override
    public Collection<ServerPlayer> viewers() {
        return attachment.viewers();
    }

    @Override
    public Matrix4f toBlockMatrix(Thing top) {
        Vec3 position = attachment.entity().position();
        BlockPos anchor = anchor();
        Matrix4f matrix = new Matrix4f().translation((float) (position.x - anchor.getX()) * 16, (float) (position.y - anchor.getY()) * 16, (float) (position.z - anchor.getZ()) * 16);
        return matrix.mul(toEntity(top, 1));
    }

    /**
     * @return A new matrix from the top thing's pixels to pixels from the entity's position at the partial tick, or
     * just the position if the thing's point is gone
     */
    public Matrix4f toEntity(Thing top, float partialTick) {
        String slot = slotOf(top);
        SlotSpec point = slot == null ? null : BodyPoints.get(attachment.entity(), slot);
        if (point == null) {
            return new Matrix4f();
        }
        return pointFrame(attachment.entity(), point, top.type(), top.pose(), partialTick);
    }

    /**
     * @return A new matrix from the pixels of a thing of the type at the pose on the body point to pixels from the
     * entity's position at the partial tick
     */
    public static Matrix4f pointFrame(Entity entity, SlotSpec point, PartType type, Pose pose, float partialTick) {
        Matrix4f matrix = BodyPoints.frame(entity, point, partialTick);
        if (point.kind == SlotKind.SOCKET) {
            PointSpec attachment = ThingAttachments.matching(point, type);
            if (attachment != null) {
                return matrix.mul(new Matrix4f(ThingAttachments.frame(attachment)).invert());
            }
            return matrix.translate(-type.width() / 2f, 0, -type.depth() / 2f);
        }
        return matrix.mul(pose.matrix());
    }

    /**
     * @return The body point the top thing is on, or null if it isn't held here
     */
    public @Nullable String slotOf(Thing top) {
        for (Map.Entry<String, Thing> entry : things.entrySet()) {
            if (entry.getValue() == top) {
                return entry.getKey();
            }
        }
        return null;
    }

    @Override
    public void changed() {
        if (level().isClientSide) {
            return;
        }
        attachment.syncTarget().trySend(packet());
    }

    public EntityThingsS2CPacket packet() {
        CompoundTag tag = new CompoundTag();
        tag.put("things", Things.forSync(() -> save(level().registryAccess())));
        return new EntityThingsS2CPacket(attachment.entity().getId(), tag);
    }

    public ListTag save(HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Map.Entry<String, Thing> entry : things.entrySet()) {
            Thing thing = entry.getValue();
            CompoundTag tag = new CompoundTag();
            tag.putString("slot", entry.getKey());
            Things.writeTop(thing, tag, registries);
            if (!thing.pose().equals(Pose.IDENTITY)) {
                tag.put("pose", thing.pose().save());
            }
            list.add(tag);
        }
        return list;
    }

    /**
     * Replaces what is held with what {@link #save} wrote, keeping the things whose ids match.
     *
     * @param live Whether the things go live
     */
    public void load(ListTag list, boolean live, HolderLookup.Provider registries) {
        Side side = level().isClientSide ? Side.CLIENT : Side.SERVER;
        List<Thing> old = new ArrayList<>(things.values());
        things.clear();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag tag = list.getCompound(i);
            Thing thing = Things.readTop(tag, side, registries, id -> {
                for (Thing candidate : old) {
                    if (candidate.id().equals(id)) {
                        return candidate;
                    }
                }
                return null;
            });
            if (thing == null) {
                continue;
            }
            old.remove(thing);
            thing.setPose(tag.contains("pose") ? Pose.load(tag.getCompound("pose")) : Pose.IDENTITY);
            things.put(tag.getString("slot"), thing);
            thing.setRoot(this);
        }
        for (Thing thing : old) {
            ThingSystem.destroy(thing);
        }
        if (live) {
            goLiveAll();
        }
    }

    public void load(CompoundTag tag, boolean live, HolderLookup.Provider registries) {
        load(tag.getList("things", Tag.TAG_COMPOUND), live, registries);
    }

    public void goLiveAll() {
        for (Thing thing : new ArrayList<>(things.values())) {
            ThingSystem.goLive(thing, this);
        }
    }

    public void goDormantAll() {
        for (Thing thing : things.values()) {
            ThingSystem.goDormant(thing);
            thing.setRoot(this);
        }
    }

    /**
     * Lets go of every held thing without ending it, after a copy of the entity took them over, so the old entity can't
     * drop or save them again.
     */
    public void forget() {
        things.clear();
    }

    /**
     * Ends the held things for good. Players keep theirs dormant, and anything else drops them on the server through
     * {@link ThingDrops}.
     */
    public void destroyAll() {
        Entity entity = attachment.entity();
        if (entity instanceof Player) {
            goDormantAll();
            return;
        }
        List<Thing> held = new ArrayList<>(things.values());
        things.clear();
        boolean drop = !level().isClientSide;
        Vec3 position = entity.position();
        for (Thing thing : held) {
            if (!drop) {
                ThingSystem.destroy(thing);
                continue;
            }
            ThingSystem.release(thing);
            thing.setRoot(null);
            thing.setPose(Pose.IDENTITY);
            ThingDrops.drop(level(), position, thing);
        }
    }

    /**
     * Takes over everything another root holds, for a player that respawned. The things keep their ids and modules.
     */
    public void adoptAll(EntityThingRoot from) {
        Map<String, Thing> moved = new LinkedHashMap<>(from.things);
        from.things.clear();
        for (Map.Entry<String, Thing> entry : moved.entrySet()) {
            ThingSystem.goDormant(entry.getValue());
            things.put(entry.getKey(), entry.getValue());
            entry.getValue().setRoot(this);
        }
        if (attachment.isActive()) {
            goLiveAll();
        }
    }

    public void sendTo(ServerPlayer player) {
        if (things.isEmpty()) {
            return;
        }
        PacketTarget.player(player).trySend(packet());
        for (Thing thing : things.values()) {
            ThingSystem.forEachSyncable(thing, synced -> ModuleSyncSystem.syncTo(player, synced));
        }
    }
}
