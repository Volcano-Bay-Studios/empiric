package xyz.volcanobay.empiric.client.studio.preview.builtin;

import xyz.volcanobay.empiric.api.client.studio.preview.PreviewContributor;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewScene;
import xyz.volcanobay.empiric.api.studio.preview.GizmoScan;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;

import java.util.function.Consumer;

/**
 * Shows the {@code Gizmo} values in the modules of the prototype.
 */
public final class GizmoPreview implements PreviewContributor {

    @Override
    public void collect(PreviewScene scene, Consumer<PreviewItem> out) {
        GizmoScan.scan(scene.effective(), out);
    }
}
