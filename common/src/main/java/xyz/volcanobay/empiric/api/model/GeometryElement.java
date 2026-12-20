package xyz.volcanobay.empiric.api.model;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3fc;

/**
 * One element box of a JSON model.
 *
 * @param index    Position of the element in the model's {@code elements} array
 * @param group    Path of the innermost group the element is in, which is also the part name of its faces
 * @param from     Corner in pixels, 16 to a block, in the same space as the model's faces
 * @param to       Opposite corner in pixels
 * @param rotation The element's own rotation, or null if it has none
 * @param shade    Whether its faces get directional shading
 */
public record GeometryElement(int index, String group, Vector3fc from, Vector3fc to, @Nullable Rotation rotation, boolean shade) {

    /**
     * @param origin  Pivot in pixels
     * @param axis    {@code "x"}, {@code "y"} or {@code "z"}
     * @param angle   Degrees
     * @param rescale Whether the element is scaled to keep its size when turned
     */
    public record Rotation(Vector3fc origin, String axis, float angle, boolean rescale) {
    }
}
