package xyz.volcanobay.empiric.api.model;

import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.client.model.ModelRenderer;

/**
 * The listeners that hear the geometry of models. Client only, and it costs a model nothing while none are registered.
 */
public final class ModelGeometryListeners {

    private static final ListenerArray<ModelGeometryListener> LISTENERS = new ListenerArray<>(ModelGeometryListener[]::new);

    private ModelGeometryListeners() {
    }

    /**
     * Adds the listener, then gives it every model that is already built, parsing them again. Call it on the render
     * thread once resources have loaded, or from mod initialization when no model is built yet.
     */
    public static void register(ModelGeometryListener listener) {
        LISTENERS.add(listener);
        ModelRenderer.replayGeometry(listener);
    }

    public static void unregister(ModelGeometryListener listener) {
        LISTENERS.remove(listener);
    }

    public static boolean active() {
        return LISTENERS.current().length != 0;
    }

    public static void fireLoaded(ModelGeometry geometry) {
        for (ModelGeometryListener listener : LISTENERS.current()) {
            fireLoaded(listener, geometry);
        }
    }

    public static void fireLoaded(ModelGeometryListener listener, ModelGeometry geometry) {
        try {
            listener.loaded(geometry);
        } catch (RuntimeException e) {
            Empiric.LOGGER.error("A model geometry listener failed for {}", geometry.id(), e);
        }
    }

    public static void fireReloading() {
        for (ModelGeometryListener listener : LISTENERS.current()) {
            try {
                listener.reloading();
            } catch (RuntimeException e) {
                Empiric.LOGGER.error("A model geometry listener failed on reload", e);
            }
        }
    }
}
