package xyz.volcanobay.empiric.mixin.content;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Lets a data block take a new state definition while the game runs, when its prototype changes its properties.
 */
@Mixin(Block.class)
public interface BlockMutator {

    @Mutable
    @Accessor("stateDefinition")
    void empiric$setStateDefinition(StateDefinition<Block, BlockState> definition);
}
