package xyz.volcanobay.empiric.mixin.content;

import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(MappedRegistry.class)
public interface MappedRegistryAccessor<T> {

    @Accessor("frozen")
    boolean empiric$frozen();

    @Accessor("frozen")
    void empiric$setFrozen(boolean frozen);

    @Accessor("unregisteredIntrusiveHolders")
    Map<T, Holder.Reference<T>> empiric$intrusiveHolders();

    @Accessor("unregisteredIntrusiveHolders")
    void empiric$setIntrusiveHolders(Map<T, Holder.Reference<T>> holders);
}
