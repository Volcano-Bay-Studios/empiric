package xyz.volcanobay.empiric.gametest;

import xyz.volcanobay.empiric.api.action.ActionsModule;
import xyz.volcanobay.empiric.api.graph.BehaviorSystem;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector2f;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.action.ActionSet;
import xyz.volcanobay.empiric.api.action.ActionSetSpec;
import xyz.volcanobay.empiric.api.action.ActionSpec;
import xyz.volcanobay.empiric.api.action.ActionTarget;
import xyz.volcanobay.empiric.api.action.Actions;
import xyz.volcanobay.empiric.api.graph.BehaviorGraphModule;
import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.api.part.PartItem;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.PartTypes;
import xyz.volcanobay.empiric.api.part.Parts;
import xyz.volcanobay.empiric.api.part.Piece;
import xyz.volcanobay.empiric.api.part.Spot;
import xyz.volcanobay.empiric.api.part.module.ControlSpec;
import xyz.volcanobay.empiric.api.part.module.Controls;
import xyz.volcanobay.empiric.api.thing.ControlPhase;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingControls;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.DataContext;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.data.tree.TreeDataBuffer;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.data.schema.SchemaContext;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.circuit.CircuitNode;
import xyz.volcanobay.empiric.core.circuit.Circuit;
import xyz.volcanobay.empiric.data.JsonNodes;
import xyz.volcanobay.empiric.platform.Platform;
import xyz.volcanobay.empiric.platform.Registrar;
import xyz.volcanobay.empiric.studio.GraphSuggestions;
import xyz.volcanobay.empiric.system.HeldThings;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Actions on things, from the type module's data to inputs, controls and the server checks.
 */
final class ActionGameTests {

    private static final String VALUE = Empiric.MODID + ":test_thing_value";
    private static final String POWER = Empiric.MODID + ":test_power";
    private static final String ACTIONS = "{\"toggle\": \"use\", \"guarded\": {\"input\": \"attack\", \"when\": \"" + VALUE + ".lamp\", \"" + POWER + "\": {\"amount\": 3}, \"note\": \"kept\"}, \"negated\": {\"when\": \"!" + VALUE + ".lamp\"}}";

    static PartType ACTOR;
    static PartType PRESSER;

    private ActionGameTests() {
    }

    public static class TestPower {

        @Data
        public int amount;
    }

    static void bootstrap() {
        Actions.extension(POWER, TestPower.class);
        Registrar<Item> items = Platform.registrar(Registries.ITEM);
        Circuit graph = new Circuit();
        CircuitNode tap = graph.add("event_in", 0, 0);
        tap.set("event", GraphBehaviors.actionEvent("toggle"));
        CircuitNode flip = graph.add("flip", 100, 0);
        CircuitNode lamp = graph.add("field_out", 200, 0);
        lamp.set("field", VALUE + ".lamp");
        graph.connect(tap.id, "fired", flip.id, "toggle");
        graph.connect(flip.id, "out", lamp.id, "in");
        ActionSet actions = actions(ACTIONS);
        Controls controls = Controls.of(ControlSpec.button("btn", 2, 2, 4, 2, 2, 1).action("toggle"));
        PartType[] holder = new PartType[1];
        Supplier<Item> item = items.register("test_action_actor", () -> new PartItem(() -> holder[0], new Item.Properties()));
        holder[0] = PartTypes.register(PartType.builder(id("test_action_actor"), 4, 4, 4).item(item)
                .with(GraphBehaviors.GRAPH_MODULE, BehaviorGraphModule.of(graph))
                .with(Actions.MODULE, ActionsModule.of(actions))
                .with(PartModules.CONTROLS, controls)
                .build());
        ACTOR = holder[0];
        Circuit pressed = new Circuit();
        CircuitNode press = pressed.add("event_in", 0, 0);
        press.set("event", GraphBehaviors.controlEvent("press"));
        CircuitNode mark = pressed.add("field_out", 100, 0);
        mark.set("field", VALUE + ".lamp");
        pressed.connect(press.id, "fired", mark.id, "in");
        Supplier<Item> pressItem = items.register("test_action_presser", () -> new PartItem(() -> PRESSER, new Item.Properties()));
        PRESSER = PartTypes.register(PartType.builder(id("test_action_presser"), 4, 4, 4).item(pressItem)
                .with(GraphBehaviors.GRAPH_MODULE, BehaviorGraphModule.of(pressed))
                .with(PartModules.CONTROLS, Controls.of(ControlSpec.button("press", 2, 2, 4, 2, 2, 1)))
                .build());
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("action_entries_parse", ActionGameTests::entriesParse),
                test.apply("action_run_fires_graph", floored(ActionGameTests::runFiresGraph)),
                test.apply("action_when_and_cancel_block", floored(ActionGameTests::whenAndCancel)),
                test.apply("action_reach_checked", floored(ActionGameTests::reachChecked)),
                test.apply("action_input_resolves", floored(ActionGameTests::inputResolves)),
                test.apply("button_press_fires_control_event_without_field", floored(ActionGameTests::buttonFiresEvent)),
                test.apply("action_control_runs_action", floored(ActionGameTests::controlRunsAction)),
                test.apply("action_on_held_thing_lands", ActionGameTests::heldActionLands));
    }

    // Test parts are built before core bootstraps and registers specs, so the actions spec reads the config directly
    static ActionSet actions(String json) {
        return actions(json, new ArrayList<>());
    }

    private static ActionSet actions(String json, List<String> problems) {
        return new ActionSetSpec().read(TreeDataBuffer.reader(node(json)), EmpiricCore.specs().context(Encoding.KEYED).with(DataContext.PROBLEMS, problems));
    }

    private static DataNode node(String json) {
        return JsonNodes.toNode(JsonParser.parseString(json));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Empiric.MODID, path);
    }

    private static Consumer<GameTestHelper> floored(Consumer<GameTestHelper> test) {
        return helper -> {
            for (int x = 0; x < 4; x++) {
                for (int z = 0; z < 4; z++) {
                    helper.getLevel().setBlock(helper.absolutePos(new BlockPos(x, 0, z)), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
            test.accept(helper);
        };
    }

    private static Piece place(GameTestHelper helper) {
        Piece piece = Parts.place(helper.getLevel(), new Spot(helper.absolutePos(new BlockPos(1, 1, 1)), 0, 0, 0), ACTOR, ACTOR.newStack());
        BehaviorSystem.runWaves();
        helper.assertTrue(piece != null, "the actor wasn't placed");
        return piece;
    }

    private static ServerPlayer playerBeside(GameTestHelper helper, Thing thing) {
        ServerPlayer player = TestPlayers.mock(helper);
        Vec3 anchor = Vec3.atCenterOf(thing.root().anchor());
        player.moveTo(anchor.x + 1, anchor.y, anchor.z, 0, -90);
        return player;
    }

    private static void entriesParse(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        ActionSet set = actions(ACTIONS, problems);
        helper.assertTrue(problems.isEmpty(), "valid actions had problems: " + problems);
        ActionSpec toggle = set.get("toggle");
        helper.assertTrue(toggle != null && toggle.input().equals(Actions.USE) && toggle.when().isEmpty() && toggle.extras().entries().isEmpty(), "the shorthand should bind only an input");
        ActionSpec guarded = set.get("guarded");
        helper.assertTrue(guarded != null && guarded.input().equals(Actions.ATTACK) && guarded.when().equals(VALUE + ".lamp"), "the full form should read input and when");
        DataNode note = guarded.extra("note");
        helper.assertTrue(note != null && note.asString().equals("kept"), "an unknown key should be kept as extension data");
        TestPower power = guarded.extra(TestPower.class);
        helper.assertTrue(power != null && power.amount == 3, "the registered extension should read through its class");
        ActionSpec negated = set.get("negated");
        helper.assertTrue(negated != null && negated.input().isEmpty() && negated.extra(TestPower.class) == null, "an action without an input or extension should read");
        helper.assertTrue(set.boundTo(Actions.USE).size() == 1 && set.boundTo(Actions.ATTACK).size() == 1 && set.boundTo(Actions.USE_SNEAK).isEmpty(), "each input should find its own actions");
        List<String> bad = new ArrayList<>();
        actions("{\"a\": \"no_such_input\", \"b\": 3, \"c\": {\"when\": \"broken\"}}", bad);
        helper.assertTrue(bad.size() == 3, "an unknown input, a number entry and a malformed when should each be a problem: " + bad);
        Schema schema = new ActionSetSpec().describe(new SchemaContext(EmpiricCore.specs().context(Encoding.KEYED)));
        helper.assertTrue(schema instanceof Schema.MapOf map && map.value() instanceof Schema.Obj object && object.field("input") != null && object.field("when") != null && object.field(POWER) != null, "the schema should describe input, when and the extension: " + schema);
        DataNode modules = DataNode.object();
        DataNode entry = DataNode.object();
        entry.put("actions", node(ACTIONS));
        modules.put(Actions.MODULE.id(), entry);
        List<String> events = GraphSuggestions.events(modules, null);
        helper.assertTrue(events.contains("action:toggle") && events.contains("action:negated"), "graph suggestions should list the actions: " + events);
        helper.succeed();
    }

    private static void runFiresGraph(GameTestHelper helper) {
        Thing thing = place(helper).thing;
        BehaviorSystem.runWaves();
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.attach(thing);
        helper.assertTrue(Actions.run(null, thing, "toggle"), "running toggle should flip the lamp through the graph");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "running toggle should flip the lamp through the graph");
        BehaviorSystem.runWaves();
        helper.assertTrue(Actions.run(null, thing, "toggle"), "running it again should flip it back");
        BehaviorSystem.runWaves();
        helper.assertTrue(!module.lamp, "running it again should flip it back");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.actionsRun.equals(List.of("toggle", "toggle")), "the action event should come for each run: " + module.actionsRun);
        helper.assertTrue(!Actions.run(null, thing, "missing"), "an action the type lacks should not run");
        BehaviorSystem.runWaves();
        helper.succeed();
    }

    private static void whenAndCancel(GameTestHelper helper) {
        Thing thing = place(helper).thing;
        BehaviorSystem.runWaves();
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.attach(thing);
        helper.assertTrue(!Actions.run(null, thing, "guarded"), "guarded should not run while the lamp is off");
        BehaviorSystem.runWaves();
        helper.assertTrue(Actions.run(null, thing, "negated"), "negated should run while the lamp is off");
        BehaviorSystem.runWaves();
        module.lamp = true;
        helper.assertTrue(Actions.run(null, thing, "guarded"), "guarded should run once the lamp is on");
        BehaviorSystem.runWaves();
        helper.assertTrue(!Actions.run(null, thing, "negated"), "negated should not run while the lamp is on");
        BehaviorSystem.runWaves();
        module.lamp = false;
        module.cancelAction = true;
        int before = module.actionsRun.size();
        helper.assertTrue(!Actions.run(null, thing, "toggle") && !module.lamp, "a cancelled request should not fire the graph");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.actionsRun.size() == before, "a cancelled request should not fire the action event");
        helper.succeed();
    }

    private static void reachChecked(GameTestHelper helper) {
        Thing thing = place(helper).thing;
        BehaviorSystem.runWaves();
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.attach(thing);
        ServerPlayer player = playerBeside(helper, thing);
        Vec3 anchor = Vec3.atCenterOf(thing.root().anchor());
        player.setPos(anchor.x + 50, anchor.y, anchor.z);
        helper.assertTrue(!Actions.run(player, thing, "toggle") && !module.lamp, "a player 50 blocks away should not reach the action");
        BehaviorSystem.runWaves();
        player.setPos(anchor.x + 1, anchor.y, anchor.z);
        helper.assertTrue(Actions.run(player, thing, "toggle"), "a player beside the thing should run the action");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "a player beside the thing should run the action");
        BehaviorSystem.runWaves();
        helper.succeed();
    }

    private static void inputResolves(GameTestHelper helper) {
        Piece piece = place(helper);
        BehaviorSystem.runWaves();
        Thing thing = piece.thing;
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.attach(thing);
        helper.assertTrue(Actions.input(thing, Actions.USE).size() == 1 && Actions.input(thing, Actions.USE).getFirst().id().equals("toggle"), "use should resolve to toggle");
        helper.assertTrue(Actions.input(thing, Actions.ATTACK).getFirst().id().equals("guarded") && Actions.input(thing, Actions.ATTACK_SNEAK).isEmpty(), "attack should resolve to guarded");

        ServerPlayer player = TestPlayers.mock(helper);
        BlockPos host = helper.absolutePos(new BlockPos(1, 1, 1));
        player.moveTo(host.getX() + 0.125, host.getY() + 0.25 + 1 - player.getEyeHeight(), host.getZ() + 0.125, 0, 90);
        helper.assertTrue(Actions.aimed(player) == thing, "the player looking down at the part should aim at its thing, got " + Actions.aimed(player));
        ActionTarget aimed = Actions.input(player, Actions.USE);
        helper.assertTrue(aimed != null && aimed.thing() == thing && aimed.action().id().equals("toggle"), "use should resolve to the aimed thing's toggle");
        helper.assertTrue(Actions.input(player, Actions.ATTACK) == null, "attack should resolve to nothing while guarded's when is false");
        helper.assertTrue(Actions.trigger(player, Actions.USE), "triggering use should run toggle on the aimed thing");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "triggering use should run toggle on the aimed thing");

        player.moveTo(host.getX() + 0.5, host.getY() + 40, host.getZ() + 0.5, 0, -90);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ACTOR.item()));
        HeldThings.refresh(player);
        Thing held = HeldThings.get(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(held != null, "the hand should hold a live thing");
        EmpiricTestModules.ThingValue heldModule = EmpiricTestModules.THING_VALUE.attach(held);
        ActionTarget target = Actions.input(player, Actions.USE);
        helper.assertTrue(target != null && target.thing() == held, "use with nothing aimed should resolve to the held thing, got " + target);
        helper.assertTrue(Actions.trigger(player, Actions.USE), "triggering use should run toggle on the held thing");
        BehaviorSystem.runWaves();
        helper.assertTrue(heldModule.lamp, "triggering use should run toggle on the held thing");
        helper.assertTrue(!Actions.trigger(player, Actions.USE_SNEAK), "an input with no action should not be taken");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        HeldThings.refresh(player);
        helper.succeed();
    }

    // An action on a held thing queues its graph run for the server tick. Refreshing another player's hands must not
    // end this hand's thing before the run lands
    private static void heldActionLands(GameTestHelper helper) {
        ServerPlayer player = TestPlayers.mock(helper);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ACTOR.item()));
        HeldThings.refresh(player);
        Thing held = HeldThings.get(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(held != null, "the hand should hold a live thing");
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.attach(held);
        module.lamp = true;
        module.lamp = false;
        helper.assertTrue(Actions.run(player, held, "toggle"), "toggle should run on the held thing");
        // Another player's hands brought up to date in the same tick, as a mod does before reading them
        ServerPlayer other = TestPlayers.mock(helper);
        other.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ACTOR.item()));
        HeldThings.refresh(other);
        helper.runAfterDelay(3, () -> {
            Thing now = HeldThings.get(player, InteractionHand.MAIN_HAND);
            EmpiricTestModules.ThingValue current = now == null ? null : EmpiricTestModules.THING_VALUE.get(now);
            helper.assertTrue(now == held, "the hand should keep the same thing, was " + held + " now " + now);
            helper.assertTrue(current != null && current.lamp, "the graph should have turned the lamp on, " + (current == null ? "no module" : "lamp off"));
            helper.succeed();
        });
    }

    private static void controlRunsAction(GameTestHelper helper) {
        Thing thing = place(helper).thing;
        BehaviorSystem.runWaves();
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.attach(thing);
        ServerPlayer player = playerBeside(helper, thing);
        Vector2f none = new Vector2f();
        helper.assertTrue(ThingControls.apply(player, thing, "btn", ControlPhase.PRESS, none, none, 0), "pressing the button should be taken");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp && module.actionsRun.equals(List.of("toggle")), "pressing the button should run its action: " + module.actionsRun);
        ThingControls.apply(player, thing, "btn", ControlPhase.RELEASE, none, none, 0);
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp && module.actionsRun.size() == 1, "releasing the button should not run the action again");
        helper.succeed();
    }

    private static void buttonFiresEvent(GameTestHelper helper) {
        Piece piece = Parts.place(helper.getLevel(), new Spot(helper.absolutePos(new BlockPos(1, 1, 1)), 0, 0, 0), PRESSER, PRESSER.newStack());
        BehaviorSystem.runWaves();
        helper.assertTrue(piece != null, "the presser wasn't placed");
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.attach(piece.thing);
        ServerPlayer player = playerBeside(helper, piece.thing);
        Vector2f none = new Vector2f();
        helper.assertTrue(ThingControls.apply(player, piece.thing, "press", ControlPhase.PRESS, none, none, 0), "pressing a button with no field should fire its control event");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "pressing a button with no field should fire its control event");
        BehaviorSystem.runWaves();
        helper.succeed();
    }
}
