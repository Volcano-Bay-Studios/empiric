package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import xyz.volcanobay.empiric.api.block.BlockTypes;

@Mixin(Entity.class)
public abstract class EntityGateMixin {

    @Definition(id = "target", type = FenceGateBlock.class)
    @Expression("? instanceof target")
    @ModifyExpressionValue(method = "getOnPos(F)Lnet/minecraft/core/BlockPos;", at = @At("MIXINEXTRAS:EXPRESSION"), require = 0)
    private boolean empiric$gate(boolean original, @Local BlockState state) {
        return original || BlockTypes.actsAs(state, FenceGateBlock.class);
    }
}
