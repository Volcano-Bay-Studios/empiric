package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.UseBonemeal;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.block.module.CropModule;
import xyz.volcanobay.empiric.api.block.module.NatureModules;

@Mixin(UseBonemeal.class)
public abstract class UseBonemealCropMixin {

    @WrapMethod(method = "validPos")
    private boolean empiric$validPos(BlockPos pos, ServerLevel level, Operation<Boolean> original) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof DataBlock) {
            CropModule crop = NatureModules.CROP.get(state);
            if (crop != null && state.hasProperty(crop.ageProperty())) {
                return !crop.isMaxAge(state);
            }
        }
        return original.call(pos, level);
    }
}
