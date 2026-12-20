package xyz.volcanobay.empiric.api.thing;

import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;

import java.util.Map;

/**
 * An entity that carries things in its own way, such as a mod's entity for a thing lying loose in the world. It gives
 * its points itself and places them with its own frame, so the thing can turn freely with the entity's physics. The
 * things are held by its {@link EntityThingRoot} like any body points, so they save, sync, draw, aim and move the same.
 */
public interface ThingCarrier {

    /**
     * @return Its points by id, which replace registered {@link BodyPoints} with the same id
     */
    Map<String, SlotSpec> carriedPoints();

    /**
     * @return A new matrix from the point's frame to pixels from the entity's position at the partial tick, in place of
     * {@link BodyPoints#frame}
     */
    Matrix4f carriedFrame(SlotSpec point, float partialTick);
}
