package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import xyz.volcanobay.empiric.api.block.BlockTypes;

@Mixin(FarmBlock.class)
public abstract class FarmBlockMixin {

    @WrapMethod(method = "canSurvive")
    private boolean empiric$gate(BlockState state, LevelReader level, BlockPos pos, Operation<Boolean> original) {
        return original.call(state, level, pos) || BlockTypes.actsAs(level.getBlockState(pos.above()), FenceGateBlock.class);
    }
}
