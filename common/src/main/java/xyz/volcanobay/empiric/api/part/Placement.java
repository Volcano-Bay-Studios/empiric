package xyz.volcanobay.empiric.api.part;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.content.FacingFrames;
import xyz.volcanobay.empiric.api.oct.OctBlock;
import xyz.volcanobay.empiric.api.oct.OctLevel;
import xyz.volcanobay.empiric.api.oct.OctUtil;
import xyz.volcanobay.empiric.api.part.module.Support;
import xyz.volcanobay.empiric.registry.EmpiricBlocks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Finding where a part goes from where the player aims, and letting pieces fall when what holds them up goes.
 */
public final class Placement {

    private static final int SEARCH_RADIUS = 4;

    private Placement() {
    }

    @FunctionalInterface
    public interface PlaceListener {
        void placed(Spot spot, PartType type, ItemStack stack);
    }

    /**
     * Told on the client when the player places a part, before the server's copy arrives.
     */
    public static PlaceListener clientPlaced = (spot, type, stack) -> {
    };

    /**
     * @param failure Null when it can go at the spot
     * @param wanted  Where it was aimed, for showing a refused ghost
     */
    public record Result(@Nullable Spot spot, @Nullable PlacementFailure failure, @Nullable Spot wanted) {

        public static Result ok(Spot spot) {
            return new Result(spot, null, spot);
        }

        public static Result failed(PlacementFailure failure, @Nullable Spot wanted) {
            return new Result(null, failure, wanted);
        }

        public boolean ok() {
            return failure == null && spot != null;
        }
    }

    public static Result find(Level level, PartType type, BlockHitResult hit, Direction facing) {
        return find(level, type, hit, facing, 0);
    }

    /**
     * @param turn Degrees to turn the part past the quarter turn of the way the player faces, if it can be rotated
     */
    public static Result find(Level level, PartType type, BlockHitResult hit, Direction facing, float turn) {
        Result result = search(level, type, hit, facing, turn);
        return new Result(result.spot() == null ? null : result.spot().normalized(), result.failure(), result.wanted());
    }

    private static Result search(Level level, PartType type, BlockHitResult hit, Direction facing, float turnWanted) {
        if (PartModules.HANDHELD.get(type) != null) {
            return Result.failed(PlacementFailure.NONE, null);
        }
        Direction hitFace = hit.getDirection();
        boolean mounts = PartModules.MOUNTS.get(type) != null;
        boolean onOct = level.getBlockState(hit.getBlockPos()).is(EmpiricBlocks.OCT_BLOCK.get());
        if (hitFace != Direction.UP && !onOct && !mounts) {
            return Result.failed(PlacementFailure.NONE, null);
        }
        Direction face = mounts ? hitFace : Direction.UP;
        Vec3 point = hit.getLocation().add(Vec3.atLowerCornerOf(hitFace.getNormal()).scale(1.0E-3));
        BlockPos host = BlockPos.containing(point);
        Matrix4f toLocal = FacingFrames.frame(face).invert();
        boolean rotatable = PartModules.ROTATABLE.get(type) != null;
        Vector3f look = toLocal.transformDirection(facing.getStepX(), 0, facing.getStepZ(), new Vector3f());
        int rotation = rotatable ? Piece.rotationFacing(Direction.getNearest(look.x, 0, look.z)) : 0;
        float turn = rotatable && face == Direction.UP ? Piece.normalizeTurn(turnWanted) : 0;
        int width = Piece.width(type, rotation, turn);
        int depth = Piece.depth(type, rotation, turn);
        Vector3f local = toLocal.transformPosition(new Vector3f(point.subtract(Vec3.atLowerCornerOf(host)).scale(16).toVector3f()));
        int x = (int) Math.round(local.x - width / 2.0);
        int z = (int) Math.round(local.z - depth / 2.0);
        int startY = face == Direction.UP ? Math.max(0, Math.min(16, (int) Math.round(local.y))) : 0;
        Spot wanted = onFace(host, face, type, x, z, startY, rotation, turn);
        if (!level.getBlockState(host).is(EmpiricBlocks.OCT_BLOCK.get()) && !Parts.isFreeHost(level, host)) {
            return Result.failed(PlacementFailure.PARTIAL_SURFACE, wanted);
        }
        PlacementContext context = new PlacementContext(level, type, host, face, new Vec3(local.x, local.y, local.z), rotation, turn);
        for (PlacementRule rule : type.hooks(PlacementRule.class)) {
            Result ruled = rule.place(context);
            if (ruled != null) {
                return ruled.wanted() == null && !ruled.ok() ? Result.failed(ruled.failure(), wanted) : ruled;
            }
        }
        Result aimed = evaluate(level, host, face, type, x, z, rotation, turn, startY, null);
        if (aimed.ok()) {
            return aimed;
        }
        Result best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int dx = -SEARCH_RADIUS; dx <= SEARCH_RADIUS; dx++) {
            for (int dz = -SEARCH_RADIUS; dz <= SEARCH_RADIUS; dz++) {
                double distance = dx * dx + dz * dz;
                if ((dx == 0 && dz == 0) || distance >= bestDistance) {
                    continue;
                }
                Result candidate = evaluate(level, host, face, type, x + dx, z + dz, rotation, turn, startY, null);
                if (candidate.ok()) {
                    best = candidate;
                    bestDistance = distance;
                }
            }
        }
        return best != null ? best : Result.failed(aimed.failure(), aimed.wanted() != null ? aimed.wanted() : wanted);
    }

    /**
     * @param u Along x of the face's frame, the corner of the part's footprint
     * @param v Along z of the face's frame, the corner of the part's footprint
     * @param y Out from the face along y of its frame, the part's bottom
     * @return The spot, holding the box minimum of the part in the host's pixels
     */
    public static Spot onFace(BlockPos host, Direction face, PartType type, int u, int v, int y, int rotation, float turn) {
        Matrix4f frame = FacingFrames.frame(face);
        Vector3f start = frame.transformPosition(u, y, v, new Vector3f());
        Vector3f end = frame.transformPosition(u + Piece.width(type, rotation, turn), y + type.height(), v + Piece.depth(type, rotation, turn), new Vector3f());
        return new Spot(host, Math.round(Math.min(start.x, end.x)), Math.round(Math.min(start.y, end.y)), Math.round(Math.min(start.z, end.z)), rotation, turn, face);
    }

    private static Result evaluate(Level level, BlockPos host, Direction face, PartType type, int x, int z, int rotation, float turn, int startY, @Nullable UUID ignore) {
        if (face != Direction.UP) {
            Spot flush = onFace(host, face, type, x, z, 0, rotation, turn);
            if (!backed(level, host, Parts.probe(flush, type, 1))) {
                return Result.failed(PlacementFailure.NO_SURFACE, flush);
            }
            if (!Parts.canFit(level, flush, type, 1, ignore)) {
                return Result.failed(PlacementFailure.BLOCKED, flush);
            }
            return Result.ok(flush);
        }
        int width = Piece.width(type, rotation, turn);
        int depth = Piece.depth(type, rotation, turn);
        Stand stand = support(level, host, x, z, width, depth, startY, ignore);
        Spot spot = new Spot(host, x, Math.max(0, stand.top()), z, rotation, turn);
        if (stand.top() < 0) {
            return Result.failed(PlacementFailure.NO_SURFACE, new Spot(host, x, startY, z, rotation, turn));
        }
        if (!stand.stable()) {
            return Result.failed(PlacementFailure.UNSTABLE, spot);
        }
        if (!Parts.canFit(level, spot, type, 1, ignore)) {
            return Result.failed(PlacementFailure.BLOCKED, spot);
        }
        return Result.ok(spot);
    }

    /**
     * @param piece In the host's pixels, sitting on a face other than up
     * @return Whether a block's shape or other oct content is right behind the middle of its back
     */
    static boolean backed(Level level, BlockPos host, Piece piece) {
        Vector3f back = piece.toBlockMatrix().transformPosition(piece.type.width() / 2f, -0.5f, piece.type.depth() / 2f, new Vector3f());
        BlockPos block = host.offset(Math.floorDiv((int) Math.floor(back.x), 16), Math.floorDiv((int) Math.floor(back.y), 16), Math.floorDiv((int) Math.floor(back.z), 16));
        double bx = back.x - 16 * (block.getX() - host.getX());
        double by = back.y - 16 * (block.getY() - host.getY());
        double bz = back.z - 16 * (block.getZ() - host.getZ());
        if (level.getBlockState(block).is(EmpiricBlocks.OCT_BLOCK.get())) {
            for (AABB box : otherOctContent(level, OctLevel.get(level), block)) {
                if (box.contains(bx, by, bz)) {
                    return true;
                }
            }
            return false;
        }
        for (AABB box : level.getBlockState(block).getCollisionShape(level, block, CollisionContext.empty()).toAabbs()) {
            if (box.contains(bx / 16, by / 16, bz / 16)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param top    Height of the highest surface under the footprint, in the host's pixels, -1 for none
     * @param stable Whether that surface holds the footprint up under its middle or over half of it
     */
    public record Stand(int top, boolean stable) {
    }

    /**
     * @param x     Footprint corner, in the host's pixels
     * @param fromY Highest surface to consider, in the host's pixels
     */
    public static Stand support(Level level, BlockPos host, int x, int z, int width, int depth, int fromY, @Nullable UUID ignore) {
        OctLevel oct = OctLevel.get(level);
        Workspace workspace = Workspace.of(oct, host);
        List<AABB> solids = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (AABB box : otherOctContent(level, oct, host.offset(dx, 0, dz))) {
                    solids.add(box.move(dx * 16, 0, dz * 16));
                }
            }
        }
        int[] tops = new int[width * depth];
        int highest = -1;
        for (int i = 0; i < width; i++) {
            for (int k = 0; k < depth; k++) {
                int top = columnTop(level, host, workspace, solids, x + i, z + k, fromY, ignore);
                tops[i * depth + k] = top;
                highest = Math.max(highest, top);
            }
        }
        if (highest < 0) {
            return new Stand(-1, false);
        }
        int supported = 0;
        for (int top : tops) {
            if (top == highest) {
                supported++;
            }
        }
        boolean middle = true;
        for (int i : middle(width)) {
            for (int k : middle(depth)) {
                middle &= tops[i * depth + k] == highest;
            }
        }
        return new Stand(highest, middle || supported * 2 >= tops.length);
    }

    private static int[] middle(int size) {
        return size % 2 == 0 ? new int[]{size / 2 - 1, size / 2} : new int[]{size / 2};
    }

    /**
     * @return The height of the highest surface at or below a height in one pixel column, -1 for none
     */
    private static int columnTop(Level level, BlockPos host, Workspace workspace, List<AABB> solids, int column, int row, int fromY, @Nullable UUID ignore) {
        int top = -1;
        double cx = column + 0.5;
        double cz = row + 0.5;
        for (Piece piece : workspace.pieces()) {
            Support support = PartModules.SUPPORT.get(piece.type);
            if (piece.id.equals(ignore) || support == null || piece.face != Direction.UP) {
                continue;
            }
            if (cx > piece.x && cx < piece.maxX() && cz > piece.z && cz < piece.maxZ()) {
                int surface = piece.y + support.top();
                if (surface <= fromY) {
                    top = Math.max(top, surface);
                }
            }
        }
        for (AABB box : solids) {
            if (cx > box.minX && cx < box.maxX && cz > box.minZ && cz < box.maxZ) {
                int surface = (int) Math.ceil(box.maxY - 1.0E-4);
                if (surface <= fromY) {
                    top = Math.max(top, surface);
                }
            }
        }
        BlockPos block = host.offset(Math.floorDiv(column, 16), 0, Math.floorDiv(row, 16));
        if (top < 0 && floorAt(level, block, Math.floorMod(column, 16) / 16.0 + 0.5 / 16, Math.floorMod(row, 16) / 16.0 + 0.5 / 16)) {
            top = 0;
        }
        return top;
    }

    private static boolean floorAt(Level level, BlockPos host, double x, double z) {
        BlockPos below = host.below();
        BlockState state = level.getBlockState(below);
        for (AABB box : state.getCollisionShape(level, below, CollisionContext.empty()).toAabbs()) {
            if (box.maxY >= 1 - 1.0E-4 && x > box.minX && x < box.maxX && z > box.minZ && z < box.maxZ) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return The boxes of oct content in the block that isn't a part, in block pixels
     */
    private static List<AABB> otherOctContent(Level level, OctLevel oct, BlockPos host) {
        List<AABB> boxes = new ArrayList<>();
        if (!level.getBlockState(host).is(EmpiricBlocks.OCT_BLOCK.get())) {
            return boxes;
        }
        for (int octant = 0; octant < 8; octant++) {
            BlockState state = oct.getOctState(host, octant);
            if (state.isAir() || Parts.isPart(state) || !(state.getBlock() instanceof OctBlock octBlock)) {
                continue;
            }
            double ox = OctUtil.x(octant) * 8;
            double oy = OctUtil.y(octant) * 8;
            double oz = OctUtil.z(octant) * 8;
            for (AABB box : octBlock.getShape(state, oct, host, octant, CollisionContext.empty()).toAabbs()) {
                boxes.add(new AABB(box.minX * 16 + ox, box.minY * 16 + oy, box.minZ * 16 + oz, box.maxX * 16 + ox, box.maxY * 16 + oy, box.maxZ * 16 + oz));
            }
        }
        return boxes;
    }

    /**
     * Lets the block's own pieces fall onto what's under them now, lowest first, and drops those with nothing to stand on.
     */
    public static void settle(Level level, BlockPos pos) {
        OctLevel oct = OctLevel.get(level);
        Workspace start = Workspace.of(oct, pos);
        List<Piece> pieces = new ArrayList<>(start.pieces().stream().filter(start::isHome).toList());
        pieces.sort(Comparator.comparingInt(piece -> piece.y));
        boolean topChanged = false;
        for (Piece piece : pieces) {
            Workspace workspace = Workspace.of(oct, pos);
            Piece current = workspace.find(piece.id);
            if (current == null) {
                continue;
            }
            if (current.face != Direction.UP) {
                if (!backed(level, pos, current)) {
                    Parts.drop(level, pos, current);
                }
                continue;
            }
            Stand stand = support(level, pos, current.x, current.z, current.width(), current.depth(), current.y, current.id);
            if (stand.top() == current.y && stand.stable()) {
                continue;
            }
            topChanged |= current.bodyBox().maxY >= 16;
            if (stand.top() < 0 || !stand.stable() || !Parts.move(level, pos, current, stand.top())) {
                Parts.drop(level, pos, current);
            }
        }
        if (topChanged) {
            Parts.requestSettle(level, pos.above());
        }
    }
}
