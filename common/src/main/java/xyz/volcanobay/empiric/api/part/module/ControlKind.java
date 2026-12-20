package xyz.volcanobay.empiric.api.part.module;

/**
 * How a {@link ControlSpec} turns the pointer into its value.
 */
public enum ControlKind {
    /**
     * Its value is the maximum while pressed and the minimum once released.
     */
    BUTTON,
    /**
     * A press moves it to its next position, from the minimum to the maximum in its steps and back to the minimum.
     * Without steps it flips between the two. Scrolling moves it a step either way.
     */
    SWITCH,
    /**
     * Dragging around its middle turns it, clockwise as seen from the front raises the value, over {@link ControlSpec#turn}
     * degrees for the whole range. Scrolling moves it a step.
     */
    DIAL,
    /**
     * Dragging along its x moves it, over {@link ControlSpec#travel} pixels for the whole range. Scrolling moves it a step.
     */
    SLIDER
}
