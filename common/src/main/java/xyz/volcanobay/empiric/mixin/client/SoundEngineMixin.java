package xyz.volcanobay.empiric.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xyz.volcanobay.empiric.client.sound.ClientSoundSystem;

@Mixin(SoundEngine.class)
public class SoundEngineMixin {

    @Shadow
    private boolean loaded;

    @Inject(method = "loadLibrary", at = @At("TAIL"))
    private void empiric$started(CallbackInfo ci) {
        if (loaded) {
            ClientSoundSystem.start();
        }
    }

    @Inject(method = "destroy", at = @At("HEAD"))
    private void empiric$destroyed(CallbackInfo ci) {
        ClientSoundSystem.shutdown();
    }

    @Inject(method = "emergencyShutdown", at = @At("HEAD"))
    private void empiric$emergencyShutdown(CallbackInfo ci) {
        ClientSoundSystem.shutdown();
    }

    @Inject(method = "pause", at = @At("HEAD"))
    private void empiric$paused(CallbackInfo ci) {
        ClientSoundSystem.setPaused(true);
    }

    @Inject(method = "resume", at = @At("HEAD"))
    private void empiric$resumed(CallbackInfo ci) {
        ClientSoundSystem.setPaused(false);
    }

    @Inject(method = "stopAll", at = @At("HEAD"))
    private void empiric$stoppedAll(CallbackInfo ci) {
        ClientSoundSystem.stopAll();
    }

    @Inject(method = "updateSource", at = @At("TAIL"))
    private void empiric$frame(Camera camera, CallbackInfo ci) {
        if (loaded && camera.isInitialized()) {
            ClientSoundSystem.frame(camera);
        }
    }
}
