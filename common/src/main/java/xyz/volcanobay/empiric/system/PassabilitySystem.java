package xyz.volcanobay.empiric.system;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import xyz.volcanobay.empiric.api.atmosphere.flow.PassabilityModule;
import xyz.volcanobay.empiric.api.atmosphere.flow.PassabilitySection;
import xyz.volcanobay.empiric.api.attachment.ChunkAttachment;
import xyz.volcanobay.empiric.core.spatial.OctreeHit;
import xyz.volcanobay.empiric.core.spatial.OctreeMasks;

import java.util.*;

/**
 * Finds and keeps up to date the {@link PassabilitySection} snapshots of {@link FlowSystem#PASSABILITY}. Everything
 * here runs on the main thread. Workers get snapshots handed to them.
 */
public final class PassabilitySystem {

    private static final Map<Level, Set<PassabilityModule>> MODULES = new WeakHashMap<>();

    private PassabilitySystem() {
    }

    public static void track(PassabilityModule module) {
        MODULES.computeIfAbsent(module.chunk().getLevel(), key -> new LinkedHashSet<>()).add(module);
    }

    public static void untrack(PassabilityModule module) {
        Set<PassabilityModule> modules = MODULES.get(module.chunk().getLevel());
        if (modules != null) {
            modules.remove(module);
        }
    }

    /**
     * The passability modules attached in a level.
     */
    public static Set<PassabilityModule> modules(Level level) {
        Set<PassabilityModule> modules = MODULES.get(level);
        return modules == null ? Set.of() : Collections.unmodifiableSet(modules);
    }

    /**
     * The passability module of a chunk.
     *
     * @param create attach one when the chunk has none and {@link FlowSystem#PASSABILITY} is subscribed
     * @return the module, or null when the chunk isn't loaded or has none
     */
    public static PassabilityModule module(Level level, int chunkX, int chunkZ, boolean create) {
        McSystems.guard("PassabilitySystem.module");
        LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
        if (chunk == null) {
            return null;
        }
        ChunkAttachment attachment = ChunkAttachment.of(chunk);
        PassabilityModule module = FlowSystem.PASSABILITY.get(attachment);
        if (module == null && create && FlowSystem.PASSABILITY.isEnabled() && attachment.isActive()) {
            module = FlowSystem.PASSABILITY.attach(attachment);
        }
        return module;
    }

    /**
     * The up to date snapshot of a section, built now if needed.
     *
     * @return the snapshot, or null when passability isn't subscribed, the chunk isn't loaded or the section is outside
     * the level
     */
    public static PassabilitySection section(Level level, int chunkX, int sectionIndex, int chunkZ) {
        if (sectionIndex < 0 || sectionIndex >= level.getSectionsCount()) {
            return null;
        }
        PassabilityModule module = module(level, chunkX, chunkZ, true);
        return module == null ? null : module.section(sectionIndex);
    }

    /**
     * To be called on the server after a block or one of its octs changed.
     */
    public static void blockChanged(Level level, BlockPos pos) {
        if (!FlowSystem.PASSABILITY.isEnabled()) {
            return;
        }
        PassabilityModule module = module(level, pos.getX() >> 4, pos.getZ() >> 4, false);
        if (module != null) {
            module.invalidate(level.getSectionIndex(pos.getY()));
        }
    }

    /**
     * Walks a ray through the octs of a level and stops at the first one gas can't pass. Open sections and open 4³
     * cells are crossed in one step. Octs above and below the build height count as open.
     *
     * @param ox          the start in block coordinates
     * @param dx          the direction, which does not need to be normalized
     * @param maxDistance the furthest distance to travel, in blocks
     * @param hit         receives the oct coordinates of the hit, the face it was entered through ({@link OctreeMasks}
     *                    constants, -1 when the ray starts inside it) and the distance in blocks. Its value is unused.
     * @return true if the ray hit something, false when it reached {@code maxDistance} or an unloaded chunk, or when
     * passability isn't subscribed
     */
    public static boolean raycast(Level level, double ox, double oy, double oz, double dx, double dy, double dz, double maxDistance, OctreeHit hit) {
        McSystems.guard("PassabilitySystem.raycast");
        if (!FlowSystem.PASSABILITY.isEnabled()) {
            return false;
        }
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length == 0) {
            return false;
        }
        dx /= length;
        dy /= length;
        dz /= length;
        ox *= 2;
        oy *= 2;
        oz *= 2;
        double maxOcts = maxDistance * 2;
        int minOctY = level.getMinBuildHeight() * 2;
        int maxOctY = level.getMaxBuildHeight() * 2;
        int ix = (int) Math.floor(ox);
        int iy = (int) Math.floor(oy);
        int iz = (int) Math.floor(oz);
        double t = 0;
        int face = -1;
        while (true) {
            int size;
            if (iy < minOctY || iy >= maxOctY) {
                size = 32;
            } else {
                PassabilitySection section = section(level, ix >> 5, level.getSectionIndex(iy >> 1), iz >> 5);
                if (section == null) {
                    return false;
                }
                size = openRegion(section, ix & 31, iy & 31, iz & 31);
            }
            if (size == 0) {
                hit.x = ix;
                hit.y = iy;
                hit.z = iz;
                hit.value = 0;
                hit.face = face;
                hit.distance = t / 2;
                return true;
            }
            int minX = ix & -size;
            int minY = iy & -size;
            int minZ = iz & -size;
            double exitX = dx > 0 ? (minX + size - ox) / dx : dx < 0 ? (minX - ox) / dx : Double.POSITIVE_INFINITY;
            double exitY = dy > 0 ? (minY + size - oy) / dy : dy < 0 ? (minY - oy) / dy : Double.POSITIVE_INFINITY;
            double exitZ = dz > 0 ? (minZ + size - oz) / dz : dz < 0 ? (minZ - oz) / dz : Double.POSITIVE_INFINITY;
            double exit;
            if (exitX <= exitY && exitX <= exitZ) {
                exit = exitX;
                iy = clampFloor(oy + dy * exit, minY, size);
                iz = clampFloor(oz + dz * exit, minZ, size);
                ix = dx > 0 ? minX + size : minX - 1;
                face = dx > 0 ? OctreeMasks.NX : OctreeMasks.PX;
            } else if (exitY <= exitZ) {
                exit = exitY;
                ix = clampFloor(ox + dx * exit, minX, size);
                iz = clampFloor(oz + dz * exit, minZ, size);
                iy = dy > 0 ? minY + size : minY - 1;
                face = dy > 0 ? OctreeMasks.NY : OctreeMasks.PY;
            } else {
                exit = exitZ;
                ix = clampFloor(ox + dx * exit, minX, size);
                iy = clampFloor(oy + dy * exit, minY, size);
                iz = dz > 0 ? minZ + size : minZ - 1;
                face = dz > 0 ? OctreeMasks.NZ : OctreeMasks.PZ;
            }
            if (exit > maxOcts) {
                return false;
            }
            t = Math.max(t, exit);
        }
    }

    /**
     * Whether gas can pass an oct. Octs above and below the build height are open. False in an unloaded chunk or when
     * passability isn't subscribed.
     */
    public static boolean passable(Level level, long octX, long octY, long octZ) {
        if (!FlowSystem.PASSABILITY.isEnabled()) {
            return false;
        }
        if (octY < level.getMinBuildHeight() * 2L || octY >= level.getMaxBuildHeight() * 2L) {
            return true;
        }
        int x = (int) octX;
        int y = (int) octY;
        int z = (int) octZ;
        PassabilitySection section = section(level, x >> 5, level.getSectionIndex(y >> 1), z >> 5);
        return section != null && openRegion(section, x & 31, y & 31, z & 31) > 0;
    }

    private static int openRegion(PassabilitySection section, int x, int y, int z) {
        if (section.isUniformOpen()) {
            return 32;
        }
        if (section.isUniformSolid()) {
            return 0;
        }
        long mask = section.cellMask(PassabilitySection.cell(x >> 2, y >> 2, z >> 2));
        if (mask == OctreeMasks.ALL) {
            return 4;
        }
        return (mask & OctreeMasks.bit(x & 3, y & 3, z & 3)) != 0 ? 1 : 0;
    }

    private static int clampFloor(double coordinate, int min, int size) {
        return Math.max(min, Math.min(min + size - 1, (int) Math.floor(coordinate)));
    }

    /**
     * Counts of the built snapshots in a level, for debugging.
     */
    public static Stats stats(Level level) {
        Stats stats = new Stats();
        for (PassabilityModule module : modules(level)) {
            stats.chunks++;
            for (int i = 0; i < module.sectionCount(); i++) {
                PassabilitySection section = module.cached(i);
                if (section == null) {
                    continue;
                }
                if (section.isUniformOpen()) {
                    stats.uniformOpen++;
                } else if (section.isUniformSolid()) {
                    stats.uniformSolid++;
                } else {
                    stats.mixed++;
                }
                stats.bytes += section.memoryBytes();
            }
        }
        return stats;
    }

    public static final class Stats {

        public int chunks;
        public int uniformOpen;
        public int uniformSolid;
        public int mixed;
        public long bytes;
    }
}
