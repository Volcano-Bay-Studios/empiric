package xyz.volcanobay.empiric.mixin.client.emissive;

import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.client.emissive.EmissiveTextures;

@Mixin(TextureAtlas.class)
public class TextureAtlasMixin {

    @Inject(method = "upload", at = @At("TAIL"))
    private void empiric$buildEmissive(SpriteLoader.Preparations preparations, CallbackInfo ci) {
        TextureAtlas atlas = (TextureAtlas) (Object) this;
        if (!atlas.location().equals(TextureAtlas.LOCATION_BLOCKS)) {
            return;
        }
        try {
            EmissiveTextures.rebuild(atlas, preparations);
        } catch (RuntimeException e) {
            Empiric.LOGGER.error("Couldn't build the emissive atlas", e);
        }
    }
}
