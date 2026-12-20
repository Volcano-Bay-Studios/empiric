package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import xyz.volcanobay.empiric.api.block.BlockTypes;

@Mixin(BedBlock.class)
public abstract class BedBlockMixin {

    @Nullable
    @WrapMethod(method = "getBedOrientation", require = 0)
    private static Direction empiric$orientation(BlockGetter level, BlockPos pos, Operation<Direction> original) {
        Direction direction = original.call(level, pos);
        if (direction != null) {
            return direction;
        }
        BlockState state = level.getBlockState(pos);
        return BlockTypes.actsAs(state, BedBlock.class) ? state.getValue(BlockStateProperties.HORIZONTAL_FACING) : null;
    }

    @WrapMethod(method = "isBunkBed", require = 0)
    private static boolean empiric$bunkBed(BlockGetter level, BlockPos pos, Operation<Boolean> original) {
        return original.call(level, pos) || BlockTypes.actsAs(level.getBlockState(pos.below()), BedBlock.class);
    }
}
