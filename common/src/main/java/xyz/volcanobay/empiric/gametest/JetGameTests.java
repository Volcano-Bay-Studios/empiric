package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.JetSource;
import xyz.volcanobay.empiric.api.atmosphere.flow.RoomField;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.ModuleType;
import xyz.volcanobay.empiric.system.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Jets put their gas in front of a wall and never behind it, bend along a ramp, add exactly the gas they carry, drive a
 * room's gas and push the entities in front of them.
 */
final class JetGameTests {

    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final Vec3 EAST = new Vec3(1, 0, 0);

    private JetGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("jet_off_by_default", JetGameTests::offByDefault),
                test.apply("jet_room_gains_exact_moles", JetGameTests::exactMoles),
                test.apply("jet_wall_keeps_gas_in_front", JetGameTests::wall),
                test.apply("jet_ramp_bends_along_it", JetGameTests::ramp),
                test.apply("jet_drives_room_gas", JetGameTests::drives),
                test.apply("jet_pushes_entities_in_front", JetGameTests::pushes),
                test.apply("jet_fires_every_way_outdoors", JetGameTests::everyWay),
                test.apply("jet_rocket_scale_stays_stable", JetGameTests::rocket));
    }

    /**
     * 33 full-size engines, about 64 MN, firing down in open air keep the field finite and drive a fast stream.
     */
    private static void rocket(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(14, 14, 14);
        with(helper, min, max, List.of(FlowSystem.JETS, FlowSystem.FLOW), () -> {
            ServerLevel level = helper.getLevel();
            AtmosphereSystem.ATMOSPHERE.get(level).flush();
            Vec3 down = new Vec3(0, -1, 0);
            Vec3 centre = Vec3.atCenterOf(min.offset(7, 12, 7));
            List<JetSource> engines = new ArrayList<>();
            for (int x = -3; x <= 3; x++) {
                for (int z = -2; z <= 2; z++) {
                    if (Math.abs(x) == 3 && Math.abs(z) == 2 && engines.size() % 2 == 0) {
                        continue;
                    }
                    if (engines.size() < 33) {
                        engines.add(JetSource.of(centre.add(x * 1.5, 0, z * 1.5), down, 650, nitrogen(helper), 3000, 3000));
                    }
                }
            }
            Vec3 below = centre.add(0, -JetSystem.FREE_DISTANCE, 0);
            OctPos point = new OctPos((long) Math.floor(below.x * 2), (long) Math.floor(below.y * 2), (long) Math.floor(below.z * 2));
            double fastest = 0;
            for (int tick = 0; tick < 40; tick++) {
                for (JetSource engine : engines) {
                    JetSystem.emit(level, engine);
                }
                RoomFlowSystem.tick(level);
                RoomField current = RoomFlowSystem.field(level, point);
                if (current != null) {
                    fastest = Math.max(fastest, current.maxSpeed());
                }
            }
            RoomField field = RoomFlowSystem.field(level, point);
            helper.assertTrue(field != null, "the engines made no wake");
            boolean[] broken = {false};
            field.forEachCell((cell, x, y, z, mask) -> {
                double pressure = field.gas().pressure(cell);
                double kelvin = field.gas().temperature(cell);
                broken[0] |= !Double.isFinite(pressure) || !Double.isFinite(kelvin) || pressure < 0 || kelvin <= 0;
            });
            helper.assertFalse(broken[0], "a full-size rocket left a cell with a broken pressure or temperature");
            helper.assertTrue(fastest > 200, "33 full-size engines only drove the air at " + fastest + " m/s");
        });
    }

    /**
     * A jet block in open air clears its own block facing any way, and a 3000 m/s one blowing down moves the air.
     */
    private static void everyWay(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(8, 8, 8);
        with(helper, min, max, List.of(FlowSystem.JETS, FlowSystem.FLOW), () -> {
            ServerLevel level = helper.getLevel();
            BlockPos block = min.offset(4, 5, 4);
            level.setBlock(block, Blocks.STONE.defaultBlockState(), FLAGS);
            AtmosphereSystem.ATMOSPHERE.get(level).flush();
            for (Direction facing : Direction.values()) {
                JetSystem.Placement placement = JetSystem.place(level, facing(helper, block, facing, 3000));
                helper.assertTrue(placement.hitDistance() > 0, "a jet facing " + facing + " hit its own block");
            }
            JetSource source = facing(helper, block, Direction.DOWN, 3000);
            JetSystem.Placement placement = null;
            for (int tick = 0; tick < 40; tick++) {
                placement = JetSystem.emit(level, source);
                RoomFlowSystem.tick(level);
            }
            OctPos point = new OctPos((long) Math.floor(placement.point().x * 2), (long) Math.floor(placement.point().y * 2), (long) Math.floor(placement.point().z * 2));
            RoomField field = RoomFlowSystem.field(level, point);
            helper.assertTrue(field != null, "the jet made no wake outdoors");
            int cell = field.cellAt(point.getLongX(), point.getLongY(), point.getLongZ());
            double wind = field.wind()[cell * 3 + 1];
            helper.assertTrue(Double.isFinite(wind) && wind < -0.5, "a 3000 m/s jet blowing down moves the air at " + wind + " m/s");
        });
    }

    private static JetSource facing(GameTestHelper helper, BlockPos block, Direction facing, double speed) {
        Vec3 direction = new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        return JetSource.of(Vec3.atCenterOf(block).add(direction.scale(0.5)), direction, 0.05, nitrogen(helper), 293.15, speed);
    }

    private static void offByDefault(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        with(helper, min, max, List.of(), () -> {
            ServerLevel level = helper.getLevel();
            helper.assertTrue(!FlowSystem.JETS.isEnabled(), "jets are on without anyone subscribing them");
            FlowGameTests.shell(level, min, max);
            AtmosphereSystem.ATMOSPHERE.get(level).flush();
            AtmosphereNetwork room = FlowGameTests.room(helper, new OctPos(min.offset(3, 3, 3), 0));
            double before = room.getVolume().getStateTotal(Volume.State.GAS);
            helper.assertTrue(JetSystem.emit(level, jet(helper, min.offset(2, 3, 3), 0.1, 50)) == null, "a jet ran with JETS off");
            helper.assertTrue(room.getVolume().getStateTotal(Volume.State.GAS) == before, "a jet added gas with JETS off");
        });
    }

    private static void exactMoles(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        with(helper, min, max, List.of(FlowSystem.JETS), () -> {
            ServerLevel level = helper.getLevel();
            FlowGameTests.shell(level, min, max);
            AtmosphereSystem.ATMOSPHERE.get(level).flush();
            AtmosphereNetwork room = FlowGameTests.room(helper, new OctPos(min.offset(3, 3, 3), 0));
            JetSource source = jet(helper, min.offset(1, 3, 3), 0.05, 40);
            double before = room.getVolume().getStateTotal(Volume.State.GAS);
            for (int tick = 0; tick < 20; tick++) {
                JetSystem.emit(level, source);
            }
            double gained = room.getVolume().getStateTotal(Volume.State.GAS) - before;
            double expected = source.molesPerSecond();
            helper.assertTrue(Math.abs(gained - expected) < 1.0E-9 * before, String.format(Locale.ROOT, "a second of jet added %.6f mol, it carries %.6f", gained, expected));
        });
    }

    private static void wall(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(12, 7, 7);
        with(helper, min, max, List.of(FlowSystem.JETS, FlowSystem.FLOW), () -> {
            ServerLevel level = helper.getLevel();
            FlowGameTests.shell(level, min, max);
            for (BlockPos pos : BlockPos.betweenClosed(min.offset(6, 1, 1), min.offset(6, 6, 6))) {
                level.setBlock(pos, Blocks.STONE.defaultBlockState(), FLAGS);
            }
            AtmosphereSystem.ATMOSPHERE.get(level).flush();
            AtmosphereNetwork near = FlowGameTests.room(helper, new OctPos(min.offset(3, 3, 3), 0));
            AtmosphereNetwork far = FlowGameTests.room(helper, new OctPos(min.offset(9, 3, 3), 0));
            helper.assertTrue(near != far, "the wall didn't split the shell into two rooms");
            JetSource source = jet(helper, min.offset(3, 3, 3), 0.05, 40);
            double nearBefore = near.getVolume().getStateTotal(Volume.State.GAS);
            double farBefore = far.getVolume().getStateTotal(Volume.State.GAS);
            JetSystem.Placement placement = null;
            for (int tick = 0; tick < 40; tick++) {
                placement = JetSystem.emit(level, source);
                RoomFlowSystem.tick(level);
            }
            helper.assertTrue(placement != null && placement.hitDistance() < JetSystem.REACH, "the jet 2.5 blocks from a wall didn't hit it");
            helper.assertTrue(placement.point().x < min.getX() + 6, "the jet put its gas in at " + placement.point() + ", past the wall at x " + (min.getX() + 6));
            double gained = near.getVolume().getStateTotal(Volume.State.GAS) - nearBefore;
            helper.assertTrue(far.getVolume().getStateTotal(Volume.State.GAS) == farBefore, "the room behind the wall gained gas");
            helper.assertTrue(Math.abs(gained - 2 * source.molesPerSecond()) < 1.0E-9 * nearBefore, "the room with the jet gained " + gained + " mol in 2 s, the jet carries " + 2 * source.molesPerSecond());
        });
    }

    private static void ramp(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(12, 8, 6);
        with(helper, min, max, List.of(FlowSystem.JETS), () -> {
            ServerLevel level = helper.getLevel();
            for (int step = 0; step < 7; step++) {
                for (int height = 0; height <= step; height++) {
                    for (int z = 0; z <= 6; z++) {
                        level.setBlock(min.offset(4 + step, height, z), Blocks.STONE.defaultBlockState(), FLAGS);
                    }
                }
            }
            JetSource source = jet(helper, min.offset(2, 1, 3), 0.1, 50);
            JetSystem.Placement placement = JetSystem.place(level, source);
            Vector3d force = placement.force();
            double thrust = source.thrust();
            String text = String.format(Locale.ROOT, "a jet at a 45° ramp pushes (%.2f, %.2f, %.2f) N of %.2f, wall normal (%.2f, %.2f, %.2f), hit at %.2f",
                    force.x, force.y, force.z, thrust, placement.normal().x, placement.normal().y, placement.normal().z, placement.hitDistance());
            helper.assertTrue(placement.hitDistance() < JetSystem.REACH, text);
            helper.assertTrue(force.x > 0.25 * thrust && force.y > 0.25 * thrust, text);
            helper.assertTrue(force.y / force.x > 0.4 && force.y / force.x < 2.5 && Math.abs(force.z) < 0.05 * thrust, text);
        });
    }

    private static void drives(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(15, 7, 7);
        with(helper, min, max, List.of(FlowSystem.JETS, FlowSystem.FLOW), () -> {
            ServerLevel level = helper.getLevel();
            FlowGameTests.shell(level, min, max);
            AtmosphereSystem.ATMOSPHERE.get(level).flush();
            AtmosphereNetwork room = FlowGameTests.room(helper, new OctPos(min.offset(3, 3, 3), 0));
            JetSource source = jet(helper, min.offset(2, 3, 3), 0.2, 60);
            for (int tick = 0; tick < 60; tick++) {
                JetSystem.emit(level, source);
                RoomFlowSystem.tick(level);
            }
            RoomField field = room.flowField();
            helper.assertTrue(field != null, "the jet didn't wake the room");
            double wind = 0;
            for (int x = 4; x <= 12; x++) {
                OctPos ahead = new OctPos(min.offset(x, 3, 3), 0);
                int cell = field.cellAt(ahead.getLongX(), ahead.getLongY(), ahead.getLongZ());
                wind = Math.max(wind, field.wind()[cell * 3]);
            }
            helper.assertTrue(wind > 0.35, "a " + source.thrust() + " N jet only blows the room's gas ahead of it at " + wind + " m/s");
        });
    }

    private static void pushes(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(10, 4, 6);
        with(helper, min, max, List.of(FlowSystem.JETS), () -> {
            ServerLevel level = helper.getLevel();
            for (BlockPos pos : BlockPos.betweenClosed(min, min.offset(10, 0, 6))) {
                level.setBlock(pos, Blocks.STONE.defaultBlockState(), FLAGS);
            }
            Zombie ahead = zombie(helper, min.getX() + 6.5, min.getY() + 1, min.getZ() + 3.5);
            Zombie behind = zombie(helper, min.getX() + 1.5, min.getY() + 1, min.getZ() + 3.5);
            try {
                JetSource source = JetSource.of(new Vec3(min.getX() + 3.5, min.getY() + 2, min.getZ() + 3.5), EAST, 0.5, nitrogen(helper), 293.15, 50);
                for (int tick = 0; tick < 10; tick++) {
                    JetSystem.emit(level, source);
                    JetSystem.endTick(level);
                }
                Vec3 pushed = ahead.getDeltaMovement();
                helper.assertTrue(pushed.x * 20 > 0.5 && Math.abs(pushed.z) < 0.1 * pushed.x, "a 25 N jet 3 blocks away only pushed a zombie to " + pushed.scale(20) + " m/s");
                helper.assertTrue(behind.getDeltaMovement().lengthSqr() == 0, "the jet pushed a zombie behind its nozzle: " + behind.getDeltaMovement());
            } finally {
                ahead.discard();
                behind.discard();
            }
        });
    }

    private static Zombie zombie(GameTestHelper helper, double x, double y, double z) {
        Zombie zombie = EntityType.ZOMBIE.create(helper.getLevel());
        helper.assertTrue(zombie != null, "couldn't make a zombie");
        zombie.setNoAi(true);
        zombie.setNoGravity(true);
        zombie.moveTo(x, y, z, 0, 0);
        helper.getLevel().addFreshEntity(zombie);
        return zombie;
    }

    /**
     * A nitrogen jet blowing east from the middle of a block's east face.
     */
    private static JetSource jet(GameTestHelper helper, BlockPos block, double massFlow, double speed) {
        Vec3 origin = Vec3.atCenterOf(block).add(0.5, 0, 0);
        return JetSource.of(origin, EAST, massFlow, nitrogen(helper), 293.15, speed);
    }

    private static Chemical nitrogen(GameTestHelper helper) {
        Chemical chemical = ChemicalRegistry.getChemical("empiric:nitrogen");
        helper.assertTrue(chemical != null, "the chemistry registry didn't load nitrogen");
        return chemical;
    }

    private static void with(GameTestHelper helper, BlockPos min, BlockPos max, List<ModuleType<?, ?>> types, Runnable body) {
        for (ModuleType<?, ?> type : types) {
            EmpiricCore.modules().subscribe(EmpiricTestModules.SUBSCRIBER, type);
        }
        try {
            body.run();
        } finally {
            for (ModuleType<?, ?> type : types) {
                EmpiricCore.modules().unsubscribe(EmpiricTestModules.SUBSCRIBER, type);
            }
            OutdoorWakeSystem.clear();
            JetSystem.clear();
            FlowGameTests.clear(helper.getLevel(), min, max);
        }
        helper.succeed();
    }
}
