package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.block.module.CropModule;
import xyz.volcanobay.empiric.api.block.module.NatureModules;

@Mixin(targets = "net.minecraft.world.entity.animal.Bee$BeeGrowCropGoal")
public abstract class BeeGrowCropGoalCropMixin {

    @Definition(id = "is", method = "Lnet/minecraft/world/level/block/state/BlockState;is(Lnet/minecraft/tags/TagKey;)Z")
    @Expression("?.is(?)")
    @ModifyExpressionValue(method = "tick", at = @At("MIXINEXTRAS:EXPRESSION"))
    private boolean empiric$growCrop(boolean original, @Local(ordinal = 0) BlockState state, @Local(ordinal = 1) LocalRef<BlockState> grown) {
        if (original && state.getBlock() instanceof DataBlock) {
            CropModule crop = NatureModules.CROP.get(state);
            if (crop != null && state.hasProperty(crop.ageProperty()) && !crop.isMaxAge(state)) {
                grown.set(crop.stateForAge(state, crop.age(state) + 1));
            }
        }
        return original;
    }
}
