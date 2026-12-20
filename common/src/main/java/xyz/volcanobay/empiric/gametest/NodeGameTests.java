package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.graph.BehaviorModule;
import xyz.volcanobay.empiric.api.graph.BehaviorSystem;
import xyz.volcanobay.empiric.api.graph.BehaviorGraphModule;
import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.api.graph.MathNodes;
import xyz.volcanobay.empiric.api.graph.ThingNodes;
import xyz.volcanobay.empiric.api.part.PartItem;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.PartTypes;
import xyz.volcanobay.empiric.api.part.Parts;
import xyz.volcanobay.empiric.api.part.Piece;
import xyz.volcanobay.empiric.api.part.Spot;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.api.part.module.Slots;
import xyz.volcanobay.empiric.api.thing.Pose;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingProjectile;
import xyz.volcanobay.empiric.api.thing.Things;
import xyz.volcanobay.empiric.core.circuit.Circuit;
import xyz.volcanobay.empiric.core.circuit.CircuitNode;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.platform.Platform;
import xyz.volcanobay.empiric.platform.Registrar;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class NodeGameTests {

    private static final String VALUE = Empiric.MODID + ":test_thing_value";

    private static PartType LENGTH;
    private static PartType LAMP;
    private static PartType BULLET;
    private static PartType GUN;
    private static int lightNode;

    private NodeGameTests() {
    }

    static void bootstrap() {
        Registrar<Item> items = Platform.registrar(Registries.ITEM);
        Circuit graph = new Circuit();
        CircuitNode go = graph.add("event_in", 0, 0);
        go.set("event", "go");
        CircuitNode vector = graph.add("vector", 0, 60);
        vector.set("x", 3);
        vector.set("y", 4);
        vector.set("z", 0);
        CircuitNode length = graph.add("length", 100, 60);
        CircuitNode set = graph.add("set_field", 200, 0);
        set.set("field", VALUE + ".value");
        graph.connect(vector.id, "out", length.id, "value");
        graph.connect(go.id, "fired", set.id, "when");
        graph.connect(length.id, "out", set.id, "value");
        PartType[] holder = new PartType[1];
        Supplier<Item> item = items.register("test_verb_length", () -> new PartItem(() -> holder[0], new Item.Properties()));
        holder[0] = PartTypes.register(PartType.builder(id("test_verb_length"), 4, 4, 4).item(item).with(GraphBehaviors.GRAPH_MODULE, BehaviorGraphModule.of(graph)).build());
        LENGTH = holder[0];

        Circuit lamp = new Circuit();
        CircuitNode flash = lamp.add("event_in", 0, 0);
        flash.set("event", "flash");
        CircuitNode light = lamp.add("light", 100, 0);
        light.set("lifetime", 1);
        CircuitNode lit = lamp.add("set_field", 200, 0);
        lit.set("field", VALUE + ".value");
        lit.set("value", 1);
        lamp.connect(flash.id, "fired", light.id, "in");
        lamp.connect(light.id, "then", lit.id, "when");
        lightNode = light.id;
        PartType[] lampHolder = new PartType[1];
        Supplier<Item> lampItem = items.register("test_node_lamp", () -> new PartItem(() -> lampHolder[0], new Item.Properties()));
        lampHolder[0] = PartTypes.register(PartType.builder(id("test_node_lamp"), 4, 4, 4).item(lampItem).with(GraphBehaviors.GRAPH_MODULE, BehaviorGraphModule.of(lamp)).build());
        LAMP = lampHolder[0];

        Circuit bullet = new Circuit();
        CircuitNode hit = bullet.add("event_in", 0, 0);
        hit.set("event", ThingProjectile.HIT);
        CircuitNode target = bullet.add("get", 100, 60);
        target.set("field", "entity");
        CircuitNode hurt = bullet.add("hurt", 200, 0);
        hurt.set("amount", 4);
        bullet.connect(hit.id, "data", target.id, "record");
        bullet.connect(hit.id, "fired", hurt.id, "in");
        bullet.connect(target.id, "out", hurt.id, "target");
        BULLET = part(items, "test_node_bullet", bullet);

        Circuit gun = new Circuit();
        CircuitNode fire = gun.add("event_in", 0, 0);
        fire.set("event", "fire");
        CircuitNode self = gun.add("self", 0, 60);
        CircuitNode position = gun.add("position_of", 100, 60);
        CircuitNode up = gun.add("vector", 100, 120);
        up.set("x", 0);
        up.set("y", 1);
        up.set("z", 0);
        CircuitNode muzzle = gun.add("add", 200, 60);
        CircuitNode speed = gun.add("vector", 200, 120);
        speed.set("x", 0);
        speed.set("y", 0);
        speed.set("z", 0.5);
        CircuitNode shoot = gun.add("shoot", 300, 0);
        shoot.set("prototype", BULLET.id().toString());
        gun.connect(self.id, "out", position.id, "thing");
        gun.connect(position.id, "out", muzzle.id, "a");
        gun.connect(up.id, "out", muzzle.id, "b");
        gun.connect(fire.id, "fired", shoot.id, "in");
        gun.connect(muzzle.id, "out", shoot.id, "at");
        gun.connect(speed.id, "out", shoot.id, "velocity");
        GUN = part(items, "test_node_gun", gun);
    }

    private static PartType part(Registrar<Item> items, String name, Circuit graph) {
        PartType[] holder = new PartType[1];
        Supplier<Item> item = items.register(name, () -> new PartItem(() -> holder[0], new Item.Properties()));
        holder[0] = PartTypes.register(PartType.builder(id(name), 4, 4, 4).item(item).with(GraphBehaviors.GRAPH_MODULE, BehaviorGraphModule.of(graph)).build());
        return holder[0];
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("node_math_from_java", NodeGameTests::mathFromJava),
                test.apply("node_graph_runs_math", floored(NodeGameTests::graphRunsMath)),
                test.apply("node_take_top_and_insert", NodeGameTests::takeTopAndInsert),
                test.apply("node_light_counts_pulses", floored(NodeGameTests::lightCountsPulses)),
                test.apply("node_projectile_hits_and_hurts", floored(NodeGameTests::projectileHitsAndHurts)),
                test.apply("node_shoot_from_graph", floored(NodeGameTests::shootFromGraph)));
    }

    private static void mathFromJava(GameTestHelper helper) {
        helper.assertTrue(MathNodes.length(MathNodes.vector(3, 4, 0)) == 5, "a 3, 4, 0 vector should be 5 long");
        helper.assertTrue(Double.valueOf(5).equals(MathNodes.add(2.0, 3.0)) && Double.valueOf(6).equals(MathNodes.mul("2", 3.0)), "numbers, and text that is a number, should add and multiply as numbers");
        helper.assertTrue(near((Vec3) MathNodes.add(new Vec3(1, 2, 3), 1.0), new Vec3(2, 3, 4)) && near((Vec3) MathNodes.mul(new Vec3(1, 2, 3), 2.0), new Vec3(2, 4, 6)), "a number should count for every component of a vector");
        helper.assertTrue(near((Vec3) MathNodes.mul(new Matrix4d().translation(1, 0, 0), new Vec3(0, 1, 0)), new Vec3(1, 1, 0)), "a frame times a vector should move the vector by the frame");
        helper.assertTrue(near((Vec3) MathNodes.lerp(Vec3.ZERO, new Vec3(2, 0, 0), 0.5), new Vec3(1, 0, 0)) && Double.valueOf(1).equals(MathNodes.clamp(4.0, null, null)), "lerp and clamp should work on vectors and numbers");
        Matrix4d frame = MathNodes.lookAt(new Vec3(1, 2, 3), new Vec3(4, 2, 9));
        helper.assertTrue(near(MathNodes.position(frame), new Vec3(1, 2, 3)), "the frame should sit at its start");
        Vec3 forward = MathNodes.forward(MathNodes.lookAt(Vec3.ZERO, new Vec3(0, 0, 5)));
        helper.assertTrue(near(forward, new Vec3(0, 0, 1)), "looking down z should face +z, got " + forward);
        Vec3 toward = MathNodes.forward(frame);
        helper.assertTrue(near(toward, new Vec3(3, 0, 6).normalize()), "the frame should face its target, got " + toward);
        Vec3 local = new Vec3(0.5, -1, 2);
        Vec3 back = MathNodes.toLocal(frame, MathNodes.toWorld(frame, local));
        helper.assertTrue(near(back, local), "a point should survive to_world and to_local, got " + back);
        helper.assertTrue(MathNodes.length(null) == 0 && near(MathNodes.forward(null), new Vec3(0, 0, 1)), "missing inputs should count as zero and the identity");
        helper.succeed();
    }

    private static void graphRunsMath(GameTestHelper helper) {
        Piece piece = Parts.place(helper.getLevel(), new Spot(helper.absolutePos(new BlockPos(1, 1, 1)), 0, 0, 0), LENGTH, LENGTH.newStack());
        helper.assertTrue(piece != null, "the part wasn't placed");
        BehaviorSystem.runWaves();
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.attach(piece.thing);
        GraphBehaviors.fire(piece.thing, "go");
        BehaviorSystem.runWaves();
        helper.assertTrue(module.value == 5, "the length of 3, 4, 0 should be 5, got " + module.value);
        helper.succeed();
    }

    // Clients draw the light. The server keeps a count of pulses that syncs to them, and passes the pulse on
    private static void lightCountsPulses(GameTestHelper helper) {
        Piece piece = Parts.place(helper.getLevel(), new Spot(helper.absolutePos(new BlockPos(1, 1, 1)), 0, 0, 0), LAMP, LAMP.newStack());
        helper.assertTrue(piece != null, "the part wasn't placed");
        BehaviorSystem.runWaves();
        helper.assertTrue(GraphBehaviors.compiled(LAMP).hasFramers(), "a graph with a light should have a frame pass");
        EmpiricTestModules.ThingValue module = EmpiricTestModules.THING_VALUE.attach(piece.thing);
        BehaviorModule behavior = BehaviorModule.TYPE.get(piece.thing);
        String key = String.valueOf(lightNode);
        helper.assertTrue(behavior.states.get(key) == null, "the light shouldn't have been lit yet");
        GraphBehaviors.fire(piece.thing, "flash");
        BehaviorSystem.runWaves();
        helper.assertTrue("1".equals(behavior.states.get(key)) && module.value == 1, "one pulse should count 1 and pass on, got " + behavior.states.get(key) + " and " + module.value);
        GraphBehaviors.fire(piece.thing, "flash");
        BehaviorSystem.runWaves();
        helper.assertTrue("2".equals(behavior.states.get(key)), "a second pulse should count 2, got " + behavior.states.get(key));
        helper.succeed();
    }

    // The bullet's own graph reads what it hit from the hit event's data and hurts it. Then the projectile and bullet end
    private static void projectileHitsAndHurts(GameTestHelper helper) {
        Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 1, 3));
        Thing bullet = Things.unpack(BULLET.newStack(), Side.SERVER);
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1.4, 0.5));
        ThingProjectile projectile = ThingProjectile.shoot(helper.getLevel(), bullet, at, new Vec3(0, 0, 0.5), 0, null);
        helper.assertTrue(projectile != null && projectile.thing() == bullet, "the bullet should fly in a projectile");
        helper.succeedWhen(() -> {
            helper.assertTrue(pig.getHealth() < pig.getMaxHealth(), "the pig should be hurt, health " + pig.getHealth());
            helper.assertTrue(projectile.isRemoved() && !bullet.isLive(), "the projectile and bullet should end after the hit");
        });
    }

    private static void shootFromGraph(GameTestHelper helper) {
        Piece piece = Parts.place(helper.getLevel(), new Spot(helper.absolutePos(new BlockPos(1, 1, 1)), 0, 0, 0), GUN, GUN.newStack());
        helper.assertTrue(piece != null, "the gun wasn't placed");
        BehaviorSystem.runWaves();
        GraphBehaviors.fire(piece.thing, "fire");
        BehaviorSystem.runWaves();
        AABB around = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(6);
        List<ThingProjectile> shots = helper.getLevel().getEntities(ThingProjectile.TYPE.get(), around, shot -> shot.thing() != null && shot.thing().type() == BULLET);
        helper.assertTrue(shots.size() == 1, "firing should shoot one bullet, got " + shots.size());
        helper.assertTrue(shots.getFirst().getDeltaMovement().z > 0.4, "the bullet should fly along +z");
        helper.succeed();
    }

    private static void takeTopAndInsert(GameTestHelper helper) {
        SlotSpec stack = new SlotSpec();
        stack.id = "stack";
        stack.accepts.add(Empiric.MODID + ":test_thing_card");
        stack.capacity = 3;
        stack.stack = true;
        Slots slots = new Slots();
        slots.slots.add(stack);
        PartType holder = PartType.builder(id("test_verb_holder"), 12, 12, 12).with(PartModules.SLOTS, slots).build();
        Thing parent = new Thing(UUID.randomUUID(), holder, holder.newStack());
        List<Thing> cards = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Thing card = new Thing(UUID.randomUUID(), ThingGameTests.CARD, ThingGameTests.CARD.newStack());
            helper.assertTrue(Things.insert(parent, card, "stack", Pose.IDENTITY), "card " + i + " should go in");
            cards.add(card);
        }
        helper.assertTrue(ThingNodes.socket_child(parent, "stack") == cards.get(2), "the last card should be the top");
        Thing top = ThingNodes.take_top(parent, "stack", null);
        helper.assertTrue(top == cards.get(2) && top.parent() == null && parent.children("stack").size() == 2, "take_top should remove and return the top card");
        helper.assertTrue(ThingNodes.socket_child(parent, "stack") == cards.get(1), "the next card should be the top now");
        ThingNodes.insert(parent, "stack", top, null);
        helper.assertTrue(top.parent() == parent && ThingNodes.socket_child(parent, "stack") == top && parent.children("stack").size() == 3, "insert should put the card back on top");
        helper.assertTrue(ThingNodes.take_top(parent, "missing", null) == null, "an empty socket should give none");
        helper.succeed();
    }

    private static boolean near(Vec3 a, Vec3 b) {
        return a.distanceTo(b) < 1.0E-6;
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
}
