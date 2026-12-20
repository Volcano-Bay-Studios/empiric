package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.network.NetworkSpace;
import xyz.volcanobay.empiric.api.network.VoxelSections;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.network.RegionGraph;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.FlowSystem;
import xyz.volcanobay.empiric.system.RoomFlowSystem;
import xyz.volcanobay.empiric.system.WorldModuleSystem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.stream.IntStream;

/**
 * Times the network graphs on scenes that stress them. These are building the graph from every loaded chunk, serial
 * and parallel section builds, blowing a crater into solid ground, sealing a 64³ room off open air and a 1000-block pipe. Runs with {@code EMPIRIC_BENCH=network}
 * and logs {@code NET_BENCH} lines.
 */
final class NetworkBenchmark {

    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int REPEATS = 5;
    private static final int EDITS = 20;

    private NetworkBenchmark() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("net_bench_build", NetworkBenchmark::build),
                test.apply("net_bench_crater", NetworkBenchmark::crater),
                test.apply("net_bench_room", NetworkBenchmark::room),
                test.apply("net_bench_pipe", NetworkBenchmark::pipe));
    }

    private static void build(GameTestHelper helper) {
        NetworkSpace<?> space = atmosphere(helper);
        double[] millis = new double[REPEATS];
        for (int i = 0; i < REPEATS; i++) {
            space.unload();
            long start = System.nanoTime();
            space.graph();
            millis[i] = (System.nanoTime() - start) / 1.0E6;
        }
        report("build", space, millis);
        List<LevelChunk> chunks = new ArrayList<>();
        List<Integer> indices = new ArrayList<>();
        WorldModuleSystem.forEachChunk(Side.SERVER, chunk -> {
            if (chunk.chunk().getLevel() == helper.getLevel()) {
                for (int index = 0; index < chunk.chunk().getSectionsCount(); index++) {
                    chunks.add(chunk.chunk());
                    indices.add(index);
                }
            }
        });
        int count = chunks.size();
        double[] serial = new double[REPEATS * 4];
        double[] parallel = new double[REPEATS * 4];
        for (int i = 0; i < serial.length; i++) {
            long start = System.nanoTime();
            for (int j = 0; j < count; j++) {
                VoxelSections.build(space.type(), chunks.get(j), indices.get(j));
            }
            serial[i] = (System.nanoTime() - start) / 1.0E6;
            start = System.nanoTime();
            VoxelSections.Prepared prepared = new VoxelSections.Prepared();
            for (int j = 0; j < count; j++) {
                VoxelSections.prepare(space.type(), chunks.get(j), indices.get(j), prepared);
            }
            IntStream.range(0, count).parallel().forEach(j -> prepared.build(chunks.get(j), indices.get(j)));
            parallel[i] = (System.nanoTime() - start) / 1.0E6;
        }
        report("sections_serial_" + count, space, serial);
        report("sections_parallel_" + count, space, parallel);
        helper.succeed();
    }

    private static void crater(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        NetworkSpace<?> space = atmosphere(helper);
        BlockPos base = base(helper);
        BlockPos min = base.offset(0, 0, 0);
        BlockPos max = base.offset(47, 23, 47);
        fill(level, min, max, Blocks.STONE.defaultBlockState());
        space.flush();
        BlockPos center = base.offset(24, 23, 24);
        double[] blast = new double[REPEATS];
        double[] refill = new double[REPEATS];
        for (int i = 0; i < REPEATS; i++) {
            sphere(level, center, 8, Blocks.AIR.defaultBlockState());
            blast[i] = timeFlush(space);
            sphere(level, center, 8, Blocks.STONE.defaultBlockState());
            refill[i] = timeFlush(space);
        }
        report("crater_blast", space, blast);
        report("crater_refill", space, refill);
        fill(level, min, max, Blocks.AIR.defaultBlockState());
        space.flush();
        helper.succeed();
    }

    private static void room(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        NetworkSpace<?> space = atmosphere(helper);
        BlockPos min = base(helper);
        BlockPos max = min.offset(65, 65, 65);
        BlockState stone = Blocks.STONE.defaultBlockState();
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            boolean shell = pos.getX() == min.getX() || pos.getX() == max.getX() || pos.getY() == min.getY() || pos.getY() == max.getY() || pos.getZ() == min.getZ() || pos.getZ() == max.getZ();
            if (shell) {
                level.setBlock(pos, stone, FLAGS);
            }
        }
        BlockPos hole = new BlockPos(min.getX() + 33, max.getY(), min.getZ() + 33);
        level.setBlock(hole, Blocks.AIR.defaultBlockState(), FLAGS);
        space.flush();
        BlockPos inside = hole.below(10);
        double[] seal = new double[REPEATS];
        double[] breach = new double[REPEATS];
        for (int i = 0; i < REPEATS; i++) {
            level.setBlock(hole, stone, FLAGS);
            seal[i] = timeFlush(space);
            level.setBlock(hole, Blocks.AIR.defaultBlockState(), FLAGS);
            breach[i] = timeFlush(space);
        }
        level.setBlock(hole, stone, FLAGS);
        space.flush();
        int room = space.componentAt(inside.getX() * 2L, inside.getY() * 2L, inside.getZ() * 2L);
        helper.assertTrue(room >= 0 && !space.touchesSky(room), "the 64³ room didn't seal");
        double[] edits = new double[EDITS];
        for (int i = 0; i < EDITS; i++) {
            BlockPos pos = min.offset(2 + i * 3, 30, 31);
            level.setBlock(pos, (i & 1) == 0 ? stone : Blocks.AIR.defaultBlockState(), FLAGS);
            edits[i] = timeFlush(space);
        }
        helper.assertTrue(space.componentAt(inside.getX() * 2L, inside.getY() * 2L, inside.getZ() * 2L) == room, "editing inside the room changed its id");
        report("room_seal_64", space, seal);
        report("room_breach_64", space, breach);
        report("room_edit_64", space, edits);
        flow(helper, inside, space);
        fill(level, min, max, Blocks.AIR.defaultBlockState());
        space.flush();
        helper.succeed();
    }

    private static void flow(GameTestHelper helper, BlockPos inside, NetworkSpace<?> space) {
        ServerLevel level = helper.getLevel();
        EmpiricCore.modules().subscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.FLOW);
        try {
            Chemical carbon = ChemicalRegistry.getChemical("empiric:carbon_dioxide");
            long start = System.nanoTime();
            RoomFlowSystem.inject(level, new OctPos(inside, 0), carbon, 100, 600);
            RoomFlowSystem.finishBuilds(level);
            double[] wake = {(System.nanoTime() - start) / 1.0E6};
            double[] ticks = new double[EDITS];
            for (int i = 0; i < EDITS; i++) {
                long tick = System.nanoTime();
                RoomFlowSystem.tick(level);
                ticks[i] = (System.nanoTime() - tick) / 1.0E6;
            }
            RoomFlowSystem.Stats stats = RoomFlowSystem.lastTick();
            report("flow_wake_64_cells_" + stats.cells(), space, wake);
            report("flow_tick_64_faces_" + stats.faces() + "_substeps_" + stats.substeps(), space, ticks);
        } finally {
            EmpiricCore.modules().unsubscribe(EmpiricTestModules.SUBSCRIBER, FlowSystem.FLOW);
        }
    }

    private static void pipe(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        NetworkSpace<?> space = EmpiricTestModules.PIPES.get(level);
        helper.assertTrue(space.graph() != null, "the test pipe network type isn't enabled");
        BlockPos base = base(helper).above(4);
        BlockState pipe = EmpiricTestBlocks.PIPE_BLOCK.get().defaultBlockState();
        List<BlockPos> path = new ArrayList<>();
        for (int row = 0; row < 32; row++) {
            for (int x = 0; x < 31; x++) {
                path.add(base.offset((row & 1) == 0 ? x : 30 - x, 0, row * 2));
            }
            if (row < 31) {
                path.add(base.offset((row & 1) == 0 ? 30 : 0, 0, row * 2 + 1));
            }
        }
        for (BlockPos pos : path) {
            level.setBlock(pos, pipe, FLAGS);
        }
        double[] place = {timeFlush(space)};
        BlockPos middle = path.get(path.size() / 2);
        double[] split = new double[REPEATS];
        double[] merge = new double[REPEATS];
        for (int i = 0; i < REPEATS; i++) {
            level.setBlock(middle, Blocks.AIR.defaultBlockState(), FLAGS);
            split[i] = timeFlush(space);
            level.setBlock(middle, pipe, FLAGS);
            merge[i] = timeFlush(space);
        }
        int network = space.componentAt(path.getFirst().getX() * 2L, path.getFirst().getY() * 2L, path.getFirst().getZ() * 2L);
        helper.assertTrue(network >= 0 && space.octCount(network) == path.size() * 8L, "the pipe has " + (network < 0 ? 0 : space.octCount(network) / 8) + " blocks instead of " + path.size());
        report("pipe_place_" + path.size(), space, place);
        report("pipe_split_" + path.size(), space, split);
        report("pipe_merge_" + path.size(), space, merge);
        for (BlockPos pos : path) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
        }
        space.flush();
        helper.succeed();
    }

    private static NetworkSpace<?> atmosphere(GameTestHelper helper) {
        NetworkSpace<?> space = AtmosphereSystem.ATMOSPHERE.get(helper.getLevel());
        helper.assertTrue(space.graph() != null, "the atmosphere network type isn't enabled");
        return space;
    }

    private static BlockPos base(GameTestHelper helper) {
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        return new BlockPos(((origin.getX() >> 4) + 2) << 4, ((origin.getY() >> 4) + 2) << 4, ((origin.getZ() >> 4) + 2) << 4);
    }

    private static void fill(ServerLevel level, BlockPos min, BlockPos max, BlockState state) {
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            level.setBlock(pos, state, FLAGS);
        }
    }

    private static void sphere(ServerLevel level, BlockPos center, int radius, BlockState state) {
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius))) {
            if (pos.distSqr(center) <= radius * radius) {
                level.setBlock(pos, state, FLAGS);
            }
        }
    }

    private static double timeFlush(NetworkSpace<?> space) {
        long start = System.nanoTime();
        space.flush();
        return (System.nanoTime() - start) / 1.0E6;
    }

    private static void report(String scenario, NetworkSpace<?> space, double[] millis) {
        double[] sorted = millis.clone();
        Arrays.sort(sorted);
        double mean = Arrays.stream(millis).average().orElse(0);
        RegionGraph graph = space.graph();
        Empiric.LOGGER.info("NET_BENCH scenario={} type={} runs={} mean_ms={} p50_ms={} max_ms={} components={} nodes={} edges={} kib={}",
                scenario, space.type().id(), millis.length, round(mean), round(sorted[sorted.length / 2]), round(sorted[sorted.length - 1]),
                graph == null ? 0 : graph.componentCount(), graph == null ? 0 : graph.nodeCount(), graph == null ? 0 : graph.edgeCount(), graph == null ? 0 : graph.memoryBytes() / 1024);
    }

    private static double round(double value) {
        return Math.round(value * 1000) / 1000.0;
    }
}
