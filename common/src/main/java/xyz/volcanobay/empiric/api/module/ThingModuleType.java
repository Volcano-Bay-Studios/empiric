package xyz.volcanobay.empiric.api.module;

import net.minecraft.resources.ResourceLocation;
import xyz.volcanobay.empiric.api.attachment.EmpiricAttachments;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleId;
import xyz.volcanobay.empiric.core.module.ModuleType;

import java.util.function.Supplier;

public class ThingModuleType<M extends Module<Thing>> extends ModuleType<M, Thing> {

    protected ThingModuleType(ModuleType.Builder<M, Thing, ?> builder) {
        super(builder);
    }

    public static <M extends Module<Thing>> Builder<M> builder(ResourceLocation id, Class<M> moduleClass, Supplier<M> factory) {
        return new Builder<>(id::toString, moduleClass, factory);
    }

    public static <M extends Module<Thing>> Builder<M> builder(Class<M> moduleClass, Supplier<M> factory) {
        return new Builder<>(null, moduleClass, factory);
    }

    public static final class Builder<M extends Module<Thing>> extends ModuleType.Builder<M, Thing, ThingModuleType<M>> {

        private Builder(ModuleId id, Class<M> moduleClass, Supplier<M> factory) {
            super(id, moduleClass, EmpiricAttachments.THING, factory, ThingModuleType::new);
        }
    }
}
