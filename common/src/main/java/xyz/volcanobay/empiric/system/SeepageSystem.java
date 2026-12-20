package xyz.volcanobay.empiric.system;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;
import org.joml.Vector3i;
import xyz.volcanobay.empiric.api.atmosphere.GasConstants;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.AtmosphereVoxels;
import xyz.volcanobay.empiric.api.atmosphere.flow.RoomField;
import xyz.volcanobay.empiric.api.atmosphere.flow.SealingBlockData;
import xyz.volcanobay.empiric.api.atmosphere.flow.SeepageModule;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.attachment.EmpiricAttachments;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalComponent;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.network.NetworkAttachment;
import xyz.volcanobay.empiric.api.network.NetworkSpace;
import xyz.volcanobay.empiric.api.oct.OctLevel;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.spatial.OctreeMasks;

import java.util.*;

/**
 * Seepage and blowouts through the blocks between rooms. From every face of a room, a path runs straight out through
 * the blocks behind it, at most {@link #MAX_DEPTH} octs, until it reaches the air of another room or open air.
 * <ul>
 *     <li>Through semi-sealed blocks only, it is a leak with conductance {@code SEEP_CONDUCTANCE / Σ(1/p)}, so the
 *     tightest layer rules. Any airtight block on the way stops it.</li>
 *     <li>Blocks with a {@code maxPressureDiffKpa} on the way break once the pressure difference between the two ends
 *     passes it.</li>
 * </ul>
 * The paths are cached per room and found again whenever rooms or the sealing data change. Main thread.
 */
public final class SeepageSystem {

    /**
     * How many octs deep a path through a wall may run.
     */
    public static final int MAX_DEPTH = 8;
    /**
     * Moles per second per pascal through one oct face of a path whose blocks all have permeability 1. A plank wall,
     * two octs at 0.002, lets a 6×6×6 block room lose half of a pressure difference in about a minute.
     */
    public static final double SEEP_CONDUCTANCE = 1.2e-3;
    /**
     * Ticks between seepage steps.
     */
    public static final int INTERVAL = 20;
    /**
     * The most blocks a pressure difference breaks in one level per step.
     */
    public static final int MAX_BREAKS = 4;

    private static int generation;
    private static int timer;

    private SeepageSystem() {
    }

    /**
     * Drops every cached path, after rooms or the sealing data changed.
     */
    @ApiStatus.Internal
    public static void changed() {
        generation++;
        EmpiricAttachments.LEVEL.forEachLoaded(Side.SERVER, attachment -> {
            SeepageModule module = FlowSystem.SEEPAGE.get(attachment);
            if (module != null) {
                module.setPaths(null);
            }
        });
    }

    public static void tick(MinecraftServer server) {
        if (!FlowSystem.SEEPAGE.isEnabled() && !FlowSystem.BLOWOUTS.isEnabled()) {
            return;
        }
        if (++timer < INTERVAL) {
            return;
        }
        timer = 0;
        for (ServerLevel level : server.getAllLevels()) {
            step(level, INTERVAL / 20.0);
        }
    }

    /**
     * Runs one step of seepage and blowouts in a level, as if {@code seconds} had passed.
     */
    public static void step(ServerLevel level, double seconds) {
        step(level, seconds, null);
    }

    /**
     * Like {@link #step(ServerLevel, double)}, but breaks blocks only inside {@code area} when it is given.
     */
    @VisibleForTesting
    public static void step(ServerLevel level, double seconds, @Nullable BoundingBox area) {
        boolean seeping = FlowSystem.SEEPAGE.isEnabled();
        boolean breaking = FlowSystem.BLOWOUTS.isEnabled();
        if (!seeping && !breaking) {
            return;
        }
        NetworkSpace<AtmosphereNetwork> space = AtmosphereSystem.ATMOSPHERE.get(level);
        space.flush();
        Paths paths = paths(level, space);
        if (breaking) {
            blowouts(level, paths, area);
        }
        if (seeping) {
            for (Map.Entry<AtmosphereNetwork, List<Pair>> entry : paths.pairs.entrySet()) {
                for (Pair pair : entry.getValue()) {
                    seep(entry.getKey(), pair, seconds);
                }
            }
        }
    }

    /**
     * The leaks between a room and the rooms or open air around it, found now.
     */
    public static List<Pair> pairs(AtmosphereNetwork room) {
        Level level = room.level();
        if (!(level instanceof ServerLevel serverLevel)) {
            return List.of();
        }
        List<Pair> pairs = new ArrayList<>();
        walk(serverLevel, AtmosphereSystem.ATMOSPHERE.get(level), room, pairs, new ArrayList<>(), false);
        return pairs;
    }

    private static Paths paths(ServerLevel level, NetworkSpace<AtmosphereNetwork> space) {
        int sealing = SealingSystem.generation();
        SeepageModule module = FlowSystem.module(FlowSystem.SEEPAGE, level);
        Paths cached = module == null ? null : module.paths();
        if (cached != null && cached.generation == generation && cached.sealing == sealing) {
            return cached;
        }
        Paths paths = new Paths(generation, sealing);
        for (NetworkAttachment attachment : space.attachments()) {
            if (attachment.modules().get(AtmosphereSystem.ATMOSPHERE.moduleType()) instanceof AtmosphereNetwork room && !room.isWorldAtmosphere()) {
                List<Pair> pairs = new ArrayList<>();
                walk(level, space, room, pairs, paths.breakables, true);
                if (!pairs.isEmpty()) {
                    paths.pairs.put(room, pairs);
                }
            }
        }
        if (module != null) {
            module.setPaths(paths);
        }
        return paths;
    }

    /**
     * Follows a path out of every boundary face of a room. Leaks go into {@code pairs}, merged by the network and the
     * filter at the far end, and breakable blocks into {@code breakables}. With {@code owned}, a pair between two rooms
     * is kept only by the room with the lower id, so it moves gas once.
     */
    private static void walk(ServerLevel level, NetworkSpace<AtmosphereNetwork> space, AtmosphereNetwork room, List<Pair> pairs, List<Breakable> breakables, boolean owned) {
        OctLevel octLevel = OctLevel.get(level);
        Map<Object, Pair> byKey = new LinkedHashMap<>();
        Map<BlockPos, Breakable> found = new HashMap<>();
        room.forEachBoundary((x, y, z, direction) -> {
            Vector3i step = step(direction);
            double resistance = 0;
            boolean airtight = false;
            Set<Chemical> blocked = new HashSet<>();
            List<BlockPos> limited = new ArrayList<>();
            AtmosphereNetwork far = null;
            Vector3i oct = new Vector3i((int) x, (int) y, (int) z);
            long ox = x;
            long oy = y;
            long oz = z;
            for (int depth = 0; depth < MAX_DEPTH; depth++) {
                OctPos pos = new OctPos(ox, oy, oz);
                BlockState state = octLevel.getBlockState(pos);
                int voxelClass = AtmosphereVoxels.classify(state);
                if (AtmosphereVoxels.passes(voxelClass)) {
                    far = space.getNetwork(ox, oy, oz);
                    break;
                }
                SealingBlockData data = SealingSystem.DATA.get(state);
                if (data.maxPressureDiffKpa > 0 && !limited.contains(pos.pos())) {
                    limited.add(pos.pos());
                }
                if (voxelClass == AtmosphereVoxels.SEEP) {
                    resistance += 1 / SealingSystem.permeability(state);
                    filter(data, blocked);
                } else {
                    airtight = true;
                    if (data.maxPressureDiffKpa <= 0) {
                        return;
                    }
                }
                ox += step.x;
                oy += step.y;
                oz += step.z;
            }
            if (far == null || far == room) {
                return;
            }
            AtmosphereNetwork other = far;
            for (BlockPos pos : limited) {
                double limit = SealingSystem.DATA.get(level.getBlockState(pos)).maxPressureDiffKpa * 1000;
                found.computeIfAbsent(pos, key -> new Breakable(key, limit, room, other));
            }
            if (airtight || resistance <= 0 || blocked.contains(null)) {
                return;
            }
            if (owned && !other.isWorldAtmosphere() && other.id() < room.id()) {
                return;
            }
            Pair pair = byKey.computeIfAbsent(List.of(other, blocked), key -> new Pair(room, other, Set.copyOf(blocked)));
            double conductance = SEEP_CONDUCTANCE / resistance;
            pair.conductance += conductance;
            pair.ends.add(new End(oct.sub(step, new Vector3i()), new Vector3i((int) ox, (int) oy, (int) oz), conductance));
        });
        pairs.addAll(byKey.values());
        breakables.addAll(found.values());
    }

    private static void filter(SealingBlockData data, Set<Chemical> blocked) {
        if (data.blockedPhases.contains(Volume.State.GAS)) {
            blocked.add(null);
        }
        for (ResourceLocation id : data.blockedChemicals) {
            Chemical chemical = ChemicalRegistry.getChemical(id.toString());
            if (chemical != null) {
                blocked.add(chemical);
            }
        }
    }

    private static void blowouts(ServerLevel level, Paths paths, @Nullable BoundingBox area) {
        int broken = 0;
        for (Breakable breakable : paths.breakables) {
            if (broken >= MAX_BREAKS) {
                return;
            }
            if (area != null && !area.isInside(breakable.pos)) {
                continue;
            }
            if (!breakable.near.isAttached() || !breakable.far.isAttached()) {
                continue;
            }
            double height = AtmosphereSystem.worldHeight(level, breakable.pos.getX() + 0.5, breakable.pos.getY() + 0.5, breakable.pos.getZ() + 0.5);
            double difference = Math.abs(outside(level, breakable.near, height).getGasPressure() - outside(level, breakable.far, height).getGasPressure());
            BlockState state = level.getBlockState(breakable.pos);
            if (difference > breakable.limit && !state.isAir() && SealingSystem.DATA.get(state).maxPressureDiffKpa > 0) {
                level.destroyBlock(breakable.pos, false);
                broken++;
                changed();
            }
        }
    }

    /**
     * Moves the gas one leak carries in {@code seconds}. The difference closes as {@code 1 − exp(−G·R·T·(1/Va + 1/Vb)·t)},
     * which never overshoots. Open air is a reservoir that nothing changes.
     */
    private static void seep(AtmosphereNetwork room, Pair pair, double seconds) {
        if (!room.isAttached() || !pair.far.isAttached()) {
            return;
        }
        Volume near = room.getVolume();
        Volume far = pair.far.getVolume();
        if (far.isReservoir() && !pair.ends.isEmpty()) {
            Vector3i at = pair.ends.getFirst().far;
            far = AtmosphereSystem.outsideAt(room.level(), far, AtmosphereSystem.worldHeight(room.level(), (at.x + 0.5) / 2, (at.y + 0.5) / 2, (at.z + 0.5) / 2));
        }
        double difference = near.getGasPressure() - far.getGasPressure();
        if (difference == 0) {
            return;
        }
        boolean outward = difference > 0;
        AtmosphereNetwork fromRoom = outward ? room : pair.far;
        AtmosphereNetwork toRoom = outward ? pair.far : room;
        Volume from = outward ? near : far;
        Volume to = outward ? far : near;
        double kelvin = from.getTemperature();
        double total = from.getStateTotal(Volume.State.GAS);
        if (kelvin <= 0 || total <= 0) {
            return;
        }
        double stiffness = GasConstants.R * kelvin * (inverse(near) + inverse(far));
        if (stiffness <= 0) {
            return;
        }
        double moles = (1 - Math.exp(-pair.conductance * stiffness * seconds)) * Math.abs(difference) / stiffness;
        Map<Chemical, Double> moved = new HashMap<>();
        for (Map.Entry<Chemical, ChemicalComponent> entry : from.getChemicalComponentsList().entrySet()) {
            double amount = entry.getValue().getAmount(Volume.State.GAS);
            if (amount > 0 && !pair.blocked.contains(entry.getKey())) {
                moved.put(entry.getKey(), moles * amount / total);
            }
        }
        if (moved.isEmpty()) {
            return;
        }
        RoomField fromField = from.isReservoir() ? null : fromRoom.flowField();
        RoomField toField = to.isReservoir() ? null : toRoom.flowField();
        for (Map.Entry<Chemical, Double> entry : moved.entrySet()) {
            Chemical chemical = entry.getKey();
            double amount = entry.getValue();
            if (!from.isReservoir()) {
                amount = Math.min(amount, from.getChemicalAmount(chemical, Volume.State.GAS));
                spread(fromField, pair, outward, true, chemical, amount, kelvin, 0);
                from.addChemical(chemical, -amount, Volume.State.GAS);
            }
            if (!to.isReservoir()) {
                RoomField.mixIn(to, chemical, amount, kelvin);
                spread(toField, pair, outward, false, chemical, amount, kelvin, to.getTemperature());
            }
        }
        if (!from.isReservoir()) {
            fromRoom.markDirty();
        }
        if (!to.isReservoir()) {
            toRoom.markDirty();
        }
    }

    /**
     * Takes gas out of, or puts it into, the cells at one side of a leak, by each path's share of its conductance.
     */
    private static void spread(RoomField field, Pair pair, boolean outward, boolean leaving, Chemical chemical, double moles, double arriving, double mixed) {
        if (field == null || pair.conductance <= 0) {
            return;
        }
        boolean nearSide = outward == leaving;
        for (End end : pair.ends) {
            Vector3i at = nearSide ? end.near : end.far;
            int cell = field.cellAt(at.x, at.y, at.z);
            if (cell < 0) {
                continue;
            }
            double share = moles * end.conductance / pair.conductance;
            if (leaving) {
                field.take(cell, chemical, share);
            } else {
                field.inject(cell, chemical, share, arriving, mixed);
            }
        }
    }

    private static Volume outside(Level level, AtmosphereNetwork network, double height) {
        Volume volume = network.getVolume();
        return volume.isReservoir() ? AtmosphereSystem.outsideAt(level, volume, height) : volume;
    }

    private static double inverse(Volume volume) {
        if (volume.isReservoir()) {
            return 0;
        }
        double space = volume.getGasSpace();
        return space > 0 ? 1 / space : 0;
    }

    private static Vector3i step(int direction) {
        return switch (direction) {
            case OctreeMasks.NX -> new Vector3i(-1, 0, 0);
            case OctreeMasks.PX -> new Vector3i(1, 0, 0);
            case OctreeMasks.NY -> new Vector3i(0, -1, 0);
            case OctreeMasks.PY -> new Vector3i(0, 1, 0);
            case OctreeMasks.NZ -> new Vector3i(0, 0, -1);
            default -> new Vector3i(0, 0, 1);
        };
    }

    /**
     * Every leak between a room and one other room or open air that lets the same gases through.
     */
    public static final class Pair {

        private final AtmosphereNetwork near;
        private final AtmosphereNetwork far;
        private final Set<Chemical> blocked;
        private final List<End> ends = new ArrayList<>();
        private double conductance;

        private Pair(AtmosphereNetwork near, AtmosphereNetwork far, Set<Chemical> blocked) {
            this.near = near;
            this.far = far;
            this.blocked = blocked;
        }

        public AtmosphereNetwork near() {
            return near;
        }

        public AtmosphereNetwork far() {
            return far;
        }

        /**
         * The chemicals the blocks on its paths keep back.
         */
        public Set<Chemical> blocked() {
            return blocked;
        }

        /**
         * In mol/(s·Pa), summed over its paths.
         */
        public double conductance() {
            return conductance;
        }

        /**
         * How many oct faces of the room it leaks through.
         */
        public int paths() {
            return ends.size();
        }
    }

    private record End(Vector3i near, Vector3i far, double conductance) {
    }

    private record Breakable(BlockPos pos, double limit, AtmosphereNetwork near, AtmosphereNetwork far) {
    }

    @ApiStatus.Internal
    public static final class Paths {

        private final int generation;
        private final int sealing;
        private final Map<AtmosphereNetwork, List<Pair>> pairs = new LinkedHashMap<>();
        private final List<Breakable> breakables = new ArrayList<>();

        private Paths(int generation, int sealing) {
            this.generation = generation;
            this.sealing = sealing;
        }
    }
}
