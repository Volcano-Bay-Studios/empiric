package xyz.volcanobay.empiric.mixin.client;

import net.minecraft.client.sounds.MusicManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xyz.volcanobay.empiric.client.sound.ClientMusic;

@Mixin(MusicManager.class)
public abstract class MusicManagerMixin {

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void empiric$holdForProceduralMusic(CallbackInfo callback) {
        if (ClientMusic.isPlaying()) {
            ((MusicManager) (Object) this).stopPlaying();
            callback.cancel();
        }
    }
}
