package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import xyz.volcanobay.empiric.api.block.BlockTypes;

@Mixin(RedStoneWireBlock.class)
public abstract class RedStoneWireBlockMixin {

    @Definition(id = "target", type = TrapDoorBlock.class)
    @Expression("? instanceof target")
    @ModifyExpressionValue(method = "getConnectingSide", at = @At("MIXINEXTRAS:EXPRESSION"), require = 0)
    private boolean empiric$trapdoor(boolean original, @Local BlockState state) {
        return original || BlockTypes.actsAs(state, TrapDoorBlock.class);
    }
}
