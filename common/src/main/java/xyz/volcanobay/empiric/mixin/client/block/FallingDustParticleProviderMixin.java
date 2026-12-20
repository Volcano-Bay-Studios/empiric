package xyz.volcanobay.empiric.mixin.client.block;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.particle.FallingDustParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.block.module.FallingModule;
import xyz.volcanobay.empiric.api.block.module.NatureModules;

@Mixin(FallingDustParticle.Provider.class)
public abstract class FallingDustParticleProviderMixin {

    @WrapOperation(method = "createParticle(Lnet/minecraft/core/particles/BlockParticleOption;Lnet/minecraft/client/multiplayer/ClientLevel;DDDDDD)Lnet/minecraft/client/particle/Particle;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/color/block/BlockColors;getColor(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)I"))
    private int empiric$dustColor(BlockColors colors, BlockState state, Level level, BlockPos pos, Operation<Integer> original) {
        if (state.getBlock() instanceof DataBlock) {
            FallingModule falling = NatureModules.FALLING.get(state);
            if (falling != null) {
                return falling.dustColor(state, level, pos);
            }
        }
        return original.call(colors, state, level, pos);
    }
}
