package xyz.volcanobay.empiric.system;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3i;
import xyz.volcanobay.empiric.api.atmosphere.GasConstants;
import xyz.volcanobay.empiric.api.atmosphere.LevelAtmosphere;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.JetSource;
import xyz.volcanobay.empiric.api.atmosphere.flow.JetsModule;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.attachment.EmpiricAttachments;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.spatial.OctreeHit;
import xyz.volcanobay.empiric.networking.packet.WindS2CPacket;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Jets of gas. Each tick a {@link JetSource} runs, its gas goes in {@link #FREE_DISTANCE} out of the nozzle, or just short
 * of the first wall within {@link #REACH}. There its momentum follows the wall, and what the wall stops spreads out
 * along it. With {@code FLOW} on the gas and momentum go into the room's cells, or into an outdoor wake. Without it the
 * gas still goes into the room's volume. Within {@link #CONE_REACH} the jet itself pushes entities, as a round free jet
 * that slows and widens with distance. Main thread.
 */
public final class JetSystem {

    /**
     * How far a jet looks for a wall, in blocks.
     */
    public static final double REACH = 3;
    /**
     * Where the gas of a jet that hits nothing goes in, in blocks from its nozzle.
     */
    public static final double FREE_DISTANCE = 2.5;
    /**
     * How far short of the wall a jet that hits one puts its gas, in blocks.
     */
    public static final double WALL_GAP = 0.5;
    /**
     * How far a jet pushes entities, in blocks, unless a wall is nearer.
     */
    public static final double CONE_REACH = 6;
    /**
     * How many nozzle widths a jet keeps its exhaust speed for, before it slows as {@code 1/x}.
     */
    public static final double CORE_LENGTH = 6;
    /**
     * How fast a jet's half-width grows with distance.
     */
    public static final double SPREAD = 0.1;

    private static final int NORMAL_RADIUS = 2;
    private static final double NOZZLE_OFFSET = 1.0E-6;
    private static final double STREAM_LENGTH = 10;
    private static final double STREAM_SPACING = 2;

    private JetSystem() {
    }

    /**
     * Drops what the jets left for this tick, when the segment turns off.
     */
    @ApiStatus.Internal
    public static void clear() {
        EmpiricAttachments.LEVEL.forEachLoaded(Side.SERVER, attachment -> {
            JetsModule module = FlowSystem.JETS.get(attachment);
            if (module != null) {
                module.clear();
            }
        });
    }

    /**
     * Runs a jet for this tick. Call it every tick the jet runs, before entity drag. Does nothing while {@code JETS}
     * is off, or on the client.
     *
     * @return Where its gas and force went, or null when it did nothing
     */
    @Nullable
    public static Placement emit(Level level, JetSource source) {
        if (!(level instanceof ServerLevel serverLevel) || !FlowSystem.JETS.isEnabled()) {
            return null;
        }
        Placement placement = place(serverLevel, source);
        JetsModule module = FlowSystem.module(FlowSystem.JETS, level);
        if (module != null) {
            module.placements().add(placement);
        }
        inject(serverLevel, source, placement);
        gusts(serverLevel, source, placement);
        return placement;
    }

    /**
     * The jets that ran in a level this tick, or last tick once the tick ended.
     */
    public static List<Placement> placements(Level level) {
        JetsModule module = FlowSystem.module(FlowSystem.JETS, level);
        return module == null ? List.of() : List.copyOf(module.placements());
    }

    /**
     * Where a jet's gas goes in and where its force goes, without changing anything. A jet that hits nothing shares its
     * push along the open air ahead of it, up to 10 blocks, the distance a narrow jet takes to grow as wide as a cell. One that hits a wall keeps the part of its push along the wall. The part into the wall spreads
     * evenly to the open octs a cell to each side along it, so it fans out and nets to nothing.
     */
    public static Placement place(Level level, JetSource source) {
        Vec3 direction = source.direction();
        Vec3 origin = nozzle(source);
        Vector3d force = new Vector3d(direction.x, direction.y, direction.z).mul(source.thrust());
        OctreeHit hit = new OctreeHit();
        boolean blocked = PassabilitySystem.raycast(level, origin.x, origin.y, origin.z, direction.x, direction.y, direction.z, REACH, hit);
        if (!blocked) {
            Vec3 point = origin.add(direction.scale(FREE_DISTANCE));
            return new Placement(source, point, Double.POSITIVE_INFINITY, new Vector3d(), stream(level, origin, direction, force));
        }
        Vec3 point = origin.add(direction.scale(Math.max(0, hit.distance - WALL_GAP)));
        OctPos oct = oct(point);
        Vector3d normal = normal(level, oct, hit.face);
        List<Push> pushes = new ArrayList<>();
        double into = force.dot(normal);
        if (into >= 0) {
            pushes.add(new Push(point, force));
            return new Placement(source, point, hit.distance, normal, pushes);
        }
        Vector3d along = new Vector3d(force).sub(new Vector3d(normal).mul(into));
        pushes.add(new Push(point, along));
        List<Vector3i> open = new ArrayList<>();
        int axis = dominantAxis(normal);
        for (int other = 0; other < 3; other++) {
            if (other == axis) {
                continue;
            }
            for (int sign = -1; sign <= 1; sign += 2) {
                Vector3i step = new Vector3i();
                step.setComponent(other, sign);
                if (opensTowards(level, oct, step)) {
                    open.add(step);
                }
            }
        }
        for (Vector3i step : open) {
            Vec3 side = point.add(step.x * 2.0, step.y * 2.0, step.z * 2.0);
            pushes.add(new Push(side, new Vector3d(step.x, step.y, step.z).mul(-into / open.size())));
        }
        return new Placement(source, point, hit.distance, normal, pushes);
    }

    private static List<Push> stream(Level level, Vec3 origin, Vec3 direction, Vector3d force) {
        OctreeHit hit = new OctreeHit();
        boolean blocked = PassabilitySystem.raycast(level, origin.x, origin.y, origin.z, direction.x, direction.y, direction.z, STREAM_LENGTH, hit);
        double open = blocked ? hit.distance : STREAM_LENGTH;
        int count = Math.max(1, (int) Math.floor(open / STREAM_SPACING));
        double total = 0;
        for (int i = 0; i < count; i++) {
            total += 1.0 / (i + 1);
        }
        List<Push> pushes = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            pushes.add(new Push(origin.add(direction.scale((i + 0.5) * STREAM_SPACING)), new Vector3d(force).mul(1.0 / (i + 1) / total)));
        }
        return pushes;
    }

    private static void inject(ServerLevel level, JetSource source, Placement placement) {
        OctPos oct = oct(placement.point());
        double seconds = 1.0 / 20;
        double moles = source.molesPerSecond() * seconds;
        for (Map.Entry<Chemical, Double> entry : source.composition().entrySet()) {
            RoomFlowSystem.inject(level, oct, entry.getKey(), moles * entry.getValue(), source.kelvin());
        }
        for (Push push : placement.pushes()) {
            RoomFlowSystem.kick(level, oct(push.point()), new Vector3d(push.force()).mul(seconds));
        }
    }

    /**
     * Works out the jet's wind at every entity in its cone, for {@link #endTick} or entity drag to apply.
     */
    private static void gusts(ServerLevel level, JetSource source, Placement placement) {
        if (source.exhaustSpeed() <= 0 || source.massFlow() <= 0) {
            return;
        }
        Vec3 origin = nozzle(source);
        Vec3 direction = source.direction();
        double reach = Math.min(CONE_REACH, placement.hitDistance());
        AtmosphereNetwork network = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(oct(origin));
        LevelAtmosphere air = AtmosphereSystem.ambientAt(level, AtmosphereSystem.worldHeight(level, origin.x, origin.y, origin.z));
        double pressure = air.pressure * 1000;
        double kelvin = air.temperature + 273.15;
        if (network != null && !network.isWorldAtmosphere()) {
            Volume volume = network.getVolume();
            pressure = volume.getGasPressure();
            kelvin = volume.getTemperature();
        }
        double exhaustDensity = pressure * source.molarMass() / (GasConstants.R * source.kelvin());
        double ambientDensity = pressure * GasConstants.AIR_MOLAR_MASS / (GasConstants.R * kelvin);
        if (exhaustDensity <= 0 || ambientDensity <= 0) {
            return;
        }
        double width = Math.sqrt(4 * source.massFlow() / (exhaustDensity * source.exhaustSpeed()) / Math.PI);
        Vec3 end = origin.add(direction.scale(reach));
        double margin = SPREAD * reach * 3 + 1;
        AABB box = new AABB(origin, end).inflate(margin);
        for (Entity entity : level.getEntities((Entity) null, box, EntityDragSystem::pushable)) {
            Vec3 offset = entity.getBoundingBox().getCenter().subtract(origin);
            double along = offset.dot(direction);
            if (along <= 0 || along > reach) {
                continue;
            }
            double across = offset.subtract(direction.scale(along)).length();
            double speed = speedAt(source.exhaustSpeed(), width, along, across);
            if (speed <= 0) {
                continue;
            }
            JetsModule module = FlowSystem.module(FlowSystem.JETS, level);
            if (module == null) {
                return;
            }
            Gust gust = module.gusts().computeIfAbsent(entity, key -> new Gust(new Vector3d(), ambientDensity));
            gust.wind().add(direction.x * speed, direction.y * speed, direction.z * speed);
        }
    }

    /**
     * The speed in m/s of a round free jet at {@code along} m down its axis and {@code across} m off it. It keeps its
     * exhaust speed for {@link #CORE_LENGTH} nozzle widths, then slows as {@code 1/x}, with a bell-shaped profile whose
     * half-width grows by {@link #SPREAD} per m. Zero past three half-widths.
     */
    public static double speedAt(double exhaustSpeed, double width, double along, double across) {
        if (along <= 0) {
            return 0;
        }
        double centre = exhaustSpeed * Math.min(1, CORE_LENGTH * width / along);
        double half = Math.max(width / 2, SPREAD * along);
        if (across > 3 * half) {
            return 0;
        }
        return centre * Math.exp(-Math.log(2) * (across / half) * (across / half));
    }

    /**
     * Hands entity drag the jets' wind at an entity it is about to push, which then isn't pushed again.
     */
    @ApiStatus.Internal
    public static Vector3d takeWind(Entity entity) {
        JetsModule module = FlowSystem.module(FlowSystem.JETS, entity.level());
        Gust gust = module == null ? null : module.gusts().remove(entity);
        return gust == null ? new Vector3d() : gust.wind();
    }

    /**
     * Pushes the entities the jets reached that entity drag didn't, and ends the jets' tick.
     */
    public static void endTick(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            endTick(level);
        }
    }

    /**
     * Like {@link #endTick(MinecraftServer)} for one level.
     */
    public static void endTick(ServerLevel level) {
        JetsModule module = FlowSystem.module(FlowSystem.JETS, level);
        if (module == null) {
            return;
        }
        Map<Entity, Gust> gusts = module.takeGusts();
        for (Map.Entry<Entity, Gust> entry : gusts.entrySet()) {
            Entity entity = entry.getKey();
            Gust gust = entry.getValue();
            if (!entity.isAlive()) {
                continue;
            }
            if (entity instanceof ServerPlayer player) {
                PacketTarget.player(player).trySend(new WindS2CPacket((float) gust.wind().x, (float) gust.wind().y, (float) gust.wind().z, (float) gust.density()));
                continue;
            }
            EntityDragSystem.push(entity, gust.density(), gust.wind());
        }
    }

    /**
     * Starts a new tick of jet records. Server tick, before modules run.
     */
    public static void beginTick(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            JetsModule module = FlowSystem.module(FlowSystem.JETS, level);
            if (module != null) {
                module.placements().clear();
            }
        }
    }

    /**
     * The wall's outward normal near an oct, from where the closed octs around it lie. Falls back on the face the ray
     * entered through when they balance out.
     */
    private static Vector3d normal(Level level, OctPos oct, int face) {
        Vector3d sum = new Vector3d();
        for (int dx = -NORMAL_RADIUS; dx <= NORMAL_RADIUS; dx++) {
            for (int dy = -NORMAL_RADIUS; dy <= NORMAL_RADIUS; dy++) {
                for (int dz = -NORMAL_RADIUS; dz <= NORMAL_RADIUS; dz++) {
                    if ((dx != 0 || dy != 0 || dz != 0) && !PassabilitySystem.passable(level, oct.getLongX() + dx, oct.getLongY() + dy, oct.getLongZ() + dz)) {
                        double weight = 1.0 / (dx * dx + dy * dy + dz * dz);
                        sum.sub(dx * weight, dy * weight, dz * weight);
                    }
                }
            }
        }
        if (sum.lengthSquared() > 1.0E-9) {
            return sum.normalize();
        }
        return switch (face) {
            case 0 -> new Vector3d(-1, 0, 0);
            case 1 -> new Vector3d(1, 0, 0);
            case 2 -> new Vector3d(0, -1, 0);
            case 3 -> new Vector3d(0, 1, 0);
            case 4 -> new Vector3d(0, 0, -1);
            case 5 -> new Vector3d(0, 0, 1);
            default -> new Vector3d();
        };
    }

    private static int dominantAxis(Vector3d vector) {
        double x = Math.abs(vector.x);
        double y = Math.abs(vector.y);
        double z = Math.abs(vector.z);
        if (x >= y && x >= z) {
            return 0;
        }
        return y >= z ? 1 : 2;
    }

    /**
     * Whether the octs a cell over from {@code oct} along {@code step} are open all the way there.
     */
    private static boolean opensTowards(Level level, OctPos oct, Vector3i step) {
        for (int distance = 1; distance <= 4; distance++) {
            if (!PassabilitySystem.passable(level, oct.getLongX() + (long) step.x * distance, oct.getLongY() + (long) step.y * distance, oct.getLongZ() + (long) step.z * distance)) {
                return false;
            }
        }
        return true;
    }

    private static Vec3 nozzle(JetSource source) {
        return source.origin().add(source.direction().scale(NOZZLE_OFFSET));
    }

    private static OctPos oct(Vec3 point) {
        return new OctPos((long) Math.floor(point.x * 2), (long) Math.floor(point.y * 2), (long) Math.floor(point.z * 2));
    }

    /**
     * Where a jet put its gas and force this tick.
     *
     * @param point       Where its gas went in, in block coordinates
     * @param hitDistance How far its nozzle is from the wall it hit in blocks, infinite when it hit none
     * @param normal      The outward normal of the wall it hit, zero when it hit none
     * @param pushes      Its force, in N, and where each part went
     */
    public record Placement(JetSource source, Vec3 point, double hitDistance, Vector3d normal, List<Push> pushes) {

        /**
         * The sum of its pushes in N.
         */
        public Vector3d force() {
            Vector3d total = new Vector3d();
            for (Push push : pushes) {
                total.add(push.force());
            }
            return total;
        }
    }

    /**
     * A share of a jet's force in N, and the point in block coordinates it goes into.
     */
    public record Push(Vec3 point, Vector3d force) {
    }

    @ApiStatus.Internal
    public record Gust(Vector3d wind, double density) {
    }
}
