package xyz.volcanobay.empiric.api.block.module;

import net.minecraft.world.level.block.state.BlockState;

/**
 * Implemented by a block type module to say when the block's state can't take water, such as a double slab.
 * {@link xyz.volcanobay.empiric.api.content.DataBlock} asks it before it lets a bucket or flowing water waterlog the
 * block.
 */
public interface LiquidRule {

    boolean allowsLiquid(BlockState state);
}
