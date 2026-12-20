package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import xyz.volcanobay.empiric.api.prototype.Prototype;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.entry.DataInheritance;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Consumer;

final class PrototypeGameTests {

    private PrototypeGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("prototype_inheritance", PrototypeGameTests::inheritance),
                test.apply("prototype_attaches_on_place", PrototypeGameTests::attachesOnPlace));
    }

    private static DataNode marker(String label, Integer ticks) {
        DataNode values = DataNode.object();
        if (label != null) {
            values.put("label", DataNode.of(label));
        }
        if (ticks != null) {
            values.put("ticks", DataNode.of((long) ticks));
        }
        DataNode modules = DataNode.object();
        modules.put("empiric:test_marker", values);
        return modules;
    }

    private static Map<String, DataNode> files() {
        Map<String, DataNode> files = new LinkedHashMap<>();
        DataNode base = DataNode.object();
        base.put(DataInheritance.ABSTRACT, DataNode.of(true));
        base.put("modules", marker("base", 1000));
        files.put("empiric:test_base", base);
        DataNode child = DataNode.object();
        child.put(DataInheritance.PARENT, DataNode.of("test_base"));
        child.put("blocks", DataNode.of("minecraft:lodestone"));
        child.put("modules", marker("child", null));
        files.put("empiric:test_child", child);
        DataNode broken = DataNode.object();
        broken.put("blocks", DataNode.of("minecraft:bedrock"));
        DataNode modules = DataNode.object();
        modules.put("empiric:no_such_module", DataNode.object());
        broken.put("modules", modules);
        files.put("empiric:test_broken", broken);
        DataNode orphan = DataNode.object();
        orphan.put(DataInheritance.PARENT, DataNode.of("empiric:missing"));
        files.put("empiric:test_orphan", orphan);
        return files;
    }

    private static void withFiles(GameTestHelper helper, Runnable body) {
        Map<String, DataNode> before = Prototypes.TYPE.sources();
        Map<String, Exception> errors = Prototypes.TYPE.load(files());
        try {
            helper.assertTrue(errors.containsKey("empiric:test_orphan"), "a missing parent should fail its entry, got " + errors.keySet());
            body.run();
        } finally {
            Prototypes.TYPE.load(before);
        }
    }

    private static void inheritance(GameTestHelper helper) {
        withFiles(helper, () -> {
            helper.assertTrue(Prototypes.TYPE.get("empiric:test_base") == null, "abstract prototypes aren't entries");
            Prototype child = Prototypes.TYPE.get("empiric:test_child");
            helper.assertTrue(child != null, "the child should load");
            DataNode values = child.modules.get("empiric:test_marker").node();
            helper.assertTrue("child".equals(values.get("label").asString()), "the child's label should win, got " + values);
            helper.assertTrue(values.get("ticks").asNumber().intValue() == 1000, "ticks should come from the parent, got " + values);
            helper.assertTrue(Prototypes.problems().containsKey("empiric:test_broken"), "an unknown module type should be a problem, got " + Prototypes.problems());
            helper.assertTrue(Prototypes.TYPE.sources().containsKey("empiric:test_base"), "sources keep abstract files");
        });
        helper.succeed();
    }

    private static void attachesOnPlace(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        withFiles(helper, () -> {
            level.setBlockAndUpdate(pos, Blocks.LODESTONE.defaultBlockState());
            EmpiricTestModules.Marker marker = EmpiricTestModules.MARKER.get(level, pos);
            helper.assertTrue(marker != null, "placing a lodestone should attach the prototype's marker");
            helper.assertTrue("child".equals(marker.label), "the marker should start with the prototype's label, got " + marker.label);
            helper.assertTrue(marker.ticks >= 1000, "the marker should start with the inherited ticks, got " + marker.ticks);
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            helper.assertTrue(EmpiricTestModules.MARKER.get(level, pos) == null, "stone has no prototype, so the marker goes with the lodestone");
        });
        helper.succeed();
    }
}
