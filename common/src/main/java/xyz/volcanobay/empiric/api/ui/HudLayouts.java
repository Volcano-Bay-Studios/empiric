package xyz.volcanobay.empiric.api.ui;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2i;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.thing.FieldCondition;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.entry.DataEntry;
import xyz.volcanobay.empiric.core.entry.DataEntryType;
import xyz.volcanobay.empiric.core.registry.Register;
import xyz.volcanobay.empiric.core.registry.RegisterCallback;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * HUD files show a layout file (see {@link UiLayouts}) on the screen while the player plays. They are data entries in
 * {@code data/<namespace>/ui/hud}, so data packs can add and change them, and they are synced to clients.
 * <p>
 * A HUD is bound to a module on the thing in the player's main or off hand, the thing the player aims at, or the
 * player. It only shows while that module exists and its {@code when} and {@code holding} conditions pass. Only modules
 * that sync to clients can be shown, and a HUD takes no input.
 * <pre>{@code
 * {
 *   "layout": "mymod:battery_hud",
 *   "target": "main_hand",
 *   "module": "mymod:battery",
 *   "anchor": "bottom_right",
 *   "x": 8,
 *   "y": 24
 * }
 * }</pre>
 * Entries with a bad target, module type or {@code when} are reported when they load and are left out.
 */
public final class HudLayouts {

    public static final Set<String> TARGETS = Set.of("main_hand", "off_hand", "aimed", "player");

    @Register
    public static final DataEntryType<HudEntry> HUD = new DataEntryType<>("empiric:ui/hud", HudEntry.class, HudEntry::new);

    private static volatile List<DataEntry<HudEntry>> valid = List.of();
    private static volatile int generation;

    private HudLayouts() {
    }

    @RegisterCallback
    static void bind() {
        HUD.onReload(HudLayouts::reload);
        UiLayouts.LAYOUTS.onReload(() -> generation++);
    }

    private static void reload() {
        List<DataEntry<HudEntry>> entries = new ArrayList<>();
        for (DataEntry<HudEntry> entry : HUD.entries()) {
            String problem = problem(entry.value());
            if (problem != null) {
                Empiric.LOGGER.error("HUD {} is left out, {}", entry.id(), problem);
                continue;
            }
            entries.add(entry);
        }
        entries.sort(Comparator.comparingInt(entry -> entry.value().order));
        valid = List.copyOf(entries);
        generation++;
    }

    /**
     * The entries that loaded without problems, lowest order first.
     */
    public static List<DataEntry<HudEntry>> entries() {
        return valid;
    }

    /**
     * A number that changes whenever the HUD files or the layout files reload.
     */
    public static int generation() {
        return generation;
    }

    /**
     * @return Why the entry can't be used, or null if it can. The layout is not checked here, because layout files may
     * load after the HUD files.
     */
    public static @Nullable String problem(HudEntry entry) {
        if (entry.layout.isEmpty()) {
            return "it has no layout";
        }
        if (!TARGETS.contains(entry.target)) {
            return "unknown target " + entry.target;
        }
        boolean player = entry.target.equals("player");
        if (entry.module.isEmpty() && !player) {
            return "it has no module";
        }
        if (!entry.module.isEmpty() && EmpiricCore.modules().type(entry.module) == null) {
            return "no module type " + entry.module;
        }
        FieldCondition when = FieldCondition.parse(entry.when);
        String problem = player && when.ref() != null ? null : when.problem();
        if (problem != null) {
            return "when is not usable, " + problem;
        }
        return null;
    }

    /**
     * @param holding an item id or {@code #tag}, or empty to match anything
     * @return Whether the stack matches
     */
    public static boolean holds(String holding, ItemStack stack) {
        if (holding.isEmpty()) {
            return true;
        }
        if (holding.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.tryParse(holding.substring(1));
            return tag != null && stack.is(TagKey.create(BuiltInRegistries.ITEM.key(), tag));
        }
        ResourceLocation id = ResourceLocation.tryParse(holding);
        if (id == null) {
            return false;
        }
        Item item = BuiltInRegistries.ITEM.get(id);
        return stack.is(item);
    }

    /**
     * Whether a HUD with the entry's settings shows.
     */
    public static boolean visible(HudEntry entry, boolean sourcePresent, @Nullable Object whenValue, boolean holdingMatches, boolean screenOpen, boolean hideGui) {
        if (!sourcePresent || !holdingMatches || !FieldCondition.parse(entry.when).passes(whenValue)) {
            return false;
        }
        if (screenOpen && entry.hideInScreens) {
            return false;
        }
        return !(hideGui && entry.hideWithGui);
    }

    /**
     * @return The top left corner, in GUI pixels, of a box of the given size placed at the entry's anchor with its
     * offsets
     */
    public static Vector2i place(HudEntry entry, int screenWidth, int screenHeight, int width, int height) {
        int x;
        if (entry.anchor.x() == 0) {
            x = entry.x;
        } else if (entry.anchor.x() == 1) {
            x = screenWidth - width - entry.x;
        } else {
            x = (screenWidth - width) / 2 + entry.x;
        }
        int y;
        if (entry.anchor.y() == 0) {
            y = entry.y;
        } else if (entry.anchor.y() == 1) {
            y = screenHeight - height - entry.y;
        } else {
            y = (screenHeight - height) / 2 + entry.y;
        }
        return new Vector2i(x, y);
    }
}
