package xyz.volcanobay.empiric.gametest;

import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.studio.preview.GizmoKind;
import xyz.volcanobay.empiric.api.studio.preview.GizmoKinds;
import xyz.volcanobay.empiric.api.studio.preview.GizmoScan;
import xyz.volcanobay.empiric.api.studio.preview.PreviewEdit;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.data.JsonNodes;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * The Preview's gizmos, found in module and type module data and edited through their kinds.
 */
final class GizmoGameTests {

    private GizmoGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("gizmo_scan_paths", GizmoGameTests::scanPaths),
                test.apply("gizmo_scan_defaults", GizmoGameTests::scanDefaults),
                test.apply("gizmo_scan_tombstones", GizmoGameTests::scanTombstones),
                test.apply("gizmo_area_edits", GizmoGameTests::areaEdits),
                test.apply("gizmo_plane_resize", GizmoGameTests::planeResize),
                test.apply("gizmo_other_kinds", GizmoGameTests::otherKinds),
                test.apply("gizmo_custom_kind", GizmoGameTests::customKind));
    }

    private static String lights() {
        return GizmoFixtures.LIGHTS.id();
    }

    private static String rig() {
        return GizmoFixtures.RIG.id();
    }

    private static DataNode prototype() {
        return node("{\"modules\": {\"" + lights() + "\": {\"panels\": [{\"from\": [0, 0, 0], \"to\": [2, 2, 0], \"yaw\": 10}, {\"from\": [1, 1, 1], \"to\": [3, 3, 3]}], \"spot\": {\"pos\": [4, 5, 6], \"yaw\": 45}},"
                + " \"" + GizmoFixtures.SPARE.id() + "\": null,"
                + " \"" + rig() + "\": {\"box\": {\"from\": [0, 0, 0], \"to\": [4, 4, 4]}}}}");
    }

    private static PreviewItem find(List<PreviewItem> items, String... path) {
        for (PreviewItem item : items) {
            if (item.path().equals(List.of(path))) {
                return item;
            }
        }
        return null;
    }

    private static void scanPaths(GameTestHelper helper) {
        List<PreviewItem> items = GizmoScan.scan(prototype());
        List<String> found = new ArrayList<>();
        for (PreviewItem item : items) {
            found.add(String.join("/", item.path()));
        }
        List<String> expected = new ArrayList<>(List.of("modules/" + lights() + "/bounds", "modules/" + lights() + "/spot", "modules/" + lights() + "/panels/0", "modules/" + lights() + "/panels/1",
                "modules/" + lights() + "/anchor", "modules/" + rig() + "/box", "modules/" + rig() + "/marker", "modules/" + rig() + "/custom"));
        found.sort(null);
        expected.sort(null);
        helper.assertTrue(found.equals(expected), "the scan found " + found + " instead of " + expected);
        PreviewItem marker = find(items, "modules", rig(), "marker");
        helper.assertTrue(marker.color() == 0xFF00FF00 && marker.name().equals("marker (" + rig() + ")"), "the marker had colour " + Integer.toHexString(marker.color()) + " and name " + marker.name());
        helper.assertTrue(find(items, "modules", rig(), "box").name().startsWith("frame"), "the box didn't use its label");
        helper.assertTrue(find(items, "modules", lights(), "panels", "1").name().startsWith("panels 2"), "the second panel was named " + find(items, "modules", lights(), "panels", "1").name());
        helper.succeed();
    }

    private static void scanDefaults(GameTestHelper helper) {
        List<PreviewItem> items = GizmoScan.scan(prototype());
        PreviewItem bounds = find(items, "modules", lights(), "bounds");
        helper.assertTrue(bounds.box().maxX == 2 && bounds.box().maxY == 1 && bounds.box().maxZ == 0 && bounds.box().minX == -2, "the default bounds box was " + bounds.box());
        helper.assertTrue(bounds.frame().transformPosition(new Vector3f()).distance(new Vector3f(2, 1, 0)) < 1.0E-4f, "the default bounds weren't around their middle");
        helper.assertTrue(bounds.edit().aims(), "an area should aim");
        expect(helper, "the default bounds seed", bounds.edit().seed(bounds, PreviewEdit.Tool.MOVE, null, null), "{\"from\": [0, 0, 0], \"to\": [4, 2, 0], \"yaw\": 0, \"pitch\": 0, \"roll\": 0}");
        PreviewItem anchor = find(items, "modules", lights(), "anchor");
        expect(helper, "the default point seed", anchor.edit().seed(anchor, PreviewEdit.Tool.MOVE, null, null), "[1, 2, 3]");
        PreviewItem spot = find(items, "modules", lights(), "spot");
        expect(helper, "a partly set value is filled from the defaults", spot.edit().seed(spot, PreviewEdit.Tool.MOVE, null, null), "{\"pos\": [4, 5, 6], \"yaw\": 45, \"pitch\": 0, \"roll\": 0}");
        helper.succeed();
    }

    private static void scanTombstones(GameTestHelper helper) {
        List<PreviewItem> items = GizmoScan.scan(prototype());
        for (PreviewItem item : items) {
            helper.assertTrue(!item.path().get(1).equals(GizmoFixtures.SPARE.id()), "a removed module still had " + item.path());
        }
        DataNode removed = node("{\"modules\": {\"" + rig() + "\": null}}");
        helper.assertTrue(GizmoScan.scan(removed).isEmpty(), "a removed type module still had items");
        helper.succeed();
    }

    private static PreviewItem area(String json) {
        return GizmoKinds.get("empiric:area").item(List.of("a"), "a", node(json), 0xFFFFFFFF);
    }

    private static DataNode apply(PreviewItem item, String start, PreviewEdit.Tool tool, int handle, float amount) {
        DataNode before = node(start);
        DataNode result = item.edit().apply(item, before, tool, handle, amount);
        if (!before.equals(node(start))) {
            throw new IllegalStateException("applying changed the start entry " + start);
        }
        return result;
    }

    private static void areaEdits(GameTestHelper helper) {
        String start = "{\"from\": [0, 0, 0], \"to\": [4, 2, 4], \"yaw\": 0, \"pitch\": 0, \"roll\": 0}";
        PreviewItem item = area(start);
        expect(helper, "area move", apply(item, start, PreviewEdit.Tool.MOVE, 1, 3), "{\"from\": [0, 3, 0], \"to\": [4, 5, 4], \"yaw\": 0, \"pitch\": 0, \"roll\": 0}");
        expect(helper, "area resize to", apply(item, start, PreviewEdit.Tool.RESIZE, 1, 2), "{\"from\": [0, 0, 0], \"to\": [6, 2, 4], \"yaw\": 0, \"pitch\": 0, \"roll\": 0}");
        expect(helper, "area resize from", apply(item, start, PreviewEdit.Tool.RESIZE, 4, 1), "{\"from\": [0, 0, -1], \"to\": [4, 2, 4], \"yaw\": 0, \"pitch\": 0, \"roll\": 0}");
        expect(helper, "area yaw", apply(item, start, PreviewEdit.Tool.ROTATE, 0, 30), "{\"from\": [0, 0, 0], \"to\": [4, 2, 4], \"yaw\": 30, \"pitch\": 0, \"roll\": 0}");
        expect(helper, "area pitch", apply(item, start, PreviewEdit.Tool.ROTATE, 1, 30), "{\"from\": [0, 0, 0], \"to\": [4, 2, 4], \"yaw\": 0, \"pitch\": -30, \"roll\": 0}");
        String turned = "{\"from\": [0, 0, 0], \"to\": [4, 2, 4], \"yaw\": 90}";
        expect(helper, "a turned area keeps the far face where it is", apply(area(turned), turned, PreviewEdit.Tool.RESIZE, 1, 2), "{\"from\": [-1, 0, -1], \"to\": [5, 2, 3], \"yaw\": 90}");
        String objects = "{\"from\": {\"x\": 0, \"y\": 0, \"z\": 0}, \"to\": [4, 2, 4]}";
        expect(helper, "object corners are written as arrays", apply(area(objects), objects, PreviewEdit.Tool.MOVE, 0, 1), "{\"from\": [1, 0, 0], \"to\": [5, 2, 4]}");
        Vector3f direction = new Vector3f();
        area("{\"from\": [0, 0, 0], \"to\": [1, 1, 1], \"yaw\": 90}").frame().transformDirection(0, 0, 1, direction);
        helper.assertTrue(direction.distance(new Vector3f(1, 0, 0)) < 1.0E-4f, "the area pointed along " + direction);
        helper.succeed();
    }

    private static void planeResize(GameTestHelper helper) {
        String start = "{\"from\": [0, 1, 0], \"to\": [4, 1, 2]}";
        PreviewItem plane = area(start);
        expect(helper, "plane x", apply(plane, start, PreviewEdit.Tool.RESIZE, 1, 2), "{\"from\": [0, 1, 0], \"to\": [6, 1, 2]}");
        expect(helper, "plane z", apply(plane, start, PreviewEdit.Tool.RESIZE, 4, 1), "{\"from\": [0, 1, -1], \"to\": [4, 1, 2]}");
        expect(helper, "plane y is left alone", apply(plane, start, PreviewEdit.Tool.RESIZE, 3, 1), start);
        helper.assertTrue(plane.box().maxY == 0 && plane.box().minY == 0 && plane.box().maxX == 2, "the plane box was " + plane.box());
        helper.succeed();
    }

    private static void otherKinds(GameTestHelper helper) {
        PreviewItem point = GizmoKinds.get("empiric:point").item(List.of("p"), "p", node("{\"x\": 1, \"y\": 2, \"z\": 3}"), 0xFFFFFFFF);
        expect(helper, "object point move", apply(point, "{\"x\": 1, \"y\": 2, \"z\": 3}", PreviewEdit.Tool.MOVE, 2, 1), "{\"x\": 1, \"y\": 2, \"z\": 4}");
        PreviewItem array = GizmoKinds.get("empiric:point").item(List.of("p"), "p", node("[1, 2, 3]"), 0xFFFFFFFF);
        expect(helper, "array point move", apply(array, "[1, 2, 3]", PreviewEdit.Tool.MOVE, 0, 1), "[2, 2, 3]");
        helper.assertTrue(!array.edit().aims() && !array.edit().supports(PreviewEdit.Tool.ROTATE), "a point shouldn't turn");
        String aimed = "{\"pos\": [1, 2, 3], \"yaw\": 10}";
        PreviewItem direction = GizmoKinds.get("empiric:aimed_point").item(List.of("d"), "d", node(aimed), 0xFFFFFFFF);
        expect(helper, "aimed point move", apply(direction, aimed, PreviewEdit.Tool.MOVE, 1, 1), "{\"pos\": [1, 3, 3], \"yaw\": 10}");
        expect(helper, "aimed point turn", apply(direction, aimed, PreviewEdit.Tool.ROTATE, 0, 5), "{\"pos\": [1, 2, 3], \"yaw\": 15}");
        helper.assertTrue(direction.edit().aims(), "an aimed point should aim");
        String box = "{\"from\": [0, 0, 0], \"to\": [2, 2, 2]}";
        PreviewItem bounds = GizmoKinds.get("empiric:box").item(List.of("b"), "b", node(box), 0xFFFFFFFF);
        expect(helper, "box move", apply(bounds, box, PreviewEdit.Tool.MOVE, 0, 1), "{\"from\": [1, 0, 0], \"to\": [3, 2, 2]}");
        expect(helper, "box resize", apply(bounds, box, PreviewEdit.Tool.RESIZE, 3, 1), "{\"from\": [0, 0, 0], \"to\": [2, 3, 2]}");
        helper.assertTrue(!bounds.edit().aims() && !bounds.edit().supports(PreviewEdit.Tool.ROTATE), "a box shouldn't turn");
        helper.assertTrue(GizmoKinds.ids().containsAll(List.of("empiric:point", "empiric:aimed_point", "empiric:box", "empiric:area")), "the built in kinds are missing from " + GizmoKinds.ids());
        helper.succeed();
    }

    private static void customKind(GameTestHelper helper) {
        GizmoKind kind = GizmoKinds.get(GizmoFixtures.CUSTOM_KIND);
        helper.assertTrue(kind != null, "the custom kind wasn't registered");
        PreviewItem custom = find(GizmoScan.scan(prototype()), "modules", rig(), "custom");
        helper.assertTrue(custom != null && custom.name().startsWith("custom custom") && custom.color() == 0xFF123456, "the custom kind wasn't used, found " + custom);
        helper.assertTrue(find(GizmoScan.scan(prototype()), "modules", rig(), "lost") == null, "a gizmo of an unknown kind was shown");
        helper.succeed();
    }

    private static DataNode node(String json) {
        return JsonNodes.toNode(JsonParser.parseString(json));
    }

    private static void expect(GameTestHelper helper, String what, DataNode actual, String expected) {
        helper.assertTrue(node(expected).equals(actual), what + " gave " + actual + " instead of " + expected);
    }
}
