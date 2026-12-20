package xyz.volcanobay.empiric.api.part.module;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

import java.util.ArrayList;
import java.util.List;

/**
 * The named attachments a part has, as an {@code "attachments"} list of {@link PointSpec}. Each says that the part plugs
 * in as that id, at that point and direction.
 */
public class Attachments extends Module<TypeAttachment> {

    @Data
    public List<PointSpec> attachments = new ArrayList<>();

    public static Attachments of(PointSpec... specs) {
        Attachments attachments = new Attachments();
        attachments.attachments = new ArrayList<>(List.of(specs));
        return attachments;
    }

    public @Nullable PointSpec get(String id) {
        for (PointSpec spec : attachments) {
            if (spec.id.equals(id)) {
                return spec;
            }
        }
        return null;
    }
}
