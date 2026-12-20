package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import xyz.volcanobay.empiric.api.block.BlockTypes;

@Mixin(IronBarsBlock.class)
public abstract class IronBarsBlockMixin {

    @WrapMethod(method = "attachsTo")
    private boolean empiric$attaches(BlockState state, boolean solidSide, Operation<Boolean> original) {
        return original.call(state, solidSide) || BlockTypes.actsAs(state, IronBarsBlock.class) || BlockTypes.actsAs(state, WallBlock.class);
    }
}
