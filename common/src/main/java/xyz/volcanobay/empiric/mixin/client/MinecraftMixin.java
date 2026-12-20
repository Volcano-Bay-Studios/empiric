package xyz.volcanobay.empiric.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.client.ActionClient;
import xyz.volcanobay.empiric.client.ControlClient;
import xyz.volcanobay.empiric.client.EntityThingClient;
import xyz.volcanobay.empiric.client.ui.surface.SurfaceInput;
import xyz.volcanobay.empiric.client.ui.tooltip.TooltipSystem;
import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.networking.packet.BlockCopyC2SPacket;
import xyz.volcanobay.empiric.system.WorldModuleSystem;

@Mixin(Minecraft.class)
public class MinecraftMixin {

    @Shadow
    public LocalPlayer player;
    @Shadow
    public ClientLevel level;
    @Shadow
    public HitResult hitResult;

    @Inject(method = "updateLevelInEngines", at = @At("HEAD"))
    private void empiric$levelChanged(ClientLevel level, CallbackInfo ci) {
        WorldModuleSystem.clientLevelChanged(level);
    }

    @Inject(method = "pickBlock", at = @At("HEAD"), cancellable = true)
    private void empiric$copyBlockModules(CallbackInfo ci) {
        if (player == null || level == null || !player.getAbilities().instabuild || !Screen.hasControlDown()) {
            return;
        }
        if (!(hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        BlockPos pos = hit.getBlockPos();
        if (level.getBlockState(pos).hasBlockEntity()) {
            return;
        }
        BlockAttachment attachment = BlockAttachment.find(level, pos);
        if (attachment != null && attachment.modules().hasModules()) {
            PacketTarget.server().send(new BlockCopyC2SPacket(pos, player.getInventory().selected));
            ci.cancel();
        }
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void empiric$surfaceAttack(CallbackInfoReturnable<Boolean> cir) {
        if (TooltipSystem.press(Keys.LEFT_BUTTON) || SurfaceInput.press(Keys.LEFT_BUTTON) || ActionClient.attack()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void empiric$surfaceUse(CallbackInfo ci) {
        if (TooltipSystem.press(Keys.RIGHT_BUTTON) || SurfaceInput.press(Keys.RIGHT_BUTTON)) {
            ci.cancel();
            return;
        }
        if (ControlClient.use() || ActionClient.use() || EntityThingClient.use()) {
            ci.cancel();
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void empiric$surfaceHold(boolean leftClick, CallbackInfo ci) {
        if (leftClick && (TooltipSystem.active() || SurfaceInput.active() || ActionClient.holdsAttack())) {
            ci.cancel();
        }
    }
}
