package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import xyz.volcanobay.empiric.api.block.BlockTypes;
import xyz.volcanobay.empiric.api.block.module.FenceModule;

@Mixin(FenceBlock.class)
public abstract class FenceBlockMixin {

    @WrapMethod(method = "connectsTo")
    private boolean empiric$connects(BlockState state, boolean sideSolid, Direction direction, Operation<Boolean> original) {
        return original.call(state, sideSolid, direction) || BlockTypes.actsAs(state, FenceGateBlock.class) && FenceGateBlock.connectsToDirection(state, direction);
    }

    @WrapMethod(method = "isSameFence")
    private boolean empiric$sameFence(BlockState state, Operation<Boolean> original) {
        Block self = (Block) (Object) this;
        return original.call(state) || FenceModule.isDataFence(state, self.defaultBlockState().is(BlockTags.WOODEN_FENCES));
    }
}
