package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.PartTypes;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.system.ThingSystem;
import xyz.volcanobay.empiric.system.WorldModuleSystem;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

final class ThingCodec {

    private static final ThreadLocal<Boolean> SYNCING = ThreadLocal.withInitial(() -> false);

    private ThingCodec() {
    }

    static <T> T forSync(Supplier<T> writer) {
        boolean before = SYNCING.get();
        SYNCING.set(true);
        try {
            return writer.get();
        } finally {
            SYNCING.set(before);
        }
    }

    static CompoundTag write(Thing top, HolderLookup.Provider registries) {
        CompoundTag result = new CompoundTag();
        Deque<Thing> things = new ArrayDeque<>();
        Deque<CompoundTag> tags = new ArrayDeque<>();
        things.push(top);
        tags.push(result);
        while (!things.isEmpty()) {
            Thing thing = things.pop();
            CompoundTag tag = tags.pop();
            writeState(thing, tag);
            List<Thing> children = thing.children();
            if (children.isEmpty()) {
                continue;
            }
            ListTag list = new ListTag();
            for (Thing child : children) {
                CompoundTag childTag = new CompoundTag();
                writeIdentity(child, childTag, registries);
                list.add(childTag);
                things.push(child);
                tags.push(childTag);
            }
            tag.put("children", list);
        }
        return result;
    }

    static void read(CompoundTag source, Thing top, Side side, HolderLookup.Provider registries) {
        Deque<Thing> things = new ArrayDeque<>();
        Deque<CompoundTag> tags = new ArrayDeque<>();
        List<Thing> fresh = new ArrayList<>();
        things.push(top);
        tags.push(source);
        while (!things.isEmpty()) {
            Thing thing = things.pop();
            CompoundTag tag = tags.pop();
            readState(tag, thing, side);
            List<Thing> old = new ArrayList<>(thing.children());
            for (Thing child : old) {
                child.unlink();
            }
            ListTag list = tag.getList("children", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag childTag = list.getCompound(i);
                Thing child = readChild(childTag, old, side, registries);
                if (child == null) {
                    continue;
                }
                child.link(thing, childTag.contains("slot") ? childTag.getString("slot") : null, childTag.contains("pose") ? Pose.load(childTag.getCompound("pose")) : Pose.IDENTITY);
                if (!child.isLive() && thing.isLive()) {
                    fresh.add(child);
                }
                things.push(child);
                tags.push(childTag);
            }
            for (Thing dropped : old) {
                ThingSystem.destroy(dropped);
            }
        }
        ThingRoot root = top.root();
        for (Thing child : fresh) {
            if (root != null && child.parent() != null && child.parent().isLive()) {
                ThingSystem.goLive(child, root);
            }
        }
    }

    static void writeTop(Thing thing, CompoundTag tag, HolderLookup.Provider registries) {
        tag.putUUID("id", thing.id());
        tag.putString("type", thing.type().id().toString());
        if (!thing.stack().isEmpty()) {
            tag.put("stack", thing.stack().save(registries));
        }
        CompoundTag state = write(thing, registries);
        if (!state.isEmpty()) {
            tag.put("thing", state);
        }
    }

    static @Nullable Thing readTop(CompoundTag tag, Side side, HolderLookup.Provider registries, Function<UUID, @Nullable Thing> existing) {
        PartType type = PartTypes.get(ResourceLocation.tryParse(tag.getString("type")));
        if (type == null || !tag.hasUUID("id")) {
            return null;
        }
        UUID id = tag.getUUID("id");
        ItemStack stack = tag.contains("stack") ? ItemStack.parseOptional(registries, tag.getCompound("stack")) : type.newStack();
        Thing thing = existing.apply(id);
        if (thing != null) {
            thing.setStack(stack);
        } else {
            thing = new Thing(ThingSystem.claim(side, id), type, stack);
        }
        read(tag.getCompound("thing"), thing, side, registries);
        return thing;
    }

    private static void writeState(Thing thing, CompoundTag tag) {
        byte[] modules = null;
        if (!SYNCING.get()) {
            if (!thing.isLive() && thing.pending() != null) {
                modules = thing.pending();
            } else if (thing.hasModules()) {
                modules = WorldModuleSystem.encodeAll(thing, ModuleType::persists);
            }
        }
        if (modules != null && modules.length > 0) {
            tag.putByteArray("modules", modules);
        }
        if (thing.count() != 1) {
            tag.putInt("count", thing.count());
        }
        Map<String, UUID> docks = thing.docks();
        if (docks != null && !docks.isEmpty()) {
            CompoundTag docked = new CompoundTag();
            for (Map.Entry<String, UUID> entry : docks.entrySet()) {
                docked.putUUID(entry.getKey(), entry.getValue());
            }
            tag.put("docks", docked);
        }
        if (thing.dockMount() != null && thing.dockPort() != null) {
            tag.putUUID("dockMount", thing.dockMount());
            tag.putString("dockPort", thing.dockPort());
        }
    }

    private static void writeIdentity(Thing thing, CompoundTag tag, HolderLookup.Provider registries) {
        tag.putUUID("id", thing.id());
        tag.putString("type", thing.type().id().toString());
        if (thing.slot() != null) {
            tag.putString("slot", thing.slot());
        }
        tag.put("pose", thing.pose().save());
        ItemStack stack = thing.stack();
        if (!stack.isEmpty() && !ItemStack.matches(stack, thing.type().newStack())) {
            tag.put("stack", stack.save(registries));
        }
    }

    private static void readState(CompoundTag tag, Thing thing, Side side) {
        thing.restoreCount(tag.contains("count") ? tag.getInt("count") : 1);
        if (tag.contains("docks")) {
            CompoundTag docked = tag.getCompound("docks");
            Map<String, UUID> docks = thing.docksOrCreate();
            docks.clear();
            for (String port : docked.getAllKeys()) {
                docks.put(port, docked.getUUID(port));
            }
        } else if (thing.docks() != null) {
            thing.docks().clear();
        }
        if (tag.hasUUID("dockMount")) {
            thing.setDockedTo(tag.getUUID("dockMount"), tag.getString("dockPort"));
        } else {
            thing.setDockedTo(null, null);
        }
        if (thing.isLive() || side == Side.CLIENT) {
            return;
        }
        thing.setPending(tag.contains("modules") ? tag.getByteArray("modules") : null);
    }

    private static Thing readChild(CompoundTag tag, List<Thing> old, Side side, HolderLookup.Provider registries) {
        PartType type = PartTypes.get(ResourceLocation.tryParse(tag.getString("type")));
        if (type == null || !tag.hasUUID("id")) {
            Empiric.LOGGER.warn("Dropping a thing that couldn't be read, its type is {}", tag.getString("type"));
            return null;
        }
        UUID id = tag.getUUID("id");
        ItemStack stack = tag.contains("stack") ? ItemStack.parseOptional(registries, tag.getCompound("stack")) : type.newStack();
        for (Thing thing : old) {
            if (thing.id().equals(id)) {
                old.remove(thing);
                thing.setStack(stack);
                return thing;
            }
        }
        return new Thing(ThingSystem.claim(side, id), type, stack);
    }
}
