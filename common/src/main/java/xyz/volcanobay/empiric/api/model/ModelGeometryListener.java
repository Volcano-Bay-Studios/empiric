package xyz.volcanobay.empiric.api.model;

/**
 * Hears the geometry of models as they are built. Register it with {@link ModelGeometryListeners#register}.
 * <p>
 * Everything is called on the render thread, after the block atlas is stitched.
 */
public interface ModelGeometryListener {

    /**
     * Called each time a model is built, which is the first time it is drawn and again after each resource reload.
     * A listener registered late is also given the models that are already built.
     */
    void loaded(ModelGeometry geometry);

    /**
     * Called when resources reload and every built model is dropped, before any is built again. Drop what was kept.
     * Models build lazily, so each one calls {@link #loaded} again when it is next drawn.
     */
    default void reloading() {
    }
}
