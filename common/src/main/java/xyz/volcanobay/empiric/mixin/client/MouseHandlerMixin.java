package xyz.volcanobay.empiric.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xyz.volcanobay.empiric.client.ControlClient;
import xyz.volcanobay.empiric.client.ui.surface.SurfaceInput;
import xyz.volcanobay.empiric.client.ui.tooltip.TooltipSystem;

@Mixin(MouseHandler.class)
public class MouseHandlerMixin {

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void empiric$surfaceScroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
        if (yOffset != 0 && (TooltipSystem.scroll(yOffset) || SurfaceInput.scroll(yOffset) || ControlClient.scroll(yOffset))) {
            ci.cancel();
        }
    }

    @WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void empiric$controlLook(LocalPlayer player, double yaw, double pitch, Operation<Void> original) {
        if (ControlClient.dragging()) {
            ControlClient.look(yaw, pitch);
            return;
        }
        original.call(player, yaw, pitch);
    }
}
