package xyz.volcanobay.empiric.api.block.module;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Implemented by a block type module to react when the block lands after falling. {@link
 * xyz.volcanobay.empiric.api.content.DataBlock} is a {@link net.minecraft.world.level.block.Fallable} and passes the
 * calls on to every type module that has this.
 */
public interface FallRule {

    default void onLand(Level level, BlockPos pos, BlockState state, BlockState replaced, FallingBlockEntity entity) {
    }

    default void onBrokenAfterFall(Level level, BlockPos pos, FallingBlockEntity entity) {
    }
}
