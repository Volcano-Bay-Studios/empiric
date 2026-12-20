package xyz.volcanobay.empiric.api.part.module;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

import java.util.ArrayList;
import java.util.List;

/**
 * The named points a part has, as a {@code "points"} list of {@link PointSpec}.
 */
public class Points extends Module<TypeAttachment> {

    @Data
    public List<PointSpec> points = new ArrayList<>();

    public static Points of(PointSpec... specs) {
        Points points = new Points();
        points.points = new ArrayList<>(List.of(specs));
        return points;
    }

    public @Nullable PointSpec get(String id) {
        for (PointSpec spec : points) {
            if (spec.id.equals(id)) {
                return spec;
            }
        }
        return null;
    }
}
