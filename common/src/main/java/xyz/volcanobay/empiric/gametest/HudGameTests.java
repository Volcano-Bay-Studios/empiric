package xyz.volcanobay.empiric.gametest;

import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Vector2i;
import xyz.volcanobay.empiric.api.thing.FieldCondition;
import xyz.volcanobay.empiric.api.ui.HudEntry;
import xyz.volcanobay.empiric.api.ui.HudLayouts;
import xyz.volcanobay.empiric.core.ui.layout.Anchor;
import xyz.volcanobay.empiric.data.JsonNodes;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Tests what is common to HUD files. The renderer needs a client, so only parsing, checks and placement are tested.
 */
final class HudGameTests {

    private HudGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("hud_parse_defaults", HudGameTests::defaults),
                test.apply("hud_problems", HudGameTests::problems),
                test.apply("hud_when", HudGameTests::when),
                test.apply("hud_visible_place", HudGameTests::visiblePlace));
    }

    private static HudEntry parse(String json) {
        return HudLayouts.HUD.parse("empiric:test_hud", JsonNodes.toNode(JsonParser.parseString(json)), new ArrayList<>()).value();
    }

    private static void defaults(GameTestHelper helper) {
        HudEntry entry = parse("{\"layout\": \"empiric:demo\", \"module\": \"empiric:test_console\"}");
        helper.assertTrue(entry.target.equals("main_hand"), "the target defaulted to " + entry.target);
        helper.assertTrue(entry.anchor == Anchor.BOTTOM_RIGHT, "the anchor defaulted to " + entry.anchor);
        helper.assertTrue(entry.hideInScreens && entry.hideWithGui, "the hide settings didn't default to true");
        helper.assertTrue(entry.x == 0 && entry.y == 0 && entry.order == 0, "the offsets didn't default to 0");
        helper.assertTrue(HudLayouts.problem(entry) == null, "a good entry had the problem " + HudLayouts.problem(entry));
        HudEntry hidden = parse("{\"layout\": \"empiric:demo\", \"module\": \"empiric:test_console\", \"hide_in_screens\": false, \"hide_with_gui\": false, \"x\": 8, \"y\": 24, \"order\": 3}");
        helper.assertTrue(!hidden.hideInScreens && !hidden.hideWithGui && hidden.x == 8 && hidden.y == 24 && hidden.order == 3, "the keys of an entry weren't read");
        helper.succeed();
    }

    private static void problems(GameTestHelper helper) {
        HudEntry badTarget = parse("{\"layout\": \"empiric:demo\", \"module\": \"empiric:test_console\", \"target\": \"feet\"}");
        helper.assertTrue(HudLayouts.problem(badTarget) != null, "a bad target wasn't reported");
        HudEntry badModule = parse("{\"layout\": \"empiric:demo\", \"module\": \"empiric:no_such_module\"}");
        helper.assertTrue(HudLayouts.problem(badModule) != null, "an unknown module type wasn't reported");
        HudEntry noModule = parse("{\"layout\": \"empiric:demo\"}");
        helper.assertTrue(HudLayouts.problem(noModule) != null, "a hand HUD with no module wasn't reported");
        HudEntry player = parse("{\"layout\": \"empiric:demo\", \"target\": \"player\"}");
        helper.assertTrue(HudLayouts.problem(player) == null, "a player HUD with no module had the problem " + HudLayouts.problem(player));
        HudEntry noLayout = parse("{\"module\": \"empiric:test_console\"}");
        helper.assertTrue(HudLayouts.problem(noLayout) != null, "an entry with no layout wasn't reported");
        helper.succeed();
    }

    private static void when(GameTestHelper helper) {
        helper.assertTrue(FieldCondition.parse("!empiric:test_console.power").ref().module().equals("empiric:test_console"), "the ! wasn't skipped");
        helper.assertTrue(FieldCondition.parse("nothing").ref() == null, "text with no field was a reference");
        helper.assertTrue(FieldCondition.parse("").passes(null), "an empty when didn't pass");
        helper.assertTrue(FieldCondition.parse("a:b.c").passes(true), "true didn't pass");
        helper.assertTrue(!FieldCondition.parse("a:b.c").passes(false), "false passed");
        helper.assertTrue(!FieldCondition.parse("a:b.c").passes(null), "an unreadable field passed");
        helper.assertTrue(FieldCondition.parse("!a:b.c").passes(false), "false didn't pass a negated when");
        helper.assertTrue(!FieldCondition.parse("!a:b.c").passes(true), "true passed a negated when");
        helper.assertTrue(FieldCondition.parse("a:b.c").passes(2.0), "a number that isn't 0 didn't pass");
        HudEntry negated = parse("{\"layout\": \"empiric:demo\", \"target\": \"player\", \"when\": \"!empiric:test_console.power\"}");
        helper.assertTrue(HudLayouts.problem(negated) == null, "a negated when had the problem " + HudLayouts.problem(negated));
        HudEntry broken = parse("{\"layout\": \"empiric:demo\", \"target\": \"player\", \"when\": \"power\"}");
        helper.assertTrue(HudLayouts.problem(broken) != null, "a when with no module wasn't reported");
        helper.succeed();
    }

    private static void visiblePlace(GameTestHelper helper) {
        HudEntry entry = new HudEntry();
        helper.assertTrue(HudLayouts.visible(entry, true, null, true, false, false), "a plain HUD didn't show");
        helper.assertTrue(!HudLayouts.visible(entry, false, null, true, false, false), "a HUD showed without its module");
        helper.assertTrue(!HudLayouts.visible(entry, true, null, false, false, false), "a HUD showed when the holding didn't match");
        helper.assertTrue(!HudLayouts.visible(entry, true, null, true, true, false), "a HUD showed in a screen");
        helper.assertTrue(!HudLayouts.visible(entry, true, null, true, false, true), "a HUD showed with the GUI hidden");
        entry.hideInScreens = false;
        entry.hideWithGui = false;
        helper.assertTrue(HudLayouts.visible(entry, true, null, true, true, true), "a HUD that shows everywhere was hidden");
        entry.when = "!a:b.c";
        helper.assertTrue(!HudLayouts.visible(entry, true, true, true, false, false), "a negated when showed for true");
        helper.assertTrue(HudLayouts.visible(entry, true, false, true, false, false), "a negated when hid for false");
        helper.assertTrue(HudLayouts.holds("", new ItemStack(Items.STONE)), "an empty holding didn't match");
        helper.assertTrue(HudLayouts.holds("minecraft:stone", new ItemStack(Items.STONE)), "the held item didn't match its id");
        helper.assertTrue(!HudLayouts.holds("minecraft:dirt", new ItemStack(Items.STONE)), "another item matched");

        HudEntry placed = new HudEntry();
        placed.x = 8;
        placed.y = 24;
        Vector2i bottomRight = HudLayouts.place(placed, 400, 200, 50, 20);
        helper.assertTrue(bottomRight.x == 342 && bottomRight.y == 156, "bottom right was placed at " + bottomRight);
        placed.anchor = Anchor.TOP_LEFT;
        Vector2i topLeft = HudLayouts.place(placed, 400, 200, 50, 20);
        helper.assertTrue(topLeft.x == 8 && topLeft.y == 24, "top left was placed at " + topLeft);
        placed.anchor = Anchor.CENTER;
        Vector2i center = HudLayouts.place(placed, 400, 200, 50, 20);
        helper.assertTrue(center.x == 183 && center.y == 114, "center was placed at " + center);
        placed.anchor = Anchor.TOP;
        Vector2i top = HudLayouts.place(placed, 400, 200, 50, 20);
        helper.assertTrue(top.x == 183 && top.y == 24, "top was placed at " + top);
        placed.anchor = Anchor.RIGHT;
        Vector2i right = HudLayouts.place(placed, 400, 200, 50, 20);
        helper.assertTrue(right.x == 342 && right.y == 114, "right was placed at " + right);
        helper.succeed();
    }
}
