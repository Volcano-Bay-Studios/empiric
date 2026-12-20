package xyz.volcanobay.empiric.api.block.module;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Implemented by a block type module to choose the stack a player gets when picking the block, such as a crop that
 * gives its seed. The first type module that returns a stack wins.
 */
public interface CloneRule {

    @Nullable
    ItemStack cloneItem(BlockState state, LevelReader level, BlockPos pos);
}
