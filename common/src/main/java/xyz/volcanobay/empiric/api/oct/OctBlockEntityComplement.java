package xyz.volcanobay.empiric.api.oct;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

public class OctBlockEntityComplement extends OctBlockEntity {
    private OctPos sourcePos;
    private boolean fullBlockSource;

    public OctBlockEntityComplement(BlockPos worldPosition, int octantPosition, BlockState blockState) {
        super(worldPosition, octantPosition, blockState);
    }

    /**
     * The oct this one stands in for, or null before it is placed. Saved relative to this oct, so it follows the block when
     * it is moved, as onto a Sable sub-level.
     */
    @Nullable
    public OctPos getSourcePos() {
        return sourcePos;
    }

    @ApiStatus.Internal
    public void setSourcePos(OctPos pos) {
        sourcePos = pos;
    }

    public boolean isFullBlockSource() {
        return fullBlockSource;
    }

    @ApiStatus.Internal
    public void setFullBlockSource(BlockPos pos) {
        sourcePos = new OctPos(pos, 0);
        fullBlockSource = true;
    }

    @Override
    public void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (sourcePos == null) {
            return;
        }
        tag.putInt("dx", sourcePos.pos().getX() - worldPosition.getX());
        tag.putInt("dy", sourcePos.pos().getY() - worldPosition.getY());
        tag.putInt("dz", sourcePos.pos().getZ() - worldPosition.getZ());
        tag.putInt("octant", sourcePos.octant());
        if (fullBlockSource) {
            tag.putBoolean("full", true);
        }
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (!tag.contains("octant")) {
            return;
        }
        BlockPos source = tag.contains("dx")
                ? worldPosition.offset(tag.getInt("dx"), tag.getInt("dy"), tag.getInt("dz"))
                : new BlockPos(tag.getInt("x"), tag.getInt("y"), tag.getInt("z"));
        sourcePos = new OctPos(source, tag.getInt("octant"));
        fullBlockSource = tag.getBoolean("full");
    }
}
