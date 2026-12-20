package xyz.volcanobay.empiric.api.part.module;

import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.part.Frames;
import xyz.volcanobay.empiric.api.part.HitLayer;
import xyz.volcanobay.empiric.api.part.OrientedBox;
import xyz.volcanobay.empiric.api.part.Piece;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

import java.util.ArrayList;
import java.util.List;

/**
 * The controls of a part, worked by the pointer through {@code ThingControls}. On a part in the grid they are also a
 * hit layer, so aiming at one doesn't use the part's body.
 */
public class Controls extends Module<TypeAttachment> implements HitLayer {

    @Data
    public List<ControlSpec> controls = new ArrayList<>();

    public static Controls of(ControlSpec... specs) {
        Controls controls = new Controls();
        controls.controls = new ArrayList<>(List.of(specs));
        return controls;
    }

    public @Nullable ControlSpec get(String id) {
        for (ControlSpec spec : controls) {
            if (spec.id.equals(id)) {
                return spec;
            }
        }
        return null;
    }

    /**
     * @return A new matrix from the control's frame to the pixels of the thing it is on
     */
    public static Matrix4f frame(ControlSpec spec) {
        return Frames.rotate(new Matrix4f().translate(spec.x, spec.y, spec.z), spec.yaw, spec.pitch, spec.roll);
    }

    /**
     * @return The control's box in its own frame, centred on it
     */
    public static AABB box(ControlSpec spec) {
        return new AABB(-spec.width / 2, -spec.height / 2, -spec.depth / 2, spec.width / 2, spec.height / 2, spec.depth / 2);
    }

    @Override
    public List<AABB> boxes(Piece piece) {
        List<AABB> boxes = new ArrayList<>(controls.size());
        for (OrientedBox box : hitBoxes(piece)) {
            boxes.add(box.bounds());
        }
        return boxes;
    }

    @Override
    public List<OrientedBox> hitBoxes(Piece piece) {
        List<OrientedBox> boxes = new ArrayList<>(controls.size());
        for (ControlSpec spec : controls) {
            boxes.add(new OrientedBox(box(spec), new Matrix4f(piece.toBlockMatrix()).mul(frame(spec))));
        }
        return boxes;
    }

    @Override
    public double bias() {
        return 0.05;
    }

    @Override
    public boolean takesItems() {
        return false;
    }
}
