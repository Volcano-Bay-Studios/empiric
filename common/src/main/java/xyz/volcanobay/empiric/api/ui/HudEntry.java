package xyz.volcanobay.empiric.api.ui;

import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.ui.layout.Anchor;

/**
 * A HUD file in {@code data/<namespace>/ui/hud}. See {@link HudLayouts}.
 */
public class HudEntry {

    /**
     * The id of the layout file to show, such as {@code mymod:battery_hud}. Required.
     */
    @Data
    public String layout = "";

    /**
     * What the module is taken from. One of {@code main_hand}, {@code off_hand}, {@code aimed} (the thing the player
     * looks at) or {@code player}.
     */
    @Data
    public String target = "main_hand";

    /**
     * The id of the module type on the target that the layout's bindings read. Required, unless the target is
     * {@code player} and the layout has no bindings.
     */
    @Data
    public String module = "";

    /**
     * An optional field such as {@code mymod:battery.charging} on the target that must be true for the HUD to show. Start
     * it with {@code !} to show the HUD only while the field is false.
     */
    @Data
    public String when = "";

    /**
     * An optional item id or {@code #tag} that the player must hold in the main hand for the HUD to show.
     */
    @Data
    public String holding = "";

    /**
     * Where the HUD is placed on the screen. One of {@code top_left}, {@code top}, {@code top_right}, {@code left},
     * {@code center}, {@code right}, {@code bottom_left}, {@code bottom} or {@code bottom_right}.
     */
    @Data
    public Anchor anchor = Anchor.BOTTOM_RIGHT;

    /**
     * The distance from the anchor in GUI pixels. It moves the HUD towards the middle of the screen.
     */
    @Data
    public int x = 0;

    /**
     * The distance from the anchor in GUI pixels. It moves the HUD towards the middle of the screen.
     */
    @Data
    public int y = 0;

    /**
     * HUDs with a lower order are drawn first, so higher ones are on top.
     */
    @Data
    public int order = 0;

    /**
     * Whether the HUD is hidden while a screen is open.
     */
    @Data(id = "hide_in_screens")
    public boolean hideInScreens = true;

    /**
     * Whether the HUD is hidden when the player hides the GUI with F1.
     */
    @Data(id = "hide_with_gui")
    public boolean hideWithGui = true;
}
