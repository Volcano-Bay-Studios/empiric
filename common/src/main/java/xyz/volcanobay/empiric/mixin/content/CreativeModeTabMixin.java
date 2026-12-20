package xyz.volcanobay.empiric.mixin.content;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xyz.volcanobay.empiric.api.content.CreativeTabs;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Adds the items data puts into a creative tab, see {@link CreativeTabs}.
 */
@Mixin(CreativeModeTab.class)
public abstract class CreativeModeTabMixin {

    @Unique
    private static final ResourceLocation OP_BLOCKS = ResourceLocation.withDefaultNamespace("op_blocks");

    @Shadow
    private Collection<ItemStack> displayItems;

    @Shadow
    private Set<ItemStack> displayItemsSearchTab;

    @Inject(method = "buildContents", at = @At("RETURN"))
    private void empiric$allocate(CreativeModeTab.ItemDisplayParameters parameters, CallbackInfo ci) {
        ResourceKey<CreativeModeTab> key = BuiltInRegistries.CREATIVE_MODE_TAB.getResourceKey((CreativeModeTab) (Object) this).orElse(null);
        if (key == null) {
            return;
        }
        List<ItemStack> allocations = CreativeTabs.allocations(key);
        if (allocations.isEmpty() || key.location().equals(OP_BLOCKS) && !parameters.hasPermissions()) {
            return;
        }
        Set<ItemStack> items = ItemStackLinkedSet.createTypeAndComponentsSet();
        Set<ItemStack> search = ItemStackLinkedSet.createTypeAndComponentsSet();
        items.addAll(displayItems);
        search.addAll(displayItemsSearchTab);
        for (ItemStack stack : allocations) {
            if (stack.isItemEnabled(parameters.enabledFeatures())) {
                items.add(stack.copy());
                search.add(stack.copy());
            }
        }
        displayItems = items;
        displayItemsSearchTab = search;
    }
}
