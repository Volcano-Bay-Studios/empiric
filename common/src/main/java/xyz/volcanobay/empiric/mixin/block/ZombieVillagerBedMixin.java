package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import xyz.volcanobay.empiric.api.block.BlockTypes;

@Mixin(ZombieVillager.class)
public abstract class ZombieVillagerBedMixin {

    @Definition(id = "target", type = BedBlock.class)
    @Expression("? instanceof target")
    @ModifyExpressionValue(method = "getConversionProgress", at = @At("MIXINEXTRAS:EXPRESSION"), require = 0)
    private boolean empiric$conversionBed(boolean original, @Local BlockState state) {
        return original || BlockTypes.actsAs(state, BedBlock.class);
    }
}
