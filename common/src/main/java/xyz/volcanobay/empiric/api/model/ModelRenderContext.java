package xyz.volcanobay.empiric.api.model;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Says who is drawing the models queued next, so {@link ModelInstance#owner()} can tell a listener. Wrap a draw in
 * {@link #push} and {@link #pop}, in a try and finally. Render thread only.
 */
public final class ModelRenderContext {

    private static final List<Object> OWNERS = new ArrayList<>();
    private static int scenes;

    private ModelRenderContext() {
    }

    public static void push(Object owner) {
        OWNERS.add(owner);
    }

    public static void pop() {
        if (!OWNERS.isEmpty()) {
            OWNERS.remove(OWNERS.size() - 1);
        }
    }

    @Nullable
    public static Object current() {
        return OWNERS.isEmpty() ? null : OWNERS.get(OWNERS.size() - 1);
    }

    /**
     * Marks the start of a scene that isn't the level, such as a preview in a screen. Models queued until
     * {@link #endScene()} are not {@link ModelInstance#world()}.
     */
    public static void beginScene() {
        scenes++;
    }

    public static void endScene() {
        if (scenes > 0) {
            scenes--;
        }
    }

    public static boolean inScene() {
        return scenes > 0;
    }
}
