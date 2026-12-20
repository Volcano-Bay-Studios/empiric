package xyz.volcanobay.empiric.api.thing;

/**
 * What the pointer did to a control.
 */
public enum ControlPhase {
    /**
     * It came onto the control.
     */
    HOVER,
    /**
     * It left the control without pressing, or after a release.
     */
    LEAVE,
    PRESS,
    /**
     * It moved while pressed.
     */
    DRAG,
    RELEASE,
    SCROLL
}
