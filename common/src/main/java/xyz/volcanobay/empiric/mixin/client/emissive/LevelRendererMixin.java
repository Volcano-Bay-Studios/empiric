package xyz.volcanobay.empiric.mixin.client.emissive;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xyz.volcanobay.empiric.client.emissive.ChunkGlow;
import xyz.volcanobay.empiric.client.emissive.GlowTarget;

@Mixin(LevelRenderer.class)
public class LevelRendererMixin {

    @Shadow
    @Final
    private ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections;

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void empiric$beginLevel(CallbackInfo ci) {
        ChunkGlow.setSections(visibleSections);
        GlowTarget.setInLevel(true);
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void empiric$endLevel(CallbackInfo ci) {
        GlowTarget.setInLevel(false);
    }
}
