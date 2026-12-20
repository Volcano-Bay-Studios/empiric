package xyz.volcanobay.empiric.gametest;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelData;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelSerializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import xyz.volcanobay.empiric.api.event.ThingEvents;
import xyz.volcanobay.empiric.api.module.HolderModuleType;
import xyz.volcanobay.empiric.api.part.Parts;
import xyz.volcanobay.empiric.api.part.Piece;
import xyz.volcanobay.empiric.api.part.Spot;
import xyz.volcanobay.empiric.api.thing.BlockThings;
import xyz.volcanobay.empiric.api.thing.Pose;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.Things;
import java.util.UUID;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.OutdoorWake;
import xyz.volcanobay.empiric.api.atmosphere.flow.RoomField;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.attachment.SubLevelAttachment;
import xyz.volcanobay.empiric.api.attachment.SubLevelSplit;
import xyz.volcanobay.empiric.api.behavior.SplitBehavior;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.move.SubLevelSpace;
import xyz.volcanobay.empiric.api.oct.OctLevel;
import xyz.volcanobay.empiric.api.oct.OctPos;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.ModuleSystem;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.EntityDragSystem;
import xyz.volcanobay.empiric.system.FlowSystem;
import xyz.volcanobay.empiric.system.OutdoorWakeSystem;
import xyz.volcanobay.empiric.system.RoomFlowSystem;
import xyz.volcanobay.empiric.system.TemperatureSystem;
import xyz.volcanobay.empiric.system.WorldModuleSystem;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Sub-level attachment tests. Registered only when Sable is installed.
 */
final class SableGameTests {

    static HolderModuleType<Hull, SubLevelAttachment, SubLevel> HULL;
    static HolderModuleType<Cargo, SubLevelAttachment, SubLevel> CARGO;
    static HolderModuleType<Flag, SubLevelAttachment, SubLevel> FLAG;

    private SableGameTests() {
    }

    static void register(ModuleSystem modules) {
        HULL = modules.register(SubLevelAttachment.KIND.builder(Empiric.id("test_hull"), Hull.class, Hull::new).build());
        modules.subscribe(EmpiricTestModules.SUBSCRIBER, HULL);
        CARGO = modules.register(SubLevelAttachment.KIND.builder(Empiric.id("test_cargo"), Cargo.class, Cargo::new).build());
        modules.subscribe(EmpiricTestModules.SUBSCRIBER, CARGO);
        FLAG = modules.register(SubLevelAttachment.KIND.builder(Empiric.id("test_flag"), Flag.class, Flag::new).build());
        modules.subscribe(EmpiricTestModules.SUBSCRIBER, FLAG);
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("sub_level_module", SableGameTests::subLevelModule),
                test.apply("sub_level_split", SableGameTests::subLevelSplit),
                test.apply("sub_level_split_carries", helper -> helper.runAfterDelay(5, () -> splitCarries(helper))),
                test.apply("sub_level_assembly_carries", helper -> helper.runAfterDelay(5, () -> assemblyCarries(helper))),
                test.apply("sub_level_assembly_keeps_things", helper -> helper.runAfterDelay(5, () -> assemblyKeepsThings(helper))),
                test.apply("sub_level_assemble_helper", helper -> helper.runAfterDelay(5, () -> assembleHelper(helper))));
    }

    /**
     * Tests that run outdoor flow, which every test in the level shares.
     */
    static List<TestFunction> isolatedTests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("sub_level_exhaust_reaches_world", SableGameTests::exhaustReachesWorld),
                test.apply("sub_level_cabin_wind_pushes_riders", SableGameTests::cabinWind));
    }

    private static void subLevelModule(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        helper.assertTrue(container != null, "level has no sub-level container");
        ServerSubLevel subLevel = spawn(container, helper.absoluteVec(new Vec3(1.5, 4.5, 1.5)));
        SubLevelAttachment attachment = SubLevelAttachment.of(subLevel);
        helper.assertTrue(attachment.isActive(), "new sub-level isn't active");
        helper.assertTrue(attachment.side() == Side.SERVER, "sub-level attachment isn't on the server");

        HULL.attach(subLevel).integrity = 42;
        boolean[] seen = {false};
        SubLevelAttachment.TYPE.forEachLoaded(Side.SERVER, loaded -> seen[0] |= loaded == attachment);
        helper.assertTrue(seen[0], "sub-level isn't listed as loaded");
        helper.assertTrue(SubLevelAttachment.find(level, subLevel.getUniqueId()) == attachment, "sub-level isn't found by its id");

        SubLevelData data = SubLevelSerializer.toData(subLevel, List.of());
        CompoundTag userData = subLevel.getUserDataTag();
        helper.assertTrue(userData != null && userData.contains(WorldModuleSystem.TAG), "serializing didn't write the modules to the user data");

        Hull before = HULL.get(subLevel);
        container.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
        helper.assertTrue(!attachment.isActive(), "removed sub-level is still active");
        helper.assertTrue(HULL.get(attachment) == null && before.detached, "removing the sub-level didn't detach its modules");

        ServerSubLevel loaded = SubLevelSerializer.fullyLoad(level, SubLevelSerializer.fromData(data.fullTag()));
        helper.assertTrue(loaded != null && loaded != subLevel, "sub-level didn't load back");
        Hull restored = HULL.get(loaded);
        helper.assertTrue(restored != null && restored.integrity == 42, "loaded sub-level lost its module: " + restored);

        container.removeSubLevel(loaded, SubLevelRemovalReason.REMOVED);
        helper.succeed();
    }

    /**
     * Waits for Sable to finish clearing plots that other tests freed this tick, since the new sub-level may reuse one.
     */
    private static void subLevelSplit(GameTestHelper helper) {
        helper.runAfterDelay(5, () -> splitSubLevel(helper));
    }

    private static void splitSubLevel(GameTestHelper helper) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(helper.getLevel());
        helper.assertTrue(container != null, "level has no sub-level container");
        ServerSubLevel subLevel = spawn(container, helper.absoluteVec(new Vec3(1.5, 4.5, 1.5)));
        LevelPlot plot = subLevel.getPlot();
        BlockState stone = Blocks.STONE.defaultBlockState();
        for (int x = 1; x <= 4; x++) {
            plot.getEmbeddedLevelAccessor().setBlock(new BlockPos(x, 0, 0), stone, 3);
        }
        Hull hull = HULL.attach(subLevel);
        hull.integrity = 40;
        CARGO.attach(subLevel).load = 7;
        FLAG.attach(subLevel).color = 3;

        helper.runAfterDelay(2, () -> plot.getEmbeddedLevelAccessor().setBlock(new BlockPos(2, 0, 0), Blocks.AIR.defaultBlockState(), 3));
        helper.succeedWhen(() -> {
            SubLevelSplit split = hull.split;
            helper.assertTrue(split != null, "the sub-level didn't split");
            helper.assertTrue(split.from().subLevel() == subLevel, "split came from the wrong sub-level");
            BlockPos center = plot.getCenterBlock();
            helper.assertTrue(split.blocks().size() == 2 && split.moved(center.offset(3, 0, 0)) && split.moved(center.offset(4, 0, 0)), "wrong blocks moved: " + split.blocks());
            ServerSubLevel into = (ServerSubLevel) split.into().subLevel();
            helper.assertTrue(into.getLevel().getBlockState(split.newPos(center.offset(4, 0, 0))).is(Blocks.STONE), "newPos doesn't point at the moved block");

            Hull copy = HULL.get(into);
            helper.assertTrue(copy != null && copy != hull, "hull wasn't copied");
            helper.assertTrue(copy.integrity + hull.integrity == 40 && copy.integrity > 0 && hull.integrity > 0, "hull integrity wasn't divided: " + hull + " / " + copy);
            Cargo cargo = CARGO.get(into);
            helper.assertTrue(cargo != null && cargo.load == 7 && CARGO.get(subLevel) == null, "cargo didn't move");
            helper.assertTrue(FLAG.get(subLevel) != null && FLAG.get(into) == null, "module without SplitBehavior didn't stay");

            container.removeSubLevel(into, SubLevelRemovalReason.REMOVED);
            container.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
        });
    }

    private static void splitCarries(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        helper.assertTrue(container != null, "level has no sub-level container");
        ServerSubLevel subLevel = spawn(container, helper.absoluteVec(new Vec3(1.5, 4.5, 1.5)));
        LevelPlot plot = subLevel.getPlot();
        BlockPos center = plot.getCenterBlock();
        BlockState stone = Blocks.STONE.defaultBlockState();
        for (int x = 1; x <= 3; x++) {
            plot.getEmbeddedLevelAccessor().setBlock(new BlockPos(x, 0, 0), stone, 3);
        }
        for (BlockPos local : BlockPos.betweenClosed(4, -1, -1, 6, 1, 1)) {
            if (!local.equals(new BlockPos(5, 0, 0))) {
                plot.getEmbeddedLevelAccessor().setBlock(local, stone, 3);
            }
        }
        BlockPos marked = center.offset(6, 1, 1);
        BlockPos hot = center.offset(6, -1, -1);
        OctPos oct = new OctPos(center.offset(7, 0, 0), 0);
        OctPos inside = new OctPos(center.offset(5, 0, 0), 0);
        OctLevel.get(level).setOctState(oct.pos(), oct.octant(), EmpiricTestBlocks.PIPE.get().defaultBlockState());
        Hull hull = HULL.attach(subLevel);

        helper.runAfterDelay(2, () -> {
            EmpiricTestModules.MARKER.attach(level, marked).ticks = 1000;
            EmpiricTestModules.OCT_MARKER.attach(level, oct).label = "carried";
            for (int octant = 0; octant < 8; octant++) {
                TemperatureSystem.setKelvin(level, new OctPos(hot, octant), 450);
            }
            AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(inside);
            helper.assertTrue(room != null && !room.isWorldAtmosphere(), "the shell didn't seal a room");
            room.getVolume().addChemical(carbonDioxide(helper), 20, Volume.State.GAS);
            room.markDirty();
            plot.getEmbeddedLevelAccessor().setBlock(new BlockPos(3, 0, 0), Blocks.AIR.defaultBlockState(), 3);
        });
        helper.succeedWhen(() -> {
            SubLevelSplit split = hull.split;
            helper.assertTrue(split != null, "the sub-level didn't split");
            helper.assertTrue(split.moved(marked) && split.moved(oct.pos()), "the shell didn't move: " + split.blocks().size() + " blocks");
            EmpiricTestModules.Marker marker = EmpiricTestModules.MARKER.get(level, split.newPos(marked));
            helper.assertTrue(marker != null && marker.ticks >= 1000, "the block module didn't move: " + marker);
            helper.assertTrue(EmpiricTestModules.MARKER.get(level, marked) == null, "the block module stayed behind");
            EmpiricTestModules.OctMarker octMarker = EmpiricTestModules.OCT_MARKER.get(level, new OctPos(split.newPos(oct.pos()), oct.octant()));
            helper.assertTrue(octMarker != null && octMarker.label.equals("carried"), "the oct module didn't move: " + octMarker);
            double kelvin = TemperatureSystem.kelvin(level, new OctPos(split.newPos(hot), 0));
            helper.assertTrue(kelvin > 400, "the heat didn't move, the block is at " + kelvin + " K");
            AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(new OctPos(split.newPos(inside.pos()), inside.octant()));
            helper.assertTrue(room != null && !room.isWorldAtmosphere(), "the moved shell holds no room");
            double carbon = room.getVolume().getChemicalAmount(carbonDioxide(helper), Volume.State.GAS);
            helper.assertTrue(carbon > 19, "the room's gas didn't move, it holds " + carbon + " mol of carbon dioxide");

            container.removeSubLevel(split.into().subLevel(), SubLevelRemovalReason.REMOVED);
            container.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
        });
    }

    /**
     * A sealed 3³ shell of world blocks with gas inside, a block module, a hot block and an oct beside it, assembled into
     * a sub-level, takes all of them along to its plot.
     */
    private static void assemblyCarries(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        helper.assertTrue(container != null, "level has no sub-level container");
        BlockPos anchor = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockState stone = Blocks.STONE.defaultBlockState();
        List<BlockPos> blocks = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(anchor, anchor.offset(2, 2, 2))) {
            if (!pos.equals(anchor.offset(1, 1, 1))) {
                level.setBlock(pos, stone, 3);
                blocks.add(pos.immutable());
            }
        }
        BlockPos marked = anchor.offset(2, 2, 2);
        BlockPos hot = anchor.offset(2, 0, 0);
        OctPos oct = new OctPos(anchor.offset(3, 1, 1), 0);
        OctPos inside = new OctPos(anchor.offset(1, 1, 1), 0);
        OctLevel.get(level).setOctState(oct.pos(), oct.octant(), EmpiricTestBlocks.PIPE.get().defaultBlockState());
        blocks.add(oct.pos());
        ServerSubLevel[] assembled = {null};

        helper.runAfterDelay(2, () -> {
            EmpiricTestModules.MARKER.attach(level, marked).ticks = 1000;
            EmpiricTestModules.OCT_MARKER.attach(level, oct).label = "carried";
            for (int octant = 0; octant < 8; octant++) {
                TemperatureSystem.setKelvin(level, new OctPos(hot, octant), 450);
            }
            AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(inside);
            helper.assertTrue(room != null && !room.isWorldAtmosphere(), "the shell didn't seal a room");
            room.getVolume().addChemical(carbonDioxide(helper), 20, Volume.State.GAS);
            room.markDirty();
            assembled[0] = SubLevelAssemblyHelper.assembleBlocks(level, anchor, blocks, BoundingBox3i.from(blocks).expand(1, 1, 1));
        });
        helper.succeedWhen(() -> {
            ServerSubLevel subLevel = assembled[0];
            helper.assertTrue(subLevel != null, "the blocks weren't assembled");
            BlockPos target = subLevel.getPlot().getCenterBlock();
            Function<BlockPos, BlockPos> moved = pos -> target.offset(pos.subtract(anchor));
            helper.assertTrue(level.getBlockState(moved.apply(marked)).is(Blocks.STONE), "the shell isn't where the carry looks for it");
            EmpiricTestModules.Marker marker = EmpiricTestModules.MARKER.get(level, moved.apply(marked));
            helper.assertTrue(marker != null && marker.ticks >= 1000, "the block module didn't move: " + marker);
            helper.assertTrue(EmpiricTestModules.MARKER.get(level, marked) == null, "the block module stayed behind");
            EmpiricTestModules.OctMarker octMarker = EmpiricTestModules.OCT_MARKER.get(level, new OctPos(moved.apply(oct.pos()), oct.octant()));
            helper.assertTrue(octMarker != null && octMarker.label.equals("carried"), "the oct module didn't move: " + octMarker);
            double kelvin = TemperatureSystem.kelvin(level, new OctPos(moved.apply(hot), 0));
            helper.assertTrue(kelvin > 400, "the heat didn't move, the block is at " + kelvin + " K");
            AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(new OctPos(moved.apply(inside.pos()), inside.octant()));
            helper.assertTrue(room != null && !room.isWorldAtmosphere(), "the assembled shell holds no room");
            double carbon = room.getVolume().getChemicalAmount(carbonDioxide(helper), Volume.State.GAS);
            helper.assertTrue(carbon > 19, "the room's gas didn't move, it holds " + carbon + " mol of carbon dioxide");

            container.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
        });
    }

    /**
     * A sub-level turned a quarter turn about y blows hot exhaust east out of its plot. The exhaust makes an outdoor wake
     * at the sub-level's place in the world, blowing north there, and none in the plot.
     */
    /**
     * A floor mount with a canister on its seat, both with modules, assembled into a sub-level keeps the same ids, its
     * state and its child, drops nothing, and its ports hear that they moved.
     */
    private static void assemblyKeepsThings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        helper.assertTrue(container != null, "level has no sub-level container");
        BlockPos floor = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos host = floor.above();
        level.setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
        Piece mount = Parts.place(level, new Spot(host, 0, 0, 0), ThingGameTests.PORT_MOUNT, ThingGameTests.PORT_MOUNT.newStack());
        helper.assertTrue(mount != null, "the mount wasn't placed");
        Thing canister = new Thing(UUID.randomUUID(), ThingGameTests.PORT_CANISTER, ThingGameTests.PORT_CANISTER.newStack());
        EmpiricTestModules.THING_VALUE.attach(canister).value = 7;
        helper.assertTrue(Things.insert(mount.thing, canister, "seat", Pose.IDENTITY), "the canister should go on the seat");
        EmpiricTestModules.THING_VALUE.attach(mount.thing).value = 3;
        Thing old = mount.thing;
        BlockPos blockPos = floor.east();
        level.setBlock(blockPos, EmpiricTestBlocks.THING_BLOCK.get().defaultBlockState(), 3);
        Thing block = BlockThings.find(level, blockPos);
        helper.assertTrue(block != null, "the thing block isn't a thing");
        EmpiricTestModules.THING_VALUE.attach(block).value = 9;
        Thing blockCanister = new Thing(UUID.randomUUID(), ThingGameTests.PORT_CANISTER, ThingGameTests.PORT_CANISTER.newStack());
        helper.assertTrue(Things.insert(block, blockCanister, "seat", Pose.IDENTITY), "the canister should go on the block's seat");
        List<BlockPos> blocks = List.of(floor, host, blockPos);
        ServerSubLevel subLevel = SubLevelAssemblyHelper.assembleBlocks(level, host, blocks, BoundingBox3i.from(blocks).expand(1, 1, 1));
        helper.assertTrue(subLevel != null, "the blocks weren't assembled");
        helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(host).inflate(3)).isEmpty(), "the old block dropped its parts");
        helper.assertTrue(!old.isLive(), "the thing left behind is still live");
        helper.succeedWhen(() -> {
            Thing moved = Things.find(level, old.id());
            helper.assertTrue(moved != null && moved != old && moved.isLive(), "the mount didn't arrive with its id: " + moved);
            helper.assertTrue(moved.root() != null && moved.root().anchor().equals(subLevel.getPlot().getCenterBlock()), "the mount isn't in the plot");
            helper.assertTrue(EmpiricTestModules.THING_VALUE.get(moved).value == 3, "the mount's module lost its state");
            Thing child = moved.children().size() == 1 ? moved.children().getFirst() : null;
            helper.assertTrue(child != null && child.id().equals(canister.id()) && "seat".equals(child.slot()), "the canister didn't stay on the seat");
            EmpiricTestModules.ThingValue value = EmpiricTestModules.THING_VALUE.get(child);
            helper.assertTrue(value.value == 7 && Things.find(level, canister.id()) == child, "the canister lost its state or id");
            helper.assertTrue(value.portCauses.contains(ThingEvents.PortsMoved.Cause.MOVED), "the canister's ports weren't told they moved: " + value.portCauses);
            BlockPos movedBlock = subLevel.getPlot().getCenterBlock().offset(blockPos.subtract(host));
            Thing arrived = BlockThings.find(level, movedBlock);
            helper.assertTrue(arrived != null && arrived.id().equals(block.id()) && arrived.isLive(), "the block's thing didn't arrive with its id: " + arrived);
            helper.assertTrue(EmpiricTestModules.THING_VALUE.get(arrived).value == 9, "the block's module lost its state");
            helper.assertTrue(arrived.children().size() == 1 && arrived.children().getFirst().id().equals(blockCanister.id()), "the block's canister didn't come along");
            container.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
        });
    }

    private static void assembleHelper(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        helper.assertTrue(container != null, "level has no sub-level container");
        BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlock(pos, EmpiricTestBlocks.THING_BLOCK.get().defaultBlockState(), 3);
        Thing block = BlockThings.find(level, pos);
        helper.assertTrue(block != null, "the thing block isn't a thing");
        EmpiricTestModules.THING_VALUE.attach(block).value = 2;
        ServerSubLevel subLevel = BlockThings.assemble(level, pos);
        helper.assertTrue(subLevel != null, "the block wasn't assembled");
        helper.succeedWhen(() -> {
            Thing arrived = BlockThings.find(level, subLevel.getPlot().getCenterBlock());
            helper.assertTrue(arrived != null && arrived.id().equals(block.id()) && arrived.isLive(), "the thing didn't arrive with its id: " + arrived);
            helper.assertTrue(EmpiricTestModules.THING_VALUE.get(arrived).value == 2, "the thing's module lost its state");
            container.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
        });
    }

    private static void exhaustReachesWorld(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        FlowGameTests.flowing(helper, min, min, () -> {
            ServerLevel level = helper.getLevel();
            ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
            helper.assertTrue(container != null, "level has no sub-level container");
            Pose3d pose = new Pose3d();
            Vec3 at = Vec3.atCenterOf(min.offset(8, 6, 8));
            pose.position().set(at.x, at.y, at.z);
            pose.orientation().rotateY(Math.PI / 2);
            ServerSubLevel subLevel = (ServerSubLevel) container.allocateNewSubLevel(pose);
            try {
                LevelPlot plot = subLevel.getPlot();
                plot.newEmptyChunk(plot.getCenterChunk());
                plot.getEmbeddedLevelAccessor().setBlock(BlockPos.ZERO, Blocks.STONE.defaultBlockState(), 3);
                subLevel.updateLastPose();
                OctPos nozzle = new OctPos(plot.getCenterBlock().offset(1, 0, 0), 0);
                OctPos world = SubLevelSpace.toWorld(level, nozzle);
                helper.assertTrue(world != null && world.pos().distSqr(BlockPos.containing(at)) < 9, "the nozzle maps to " + world + ", not near the sub-level at " + at);
                for (int tick = 0; tick < 40; tick++) {
                    RoomFlowSystem.blow(level, nozzle, Direction.EAST, 10);
                    RoomFlowSystem.heat(level, nozzle, 20000);
                    AtmosphereSystem.ATMOSPHERE.get(level).flush();
                    RoomFlowSystem.tick(level);
                    OutdoorWakeSystem.awaitBuilds(level);
                }
                helper.assertTrue(OutdoorWakeSystem.at(level, nozzle) == null, "the exhaust made a wake in the plot");
                OutdoorWake wake = OutdoorWakeSystem.at(level, world);
                helper.assertTrue(wake != null && wake.field() != null, "the exhaust made no wake in the world at " + world);
                RoomField field = wake.field();
                int cell = field.cellAt(world.getLongX(), world.getLongY(), world.getLongZ());
                helper.assertTrue(cell >= 0, "the wake doesn't cover the exhaust");
                double[] wind = field.wind();
                double east = wind[cell * 3];
                double south = wind[cell * 3 + 2];
                helper.assertTrue(south < -1 && Math.abs(south) > Math.abs(east), "the exhaust of a sub-level turned to face north blows (" + east + ", " + south + ") m/s in x and z");
                double hottest = 0;
                for (int i = 0; i < field.cellCount(); i++) {
                    hottest = Math.max(hottest, field.temperature(i));
                }
                helper.assertTrue(hottest > wake.ambientKelvin() + 1, "the exhaust didn't warm the world's air, hottest is " + hottest + " K");
            } finally {
                container.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
            }
        });
    }

    /**
     * Wind in a sealed cabin of a sub-level turned a quarter turn about y pushes a zombie standing in the cabin, which
     * Sable keeps at its place in the world, the way the wind blows there. The wind blows east in the plot, so north in
     * the world.
     */
    private static void cabinWind(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        helper.assertTrue(container != null, "level has no sub-level container");
        Pose3d pose = new Pose3d();
        Vec3 at = helper.absoluteVec(new Vec3(8.5, 8.5, 8.5));
        pose.position().set(at.x, at.y, at.z);
        pose.orientation().rotateY(Math.PI / 2);
        ServerSubLevel subLevel = (ServerSubLevel) container.allocateNewSubLevel(pose);
        LevelPlot plot = subLevel.getPlot();
        plot.newEmptyChunk(plot.getCenterChunk());
        BlockState stone = Blocks.STONE.defaultBlockState();
        for (BlockPos local : BlockPos.betweenClosed(0, 0, 0, 8, 5, 8)) {
            boolean wall = local.getX() % 8 == 0 || local.getZ() % 8 == 0 || local.getY() % 5 == 0;
            plot.getEmbeddedLevelAccessor().setBlock(local, wall ? stone : Blocks.AIR.defaultBlockState(), 3);
        }
        subLevel.updateLastPose();
        BlockPos center = plot.getCenterBlock();
        BlockPos corner = FlowGameTests.base(helper);
        helper.runAfterDelay(2, () -> FlowGameTests.flowing(helper, corner, corner, () -> {
            OctPos fan = new OctPos(center.offset(2, 1, 4), 0);
            AtmosphereNetwork cabin = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(fan);
            helper.assertTrue(cabin != null && !cabin.isWorldAtmosphere(), "the cabin didn't seal a room");
            SubLevelSpace.Frame frame = SubLevelSpace.frame(level, center);
            helper.assertTrue(frame != null, "the cabin's plot has no frame");
            Vector3d feet = frame.toWorld(new Vector3d(center.getX() + 4.5, center.getY() + 1, center.getZ() + 4.5));
            Zombie zombie = EntityType.ZOMBIE.create(level);
            helper.assertTrue(zombie != null, "couldn't make a zombie");
            zombie.setNoAi(true);
            zombie.moveTo(feet.x, feet.y, feet.z, 0, 0);
            level.addFreshEntity(zombie);
            EmpiricCore.modules().subscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.ENTITY_DRAG);
            try {
                for (int tick = 0; tick < 40; tick++) {
                    RoomFlowSystem.blow(level, fan, Direction.EAST, 10);
                    AtmosphereSystem.ATMOSPHERE.get(level).flush();
                    RoomFlowSystem.tick(level);
                    EntityDragSystem.tick(level);
                }
                Vec3 motion = zombie.getDeltaMovement();
                helper.assertTrue(-motion.z * 20 > 0.1 && Math.abs(motion.z) > Math.abs(motion.x), "the cabin's wind pushed the zombie at " + motion.scale(20) + " m/s, not north");
            } finally {
                EmpiricCore.modules().unsubscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.ENTITY_DRAG);
                zombie.discard();
                container.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
            }
        }));
    }

    private static Chemical carbonDioxide(GameTestHelper helper) {
        Chemical chemical = ChemicalRegistry.getChemical("empiric:carbon_dioxide");
        helper.assertTrue(chemical != null, "the chemistry registry didn't load carbon dioxide");
        return chemical;
    }

    private static ServerSubLevel spawn(ServerSubLevelContainer container, Vec3 position) {
        Pose3d pose = new Pose3d();
        pose.position().set(position.x, position.y, position.z);
        ServerSubLevel subLevel = (ServerSubLevel) container.allocateNewSubLevel(pose);
        LevelPlot plot = subLevel.getPlot();
        plot.newEmptyChunk(plot.getCenterChunk());
        plot.getEmbeddedLevelAccessor().setBlock(BlockPos.ZERO, Blocks.STONE.defaultBlockState(), 3);
        subLevel.updateLastPose();
        return subLevel;
    }

    public static class Hull extends Module<SubLevelAttachment> implements SplitBehavior {

        @Data
        public int integrity;

        boolean detached;
        SubLevelSplit split;

        @Override
        public void onSplit(SubLevelSplit split) {
            this.split = split;
            Hull copy = split.copy(this);
            copy.integrity = Math.max(1, (int) Math.round(integrity * split.massFraction()));
            integrity -= copy.integrity;
        }

        @Override
        protected void onDetach() {
            detached = true;
        }

        @Override
        public String toString() {
            return "Hull[" + integrity + "]";
        }
    }

    public static class Flag extends Module<SubLevelAttachment> {

        @Data
        public int color;
    }

    public static class Cargo extends Module<SubLevelAttachment> implements SplitBehavior {

        @Data
        public int load;

        @Override
        public void onSplit(SubLevelSplit split) {
            split.move(this);
        }
    }
}
