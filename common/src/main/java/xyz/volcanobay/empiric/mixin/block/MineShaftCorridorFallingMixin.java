package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import xyz.volcanobay.empiric.api.block.BlockTypes;

@Mixin(targets = "net.minecraft.world.level.levelgen.structure.structures.MineshaftPieces$MineShaftCorridor")
public abstract class MineShaftCorridorFallingMixin {

    @Definition(id = "target", type = FallingBlock.class)
    @Expression("? instanceof target")
    @ModifyExpressionValue(method = "canHangChainBelow", at = @At("MIXINEXTRAS:EXPRESSION"))
    private boolean empiric$falling(boolean original, @Local(argsOnly = true) BlockState state) {
        return original || BlockTypes.actsAs(state, FallingBlock.class);
    }
}
