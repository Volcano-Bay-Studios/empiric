package xyz.volcanobay.empiric.client.overlay;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import xyz.volcanobay.empiric.api.attachment.ChunkAttachment;
import xyz.volcanobay.empiric.api.temperature.TemperatureModule;
import xyz.volcanobay.empiric.core.spatial.SpatialPos;
import xyz.volcanobay.empiric.system.TemperatureSystem;

import java.util.*;

public final class TemperatureOverlay implements OverlayLayer {

    public static final TemperatureOverlay INSTANCE = new TemperatureOverlay();

    private static final double CELL_SIZE = 0.5;
    private static final int REBUILDS_PER_TICK = 8;
    private static final int FADE_RANGE = 100;
    private static final double EASE = 1 - Math.exp(-0.05 / 0.5);
    private static final double SNAP = 0.05;
    private static final int[][] STOPS = {
            {TemperatureModule.MIN, 0xffffff}, {-400, 0xe0f4ff}, {-150, 0x4662d7}, {0, 0x36aaf9}, {150, 0x1ae4b6}, {250, 0x72fe5e},
            {400, 0xc8ef34}, {600, 0xfaba39}, {1000, 0xf66b19}, {2000, 0xca2a04}, {TemperatureModule.MAX, 0x7a0000}
    };

    private final Map<Section, OverlayMesh> meshes = new HashMap<>();
    private final Set<Section> dirty = new HashSet<>();
    private final Set<Section> moving = new HashSet<>();
    private final Map<Section, double[]> displayed = new HashMap<>();
    private int radius;

    private TemperatureOverlay() {
    }

    public static int color(int ambient, int offset) {
        int temperature = ambient + offset;
        int stop = 0;
        while (stop < STOPS.length - 2 && temperature >= STOPS[stop + 1][0]) {
            stop++;
        }
        int[] low = STOPS[stop];
        int[] high = STOPS[stop + 1];
        float t = Mth.clamp((temperature - low[0]) / (float) (high[0] - low[0]), 0, 1);
        int alpha = Math.round(Mth.clamp(Math.abs(offset) / (float) FADE_RANGE, 0, 1) * 255);
        return (alpha << 24) | lerp(t, low[1], high[1]);
    }

    private static int lerp(float t, int from, int to) {
        int r = Mth.lerpInt(t, (from >> 16) & 255, (to >> 16) & 255);
        int g = Mth.lerpInt(t, (from >> 8) & 255, (to >> 8) & 255);
        int b = Mth.lerpInt(t, from & 255, to & 255);
        return (r << 16) | (g << 8) | b;
    }

    public void show(int radius) {
        this.radius = radius;
        if (radius <= 0) {
            clear();
        }
    }

    public int radius() {
        return radius;
    }

    public int meshCount() {
        return meshes.size();
    }

    public void changed(ChunkPos chunk, int section) {
        if (radius > 0) {
            dirty.add(new Section(chunk.toLong(), section));
        }
    }

    @Override
    public boolean isVisible() {
        return radius > 0;
    }

    @Override
    public boolean throughBlocks() {
        return false;
    }

    @Override
    public float opacity() {
        return 0.6f;
    }

    @Override
    public void tick() {
        Level level = Minecraft.getInstance().level;
        Player player = Minecraft.getInstance().player;
        if (radius <= 0 || level == null || player == null) {
            return;
        }
        Set<Section> wanted = new HashSet<>();
        int budget = REBUILDS_PER_TICK;
        int minChunkX = Mth.floor((player.getX() - radius) / 16);
        int maxChunkX = Mth.floor((player.getX() + radius) / 16);
        int minChunkZ = Mth.floor((player.getZ() - radius) / 16);
        int maxChunkZ = Mth.floor((player.getZ() + radius) / 16);
        int minSection = level.getSectionIndex(Mth.floor(player.getY() - radius));
        int maxSection = level.getSectionIndex(Mth.floor(player.getY() + radius));
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                TemperatureModule module = module(level, chunkX, chunkZ);
                if (module == null) {
                    continue;
                }
                for (int section : module.sections.keySet()) {
                    if (section < minSection || section > maxSection) {
                        continue;
                    }
                    Section key = new Section(ChunkPos.asLong(chunkX, chunkZ), section);
                    wanted.add(key);
                    double[] target = module.sections.get(section);
                    if (!meshes.containsKey(key)) {
                        if (budget > 0) {
                            budget--;
                            dirty.remove(key);
                            moving.remove(key);
                            displayed.put(key, target.clone());
                            replace(key, build(level, module, chunkX, chunkZ, section, key));
                        }
                        continue;
                    }
                    if (dirty.remove(key)) {
                        moving.add(key);
                    }
                    if (moving.contains(key) && budget > 0) {
                        budget--;
                        if (!ease(displayed.get(key), target)) {
                            moving.remove(key);
                        }
                        replace(key, build(level, module, chunkX, chunkZ, section, key));
                    }
                }
            }
        }
        Iterator<Map.Entry<Section, OverlayMesh>> entries = meshes.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<Section, OverlayMesh> entry = entries.next();
            if (!wanted.contains(entry.getKey())) {
                if (entry.getValue() != null) {
                    entry.getValue().close();
                }
                entries.remove();
            }
        }
        dirty.retainAll(wanted);
        moving.retainAll(wanted);
        displayed.keySet().retainAll(wanted);
    }

    private static boolean ease(double[] current, double[] target) {
        double largest = 0;
        for (int i = 0; i < TemperatureModule.CELLS; i++) {
            largest = Math.max(largest, Math.abs(target[i] - current[i]));
        }
        if (largest <= SNAP) {
            System.arraycopy(target, 0, current, 0, TemperatureModule.CELLS);
            return false;
        }
        for (int i = 0; i < TemperatureModule.CELLS; i++) {
            current[i] += (target[i] - current[i]) * EASE;
        }
        return true;
    }

    private void replace(Section key, OverlayMesh mesh) {
        OverlayMesh old = meshes.put(key, mesh);
        if (old != null) {
            old.close();
        }
    }

    private static TemperatureModule module(Level level, int chunkX, int chunkZ) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
        return chunk == null ? null : ChunkAttachment.of(chunk).modules().get(TemperatureSystem.TEMPERATURE);
    }

    private OverlayMesh build(Level level, TemperatureModule module, int chunkX, int chunkZ, int section, Section key) {
        double[] values = displayed.get(key);
        if (values == null) {
            values = module.sections.get(section);
        }
        if (values == null) {
            return null;
        }
        double resting = module.restingKelvin(section);
        long baseX = chunkX * (long) TemperatureModule.SIZE;
        long baseY = (long) (level.getMinSection() + section) * TemperatureModule.SIZE;
        long baseZ = chunkZ * (long) TemperatureModule.SIZE;
        List<SpatialPos> cells = new ArrayList<>();
        for (int i = 0; i < TemperatureModule.CELLS; i++) {
            if (TemperatureModule.delta(values[i], resting) != 0) {
                cells.add(new SpatialPos(baseX + ((i >> 10) & 31), baseY + ((i >> 5) & 31), baseZ + (i & 31)));
            }
        }
        int restingTenths = TemperatureModule.tenths(resting);
        Lookup lookup = new Lookup(level, resting, displayed);
        return OverlayMesh.build(CELL_SIZE, cells, (x, y, z) -> lookup.get(x, y, z) != 0, (x, y, z) -> color(restingTenths, lookup.get(x, y, z)));
    }

    @Override
    public void render(Matrix4fc view, Matrix4fc projection, Vec3 camera) {
        for (OverlayMesh mesh : meshes.values()) {
            if (mesh != null) {
                mesh.draw(view, projection, camera);
            }
        }
    }

    @Override
    public void clear() {
        for (OverlayMesh mesh : meshes.values()) {
            if (mesh != null) {
                mesh.close();
            }
        }
        meshes.clear();
        dirty.clear();
        moving.clear();
        displayed.clear();
    }

    private record Section(long chunk, int section) {
    }

    /**
     * Reads temperatures across chunk and section borders, caching the last chunk looked up.
     */
    private static final class Lookup {

        private final Level level;
        private long cachedChunk = Long.MIN_VALUE;
        private final double resting;
        private final Map<Section, double[]> displayed;
        private TemperatureModule cached;

        Lookup(Level level, double resting, Map<Section, double[]> displayed) {
            this.level = level;
            this.resting = resting;
            this.displayed = displayed;
        }

        short get(long x, long y, long z) {
            int chunkX = (int) Math.floorDiv(x, TemperatureModule.SIZE);
            int chunkZ = (int) Math.floorDiv(z, TemperatureModule.SIZE);
            long key = ChunkPos.asLong(chunkX, chunkZ);
            if (key != cachedChunk) {
                cachedChunk = key;
                cached = module(level, chunkX, chunkZ);
            }
            if (cached == null) {
                return 0;
            }
            int section = (int) Math.floorDiv(y, TemperatureModule.SIZE) - level.getMinSection();
            if (section < 0 || section >= level.getSectionsCount()) {
                return 0;
            }
            int index = TemperatureModule.index(Math.floorMod(x, TemperatureModule.SIZE), Math.floorMod(y, TemperatureModule.SIZE), Math.floorMod(z, TemperatureModule.SIZE));
            double[] values = displayed.get(new Section(key, section));
            if (values == null) {
                values = cached.sections.get(section);
            }
            return values == null ? 0 : TemperatureModule.delta(values[index], resting);
        }
    }
}
