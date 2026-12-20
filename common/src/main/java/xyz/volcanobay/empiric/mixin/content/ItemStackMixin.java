package xyz.volcanobay.empiric.mixin.content;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xyz.volcanobay.empiric.content.DataHosts;
import xyz.volcanobay.empiric.content.LegacyContentBlock;
import xyz.volcanobay.empiric.content.replay.RegistryReplay;
import xyz.volcanobay.empiric.registry.EmpiricDataComponents;
import xyz.volcanobay.empiric.system.HeldThings;

@Mixin(ItemStack.class)
public abstract class ItemStackMixin {

    @Shadow
    @Final
    @Mutable
    @Deprecated
    private Item item;

    @Shadow
    @Final
    @Mutable
    PatchedDataComponentMap components;

    @ModifyReturnValue(method = "isEmpty", at = @At("RETURN"))
    private boolean empiric$removedIsEmpty(boolean empty) {
        return empty || RegistryReplay.isRemoved(item);
    }

    @Inject(method = "copy", at = @At("HEAD"))
    private void empiric$writeHeld(CallbackInfoReturnable<ItemStack> cir) {
        HeldThings.beforeCopy(empiric$self());
    }

    @Unique
    private ItemStack empiric$self() {
        return (ItemStack) (Object) this;
    }

    // Remove after 0.2.15
    @Inject(method = "<init>(Lnet/minecraft/core/Holder;ILnet/minecraft/core/component/DataComponentPatch;)V", at = @At("TAIL"))
    private void empiric$convertContent(Holder<Item> holder, int count, DataComponentPatch patch, CallbackInfo ci) {
        if (!(item instanceof BlockItem blockItem && blockItem.getBlock() instanceof LegacyContentBlock)) {
            return;
        }
        String id = components.get(EmpiricDataComponents.CONTENT.get());
        Item converted = id == null ? null : DataHosts.item(id);
        if (converted != null) {
            item = converted;
            components = PatchedDataComponentMap.fromPatch(converted.components(), patch);
            components.remove(EmpiricDataComponents.CONTENT.get());
        }
    }
}
