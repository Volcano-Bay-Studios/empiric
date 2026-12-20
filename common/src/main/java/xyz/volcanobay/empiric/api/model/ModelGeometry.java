package xyz.volcanobay.empiric.api.model;

import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * The parsed geometry of one model, handed to {@link ModelGeometryListener}s. The vectors in it are read only.
 *
 * @param id       The model's id
 * @param faces    Every face of the model, part by part
 * @param elements The element boxes, for JSON models. Empty for OBJ models
 * @param groups   The groups that say how the parts nest and pivot, for JSON models
 */
public record ModelGeometry(ResourceLocation id, List<GeometryFace> faces, List<GeometryElement> elements, List<ModelGroup> groups) {
}
