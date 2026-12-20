package xyz.volcanobay.empiric.mixin.block;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.ai.behavior.HarvestFarmland;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.block.module.CropModule;
import xyz.volcanobay.empiric.api.block.module.NatureModules;

@Mixin(HarvestFarmland.class)
public abstract class HarvestFarmlandCropMixin {

    @Shadow
    @Nullable
    private BlockPos aboveFarmlandPos;
    @Shadow
    private long nextOkStartTime;

    @WrapMethod(method = "validPos")
    private boolean empiric$validPos(BlockPos pos, ServerLevel level, Operation<Boolean> original) {
        BlockState state = level.getBlockState(pos);
        return original.call(pos, level) || empiric$ripe(state);
    }

    @Inject(method = "tick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/Villager;J)V", at = @At("HEAD"))
    private void empiric$harvest(ServerLevel level, Villager owner, long gameTime, CallbackInfo callback) {
        if (aboveFarmlandPos == null || !aboveFarmlandPos.closerToCenterThan(owner.position(), 1.0) || gameTime <= nextOkStartTime) {
            return;
        }
        if (empiric$ripe(level.getBlockState(aboveFarmlandPos))) {
            level.destroyBlock(aboveFarmlandPos, true, owner);
        }
    }

    private static boolean empiric$ripe(BlockState state) {
        if (!(state.getBlock() instanceof DataBlock)) {
            return false;
        }
        CropModule crop = NatureModules.CROP.get(state);
        return crop != null && state.hasProperty(crop.ageProperty()) && crop.isMaxAge(state);
    }
}
