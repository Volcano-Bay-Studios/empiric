package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.system.InspectorSystem;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

final class InspectorGameTests {

    private static final String MARKER = "empiric:test_marker";

    private InspectorGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("inspector_edits_modules", InspectorGameTests::editsModules));
    }

    private static DataNode action(String kind) {
        DataNode action = DataNode.object();
        action.put("action", DataNode.of(kind));
        action.put("module", DataNode.of(MARKER));
        return action;
    }

    private static void editsModules(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        DataNode target = InspectorSystem.block(pos, "block");

        DataNode before = InspectorSystem.snapshot(level, null, target);
        helper.assertTrue(before.get("modules").entries().isEmpty(), "stone should start with no modules, got " + before.get("modules"));
        helper.assertTrue(before.get("addable").elements().contains(DataNode.of(MARKER)), "the marker should be offered for a block");

        List<String> problems = InspectorSystem.perform(level, target, action("attach"));
        helper.assertTrue(problems.isEmpty(), "attaching should work, got " + problems);
        helper.assertTrue(EmpiricTestModules.MARKER.get(level, pos) != null, "attach should put the marker on the block");

        DataNode set = action("set");
        DataNode values = DataNode.object();
        values.put("label", DataNode.of("inspected"));
        values.put("ticks", DataNode.of(42L));
        set.put("values", values);
        problems = InspectorSystem.perform(level, target, set);
        helper.assertTrue(problems.isEmpty(), "setting fields should work, got " + problems);
        EmpiricTestModules.Marker marker = EmpiricTestModules.MARKER.get(level, pos);
        helper.assertTrue("inspected".equals(marker.label) && marker.ticks >= 42, "the fields should change, got " + marker.label + " " + marker.ticks);

        DataNode shown = InspectorSystem.snapshot(level, null, target).get("modules").get(MARKER);
        helper.assertTrue(shown != null && "inspected".equals(shown.get("label").asString()), "the snapshot should show the new label, got " + shown);

        InspectorSystem.perform(level, target, action("detach"));
        helper.assertTrue(EmpiricTestModules.MARKER.get(level, pos) == null, "detach should take the marker off");
        helper.succeed();
    }
}
