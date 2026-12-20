package xyz.volcanobay.empiric.api.action;

import xyz.volcanobay.empiric.api.thing.Thing;

/**
 * An action of a thing that an input resolved to.
 */
public record ActionTarget(Thing thing, ActionSpec action) {
}
