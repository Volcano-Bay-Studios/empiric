package xyz.volcanobay.empiric.api.part.module;

import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.part.Hitbox;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

import java.util.ArrayList;
import java.util.List;

/**
 * What a part's body is aimed at and outlined by, instead of its shapes. In data it is a {@code "boxes"} list of
 * {@link HitboxSpec}.
 */
public class Hitboxes extends Module<TypeAttachment> {

    @Data(id = "boxes")
    public List<HitboxSpec> specs = new ArrayList<>();

    private List<Hitbox> built;

    public Hitboxes() {
    }

    public Hitboxes(List<Hitbox> boxes) {
        for (Hitbox hitbox : boxes) {
            this.specs.add(HitboxSpec.of(hitbox));
        }
        this.built = List.copyOf(boxes);
    }

    public static Hitboxes of(Hitbox... boxes) {
        return new Hitboxes(List.of(boxes));
    }

    /**
     * @return The boxes, each from its own pixels to the part's own unrotated pixels
     */
    public List<Hitbox> boxes() {
        List<Hitbox> result = built;
        if (result == null) {
            List<Hitbox> made = new ArrayList<>(specs.size());
            for (HitboxSpec spec : specs) {
                made.add(spec.build());
            }
            result = List.copyOf(made);
            built = result;
        }
        return result;
    }
}
