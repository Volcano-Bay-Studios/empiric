package xyz.volcanobay.empiric.api.part.module;

/**
 * How a slot holds its children.
 */
public enum SlotKind {
    /**
     * A single point. A child's pose is relative to the socket's origin.
     */
    SOCKET,
    /**
     * A box of room. A child's pose is relative to the box's minimum corner, and the child has to fit inside.
     */
    BAY,
    /**
     * A flat area. Children stand on it, so their lowest point is on the surface.
     */
    SURFACE
}
