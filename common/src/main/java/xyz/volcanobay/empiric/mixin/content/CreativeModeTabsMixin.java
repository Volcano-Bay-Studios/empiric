package xyz.volcanobay.empiric.mixin.content;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xyz.volcanobay.empiric.api.content.CreativeTabs;

/**
 * Rebuilds the creative tabs, and so the search, when the items data adds to them change.
 */
@Mixin(CreativeModeTabs.class)
public abstract class CreativeModeTabsMixin {

    @Shadow
    private static CreativeModeTab.ItemDisplayParameters CACHED_PARAMETERS;

    @Unique
    private static int empiric$tabVersion = -1;

    @Inject(method = "tryRebuildTabContents", at = @At("HEAD"))
    private static void empiric$contentChanged(FeatureFlagSet features, boolean permissions, HolderLookup.Provider registries, CallbackInfoReturnable<Boolean> cir) {
        int tabVersion = CreativeTabs.version();
        if (tabVersion != empiric$tabVersion) {
            empiric$tabVersion = tabVersion;
            CACHED_PARAMETERS = null;
        }
    }
}
