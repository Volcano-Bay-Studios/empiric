package xyz.volcanobay.empiric.mixin.client.emissive;

import net.minecraft.client.renderer.texture.SpriteContents;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xyz.volcanobay.empiric.api.client.emissive.EmissiveTextures;
import xyz.volcanobay.empiric.ext.SpriteTickerExtension;

@Mixin(targets = "net.minecraft.client.renderer.texture.SpriteContents$Ticker")
public class SpriteContentsTickerMixin implements SpriteTickerExtension {

    @Shadow
    int frame;
    @Shadow
    int subFrame;
    @Unique
    @Nullable
    private SpriteContents empiric$contents;

    @Override
    public void empiric$setContents(SpriteContents contents) {
        empiric$contents = contents;
    }

    @Inject(method = "tickAndUpload", at = @At("TAIL"))
    private void empiric$tickEmissive(int x, int y, CallbackInfo ci) {
        if (empiric$contents != null) {
            EmissiveTextures.tick(empiric$contents, frame, subFrame);
        }
    }
}
