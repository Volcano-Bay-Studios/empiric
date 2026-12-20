package xyz.volcanobay.empiric.api.graph;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.thing.EntityThingRoot;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.core.circuit.Node;
import xyz.volcanobay.empiric.core.circuit.NodeRun;
import xyz.volcanobay.empiric.core.circuit.NodeTypes;
import xyz.volcanobay.empiric.core.circuit.Nodes;

import java.util.Optional;

/**
 * Graph nodes for entities. Where a node takes a target, a thing held by an entity, such as a thing in a projectile,
 * stands for that entity. All take null as none. Damage here is vanilla's; mods with their own damage add their own
 * nodes.
 */
@Nodes
public final class EntityNodes {

    private EntityNodes() {
    }

    /**
     * The player who started the run, or none.
     */
    @Node(value = "actor", pure = true, category = "Entities")
    public static Player actor(NodeRun run) {
        return run instanceof GraphNodeRun graphRun ? graphRun.actor() : null;
    }

    @Node(value = "velocity_of", pure = true, category = "Entities")
    public static Vec3 velocity_of(Object target) {
        Entity entity = entity(target);
        return entity == null ? null : entity.getDeltaMovement();
    }

    /**
     * Sets an entity's velocity in blocks per tick, or adds to it when add is true, as a push.
     */
    @Node(value = "set_velocity", category = "Entities")
    public static void set_velocity(Object target, Vec3 velocity, boolean add, NodeRun run) {
        Entity entity = entity(target);
        if (entity == null || velocity == null || !isServer(run)) {
            return;
        }
        NodeTypes.later(run, () -> {
            entity.setDeltaMovement(add ? entity.getDeltaMovement().add(velocity) : velocity);
            entity.hurtMarked = true;
        });
    }

    /**
     * Hurts an entity the vanilla way. The type is a damage type id such as minecraft:arrow. With none it is the
     * player's attack, or generic damage when no player started the run.
     */
    @Node(value = "hurt", category = "Entities")
    public static void hurt(Entity target, double amount, String type, NodeRun run) {
        if (target == null || amount <= 0 || !isServer(run)) {
            return;
        }
        Player attacker = actor(run);
        NodeTypes.later(run, () -> target.hurt(source(target.level(), type, attacker), (float) amount));
    }

    private static DamageSource source(Level level, @Nullable String type, @Nullable Player attacker) {
        ResourceLocation id = type == null || type.isBlank() ? null : ResourceLocation.tryParse(type);
        if (id != null) {
            Optional<Holder.Reference<DamageType>> holder = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolder(ResourceKey.create(Registries.DAMAGE_TYPE, id));
            if (holder.isPresent()) {
                return new DamageSource(holder.get(), attacker);
            }
        }
        return attacker == null ? level.damageSources().generic() : level.damageSources().playerAttack(attacker);
    }

    private static @Nullable Entity entity(@Nullable Object target) {
        if (target instanceof Entity entity) {
            return entity;
        }
        if (target instanceof Thing thing && thing.root() instanceof EntityThingRoot root) {
            return root.entity();
        }
        return null;
    }

    private static boolean isServer(NodeRun run) {
        return run == null || ((GraphNodeRun) run).isServer();
    }
}
