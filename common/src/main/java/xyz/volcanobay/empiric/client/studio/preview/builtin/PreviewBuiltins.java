package xyz.volcanobay.empiric.client.studio.preview.builtin;

import xyz.volcanobay.empiric.api.client.studio.Studio;

/**
 * Registers Empiric's own Preview contributors.
 */
public final class PreviewBuiltins {

    private static boolean registered;

    private PreviewBuiltins() {
    }

    /**
     * Registers the contributors once, in the order their items are listed and picked. Later calls do nothing.
     */
    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        // Body points only show for entities and slots come after them there, so they go before slots
        Studio.preview(PartModulePreviews.partBox());
        Studio.preview(PartModulePreviews.shapes());
        Studio.preview(PartModulePreviews.hitboxes());
        Studio.preview(PartModulePreviews.slots());
        Studio.preview(PartModulePreviews.ports());
        Studio.preview(PartModulePreviews.controls());
        Studio.preview(new GizmoPreview());
        Studio.preview(new PointsPreview());
        Studio.preview(new AttachmentsPreview());
        Studio.preview(new SocketSamplesPreview());
        Studio.preview(new HoldPreview());
        ModelStatesPreview states = new ModelStatesPreview();
        Studio.preview(states);
        Studio.preview(new ModelPiecesPreview(states));
    }
}
