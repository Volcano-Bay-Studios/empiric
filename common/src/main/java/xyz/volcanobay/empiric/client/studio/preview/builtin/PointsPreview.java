package xyz.volcanobay.empiric.client.studio.preview.builtin;

import net.minecraft.world.phys.AABB;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewContributor;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewScene;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewTools;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.module.PointKind;
import xyz.volcanobay.empiric.api.part.module.PointSpec;
import xyz.volcanobay.empiric.api.studio.preview.PreviewEdits;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;
import xyz.volcanobay.empiric.api.studio.preview.PreviewValues;
import xyz.volcanobay.empiric.api.thing.PartPoints;
import xyz.volcanobay.empiric.client.studio.StudioDocument;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.ui.widget.DataTreeEditor;

import java.util.EnumSet;
import java.util.List;
import java.util.function.Consumer;

/**
 * Outlines the points type module's points, with buttons to add and remove them.
 */
public final class PointsPreview implements PreviewContributor {

    private static final int POINT_COLOR = 0xFFFFD866;

    private final PreviewContributor list = PreviewContributor.list(PartModules.POINTS, "points", points -> points.points,
            (scene, spec, index, path) -> item(scene, spec, path),
            EnumSet.of(PreviewScene.Mode.PART, PreviewScene.Mode.BLOCK));

    private static PreviewItem item(PreviewScene scene, PointSpec spec, List<String> path) {
        if (spec.kind == PointKind.POINT) {
            return new PreviewItem(path, "point " + spec.id, PartPoints.frame(scene.type(), spec), PartModulePreviews.centred(1.5, 1.5, 1.5), POINT_COLOR, PreviewEdits.POINT, null);
        }
        AABB shape = PartPoints.shape(spec).inflate(spec.kind == PointKind.PLANE ? 0.05 : 0);
        return new PreviewItem(path, spec.kind.name().toLowerCase() + " " + spec.id, PartPoints.frame(scene.type(), spec), shape, POINT_COLOR, PreviewEdits.SHAPED_POINT, null);
    }

    @Override
    public void collect(PreviewScene scene, Consumer<PreviewItem> out) {
        list.collect(scene, out);
    }

    @Override
    public void tools(PreviewScene scene, PreviewTools tools) {
        tools.button("Add point", "Adds a named point on the part, such as where a light shines from", () -> addPoint(scene));
        tools.button("Remove point", "Removes the selected point", () -> removePoint(scene));
    }

    private static List<String> listPath() {
        return List.of("modules", PartModules.POINTS.id(), "points");
    }

    private void addPoint(PreviewScene scene) {
        StudioDocument document = scene.document();
        PartType type = scene.type();
        if (document == null || !document.writable() || type == null || scene.entity() != null) {
            return;
        }
        List<String> list = listPath();
        DataNode current = document.effective(list);
        DataNode next = current == null || !current.isArray() ? DataNode.array() : current.copy();
        int number = next.elements().size() + 1;
        while (PartPoints.point(type, "point" + number) != null) {
            number++;
        }
        DataNode point = DataNode.object();
        point.put("id", DataNode.of("point" + number));
        point.put("x", PreviewValues.clean(type.width() / 2f));
        point.put("y", PreviewValues.clean(type.height() / 2f));
        point.put("z", PreviewValues.clean(type.depth() / 2f));
        next.add(point);
        document.set(list, next);
        scene.select(List.of("modules", PartModules.POINTS.id(), "points", Integer.toString(next.elements().size() - 1)));
    }

    private void removePoint(PreviewScene scene) {
        StudioDocument document = scene.document();
        PreviewItem item = scene.selectedItem();
        if (document == null || !document.writable() || item == null || item.edit() != PreviewEdits.POINT) {
            return;
        }
        List<String> list = item.path().subList(0, item.path().size() - 1);
        DataNode current = document.effective(list);
        if (current == null || !current.isArray()) {
            return;
        }
        int index = Integer.parseInt(item.path().get(item.path().size() - 1));
        document.set(List.copyOf(list), DataNode.withoutElement(current, index));
        scene.select(null);
    }
}
