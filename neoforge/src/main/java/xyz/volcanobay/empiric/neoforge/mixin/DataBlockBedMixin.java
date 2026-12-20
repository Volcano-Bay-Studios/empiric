package xyz.volcanobay.empiric.neoforge.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.extensions.IBlockExtension;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.block.BlockTypes;

/**
 * NeoForge asks the block whether it is a bed where vanilla checks for a {@link BedBlock}, so data blocks with the bed
 * type module answer yes.
 */
@Mixin(DataBlock.class)
public abstract class DataBlockBedMixin implements IBlockExtension {

    @Override
    public boolean isBed(BlockState state, BlockGetter level, BlockPos pos, @Nullable LivingEntity sleeper) {
        return BlockTypes.actsAs(state, BedBlock.class);
    }
}
