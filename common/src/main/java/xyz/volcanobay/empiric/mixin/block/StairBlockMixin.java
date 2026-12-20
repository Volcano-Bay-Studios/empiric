package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import xyz.volcanobay.empiric.api.block.BlockTypes;

@Mixin(StairBlock.class)
public abstract class StairBlockMixin {

    @WrapMethod(method = "isStairs")
    private static boolean empiric$stairs(BlockState state, Operation<Boolean> original) {
        return original.call(state) || BlockTypes.actsAs(state, StairBlock.class);
    }
}
