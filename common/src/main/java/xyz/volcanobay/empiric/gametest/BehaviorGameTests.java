package xyz.volcanobay.empiric.gametest;

import xyz.volcanobay.empiric.core.circuit.CircuitKinds;
import xyz.volcanobay.empiric.api.graph.BehaviorSystem;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.action.ActionSet;
import xyz.volcanobay.empiric.api.action.Actions;
import xyz.volcanobay.empiric.api.action.ActionsModule;
import xyz.volcanobay.empiric.api.event.ThingEvents;
import xyz.volcanobay.empiric.core.circuit.CompiledCircuit;
import xyz.volcanobay.empiric.api.graph.BehaviorModule;
import xyz.volcanobay.empiric.api.graph.BehaviorGraphModule;
import xyz.volcanobay.empiric.api.graph.FollowField;
import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.api.graph.Prediction;
import xyz.volcanobay.empiric.api.model.ModelStatesConfig;
import xyz.volcanobay.empiric.api.model.ModelStateEntry;
import xyz.volcanobay.empiric.api.model.ModelStates;
import xyz.volcanobay.empiric.api.model.ThingModelStates;
import xyz.volcanobay.empiric.api.oct.OctLevel;
import xyz.volcanobay.empiric.api.part.Piece;
import xyz.volcanobay.empiric.api.part.PartItem;
import xyz.volcanobay.empiric.api.part.PartOctEntity;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.PartTypes;
import xyz.volcanobay.empiric.api.part.Parts;
import xyz.volcanobay.empiric.api.part.Spot;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.api.part.module.Slots;
import xyz.volcanobay.empiric.api.prototype.ModuleChecks;
import xyz.volcanobay.empiric.api.thing.FieldRef;
import xyz.volcanobay.empiric.api.thing.ModuleFields;
import xyz.volcanobay.empiric.api.thing.Pose;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.Things;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.circuit.CircuitLink;
import xyz.volcanobay.empiric.core.circuit.CircuitNode;
import xyz.volcanobay.empiric.core.circuit.Circuit;
import xyz.volcanobay.empiric.data.JsonNodes;
import xyz.volcanobay.empiric.oct.FullOctBlockEntity;
import xyz.volcanobay.empiric.platform.Platform;
import xyz.volcanobay.empiric.platform.Registrar;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Behavior graphs on things, from compiling to running.
 */
final class BehaviorGameTests {

    private static final String VALUE = Empiric.MODID + ":test_thing_value";

    static PartType INVERTER;
    static PartType TOGGLER;
    static PartType OSCILLATOR;
    static PartType TIMER;
    static PartType TIMER_TICKING;
    static PartType EVENTS;
    static PartType MODEL;
    static PartType BARE;
    static PartType FOLLOW;
    static PartType FOLLOW_NUMBER;
    static PartType MODULO;
    static PartType SETTER;
    static PartType CONTEXT_PARENT;
    static PartType CONTEXT_CHILD;
    static PartType ROOT_OTHER;
    static PartType ROOT_NONE;
    static PartType HOLDER;
    static PartType EFFECTS;

    private BehaviorGameTests() {
    }

    static void bootstrap() {
        Registrar<Item> items = Platform.registrar(Registries.ITEM);
        Circuit inverter = new Circuit();
        CircuitNode in = inverter.add("field_in", 0, 0);
        in.set("field", VALUE + ".lamp");
        CircuitNode not = inverter.add("not", 100, 0);
        CircuitNode out = inverter.add("field_out", 200, 0);
        out.set("field", VALUE + ".value");
        inverter.connect(in.id, "value", not.id, "in");
        inverter.connect(not.id, "out", out.id, "in");
        INVERTER = register(items, "test_behavior_inverter", inverter);

        Circuit toggler = new Circuit();
        CircuitNode tap = toggler.add("event_in", 0, 0);
        tap.set("event", "action:tap");
        CircuitNode flip = toggler.add("flip", 100, 0);
        CircuitNode lamp = toggler.add("field_out", 200, 0);
        lamp.set("field", VALUE + ".lamp");
        toggler.connect(tap.id, "fired", flip.id, "toggle");
        toggler.connect(flip.id, "out", lamp.id, "in");
        TOGGLER = register(items, "test_behavior_toggler", toggler);

        Circuit oscillator = new Circuit();
        CircuitNode reads = oscillator.add("field_in", 0, 0);
        reads.set("field", VALUE + ".lamp");
        CircuitNode flips = oscillator.add("not", 100, 0);
        CircuitNode writes = oscillator.add("field_out", 200, 0);
        writes.set("field", VALUE + ".lamp");
        oscillator.connect(reads.id, "value", flips.id, "in");
        oscillator.connect(flips.id, "out", writes.id, "in");
        OSCILLATOR = register(items, "test_behavior_oscillator", oscillator);

        Circuit timer = new Circuit();
        CircuitNode go = timer.add("event_in", 0, 0);
        go.set("event", "go");
        CircuitNode delay = timer.add("delay", 100, 0);
        delay.set("ticks", 3);
        CircuitNode done = timer.add("field_out", 200, 0);
        done.set("field", VALUE + ".lamp");
        timer.connect(go.id, "fired", delay.id, "in");
        timer.connect(delay.id, "out", done.id, "in");
        TIMER = register(items, "test_behavior_timer", timer);
        Supplier<Item> timerTickingItem = items.register("test_behavior_timer_ticking", () -> new PartItem(() -> TIMER_TICKING, new Item.Properties()));
        TIMER_TICKING = PartTypes.register(PartType.builder(id("test_behavior_timer_ticking"), 4, 4, 4).item(timerTickingItem)
                .with(GraphBehaviors.GRAPH_MODULE, BehaviorGraphModule.of(timer)).with(PartModules.TICKS).build());

        Circuit events = new Circuit();
        CircuitNode first = events.add("event_in", 0, 0);
        first.set("event", "a");
        CircuitNode relay = events.add("event_out", 100, 0);
        relay.set("event", "b");
        CircuitNode second = events.add("event_in", 0, 60);
        second.set("event", "b");
        CircuitNode count = events.add("flip", 100, 60);
        CircuitNode result = events.add("field_out", 200, 60);
        result.set("field", VALUE + ".lamp");
        events.connect(first.id, "fired", relay.id, "in");
        events.connect(second.id, "fired", count.id, "toggle");
        events.connect(count.id, "out", result.id, "in");
        EVENTS = register(items, "test_behavior_events", events);

        Circuit model = new Circuit();
        CircuitNode lampIn = model.add("field_in", 0, 0);
        lampIn.set("field", VALUE + ".lamp");
        CircuitNode open = model.add("field_out", 100, 0);
        open.set("field", ModelStates.STATE_FIELD);
        model.connect(lampIn.id, "value", open.id, "in");
        MODEL = register(items, "test_behavior_model", model);

        Circuit follow = new Circuit();
        FollowField.add(follow, "empiric:switch.on", Map.of("true", "on", "false", "off"), "off", ModelStates.STATE_FIELD);
        FOLLOW = register(items, "test_behavior_follow", follow, "off", "on");

        Circuit followNumber = new Circuit();
        FollowField.add(followNumber, VALUE + ".value", Map.of("1", "on", "2", "dim"), "off", ModelStates.STATE_FIELD);
        FOLLOW_NUMBER = register(items, "test_behavior_follow_number", followNumber, "off", "on", "dim");

        Circuit modulo = new Circuit();
        CircuitNode moduloGo = modulo.add("event_in", 0, 0);
        moduloGo.set("event", "go");
        CircuitNode mod = modulo.add("mod", 100, 0);
        mod.set("a", -7);
        mod.set("b", 3);
        CircuitNode moduloSet = modulo.add("set_field", 200, 0);
        moduloSet.set("field", VALUE + ".value");
        modulo.connect(moduloGo.id, "fired", moduloSet.id, "when");
        modulo.connect(mod.id, "out", moduloSet.id, "value");
        MODULO = register(items, "test_behavior_modulo", modulo);

        Circuit setter = new Circuit();
        CircuitNode setterGo = setter.add("event_in", 0, 0);
        setterGo.set("event", "go");
        CircuitNode yes = setter.add("constant", 100, 0);
        yes.set("type", CircuitKinds.BOOL);
        yes.set("value", "true");
        CircuitNode setterSet = setter.add("set_field", 200, 0);
        setterSet.set("field", VALUE + ".lamp");
        setter.connect(setterGo.id, "fired", setterSet.id, "when");
        setter.connect(yes.id, "out", setterSet.id, "value");
        SETTER = register(items, "test_behavior_setter", setter);

        String parentId = Empiric.MODID + ":test_behavior_context_parent";
        String childId = Empiric.MODID + ":test_behavior_context_child";
        Circuit context = new Circuit();
        CircuitNode changed = context.add("event_in", 0, 0);
        changed.set("event", GraphBehaviors.PARENT_CHANGED);
        CircuitNode where = context.add("context", 0, 60);
        CircuitNode slotIs = context.add("compare", 100, 0);
        slotIs.set("b", "inner");
        CircuitNode parentIs = context.add("compare", 100, 60);
        parentIs.set("b", parentId);
        CircuitNode both = context.add("and", 200, 0);
        CircuitNode contextSet = context.add("set_field", 300, 0);
        contextSet.set("field", VALUE + ".lamp");
        context.connect(where.id, "slot", slotIs.id, "a");
        context.connect(where.id, "parent", parentIs.id, "a");
        context.connect(slotIs.id, "out", both.id, "a");
        context.connect(parentIs.id, "out", both.id, "b");
        context.connect(changed.id, "fired", contextSet.id, "when");
        context.connect(both.id, "out", contextSet.id, "value");
        CONTEXT_CHILD = register(items, "test_behavior_context_child", context);
        SlotSpec inner = new SlotSpec();
        inner.id = "inner";
        inner.accepts.add(childId);
        Slots innerSlots = new Slots();
        innerSlots.slots.add(inner);
        Supplier<Item> parentItem = items.register("test_behavior_context_parent", () -> new PartItem(() -> CONTEXT_PARENT, new Item.Properties()));
        CONTEXT_PARENT = PartTypes.register(PartType.builder(id("test_behavior_context_parent"), 8, 4, 8).item(parentItem).with(PartModules.SLOTS, innerSlots).build());

        ROOT_OTHER = register(items, "test_behavior_root_other", rootGraph("other"));
        ROOT_NONE = register(items, "test_behavior_root_none", rootGraph("none"));

        Circuit holder = new Circuit();
        CircuitNode holdUse = holder.add("event_in", 0, 0);
        holdUse.set("event", GraphBehaviors.actionEvent("holdme"));
        CircuitNode holding = holder.add("holding", 0, 60);
        holding.set("item", "minecraft:stick");
        CircuitNode holdSet = holder.add("set_field", 200, 0);
        holdSet.set("field", VALUE + ".lamp");
        holder.connect(holdUse.id, "fired", holdSet.id, "when");
        holder.connect(holding.id, "out", holdSet.id, "value");
        ActionSet holdActions = ActionGameTests.actions("{\"holdme\": \"use\"}");
        PartType[] holdHolder = new PartType[1];
        Supplier<Item> holdItem = items.register("test_behavior_holder", () -> new PartItem(() -> holdHolder[0], new Item.Properties()));
        holdHolder[0] = PartTypes.register(PartType.builder(id("test_behavior_holder"), 4, 4, 4).item(holdItem)
                .with(GraphBehaviors.GRAPH_MODULE, BehaviorGraphModule.of(holder)).with(Actions.MODULE, ActionsModule.of(holdActions)).build());
        HOLDER = holdHolder[0];

        Circuit effects = new Circuit();
        CircuitNode effectGo = effects.add("event_in", 0, 0);
        effectGo.set("event", "go");
        CircuitNode message = effects.add("message", 100, 0);
        message.set("text", "Value {" + VALUE + ".value} {nope}");
        CircuitNode sound = effects.add("play_sound", 100, 60);
        sound.set("sound", "minecraft:block.note_block.bell");
        CircuitNode effectYes = effects.add("constant", 100, 120);
        effectYes.set("type", CircuitKinds.BOOL);
        effectYes.set("value", "true");
        CircuitNode effectSet = effects.add("set_field", 200, 0);
        effectSet.set("field", VALUE + ".lamp");
        effects.connect(effectGo.id, "fired", message.id, "in");
        effects.connect(effectGo.id, "fired", sound.id, "in");
        effects.connect(effectGo.id, "fired", effectSet.id, "when");
        effects.connect(effectYes.id, "out", effectSet.id, "value");
        EFFECTS = register(items, "test_behavior_effects", effects);

        Supplier<Item> bareItem = items.register("test_behavior_bare", () -> new PartItem(() -> BARE, new Item.Properties()));
        BARE = PartTypes.register(PartType.builder(id("test_behavior_bare"), 4, 4, 4).item(bareItem).build());
    }

    private static Circuit rootGraph(String expected) {
        Circuit graph = new Circuit();
        CircuitNode go = graph.add("event_in", 0, 0);
        go.set("event", "go");
        CircuitNode where = graph.add("context", 0, 60);
        CircuitNode matches = graph.add("compare", 100, 0);
        matches.set("b", expected);
        CircuitNode set = graph.add("set_field", 200, 0);
        set.set("field", VALUE + ".lamp");
        graph.connect(where.id, "root", matches.id, "a");
        graph.connect(go.id, "fired", set.id, "when");
        graph.connect(matches.id, "out", set.id, "value");
        return graph;
    }

    // Each state name gets the item model empiric:item/test_<name>
    private static PartType register(Registrar<Item> items, String name, Circuit graph, String... states) {
        PartType[] holder = new PartType[1];
        Supplier<Item> item = items.register(name, () -> new PartItem(() -> holder[0], new Item.Properties()));
        PartType.Builder builder = PartType.builder(id(name), 4, 4, 4).item(item).with(GraphBehaviors.GRAPH_MODULE, BehaviorGraphModule.of(graph));
        if (states.length > 0) {
            ModelStatesConfig config = new ModelStatesConfig();
            for (String state : states) {
                ModelStateEntry entry = new ModelStateEntry();
                entry.name = state;
                entry.itemModel = "empiric:item/test_" + state;
                config.states.add(entry);
            }
            builder.with(ModelStatesConfig.TYPE, config);
        }
        holder[0] = PartTypes.register(builder.build());
        return holder[0];
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("behavior_compile_errors", BehaviorGameTests::compileErrors),
                test.apply("behavior_field_not_updates_in_tick", floored(BehaviorGameTests::fieldNot)),
                test.apply("behavior_flip_holds_across_save_load", floored(BehaviorGameTests::flipSaveLoad)),
                test.apply("behavior_delay_fires_after_ticks", floored(BehaviorGameTests::delayTicks)),
                test.apply("graph_ticks_once_with_and_without_trait", floored(BehaviorGameTests::graphTicksOnce)),
                test.apply("behavior_nothing_without_graph", floored(BehaviorGameTests::nothingWithoutGraph)),
                test.apply("behavior_drives_model_states", floored(BehaviorGameTests::modelStates)),
                test.apply("behavior_fire_and_event_out", floored(BehaviorGameTests::fireAndRelay)),
                test.apply("behavior_module_fields_events", floored(BehaviorGameTests::fieldEvents)),
                test.apply("behavior_prediction_holds_and_expires", BehaviorGameTests::predictionReconciles),
                test.apply("behavior_prediction_flip_overlay", floored(BehaviorGameTests::predictionFlip)),
                test.apply("behavior_prediction_delay_ticks", floored(BehaviorGameTests::predictionDelay)),
                test.apply("behavior_mod_node", floored(BehaviorGameTests::modNode)),
                test.apply("behavior_set_field_needs_pulse", floored(BehaviorGameTests::setFieldNeedsPulse)),
                test.apply("behavior_context_parent_and_slot", floored(BehaviorGameTests::contextParentAndSlot)),
                test.apply("behavior_context_root_kinds", floored(BehaviorGameTests::contextRootKinds)),
                test.apply("behavior_actor_holding", floored(BehaviorGameTests::actorHolding)),
                test.apply("behavior_effects_without_actor", floored(BehaviorGameTests::effectsWithoutActor)),
                test.apply("behavior_effect_settings_checked", BehaviorGameTests::effectSettingsChecked),
                test.apply("behavior_field_loop_stays_bounded", floored(BehaviorGameTests::fieldLoopBounded)));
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

    private static BlockPos host(GameTestHelper helper) {
        return helper.absolutePos(new BlockPos(1, 1, 1));
    }

    private static Piece place(GameTestHelper helper, PartType type) {
        Piece piece = Parts.place(helper.getLevel(), new Spot(host(helper), 0, 0, 0), type, type.newStack());
        BehaviorSystem.runWaves();
        helper.assertTrue(piece != null, type.id() + " wasn't placed");
        return piece;
    }

    private static EmpiricTestModules.ThingValue value(Thing thing) {
        return EmpiricTestModules.THING_VALUE.attach(thing);
    }

    private static List<String> problems(Circuit graph) {
        List<String> found = new ArrayList<>();
        CompiledCircuit compiled = GraphBehaviors.compile(graph, found);
        if (found.isEmpty() && compiled == null) {
            found.add("no graph and no problems");
        }
        return found;
    }

    private static boolean mentions(List<String> lines, String text) {
        for (String line : lines) {
            if (line.contains(text)) {
                return true;
            }
        }
        return false;
    }

    private static void compileErrors(GameTestHelper helper) {
        helper.assertTrue(problems(new Circuit()).isEmpty(), "an empty graph should compile");

        Circuit unknownType = new Circuit();
        unknownType.add("no_such_node", 0, 0);
        helper.assertTrue(mentions(problems(unknownType), "no such node type"), "an unknown node type should be reported, got " + problems(unknownType));

        Circuit badRef = new Circuit();
        badRef.add("field_in", 0, 0).set("field", VALUE + ".nope");
        helper.assertTrue(mentions(problems(badRef), "nope"), "a field the module lacks should be reported, got " + problems(badRef));

        Circuit noModule = new Circuit();
        noModule.add("field_out", 0, 0).set("field", "empiric:no_such_module.x");
        helper.assertTrue(mentions(problems(noModule), "no module type"), "a missing module type should be reported, got " + problems(noModule));

        Circuit malformed = new Circuit();
        malformed.add("field_in", 0, 0).set("field", "nodots");
        helper.assertTrue(mentions(problems(malformed), "module:id.field"), "a malformed reference should be reported, got " + problems(malformed));

        Circuit badOp = new Circuit();
        badOp.add("compare", 0, 0).set("op", "~");
        helper.assertTrue(mentions(problems(badOp), "op"), "a bad compare op should be reported, got " + problems(badOp));

        Circuit badPort = new Circuit();
        CircuitNode source = badPort.add("not", 0, 0);
        CircuitNode target = badPort.add("not", 0, 0);
        badPort.links.add(new CircuitLink(source.id, "nope", target.id, "in"));
        helper.assertTrue(mentions(problems(badPort), "no output nope"), "a link from a missing port should be reported, got " + problems(badPort));

        Circuit mismatch = new Circuit();
        CircuitNode tapIn = mismatch.add("event_in", 0, 0);
        tapIn.set("event", "x");
        CircuitNode gate = mismatch.add("not", 0, 0);
        mismatch.links.add(new CircuitLink(tapIn.id, "fired", gate.id, "in"));
        helper.assertTrue(mentions(problems(mismatch), "pulse output to a bool input"), "mismatched kinds should be reported, got " + problems(mismatch));

        Circuit loop = new Circuit();
        CircuitNode one = loop.add("not", 0, 0);
        CircuitNode two = loop.add("not", 0, 0);
        loop.connect(one.id, "out", two.id, "in");
        loop.connect(two.id, "out", one.id, "in");
        helper.assertTrue(mentions(problems(loop), "loop"), "a loop of plain nodes should be rejected, got " + problems(loop));

        Circuit memoryLoop = new Circuit();
        CircuitNode flip = memoryLoop.add("flip", 0, 0);
        CircuitNode invert = memoryLoop.add("not", 0, 0);
        CircuitNode pulse = memoryLoop.add("on_change", 0, 0);
        memoryLoop.connect(flip.id, "out", invert.id, "in");
        memoryLoop.connect(invert.id, "out", pulse.id, "in");
        memoryLoop.connect(pulse.id, "out", flip.id, "toggle");
        List<String> memory = problems(memoryLoop);
        helper.assertTrue(memory.isEmpty(), "a loop through a flip should compile, got " + memory);

        Circuit fieldLoop = new Circuit();
        CircuitNode loopIn = fieldLoop.add("field_in", 0, 0);
        loopIn.set("field", VALUE + ".lamp");
        CircuitNode loopNot = fieldLoop.add("not", 100, 0);
        CircuitNode loopOut = fieldLoop.add("field_out", 200, 0);
        loopOut.set("field", VALUE + ".lamp");
        fieldLoop.connect(loopIn.id, "value", loopNot.id, "in");
        fieldLoop.connect(loopNot.id, "out", loopOut.id, "in");
        helper.assertTrue(problems(fieldLoop).isEmpty(), "a graph that writes a field it reads compiles, since its runs are queued and budgeted, got " + problems(fieldLoop));

        CompiledCircuit compiled = GraphBehaviors.compile(memoryLoop, new ArrayList<>());
        helper.assertTrue(compiled != null && compiled.isStateful() && !GraphBehaviors.ticks(compiled), "a graph with a flip is stateful and doesn't tick");
        CompiledCircuit timer = GraphBehaviors.compiled(TIMER);
        helper.assertTrue(timer != null && GraphBehaviors.ticks(timer) && timer.isStateful(), "a graph with a delay should tick and be stateful");
        CompiledCircuit inverter = GraphBehaviors.compiled(INVERTER);
        helper.assertTrue(inverter != null && !inverter.isStateful() && !GraphBehaviors.ticks(inverter) && inverter.watched().contains(new FieldRef(VALUE, "lamp")), "an inverter graph is stateless and watches the lamp");

        DataNode modules = JsonNodes.toNode(JsonParser.parseString("{\"empiric:behavior\": {\"nodes\": [{\"id\": 1, \"type\": \"field_in\", \"values\": {\"field\": \"" + VALUE + ".nope\"}}]}}"));
        List<String> lines = ModuleChecks.run(modules);
        helper.assertTrue(mentions(lines, "nope") && mentions(lines, "empiric:behavior"), "a prototype's behavior module should report its problems, got " + lines);
        lines = ModuleChecks.run(JsonNodes.toNode(JsonParser.parseString("{\"empiric:behavior\": {\"ref\": \"empiric:no_such_graph\"}}")));
        helper.assertTrue(mentions(lines, "no behavior graph named"), "a missing graph reference should be reported, got " + lines);
        lines = ModuleChecks.run(JsonNodes.toNode(JsonParser.parseString("{\"empiric:solid\": {}}")));
        helper.assertTrue(lines.isEmpty(), "a prototype without the module has nothing to report");
        helper.succeed();
    }

    private static void fieldNot(GameTestHelper helper) {
        Thing thing = place(helper, INVERTER).thing;
        BehaviorSystem.runWaves();
        helper.assertTrue(BehaviorModule.TYPE.get(thing) != null, "a thing with a graph should get the runner");
        helper.assertTrue(BehaviorModule.TYPE.get(thing).states.isEmpty(), "a stateless graph should remember nothing");
        EmpiricTestModules.ThingValue module = value(thing);
        module.value = 5;
        ModuleFields.write(module, "lamp", true);
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp && module.value == 0, "lamp on should write 0, got " + module.value);
        ModuleFields.write(module, "lamp", false);
        BehaviorSystem.runWaves();
        helper.assertTrue(!module.lamp && module.value == 1, "lamp off should write 1, got " + module.value);
        module.lamp = true;
        helper.assertTrue(module.value == 1, "plain assignment shouldn't run the graph");
        ModuleFields.changed(module, "lamp", false);
        BehaviorSystem.runWaves();
        helper.assertTrue(module.value == 0, "changed() after an own edit should run the graph, got " + module.value);
        helper.succeed();
    }

    private static void flipSaveLoad(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos host = host(helper);
        Piece piece = place(helper, TOGGLER);
        BehaviorSystem.runWaves();
        Thing thing = piece.thing;
        EmpiricTestModules.ThingValue module = value(thing);
        helper.assertTrue(BehaviorModule.TYPE.get(thing) != null, "a graph with a flip should get the runner");
        GraphBehaviors.fire(thing, "action:tap");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "the first tap should turn the lamp on");
        GraphBehaviors.fire(thing, "action:tap");
        BehaviorSystem.runWaves();
        helper.assertTrue(!module.lamp, "the second tap should turn it off");
        GraphBehaviors.fire(thing, "action:tap");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "the third tap should turn it on again");
        helper.assertTrue("true".equals(BehaviorModule.TYPE.get(thing).states.get(stateKeyOfFlip())), "the flip should remember on, got " + BehaviorModule.TYPE.get(thing).states);
        PartOctEntity original = Parts.entity(OctLevel.get(level), host, piece.anchor());
        BlockState state = OctLevel.get(level).getOctState(host, piece.anchor());
        CompoundTag tag = new CompoundTag();
        original.saveAdditional(tag, level.registryAccess());
        original.unload();
        PartOctEntity loaded = new PartOctEntity(host, piece.anchor(), state);
        loaded.loadAdditional(tag, level.registryAccess());
        Thing restored = loaded.pieces().get(0).thing;
        loaded.setOwner((FullOctBlockEntity) level.getBlockEntity(host));
        loaded.onLoad();
        BehaviorSystem.runWaves();
        BehaviorModule memory = BehaviorModule.TYPE.get(restored);
        helper.assertTrue(memory != null && "true".equals(memory.states.get(stateKeyOfFlip())), "the flip should come back on, got " + (memory == null ? "no module" : memory.states));
        EmpiricTestModules.ThingValue back = EmpiricTestModules.THING_VALUE.get(restored);
        helper.assertTrue(back != null && back.lamp, "the lamp should come back on");
        GraphBehaviors.fire(restored, "action:tap");
        BehaviorSystem.runWaves();
        helper.assertTrue(!back.lamp && "false".equals(memory.states.get(stateKeyOfFlip())), "a tap after loading should flip from the saved state");
        loaded.unload();
        helper.succeed();
    }

    private static void fieldLoopBounded(GameTestHelper helper) {
        Thing thing = place(helper, OSCILLATOR).thing;
        EmpiricTestModules.ThingValue module = value(thing);
        ModuleFields.write(module, "lamp", true);
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "a graph that flips the field it reads should run once per wave, four times in a tick, and end on");
        helper.assertTrue(BehaviorSystem.hasPending(), "the loop should be left queued for the next tick instead of running on");
        helper.succeed();
    }

    private static String stateKeyOfFlip() {
        for (CircuitNode node : GraphBehaviors.GRAPH_MODULE.get(TOGGLER).nodes) {
            if (node.type.equals("flip")) {
                return String.valueOf(node.id);
            }
        }
        return "";
    }

    private static void delayTicks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos host = host(helper);
        Piece piece = place(helper, TIMER);
        BehaviorSystem.runWaves();
        helper.assertTrue(PartModules.TICKS.get(TIMER) == null, "the timer type shouldn't set the ticks type module itself");
        EmpiricTestModules.ThingValue module = value(piece.thing);
        PartOctEntity entity = Parts.entity(OctLevel.get(level), host, piece.anchor());
        entity.tick();
        BehaviorSystem.runWaves();
        helper.assertTrue(!module.lamp, "nothing should fire before the event");
        GraphBehaviors.fire(piece.thing, "go");
        BehaviorSystem.runWaves();
        helper.assertTrue(!module.lamp, "the delay shouldn't fire at once");
        entity.tick();
        BehaviorSystem.runWaves();
        entity.tick();
        BehaviorSystem.runWaves();
        helper.assertTrue(!module.lamp, "the delay shouldn't fire after two of three ticks");
        entity.tick();
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "the delay should fire on the third tick");
        module.lamp = false;
        entity.tick();
        BehaviorSystem.runWaves();
        helper.assertTrue(!module.lamp, "the delay should fire once");
        helper.succeed();
    }

    private static void graphTicksOnce(GameTestHelper helper) {
        helper.assertTrue(TIMER.ticks() && TIMER_TICKING.ticks() && !BARE.ticks(), "a type ticks with the type module or a graph that ticks");
        int[] fired = new int[2];
        PartType[] types = {TIMER, TIMER_TICKING};
        for (int i = 0; i < types.length; i++) {
            BlockPos host = helper.absolutePos(new BlockPos(1 + 2 * i, 1, 1));
            Piece piece = Parts.place(helper.getLevel(), new Spot(host, 0, 0, 0), types[i], types[i].newStack());
            BehaviorSystem.runWaves();
            helper.assertTrue(piece != null, types[i].id() + " wasn't placed");
            EmpiricTestModules.ThingValue module = value(piece.thing);
            PartOctEntity entity = Parts.entity(OctLevel.get(helper.getLevel()), host, piece.anchor());
            GraphBehaviors.fire(piece.thing, "go");
            BehaviorSystem.runWaves();
            for (int tick = 0; tick < 8; tick++) {
                entity.tick();
                BehaviorSystem.runWaves();
                if (module.lamp) {
                    fired[i]++;
                    module.lamp = false;
                }
            }
        }
        helper.assertTrue(fired[0] == 1 && fired[1] == 1, "the delay should fire once with and without the ticks type module, but fired " + fired[0] + " and " + fired[1]);
        helper.succeed();
    }

    private static void nothingWithoutGraph(GameTestHelper helper) {
        Thing thing = place(helper, BARE).thing;
        BehaviorSystem.runWaves();
        helper.assertTrue(BehaviorModule.TYPE.get(thing) == null, "a thing without a graph should get no behavior module");
        helper.assertTrue(!GraphBehaviors.hasGraph(thing) && GraphBehaviors.compiled(BARE) == null, "a type without the type module has no graph");
        EmpiricTestModules.ThingValue module = value(thing);
        GraphBehaviors.fire(thing, "action:tap");
        BehaviorSystem.runWaves();
        ModuleFields.write(module, "lamp", true);
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp && module.value == 0, "firing and writing should touch nothing else");
        helper.succeed();
    }

    private static void modelStates(GameTestHelper helper) {
        EmpiricCore.modules().subscribe(EmpiricTestModules.SUBSCRIBER, ThingModelStates.TYPE);
        Thing thing = place(helper, MODEL).thing;
        BehaviorSystem.runWaves();
        EmpiricTestModules.ThingValue module = value(thing);
        ThingModelStates states = ThingModelStates.TYPE.attach(thing);
        helper.assertTrue(states.state == 0, "the model starts at the first state");
        ModuleFields.write(module, "lamp", true);
        BehaviorSystem.runWaves();
        helper.assertTrue(states.state == 1, "a graph should pick the second state");
        ModuleFields.write(module, "lamp", false);
        BehaviorSystem.runWaves();
        helper.assertTrue(states.state == 0, "a graph should pick the first state again");
        helper.succeed();
    }

    private static void fireAndRelay(GameTestHelper helper) {
        Thing thing = place(helper, EVENTS).thing;
        BehaviorSystem.runWaves();
        EmpiricTestModules.ThingValue module = value(thing);
        GraphBehaviors.fire(thing, "a");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "event a should reach event b through event_out and flip the lamp on");
        GraphBehaviors.fire(thing, "a");
        BehaviorSystem.runWaves();
        helper.assertTrue(!module.lamp, "a second event a should flip it off");
        GraphBehaviors.fire(thing, "b");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "event b fired by code should flip it too");
        GraphBehaviors.fire(thing, "unrelated");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "an event no node names should change nothing");
        helper.succeed();
    }

    private static void fieldEvents(GameTestHelper helper) {
        Thing thing = place(helper, BARE).thing;
        BehaviorSystem.runWaves();
        EmpiricTestModules.ThingValue module = value(thing);
        helper.assertTrue(ModuleFields.kind(VALUE, "lamp").equals(CircuitKinds.BOOL) && ModuleFields.kind(VALUE, "value").equals(CircuitKinds.NUMBER) && ModuleFields.kind(VALUE, "used") == null, "the field kinds were wrong");
        FieldRef ref = FieldRef.parse(VALUE + ".level");
        helper.assertTrue(ref != null && ref.module().equals(VALUE) && ref.field().equals("level") && CircuitKinds.NUMBER.equals(ref.type()) && ref.problem() == null, "the reference should parse");
        helper.assertTrue(FieldRef.parse("nope") == null && FieldRef.parse(".x") == null && FieldRef.parse("a:b.") == null, "malformed references should not parse");
        helper.assertTrue(ref.write(thing, 0.5) && module.level == 0.5 && !ref.write(thing, 0.5), "a write reports whether the value changed");
        BehaviorSystem.runWaves();
        helper.assertTrue(Double.valueOf(0.5).equals(ref.read(thing)), "the reference should read the value back");
        helper.assertTrue(ModuleFields.write(module, "value", 2.6) && module.value == 3, "a number field should round");
        BehaviorSystem.runWaves();
        helper.assertTrue(ModuleFields.write(module, "lamp", 1.0) && module.lamp && Boolean.TRUE.equals(ModuleFields.read(module, "lamp")), "a number should set a boolean");
        BehaviorSystem.runWaves();
        helper.assertTrue(!ModuleFields.write(module, "missing", 1.0) && ModuleFields.read(module, "missing") == null, "an unknown field should be left alone");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.fieldChanges.size() == 3, "each real change should raise FieldChanged once, got " + module.fieldChanges.size());
        ThingEvents.FieldChanged last = module.fieldChanges.get(2);
        helper.assertTrue(last.thing() == thing && last.ref().equals(new FieldRef(VALUE, "lamp")) && Boolean.FALSE.equals(last.oldValue()) && Boolean.TRUE.equals(last.newValue()), "the event should carry the reference and both values");
        helper.succeed();
    }

    private static Thing withModules(PartType type) {
        Thing thing = new Thing(UUID.randomUUID(), type, type.newStack());
        EmpiricTestModules.THING_VALUE.attach(thing);
        BehaviorModule.TYPE.attach(thing);
        return thing;
    }

    private static void modNode(GameTestHelper helper) {
        Thing thing = place(helper, MODULO).thing;
        BehaviorSystem.runWaves();
        EmpiricTestModules.ThingValue module = value(thing);
        module.value = 9;
        GraphBehaviors.fire(thing, "go");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.value == 2, "-7 mod 3 should be 2, got " + module.value);
        helper.succeed();
    }

    private static void setFieldNeedsPulse(GameTestHelper helper) {
        Thing thing = place(helper, SETTER).thing;
        BehaviorSystem.runWaves();
        EmpiricTestModules.ThingValue module = value(thing);
        helper.assertTrue(!module.lamp, "the field should start off");
        GraphBehaviors.fire(thing, "unrelated");
        BehaviorSystem.runWaves();
        helper.assertTrue(!module.lamp, "an event no node names should write nothing");
        GraphBehaviors.fire(thing, "go");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "the pulse should write the value");
        helper.succeed();
    }

    private static void contextParentAndSlot(GameTestHelper helper) {
        Thing parent = place(helper, CONTEXT_PARENT).thing;
        BehaviorSystem.runWaves();
        Thing child = withModules(CONTEXT_CHILD);
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.get(child);
        helper.assertTrue(!module.lamp, "the child should start off");
        helper.assertTrue(Things.insert(parent, child, "inner", Pose.IDENTITY), "the child should go into the parent");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "parent_changed should run the graph, and context should give the parent and the slot");
        helper.succeed();
    }

    private static void contextRootKinds(GameTestHelper helper) {
        Thing placed = place(helper, ROOT_OTHER).thing;
        BehaviorSystem.runWaves();
        EmpiricTestModules.ThingValue module = value(placed);
        GraphBehaviors.fire(placed, "go");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "a thing in the world's oct should have the root kind other");
        Thing loose = withModules(ROOT_NONE);
        GraphBehaviors.fire(loose, "go");
        BehaviorSystem.runWaves();
        helper.assertTrue(EmpiricTestModules.THING_VALUE.get(loose).lamp, "a thing with no root should have the root kind none");
        helper.succeed();
    }

    private static void actorHolding(GameTestHelper helper) {
        Thing thing = place(helper, HOLDER).thing;
        BehaviorSystem.runWaves();
        EmpiricTestModules.ThingValue module = value(thing);
        ServerPlayer player = TestPlayers.mock(helper);
        Vec3 anchor = Vec3.atCenterOf(thing.root().anchor());
        player.moveTo(anchor.x + 1, anchor.y, anchor.z, 0, -90);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        helper.assertTrue(Actions.run(player, thing, "holdme"), "a player holding a stick should make holding true");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "a player holding a stick should make holding true");
        BehaviorSystem.runWaves();
        GraphBehaviors.fire(thing, GraphBehaviors.actionEvent("holdme"));
        BehaviorSystem.runWaves();
        helper.assertTrue(!module.lamp, "a run with no actor should make holding false");
        helper.assertTrue(Actions.run(player, thing, "holdme"), "the stick should make holding true again");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "the stick should make holding true again");
        BehaviorSystem.runWaves();
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.assertTrue(Actions.run(player, thing, "holdme"), "an empty hand should make holding false");
        BehaviorSystem.runWaves();
        helper.assertTrue(!module.lamp, "an empty hand should make holding false");
        BehaviorSystem.runWaves();
        helper.succeed();
    }

    private static void effectsWithoutActor(GameTestHelper helper) {
        helper.assertTrue(GraphBehaviors.compiled(EFFECTS) != null, "the graph with a message and a sound should compile");
        Thing thing = place(helper, EFFECTS).thing;
        BehaviorSystem.runWaves();
        EmpiricTestModules.ThingValue module = value(thing);
        GraphBehaviors.fire(thing, "go");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.lamp, "the graph should run to the end with no actor");
        helper.succeed();
    }

    private static void effectSettingsChecked(GameTestHelper helper) {
        Circuit message = new Circuit();
        message.add("message", 0, 0).set("to", "everyone");
        helper.assertTrue(mentions(problems(message), "actor, nearby or viewers"), "a bad recipient should be reported, got " + problems(message));

        Circuit sound = new Circuit();
        sound.add("play_sound", 0, 0);
        helper.assertTrue(mentions(problems(sound), "sound"), "a blank sound should be reported, got " + problems(sound));

        Circuit category = new Circuit();
        CircuitNode play = category.add("play_sound", 0, 0);
        play.set("sound", "minecraft:block.note_block.bell");
        play.set("source", "loud");
        helper.assertTrue(mentions(problems(category), "loud"), "an unknown sound category should be reported, got " + problems(category));

        Circuit holding = new Circuit();
        holding.add("holding", 0, 0);
        helper.assertTrue(mentions(problems(holding), "item"), "a blank item should be reported, got " + problems(holding));

        Circuit owner = new Circuit();
        CircuitNode read = owner.add("field_in", 0, 0);
        read.set("field", VALUE + ".lamp");
        read.set("of", "sibling");
        helper.assertTrue(mentions(problems(owner), "parent or top"), "a bad owner should be reported, got " + problems(owner));
        helper.succeed();
    }

    private static void predictionReconciles(GameTestHelper helper) {
        AtomicLong clock = new AtomicLong(1000);
        Prediction prediction = new Prediction(clock::get, () -> 40);
        FieldRef lamp = new FieldRef(VALUE, "lamp");
        prediction.guessField(lamp, Boolean.FALSE, Boolean.TRUE, true);
        helper.assertTrue(Boolean.TRUE.equals(prediction.syncedField(lamp, Boolean.FALSE)), "a stale sync before the deadline should keep the guess");
        clock.addAndGet(100);
        helper.assertTrue(Boolean.TRUE.equals(prediction.syncedField(lamp, Boolean.FALSE)) && prediction.hasField(lamp), "the guess should still be held at 100 ms");
        helper.assertTrue(prediction.syncedField(lamp, Boolean.TRUE) == null && !prediction.hasField(lamp), "a matching sync should end the guess");

        prediction.guessField(lamp, Boolean.FALSE, Boolean.TRUE, true);
        prediction.guessState("1", "true", true);
        clock.addAndGet(249);
        helper.assertTrue(Boolean.TRUE.equals(prediction.syncedField(lamp, Boolean.FALSE)), "the guess should be held just before the minimum window ends");
        clock.addAndGet(1);
        helper.assertTrue(prediction.syncedField(lamp, Boolean.FALSE) == null && !prediction.hasField(lamp), "the server should win after the deadline");
        helper.assertTrue(!prediction.hasState("1"), "node guesses should end with an unanswered field guess");

        Prediction slow = new Prediction(clock::get, () -> 5000);
        slow.guessField(lamp, Boolean.FALSE, Boolean.TRUE, true);
        clock.addAndGet(1499);
        helper.assertTrue(!slow.expire().any(), "the window should be capped at 1500 ms");
        clock.addAndGet(1);
        Prediction.Expiry expiry = slow.expire();
        helper.assertTrue(expiry.reverts().size() == 1 && Boolean.FALSE.equals(expiry.reverts().get(0).value()), "a guess nobody answered should revert to what the server last said");

        Prediction extended = new Prediction(clock::get, () -> 0);
        extended.guessState("1", "a", true);
        clock.addAndGet(200);
        extended.guessState("1", "b", true);
        clock.addAndGet(200);
        helper.assertTrue("b".equals(extended.state("1", "x")), "a newer guess should hold for its own window");
        extended.guessState("2", "a", true);
        clock.addAndGet(100);
        extended.guessState("2", "b", false);
        clock.addAndGet(150);
        helper.assertTrue(extended.syncedStates(Map.of("2", "zzz")) && !extended.hasState("2"), "a tick guess shouldn't extend its deadline, so it ends on the next state sync");
        helper.succeed();
    }

    private static void predictionFlip(GameTestHelper helper) {
        Thing thing = place(helper, TOGGLER).thing;
        BehaviorSystem.runWaves();
        EmpiricTestModules.ThingValue module = value(thing);
        BehaviorModule memory = BehaviorModule.TYPE.get(thing);
        BehaviorModule runner = BehaviorModule.TYPE.get(thing);
        helper.assertTrue(memory != null && runner != null, "the toggler should have a runner and a state module");
        Prediction prediction = new Prediction(System::currentTimeMillis, () -> 0);
        runner.simulate(prediction, "action:tap");
        helper.assertTrue(module.lamp, "a predicted tap should light the lamp at once");
        helper.assertTrue(memory.states.isEmpty() && prediction.hasStates(), "the saved state should stay empty while the flip is guessed");
        runner.simulate(prediction, "action:tap");
        helper.assertTrue(!module.lamp, "a second predicted tap should flip it back, reading the guess");
        runner.simulate(prediction, "action:tap");
        helper.assertTrue(module.lamp && memory.states.isEmpty(), "a third predicted tap should light it again");
        helper.assertTrue(!prediction.syncedStates(Map.of()), "a state sync that disagrees shouldn't end the guess");
        helper.assertTrue(prediction.hasStates(), "the guess should still be held");
        memory.states.put(stateKeyOfFlip(), "true");
        helper.assertTrue(prediction.syncedStates(memory.states) && !prediction.hasStates(), "a matching state sync should clear the guess");
        helper.assertTrue(prediction.guessedFields().contains(new FieldRef(VALUE, "lamp")), "the lamp write should have been guessed too");
        helper.succeed();
    }

    private static void predictionDelay(GameTestHelper helper) {
        Thing thing = place(helper, TIMER).thing;
        BehaviorSystem.runWaves();
        EmpiricTestModules.ThingValue module = value(thing);
        BehaviorModule memory = BehaviorModule.TYPE.get(thing);
        BehaviorModule runner = BehaviorModule.TYPE.get(thing);
        Prediction prediction = new Prediction(System::currentTimeMillis, () -> 0);
        runner.simulateTick(prediction);
        helper.assertTrue(!module.lamp, "a predicted tick with no guess should do nothing");
        runner.simulate(prediction, "go");
        helper.assertTrue(!module.lamp && prediction.hasStates(), "the delay should wait on the predicted state");
        runner.simulateTick(prediction);
        runner.simulateTick(prediction);
        helper.assertTrue(!module.lamp, "the delay shouldn't finish after two predicted ticks");
        runner.simulateTick(prediction);
        helper.assertTrue(module.lamp, "the delay should finish on the third predicted tick");
        helper.assertTrue(memory == null || memory.states.isEmpty(), "the saved state shouldn't change");
        helper.succeed();
    }
}
