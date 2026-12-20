package xyz.volcanobay.empiric.gametest;

import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.DataContext;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.data.tree.TreeDataBuffer;
import xyz.volcanobay.empiric.data.JsonNodes;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

final class SlotExtensionGameTests {

    private static final String KEY = Empiric.MODID + ":test_slot_extra";

    private SlotExtensionGameTests() {
    }

    record TestSlotExtra(int level) {
    }

    static void bootstrap() {
        SlotSpec.EXTENSIONS.register(KEY, TestSlotExtra.class);
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("slot_extra_reads_registered_and_raw", SlotExtensionGameTests::readsRegisteredAndRaw),
                test.apply("slot_extra_bad_value_is_a_problem", SlotExtensionGameTests::badValueIsAProblem),
                test.apply("slot_copy_keeps_hidden_and_extra", SlotExtensionGameTests::copyKeepsHiddenAndExtra));
    }

    private static SlotSpec read(String json, List<String> problems) {
        DataNode node = JsonNodes.toNode(JsonParser.parseString(json));
        DataContext context = EmpiricCore.specs().context(Encoding.KEYED).with(DataContext.PROBLEMS, problems);
        return EmpiricCore.specs().objectSpec(SlotSpec.class).read(TreeDataBuffer.reader(node), context);
    }

    private static void readsRegisteredAndRaw(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        SlotSpec spec = read("{\"id\": \"a\", \"hidden\": true, \"extra\": {\"" + KEY + "\": {\"level\": 3}, \"other:thing\": {\"x\": 1}}}", problems);
        helper.assertTrue(problems.isEmpty(), "a valid slot had problems: " + problems);
        helper.assertTrue(spec.hidden, "the slot should be hidden");
        TestSlotExtra extra = spec.extra(TestSlotExtra.class);
        helper.assertTrue(extra != null && extra.level() == 3, "the registered extension should read as its record, got " + extra);
        DataNode raw = spec.extra.raw("other:thing");
        helper.assertTrue(raw != null && raw.getNumber("x", 0) == 1, "an unregistered key should be readable raw, got " + raw);
        helper.assertTrue(!spec.extra.isEmpty() && SlotSpec.socket("b", 0, 0, 0).extra.isEmpty(), "only the slot with extra data should have it");
        helper.succeed();
    }

    private static void badValueIsAProblem(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        SlotSpec spec = read("{\"id\": \"a\", \"extra\": {\"" + KEY + "\": {\"level\": \"high\"}}}", problems);
        helper.assertTrue(!problems.isEmpty(), "a bad extension value should add a problem");
        helper.assertTrue(spec.id.equals("a") && !spec.extra.isEmpty(), "the slot should still read and keep the extra data");
        helper.succeed();
    }

    private static void copyKeepsHiddenAndExtra(GameTestHelper helper) {
        SlotSpec spec = read("{\"id\": \"a\", \"hidden\": true, \"extra\": {\"" + KEY + "\": {\"level\": 5}}}", new ArrayList<>());
        SlotSpec copy = spec.copyTo(new SlotSpec());
        helper.assertTrue(copy.hidden && copy.extra.equals(spec.extra), "a copied slot should keep hidden and extra");
        helper.succeed();
    }
}
