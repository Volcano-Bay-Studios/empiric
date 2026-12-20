package xyz.volcanobay.empiric.api.part.module;

import net.minecraft.world.phys.AABB;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

import java.util.ArrayList;
import java.util.List;

/**
 * The boxes a part is really made of, for one that isn't a plain box, such as an open frame.
 */
public class Shapes extends Module<TypeAttachment> {

    /**
     * In the part's own pixels, before rotation.
     */
    @Data
    public List<AABB> boxes = new ArrayList<>();

    public Shapes() {
    }

    public Shapes(List<AABB> boxes) {
        this.boxes = new ArrayList<>(boxes);
    }

    public List<AABB> boxes() {
        return boxes;
    }
}
