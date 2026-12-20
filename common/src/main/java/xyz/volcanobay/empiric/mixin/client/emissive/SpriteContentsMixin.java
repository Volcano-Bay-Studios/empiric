package xyz.volcanobay.empiric.mixin.client.emissive;

import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteTicker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xyz.volcanobay.empiric.ext.SpriteTickerExtension;

@Mixin(SpriteContents.class)
public class SpriteContentsMixin {

    @Inject(method = "createTicker", at = @At("RETURN"))
    private void empiric$linkTicker(CallbackInfoReturnable<SpriteTicker> cir) {
        if (cir.getReturnValue() instanceof SpriteTickerExtension extension) {
            extension.empiric$setContents((SpriteContents) (Object) this);
        }
    }
}
