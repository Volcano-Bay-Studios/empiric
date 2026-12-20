package xyz.volcanobay.empiric.mixin.client.content;

import net.minecraft.client.resources.server.DownloadedPackSource;
import net.minecraft.server.packs.repository.RepositorySource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xyz.volcanobay.empiric.client.content.ContentResources;
import xyz.volcanobay.empiric.client.content.DataAssets;

/**
 * Adds the server's synced assets next to the server resource packs and drops them on disconnect with them, and adds
 * the generated data block assets.
 */
@Mixin(DownloadedPackSource.class)
public abstract class DownloadedPackSourceMixin {

    @Inject(method = "createRepositorySource", at = @At("RETURN"), cancellable = true)
    private void empiric$addContent(CallbackInfoReturnable<RepositorySource> cir) {
        RepositorySource vanilla = cir.getReturnValue();
        cir.setReturnValue(packs -> {
            vanilla.loadPacks(packs);
            ContentResources.addPacks(packs);
            DataAssets.addPacks(packs);
        });
    }

    @Inject(method = "cleanupAfterDisconnect", at = @At("HEAD"))
    private void empiric$clearContent(CallbackInfo ci) {
        ContentResources.clear();
    }
}
