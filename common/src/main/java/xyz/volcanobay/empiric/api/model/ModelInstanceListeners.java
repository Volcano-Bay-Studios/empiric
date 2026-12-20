package xyz.volcanobay.empiric.api.model;

/**
 * The listeners that hear queued models. Client only. While none are registered, queuing a model only reads one
 * volatile field and allocates nothing for this.
 */
public final class ModelInstanceListeners {

    private static final ListenerArray<ModelInstanceListener> LISTENERS = new ListenerArray<>(ModelInstanceListener[]::new);

    private ModelInstanceListeners() {
    }

    public static void register(ModelInstanceListener listener) {
        LISTENERS.add(listener);
    }

    public static void unregister(ModelInstanceListener listener) {
        LISTENERS.remove(listener);
    }

    public static ModelInstanceListener[] current() {
        return LISTENERS.current();
    }
}
