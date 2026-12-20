package xyz.volcanobay.empiric.api.part;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.oct.OctGetter;

import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The pieces in reach of one block. Includes its own and those of the 26 around it, all in its pixel space.
 */
public final class Workspace {

    private static final AtomicLong VERSION = new AtomicLong();
    private static final ThreadLocal<Workspace> LAST = new ThreadLocal<>();

    private final BlockPos pos;
    private final List<Piece> pieces;
    private final PartOctEntity[] entities;
    private final Map<UUID, PartOctEntity> owners;
    private final Object source;
    private final long version;

    private Workspace(BlockPos pos, List<Piece> pieces, PartOctEntity[] entities, Map<UUID, PartOctEntity> owners, Object source, long version) {
        this.pos = pos;
        this.pieces = pieces;
        this.entities = entities;
        this.owners = owners;
        this.source = source;
        this.version = version;
    }

    /**
     * The workspace around a block for reading shapes, reused on this thread while no piece anywhere has changed since
     * it was built. Shape queries ask once per octant, so this saves seven rebuilds of the 27 blocks around.
     */
    public static Workspace cached(OctGetter oct, BlockPos pos) {
        Workspace last = LAST.get();
        if (last != null && last.version == VERSION.get() && last.source == oct.blockGetter() && last.pos.equals(pos)) {
            return last;
        }
        Workspace built = of(oct, pos);
        LAST.set(built);
        return built;
    }

    static void invalidate() {
        VERSION.incrementAndGet();
    }

    public static Workspace of(OctGetter oct, BlockPos pos) {
        long version = VERSION.get();
        List<Piece> pieces = new ArrayList<>();
        PartOctEntity[] entities = new PartOctEntity[8];
        Map<UUID, PartOctEntity> owners = new HashMap<>();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    at.setWithOffset(pos, dx, dy, dz);
                    for (int octant = 0; octant < 8; octant++) {
                        if (!(oct.getOctEntity(at, octant) instanceof PartOctEntity entity)) {
                            continue;
                        }
                        if (dx == 0 && dy == 0 && dz == 0) {
                            entities[octant] = entity;
                        }
                        for (Piece piece : entity.pieces()) {
                            if (owners.putIfAbsent(piece.id, entity) == null) {
                                pieces.add(piece.shifted(dx * 16, dy * 16, dz * 16));
                            }
                        }
                    }
                }
            }
        }
        return new Workspace(pos.immutable(), Collections.unmodifiableList(pieces), entities, owners, oct.blockGetter(), version);
    }

    public boolean isHome(Piece piece) {
        PartOctEntity owner = owners.get(piece.id);
        return owner != null && owner.pos().equals(pos);
    }

    /**
     * @return The piece as its own block stores it
     */
    public @Nullable Piece stored(Piece piece) {
        PartOctEntity owner = owners.get(piece.id);
        return owner == null ? null : owner.find(piece.id);
    }

    public BlockPos pos() {
        return pos;
    }

    public List<Piece> pieces() {
        return pieces;
    }

    public boolean isEmpty() {
        return pieces.isEmpty();
    }

    public @Nullable Piece find(UUID id) {
        for (Piece piece : pieces) {
            if (piece.id.equals(id)) {
                return piece;
            }
        }
        return null;
    }

    /**
     * @return The entity that stores the piece, which is the one to mark changed after editing it
     */
    public @Nullable PartOctEntity owner(Piece piece) {
        return owners.get(piece.id);
    }

    public @Nullable PartOctEntity entity(int octant) {
        return entities[octant];
    }

    public List<Piece> touching(int octant) {
        List<Piece> touching = new ArrayList<>();
        for (Piece piece : pieces) {
            if (Parts.cells(piece).contains(octant)) {
                touching.add(piece);
            }
        }
        return touching;
    }

    /**
     * @param box In block pixels
     * @return Whether anything other than the ignored piece overlaps the box
     */
    public boolean blocked(AABB box, @Nullable UUID ignore) {
        for (Piece piece : pieces) {
            if (!piece.id.equals(ignore) && piece.intersects(box)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return Whether anything other than the ignored piece overlaps the candidate
     */
    public boolean blocked(Piece candidate, @Nullable UUID ignore) {
        for (Piece piece : pieces) {
            if (piece.id.equals(ignore)) {
                continue;
            }
            for (AABB shape : candidate.shapes()) {
                if (piece.intersects(shape)) {
                    return true;
                }
            }
            for (AABB box : candidate.occupied()) {
                if (piece.intersects(box)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * @return Block pixels the piece is drawn shifted by, from its {@link DrawOffset} type modules
     */
    public Vec3 drawOffset(Piece piece) {
        Vec3 total = Vec3.ZERO;
        for (DrawOffset offset : piece.type.hooks(DrawOffset.class)) {
            total = total.add(offset.offset(this, piece));
        }
        return total;
    }

    public void changed(Piece piece) {
        PartOctEntity owner = owner(piece);
        if (owner != null) {
            owner.changed();
        }
    }
}
