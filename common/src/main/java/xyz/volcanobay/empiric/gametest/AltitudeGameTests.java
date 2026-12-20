package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import xyz.volcanobay.empiric.api.atmosphere.LevelAtmosphere;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.flow.OutdoorWake;
import xyz.volcanobay.empiric.api.atmosphere.volume.PlanetAtmosphereVolume;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.api.temperature.TemperatureModule;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.OutdoorWakeSystem;
import xyz.volcanobay.empiric.system.RoomFlowSystem;
import xyz.volcanobay.empiric.system.TemperatureSystem;

import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Open air that thins and cools with height, by a level atmosphere's scale height and lapse rate. Each test changes the
 * overworld's atmosphere entry for its run and puts it back after, so they run isolated.
 */
final class AltitudeGameTests {

    private static final double LAPSE = 0.2;
    private static final double RISE = 100;

    private AltitudeGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("altitude_air_by_height", AltitudeGameTests::airByHeight),
                test.apply("altitude_blocks_rest_by_height", AltitudeGameTests::blocksRestByHeight),
                test.apply("altitude_wake_air_by_height", AltitudeGameTests::wakeAirByHeight));
    }

    private static void airByHeight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        LevelAtmosphere air = AtmosphereSystem.levelAtmosphere(level);
        Volume reservoir = new PlanetAtmosphereVolume();
        helper.assertTrue(AtmosphereSystem.outsideAt(level, reservoir, 1000) == reservoir, "air that doesn't change with height still got a copy by height");
        withAir(air, air.seaLevel, 500, LAPSE, () -> {
            LevelAtmosphere high = AtmosphereSystem.ambientAt(level, air.seaLevel + RISE);
            double pressure = air.pressure * Math.exp(-RISE / 500);
            helper.assertTrue(Math.abs(high.pressure - pressure) < 1.0E-9 * pressure, "the air " + RISE + " blocks up is at " + high.pressure + " kPa, not " + pressure);
            helper.assertTrue(Math.abs(high.temperature - (air.temperature - LAPSE * RISE)) < 1.0E-9, "the air " + RISE + " blocks up is at " + high.temperature + " C");
            helper.assertTrue(AtmosphereSystem.ambientAt(level, air.seaLevel + 1.0E7).temperature == air.minTemperature, "the air didn't stop cooling at the coldest it gets");
            Volume outside = AtmosphereSystem.outsideAt(level, reservoir, air.seaLevel + RISE);
            helper.assertTrue(outside != reservoir && outside.isReservoir(), "open air by height isn't a reservoir of its own");
            helper.assertTrue(Math.abs(outside.getGasPressure() - pressure * 1000) < 0.01 * pressure * 1000, "open air " + RISE + " blocks up holds " + outside.getGasPressure() + " Pa, not " + pressure * 1000);
            helper.assertTrue(Math.abs(outside.getTemperature() - (high.temperature + 273.15)) < 0.01, "open air " + RISE + " blocks up is at " + outside.getTemperature() + " K");
        });
        helper.succeed();
    }

    /**
     * A stone block {@link #RISE} blocks above sea level rests at that height's air temperature, and a block set to the
     * sea level temperature cools to it.
     */
    private static void blocksRestByHeight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        LevelAtmosphere air = AtmosphereSystem.levelAtmosphere(level);
        BlockPos block = helper.absolutePos(new BlockPos(1, 2, 1));
        int chunkX = block.getX() >> 4;
        int chunkZ = block.getZ() >> 4;
        int section = level.getSectionIndex(block.getY());
        double height = TemperatureSystem.sectionHeight(level, chunkX, chunkZ, section);
        try {
            withAir(air, height - RISE, 0, LAPSE, () -> {
                double sea = TemperatureSystem.restingKelvin(level);
                double expected = TemperatureSystem.restingKelvin(level, height);
                double drop = LAPSE * RISE;
                helper.assertTrue(TemperatureSystem.variesWithHeight(level), "the level's air doesn't change with height");
                helper.assertTrue(Math.abs(sea - expected - drop) < 0.06, String.format(Locale.ROOT, "air %.0f blocks up rests at %.2f K, sea level at %.2f K", RISE, expected, sea));
                level.setBlock(block, Blocks.STONE.defaultBlockState(), 2);
                OctPos oct = new OctPos(block, 0);
                helper.assertTrue(Math.abs(TemperatureSystem.kelvin(level, oct) - expected) < 1.0E-9, "a stone with no heat is at " + TemperatureSystem.kelvin(level, oct) + " K, not its height's " + expected);
                TemperatureSystem.setTimeScale(world -> 5000);
                for (int octant = 0; octant < 8; octant++) {
                    TemperatureSystem.setKelvin(level, new OctPos(block, octant), sea);
                }
                TemperatureModule module = TemperatureSystem.module(level, chunkX, chunkZ, false);
                helper.assertTrue(module != null, "setting the stone's temperature made no module");
                for (int tick = 0; tick < 600; tick++) {
                    TemperatureSystem.step(level, List.of(module));
                }
                double settled = TemperatureSystem.kelvin(level, oct);
                helper.assertTrue(Math.abs(settled - expected) < 1, String.format(Locale.ROOT, "a stone set to sea level's %.2f K reached %.2f K, its height's air is at %.2f K", sea, settled, expected));
            });
            helper.succeed();
        } finally {
            TemperatureSystem.setTimeScale(null);
            TemperatureModule module = TemperatureSystem.module(level, chunkX, chunkZ, false);
            if (module != null) {
                for (int index : module.sections.keySet().toIntArray()) {
                    module.removeSection(index);
                }
                TemperatureSystem.TEMPERATURE.detach(module.attachment());
            }
            level.setBlock(block, Blocks.AIR.defaultBlockState(), 2);
        }
    }

    /**
     * A wake made {@link #RISE} blocks above sea level holds that height's air, not sea level's.
     */
    private static void wakeAirByHeight(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        ServerLevel level = helper.getLevel();
        LevelAtmosphere air = AtmosphereSystem.levelAtmosphere(level);
        OctPos fan = new OctPos(min.offset(4, 4, 4), 0);
        withAir(air, fan.pos().getY() - RISE, 0, LAPSE, () -> FlowGameTests.flowing(helper, min, min, () -> {
            OutdoorWake wake = null;
            for (int tick = 0; tick < 40 && wake == null; tick++) {
                RoomFlowSystem.blow(level, fan, Direction.EAST, 10);
                AtmosphereSystem.ATMOSPHERE.get(level).flush();
                RoomFlowSystem.tick(level);
                OutdoorWakeSystem.awaitBuilds(level);
                wake = OutdoorWakeSystem.at(level, fan);
                if (wake != null && wake.field() == null) {
                    wake = null;
                }
            }
            helper.assertTrue(wake != null, "the fan made no wake");
            double expected = AtmosphereSystem.ambientAt(level, wake.baseHeight()).temperature + 273.15;
            double sea = air.temperature + 273.15;
            helper.assertTrue(Math.abs(wake.ambientKelvin() - expected) < 0.5, String.format(Locale.ROOT, "the wake's still air is at %.2f K, its height's air at %.2f K and sea level's at %.2f K", wake.ambientKelvin(), expected, sea));
            helper.assertTrue(sea - wake.ambientKelvin() > LAPSE * RISE / 2, "the wake still holds sea level's air");
        }));
    }

    /**
     * Runs the body with the atmosphere's height settings changed, and puts them back after.
     */
    private static void withAir(LevelAtmosphere air, double seaLevel, double scaleHeight, double lapseRate, Runnable body) {
        double oldSea = air.seaLevel;
        double oldScale = air.scaleHeight;
        double oldLapse = air.lapseRate;
        try {
            air.seaLevel = seaLevel;
            air.scaleHeight = scaleHeight;
            air.lapseRate = lapseRate;
            body.run();
        } finally {
            air.seaLevel = oldSea;
            air.scaleHeight = oldScale;
            air.lapseRate = oldLapse;
        }
    }
}
