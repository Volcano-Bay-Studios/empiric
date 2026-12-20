package xyz.volcanobay.empiric.api.model;

/**
 * Hears every model that is queued or drawn. Register it with {@link ModelInstanceListeners#register}.
 */
public interface ModelInstanceListener {

    /**
     * Called on the render thread as the model is queued or drawn, before anything is drawn. Don't queue or draw models
     * from here.
     */
    void queued(ModelInstance instance);
}
