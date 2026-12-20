package xyz.volcanobay.empiric.system;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.api.atmosphere.flow.OutdoorWake;
import xyz.volcanobay.empiric.api.atmosphere.flow.RoomField;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.move.SubLevelSpace;
import xyz.volcanobay.empiric.api.network.NetworkAttachment;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.networking.packet.WindS2CPacket;

import java.util.ArrayList;
import java.util.List;

/**
 * Moving gas pushes the entities in it. Each tick, every entity inside an awake room's field or an outdoor wake feels
 * {@code F = ½·ρ·Cd·A·|v|·v}, with {@code v} the gas velocity of the cell at its centre less its own and {@code A} its
 * box's cross-section facing that way. Main thread, after the rooms have stepped.
 *
 * <p>Minecraft's gravity and friction are about {@link #GAME_SCALE} times real ones, so drag is scaled by the same
 * factor. Wind then compares with gravity and friction as it does in real life. A 25 m/s gale knocks a standing player
 * off their feet, and an updraft of about 55 m/s holds one up, like a skydiving wind tunnel.
 *
 * <p>A field in a Sable sub-level's plot, such as a cabin's, pushes the entities at its place in the world, where
 * Sable keeps riders, with its wind turned by the sub-level's pose. A rider's own motion is already relative to the
 * sub-level, so the cabin's motion isn't added.
 */
public final class EntityDragSystem {

    /**
     * The drag coefficient of every entity, about that of a person standing in the wind.
     */
    public static final double DRAG_COEFFICIENT = 1;
    /**
     * The mass of an entity per m³ of its box. A person is about as dense as water, but fills only a tenth of their box.
     */
    public static final double BOX_DENSITY = 100;
    /**
     * Wind slower than this in m/s pushes nothing, so the faint eddies left in still air don't tug at anyone.
     */
    public static final double CALM = 0.3;
    /**
     * How much stronger Minecraft's gravity (0.08 blocks/tick²) is than real gravity.
     */
    public static final double GAME_SCALE = 0.08 * 20 * 20 / 9.81;
    /**
     * The most one tick of drag changes an entity's speed, in m/s, high enough for a rocket's blast to throw a player.
     */
    public static final double MAX_CHANGE = 30;
    /**
     * Friction between an entity and the ground, as a fraction of its weight.
     */
    public static final double FRICTION = 0.6;
    /**
     * How fast in m/s wind that just beats friction lifts an entity off the ground, so it tumbles rather than slides.
     * Stronger wind lifts it faster, up to {@link #MAX_KNOCK_LIFT}.
     */
    public static final double KNOCK_LIFT = 4;
    /**
     * The fastest knock in m/s, about a jump.
     */
    public static final double MAX_KNOCK_LIFT = 8;
    /**
     * The upward push on an entity off the ground, as a fraction of the sideways drag. A tumbling body is a poor wing
     * with a lift coefficient of about half its drag coefficient, and that lift is what throws people and debris in a
     * gale.
     */
    public static final double LIFT_RATIO = 0.5;

    private EntityDragSystem() {
    }

    public static void tick(MinecraftServer server) {
        if (!FlowSystem.ENTITY_DRAG.isEnabled()) {
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            tick(level);
        }
    }

    /**
     * Pushes the entities in one level's flowing gas.
     */
    public static void tick(ServerLevel level) {
        if (!FlowSystem.ENTITY_DRAG.isEnabled()) {
            return;
        }
        for (RoomField field : fields(level)) {
            push(level, field);
        }
    }

    private static void push(ServerLevel level, RoomField field) {
        Vector3d low = new Vector3d(Double.POSITIVE_INFINITY);
        Vector3d high = new Vector3d(Double.NEGATIVE_INFINITY);
        field.forEachWholeCell((cell, x, y, z, mask, span) -> {
            low.min(new Vector3d(x, y, z));
            high.max(new Vector3d(x + 4L * span, y + 4L * span, z + 4L * span));
        });
        if (low.x > high.x) {
            return;
        }
        AABB bounds = new AABB(low.x / 2, low.y / 2, low.z / 2, high.x / 2, high.y / 2, high.z / 2);
        SubLevelSpace.Frame frame = SubLevelSpace.frame(level, BlockPos.containing(bounds.getCenter()));
        List<Entity> entities = level.getEntities((Entity) null, frame == null ? bounds : frame.boundsToWorld(bounds), EntityDragSystem::pushable);
        if (entities.isEmpty()) {
            return;
        }
        double[] velocities = field.wind();
        for (Entity entity : entities) {
            Vec3 box = entity.getBoundingBox().getCenter();
            Vector3d centre = new Vector3d(box.x, box.y, box.z);
            if (frame != null) {
                frame.toPlot(centre);
            }
            int cell = field.cellAt((long) Math.floor(centre.x * 2), (long) Math.floor(centre.y * 2), (long) Math.floor(centre.z * 2));
            if (cell < 0) {
                continue;
            }
            Vector3d wind = new Vector3d(velocities[cell * 3], velocities[cell * 3 + 1], velocities[cell * 3 + 2]);
            if (frame != null) {
                frame.directionToWorld(wind);
            }
            wind.add(JetSystem.takeWind(entity));
            double density = field.gas().density(cell);
            if (entity instanceof ServerPlayer player) {
                PacketTarget.player(player).trySend(new WindS2CPacket((float) wind.x, (float) wind.y, (float) wind.z, (float) density));
                continue;
            }
            push(entity, density, wind);
        }
    }

    /**
     * Gives an entity one tick of drag from gas of the given density moving at {@code wind} m/s. An entity on the
     * ground that the wind pushes sideways harder than friction holds is lifted off its feet.
     */
    public static void push(Entity entity, double density, Vector3d wind) {
        Vec3 motion = entity.getDeltaMovement();
        Vector3d change = change(entity.getBoundingBox(), density, wind, new Vector3d(motion.x * 20, motion.y * 20, motion.z * 20));
        if (change.lengthSquared() == 0) {
            return;
        }
        double sideways = Math.hypot(change.x, change.z);
        if (!entity.onGround()) {
            change.y += LIFT_RATIO * sideways;
        } else if (knocksOver(change)) {
            double excess = sideways * 20 / (FRICTION * 9.81 * GAME_SCALE);
            change.y = Math.max(change.y, Math.min(MAX_KNOCK_LIFT, KNOCK_LIFT * excess));
        }
        entity.push(change.x / 20, change.y / 20, change.z / 20);
    }

    /**
     * Whether one tick's change of velocity pushes sideways harder than friction holds a standing entity.
     */
    public static boolean knocksOver(Vector3d change) {
        double gravity = 9.81 * GAME_SCALE;
        return Math.hypot(change.x, change.z) * 20 > FRICTION * (gravity + change.y * 20);
    }

    /**
     * The change of velocity in m/s one tick of wind gives a box moving at {@code velocity} through gas of the given
     * density. It is the drag of the gas moving at {@code wind} less the drag of still gas, since the game already slows
     * everything moving through still air. So still air does nothing, and wind pushes the way it blows. Wind slower
     * than {@link #CALM} does nothing, and no tick changes the speed by more than {@link #MAX_CHANGE}.
     */
    public static Vector3d change(AABB box, double density, Vector3d wind, Vector3d velocity) {
        if (wind.length() < CALM || density <= 0) {
            return new Vector3d();
        }
        Vector3d change = drag(box, density, new Vector3d(wind).sub(velocity)).sub(drag(box, density, new Vector3d(velocity).negate()));
        double size = change.length();
        if (size > MAX_CHANGE) {
            change.mul(MAX_CHANGE / size);
        }
        return change;
    }

    /**
     * One tick's change of velocity from drag alone, for gas moving at {@code relative} past the box.
     */
    private static Vector3d drag(AABB box, double density, Vector3d relative) {
        double speed = relative.length();
        if (speed <= 1.0E-6) {
            return new Vector3d();
        }
        double width = box.getXsize();
        double height = box.getYsize();
        double depth = box.getZsize();
        double area = (Math.abs(relative.x) * height * depth + Math.abs(relative.y) * width * depth + Math.abs(relative.z) * width * height) / speed;
        double mass = Math.max(1, width * height * depth * BOX_DENSITY);
        double change = Math.min(speed, GAME_SCALE * 0.5 * density * DRAG_COEFFICIENT * area * speed * speed / mass / 20);
        return new Vector3d(relative).mul(change / speed);
    }

    static boolean pushable(Entity entity) {
        return entity.isAlive() && !entity.isSpectator() && !entity.noPhysics && !(entity instanceof Player player && player.getAbilities().flying);
    }

    private static List<RoomField> fields(ServerLevel level) {
        List<RoomField> fields = new ArrayList<>();
        for (NetworkAttachment attachment : AtmosphereSystem.ATMOSPHERE.get(level).attachments()) {
            if (attachment.modules().get(AtmosphereSystem.ATMOSPHERE.moduleType()) instanceof AtmosphereNetwork room && room.flowField() != null) {
                fields.add(room.flowField());
            }
        }
        for (OutdoorWake wake : OutdoorWakeSystem.wakes(level)) {
            fields.add(wake.field());
        }
        return fields;
    }
}
