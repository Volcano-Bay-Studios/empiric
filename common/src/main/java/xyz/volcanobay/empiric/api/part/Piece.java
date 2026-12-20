package xyz.volcanobay.empiric.api.part;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.content.FacingFrames;
import xyz.volcanobay.empiric.api.part.module.Hitboxes;
import xyz.volcanobay.empiric.api.part.module.Shapes;
import xyz.volcanobay.empiric.api.thing.Thing;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A view of a thing placed in the block grid: the thing plus where it stands. Its corner is in pixels of the block it's
 * seen from, 0 to 15 in the block that stores it, and shifted by 16 per block when seen from a neighbour. All state that
 * isn't placement lives on {@link #thing}, in its stack and modules, so views made by {@link #at} and {@link #shifted}
 * share it.
 */
public final class Piece {

    public final UUID id;
    public final PartType type;
    public final int x;
    public final int y;
    public final int z;
    /**
     * Quarter turns, 0 to 3.
     */
    public final int rotation;
    /**
     * Degrees turned past the quarter turns, about the middle of the footprint. The footprint is the box that holds
     * the turned part, so it grows with the turn.
     */
    public final float turn;
    /**
     * The face of the block it sits on, UP for the floor.
     */
    public final Direction face;
    /**
     * The identity and state of the thing this piece places. It stays the same through moves.
     */
    public final Thing thing;

    public Piece(UUID id, PartType type, int x, int y, int z, int rotation, float turn, ItemStack stack) {
        this(id, type, x, y, z, rotation, turn, Direction.UP, stack);
    }

    public Piece(UUID id, PartType type, int x, int y, int z, int rotation, float turn, Direction face, ItemStack stack) {
        this(new Thing(id, type, stack), x, y, z, rotation, turn, face);
    }

    Piece(Thing thing, int x, int y, int z, int rotation, float turn) {
        this(thing, x, y, z, rotation, turn, Direction.UP);
    }

    Piece(Thing thing, int x, int y, int z, int rotation, float turn, Direction face) {
        this.thing = thing;
        this.id = thing.id();
        this.type = thing.type();
        this.x = x;
        this.y = y;
        this.z = z;
        this.rotation = rotation & 3;
        this.turn = normalizeTurn(turn);
        this.face = face;
    }

    /**
     * A piece at the origin that stands for a thing in a slot, so a {@link xyz.volcanobay.empiric.api.part.client.PieceRenderer}
     * can draw it. It is not in any grid.
     */
    public static Piece viewOf(Thing thing) {
        return new Piece(thing, 0, 0, 0, 0, 0);
    }

    /**
     * The item it was placed from, which keeps its components while placed.
     */
    public ItemStack stack() {
        return thing.stack();
    }

    public void stack(ItemStack stack) {
        thing.setStack(stack);
    }

    public Piece at(int x, int y, int z) {
        return new Piece(thing, x, y, z, rotation, turn, face);
    }

    public Spot spot(BlockPos host) {
        return new Spot(host, x, y, z, rotation, turn, face);
    }

    /**
     * @return The same piece seen from another block, its pixels offset by these amounts; it shares the thing
     */
    public Piece shifted(int dx, int dy, int dz) {
        return dx == 0 && dy == 0 && dz == 0 ? this : new Piece(thing, x + dx, y + dy, z + dz, rotation, turn, face);
    }

    public static int width(PartType type, int rotation) {
        return (rotation & 1) == 0 ? type.width() : type.depth();
    }

    public static int depth(PartType type, int rotation) {
        return (rotation & 1) == 0 ? type.depth() : type.width();
    }

    /**
     * @return Pixels along x of the box holding the part once it is turned
     */
    public static int width(PartType type, int rotation, float turn) {
        if (isSquare(turn)) {
            return width(type, rotation);
        }
        double radians = Math.toRadians(turn);
        return (int) Math.ceil(width(type, rotation) * Math.abs(Math.cos(radians)) + depth(type, rotation) * Math.abs(Math.sin(radians)) - 1.0E-3);
    }

    /**
     * @return Pixels along z of the box holding the part once it is turned
     */
    public static int depth(PartType type, int rotation, float turn) {
        if (isSquare(turn)) {
            return depth(type, rotation);
        }
        double radians = Math.toRadians(turn);
        return (int) Math.ceil(width(type, rotation) * Math.abs(Math.sin(radians)) + depth(type, rotation) * Math.abs(Math.cos(radians)) - 1.0E-3);
    }

    public static boolean isSquare(float turn) {
        return Math.abs(turn) < 1.0E-3f;
    }

    public static float normalizeTurn(float turn) {
        float wrapped = turn % 360;
        if (wrapped >= 180) {
            wrapped -= 360;
        } else if (wrapped < -180) {
            wrapped += 360;
        }
        return isSquare(wrapped) ? 0 : wrapped;
    }

    public static int rotationFacing(Direction playerFacing) {
        return playerFacing.get2DDataValue();
    }

    public int width() {
        return (int) Math.round(Math.abs(size().x));
    }

    public int depth() {
        return (int) Math.round(Math.abs(size().z));
    }

    public int boxHeight() {
        return (int) Math.round(Math.abs(size().y));
    }

    public boolean isAligned() {
        return turn == 0 && face == Direction.UP;
    }

    private Vector3f size() {
        return FacingFrames.frame(face).transformDirection(width(type, rotation, turn), height(), depth(type, rotation, turn), new Vector3f());
    }

    /**
     * @return Everything it is turned by, in degrees
     */
    public float yaw() {
        return 90 * rotation + turn;
    }

    public int height() {
        return thing.boxHeight();
    }

    public int maxX() {
        return x + width();
    }

    public int maxY() {
        return y + boxHeight();
    }

    public int maxZ() {
        return z + depth();
    }

    public int anchor() {
        return Parts.octant(x, y, z);
    }

    public AABB box() {
        return new AABB(x, y, z, maxX(), maxY(), maxZ());
    }

    /**
     * @return The middle of its footprint, at its bottom, in block pixels
     */
    public Vec3 centre() {
        return new Vec3(x + width() / 2.0, y, z + depth() / 2.0);
    }

    /**
     * @return A point in the piece's own unrotated pixels as block pixels
     */
    public Vec3 toBlock(double u, double h, double v) {
        Vector3f point = toBlockMatrix().transformPosition((float) u, (float) h, (float) v, new Vector3f());
        return new Vec3(FacingFrames.round(point.x), FacingFrames.round(point.y), FacingFrames.round(point.z));
    }

    /**
     * @return From the piece's own unrotated pixels to block pixels
     */
    public Matrix4f toBlockMatrix() {
        int uw = width(type, rotation, turn);
        int ud = depth(type, rotation, turn);
        Matrix4f frame = FacingFrames.frame(face);
        Vector3f start = frame.transformPosition(0, 0, 0, new Vector3f());
        Vector3f end = frame.transformPosition(uw, height(), ud, new Vector3f());
        Matrix4f upright = new Matrix4f().translation(uw / 2f, 0, ud / 2f).rotateY((float) -Math.toRadians(yaw())).translate(-type.width() / 2f, 0, -type.depth() / 2f);
        return new Matrix4f().translation(x - Math.min(start.x, end.x), y - Math.min(start.y, end.y), z - Math.min(start.z, end.z)).mul(frame).mul(upright);
    }

    /**
     * @return What its body is aimed at and outlined by, in block pixels: its {@link PartModules#HITBOXES} if it has
     * them, else its shapes
     */
    public List<OrientedBox> hitBoxes() {
        Hitboxes hitboxes = PartModules.HITBOXES.get(type);
        List<OrientedBox> boxes = new ArrayList<>();
        if ((hitboxes == null || hitboxes.boxes().isEmpty()) && !isAligned()) {
            Shapes shapes = PartModules.SHAPES.get(type);
            if (shapes == null || shapes.boxes().isEmpty()) {
                boxes.add(new OrientedBox(new AABB(0, 0, 0, type.width(), height(), type.depth()), toBlockMatrix()));
            } else {
                for (AABB shape : shapes.boxes()) {
                    boxes.add(new OrientedBox(shape, toBlockMatrix()));
                }
            }
            return boxes;
        }
        if (hitboxes == null || hitboxes.boxes().isEmpty()) {
            for (AABB shape : shapes()) {
                boxes.add(OrientedBox.aligned(shape));
            }
            return boxes;
        }
        for (Hitbox hitbox : hitboxes.boxes()) {
            boxes.add(hitbox.in(this));
        }
        return boxes;
    }

    public AABB toBlock(AABB local) {
        Matrix4f matrix = toBlockMatrix();
        Vector3f corner = new Vector3f();
        AABB bounds = null;
        for (int i = 0; i < 8; i++) {
            matrix.transformPosition((float) ((i & 1) == 0 ? local.minX : local.maxX), (float) ((i & 2) == 0 ? local.minY : local.maxY),
                    (float) ((i & 4) == 0 ? local.minZ : local.maxZ), corner);
            AABB point = new AABB(corner.x, corner.y, corner.z, corner.x, corner.y, corner.z);
            bounds = bounds == null ? point : bounds.minmax(point);
        }
        return new AABB(FacingFrames.round(bounds.minX), FacingFrames.round(bounds.minY), FacingFrames.round(bounds.minZ),
                FacingFrames.round(bounds.maxX), FacingFrames.round(bounds.maxY), FacingFrames.round(bounds.maxZ));
    }

    /**
     * @return The boxes the piece is made of, in block pixels
     */
    public List<AABB> shapes() {
        Shapes shapes = PartModules.SHAPES.get(type);
        if (shapes == null || shapes.boxes().isEmpty()) {
            return List.of(box());
        }
        List<AABB> boxes = new ArrayList<>();
        for (AABB shape : shapes.boxes()) {
            boxes.add(toBlock(shape));
        }
        return boxes;
    }

    /**
     * @return Boxes of its hit layers that take up room, in block pixels
     */
    public List<AABB> occupied() {
        List<AABB> boxes = new ArrayList<>();
        for (HitLayer layer : type.hooks(HitLayer.class)) {
            if (layer.occupies()) {
                boxes.addAll(layer.boxes(this));
            }
        }
        return boxes;
    }

    /**
     * @return Its box grown to everything that takes up room with it, such as items on top
     */
    public AABB bodyBox() {
        AABB box = box();
        for (AABB extra : occupied()) {
            box = box.minmax(extra);
        }
        return box;
    }

    /**
     * @return The boxes of its block shape: what {@link #boxes()} gives, but stepped to the turn when it is turned
     */
    public List<AABB> shapeBoxes() {
        if (isAligned()) {
            return boxes();
        }
        List<AABB> boxes = new ArrayList<>();
        for (OrientedBox box : hitBoxes()) {
            boxes.addAll(box.voxels());
        }
        for (HitLayer layer : type.hooks(HitLayer.class)) {
            boxes.addAll(layer.boxes(this));
        }
        return boxes;
    }

    /**
     * @return Every box that can be aimed at, in block pixels
     */
    public List<AABB> boxes() {
        List<AABB> boxes = new ArrayList<>(shapes());
        for (HitLayer layer : type.hooks(HitLayer.class)) {
            boxes.addAll(layer.boxes(this));
        }
        return boxes;
    }

    public boolean intersects(AABB other) {
        for (AABB shape : shapes()) {
            if (shape.intersects(other)) {
                return true;
            }
        }
        for (AABB box : occupied()) {
            if (box.intersects(other)) {
                return true;
            }
        }
        return false;
    }
}
