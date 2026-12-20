package xyz.volcanobay.empiric.client.model;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.model.GeometryElement;
import xyz.volcanobay.empiric.model.ParsedGeometry;

import java.util.List;
import java.util.Map;

record ParsedModel(ParsedGeometry geometry, Map<String, List<FaceSource>> sources, List<GeometryElement> elements) {

    record FaceSource(int element, String direction, @Nullable String cullFace) {
    }

    static ParsedModel of(ParsedGeometry geometry) {
        return new ParsedModel(geometry, Map.of(), List.of());
    }
}
