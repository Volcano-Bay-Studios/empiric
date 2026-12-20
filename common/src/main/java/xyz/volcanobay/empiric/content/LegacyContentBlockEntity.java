package xyz.volcanobay.empiric.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

// Remove after 0.2.15
public class LegacyContentBlockEntity extends BlockEntity {

    private static final String KEY = "content";

    private String contentId;

    public LegacyContentBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public String contentId() {
        return contentId;
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        contentId = tag.contains(KEY) ? tag.getString(KEY) : null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (contentId != null) {
            tag.putString(KEY, contentId);
        }
    }
}
