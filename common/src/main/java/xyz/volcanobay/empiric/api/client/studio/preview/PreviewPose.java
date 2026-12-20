package xyz.volcanobay.empiric.api.client.studio.preview;

import xyz.volcanobay.empiric.api.model.ModelLook;
import xyz.volcanobay.empiric.api.model.ModelPose;

/**
 * How the Preview shows the model right now, as given by {@link PreviewContributor#pose}.
 */
public interface PreviewPose {

    /**
     * Where the model's pieces and groups are, which also places their outlines.
     */
    ModelPose pose();

    /**
     * How the model is drawn, such as which pieces are hidden or swapped.
     */
    ModelLook look();

    static PreviewPose of(ModelPose pose, ModelLook look) {
        return new PreviewPose() {
            @Override
            public ModelPose pose() {
                return pose;
            }

            @Override
            public ModelLook look() {
                return look;
            }
        };
    }
}
