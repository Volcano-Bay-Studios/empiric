package xyz.volcanobay.empiric.api.thing;

import xyz.volcanobay.empiric.api.module.ThingModuleType;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.registry.Register;

/**
 * A plain on and off switch for a thing, as the module {@code empiric:switch}. A control or a graph sets {@link #on}
 * with the field {@code empiric:switch.on}, and a model state, a type module or a graph can read it. {@link #enabled}
 * is only a flag for mods to read, such as to lock the switch. The module itself doesn't act on it.
 * <p>
 * Clients can't set its fields. The server owns the value, and controls reach it through their own packet.
 */
public final class SwitchModule extends Module<Thing> {

    @Register("switch")
    public static final ThingModuleType<SwitchModule> TYPE = ThingModuleType.builder(SwitchModule.class, SwitchModule::new).build();

    @Data
    public boolean on;
    @Data
    public boolean enabled = true;
}
