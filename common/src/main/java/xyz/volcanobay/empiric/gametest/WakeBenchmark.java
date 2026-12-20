package xyz.volcanobay.empiric.gametest;

import it.unimi.dsi.fastutil.ints.Int2IntRBTreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.atmosphere.flow.OutdoorWake;
import xyz.volcanobay.empiric.api.atmosphere.flow.RoomField;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.flow.GasField;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.OutdoorWakeSystem;
import xyz.volcanobay.empiric.system.RoomFlowSystem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Times one field step of a full outdoor wake, with its mixed cell sizes, and of a sealed room of uniform 2 m cells,
 * each with advection on and off. Runs with {@code EMPIRIC_BENCH=flow} and logs {@code FLOW_BENCH} lines. Run it alone
 * with {@code EMPIRIC_TESTS=flow_bench}, since its scenes are larger than a test's usual space.
 */
final class WakeBenchmark {

    private static final int WARMUP_TICKS = 400;
    private static final int SAMPLES = 120;
    private static final GasField.Settings NO_ADVECTION = withoutAdvection();

    private WakeBenchmark() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("flow_bench_wake", WakeBenchmark::wake),
                test.apply("flow_bench_room", WakeBenchmark::room));
    }

    private static void wake(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        List<ChunkPos> forced = force(helper.getLevel(), min.offset(-16, 0, -32), min.offset(96, 0, 48));
        try {
            FlowGameTests.flowing(helper, min, min, () -> {
                ServerLevel level = helper.getLevel();
                OctPos fan = new OctPos(min.offset(4, 6, 4), 0);
                Runnable drive = () -> {
                    RoomFlowSystem.blow(level, fan, Direction.EAST, 40);
                    tick(level);
                    OutdoorWakeSystem.awaitBuilds(level);
                };
                for (int tick = 0; tick < WARMUP_TICKS; tick++) {
                    drive.run();
                }
                measure(helper, "wake", drive, () -> largestWake(level));
            });
        } finally {
            release(helper.getLevel(), forced);
        }
    }

    private static void room(GameTestHelper helper) {
        BlockPos min = FlowGameTests.base(helper);
        BlockPos max = min.offset(33, 17, 33);
        List<ChunkPos> forced = force(helper.getLevel(), min, max);
        try {
            FlowGameTests.flowing(helper, min, max, () -> {
                ServerLevel level = helper.getLevel();
                OctPos fan = new OctPos(min.offset(4, 6, 16), 0);
                Runnable drive = () -> {
                    RoomFlowSystem.blow(level, fan, Direction.EAST, 40);
                    tick(level);
                };
                for (int tick = 0; tick < WARMUP_TICKS; tick++) {
                    drive.run();
                }
                measure(helper, "room", drive, () -> FlowGameTests.room(helper, fan).flowField());
            });
        } finally {
            release(helper.getLevel(), forced);
        }
    }

    /**
     * Runs the scene's own ticks and, after each, times one more step of its field, with advection on and off in turn.
     */
    private static void measure(GameTestHelper helper, String scene, Runnable drive, Supplier<RoomField> field) {
        double[] nanos = new double[2];
        long[] substeps = new long[2];
        long cellSubsteps = 0;
        for (int sample = 0; sample < SAMPLES; sample++) {
            drive.run();
            RoomField current = field.get();
            helper.assertTrue(current != null, "the " + scene + " has no field to time");
            int variant = sample & 1;
            long start = System.nanoTime();
            current.step(RoomFlowSystem.DT, variant == 0 ? GasField.Settings.DEFAULT : NO_ADVECTION);
            nanos[variant] += System.nanoTime() - start;
            substeps[variant] += current.lastSubsteps();
            if (variant == 0) {
                cellSubsteps += (long) current.cellCount() * current.lastSubsteps();
            }
        }
        RoomField last = field.get();
        Int2IntRBTreeMap spans = new Int2IntRBTreeMap();
        last.forEachWholeCell((cell, x, y, z, mask, span) -> spans.addTo(span * 2, 1));
        int half = SAMPLES / 2;
        double withMs = nanos[0] / half / 1.0E6;
        double withoutMs = nanos[1] / half / 1.0E6;
        Empiric.LOGGER.info("FLOW_BENCH scene={} cells={} faces={} sizes_m={} step_ms={} no_advection_ms={} substeps={} no_advection_substeps={} us_per_cell_substep={} advection_share={}",
                scene, last.cellCount(), last.faceCount(), spans,
                format(withMs), format(withoutMs),
                format((double) substeps[0] / half), format((double) substeps[1] / half),
                format(nanos[0] / 1.0E3 / Math.max(1, cellSubsteps)),
                format(1 - withoutMs / withMs));
    }

    private static RoomField largestWake(ServerLevel level) {
        RoomField largest = null;
        for (OutdoorWake wake : OutdoorWakeSystem.wakes(level)) {
            if (wake.field() != null && (largest == null || wake.field().cellCount() > largest.cellCount())) {
                largest = wake.field();
            }
        }
        return largest;
    }

    private static void tick(ServerLevel level) {
        AtmosphereSystem.ATMOSPHERE.get(level).flush();
        RoomFlowSystem.tick(level);
    }

    /**
     * Forces and loads the chunks between two corners that aren't forced yet, and returns those it forced.
     */
    private static List<ChunkPos> force(ServerLevel level, BlockPos from, BlockPos to) {
        List<ChunkPos> forced = new ArrayList<>();
        for (int x = from.getX() >> 4; x <= to.getX() >> 4; x++) {
            for (int z = from.getZ() >> 4; z <= to.getZ() >> 4; z++) {
                ChunkPos chunk = new ChunkPos(x, z);
                if (!level.getForcedChunks().contains(chunk.toLong())) {
                    level.setChunkForced(x, z, true);
                    forced.add(chunk);
                }
                level.getChunk(x, z);
            }
        }
        return forced;
    }

    private static void release(ServerLevel level, List<ChunkPos> forced) {
        for (ChunkPos chunk : forced) {
            level.setChunkForced(chunk.x, chunk.z, false);
        }
    }

    private static GasField.Settings withoutAdvection() {
        GasField.Settings d = GasField.Settings.DEFAULT;
        return new GasField.Settings(d.gravity(), d.drag(), d.maxSubsteps(), d.courant(), d.outflowLimit(), d.gamma(), d.bulkViscosity(), d.eddyViscosity(), 0);
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.3f", value);
    }
}
