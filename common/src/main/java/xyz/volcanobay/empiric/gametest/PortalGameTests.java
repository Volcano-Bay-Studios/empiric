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
import net.minecraft.world.phys.AABB;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.Opening;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.atmosphere.volume.ItemVolume;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalComponent;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.flow.GasField;
import xyz.volcanobay.empiric.debug.DebugBlocks;
import xyz.volcanobay.empiric.system.EntityDragSystem;
import xyz.volcanobay.empiric.system.FlowSystem;
import xyz.volcanobay.empiric.system.RoomFlowSystem;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Openings from a room's air to a vacuum, a pipe's volume and another room, through {@link RoomFlowSystem#open}.
 */
final class PortalGameTests {

    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private PortalGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("portal_vacuum_halves_pressure", PortalGameTests::vacuum),
                test.apply("portal_pipe_equalizes", PortalGameTests::pipe),
                test.apply("portal_fan_inside_room_moves_air", PortalGameTests::fanInside),
                test.apply("portal_rooms_equalize", PortalGameTests::rooms),
                test.apply("portal_fan_holds_difference", PortalGameTests::fan),
                test.apply("portal_drags_entity", PortalGameTests::drag),
                test.apply("drag_follows_the_wind", PortalGameTests::dragRule));
    }

    private static void vacuum(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(11, 6, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos hole = DebugBlocks.faceOct(min.offset(0, 3, 3), Direction.EAST);
            AtmosphereNetwork room = FlowGameTests.room(helper, hole);
            Volume volume = room.getVolume();
            double start = volume.getGasPressure();
            Opening opening = new Opening(1, 0.6, 0, Opening.vacuum());
            int ticks = 0;
            while (volume.getGasPressure() > start / 2 && ticks < 200) {
                RoomFlowSystem.open(level, hole, Direction.WEST, opening);
                RoomFlowSystem.tick(level);
                ticks++;
            }
            helper.assertTrue(ticks >= 18 && ticks <= 45, "a 300 m³ room behind a 1 m² hole into a vacuum took " + ticks + " ticks to lose half its pressure, not 20 to 40");
        });
    }

    private static void pipe(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            Chemical carbon = carbonDioxide(helper);
            OctPos vent = DebugBlocks.faceOct(min.offset(3, 0, 3), Direction.UP);
            Volume room = FlowGameTests.room(helper, vent).getVolume();
            ItemVolume pipe = new ItemVolume(2000);
            pipe.setTemperature(293.15);
            pipe.addChemical(carbon, 3 * 101325 * 2 / (8.314 * 293.15), Volume.State.GAS);
            double total = pipe.getChemicalAmount(carbon, Volume.State.GAS) + room.getChemicalAmount(carbon, Volume.State.GAS);
            Opening opening = new Opening(0.25, Opening.volume(pipe));
            for (int tick = 0; tick < 200; tick++) {
                RoomFlowSystem.open(level, vent, Direction.DOWN, opening);
                RoomFlowSystem.tick(level);
            }
            double after = pipe.getChemicalAmount(carbon, Volume.State.GAS) + room.getChemicalAmount(carbon, Volume.State.GAS);
            helper.assertTrue(Math.abs(after - total) < 1.0E-6 * total, "carbon dioxide went from " + total + " to " + after + " mol");
            double difference = Math.abs(pipe.getGasPressure() - room.getGasPressure());
            helper.assertTrue(difference < 0.02 * room.getGasPressure(), "the pipe and room are still " + difference + " Pa apart");
        });
    }

    private static void rooms(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(13, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            for (BlockPos pos : BlockPos.betweenClosed(min.offset(7, 1, 1), max.offset(-6, -1, -1))) {
                level.setBlock(pos, Blocks.STONE.defaultBlockState(), FLAGS);
            }
            BlockPos wall = min.offset(7, 3, 3);
            OctPos near = DebugBlocks.faceOct(wall, Direction.WEST);
            OctPos far = DebugBlocks.faceOct(wall, Direction.EAST);
            AtmosphereNetwork first = FlowGameTests.room(helper, near);
            AtmosphereNetwork second = FlowGameTests.room(helper, far);
            helper.assertTrue(first != second, "the wall didn't split the shell into two rooms");
            Chemical carbon = carbonDioxide(helper);
            first.getVolume().addChemical(carbon, 2000, Volume.State.GAS);
            first.markDirty();
            double total = first.getVolume().getChemicalAmount(carbon, Volume.State.GAS) + second.getVolume().getChemicalAmount(carbon, Volume.State.GAS);
            Opening opening = new Opening(1, Opening.at(far));
            for (int tick = 0; tick < 300; tick++) {
                RoomFlowSystem.open(level, near, Direction.EAST, opening);
                RoomFlowSystem.tick(level);
            }
            double after = first.getVolume().getChemicalAmount(carbon, Volume.State.GAS) + second.getVolume().getChemicalAmount(carbon, Volume.State.GAS);
            helper.assertTrue(Math.abs(after - total) < 1.0E-6 * total, "carbon dioxide went from " + total + " to " + after + " mol across both rooms");
            double difference = Math.abs(first.getVolume().getGasPressure() - second.getVolume().getGasPressure());
            helper.assertTrue(difference < 0.01 * first.getVolume().getGasPressure(), "the two rooms are still " + difference + " Pa apart");
            helper.assertTrue(second.getVolume().getChemicalAmount(carbon, Volume.State.GAS) > 100, "no carbon dioxide reached the second room");
        });
    }

    private static void fan(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos vent = DebugBlocks.faceOct(min.offset(3, 0, 3), Direction.UP);
            Volume room = FlowGameTests.room(helper, vent).getVolume();
            double scale = 1000 / room.getGasSpace();
            ItemVolume outside = new ItemVolume(1.0E6);
            outside.setTemperature(room.getTemperature());
            for (ChemicalComponent component : room.getChemicalComponentsList().values()) {
                outside.addChemical(component.chemical, component.getAmount(Volume.State.GAS) * scale, Volume.State.GAS);
            }
            Opening opening = new Opening(0.25, 0.7, 500, Opening.volume(outside));
            for (int tick = 0; tick < 400; tick++) {
                RoomFlowSystem.open(level, vent, Direction.DOWN, opening);
                RoomFlowSystem.tick(level);
            }
            double held = outside.getGasPressure() - room.getGasPressure();
            helper.assertTrue(Math.abs(held - 500) < 75, "a 500 Pa fan held the room " + held + " Pa under the space outside");
        });
    }

    /**
     * A fan with both sides in one room, from one cell to another. It moves about the air its pressure drives through
     * its opening, {@code √(2·ΔP/ρ)} over the open area, and the room keeps all its gas.
     */
    private static void fanInside(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(7, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos intake = new OctPos(min.offset(2, 3, 3), 0);
            OctPos outlet = new OctPos(min.offset(5, 3, 3), 0);
            Volume room = FlowGameTests.room(helper, intake).getVolume();
            double before = gasMoles(room);
            Opening opening = new Opening(0.25, 0.6, 300, Opening.at(outlet));
            double moved = 0;
            for (int tick = 0; tick < 60; tick++) {
                moved = RoomFlowSystem.open(level, intake, Direction.EAST, opening);
                RoomFlowSystem.tick(level);
            }
            double flow = moved * 20 * GasField.R * room.getTemperature() / room.getGasPressure();
            double ideal = 0.25 * 0.6 * Math.sqrt(2 * 300 / 1.2);
            helper.assertTrue(flow > 0.6 * ideal, "a 300 Pa fan inside a room moved " + flow + " m³/s, not near " + ideal);
            double after = gasMoles(room);
            helper.assertTrue(Math.abs(after - before) < 1.0E-6 * before, "the fan changed the room's gas from " + before + " to " + after + " mol");
        });
    }

    private static double gasMoles(Volume volume) {
        double total = 0;
        for (ChemicalComponent component : volume.getChemicalComponentsList().values()) {
            total += component.getAmount(Volume.State.GAS);
        }
        return total;
    }

    /**
     * The room can be in a chunk the test didn't load for entities, so it forces that chunk and waits for it first.
     */
    private static void drag(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        ServerLevel forced = helper.getLevel();
        int chunkX = min.getX() >> 4;
        int chunkZ = min.getZ() >> 4;
        forced.setChunkForced(chunkX, chunkZ, true);
        helper.runAfterDelay(5, () -> {
            try {
                dragInRoom(helper, min);
            } finally {
                forced.setChunkForced(chunkX, chunkZ, false);
            }
        });
    }

    private static void dragInRoom(GameTestHelper helper, BlockPos min) {
        BlockPos max = min.offset(11, 7, 7);
        FlowGameTests.flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            OctPos hole = new OctPos(min.offset(1, 2, 3), 0);
            Zombie zombie = EntityType.ZOMBIE.create(level);
            helper.assertTrue(zombie != null, "couldn't make a zombie");
            zombie.setNoAi(true);
            zombie.moveTo(min.getX() + 3.5, min.getY() + 1, min.getZ() + 3.5, 0, 0);
            level.addFreshEntity(zombie);
            try {
                Opening opening = new Opening(1, 0.6, 0, Opening.vacuum());
                for (int tick = 0; tick < 20; tick++) {
                    RoomFlowSystem.open(level, hole, Direction.WEST, opening);
                    RoomFlowSystem.tick(level);
                    EntityDragSystem.tick(level);
                }
                helper.assertTrue(zombie.getDeltaMovement().lengthSqr() == 0, "the zombie moved with ENTITY_DRAG off: " + zombie.getDeltaMovement());
                EmpiricCore.modules().subscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.ENTITY_DRAG);
                try {
                    for (int tick = 0; tick < 40; tick++) {
                        RoomFlowSystem.open(level, hole, Direction.WEST, opening);
                        RoomFlowSystem.tick(level);
                        EntityDragSystem.tick(level);
                    }
                } finally {
                    EmpiricCore.modules().unsubscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.ENTITY_DRAG);
                }
                double pulled = -zombie.getDeltaMovement().x * 20;
                helper.assertTrue(pulled > 0.1 && Math.abs(zombie.getDeltaMovement().x) > Math.abs(zombie.getDeltaMovement().z), "the zombie 2 blocks from a 1 m² hole into a vacuum was only pulled to " + pulled + " m/s toward it in 2 s, moving " + zombie.getDeltaMovement());
            } finally {
                zombie.discard();
            }
        });
    }

    private static void dragRule(GameTestHelper helper) {
        AABB body = new AABB(0, 0, 0, 0.6, 1.8, 0.6);
        Vector3d walking = new Vector3d(4.3, 0, 0);
        Vector3d still = EntityDragSystem.change(body, 1.2, new Vector3d(), walking);
        helper.assertTrue(still.lengthSquared() == 0, "still air pushed a walking body by " + still);
        Vector3d calm = EntityDragSystem.change(body, 1.2, new Vector3d(0.1, 0, 0), walking);
        helper.assertTrue(calm.lengthSquared() == 0, "a 0.1 m/s draught pushed a walking body by " + calm);
        Vector3d tail = EntityDragSystem.change(body, 1.2, new Vector3d(8, 0, 0), new Vector3d());
        helper.assertTrue(tail.x > 0 && Math.abs(tail.z) < 1.0E-9, "an 8 m/s wind along x pushed a standing body by " + tail);
        Vector3d head = EntityDragSystem.change(body, 1.2, new Vector3d(-8, 0, 0), walking);
        helper.assertTrue(head.x < 0, "an 8 m/s headwind didn't push back on a walking body, got " + head);
        Vector3d side = EntityDragSystem.change(body, 1.2, new Vector3d(0, 0, 8), walking);
        helper.assertTrue(side.z > 0 && Math.abs(side.x) < Math.abs(side.z), "an 8 m/s crosswind pushed a walking body by " + side + ", mostly not sideways");
        helper.succeed();
    }

    private static Chemical carbonDioxide(GameTestHelper helper) {
        Chemical chemical = ChemicalRegistry.getChemical("empiric:carbon_dioxide");
        helper.assertTrue(chemical != null, "the chemistry registry didn't load carbon dioxide");
        return chemical;
    }
}
