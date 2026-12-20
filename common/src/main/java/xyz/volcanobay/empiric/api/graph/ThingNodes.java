package xyz.volcanobay.empiric.api.graph;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import xyz.volcanobay.empiric.api.model.ModelStates;
import xyz.volcanobay.empiric.api.part.PartItem;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.PartTypes;
import xyz.volcanobay.empiric.api.thing.EntityThingRoot;
import xyz.volcanobay.empiric.api.thing.ModuleFields;
import xyz.volcanobay.empiric.api.thing.PartPoints;
import xyz.volcanobay.empiric.api.thing.Pose;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingDrops;
import xyz.volcanobay.empiric.api.thing.ThingModules;
import xyz.volcanobay.empiric.api.thing.ThingPlace;
import xyz.volcanobay.empiric.api.thing.ThingProjectile;
import xyz.volcanobay.empiric.api.thing.Things;
import xyz.volcanobay.empiric.core.circuit.NodeTypes;
import xyz.volcanobay.empiric.core.circuit.NodeRun;
import xyz.volcanobay.empiric.core.circuit.Node;
import xyz.volcanobay.empiric.core.circuit.Nodes;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.Side;

import java.util.List;

/**
 * Things as graph nodes. A missing thing counts as none, and a node that changes the world does nothing on a
 * client. Changes made from a graph apply on the main thread once the run is over.
 */
@Nodes
public final class ThingNodes {

    private ThingNodes() {
    }

    @Node(value = "self", pure = true, category = "Things")
    public static Thing self(NodeRun run) {
        return run instanceof GraphNodeRun graphRun ? graphRun.thing() : null;
    }

    @Node(value = "holder", pure = true, category = "Things")
    public static Thing holder(Thing thing) {
        return thing == null ? null : thing.parent();
    }

    @Node(value = "socket_child", pure = true, category = "Things")
    public static Thing socket_child(Thing thing, String socket) {
        if (thing == null || socket == null) {
            return null;
        }
        return top(thing, socket);
    }

    @Node(value = "point_of", pure = true, category = "Things")
    public static Matrix4d point_of(Thing thing, String point) {
        if (thing == null || point == null) {
            return null;
        }
        return PartPoints.worldFrame(thing, point);
    }

    @Node(value = "position_of", pure = true, category = "Things")
    public static Vec3 position_of(Thing thing) {
        return thing == null ? null : thing.position();
    }

    @Node(value = "module_of", pure = true, category = "Things")
    public static Module<?> module_of(Thing thing, String module) {
        if (thing == null || module == null) {
            return null;
        }
        return ModuleFields.module(thing, module);
    }

    @Node(value = "take_top", category = "Things")
    public static Thing take_top(Thing thing, String socket, NodeRun run) {
        if (thing == null || socket == null || !isServer(run)) {
            return null;
        }
        Thing top = top(thing, socket);
        if (top == null) {
            return null;
        }
        NodeTypes.later(run, () -> {
            if (top.parent() == thing) {
                Things.remove(top, Things.RemoveReason.SYSTEM);
            }
        });
        return top;
    }

    @Node(value = "insert", category = "Things")
    public static void insert(Thing parent, String socket, Thing child, NodeRun run) {
        if (parent == null || child == null || socket == null || parent == child || !isServer(run)) {
            return;
        }
        NodeTypes.later(run, () -> {
            if (child.parent() == null) {
                Things.insert(parent, child, socket, Pose.IDENTITY);
            } else {
                Things.move(child, new ThingPlace.InSlot(parent, socket, Pose.IDENTITY), Things.RemoveReason.SYSTEM);
            }
        });
    }

    @Node(value = "drop", category = "Things")
    public static void drop(Thing thing, Vec3 at, Vec3 velocity, NodeRun run) {
        if (thing == null || at == null || !isServer(run)) {
            return;
        }
        Level level = levelOf(run, thing);
        if (level == null) {
            return;
        }
        NodeTypes.later(run, () -> {
            if (thing.parent() != null && !Things.remove(thing, Things.RemoveReason.SYSTEM)) {
                return;
            }
            release(level, at, velocity, thing);
        });
    }

    @Node(value = "set_state", category = "Things")
    public static void set_state(Thing thing, String state, NodeRun run) {
        if (thing == null || state == null || !isServer(run)) {
            return;
        }
        NodeTypes.later(run, () -> ModuleFields.write(thing, ModelStates.STATE_MODULE, "state", state));
    }

    @Node(value = "spawn", mainThread = true, category = "Things")
    public static Thing spawn(String prototype, Vec3 at, Vec3 velocity, NodeRun run) {
        if (prototype == null || at == null || !isServer(run)) {
            return null;
        }
        PartType type = PartTypes.get(ResourceLocation.tryParse(prototype));
        Level level = levelOf(run, null);
        if (type == null || level == null || !(type.item() instanceof PartItem)) {
            return null;
        }
        Thing thing = Things.unpack(type.newStack(), Side.SERVER);
        release(level, at, velocity, thing);
        return thing;
    }

    /**
     * Makes a thing of the prototype and puts it in flight as a {@link ThingProjectile}, shot by the player who started
     * the run or else the entity holding this thing. Velocity is in blocks per tick, and gravity is taken from the
     * vertical speed each tick. Its graph gets a {@code hit} event whose data says what it hit.
     */
    @Node(value = "shoot", mainThread = true, category = "Things")
    public static Thing shoot(String prototype, Vec3 at, Vec3 velocity, double gravity, NodeRun run) {
        if (prototype == null || at == null || velocity == null || !isServer(run)) {
            return null;
        }
        PartType type = PartTypes.get(ResourceLocation.tryParse(prototype));
        if (type == null || !(type.item() instanceof PartItem) || !(levelOf(run, null) instanceof ServerLevel level)) {
            return null;
        }
        Thing thing = Things.unpack(type.newStack(), Side.SERVER);
        return ThingProjectile.shoot(level, thing, at, velocity, gravity, shooter(run)) == null ? null : thing;
    }

    @Node(value = "give", category = "Things")
    public static void give(Module<?> module, Thing to, boolean move, NodeRun run) {
        if (module == null || to == null || !isServer(run)) {
            return;
        }
        NodeTypes.later(run, () -> ThingModules.give(module, to, move));
    }

    @Node(value = "particles", category = "Things")
    public static void particles(String particle, Vec3 at, int count, double spread, NodeRun run) {
        if (particle == null || at == null || count <= 0 || !isServer(run)) {
            return;
        }
        Level level = levelOf(run, null);
        ParticleType<?> type = BuiltInRegistries.PARTICLE_TYPE.get(ResourceLocation.tryParse(particle));
        if (!(level instanceof ServerLevel serverLevel) || !(type instanceof SimpleParticleType simple)) {
            return;
        }
        NodeTypes.later(run, () -> serverLevel.sendParticles(simple, at.x, at.y, at.z, count, spread, spread, spread, 0));
    }

    private static void release(Level level, Vec3 at, Vec3 velocity, Thing thing) {
        ThingDrops.drop(level, at, thing, velocity == null ? Vec3.ZERO : velocity);
    }

    private static @Nullable Entity shooter(NodeRun run) {
        if (run == null) {
            return null;
        }
        GraphNodeRun graphRun = (GraphNodeRun) run;
        if (graphRun.actor() != null) {
            return graphRun.actor();
        }
        return graphRun.thing().root() instanceof EntityThingRoot root ? root.entity() : null;
    }

    private static Thing top(Thing thing, String socket) {
        List<Thing> children = thing.children(socket);
        return children.isEmpty() ? null : children.getLast();
    }

    private static boolean isServer(NodeRun run) {
        return run == null || ((GraphNodeRun) run).isServer();
    }

    private static Level levelOf(NodeRun run, Thing fallback) {
        if (run != null) {
            return ((GraphNodeRun) run).thing().level();
        }
        return fallback == null ? null : fallback.level();
    }
}
