package xyz.volcanobay.empiric.gametest;

import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.client.emissive.EmissiveFiles;
import xyz.volcanobay.empiric.api.content.ModelPiece;
import xyz.volcanobay.empiric.api.model.ModelStatesConfig;
import xyz.volcanobay.empiric.api.model.EmpiricModel;
import xyz.volcanobay.empiric.api.model.EmpiricModels;
import xyz.volcanobay.empiric.api.model.GroupTransform;
import xyz.volcanobay.empiric.api.model.ModelGroup;
import xyz.volcanobay.empiric.api.model.ModelPieces;
import xyz.volcanobay.empiric.api.model.ModelLook;
import xyz.volcanobay.empiric.api.model.ModelPose;
import xyz.volcanobay.empiric.api.model.ModelStates;
import xyz.volcanobay.empiric.api.model.ModelStatesSpec;
import xyz.volcanobay.empiric.api.model.ThingModelStates;
import xyz.volcanobay.empiric.client.model.TranslucentEntry;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.DataContext;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.data.tree.TreeDataBuffer;
import xyz.volcanobay.empiric.data.JsonNodes;
import xyz.volcanobay.empiric.model.GroupChain;
import xyz.volcanobay.empiric.model.ModelFace;
import xyz.volcanobay.empiric.model.ModelGroups;
import xyz.volcanobay.empiric.model.ModelRenderKind;
import xyz.volcanobay.empiric.model.ObjParser;
import xyz.volcanobay.empiric.model.ParsedGeometry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * The model system's parts that don't need a GPU. Drawing is checked by running the client.
 */
final class ModelGameTests {

    private static final String OBJ = """
            mtllib sample.mtl
            o base
            v 0 0 0
            v 1 0 0
            v 1 0 1
            v 0 0 1
            v 0.5 1 0.5
            vt 0 0
            vt 1 0
            vt 1 1
            vt 0 1
            vn 0 2 0
            usemtl stone
            f 1/1/1 2/2/1 3/3/1 4/4/1
            g roof # a comment
            usemtl glass
            f 1/1 2/2 5
            f -5 -4 -3 -2 -1
            """;

    private static final String MTL = """
            newmtl stone
            map_Kd textures/block/stone.png
            newmtl glass
            Kd 1 1 1
            map_Kd other:block/glass
            d 0.5
            """;

    private static final String JSON_MODEL = """
            {
              "elements": [
                {"name": "loose", "from": [0, 0, 0], "to": [1, 1, 1]},
                {"from": [2, 0, 0], "to": [4, 16, 3]},
                {"from": [3, 8, 0], "to": [5, 10, 6]},
                {"from": [6, 0, 0], "to": [7, 1, 1]}
              ],
              "groups": [
                {"name": "door", "origin": [2, 0, 0], "rotation": [0, 10, 0], "children": [1, {"name": "handle", "origin": [4, 9, 1], "children": [2]}]},
                {"name": "frame", "children": [3]}
              ]
            }
            """;

    private static final String STATES = """
            {
              "states": [
                {"name": "closed"},
                {"name": "open", "pose": {"door": {"yaw": -90}, "door/handle": {"offset": [0, 2, 0]}}}
              ],
              "duration": 8,
              "easing": "ease_in_out"
            }
            """;

    private static final String LOOK_STATES = """
            {
              "states": [
                {"name": "off", "model": "empiric:block/test_piece", "item_model": "empiric:item/test_lamp_off", "hide": ["lid"]},
                {"name": "on", "item_model": "empiric:item/test_lamp_on", "show": ["cap"], "pose": {"door": {"yaw": -90}}}
              ]
            }
            """;

    private ModelGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("translucent_sort_order", ModelGameTests::translucentSortOrder),
                test.apply("model_obj_parse", ModelGameTests::objParse),
                test.apply("model_obj_errors", ModelGameTests::objErrors),
                test.apply("model_registry", ModelGameTests::registry),
                test.apply("model_groups", ModelGameTests::groups),
                test.apply("model_pose_math", ModelGameTests::poseMath),
                test.apply("model_pieces_and_states", ModelGameTests::piecesAndStates),
                test.apply("model_state_look_data", ModelGameTests::stateLookData),
                test.apply("emissive_file_convention", ModelGameTests::emissiveFiles));
    }

    private static void emissiveFiles(GameTestHelper helper) {
        ResourceLocation file = EmissiveFiles.emissiveFile(ResourceLocation.parse("ssmc:block/lamp/core"));
        helper.assertTrue(file.equals(ResourceLocation.parse("ssmc:textures/block/lamp/core_e.png")), "the emissive map of ssmc:block/lamp/core was " + file);
        ResourceLocation vanilla = EmissiveFiles.emissiveFile(ResourceLocation.parse("block/stone"));
        helper.assertTrue(vanilla.equals(ResourceLocation.parse("minecraft:textures/block/stone_e.png")), "a vanilla sprite's map was " + vanilla);
        helper.assertTrue(EmissiveFiles.fits(16, 64, 16, 64), "a map as big as its animated sprite didn't fit");
        helper.assertTrue(!EmissiveFiles.fits(16, 16, 16, 64), "a map of one frame fit a sprite of four");
        helper.assertTrue(!EmissiveFiles.fits(32, 32, 16, 16), "a map at twice the size fit");
        helper.succeed();
    }

    private static void objParse(GameTestHelper helper) {
        ParsedGeometry geometry = ObjParser.parse(OBJ, "empiric", name -> name.equals("sample.mtl") ? MTL : null);
        helper.assertTrue(List.copyOf(geometry.parts().keySet()).equals(List.of("base", "roof")), "the parts were " + geometry.parts().keySet());

        List<ModelFace> base = geometry.parts().get("base");
        helper.assertTrue(base.size() == 1 && base.getFirst().vertices().size() == 4, "the quad didn't stay a quad");
        ModelFace quad = base.getFirst();
        helper.assertTrue(quad.texture().equals(ResourceLocation.parse("empiric:block/stone")), "a textures/ path with .png gave " + quad.texture());
        helper.assertTrue(quad.kind() == ModelRenderKind.CUTOUT && quad.shade() && !quad.atlasUv(), "the default material wasn't a shaded cutout");
        helper.assertTrue(quad.vertices().get(0).v() == 1 && quad.vertices().get(2).v() == 0, "V wasn't flipped from OBJ's bottom-up to Minecraft's top-down");
        helper.assertTrue(quad.vertices().get(0).normal().equals(0, 1, 0), "a given normal wasn't normalised: " + quad.vertices().get(0).normal());

        List<ModelFace> roof = geometry.parts().get("roof");
        helper.assertTrue(roof.size() == 4, "a triangle and a pentagon should give 1 + 3 faces, not " + roof.size());
        helper.assertTrue(roof.getFirst().vertices().size() == 3, "the triangle became " + roof.getFirst().vertices().size() + " vertices");
        for (ModelFace face : roof) {
            helper.assertTrue(face.kind() == ModelRenderKind.TRANSLUCENT && face.texture().equals(ResourceLocation.parse("other:block/glass")),
                    "the glass material wasn't translucent with its own namespace");
        }
        helper.assertTrue(roof.getFirst().vertices().get(0).normal().z() > 0.8f && roof.getFirst().vertices().get(0).normal().y() < 0, "a missing normal wasn't worked out from the face");
        helper.assertTrue(roof.get(1).vertices().get(0).position().equals(0, 0, 0) && roof.get(3).vertices().get(2).position().equals(0.5f, 1, 0.5f),
                "negative indices didn't count back from the last vertex");
        helper.assertTrue(geometry.faceCount() == 5, "the face count was " + geometry.faceCount());

        ParsedGeometry noLibrary = ObjParser.parse(OBJ, "empiric", name -> null);
        helper.assertTrue(noLibrary.parts().get("base").getFirst().texture().getPath().equals("missingno"), "a missing .mtl didn't fall back to the missing texture");
        ParsedGeometry exported = ObjParser.parse("mtllib plate.mtl\nv 0 0 0\nv 1 0 0\nv 1 0 1\nusemtl m\nf 1 2 3", "empiric", "block/chemistry/",
                name -> name.equals("plate.mtl") ? "newmtl m\nmap_Kd plate.png" : null);
        ResourceLocation bare = exported.parts().values().iterator().next().getFirst().texture();
        helper.assertTrue(bare.equals(ResourceLocation.parse("empiric:block/chemistry/plate")), "a bare Blockbench texture name gave " + bare);

        helper.assertTrue(ModelRenderKind.fromName("minecraft:cutout_mipped", ModelRenderKind.SOLID) == ModelRenderKind.CUTOUT
                && ModelRenderKind.fromName("translucent", ModelRenderKind.SOLID) == ModelRenderKind.TRANSLUCENT
                && ModelRenderKind.fromName("minecraft:nonsense", ModelRenderKind.SOLID) == ModelRenderKind.SOLID, "render type names were read wrongly");
        helper.succeed();
    }

    private static void objErrors(GameTestHelper helper) {
        String[][] cases = {
                {"v 0 0 0\nf 1 1", "OBJ line 2"},
                {"v 0 0 0\nf 1 1 9", "OBJ line 2"},
                {"v 0 0\n", "OBJ line 1"},
                {"v 0 0 x\n", "OBJ line 1"},
                {"\n\nf 0 0 0", "OBJ line 3"}
        };
        for (String[] entry : cases) {
            try {
                ObjParser.parse(entry[0], "empiric", name -> null);
                helper.fail("Parsed " + entry[0].replace("\n", "\\n"));
                return;
            } catch (IllegalArgumentException e) {
                helper.assertTrue(e.getMessage().startsWith(entry[1]), "The error '" + e.getMessage() + "' didn't point at " + entry[1]);
            }
        }
        helper.succeed();
    }

    private static void groups(GameTestHelper helper) {
        ModelGroups.Layout layout = ModelGroups.parse(JsonParser.parseString(JSON_MODEL).getAsJsonObject(), 4);
        helper.assertTrue(Arrays.equals(layout.names(), new String[]{"loose", "door", "door/handle", "frame"}), "the parts were " + Arrays.toString(layout.names()));
        List<ModelGroup> groups = layout.groups();
        helper.assertTrue(groups.size() == 3 && groups.get(0).path().equals("door") && groups.get(1).path().equals("door/handle") && groups.get(2).path().equals("frame"), "the groups were " + groups);
        ModelGroup door = groups.get(0);
        helper.assertTrue(door.parent() == null && door.pivot().equals(2, 0, 0) && door.rotation().equals(0, 10, 0), "the door group was " + door);
        helper.assertTrue(door.bounds().equals(new AABB(2, 0, 0, 4, 16, 3)), "the door has only its own elements, not " + door.bounds());
        ModelGroup handle = groups.get(1);
        helper.assertTrue("door".equals(handle.parent()) && handle.pivot().equals(4, 9, 1) && handle.rotation().equals(0, 0, 0), "the handle group was " + handle);
        helper.assertTrue(groups.get(2).pivot().equals(0, 0, 0), "a group without an origin pivots at 0");
        helper.succeed();
    }

    private static void poseMath(GameTestHelper helper) {
        Vector3f pivot = new Vector3f(8, 8, 8);
        Vector3f turned = GroupTransform.rotation(0, 0, 90).matrix(pivot).transformPosition(0.75f, 0.5f, 0.5f, new Vector3f());
        helper.assertTrue(turned.distance(0.5f, 0.75f, 0.5f) < 1.0E-5f, "a quarter turn about Z gave " + turned);
        Vector3f moved = new GroupTransform(new Vector3f(16, 0, 0), new Vector3f(), new Vector3f(1, 1, 1)).matrix(pivot).transformPosition(0, 0, 0, new Vector3f());
        helper.assertTrue(moved.distance(1, 0, 0) < 1.0E-5f, "16 pixels is a block, not " + moved);
        Vector3f order = GroupTransform.rotation(90, 90, 0).matrix(new Vector3f()).transformPosition(1, 0, 0, new Vector3f());
        helper.assertTrue(order.distance(0, 0, -1) < 1.0E-5f, "X then Y then Z order gave " + order);
        Vector3f scaled = new GroupTransform(new Vector3f(), new Vector3f(), new Vector3f(2, 2, 2)).matrix(pivot).transformPosition(0.75f, 0.5f, 0.5f, new Vector3f());
        helper.assertTrue(scaled.distance(1, 0.5f, 0.5f) < 1.0E-5f, "scale about the pivot gave " + scaled);

        ModelPose first = ModelPose.NONE.with("a", GroupTransform.rotation(0, 0, 0));
        ModelPose second = ModelPose.NONE.with("a", GroupTransform.rotation(0, 100, 0)).with("b", GroupTransform.rotation(10, 0, 0));
        ModelPose half = first.lerp(second, 0.5f);
        helper.assertTrue(half.get("a").rotation().equals(0, 50, 0) && half.get("b").rotation().equals(5, 0, 0) && half.get("c").isIdentity(), "lerp over the union of paths gave " + half.paths());
        helper.assertTrue(second.under("a").isEmpty() && ModelPose.NONE.with("p/a/b", GroupTransform.rotation(1, 2, 3)).under("p").get("a/b").rotation().equals(1, 2, 3), "under didn't strip the prefix");

        ModelPose pose = ModelPose.NONE.with("door", GroupTransform.rotation(0, 90, 0));
        List<ModelGroup> groups = ModelGroups.parse(JsonParser.parseString(JSON_MODEL).getAsJsonObject(), 4).groups();
        Matrix4f[] matrices = GroupChain.matrices(groups, new int[]{-1, 0, -1}, pose);
        Vector3f child = matrices[1].transformPosition(0.25f, 0.5625f, 0.0625f, new Vector3f());
        Vector3f door = matrices[0].transformPosition(0.25f, 0.5625f, 0.0625f, new Vector3f());
        helper.assertTrue(child.distance(door) < 1.0E-5f, "a posed parent didn't carry its child: " + child + " against " + door);
        helper.assertTrue(matrices[2].transformPosition(1, 1, 1, new Vector3f()).distance(1, 1, 1) < 1.0E-5f, "an unposed group moved");
        helper.succeed();
    }

    @SuppressWarnings("removal")
    private static void piecesAndStates(GameTestHelper helper) {
        DataNode models = JsonNodes.toNode(JsonParser.parseString("""
                [{"id": "door", "model": "empiric:block/test_piece", "group": "door", "offset": [1, 2, 3], "yaw": 45, "pivot": [4, 4, 4], "scale": [1, 2, 1]},
                 {"model": "empiric:block/test_piece_two"}, {"id": "bad"}]"""));
        List<ModelPiece> pieces = ModelPieces.read(models);
        helper.assertTrue(pieces.size() == 2, "a piece without a model should be left out, found " + pieces.size());
        ModelPiece door = pieces.getFirst();
        helper.assertTrue(door.id.equals("door") && door.group.equals("door") && door.offset.equals(1, 2, 3) && door.yaw == 45 && door.pitch == 0 && door.roll == 0 && door.pivot.equals(4, 4, 4) && door.scale.equals(1, 2, 1), "the piece was read wrongly");
        helper.assertTrue(pieces.get(1).id.equals("empiric:block/test_piece_two") && pieces.get(1).scale.equals(1, 1, 1), "defaults were wrong");
        helper.assertTrue(door.empiricModel() == EmpiricModels.register(Empiric.id("block/test_piece")), "the piece didn't register its model");
        helper.assertTrue(ModelPieces.read(null).isEmpty(), "no models should read as empty");
        List<ModelPiece> legacy = ModelPieces.read(JsonNodes.toNode(JsonParser.parseString("""
                [{"model": "empiric:block/test_piece", "rotation": [30, 0, 0]}, {"model": "empiric:block/test_piece", "rotation": [0, 45, 0]}, {"model": "empiric:block/test_piece", "rotation": [0, 0, 20]}]""")), "empiric:test_legacy");
        helper.assertTrue(Math.abs(legacy.get(0).pitch + 30) < 1.0E-3f && Math.abs(legacy.get(0).yaw) < 1.0E-3f && Math.abs(legacy.get(1).yaw - 45) < 1.0E-3f && Math.abs(legacy.get(2).roll - 20) < 1.0E-3f, "the old rotation should read as yaw, pitch and roll");
        Vector3f turnedBack = legacy.get(0).transform().rotation().get(new Vector3f());
        helper.assertTrue(Math.abs(turnedBack.x - 30) < 1.0E-3f && Math.abs(turnedBack.y) < 1.0E-3f && Math.abs(turnedBack.z) < 1.0E-3f, "a piece's transform should turn about X by the old angle, got " + turnedBack);

        ModelStatesSpec spec = ModelStatesSpec.read(JsonNodes.toNode(JsonParser.parseString(STATES)));
        helper.assertTrue(spec.size() == 2 && spec.duration() == 8 && spec.indexOf("open") == 1 && spec.indexOf("none") == -1, "the states were read wrongly");
        ModelPose halfway = ModelStates.poseAt(spec, 0, 1, 0.5f);
        helper.assertTrue(Math.abs(halfway.get("door").rotation().y() + 45) < 1.0E-4f && Math.abs(halfway.get("door/handle").offset().y() - 1) < 1.0E-4f, "halfway gave " + halfway.get("door"));
        ModelPose quarter = ModelStates.poseAt(spec, 0, 1, 0.25f);
        helper.assertTrue(Math.abs(quarter.get("door").rotation().y() + 90 * 0.15625f) < 1.0E-4f, "ease in out at a quarter gave " + quarter.get("door"));
        helper.assertTrue(ModelStates.poseAt(spec, 1, 1, 0.3f).get("door").rotation().y() == -90 && ModelStates.poseAt(spec, 0, 1, 1).get("door").rotation().y() == -90, "the end of a change should be the state");

        ThingModelStates module = new ThingModelStates();
        ModelStatesSpec linear = new ModelStatesSpec(spec.states(), 10, ModelStatesSpec.LINEAR);
        helper.assertTrue(module.look(linear, 100).pose().get("door").isIdentity(), "the first pose should be the state at once");
        module.state = 1;
        helper.assertTrue(module.look(linear, 100).pose().get("door").isIdentity(), "a change starts from where it was");
        helper.assertTrue(module.look(linear, 105).pose().get("door").rotation().y() < 0 && module.look(linear, 105).pose().get("door").rotation().y() > -90, "a change should be part way");
        helper.assertTrue(module.look(linear, 110).pose().get("door").rotation().y() == -90, "a change should end on the state after its duration");
        module.state = 0;
        module.open = true;
        helper.assertTrue(module.shownState() == 1, "the deprecated open still shows the second state");
        helper.succeed();
    }

    private static boolean hidden(ModelLook look, String path) {
        return look.hidden().contains(path);
    }

    private static void stateLookData(GameTestHelper helper) {
        DataNode node = JsonNodes.toNode(JsonParser.parseString(LOOK_STATES));
        ModelStatesSpec spec = ModelStatesSpec.read(node);
        ResourceLocation lampOff = Empiric.id("item/test_lamp_off");
        helper.assertTrue(spec.size() == 2 && spec.states().get(0).model.equals("empiric:block/test_piece") && spec.states().get(0).itemModel.equals("empiric:item/test_lamp_off"), "model and item_model weren't read");
        helper.assertTrue(spec.states().get(0).hide.equals(List.of("lid")) && spec.states().get(1).show.equals(List.of("cap")), "hide and show weren't read");
        helper.assertTrue(spec.model(0) == EmpiricModels.register(Empiric.id("block/test_piece")) && spec.model(1) == null && spec.model(-1) == null, "the state's model wasn't registered");
        helper.assertTrue(lampOff.equals(spec.itemModel(0)) && Empiric.id("item/test_lamp_on").equals(spec.itemModel(1)) && spec.itemModel(5) == null, "the item models were wrong");

        ModelLook off = spec.look(0);
        ModelLook on = spec.look(1);
        ModelLook rest = spec.look(-1);
        helper.assertTrue(hidden(off, "lid") && hidden(off, "cap") && off.model() == spec.model(0) && lampOff.equals(off.itemModel()), "the off state should hide the lid and what only on shows, and give its models");
        helper.assertTrue(!hidden(on, "lid") && !hidden(on, "cap") && on.model() == null && on.pose().get("door").rotation().y() == -90, "the on state should show the lid and cap and keep its pose");
        helper.assertTrue(hidden(rest, "cap") && !hidden(rest, "lid") && rest.model() == null, "the model at rest hides only what some state shows");
        helper.assertTrue(off.hidden().equals(Set.of("lid", "cap")) && on.hidden().isEmpty() && off.pose().get("lid").isIdentity() && spec.look(7) == rest, "hiding should leave the pose alone");
        helper.assertTrue(ModelLook.NONE.hidden().isEmpty() && ModelLook.NONE.pose().isEmpty() && ModelLook.of(ModelPose.NONE) == ModelLook.NONE, "the empty look should be NONE");
        ModelLook inside = new ModelLook(ModelPose.NONE.with("p/a", GroupTransform.rotation(1, 2, 3)), null, null, Set.of("p/a/b", "q/c", "p"));
        helper.assertTrue(inside.under("p").hidden().equals(Set.of("a/b")) && inside.under("p").pose().get("a").rotation().equals(1, 2, 3) && inside.under("z").hidden().isEmpty(), "under should find what is inside the piece");
        helper.assertTrue(hidden(ModelStates.lookAt(spec, 0, 1, 0.4f), "cap") && !hidden(ModelStates.lookAt(spec, 0, 1, 0.6f), "cap"), "the swap should happen half way");
        helper.assertTrue(ModelStates.lookAt(spec, 0, 1, 0.4f).model() == spec.model(0) && ModelStates.lookAt(spec, 0, 1, 0.6f).model() == null, "the model should swap half way");

        ModelStates.collect(JsonNodes.toNode(JsonParser.parseString("{\"modules\": {\"empiric:model_states\": " + LOOK_STATES + "}}")));
        helper.assertTrue(ModelStates.itemModelIds().contains(lampOff), "the item model should be collected for the loaders");

        ThingModelStates module = new ThingModelStates();
        ModelStatesSpec plain = new ModelStatesSpec(spec.states(), ModelStatesSpec.DEFAULT_DURATION, ModelStatesSpec.LINEAR);
        module.state = 1;
        helper.assertTrue(module.look(plain, 0).model() == null && !hidden(module.look(plain, 0), "cap"), "a module with no field should show its state at once");
        module.state = 0;
        helper.assertTrue(module.look(plain, 1).model() == null && module.look(plain, 3).model() == null, "the state it leaves stays until half way");
        helper.assertTrue(module.look(plain, 7).model() == spec.model(0) && hidden(module.look(plain, 7), "cap"), "the state it goes to shows after half way");
        helper.assertTrue(module.look(plain, 20).model() == spec.model(0), "the state it went to stays");

        ModelStatesConfig decoded = new ModelStatesConfig();
        DataContext context = EmpiricCore.specs().context(Encoding.KEYED).with(DataContext.PROBLEMS, new ArrayList<>());
        ModelStatesConfig.TYPE.spec().update(TreeDataBuffer.reader(node), decoded, context);
        helper.assertTrue(decoded.states.size() == 2 && decoded.states.get(0).itemModel.equals("empiric:item/test_lamp_off") && decoded.states.get(1).itemModel.equals("empiric:item/test_lamp_on"), "the module didn't read item_model");
        helper.assertTrue(decoded.statesSpec().indexOf("on") == 1 && decoded.statesSpec().indexOf("nope") == -1, "the module should name its states");
        helper.succeed();
    }

    private static void registry(GameTestHelper helper) {
        EmpiricModel json = EmpiricModels.register(Empiric.id("block/test_model"));
        EmpiricModel obj = EmpiricModels.register(Empiric.id("obj/test_model.obj"));
        helper.assertTrue(EmpiricModels.register(Empiric.id("block/test_model")) == json, "registering an id twice made a second model");
        helper.assertTrue(!json.isObj() && obj.isObj(), "the .obj suffix didn't make an OBJ");
        helper.assertTrue(json.file().toString().equals("empiric:models/block/test_model.json"), "the JSON file was " + json.file());
        helper.assertTrue(obj.file().toString().equals("empiric:models/obj/test_model.obj"), "the OBJ file was " + obj.file());
        helper.assertTrue(EmpiricModels.all().containsAll(List.of(json, obj)), "registered models weren't listed");
        List<ResourceLocation> ids = EmpiricModels.jsonIds();
        helper.assertTrue(ids.contains(json.id()) && !ids.contains(obj.id()), "only JSON models should go to the loaders");
        helper.assertTrue(json.part("blade").name().equals("blade") && json.part("blade").model() == json, "a part didn't remember its model and name");
        helper.succeed();
    }

    /**
     * Far first, then lower layers first at the same distance, then the order queued.
     */
    private static void translucentSortOrder(GameTestHelper helper) {
        int[] order = TranslucentEntry.order(new double[]{1, 9, 4, 4, 4}, new int[]{0, 0, 2, 0, 0});
        helper.assertTrue(Arrays.equals(order, new int[]{1, 3, 4, 2, 0}), "translucent draws sorted wrongly: " + Arrays.toString(order));
        helper.succeed();
    }
}
