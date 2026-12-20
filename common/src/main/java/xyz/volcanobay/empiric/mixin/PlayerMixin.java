package xyz.volcanobay.empiric.mixin;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xyz.volcanobay.empiric.api.event.EmpiricEvents;
import xyz.volcanobay.empiric.api.event.UseEntityEvent;
import xyz.volcanobay.empiric.system.HeldThings;

@Mixin(Player.class)
public abstract class PlayerMixin {

    @Inject(method = "interactOn", at = @At("HEAD"), cancellable = true)
    private void empiric$useEntity(Entity target, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (!((Object) this instanceof ServerPlayer player) || player.isSpectator()) {
            return;
        }
        UseEntityEvent event = EmpiricEvents.raise(target, new UseEntityEvent(player, target, hand));
        if (event.result() != null) {
            cir.setReturnValue(event.result());
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("HEAD"))
    private void empiric$saveHeld(CompoundTag tag, CallbackInfo ci) {
        HeldThings.checkpoint((Player) (Object) this);
    }
}
