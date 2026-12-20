package xyz.volcanobay.empiric.api.part.module;

/**
 * How firmly a slot keeps what is in it.
 */
public enum HoldMode {
    /**
     * Anything can take the child out.
     */
    FRICTION,
    /**
     * Players can't take the child out, but systems can.
     */
    LATCHED,
    /**
     * Only a forced removal takes the child out.
     */
    LOCKED
}
