package xyz.volcanobay.empiric.api.part.module;

/**
 * The shape of a {@link PointSpec}. Every shape is centred on its point and faces the point's +z.
 */
public enum PointKind {
    /**
     * Just the point.
     */
    POINT,
    /**
     * A flat rectangle of width by height across the point's x and y, such as an area light or a screen.
     */
    PLANE,
    /**
     * A box of width by height by depth.
     */
    BOX
}
