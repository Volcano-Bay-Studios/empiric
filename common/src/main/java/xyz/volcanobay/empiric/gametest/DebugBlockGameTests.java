package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.RoomField;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.atmosphere.module.VolumeNetwork;
import xyz.volcanobay.empiric.api.attachment.BlockAttachment;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.module.SpatialModuleType;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.content.DataHosts;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.debug.DebugBlocks;
import xyz.volcanobay.empiric.debug.module.*;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.BlockModuleSystem;
import xyz.volcanobay.empiric.system.FlowSystem;
import xyz.volcanobay.empiric.system.RoomFlowSystem;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

final class DebugBlockGameTests {

    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private DebugBlockGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("debug_fire_heats_and_smokes", DebugBlockGameTests::fire),
                test.apply("debug_void_drains_room", DebugBlockGameTests::drains),
                test.apply("debug_source_adds_gas", DebugBlockGameTests::source),
                test.apply("debug_jet_blows", DebugBlockGameTests::jet),
                test.apply("debug_fan_blows", DebugBlockGameTests::fan),
                test.apply("debug_vent_trades_with_pipe", DebugBlockGameTests::vent),
                test.apply("block_modules_copy_to_item", DebugBlockGameTests::copiesModules));
    }

    private static void copiesModules(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos source = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockPos target = helper.absolutePos(new BlockPos(3, 2, 1));
        content(helper, source, "jet", Direction.UP);
        JetModule jet = module(helper, DebugBlocks.JET, source);
        jet.speed = 1234;
        jet.rate = 7;
        jet.temperature = 450;
        jet.gas = "empiric:oxygen";
        ItemStack stack = new ItemStack(DataHosts.item("empiric:debug_jet"));
        helper.assertTrue(BlockModuleSystem.copyTo(level, source, stack), "the jet's modules weren't copied to the item");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        helper.placeAt(player, stack, new BlockPos(3, 2, 0), Direction.SOUTH);
        helper.assertTrue(level.getBlockState(target).getBlock() instanceof DataBlock block && block.settings().id().toString().equals("empiric:debug_jet"),
                "the item didn't place a jet, found " + level.getBlockState(target));
        JetModule placed = DebugBlocks.JET.get(level, target);
        helper.assertTrue(placed != null, "the placed jet has no module");
        helper.assertTrue(placed != jet && placed.speed == 1234 && placed.rate == 7 && placed.temperature == 450 && placed.gas.equals("empiric:oxygen"),
                "the placed jet has speed " + placed.speed + ", rate " + placed.rate + ", temperature " + placed.temperature + " and gas " + placed.gas);
        level.setBlock(source, Blocks.AIR.defaultBlockState(), FLAGS);
        level.setBlock(target, Blocks.AIR.defaultBlockState(), FLAGS);
        helper.succeed();
    }

    /**
     * Places a debug prototype's registered block, the way its item would.
     */
    private static void content(GameTestHelper helper, BlockPos pos, String name, Direction facing) {
        String id = "empiric:debug_" + name;
        helper.assertTrue(DataHosts.block(id) instanceof DataBlock, "the prototype " + id + " wasn't registered as a block");
        BlockState placed = DataHosts.block(id).defaultBlockState();
        if (facing != null && placed.hasProperty(DataBlock.FACING)) {
            placed = placed.setValue(DataBlock.FACING, facing);
        }
        helper.getLevel().setBlock(pos, placed, Block.UPDATE_ALL);
        if (facing != null) {
            helper.assertTrue(helper.getLevel().getBlockState(pos).getValue(DataBlock.FACING) == facing, id + " doesn't face " + facing);
        }
    }

    private static void fire(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(7, 9, 7);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos pos = min.offset(3, 1, 3);
            content(helper, pos, "fire", null);
            FireModule fire = module(helper, DebugBlocks.FIRE, pos);
            OctPos air = DebugBlocks.faceOct(pos, Direction.UP);
            Volume volume = room(helper, air).getVolume();
            Chemical carbon = chemical(helper, "empiric:carbon_dioxide");
            Chemical oxygen = chemical(helper, "empiric:oxygen");
            double carbonBefore = volume.getChemicalAmount(carbon, Volume.State.GAS);
            double oxygenBefore = volume.getChemicalAmount(oxygen, Volume.State.GAS);
            double kelvinBefore = volume.getTemperature();
            for (int tick = 0; tick < 40; tick++) {
                fire.tick();
                RoomFlowSystem.tick(level);
            }
            double expected = fire.power * 1000 * 40 * DebugBlocks.DT / FireModule.HEAT_PER_OXYGEN;
            double used = oxygenBefore - volume.getChemicalAmount(oxygen, Volume.State.GAS);
            helper.assertTrue(Math.abs(used - expected) < 1.0E-6 * expected, "the fire used " + used + " mol of oxygen instead of " + expected);
            double made = volume.getChemicalAmount(carbon, Volume.State.GAS) - carbonBefore;
            helper.assertTrue(Math.abs(made - used * FireModule.PRODUCTS_PER_OXYGEN) < 1.0E-6, "the fire made " + made + " mol of carbon dioxide from " + used + " mol of oxygen");
            helper.assertTrue(volume.getTemperature() > kelvinBefore + 0.05, "the room only went from " + kelvinBefore + " K to " + volume.getTemperature() + " K");
            helper.assertTrue(level.getBlockState(pos).getValue(DataBlock.LIT) && level.getBlockState(pos).getLightEmission() == 13, "the fire isn't lit while burning");
            RoomField field = room(helper, air).flowField();
            helper.assertTrue(field != null && field.totalMoles(carbon) > 0, "the smoke isn't in the flowing room's field");
            fire.minOxygen = 25;
            fire.tick();
            helper.assertFalse(level.getBlockState(pos).getValue(DataBlock.LIT), "the fire kept burning below its oxygen limit");
            helper.assertTrue(level.getBlockState(pos).getLightEmission() == 0, "the fire still glows while out");
        });
    }

    private static void drains(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(7, 7, 7);
        try {
            shell(helper.getLevel(), min, max);
            ServerLevel level = helper.getLevel();
            BlockPos pos = min.offset(3, 3, 3);
            content(helper, pos, "void", null);
            VoidModule drain = module(helper, DebugBlocks.VOID, pos);
            Volume volume = room(helper, DebugBlocks.faceOct(pos, Direction.UP)).getVolume();
            double before = volume.getStateTotal(Volume.State.GAS);
            drain.tick();
            double after = volume.getStateTotal(Volume.State.GAS);
            helper.assertTrue(after < before * 0.95, "a sleeping room only went from " + before + " to " + after + " mol in one tick");
            EmpiricCore.modules().subscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.FLOW);
            try {
                double awake = volume.getStateTotal(Volume.State.GAS);
                for (int tick = 0; tick < 100; tick++) {
                    drain.tick();
                    RoomFlowSystem.tick(level);
                }
                RoomField field = room(helper, DebugBlocks.faceOct(pos, Direction.UP)).flowField();
                double left = volume.getStateTotal(Volume.State.GAS);
                helper.assertTrue(field != null, "draining didn't wake the room");
                helper.assertTrue(left < awake * 0.8, "a flowing room only went from " + awake + " to " + left + " mol in 100 ticks");
                double fieldTotal = 0;
                for (Chemical chemical : volume.getChemicalComponentsList().keySet()) {
                    fieldTotal += field.totalMoles(chemical);
                }
                helper.assertTrue(Math.abs(fieldTotal - left) < 1.0E-6 * Math.max(1, left), "the field holds " + fieldTotal + " mol but the volume " + left);
            } finally {
                EmpiricCore.modules().unsubscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.FLOW);
            }
        } finally {
            clear(helper.getLevel(), min, max);
        }
        helper.succeed();
    }

    private static void source(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(7, 7, 7);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos pos = min.offset(3, 3, 3);
            content(helper, pos, "source", null);
            SourceModule source = module(helper, DebugBlocks.SOURCE, pos);
            source.gas = "empiric:hydrogen";
            source.rate = 10;
            Chemical hydrogen = chemical(helper, "empiric:hydrogen");
            AtmosphereNetwork room = room(helper, DebugBlocks.faceOct(pos, Direction.UP));
            double before = room.getVolume().getChemicalAmount(hydrogen, Volume.State.GAS);
            for (int tick = 0; tick < 20; tick++) {
                source.tick();
                RoomFlowSystem.tick(level);
            }
            double added = room.getVolume().getChemicalAmount(hydrogen, Volume.State.GAS) - before;
            helper.assertTrue(Math.abs(added - 10) < 1.0E-6, "the source added " + added + " mol of hydrogen in 1 s instead of 10");
            helper.assertTrue(Math.abs(room.flowField().totalMoles(hydrogen) - before - 10) < 1.0E-6, "the field has " + room.flowField().totalMoles(hydrogen) + " mol of hydrogen");
        });
    }

    private static void jet(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(15, 7, 7);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos pos = min.offset(2, 3, 3);
            content(helper, pos, "jet", Direction.EAST);
            JetModule jet = module(helper, DebugBlocks.JET, pos);
            jet.speed = 5;
            OctPos front = DebugBlocks.faceOct(pos, Direction.EAST);
            for (int tick = 0; tick < 20; tick++) {
                jet.tick();
                RoomFlowSystem.tick(level);
            }
            RoomField field = room(helper, front).flowField();
            helper.assertTrue(field != null, "the jet didn't wake the room");
            double[] velocities = field.velocities();
            int near = field.cellAt(front.getLongX(), front.getLongY(), front.getLongZ());
            int far = field.cellAt(front.getLongX() + 8, front.getLongY(), front.getLongZ());
            helper.assertTrue(near >= 0 && far >= 0 && near != far, "the cells in front of the jet aren't in the room");
            helper.assertTrue(velocities[near * 3] > 1, "the gas in front of the jet moves east at only " + velocities[near * 3] + " m/s");
            helper.assertTrue(velocities[far * 3] > 0.05, "the gas 4 blocks in front of the jet moves east at only " + velocities[far * 3] + " m/s");
        });
    }

    private static void fan(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(15, 7, 7);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos pos = min.offset(7, 3, 3);
            content(helper, pos, "fan", Direction.EAST);
            FanModule fan = module(helper, DebugBlocks.FAN, pos);
            OctPos front = DebugBlocks.faceOct(pos, Direction.EAST);
            AtmosphereNetwork room = room(helper, front);
            Volume volume = room.getVolume();
            double before = volume.getStateTotal(Volume.State.GAS);
            for (int tick = 0; tick < 40; tick++) {
                fan.tick();
                RoomFlowSystem.tick(level);
            }
            RoomField field = room.flowField();
            helper.assertTrue(field != null, "the fan didn't wake the room");
            int cell = field.cellAt(front.getLongX(), front.getLongY(), front.getLongZ());
            helper.assertTrue(cell >= 0, "the cell in front of the fan isn't in the room");
            double velocity = field.velocities()[cell * 3];
            helper.assertTrue(velocity > 0, "the gas in front of the fan moves east at only " + velocity + " m/s");
            double after = volume.getStateTotal(Volume.State.GAS);
            helper.assertTrue(Math.abs(after - before) < 1.0E-6 * Math.max(1, before), "the room went from " + before + " to " + after + " mol");
        });
    }

    private static void vent(GameTestHelper helper) {
        BlockPos min = base(helper);
        BlockPos max = min.offset(7, 7, 7);
        flowing(helper, min, max, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos pos = min.offset(3, 1, 3);
            content(helper, pos, "vent", Direction.UP);
            content(helper, pos.east(), "pipe", null);
            VentModule vent = module(helper, DebugBlocks.VENT, pos);
            VolumeNetwork pipe = AtmosphereSystem.VOLUME.get(level).getNetwork(DebugBlocks.faceOct(pos, Direction.EAST));
            helper.assertTrue(pipe != null && pipe == AtmosphereSystem.VOLUME.get(level).getNetwork(new OctPos(pos, 0)), "the vent and pipe aren't one pipe network");
            Chemical carbon = chemical(helper, "empiric:carbon_dioxide");
            pipe.getVolume().setTemperature(293.15);
            pipe.getVolume().addChemical(carbon, 500, Volume.State.GAS);
            OctPos front = DebugBlocks.faceOct(pos, Direction.UP);
            Volume room = room(helper, front).getVolume();
            double total = room.getChemicalAmount(carbon, Volume.State.GAS) + 500;
            double pipeBefore = pipe.getVolume().getGasPressure();
            for (int tick = 0; tick < 100; tick++) {
                vent.tick();
                RoomFlowSystem.tick(level);
            }
            double inPipe = pipe.getVolume().getChemicalAmount(carbon, Volume.State.GAS);
            double inRoom = room.getChemicalAmount(carbon, Volume.State.GAS);
            helper.assertTrue(inPipe < 250, "only " + (500 - inPipe) + " mol of carbon dioxide left the pipe in 5 s");
            helper.assertTrue(Math.abs(inPipe + inRoom - total) < 1.0E-6 * total, "carbon dioxide went from " + total + " to " + (inPipe + inRoom) + " mol");
            helper.assertTrue(pipe.getVolume().getGasPressure() < pipeBefore, "the pipe's pressure didn't fall");
            RoomField field = room(helper, front).flowField();
            helper.assertTrue(field != null && Math.abs(field.totalMoles(carbon) - inRoom) < 1.0E-6 * Math.max(1, inRoom), "the field and room disagree on carbon dioxide");
        });
    }

    private static <M extends Module<BlockAttachment>> M module(GameTestHelper helper, SpatialModuleType<M, BlockAttachment, BlockPos> type, BlockPos pos) {
        M module = type.get(helper.getLevel(), pos);
        helper.assertTrue(module != null, "the debug block at " + pos + " has no " + type.id() + " module");
        return module;
    }

    private static Chemical chemical(GameTestHelper helper, String id) {
        Chemical chemical = ChemicalRegistry.getChemical(id);
        helper.assertTrue(chemical != null, "the chemistry registry didn't load " + id);
        return chemical;
    }

    private static AtmosphereNetwork room(GameTestHelper helper, OctPos pos) {
        AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(helper.getLevel()).getNetwork(pos);
        helper.assertTrue(room != null && !room.isWorldAtmosphere(), "the test shell didn't seal a room at " + pos);
        return room;
    }

    private static void flowing(GameTestHelper helper, BlockPos min, BlockPos max, Runnable body) {
        EmpiricCore.modules().subscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.FLOW);
        try {
            shell(helper.getLevel(), min, max);
            body.run();
        } finally {
            EmpiricCore.modules().unsubscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.FLOW);
            clear(helper.getLevel(), min, max);
        }
        helper.assertTrue(RoomFlowSystem.awakeCount(helper.getLevel()) == 0, "rooms stayed awake after flow was unsubscribed");
        helper.succeed();
    }

    private static BlockPos base(GameTestHelper helper) {
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        return new BlockPos(((origin.getX() >> 4) + 2) << 4, ((origin.getY() >> 4) + 2) << 4, ((origin.getZ() >> 4) + 2) << 4);
    }

    private static void shell(ServerLevel level, BlockPos min, BlockPos max) {
        BlockState stone = Blocks.STONE.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            boolean side = pos.getX() == min.getX() || pos.getX() == max.getX() || pos.getY() == min.getY() || pos.getY() == max.getY() || pos.getZ() == min.getZ() || pos.getZ() == max.getZ();
            level.setBlock(pos, side ? stone : air, FLAGS);
        }
    }

    private static void clear(ServerLevel level, BlockPos min, BlockPos max) {
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
        }
        AtmosphereSystem.ATMOSPHERE.get(level).flush();
        AtmosphereSystem.VOLUME.get(level).flush();
    }
}
