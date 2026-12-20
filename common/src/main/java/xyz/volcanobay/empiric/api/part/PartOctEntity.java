package xyz.volcanobay.empiric.api.part;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.attachment.WorldAttachment;
import xyz.volcanobay.empiric.api.oct.OctBlockEntity;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingRoot;
import xyz.volcanobay.empiric.api.thing.Things;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.system.ThingSystem;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * One octant of a block, storing the pieces whose minimum corner is in it.
 */
public class PartOctEntity extends OctBlockEntity implements ThingRoot {

    private final List<Piece> pieces = new ArrayList<>();
    private boolean settlePending;
    private boolean thingsLive;

    public PartOctEntity(BlockPos worldPosition, int octantPosition, BlockState blockState) {
        super(worldPosition, octantPosition, blockState);
    }

    public int octant() {
        return octantPosition;
    }

    public BlockPos pos() {
        return worldPosition;
    }

    @Override
    public @Nullable Level level() {
        return level;
    }

    @Override
    public BlockPos anchor() {
        return worldPosition;
    }

    @Override
    public Collection<ServerPlayer> viewers() {
        return WorldAttachment.trackingChunk(level, worldPosition);
    }

    @Override
    public Matrix4f toBlockMatrix(Thing top) {
        Piece piece = find(top.id());
        return piece == null ? new Matrix4f() : piece.toBlockMatrix();
    }

    public List<Piece> pieces() {
        return Collections.unmodifiableList(pieces);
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

    void add(Piece piece) {
        pieces.add(piece);
        Workspace.invalidate();
        if (level != null) {
            ThingSystem.goLive(piece.thing, this);
        }
    }

    void remove(UUID id) {
        Piece piece = find(id);
        if (piece != null) {
            pieces.remove(piece);
            ThingSystem.release(piece.thing);
        }
        Workspace.invalidate();
    }

    /**
     * Saves and syncs it; call after changing a piece's stack.
     */
    @Override
    public void changed() {
        Workspace.invalidate();
        setChanged();
        sendData();
    }

    void requestSettle() {
        settlePending = true;
    }

    @Override
    public boolean isTicked() {
        return true;
    }

    @Override
    public void tick() {
        if (level == null || level.isClientSide) {
            return;
        }
        if (settlePending) {
            settlePending = false;
            Placement.settle(level, worldPosition);
        }
        for (Piece piece : new ArrayList<>(pieces)) {
            ThingSystem.tick(piece.thing);
        }
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Piece piece : pieces) {
            CompoundTag entry = new CompoundTag();
            Things.writeTop(piece.thing, entry, registries);
            entry.putByte("x", (byte) piece.x);
            entry.putByte("y", (byte) piece.y);
            entry.putByte("z", (byte) piece.z);
            entry.putByte("rotation", (byte) piece.rotation);
            if (piece.turn != 0) {
                entry.putFloat("turn", piece.turn);
            }
            if (piece.face != Direction.UP) {
                entry.putByte("face", (byte) piece.face.get3DDataValue());
            }
            list.add(entry);
        }
        tag.put("pieces", list);
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        Side side = level != null && level.isClientSide ? Side.CLIENT : Side.SERVER;
        List<Piece> loaded = new ArrayList<>();
        ListTag list = tag.getList("pieces", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            try {
                Piece piece = read(entry, registries, side);
                if (piece != null) {
                    loaded.add(piece);
                }
            } catch (RuntimeException e) {
                Empiric.LOGGER.warn("Skipping a part that couldn't be read at {}: {}", worldPosition, e.toString());
            }
        }
        List<Piece> dropped = new ArrayList<>(pieces);
        pieces.clear();
        pieces.addAll(loaded);
        for (Piece piece : dropped) {
            if (!keeps(loaded, piece)) {
                ThingSystem.destroy(piece.thing);
            }
        }
        if (thingsLive) {
            for (Piece piece : loaded) {
                ThingSystem.goLive(piece.thing, this);
            }
        }
        Workspace.invalidate();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        Workspace.invalidate();
        thingsLive = true;
        for (Piece piece : pieces) {
            ThingSystem.goLive(piece.thing, this);
        }
    }

    @Override
    public void unload() {
        super.unload();
        Workspace.invalidate();
        thingsLive = false;
        for (Piece piece : pieces) {
            ThingSystem.goDormant(piece.thing);
        }
    }

    private static boolean keeps(List<Piece> pieces, Piece piece) {
        for (Piece other : pieces) {
            if (other.thing == piece.thing) {
                return true;
            }
        }
        return false;
    }

    private @Nullable Piece read(CompoundTag entry, HolderLookup.Provider registries, Side side) {
        if (entry.contains("anchor") && entry.getByte("anchor") != octantPosition && (!entry.contains("stack") || ItemStack.parseOptional(registries, entry.getCompound("stack")).isEmpty())) {
            return null;
        }
        Thing thing = Things.readTop(entry, side, registries, id -> {
            Piece old = find(id);
            return old == null ? null : old.thing;
        });
        if (thing == null) {
            Empiric.LOGGER.warn("Dropping a part that couldn't be read at {}", worldPosition);
            return null;
        }
        return new Piece(thing, entry.getByte("x"), entry.getByte("y"), entry.getByte("z"), entry.getByte("rotation"),
                entry.contains("turn") ? entry.getFloat("turn") : 0, entry.contains("face") ? Direction.from3DDataValue(entry.getByte("face")) : Direction.UP);
    }
}
