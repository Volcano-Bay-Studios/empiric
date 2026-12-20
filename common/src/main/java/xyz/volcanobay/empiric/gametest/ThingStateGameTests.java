package xyz.volcanobay.empiric.gametest;

import xyz.volcanobay.empiric.core.circuit.CircuitKinds;
import xyz.volcanobay.empiric.api.graph.BehaviorSystem;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.content.DataSettings;
import xyz.volcanobay.empiric.api.model.ModelStates;
import xyz.volcanobay.empiric.api.model.ThingModelStates;
import xyz.volcanobay.empiric.api.part.PartStacking;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.PartTypes;
import xyz.volcanobay.empiric.api.part.Parts;
import xyz.volcanobay.empiric.api.part.Piece;
import xyz.volcanobay.empiric.api.part.Spot;
import xyz.volcanobay.empiric.api.thing.FieldRef;
import xyz.volcanobay.empiric.api.thing.ModuleFields;
import xyz.volcanobay.empiric.api.thing.SwitchModule;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.Things;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.registry.EmpiricDataComponents;

import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Stack to thing state, item stacking modes and the stock switch module.
 */
final class ThingStateGameTests {

    private static final FieldRef SWITCH_ON = new FieldRef("empiric:switch", "on");

    private ThingStateGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("thing_view_live_and_detached", floored(ThingStateGameTests::viewLiveAndDetached)),
                test.apply("thing_field_ref_reads_stack", floored(ThingStateGameTests::fieldRefReadsStack)),
                test.apply("thing_model_state_from_graph", floored(ThingStateGameTests::modelStateFromGraph)),
                test.apply("graph_map_node_and_state_names", floored(ThingStateGameTests::mapNodeAndStateNames)),
                test.apply("legacy_open_saved_value_loads", floored(ThingStateGameTests::legacyOpenSavedLoads)),
                test.apply("part_stacking_modes", ThingStateGameTests::stackingModes),
                test.apply("part_filled_box", ThingStateGameTests::filledBox),
                test.apply("switch_module_refuses_client_updates", floored(ThingStateGameTests::switchRefusesClients)));
    }

    private static Consumer<GameTestHelper> floored(Consumer<GameTestHelper> test) {
        return helper -> {
            for (int x = 0; x < 4; x++) {
                for (int z = 0; z < 4; z++) {
                    helper.getLevel().setBlock(helper.absolutePos(new BlockPos(x, 0, z)), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
            EmpiricCore.modules().subscribe(EmpiricTestModules.SUBSCRIBER, SwitchModule.TYPE);
            EmpiricCore.modules().subscribe(EmpiricTestModules.SUBSCRIBER, ThingModelStates.TYPE);
            test.accept(helper);
        };
    }

    private static PartType fillType() {
        return PartTypes.get(Empiric.id("test_data_part_fill"));
    }

    private static Thing place(GameTestHelper helper, PartType type) {
        Piece piece = Parts.place(helper.getLevel(), new Spot(helper.absolutePos(new BlockPos(1, 1, 1)), 0, 0, 0), type, type.newStack());
        BehaviorSystem.runWaves();
        helper.assertTrue(piece != null, type.id() + " wasn't placed");
        return piece.thing;
    }

    private static ItemStack carrying(PartType type, Thing thing) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", thing.id());
        ItemStack stack = type.newStack();
        stack.set(EmpiricDataComponents.THING.get(), tag);
        return stack;
    }

    private static void viewLiveAndDetached(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PartType type = fillType();
        helper.assertTrue(type != null, "the fill test prototype wasn't registered");
        Thing live = place(helper, type);
        BehaviorSystem.runWaves();
        SwitchModule module = SwitchModule.TYPE.attach(live);
        module.on = true;
        helper.assertTrue(Things.view(carrying(type, live), level) == live, "a stack carrying a live thing's id should view that thing");
        ItemStack packed = Things.pack(live);
        helper.assertTrue(packed.has(EmpiricDataComponents.THING.get()) && !live.isLive(), "packing should take the thing out of the world and into the stack");
        Thing view = Things.view(packed, level);
        helper.assertTrue(view != null && view != live && !view.isLive() && view.type() == type, "a stack of a thing that isn't live should view a detached copy");
        SwitchModule copy = SwitchModule.TYPE.get(view);
        helper.assertTrue(copy != null && copy.on && copy.enabled, "the copy should have the saved module values");
        helper.assertTrue(Things.view(packed, level) == view && Things.view(packed.copy(), null) == view, "the same state should give the cached copy");
        Things.invalidateViews();
        helper.assertTrue(Things.view(packed, level) != view, "invalidating should drop the cached copies");
        helper.assertTrue(Things.unpack(packed, Side.SERVER).pending() != null, "viewing shouldn't use up the stack's state");
        BehaviorSystem.runWaves();
        helper.assertTrue(Things.view(new ItemStack(Items.STONE), level) == null, "a stack of a plain item has no thing");
        Thing bare = Things.view(type.newStack(), level);
        helper.assertTrue(bare != null && !bare.isLive() && SwitchModule.TYPE.get(bare) == null, "a part stack with no state should give a thing with no modules");
        helper.succeed();
    }

    private static void fieldRefReadsStack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PartType type = fillType();
        Thing live = place(helper, type);
        BehaviorSystem.runWaves();
        SwitchModule.TYPE.attach(live).on = true;
        ItemStack carried = carrying(type, live);
        helper.assertTrue(Boolean.TRUE.equals(SWITCH_ON.read(carried, level)), "the live thing's value should be read through a stack that carries its id");
        helper.assertTrue(SWITCH_ON.read(carried, null) == null, "without a level the live thing isn't looked for and the bare state has no switch");
        ItemStack packed = Things.pack(live);
        helper.assertTrue(Boolean.TRUE.equals(SWITCH_ON.read(packed, level)) && Boolean.TRUE.equals(SWITCH_ON.read(packed, null)), "the saved value should be read from the stack");
        helper.assertTrue(new FieldRef("empiric:switch", "enabled").read(packed, level) == Boolean.TRUE, "a field left at its default should read too");
        helper.assertTrue(new FieldRef("empiric:switch", "missing").read(packed, level) == null, "an unknown field should read null");
        helper.assertTrue(SWITCH_ON.read(new ItemStack(Items.STONE), level) == null, "a plain item should read null");
        helper.succeed();
    }

    private static ThingModelStates stateModule(Thing thing) {
        ThingModelStates states = ThingModelStates.TYPE.get(thing);
        return states != null ? states : ThingModelStates.TYPE.attach(thing);
    }

    private static void modelStateFromGraph(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PartType type = BehaviorGameTests.FOLLOW;
        Thing live = place(helper, type);
        BehaviorSystem.runWaves();
        SwitchModule sw = SwitchModule.TYPE.attach(live);
        ThingModelStates states = stateModule(live);
        helper.assertTrue(ModelStates.activeState(live) == 0 && "off".equals(ModelStates.activeStateName(live)), "the first state shows before the graph has run");
        ModuleFields.write(sw, "on", true);
        BehaviorSystem.runWaves();
        helper.assertTrue(states.state == 1 && ModelStates.activeState(live) == 1 && "on".equals(ModelStates.activeStateName(live)), "the switch being on should show the on state");
        helper.assertTrue(Empiric.id("item/test_on").equals(ModelStates.itemModel(live)), "the item model should follow the state");
        ModuleFields.write(sw, "on", false);
        BehaviorSystem.runWaves();
        helper.assertTrue(states.state == 0 && ModelStates.activeState(live) == 0, "the switch being off should show the off state");
        ModuleFields.write(sw, "on", true);
        BehaviorSystem.runWaves();

        ItemStack packed = Things.pack(live);
        Thing view = Things.view(packed, level);
        helper.assertTrue(view != null && !view.isLive() && ThingModelStates.TYPE.get(view) != null, "the packed stack should view a copy with the model states");
        helper.assertTrue(ModelStates.activeState(view) == 1 && "on".equals(ModelStates.activeStateName(view)), "the copy should show the state the graph set");
        helper.assertTrue(Empiric.id("item/test_on").equals(ModelStates.itemModel(view)), "the copy should give the shown state's item model");
        Things.invalidateViews();
        Thing bare = Things.view(type.newStack(), level);
        helper.assertTrue(bare != null && ModelStates.activeState(bare) == 0 && Empiric.id("item/test_off").equals(ModelStates.itemModel(bare)), "a stack with no state shows the first state");
        helper.succeed();
    }

    private static void mapNodeAndStateNames(GameTestHelper helper) {
        Thing thing = place(helper, BehaviorGameTests.FOLLOW_NUMBER);
        BehaviorSystem.runWaves();
        EmpiricTestModules.ThingValue value = EmpiricTestModules.THING_VALUE.attach(thing);
        ThingModelStates states = stateModule(thing);
        ModuleFields.write(value, "value", 1.0);
        BehaviorSystem.runWaves();
        helper.assertTrue(states.state == 1, "the number 1 should map to on, got " + states.state);
        ModuleFields.write(value, "value", 2.0);
        BehaviorSystem.runWaves();
        helper.assertTrue(states.state == 2, "the number 2 should map to dim, got " + states.state);
        ModuleFields.write(value, "value", 5.0);
        BehaviorSystem.runWaves();
        helper.assertTrue(states.state == 0, "a number with no row should give the default, got " + states.state);
        ModuleFields.write(states, "state", "dim");
        BehaviorSystem.runWaves();
        helper.assertTrue(states.state == 2, "a state's name should set the state");
        ModuleFields.write(states, "state", "1");
        BehaviorSystem.runWaves();
        helper.assertTrue(states.state == 1, "a number as text should still set the state");
        ModuleFields.write(states, "state", "nothing");
        BehaviorSystem.runWaves();
        helper.assertTrue(states.state == 1, "a name no state has should change nothing");
        ModuleFields.write(states, "state", 2.0);
        BehaviorSystem.runWaves();
        helper.assertTrue(states.state == 2, "a number should set the state");
        helper.succeed();
    }

    @SuppressWarnings("removal")
    private static void legacyOpenSavedLoads(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PartType type = fillType();
        Thing live = place(helper, type);
        BehaviorSystem.runWaves();
        ThingModelStates states = stateModule(live);
        states.open = true;
        ItemStack packed = Things.pack(live);
        Piece restored = Parts.place(level, new Spot(helper.absolutePos(new BlockPos(3, 1, 3)), 0, 0, 0), type, packed);
        helper.assertTrue(restored != null, "the packed stack wasn't placed again");
        ThingModelStates loaded = ThingModelStates.TYPE.get(restored.thing);
        helper.assertTrue(loaded != null && loaded.state == 1 && !loaded.open, "a saved open should load as state 1");
        helper.succeed();
    }

    private static void stackingModes(GameTestHelper helper) {
        PartType fill = fillType();
        helper.assertTrue(fill != null && fill.fills(), "the fill prototype should read fill");
        helper.assertTrue(new ItemStack(fill.item()).getMaxStackSize() == 16, "the fill prototype should stack to its host.item.stack");
        helper.assertTrue(PartStacking.height(fill, 1) == 3 && PartStacking.height(fill, 2) == 6 && PartStacking.height(fill, 5) == 15, "a fill part should be a layer of its height per item");
        helper.assertTrue(PartStacking.height(fill, 16) == 15 && PartStacking.layers(fill, 16) == 5, "a fill part should stop at the layers that fit in 16 pixels");
        helper.assertTrue(PartStacking.size(fill, 3).equals(6, 9, 6), "the size should be the part's width and depth with the stack's height");
        PartType fixed = PartTypes.get(Empiric.id("test_data_part"));
        helper.assertTrue(!fixed.fills() && PartStacking.height(fixed, 8) == 3 && PartStacking.layers(fixed, 8) == 1, "a part that doesn't fill keeps its size");
        helper.assertTrue(new ItemStack(fixed.item()).getMaxStackSize() == 8, "a part should stack to its host.item.stack");
        helper.assertValueEqual(settings("stacking", "none", 32).stack(), 1, "a legacy none item stacks to 1");
        helper.assertValueEqual(settings("stacking", "fill", 32).stack(), 32, "a legacy fill item stacks to its max");
        helper.assertTrue(settings("stacking", "fill", 32).fill(), "legacy stacking fill still reads as fill");
        helper.assertTrue(!settings("stacking", "none", 32).fill() && !settings("stacking", "fixed", 32).fill(), "the other legacy modes don't fill");
        helper.assertTrue(!settings(null, null, 32).fill(), "an item fills only when asked");
        helper.assertTrue(settings(DataSettings.FILL, true, 32).fill(), "fill true reads as fill");
        PartType plain = PartType.builder(Empiric.id("test_stacking_plain"), 4, 4, 4).build();
        helper.assertTrue(PartStacking.height(plain, 9) == 4, "a part that doesn't fill keeps its height");
        helper.succeed();
    }

    private static void filledBox(GameTestHelper helper) {
        PartType fill = fillType();
        Piece piece = new Piece(UUID.randomUUID(), fill, 0, 0, 0, 0, 0f, new ItemStack(fill.item()));
        helper.assertTrue(piece.box().maxY == 3 && piece.thing.boxHeight() == 3, "a single filled part should be its base height");
        piece.thing.setCount(3);
        helper.assertTrue(piece.height() == 9 && piece.box().maxY == 9 && piece.bodyBox().maxY == 9, "a filled part of 3 should have a box 3 times its height");
        helper.assertTrue(piece.shapes().get(0).maxY == 9, "its shape should follow the box");
        helper.assertTrue(piece.hitBoxes().get(0).bounds().maxY == 9, "its hit boxes should follow the box");
        helper.assertTrue(Parts.cells(piece).contains(0), "a filled part should still take its first octant");
        piece.thing.setCount(16);
        helper.assertTrue(piece.box().maxY == 15, "a big stack should stop at the layers that fit in 16 pixels");
        PartType fixed = PartTypes.get(Empiric.id("test_data_part"));
        Piece plain = new Piece(UUID.randomUUID(), fixed, 0, 0, 0, 0, 0f, new ItemStack(fixed.item()));
        plain.thing.setCount(3);
        helper.assertTrue(plain.box().maxY == 3, "a part that doesn't fill keeps its box");
        helper.succeed();
    }

    private static DataSettings settings(String key, Object value, int stack) {
        JsonObject item = new JsonObject();
        item.addProperty(DataSettings.STACK, stack);
        if (value instanceof String text) {
            item.addProperty(key, text);
        } else if (value instanceof Boolean flag) {
            item.addProperty(key, flag);
        }
        JsonObject host = new JsonObject();
        host.add(DataSettings.ITEM, item);
        return new DataSettings(Empiric.id("test_stacking_settings"), host);
    }

    private static void switchRefusesClients(GameTestHelper helper) {
        PartType type = fillType();
        Thing thing = place(helper, type);
        BehaviorSystem.runWaves();
        SwitchModule module = SwitchModule.TYPE.attach(thing);
        helper.assertTrue(!module.on && module.enabled, "a new switch should be off and enabled");
        for (int index = 0; index < module.spec().synced().length; index++) {
            helper.assertTrue(!module.spec().isClientMutable(index), "a client shouldn't be able to set the switch");
        }
        helper.assertTrue(CircuitKinds.BOOL.equals(SWITCH_ON.type()) && SWITCH_ON.problem() == null, "empiric:switch.on should be a usable boolean field");
        helper.assertTrue(SWITCH_ON.write(thing, true) && module.on && Boolean.TRUE.equals(SWITCH_ON.read(thing)), "the server side can write the field");
        BehaviorSystem.runWaves();
        helper.succeed();
    }
}
