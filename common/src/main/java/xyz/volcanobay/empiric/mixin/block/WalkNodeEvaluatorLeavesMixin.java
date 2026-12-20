package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import xyz.volcanobay.empiric.api.block.BlockTypes;

@Mixin(WalkNodeEvaluator.class)
public abstract class WalkNodeEvaluatorLeavesMixin {

    @Definition(id = "target", type = LeavesBlock.class)
    @Expression("? instanceof target")
    @ModifyExpressionValue(method = "getPathTypeFromState", at = @At("MIXINEXTRAS:EXPRESSION"))
    private static boolean empiric$leaves(boolean original, @Local BlockState state) {
        return original || BlockTypes.actsAs(state, LeavesBlock.class);
    }
}
