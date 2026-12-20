package xyz.volcanobay.empiric.client.overlay;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.atmosphere.flow.CellKeys;
import xyz.volcanobay.empiric.networking.packet.FlowOverlayS2CPacket;

import java.util.*;

/**
 * The cells of awake rooms sent by the server, coloured by the flow debug view's mode. A full cell of any size is drawn
 * as one box, and only cells cut by geometry are drawn oct by oct.
 */
public final class FlowOverlay implements OverlayLayer {

    public static final FlowOverlay INSTANCE = new FlowOverlay();

    private static final int UPDATE_TICKS = 5;
    private static final int POCKETS = 0;
    private static final int VELOCITY = FlowOverlayS2CPacket.VELOCITY;
    private static final int SIZES = 5;
    private static final float REBAKE_CHANGE = 4f;

    private static final double OCT = 0.5;
    private static final double ARROW_LENGTH = 1.8;
    private static final int ARROW_COLOR = 0xFFFFFFFF;

    private final Map<Key, Cell> cells = new HashMap<>();
    private final List<OverlayMesh.Box> boxes = new ArrayList<>();
    private final List<OverlayMesh.Arrow> vectors = new ArrayList<>();
    private OverlayMesh wholeMesh;
    private OverlayMesh partMesh;
    private OverlayMesh arrows;
    private int mode = -1;
    private int age;
    private int generation;
    private boolean structureChanged;

    private FlowOverlay() {
    }

    public void apply(FlowOverlayS2CPacket packet) {
        if (!packet.visible() || packet.cells().isEmpty()) {
            clear();
            return;
        }
        if (packet.mode() != mode) {
            clear();
            mode = packet.mode();
        }
        float t = Math.min(1f, age / (float) UPDATE_TICKS);
        generation++;
        for (FlowOverlayS2CPacket.Cell cell : packet.cells()) {
            Key key = new Key(cell.x(), cell.y(), cell.z(), cell.mask(), cell.span());
            Cell state = cells.get(key);
            if (state == null) {
                state = new Cell(key);
                cells.put(key, state);
                state.fromValue = cell.value();
                state.fromVelocity.set(cell.vx(), cell.vy(), cell.vz());
                structureChanged = true;
            } else {
                state.fromValue = Mth.lerp(t, state.fromValue, state.toValue);
                state.fromVelocity.lerp(state.toVelocity, t);
            }
            state.toValue = cell.value();
            state.toVelocity.set(cell.vx(), cell.vy(), cell.vz());
            state.generation = generation;
        }
        Iterator<Cell> iterator = cells.values().iterator();
        while (iterator.hasNext()) {
            if (iterator.next().generation != generation) {
                iterator.remove();
                structureChanged = true;
            }
        }
        age = 0;
        bake();
    }

    private void bake() {
        float t = Math.min(1f, age / (float) UPDATE_TICKS);
        boolean wholeChanged = structureChanged;
        boolean partChanged = structureChanged;
        boolean arrowsChanged = structureChanged;
        for (Cell cell : cells.values()) {
            cell.current = Mth.lerp(t, cell.fromValue, cell.toValue);
            if (Math.abs(cell.current - cell.bakedValue) >= REBAKE_CHANGE) {
                if (cell.key.whole()) {
                    wholeChanged = true;
                } else {
                    partChanged = true;
                }
            }
            if (mode == VELOCITY) {
                cell.fromVelocity.lerp(cell.toVelocity, t, cell.velocity);
                arrowsChanged |= cell.velocity.distanceSquared(cell.bakedVelocity) >= 1f;
            }
        }
        if (structureChanged) {
            findFaces();
            structureChanged = false;
        }
        if (arrowsChanged && mode == VELOCITY) {
            bakeArrows();
        }
        if (wholeChanged) {
            bakeWhole();
        }
        if (partChanged) {
            bakeParts();
        }
    }

    private void findFaces() {
        LongOpenHashSet[] whole = new LongOpenHashSet[SIZES];
        for (int size = 0; size < SIZES; size++) {
            whole[size] = new LongOpenHashSet();
        }
        Long2LongOpenHashMap parts = new Long2LongOpenHashMap();
        for (Key key : cells.keySet()) {
            long block = CellKeys.key(key.blockX(), key.blockY(), key.blockZ());
            if (key.whole()) {
                whole[Integer.numberOfTrailingZeros(key.span)].add(block);
            } else {
                parts.put(block, parts.get(block) | key.mask);
            }
        }
        for (Cell cell : cells.values()) {
            if (cell.key.whole()) {
                wholeFaces(cell, parts, whole);
            } else {
                octFaces(cell, parts, whole);
            }
        }
    }

    private static void octFaces(Cell cell, Long2LongOpenHashMap parts, LongOpenHashSet[] whole) {
        if (cell.octFaces == null) {
            cell.octFaces = new byte[Long.SIZE];
        }
        long bits = cell.key.mask;
        while (bits != 0) {
            int bit = Long.numberOfTrailingZeros(bits);
            bits &= bits - 1;
            long x = cell.key.x + (bit & 3);
            long y = cell.key.y + (bit >> 4);
            long z = cell.key.z + (bit >> 2 & 3);
            int faces = 0;
            for (Direction face : Direction.values()) {
                if (!octFilled(x + face.getStepX(), y + face.getStepY(), z + face.getStepZ(), parts, whole)) {
                    faces |= 1 << face.ordinal();
                }
            }
            cell.octFaces[bit] = (byte) faces;
        }
    }

    private static boolean octFilled(long x, long y, long z, Long2LongOpenHashMap parts, LongOpenHashSet[] whole) {
        long blockX = Math.floorDiv(x, 4L);
        long blockY = Math.floorDiv(y, 4L);
        long blockZ = Math.floorDiv(z, 4L);
        long mask = parts.get(CellKeys.key(blockX, blockY, blockZ));
        if (mask != 0) {
            int bit = (int) (Math.floorMod(x, 4L) | Math.floorMod(z, 4L) << 2 | Math.floorMod(y, 4L) << 4);
            if ((mask >>> bit & 1L) != 0) {
                return true;
            }
        }
        return covered(blockX, blockY, blockZ, whole);
    }

    private static void wholeFaces(Cell cell, Long2LongOpenHashMap parts, LongOpenHashSet[] whole) {
        cell.faces = 0;
        cell.patches.clear();
        for (Direction face : Direction.values()) {
            int start = cell.patches.size();
            if (exposedPatches(cell, face, parts, whole)) {
                cell.patches.subList(start, cell.patches.size()).clear();
                cell.faces |= 1 << face.ordinal();
            }
        }
    }

    /**
     * Adds a patch for each stretch of a full cell's face with no gas behind it.
     *
     * @return Whether the whole face is exposed, so one quad can draw it
     */
    private static boolean exposedPatches(Cell cell, Direction face, Long2LongOpenHashMap parts, LongOpenHashSet[] whole) {
        Key key = cell.key;
        int span = key.span;
        int stepX = face.getStepX();
        int stepY = face.getStepY();
        int stepZ = face.getStepZ();
        int faceBit = 1 << face.ordinal();
        boolean open = true;
        for (int u = 0; u < span; u++) {
            for (int v = 0; v < span; v++) {
                long x = stepX > 0 ? key.blockX() + span : stepX < 0 ? key.blockX() - 1 : key.blockX() + u;
                long y = stepY > 0 ? key.blockY() + span : stepY < 0 ? key.blockY() - 1 : key.blockY() + (stepX != 0 ? u : v);
                long z = stepZ > 0 ? key.blockZ() + span : stepZ < 0 ? key.blockZ() - 1 : key.blockZ() + v;
                if (covered(x, y, z, whole)) {
                    open = false;
                    continue;
                }
                long mask = parts.get(CellKeys.key(x, y, z));
                if (mask == 0) {
                    cell.patches.add(new Patch((x - stepX) * 4, (y - stepY) * 4, (z - stepZ) * 4, 4, faceBit));
                    continue;
                }
                open = false;
                for (int a = 0; a < 4; a++) {
                    for (int b = 0; b < 4; b++) {
                        int octX = stepX > 0 ? 0 : stepX < 0 ? 3 : a;
                        int octY = stepY > 0 ? 0 : stepY < 0 ? 3 : stepX != 0 ? a : b;
                        int octZ = stepZ > 0 ? 0 : stepZ < 0 ? 3 : b;
                        if ((mask >>> (octX | octZ << 2 | octY << 4) & 1L) == 0) {
                            cell.patches.add(new Patch(x * 4 + octX - stepX, y * 4 + octY - stepY, z * 4 + octZ - stepZ, 1, faceBit));
                        }
                    }
                }
            }
        }
        return open;
    }

    private static boolean covered(long x, long y, long z, LongOpenHashSet[] whole) {
        for (int size = 0; size < SIZES; size++) {
            int span = 1 << size;
            if (whole[size].contains(CellKeys.corner(x, y, z, span))) {
                return true;
            }
        }
        return false;
    }

    private void bakeArrows() {
        vectors.clear();
        for (Cell cell : cells.values()) {
            cell.bakedVelocity.set(cell.velocity);
            if (cell.velocity.lengthSquared() > 0) {
                vectors.add(arrow(cell));
            }
        }
        if (arrows != null) {
            arrows.close();
        }
        arrows = OverlayMesh.arrows(vectors);
    }

    private void bakeWhole() {
        boxes.clear();
        for (Cell cell : cells.values()) {
            if (!cell.key.whole()) {
                continue;
            }
            cell.bakedValue = cell.current;
            int color = 0xFF000000 | color(mode, cell.current / 255f);
            if (cell.faces != 0) {
                boxes.add(new OverlayMesh.Box(cell.key.x * OCT, cell.key.y * OCT, cell.key.z * OCT, cell.key.span * 4 * OCT, cell.faces, color));
            }
            for (Patch patch : cell.patches) {
                boxes.add(new OverlayMesh.Box(patch.x * OCT, patch.y * OCT, patch.z * OCT, patch.size * OCT, patch.faces, color));
            }
        }
        if (wholeMesh != null) {
            wholeMesh.close();
        }
        wholeMesh = OverlayMesh.boxes(boxes);
    }

    private void bakeParts() {
        boxes.clear();
        for (Cell cell : cells.values()) {
            if (cell.key.whole()) {
                continue;
            }
            cell.bakedValue = cell.current;
            int color = 0xFF000000 | color(mode, cell.current / 255f);
            long bits = cell.key.mask;
            while (bits != 0) {
                int bit = Long.numberOfTrailingZeros(bits);
                bits &= bits - 1;
                int faces = cell.octFaces[bit];
                if (faces != 0) {
                    boxes.add(new OverlayMesh.Box((cell.key.x + (bit & 3)) * OCT, (cell.key.y + (bit >> 4)) * OCT, (cell.key.z + (bit >> 2 & 3)) * OCT, OCT, faces, color));
                }
            }
        }
        if (partMesh != null) {
            partMesh.close();
        }
        partMesh = OverlayMesh.boxes(boxes);
    }

    private static OverlayMesh.Arrow arrow(Cell cell) {
        double scale = ARROW_LENGTH * cell.key.span / 127;
        return new OverlayMesh.Arrow(cell.centerX, cell.centerY, cell.centerZ, cell.velocity.x * scale, cell.velocity.y * scale, cell.velocity.z * scale, ARROW_COLOR);
    }

    private static int color(int mode, float value) {
        if (mode == POCKETS) {
            return Mth.hsvToRgb(value, 0.7f, 1f);
        }
        if (mode == VELOCITY) {
            return Mth.hsvToRgb(0.16f, 1f, 0.15f + 0.85f * value);
        }
        return Mth.hsvToRgb(0.66f * (1 - value), 0.8f, 1f);
    }

    @Override
    public boolean isVisible() {
        return wholeMesh != null || partMesh != null;
    }

    @Override
    public boolean throughBlocks() {
        return true;
    }

    @Override
    public float opacity() {
        return 0.45f;
    }

    @Override
    public void tick() {
        if (cells.isEmpty() || age >= UPDATE_TICKS) {
            return;
        }
        age++;
        bake();
    }

    @Override
    public void render(Matrix4fc view, Matrix4fc projection, Vec3 camera) {
        if (wholeMesh != null) {
            wholeMesh.draw(view, projection, camera);
        }
        if (partMesh != null) {
            partMesh.draw(view, projection, camera);
        }
        if (arrows != null) {
            arrows.draw(view, projection, camera);
        }
    }

    @Override
    public void clear() {
        if (wholeMesh != null) {
            wholeMesh.close();
            wholeMesh = null;
        }
        if (partMesh != null) {
            partMesh.close();
            partMesh = null;
        }
        if (arrows != null) {
            arrows.close();
            arrows = null;
        }
        cells.clear();
        boxes.clear();
        vectors.clear();
        mode = -1;
        age = 0;
        structureChanged = false;
    }

    private record Key(long x, long y, long z, long mask, int span) {

        private boolean whole() {
            return mask == -1L;
        }

        private long blockX() {
            return Math.floorDiv(x, 4L);
        }

        private long blockY() {
            return Math.floorDiv(y, 4L);
        }

        private long blockZ() {
            return Math.floorDiv(z, 4L);
        }
    }

    private record Patch(long x, long y, long z, int size, int faces) {
    }

    private static final class Cell {

        private final Key key;
        private final List<Patch> patches = new ArrayList<>();
        private final Vector3f fromVelocity = new Vector3f();
        private final Vector3f toVelocity = new Vector3f();
        private final Vector3f velocity = new Vector3f();
        private final Vector3f bakedVelocity = new Vector3f(Float.MAX_VALUE);
        private final double centerX;
        private final double centerY;
        private final double centerZ;
        private float fromValue;
        private float toValue;
        private float current;
        private float bakedValue = -1000f;
        private int faces;
        private byte[] octFaces;
        private int generation;

        private Cell(Key key) {
            this.key = key;
            double x = 0;
            double y = 0;
            double z = 0;
            int count = 0;
            long bits = key.mask;
            while (bits != 0) {
                int bit = Long.numberOfTrailingZeros(bits);
                bits &= bits - 1;
                x += bit & 3;
                y += bit >> 4;
                z += bit >> 2 & 3;
                count++;
            }
            centerX = (key.x + (x / count + 0.5) * key.span) * OCT;
            centerY = (key.y + (y / count + 0.5) * key.span) * OCT;
            centerZ = (key.z + (z / count + 0.5) * key.span) * OCT;
        }
    }
}
