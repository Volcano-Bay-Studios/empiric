package xyz.volcanobay.empiric.api.thing;

/**
 * Turns parts of Empiric's own client handling of things off, for a mod with its own highlight or input. All of them are on
 * by default. Things on bodies are still drawn either way.
 */
public final class ThingClientOptions {

    private static volatile boolean outline = true;
    private static volatile boolean use = true;
    private static volatile boolean controls = true;
    private static volatile boolean actions = true;

    private ThingClientOptions() {
    }

    /**
     * Whether Empiric outlines the thing or empty body point the player aims at on an entity.
     */
    public static boolean outline() {
        return outline;
    }

    public static void setOutline(boolean on) {
        outline = on;
    }

    /**
     * Whether a right click at a thing or body point on an entity sends Empiric's use to the server. When off, vanilla
     * gets the click, and a mod can still call {@link ThingUse} itself.
     */
    public static boolean use() {
        return use;
    }

    public static void setUse(boolean on) {
        use = on;
    }

    /**
     * Whether Empiric's crosshair input works the controls of things. When on, holding use presses a control and drags
     * it, and scrolling nudges it. When off, a mod drives them through {@link ThingControls#request}.
     */
    public static boolean controls() {
        return controls;
    }

    public static void setControls(boolean on) {
        controls = on;
    }

    /**
     * Whether Empiric sends the use and attack clicks to the actions bound to them, see
     * {@link xyz.volcanobay.empiric.api.action.Actions}. When off, vanilla gets the clicks, and a mod can still call
     * {@code Actions.trigger} itself.
     */
    public static boolean actions() {
        return actions;
    }

    public static void setActions(boolean on) {
        actions = on;
    }
}
