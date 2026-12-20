package xyz.volcanobay.empiric.api.attachment;

import net.minecraft.world.level.block.state.BlockState;

/**
 * A module on a block or an oct that hears when its block state changes and decides whether it outlives the change.
 */
public interface StateBoundModule {

    /**
     * Whether it stays through a change of state. By default only while the block stays the same.
     */
    default boolean survives(BlockState oldState, BlockState newState) {
        return oldState.is(newState.getBlock());
    }

    default void onStateChanged(BlockState oldState, BlockState newState) {
    }
}
