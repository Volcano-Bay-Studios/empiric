package xyz.volcanobay.empiric.client.model;

import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.joml.Vector2fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import xyz.volcanobay.empiric.api.model.GeometryFace;
import xyz.volcanobay.empiric.api.model.ModelGeometry;
import xyz.volcanobay.empiric.model.ModelFace;
import xyz.volcanobay.empiric.model.ModelVertex;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

final class GeometryPublisher {

    private GeometryPublisher() {
    }

    static ModelGeometry build(ResourceLocation id, ParsedModel parsed, Function<ResourceLocation, TextureAtlasSprite> sprites, boolean doubleSided) {
        List<GeometryFace> faces = new ArrayList<>();
        for (Map.Entry<String, List<ModelFace>> entry : parsed.geometry().parts().entrySet()) {
            List<ParsedModel.FaceSource> sources = parsed.sources().get(entry.getKey());
            List<ModelFace> partFaces = entry.getValue();
            for (int i = 0; i < partFaces.size(); i++) {
                ParsedModel.FaceSource source = sources != null && i < sources.size() ? sources.get(i) : null;
                faces.add(face(entry.getKey(), partFaces.get(i), source, sprites, doubleSided));
            }
        }
        return new ModelGeometry(id, List.copyOf(faces), List.copyOf(parsed.elements()), List.copyOf(parsed.geometry().groups()));
    }

    private static GeometryFace face(String part, ModelFace face, @Nullable ParsedModel.FaceSource source, Function<ResourceLocation, TextureAtlasSprite> sprites, boolean doubleSided) {
        TextureAtlasSprite sprite = sprites.apply(face.texture());
        float u0 = sprite.getU0();
        float v0 = sprite.getV0();
        float u1 = sprite.getU1();
        float v1 = sprite.getV1();
        List<Vector3fc> positions = new ArrayList<>(4);
        List<Vector3fc> normals = new ArrayList<>(4);
        List<Vector2fc> spriteUvs = new ArrayList<>(4);
        List<Vector2fc> atlasUvs = new ArrayList<>(4);
        for (ModelVertex vertex : face.vertices()) {
            positions.add(new Vector3f(vertex.position()));
            normals.add(new Vector3f(vertex.normal()));
            if (face.atlasUv()) {
                atlasUvs.add(new Vector2f(vertex.u(), vertex.v()));
                spriteUvs.add(new Vector2f(fraction(vertex.u(), u0, u1), fraction(vertex.v(), v0, v1)));
            } else {
                spriteUvs.add(new Vector2f(vertex.u(), vertex.v()));
                atlasUvs.add(new Vector2f(u0 + vertex.u() * (u1 - u0), v0 + vertex.v() * (v1 - v0)));
            }
        }
        return new GeometryFace(part, List.copyOf(positions), List.copyOf(normals), List.copyOf(spriteUvs), List.copyOf(atlasUvs),
                TextureAtlas.LOCATION_BLOCKS, face.texture(), u0, v0, u1, v1, face.kind(), face.shade(), doubleSided,
                source == null ? -1 : source.element(), source == null ? null : source.direction(), source == null ? null : source.cullFace());
    }

    private static float fraction(float value, float from, float to) {
        return to == from ? 0 : (value - from) / (to - from);
    }
}
