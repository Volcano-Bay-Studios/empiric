package xyz.volcanobay.empiric.api.part;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.oct.OctGetter;
import xyz.volcanobay.empiric.api.oct.OctLevel;
import xyz.volcanobay.empiric.api.oct.OctUtil;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingDrops;
import xyz.volcanobay.empiric.api.thing.Things;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.registry.EmpiricBlocks;
import xyz.volcanobay.empiric.registry.EmpiricDataComponents;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Placing, moving and removing pieces, and keeping the octants they fill turned into their cell blocks.
 */
public final class Parts {

    private static final UUID PROBE = new UUID(0, 0);

    private Parts() {
    }

    public static int octant(int x, int y, int z) {
        return (x >= 8 ? 1 : 0) | (y >= 8 ? 2 : 0) | (z >= 8 ? 4 : 0);
    }

    /**
     * @return The octants of the block a box touches, from its pixel corners (maximums are exclusive)
     */
    public static List<Integer> cells(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        List<Integer> cells = new ArrayList<>();
        if (maxX <= 0 || maxY <= 0 || maxZ <= 0 || minX >= 16 || minY >= 16 || minZ >= 16) {
            return cells;
        }
        for (int bits = 0; bits < 8; bits++) {
            boolean hiX = (bits & 1) != 0;
            boolean hiY = (bits & 2) != 0;
            boolean hiZ = (bits & 4) != 0;
            if ((hiX ? maxX > 8 : minX < 8) && (hiY ? maxY > 8 : minY < 8) && (hiZ ? maxZ > 8 : minZ < 8)) {
                cells.add(bits);
            }
        }
        return cells;
    }

    public static List<Integer> cells(AABB box) {
        return cells(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
    }

    /**
     * @return The octants a piece fills, counting what takes up room with it
     */
    public static List<Integer> cells(Piece piece) {
        return cells(piece.bodyBox());
    }

    public static @Nullable PartOctEntity entity(OctGetter oct, BlockPos pos, int octant) {
        return oct.getOctEntity(pos, octant) instanceof PartOctEntity entity ? entity : null;
    }

    public static boolean isPart(BlockState state) {
        return state.getBlock() instanceof PartOctBlock;
    }

    public static boolean isPart(Level level, BlockHitResult hit) {
        return isPart(OctLevel.get(level).getOctState(hit.getBlockPos(), OctUtil.getOctant(hit)));
    }

    public static boolean hasParts(Level level, BlockPos pos) {
        OctLevel oct = OctLevel.get(level);
        for (int octant = 0; octant < 8; octant++) {
            if (isPart(oct.getOctState(pos, octant))) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return The blocks a box touches; the box is in the host's pixels
     */
    public static List<BlockPos> blocksOf(BlockPos host, AABB box) {
        List<BlockPos> blocks = new ArrayList<>();
        int minX = Math.floorDiv((int) Math.floor(box.minX + 1.0E-6), 16);
        int minY = Math.floorDiv((int) Math.floor(box.minY + 1.0E-6), 16);
        int minZ = Math.floorDiv((int) Math.floor(box.minZ + 1.0E-6), 16);
        int maxX = Math.floorDiv((int) Math.ceil(box.maxX - 1.0E-6) - 1, 16);
        int maxY = Math.floorDiv((int) Math.ceil(box.maxY - 1.0E-6) - 1, 16);
        int maxZ = Math.floorDiv((int) Math.ceil(box.maxZ - 1.0E-6) - 1, 16);
        for (int bx = minX; bx <= maxX; bx++) {
            for (int by = minY; by <= maxY; by++) {
                for (int bz = minZ; bz <= maxZ; bz++) {
                    blocks.add(host.offset(bx, by, bz));
                }
            }
        }
        return blocks;
    }

    /**
     * @return A box in the host's pixels as the block's own pixels
     */
    public static AABB local(BlockPos host, BlockPos block, AABB box) {
        return box.move(-16 * (block.getX() - host.getX()), -16 * (block.getY() - host.getY()), -16 * (block.getZ() - host.getZ()));
    }

    /**
     * @param box In the host's pixels
     * @return Whether every block the box touches is free there: replaceable, or oct content that is air or a part
     */
    public static boolean roomFor(Level level, BlockPos host, AABB box) {
        OctLevel oct = OctLevel.get(level);
        for (BlockPos block : blocksOf(host, box)) {
            if (!level.getBlockState(block).is(EmpiricBlocks.OCT_BLOCK.get())) {
                if (!isFreeHost(level, block)) {
                    return false;
                }
                continue;
            }
            for (int cell : cells(local(host, block, box))) {
                BlockState state = oct.getOctState(block, cell);
                if (!state.isAir() && !isPart(state)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * @return Whether there is room at the spot, ignoring support; the spot may reach into neighbouring blocks
     */
    public static boolean canFit(Level level, BlockPos host, PartType type, int x, int y, int z, int rotation, @Nullable UUID ignore) {
        return canFit(level, host, type, x, y, z, rotation, 0, ignore);
    }

    /**
     * @param turn Degrees past the quarter turns; the pixels are the corner of the box holding the turned part
     */
    public static boolean canFit(Level level, BlockPos host, PartType type, int x, int y, int z, int rotation, float turn, @Nullable UUID ignore) {
        return canFit(level, host, type, 1, x, y, z, rotation, turn, ignore);
    }

    /**
     * @param count How many are stacked, which makes a part that fills taller
     */
    public static boolean canFit(Level level, BlockPos host, PartType type, int count, int x, int y, int z, int rotation, float turn, @Nullable UUID ignore) {
        return canFit(level, new Spot(host, x, y, z, rotation, turn), type, count, ignore);
    }

    /**
     * @param count How many are stacked, which makes a part that fills taller
     */
    public static boolean canFit(Level level, Spot spot, PartType type, int count, @Nullable UUID ignore) {
        Spot normal = spot.normalized();
        BlockPos home = normal.host();
        Piece probe = probe(normal, type, count);
        if (!roomFor(level, home, probe.box())) {
            return false;
        }
        return !Workspace.of(OctLevel.get(level), home).blocked(probe, ignore);
    }

    static Piece probe(Spot spot, PartType type, int count) {
        Thing thing = new Thing(PROBE, type, ItemStack.EMPTY);
        thing.setCount(count);
        return new Piece(thing, spot.x(), spot.y(), spot.z(), spot.rotation(), spot.turn(), spot.face());
    }

    public static boolean isFreeHost(Level level, BlockPos host) {
        BlockState state = level.getBlockState(host);
        return level.getFluidState(host).isEmpty() && (state.isAir() || state.canBeReplaced());
    }

    /**
     * @param stack The item being placed, which becomes the piece and keeps its components
     * @return The piece, or null if it didn't fit
     */
    public static @Nullable Piece place(Level level, Spot spot, PartType type, ItemStack stack) {
        Spot normal = spot.normalized();
        BlockPos host = normal.host();
        int count = stack.has(EmpiricDataComponents.THING.get()) ? Math.max(1, stack.getCount()) : 1;
        if (!canFit(level, normal, type, count, null)) {
            return null;
        }
        Piece piece;
        if (stack.has(EmpiricDataComponents.THING.get())) {
            piece = new Piece(Things.unpack(stack, level.isClientSide ? Side.CLIENT : Side.SERVER), normal.x(), normal.y(), normal.z(), normal.rotation(), normal.turn(), normal.face());
        } else {
            piece = new Piece(UUID.randomUUID(), type, normal.x(), normal.y(), normal.z(), normal.rotation(), normal.turn(), normal.face(), stack);
        }
        return placePiece(level, host, piece);
    }

    /**
     * Places a thing that is not in the world, such as one taken out of a slot or by {@link #detach}. It keeps its id and
     * modules.
     *
     * @return The piece, or null if it didn't fit or the thing is in the world or in another thing
     */
    public static @Nullable Piece attach(Level level, Spot spot, Thing thing) {
        if (thing.isLive() || thing.parent() != null || thing.root() != null) {
            return null;
        }
        Spot normal = spot.normalized();
        BlockPos host = normal.host();
        if (!canFit(level, normal, thing.type(), thing.count(), null)) {
            return null;
        }
        return placePiece(level, host, new Piece(thing, normal.x(), normal.y(), normal.z(), normal.rotation(), normal.turn(), normal.face()));
    }

    private static @Nullable Piece placePiece(Level level, BlockPos host, Piece piece) {
        for (BlockPos block : blocksOf(host, piece.box())) {
            BlockState state = level.getBlockState(block);
            if (!state.isAir() && !state.is(EmpiricBlocks.OCT_BLOCK.get())) {
                level.destroyBlock(block, true);
            }
        }
        if (!adopt(level, host, piece)) {
            reconcile(level, host, piece.box());
            return null;
        }
        reconcile(level, host, piece.box());
        PartOctEntity owner = entity(OctLevel.get(level), host, piece.anchor());
        if (owner != null) {
            owner.changed();
        }
        return piece;
    }

    private static boolean adopt(Level level, BlockPos host, Piece piece) {
        OctLevel oct = OctLevel.get(level);
        int anchor = piece.anchor();
        BlockState state = oct.getOctState(host, anchor);
        if (!isPart(state) && !oct.setOctState(host, anchor, piece.type.cell().defaultBlockState())) {
            return false;
        }
        PartOctEntity entity = entity(oct, host, anchor);
        if (entity == null) {
            return false;
        }
        entity.add(piece);
        return true;
    }

    /**
     * @return The piece packed into a stack, which keeps its modules and children, or empty if it wasn't found
     */
    public static ItemStack remove(Level level, BlockPos host, UUID id) {
        Workspace workspace = Workspace.of(OctLevel.get(level), host);
        Piece piece = workspace.find(id);
        PartOctEntity owner = piece == null ? null : workspace.owner(piece);
        if (owner == null) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = Things.pack(piece.thing);
        owner.remove(id);
        finishRemoval(level, host, owner, piece);
        return stack;
    }

    /**
     * Takes the piece out of the grid without packing it.
     *
     * @return Its thing, which keeps its modules and children, or null if it wasn't found
     */
    public static @Nullable Thing detach(Level level, BlockPos host, UUID id) {
        Workspace workspace = Workspace.of(OctLevel.get(level), host);
        Piece piece = workspace.find(id);
        PartOctEntity owner = piece == null ? null : workspace.owner(piece);
        if (owner == null) {
            return null;
        }
        owner.remove(id);
        piece.thing.setRoot(null);
        finishRemoval(level, host, owner, piece);
        return piece.thing;
    }

    private static void finishRemoval(Level level, BlockPos host, PartOctEntity owner, Piece piece) {
        owner.changed();
        AABB body = piece.bodyBox();
        reconcile(level, host, body);
        for (BlockPos block : blocksOf(host, new AABB(body.minX - 16, body.minY, body.minZ - 16, body.maxX, body.maxY + 16, body.maxZ))) {
            requestSettle(level, block);
        }
    }

    /**
     * Removes the piece and drops its thing into the world through {@link ThingDrops}, as an item stack unless a mod's
     * dropper takes it.
     */
    public static void drop(Level level, BlockPos host, Piece piece) {
        Thing thing = detach(level, host, piece.id);
        if (thing != null) {
            ThingDrops.drop(level, Vec3.atCenterOf(host), thing);
        }
        level.playSound(null, host, piece.type.cell().defaultBlockState().getSoundType().getHitSound(), SoundSource.BLOCKS, 0.6f, 1.2f);
    }

    /**
     * @param piece As the host's workspace sees it
     * @param y     In the host's pixels
     */
    public static boolean move(Level level, BlockPos host, Piece piece, int y) {
        OctLevel oct = OctLevel.get(level);
        Workspace workspace = Workspace.of(oct, host);
        PartOctEntity owner = workspace.owner(piece);
        Piece stored = workspace.stored(piece);
        Spot target = new Spot(host, piece.x, y, piece.z, piece.rotation, piece.turn, piece.face);
        if (owner == null || stored == null || !canFit(level, target, piece.type, piece.thing.count(), piece.id)) {
            return false;
        }
        Spot normal = target.normalized();
        owner.remove(piece.id);
        Piece moved = piece.at(normal.x(), normal.y(), normal.z());
        if (!adopt(level, normal.host(), moved)) {
            owner.add(stored);
            return false;
        }
        reconcile(level, host, piece.bodyBox().minmax(piece.at(piece.x, y, piece.z).bodyBox()));
        owner.changed();
        PartOctEntity newOwner = entity(oct, normal.host(), moved.anchor());
        if (newOwner != null) {
            newOwner.changed();
        }
        return true;
    }

    /**
     * @param box In the host's pixels; every block it touches is reconciled
     */
    public static void reconcile(Level level, BlockPos host, AABB box) {
        for (BlockPos block : blocksOf(host, box)) {
            reconcile(level, block);
        }
    }

    /**
     * Turns the octants pieces fill into their cell blocks and empties the ones nothing fills any more. Where pieces
     * of different cells share an octant, the hardest cell block wins.
     */
    public static void reconcile(Level level, BlockPos host) {
        OctLevel oct = OctLevel.get(level);
        boolean isOct = level.getBlockState(host).is(EmpiricBlocks.OCT_BLOCK.get());
        Workspace workspace = Workspace.of(oct, host);
        PartOctBlock[] wanted = new PartOctBlock[8];
        boolean any = false;
        for (Piece piece : workspace.pieces()) {
            PartOctBlock cellBlock = piece.type.cell();
            for (int cell : cells(piece)) {
                if (wanted[cell] == null || harder(cellBlock, wanted[cell])) {
                    wanted[cell] = cellBlock;
                }
                any = true;
            }
        }
        if (!isOct && (!any || !isFreeHost(level, host))) {
            return;
        }
        for (int cell = 0; cell < 8; cell++) {
            BlockState state = oct.getOctState(host, cell);
            if (wanted[cell] != null && state.getBlock() != wanted[cell] && (state.isAir() || isPart(state))) {
                oct.setOctState(host, cell, wanted[cell].defaultBlockState());
            }
        }
        for (int cell = 0; cell < 8; cell++) {
            if (wanted[cell] == null && isPart(oct.getOctState(host, cell))) {
                PartOctEntity entity = entity(oct, host, cell);
                if (entity == null || entity.isEmpty()) {
                    oct.setOctState(host, cell, Blocks.AIR.defaultBlockState());
                    if (!level.getBlockState(host).is(EmpiricBlocks.OCT_BLOCK.get())) {
                        return;
                    }
                }
            }
        }
    }

    private static boolean harder(PartOctBlock a, PartOctBlock b) {
        float hardA = a.defaultDestroyTime();
        float hardB = b.defaultDestroyTime();
        return hardA != hardB ? hardA > hardB : a.builtInRegistryHolder().key().location().compareTo(b.builtInRegistryHolder().key().location()) < 0;
    }

    public static void requestSettle(Level level, BlockPos pos) {
        OctLevel oct = OctLevel.get(level);
        for (int octant = 0; octant < 8; octant++) {
            PartOctEntity entity = entity(oct, pos, octant);
            if (entity != null && !entity.isEmpty()) {
                entity.requestSettle();
                return;
            }
        }
    }
}
