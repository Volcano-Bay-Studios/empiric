package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import xyz.volcanobay.empiric.api.block.BlockTypes;

@Mixin(targets = "net.minecraft.world.entity.animal.Parrot$ParrotWanderGoal")
public abstract class ParrotWanderGoalLeavesMixin {

    @Definition(id = "target", type = LeavesBlock.class)
    @Expression("? instanceof target")
    @ModifyExpressionValue(method = "getTreePos", at = @At("MIXINEXTRAS:EXPRESSION"))
    private boolean empiric$leaves(boolean original, @Local BlockState state) {
        return original || BlockTypes.actsAs(state, LeavesBlock.class);
    }
}
