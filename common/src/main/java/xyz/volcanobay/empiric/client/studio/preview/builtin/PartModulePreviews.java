package xyz.volcanobay.empiric.client.studio.preview.builtin;

import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewContributor;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewScene;
import xyz.volcanobay.empiric.api.content.DataSettings;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.module.Controls;
import xyz.volcanobay.empiric.api.part.module.Hitboxes;
import xyz.volcanobay.empiric.api.part.module.Shapes;
import xyz.volcanobay.empiric.api.part.module.SlotKind;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.api.studio.preview.PreviewEdits;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;
import xyz.volcanobay.empiric.api.thing.BodyPoints;
import xyz.volcanobay.empiric.api.thing.Pose;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingPorts;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The Preview contributors of the part's own box and the list-like part type modules.
 */
public final class PartModulePreviews {

    static final int SHAPE_COLOR = 0x80FFFFFF;
    static final int HITBOX_COLOR = 0xFFFF6E6E;
    static final int SLOT_COLOR = 0xFF5FD7FF;
    static final int PORT_COLOR = 0xFFFFB347;
    static final int CONTROL_COLOR = 0xFFB98CFF;
    static final int PART_COLOR = 0x90C8C8C8;
    private static final Set<PreviewScene.Mode> PLACED = EnumSet.of(PreviewScene.Mode.PART, PreviewScene.Mode.BLOCK);

    private PartModulePreviews() {
    }

    public static PreviewContributor partBox() {
        List<String> path = List.of("host", DataSettings.PART, "size");
        return (scene, out) -> {
            if (scene.mode() != PreviewScene.Mode.PART) {
                return;
            }
            PartType type = scene.type();
            out.accept(new PreviewItem(path, "part box", new Matrix4f(), new AABB(0, 0, 0, type.width(), type.height(), type.depth()), PART_COLOR, PreviewEdits.PART, null));
        };
    }

    public static PreviewContributor shapes() {
        return PreviewContributor.list(PartModules.SHAPES, "boxes", Shapes::boxes,
                (scene, box, index, path) -> new PreviewItem(path, "shape " + (index + 1), new Matrix4f(), box, SHAPE_COLOR, PreviewEdits.SHAPE, null), PLACED);
    }

    public static PreviewContributor hitboxes() {
        return PreviewContributor.list(PartModules.HITBOXES, "boxes", Hitboxes::boxes,
                (scene, hitbox, index, path) -> new PreviewItem(path, "hitbox " + (index + 1), new Matrix4f(hitbox.transform()), hitbox.box(), HITBOX_COLOR, PreviewEdits.HITBOX, null), PLACED);
    }

    // On an entity a slot sits on the body, in pixels from the entity's feet, with the entity in the middle of the grid's first block
    public static PreviewContributor slots() {
        return PreviewContributor.list(PartModules.SLOTS, "slots", slots -> slots.slots, (scene, spec, index, path) -> {
            if (scene.mode() == PreviewScene.Mode.ENTITY) {
                return bodyItem(scene, spec, path, "slot ");
            }
            AABB box = spec.kind == SlotKind.SOCKET ? centred(1, 1, 1) : new AABB(0, 0, 0, spec.width, Math.max(0.1, spec.height), spec.depth);
            return new PreviewItem(path, "slot " + spec.id, Thing.slotFrame(spec, Pose.IDENTITY), box, SLOT_COLOR, spec.kind == SlotKind.SOCKET ? PreviewEdits.SOCKET : PreviewEdits.BAY, null);
        }, EnumSet.allOf(PreviewScene.Mode.class));
    }

    public static PreviewContributor ports() {
        return PreviewContributor.list(PartModules.PORTS, "ports", ports -> ports.ports,
                (scene, spec, index, path) -> new PreviewItem(path, "port " + spec.id, ThingPorts.frame(spec), centred(spec.size, spec.size, spec.size), PORT_COLOR, PreviewEdits.PORT, null), PLACED);
    }

    public static PreviewContributor controls() {
        return PreviewContributor.list(PartModules.CONTROLS, "controls", controls -> controls.controls,
                (scene, spec, index, path) -> new PreviewItem(path, "control " + spec.id, Controls.frame(spec), Controls.box(spec), CONTROL_COLOR, PreviewEdits.CONTROL, null), PLACED);
    }

    private static PreviewItem bodyItem(PreviewScene scene, SlotSpec point, List<String> path, String prefix) {
        Matrix4f centre = new Matrix4f().translate(8, 0, 8);
        return new PreviewItem(path, prefix + point.id, centre.mul(BodyPoints.frame(scene.entity(), point, 0)), centred(1, 1, 1), SLOT_COLOR, PreviewEdits.BODY_POINT, null);
    }

    static AABB centred(double width, double height, double depth) {
        return new AABB(-width / 2, -height / 2, -depth / 2, width / 2, height / 2, depth / 2);
    }
}
