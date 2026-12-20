package xyz.volcanobay.empiric.api.model;

import xyz.volcanobay.empiric.api.module.ThingModuleType;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.registry.Register;

/**
 * {@link ModelStatesModule} on a thing, which covers data parts and block things.
 */
public final class ThingModelStates extends ModelStatesModule<Thing> {

    @Register("model_state")
    public static final ThingModuleType<ThingModelStates> TYPE = ThingModuleType.builder(ThingModelStates.class, ThingModelStates::new)
            .autoAttach(thing -> thing.side() == Side.SERVER && ModelStatesConfig.TYPE.get(thing.type()) != null)
            .build();

    @Override
    protected Object typeOf(Thing thing) {
        return thing.type();
    }
}
