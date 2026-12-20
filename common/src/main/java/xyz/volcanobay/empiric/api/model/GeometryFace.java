package xyz.volcanobay.empiric.api.model;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2fc;
import org.joml.Vector3fc;
import xyz.volcanobay.empiric.model.ModelRenderKind;

import java.util.List;

/**
 * A triangle or quad of a model. The lists have one entry per vertex, 3 or 4, in drawing order.
 *
 * @param part        The part (group path) the face belongs to. Empty for faces in no named part
 * @param positions   Vertices in model space, in blocks, so a model sized as a block spans 0 to 1. This is the space the pose of an instance applies to
 * @param normals     Vertex normals in model space
 * @param spriteUvs   Texture coordinates inside the sprite, 0 to 1 across the whole sprite
 * @param atlasUvs    The same coordinates in atlas space, 0 to 1 across the whole atlas
 * @param atlas       The atlas the sprite is in, the block atlas for every Empiric model
 * @param texture     The sprite's own texture id, as the model names it
 * @param u0          Left edge of the sprite in the atlas, 0 to 1
 * @param v0          Top edge of the sprite in the atlas, 0 to 1
 * @param u1          Right edge of the sprite in the atlas, 0 to 1
 * @param v1          Bottom edge of the sprite in the atlas, 0 to 1
 * @param kind        Whether the face is solid, cutout or translucent
 * @param shade       Whether the face gets directional shading
 * @param doubleSided Whether the model draws the back of its faces too
 * @param element     Index of the {@link GeometryElement} the face is from, or -1 for a polygon of an OBJ model
 * @param direction   The side of its element the face is on ({@code "north"}, {@code "up"} and so on), or null for an OBJ polygon
 * @param cullFace    The side whose neighbour hides the face in the JSON, or null if it has none
 */
public record GeometryFace(String part,
                           List<Vector3fc> positions,
                           List<Vector3fc> normals,
                           List<Vector2fc> spriteUvs,
                           List<Vector2fc> atlasUvs,
                           ResourceLocation atlas,
                           ResourceLocation texture,
                           float u0,
                           float v0,
                           float u1,
                           float v1,
                           ModelRenderKind kind,
                           boolean shade,
                           boolean doubleSided,
                           int element,
                           @Nullable String direction,
                           @Nullable String cullFace) {
}
