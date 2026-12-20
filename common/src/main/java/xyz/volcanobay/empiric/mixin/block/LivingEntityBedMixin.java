package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import xyz.volcanobay.empiric.api.block.BlockTypes;

import java.util.Optional;

@Mixin(LivingEntity.class)
public abstract class LivingEntityBedMixin {

    @Definition(id = "target", type = BedBlock.class)
    @Expression("? instanceof target")
    @ModifyExpressionValue(method = "startSleeping", at = @At("MIXINEXTRAS:EXPRESSION"), require = 0)
    private boolean empiric$bedOccupied(boolean original, @Local BlockState state) {
        return original || BlockTypes.actsAs(state, BedBlock.class);
    }

    @WrapMethod(method = "checkBedExists")
    private boolean empiric$bedExists(Operation<Boolean> original) {
        if (original.call()) {
            return true;
        }
        LivingEntity entity = (LivingEntity) (Object) this;
        Optional<BlockPos> sleeping = entity.getSleepingPos();
        return sleeping.isPresent() && BlockTypes.actsAs(entity.level().getBlockState(sleeping.get()), BedBlock.class);
    }
}
