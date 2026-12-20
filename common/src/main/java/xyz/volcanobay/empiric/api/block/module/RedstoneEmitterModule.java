package xyz.volcanobay.empiric.api.block.module;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.block.BlockHooks;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

/**
 * Makes a data block give a constant redstone signal to its neighbours, the way a block of redstone does. It adds no
 * state of its own.
 */
public class RedstoneEmitterModule extends Module<TypeAttachment> implements BlockHooks {

    /**
     * The signal strength, from 0 to 15.
     */
    @Data
    public int power = 15;
    /**
     * Whether the block only gives its signal while its {@code lit} state is true.
     */
    @Data(id = "when_lit")
    public boolean whenLit = false;

    @Override
    public boolean isSignalSource(BlockState state, boolean source) {
        return true;
    }

    @Override
    public int signal(BlockState state, BlockGetter level, BlockPos pos, Direction direction, boolean direct, int signal) {
        if (direct || whenLit && !state.getValue(DataBlock.LIT)) {
            return signal;
        }
        return Math.max(signal, Math.clamp(power, 0, 15));
    }
}
