package xyz.volcanobay.empiric.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xyz.volcanobay.empiric.api.event.EmpiricEvents;
import xyz.volcanobay.empiric.api.event.UseBlockEvent;

@Mixin(ServerPlayerGameMode.class)
public abstract class ServerPlayerGameModeMixin {

    @Shadow
    public abstract GameType getGameModeForPlayer();

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void empiric$useBlock(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        if (getGameModeForPlayer() == GameType.SPECTATOR) {
            return;
        }
        UseBlockEvent event = EmpiricEvents.raise(level, hit.getBlockPos(), new UseBlockEvent(player, level, hand, hit));
        if (event.result() != null) {
            cir.setReturnValue(event.result());
        }
    }
}
