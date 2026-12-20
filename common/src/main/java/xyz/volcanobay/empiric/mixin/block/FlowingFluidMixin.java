package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FlowingFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import xyz.volcanobay.empiric.api.content.DataBlock;

/**
 * Every data block is a {@link LiquidBlockContainer}, but only one with {@code waterlogged} can hold water. Flowing
 * water treats the others like any block, so it washes away the ones that don't block motion.
 */
@Mixin(FlowingFluid.class)
public abstract class FlowingFluidMixin {

    @Definition(id = "LiquidBlockContainer", type = LiquidBlockContainer.class)
    @Expression("? instanceof LiquidBlockContainer")
    @ModifyExpressionValue(method = {"canHoldFluid", "spreadTo"}, at = @At("MIXINEXTRAS:EXPRESSION"), require = 0)
    private boolean empiric$container(boolean original, @Local(argsOnly = true) BlockState state) {
        return original && !(state.getBlock() instanceof DataBlock && !state.hasProperty(BlockStateProperties.WATERLOGGED));
    }
}
