package xyz.volcanobay.empiric.gametest;

import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.content.DataSettings;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.studio.preview.PreviewEdit;
import xyz.volcanobay.empiric.api.studio.preview.PreviewEdits;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;
import xyz.volcanobay.empiric.api.studio.preview.PreviewValues;
import xyz.volcanobay.empiric.content.DataParts;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.data.JsonNodes;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * The Studio Preview's edits, checked against what the gizmo wrote before they became data driven.
 */
final class PreviewEditGameTests {

    private PreviewEditGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("preview_edit_flags", PreviewEditGameTests::flags),
                test.apply("preview_edit_move", PreviewEditGameTests::move),
                test.apply("preview_edit_rotate", PreviewEditGameTests::rotate),
                test.apply("preview_edit_resize", PreviewEditGameTests::resize),
                test.apply("preview_edit_pivot_and_centre", PreviewEditGameTests::pivotAndCentre),
                test.apply("preview_edit_seed", PreviewEditGameTests::seed));
    }

    private static void flags(GameTestHelper helper) {
        helper.assertTrue(!PreviewEdits.PART.supports(PreviewEdit.Tool.MOVE) && PreviewEdits.PART.supports(PreviewEdit.Tool.RESIZE), "the part box should only resize");
        helper.assertTrue(PreviewEdits.PART.fallback() && !PreviewEdits.SHAPE.fallback(), "only the part box should be a fallback");
        helper.assertTrue(!PreviewEdits.SHAPE.supports(PreviewEdit.Tool.ROTATE) && !PreviewEdits.SHAPE.supports(PreviewEdit.Tool.PIVOT), "shapes can't rotate or pivot");
        helper.assertTrue(PreviewEdits.HITBOX.supports(PreviewEdit.Tool.PIVOT) && PreviewEdits.PIECE.supports(PreviewEdit.Tool.PIVOT), "hitboxes and pieces pivot");
        helper.assertTrue(!PreviewEdits.GROUP.supports(PreviewEdit.Tool.RESIZE) && PreviewEdits.GROUP.supports(PreviewEdit.Tool.ROTATE), "groups rotate but don't resize");
        helper.assertTrue(!PreviewEdits.BAY.supports(PreviewEdit.Tool.ROTATE), "bays don't rotate");
        helper.assertTrue(!PreviewEdits.SOCKET.supports(PreviewEdit.Tool.RESIZE) && PreviewEdits.PORT.supports(PreviewEdit.Tool.RESIZE), "sockets don't resize, ports do");
        boolean aims = PreviewEdits.SOCKET.aims() && PreviewEdits.PORT.aims() && PreviewEdits.BODY_POINT.aims() && PreviewEdits.HELD.aims() && PreviewEdits.POINT.aims();
        boolean noAims = !PreviewEdits.SHAPE.aims() && !PreviewEdits.HITBOX.aims() && !PreviewEdits.BAY.aims() && !PreviewEdits.CONTROL.aims() && !PreviewEdits.PIECE.aims()
                && !PreviewEdits.GROUP.aims() && !PreviewEdits.PART.aims();
        helper.assertTrue(aims && noAims, "the edits that aim changed");
        helper.assertTrue(PreviewValues.clean(1.004f).equals(DataNode.of(1L)) && PreviewValues.clean(2.5f).equals(DataNode.of(2.5)), "clean rounds to two decimals");
        helper.succeed();
    }

    private static void move(GameTestHelper helper) {
        PreviewItem box = item(PreviewEdits.SHAPE, new AABB(1, 2, 3, 5, 6, 7));
        expect(helper, "shape move", apply(box, "[1, 2, 3, 5, 6, 7]", PreviewEdit.Tool.MOVE, 0, 2), "[3, 2, 3, 7, 6, 7]");
        expect(helper, "hitbox move", apply(item(PreviewEdits.HITBOX), "{\"from\": [0, 0, 0], \"to\": [4, 4, 4]}", PreviewEdit.Tool.MOVE, 1, 1.5f),
                "{\"from\": [0, 0, 0], \"to\": [4, 4, 4], \"offset\": [0, 1.5]}");
        expect(helper, "point move", apply(item(PreviewEdits.POINT), "{\"id\": \"a\", \"x\": 1}", PreviewEdit.Tool.MOVE, 0, 0.5f), "{\"id\": \"a\", \"x\": 1.5}");
        expect(helper, "socket move of a missing key", apply(item(PreviewEdits.SOCKET), "{\"x\": 1}", PreviewEdit.Tool.MOVE, 1, 3), "{\"x\": 1, \"y\": 3}");
        expect(helper, "held move", apply(item(PreviewEdits.HELD), "{\"id\": \"held\", \"z\": 2}", PreviewEdit.Tool.MOVE, 2, -1), "{\"id\": \"held\", \"z\": 1}");
        expect(helper, "group move", apply(item(PreviewEdits.GROUP), "{}", PreviewEdit.Tool.MOVE, 2, 2), "{\"offset\": [0, 0, 2]}");
        helper.succeed();
    }

    private static void rotate(GameTestHelper helper) {
        expect(helper, "hitbox pitch", apply(item(PreviewEdits.HITBOX), "{}", PreviewEdit.Tool.ROTATE, 1, 30), "{\"pitch\": -30}");
        expect(helper, "pitch wraps", apply(item(PreviewEdits.HITBOX), "{\"pitch\": 170}", PreviewEdit.Tool.ROTATE, 1, -30), "{\"pitch\": -160}");
        expect(helper, "point yaw", apply(item(PreviewEdits.POINT), "{\"yaw\": 10}", PreviewEdit.Tool.ROTATE, 0, 15), "{\"yaw\": 25}");
        expect(helper, "point roll", apply(item(PreviewEdits.POINT), "{}", PreviewEdit.Tool.ROTATE, 2, 45), "{\"roll\": 45}");
        expect(helper, "group yaw", apply(item(PreviewEdits.GROUP), "{}", PreviewEdit.Tool.ROTATE, 0, 15), "{\"yaw\": 15}");
        expect(helper, "group roll", apply(item(PreviewEdits.GROUP), "{\"yaw\": 5}", PreviewEdit.Tool.ROTATE, 2, 10), "{\"yaw\": 5, \"roll\": 10}");
        helper.succeed();
    }

    private static void resize(GameTestHelper helper) {
        PreviewItem shape = item(PreviewEdits.SHAPE, new AABB(1, 2, 3, 5, 6, 7));
        expect(helper, "shape max face", apply(shape, "[1, 2, 3, 5, 6, 7]", PreviewEdit.Tool.RESIZE, 1, 2), "[1, 2, 3, 7, 6, 7]");
        expect(helper, "shape min face", apply(shape, "[1, 2, 3, 5, 6, 7]", PreviewEdit.Tool.RESIZE, 0, 2), "[-1, 2, 3, 5, 6, 7]");
        expect(helper, "shape face stops at the other side", apply(shape, "[1, 2, 3, 5, 6, 7]", PreviewEdit.Tool.RESIZE, 1, -10), "[1, 2, 3, 1, 6, 7]");
        PreviewItem part = item(PreviewEdits.PART, new AABB(0, 0, 0, 4, 8, 16));
        expect(helper, "part size rounds", apply(part, "[4, 8, 16]", PreviewEdit.Tool.RESIZE, 3, 2.4f), "[4, 10, 16]");
        expect(helper, "part size stops at 16", apply(part, "[4, 8, 16]", PreviewEdit.Tool.RESIZE, 4, 3), "[4, 8, 16]");
        expect(helper, "part size stops at 1", apply(part, "[4, 8, 16]", PreviewEdit.Tool.RESIZE, 0, -10), "[1, 8, 16]");
        PreviewItem hitbox = item(PreviewEdits.HITBOX, new AABB(0, 0, 0, 4, 4, 4));
        expect(helper, "hitbox to", apply(hitbox, "{\"from\": [0, 0, 0], \"to\": [4, 4, 4]}", PreviewEdit.Tool.RESIZE, 5, 2), "{\"from\": [0, 0, 0], \"to\": [4, 4, 6]}");
        expect(helper, "hitbox from", apply(hitbox, "{\"from\": [0, 0, 0], \"to\": [4, 4, 4]}", PreviewEdit.Tool.RESIZE, 4, 1), "{\"from\": [0, 0, -1], \"to\": [4, 4, 4]}");
        String bay = "{\"x\": 2, \"y\": 0, \"z\": 2, \"width\": 4, \"height\": 2, \"depth\": 4}";
        expect(helper, "bay min face", apply(item(PreviewEdits.BAY), bay, PreviewEdit.Tool.RESIZE, 0, 1), "{\"x\": 1, \"y\": 0, \"z\": 2, \"width\": 5, \"height\": 2, \"depth\": 4}");
        expect(helper, "bay max face", apply(item(PreviewEdits.BAY), bay, PreviewEdit.Tool.RESIZE, 1, 1), "{\"x\": 2, \"y\": 0, \"z\": 2, \"width\": 5, \"height\": 2, \"depth\": 4}");
        expect(helper, "bay stops at 0", apply(item(PreviewEdits.BAY), bay, PreviewEdit.Tool.RESIZE, 2, -5), "{\"x\": 2, \"y\": 2, \"z\": 2, \"width\": 4, \"height\": 0, \"depth\": 4}");
        expect(helper, "control grows both sides", apply(item(PreviewEdits.CONTROL), "{\"width\": 4}", PreviewEdit.Tool.RESIZE, 1, 1), "{\"width\": 6}");
        expect(helper, "control stops at 0", apply(item(PreviewEdits.CONTROL), "{\"width\": 4}", PreviewEdit.Tool.RESIZE, 0, -3), "{\"width\": 0}");
        expect(helper, "port size", apply(item(PreviewEdits.PORT), "{\"size\": 2}", PreviewEdit.Tool.RESIZE, 3, 0.5f), "{\"size\": 3}");
        expect(helper, "port stops at a half", apply(item(PreviewEdits.PORT), "{\"size\": 2}", PreviewEdit.Tool.RESIZE, 3, -2), "{\"size\": 0.5}");
        PreviewItem piece = item(PreviewEdits.PIECE, new AABB(0, 0, 0, 8, 4, 16));
        expect(helper, "piece scale from nothing", apply(piece, "{}", PreviewEdit.Tool.RESIZE, 1, 2), "{\"scale\": [1.25, 1, 1]}");
        expect(helper, "piece scale", apply(piece, "{\"scale\": [2, 2, 2]}", PreviewEdit.Tool.RESIZE, 3, 2), "{\"scale\": [2, 2.5, 2]}");
        helper.succeed();
    }

    private static void pivotAndCentre(GameTestHelper helper) {
        PreviewItem hitbox = item(PreviewEdits.HITBOX, new AABB(0, 0, 0, 4, 4, 4));
        expect(helper, "hitbox pivot from the middle", apply(hitbox, "{}", PreviewEdit.Tool.PIVOT, 0, 1), "{\"pivot\": [3, 2, 2]}");
        expect(helper, "hitbox pivot", apply(hitbox, "{\"pivot\": [1, 1, 1]}", PreviewEdit.Tool.PIVOT, 1, 1), "{\"pivot\": [1, 2, 1]}");
        expect(helper, "piece pivot", apply(item(PreviewEdits.PIECE), "{}", PreviewEdit.Tool.PIVOT, 2, 1), "{\"pivot\": [0, 0, 1]}");
        Matrix4f moved = new Matrix4f().translate(10, 0, 0);
        PreviewItem framed = new PreviewItem(List.of("a"), "a", moved, new AABB(0, 0, 0, 4, 4, 4), 0, PreviewEdits.HITBOX, null);
        expectVector(helper, "hitbox centre on its pivot", PreviewEdits.HITBOX.centre(framed, node("{\"pivot\": [1, 1, 1]}")), new Vector3f(11, 1, 1));
        expectVector(helper, "hitbox centre without a pivot", PreviewEdits.HITBOX.centre(framed, null), new Vector3f(12, 2, 2));
        PreviewItem shape = new PreviewItem(List.of("a"), "a", moved, new AABB(0, 0, 0, 4, 2, 4), 0, PreviewEdits.SHAPE, null);
        expectVector(helper, "shape centre", PreviewEdits.SHAPE.centre(shape, null), new Vector3f(12, 1, 2));
        PreviewItem socket = new PreviewItem(List.of("a"), "a", moved, new AABB(-1, -1, -1, 1, 1, 1), 0, PreviewEdits.SOCKET, null);
        expectVector(helper, "socket centre", PreviewEdits.SOCKET.centre(socket, null), new Vector3f(10, 0, 0));
        PreviewItem piece = new PreviewItem(List.of("a"), "a", moved, new AABB(0, 0, 0, 4, 4, 4), 0, PreviewEdits.PIECE, new Vector3f(0, 3, 0));
        expectVector(helper, "piece centre on its pivot", PreviewEdits.PIECE.centre(piece, null), new Vector3f(10, 3, 0));
        helper.succeed();
    }

    private static void seed(GameTestHelper helper) {
        DataSettings settings = new DataSettings(ResourceLocation.parse("empiric:preview_edit_test"), JsonParser.parseString("{\"part\": {\"size\": [16, 16, 16]}}").getAsJsonObject(),
                JsonParser.parseString("{\"empiric:points\": {\"points\": [{\"id\": \"a\", \"x\": 16, \"y\": 8, \"z\": 8}, {\"id\": \"b\", \"x\": 1, \"y\": 1, \"z\": 1, \"yaw\": 5}]}}").getAsJsonObject());
        PartType type = DataParts.create(settings);
        PreviewItem first = new PreviewItem(List.of("modules", "empiric:points", "points", "0"), "point a", new Matrix4f(), new AABB(0, 0, 0, 1, 1, 1), 0, PreviewEdits.POINT, null);
        DataNode entry = node("{\"id\": \"a\", \"x\": 16, \"y\": 8, \"z\": 8}");
        expect(helper, "aim seed", PreviewEdits.POINT.seed(first, PreviewEdit.Tool.ROTATE, type, entry), "{\"yaw\": 90, \"pitch\": 0, \"roll\": 0}");
        helper.assertTrue(PreviewEdits.POINT.seed(first, PreviewEdit.Tool.MOVE, type, entry) == null, "a point got a seed for moving");
        PreviewItem second = new PreviewItem(List.of("modules", "empiric:points", "points", "1"), "point b", new Matrix4f(), new AABB(0, 0, 0, 1, 1, 1), 0, PreviewEdits.POINT, null);
        helper.assertTrue(PreviewEdits.POINT.seed(second, PreviewEdit.Tool.ROTATE, type, node("{\"id\": \"b\", \"yaw\": 5}")) == null, "a point with a direction got an aim seed");
        expect(helper, "held seed", PreviewEdits.HELD.seed(item(PreviewEdits.HELD), PreviewEdit.Tool.MOVE, type, null), "{\"id\": \"held\", \"x\": 8, \"y\": 8, \"z\": 2.67}");
        expect(helper, "part seed", PreviewEdits.PART.seed(item(PreviewEdits.PART), PreviewEdit.Tool.RESIZE, type, null), "[16, 16, 16]");
        expect(helper, "group seed", PreviewEdits.GROUP.seed(item(PreviewEdits.GROUP), PreviewEdit.Tool.ROTATE, type, null), "{}");
        helper.assertTrue(PreviewEdits.HITBOX.seed(item(PreviewEdits.HITBOX), PreviewEdit.Tool.MOVE, type, null) == null, "a hitbox got a seed");
        helper.succeed();
    }

    private static PreviewItem item(PreviewEdit edit) {
        return item(edit, new AABB(-1, -1, -1, 1, 1, 1));
    }

    private static PreviewItem item(PreviewEdit edit, AABB box) {
        return new PreviewItem(List.of("entry"), "entry", new Matrix4f(), box, 0, edit, null);
    }

    private static DataNode node(String json) {
        return JsonNodes.toNode(JsonParser.parseString(json));
    }

    private static DataNode apply(PreviewItem item, String start, PreviewEdit.Tool tool, int handle, float amount) {
        DataNode before = node(start);
        DataNode result = item.edit().apply(item, before, tool, handle, amount);
        if (!before.equals(node(start))) {
            throw new IllegalStateException("applying changed the start entry " + start);
        }
        return result;
    }

    private static void expect(GameTestHelper helper, String what, DataNode actual, String expected) {
        helper.assertTrue(node(expected).equals(actual), what + " gave " + actual + " instead of " + expected);
    }

    private static void expectVector(GameTestHelper helper, String what, Vector3f actual, Vector3f expected) {
        helper.assertTrue(actual.distance(expected) < 1.0E-4f, what + " was " + actual + " instead of " + expected);
    }
}
