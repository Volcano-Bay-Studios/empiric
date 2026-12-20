package xyz.volcanobay.empiric.system;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import xyz.volcanobay.empiric.api.attachment.EntityAttachment;
import xyz.volcanobay.empiric.api.module.EmpiricDropPolicies;
import xyz.volcanobay.empiric.api.thing.EntityThingRoot;
import xyz.volcanobay.empiric.api.thing.EntityThings;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.ModuleType;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Predicate;

public final class EntityDropSystem {

    private static final Set<EntityAttachment> HELD = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final ThreadLocal<EntityAttachment> TRANSFERRING = new ThreadLocal<>();

    private EntityDropSystem() {
    }

    static void clear() {
        HELD.clear();
    }

    public static Predicate<ModuleType<?, ?>> saveFilter(EntityAttachment attachment) {
        if (TRANSFERRING.get() == attachment) {
            return type -> !type.dropsOn(EmpiricDropPolicies.LEVEL_CHANGE);
        }
        return ModuleType::persists;
    }

    public static boolean held(EntityAttachment attachment) {
        return HELD.contains(attachment);
    }

    // A copy of the entity is about to load from its save, so its held things go dormant and the save carries them whole
    public static void beginCopy(Entity from) {
        TRANSFERRING.set(EntityAttachment.of(from));
        EntityThingRoot things = EntityThings.find(from);
        if (things != null && !from.level().isClientSide) {
            things.goDormantAll();
        }
    }

    // The copy has loaded, so the old entity lets go of its held things and can't drop or save them again
    public static void endCopy(Entity from) {
        TRANSFERRING.remove();
        EntityThingRoot things = EntityThings.find(from);
        if (things != null && !from.level().isClientSide) {
            things.forget();
        }
    }

    public static void respawning(ServerPlayer player) {
        HELD.add(EntityAttachment.of(player));
    }

    public static void restored(ServerPlayer player, ServerPlayer previous, boolean keepEverything) {
        EntityAttachment source = EntityAttachment.of(previous);
        if (!HELD.remove(source)) {
            return;
        }
        boolean died = !keepEverything;
        boolean changedLevel = previous.level() != player.level();
        EntityAttachment.of(player).pending(WorldModuleSystem.encodeAll(source, type ->
                !(died && type.dropsOn(EmpiricDropPolicies.DEATH))
                        && !(changedLevel && type.dropsOn(EmpiricDropPolicies.LEVEL_CHANGE))));
        EmpiricCore.modules().detachAll(source);
        if (source.thingRoot() != null) {
            EntityThings.of(player).adoptAll(source.thingRoot());
        }
    }

    public static void changingLevel(ServerPlayer player) {
        EntityAttachment attachment = EntityAttachment.of(player);
        EmpiricCore.modules().drop(attachment, EmpiricDropPolicies.LEVEL_CHANGE);
        attachment.pending(WorldModuleSystem.encodeAll(attachment, type -> true));
    }

    public static void inventoryCleared(Player player) {
        if (!player.level().isClientSide()) {
            EmpiricCore.modules().drop(EntityAttachment.of(player), EmpiricDropPolicies.INVENTORY_CLEAR);
        }
    }
}
