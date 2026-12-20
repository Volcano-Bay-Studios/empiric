package xyz.volcanobay.empiric.debug;

/**
 * The debug blocks are always registered. Their module types are subscribed here, and each one subscribes the flow
 * systems it needs through {@code uses} once a debug block is placed or loaded, so worlds without one don't run them.
 */
public final class EmpiricDebug {

    public static final String SUBSCRIBER = "empiric_debug";

    private EmpiricDebug() {
    }

    public static void bootstrap() {
        DebugBlocks.subscribe(SUBSCRIBER);
    }
}
