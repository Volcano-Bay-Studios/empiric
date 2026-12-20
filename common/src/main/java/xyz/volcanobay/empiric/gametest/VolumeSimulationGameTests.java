package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.system.SystemPhase;
import xyz.volcanobay.empiric.core.system.UnitInfo;
import xyz.volcanobay.empiric.system.AtmosphereSystem;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Every volume simulates on its own, settles once nothing changes, and wakes when something does.
 */
final class VolumeSimulationGameTests {

    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private VolumeSimulationGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("volume_simulation_units_per_holder", VolumeSimulationGameTests::unitsPerHolder),
                test.apply("volume_simulation_sleeping_room_reacts", VolumeSimulationGameTests::sleepingRoomReacts),
                test.apply("volume_simulation_settles_and_wakes", VolumeSimulationGameTests::settlesAndWakes));
    }

    private static void unitsPerHolder(GameTestHelper helper) {
        List<UnitInfo> units = EmpiricCore.engine().systems().describe(Side.SERVER);
        String room = "volume_simulation#simulate[" + AtmosphereSystem.ATMOSPHERE.moduleType().id() + "]";
        long count = units.stream().filter(unit -> unit.id().contains("volume_simulation#simulate[")).count();
        helper.assertTrue(units.stream().anyMatch(unit -> unit.id().endsWith(room) && unit.parallel()), "rooms have no parallel volume simulation unit, units: " + count);
        helper.assertTrue(count >= 4, "only " + count + " volume holder types got a simulation unit");
        helper.succeed();
    }

    private static void sleepingRoomReacts(GameTestHelper helper) {
        room(helper, (room, volume) -> {
            Chemical hydrogen = chemical(helper, "empiric:hydrogen");
            Chemical water = chemical(helper, "empiric:water");
            volume.addChemical(hydrogen, 20, Volume.State.GAS);
            volume.setTemperature(900);
            double before = volume.getChemicalAmount(water, Volume.State.GAS);
            for (int tick = 0; tick < 40; tick++) {
                late();
            }
            helper.assertTrue(room.flowField() == null, "the room's gas started flowing without flow subscribed");
            double made = volume.getChemicalAmount(water, Volume.State.GAS) - before;
            helper.assertTrue(made > 1, "the hot room made only " + made + " mol of water from its hydrogen");
            helper.assertTrue(volume.getChemicalAmount(hydrogen, Volume.State.GAS) < 19, "the hydrogen wasn't used up");
        });
    }

    private static void settlesAndWakes(GameTestHelper helper) {
        room(helper, (room, volume) -> {
            Chemical hydrogen = chemical(helper, "empiric:hydrogen");
            volume.addChemical(hydrogen, 5, Volume.State.GAS);
            helper.assertFalse(volume.isSettled(), "a changed volume counted as settled");
            late();
            int version = volume.version();
            helper.assertTrue(volume.isSettled(), "a cool room with nothing to react didn't settle");
            late();
            helper.assertTrue(volume.version() == version, "a settled volume was stepped and changed");
            volume.addChemical(hydrogen, 1, Volume.State.GAS);
            helper.assertFalse(volume.isSettled(), "adding gas didn't wake the volume");
            volume.setTemperature(900);
            late();
            helper.assertFalse(volume.isSettled(), "the hot volume settled while it reacted");
        });
    }

    private static void late() {
        EmpiricCore.engine().systems().run(Side.SERVER, SystemPhase.LATE, 1.0 / 20);
    }

    private static Chemical chemical(GameTestHelper helper, String id) {
        Chemical chemical = ChemicalRegistry.getChemical(id);
        helper.assertTrue(chemical != null, "the chemistry registry didn't load " + id);
        return chemical;
    }

    private static void room(GameTestHelper helper, BiConsumerRoom body) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        BlockPos min = new BlockPos(((origin.getX() >> 4) + 2) << 4, ((origin.getY() >> 4) + 2) << 4, ((origin.getZ() >> 4) + 2) << 4);
        BlockPos max = min.offset(5, 5, 5);
        BlockState stone = Blocks.STONE.defaultBlockState();
        try {
            for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
                boolean side = pos.getX() == min.getX() || pos.getX() == max.getX() || pos.getY() == min.getY() || pos.getY() == max.getY() || pos.getZ() == min.getZ() || pos.getZ() == max.getZ();
                level.setBlock(pos, side ? stone : Blocks.AIR.defaultBlockState(), FLAGS);
            }
            AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(new OctPos(min.offset(2, 2, 2), 0));
            helper.assertTrue(room != null && !room.isWorldAtmosphere(), "the test shell didn't seal a room");
            body.accept(room, room.getVolume());
        } finally {
            for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
            }
            AtmosphereSystem.ATMOSPHERE.get(level).flush();
        }
        helper.succeed();
    }

    @FunctionalInterface
    private interface BiConsumerRoom {

        void accept(AtmosphereNetwork room, Volume volume);
    }
}
