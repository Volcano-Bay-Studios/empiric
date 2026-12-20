package xyz.volcanobay.empiric.platform;

import xyz.volcanobay.empiric.api.action.ActionSetSpec;
import xyz.volcanobay.empiric.api.data.ExtensionDataSpec;
import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.api.part.module.SlotExtras;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.api.thing.BodyPoints;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.behavior.EmpiricBehaviors;
import xyz.volcanobay.empiric.api.module.SelfModule;
import xyz.volcanobay.empiric.core.data.SpecRegistry;
import xyz.volcanobay.empiric.core.entry.DataEntrySystem;
import xyz.volcanobay.empiric.core.module.ModuleSystem;
import xyz.volcanobay.empiric.core.plugin.EmpiricPlugin;
import xyz.volcanobay.empiric.data.EmpiricBuffers;
import xyz.volcanobay.empiric.data.MinecraftSpecs;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.SubLevelModuleSystem;
import xyz.volcanobay.empiric.system.TemperatureSystem;

public final class EmpiricPlatform implements EmpiricPlugin {

    @Override
    public void registerSpecs(SpecRegistry specs) {
        MinecraftSpecs.registerRegistries(specs);
        // Registered here, not in static initializers, which can run after a data type that needs them is bound
        ActionSetSpec.register(specs);
        specs.register(SlotExtras.class, new ExtensionDataSpec<>("Slot extras", SlotSpec.EXTENSIONS, SlotExtras::new));
    }

    @Override
    public void registerData(DataEntrySystem data) {
        TemperatureSystem.registerData(data);
        AtmosphereSystem.registerData(data);
        BodyPoints.registerData(data);
        GraphBehaviors.registerData(data);
    }

    @Override
    public void registerAttachments(ModuleSystem modules) {
        modules.bufferFactory(EmpiricBuffers::buffer);
        modules.errorHandler(Empiric.LOGGER::error);
        if (ModCompat.SABLE) {
            SubLevelModuleSystem.registerAttachment(modules);
        }
    }

    @Override
    public void registerBehaviors(ModuleSystem modules) {
        EmpiricBehaviors.register(modules);
    }

    @Override
    public void registerModules(ModuleSystem modules) {
        SelfModule.register(modules);
    }
}
