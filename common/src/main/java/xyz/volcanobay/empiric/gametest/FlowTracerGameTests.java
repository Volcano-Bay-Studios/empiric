package xyz.volcanobay.empiric.gametest;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.util.RandomSource;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.client.flow.ClientFlowField;
import xyz.volcanobay.empiric.client.flow.FlowTracer;
import xyz.volcanobay.empiric.core.spatial.OctreeMasks;
import xyz.volcanobay.empiric.networking.packet.FlowFieldS2CPacket;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Flow tracers moving through made-up flow cells, without a client.
 */
final class FlowTracerGameTests {

    private FlowTracerGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("tracer_slides_along_floor", FlowTracerGameTests::floor),
                test.apply("tracer_splits_around_block", FlowTracerGameTests::split),
                test.apply("tracer_fades_outside_flow", FlowTracerGameTests::fade),
                test.apply("tracer_goes_into_vent", FlowTracerGameTests::vent));
    }

    private static void floor(GameTestHelper helper) {
        ClientFlowField field = new ClientFlowField((x, y, z) -> false);
        field.update(cells(32, 8, 8, (x, y, z) -> y >= 2, (x, y, z, out) -> out.set(5, -3, 0)));
        Vector3d position = new Vector3d(1, 2, 2);
        Vector3d velocity = new Vector3d();
        FlowTracer tracer = new FlowTracer();
        RandomSource random = RandomSource.create(1);
        for (int tick = 0; tick < 40; tick++) {
            boolean alive = tracer.step(field, position, velocity, random, FlowTracer.Settings.DEFAULT);
            helper.assertTrue(alive, "a tracer in the flow was removed at tick " + tick);
            position.add(velocity);
            helper.assertTrue(field.passable(position.x, position.y, position.z), "a tracer entered a closed oct at " + position);
            helper.assertTrue(position.y >= 1, "a tracer went through the floor to " + position);
        }
        helper.assertTrue(position.y < 1.2, "a tracer blown into the floor didn't settle on it, it's at " + position);
        helper.assertTrue(position.x > 6, "a tracer blown along the floor at 5 m/s only got to " + position + " in 2 s");
        helper.succeed();
    }

    private static void split(GameTestHelper helper) {
        ClientFlowField field = new ClientFlowField((x, y, z) -> false);
        field.update(cells(32, 4, 16, (x, y, z) -> x < 12 || x >= 16 || z < 6 || z >= 10, FlowTracerGameTests::around));
        RandomSource random = RandomSource.create(7);
        int left = 0;
        int right = 0;
        int tracers = 200;
        for (int i = 0; i < tracers; i++) {
            Vector3d position = new Vector3d(1 + random.nextDouble(), 0.25 + random.nextDouble() * 1.5, 3.75 + random.nextDouble() * 0.5);
            Vector3d velocity = new Vector3d();
            FlowTracer tracer = new FlowTracer();
            for (int tick = 0; tick < 200 && position.x < 10; tick++) {
                if (!tracer.step(field, position, velocity, random, FlowTracer.Settings.DEFAULT)) {
                    break;
                }
                position.add(velocity);
                helper.assertTrue(field.passable(position.x, position.y, position.z), "a tracer entered the block at " + position);
            }
            if (position.x >= 10) {
                if (position.z < 4) {
                    left++;
                } else {
                    right++;
                }
            }
        }
        helper.assertTrue(left >= tracers / 4 && right >= tracers / 4, "of " + tracers + " tracers sent at a block, " + left + " went past one side and " + right + " the other");
        helper.succeed();
    }

    private static void fade(GameTestHelper helper) {
        ClientFlowField field = new ClientFlowField((x, y, z) -> false);
        Vector3d position = new Vector3d(100, 100, 100);
        Vector3d velocity = new Vector3d();
        FlowTracer tracer = new FlowTracer();
        RandomSource random = RandomSource.create(3);
        int ticks = 0;
        while (tracer.step(field, position, velocity, random, FlowTracer.Settings.DEFAULT) && ticks < 100) {
            position.add(velocity);
            ticks++;
        }
        int expected = FlowTracer.Settings.DEFAULT.fadeTicks() - 1;
        helper.assertTrue(ticks == expected, "a tracer outside the flow lasted " + ticks + " ticks, not " + expected);
        helper.succeed();
    }

    /**
     * A current along x at 3 m/s that turns away from z = 4 just before the block and back after it.
     */
    private static void around(long octX, long octY, long octZ, Vector3d out) {
        double x = (octX + 2) * 0.5;
        double z = (octZ + 2) * 0.5;
        double sideways = 0;
        if (x > 4 && x < 6) {
            sideways = Math.signum(z - 4) * 2.5;
        } else if (x > 8 && x < 10) {
            sideways = -Math.signum(z - 4) * 2.5;
        }
        out.set(3, 0, sideways);
    }

    /**
     * Gas blowing at a wall. A tracer carried at it goes in where the cell by the wall has a vent, and stays in the
     * flow against a plain wall.
     */
    private static void vent(GameTestHelper helper) {
        for (boolean opening : new boolean[]{true, false}) {
            ClientFlowField field = new ClientFlowField((x, y, z) -> false);
            field.update(cells(24, 8, 8, (x, y, z) -> x < 22, (x, y, z, out) -> out.set(4, 0, 0), (x, y, z) -> opening && x == 20));
            Vector3d position = new Vector3d(1, 2, 2);
            Vector3d velocity = new Vector3d();
            FlowTracer tracer = new FlowTracer();
            RandomSource random = RandomSource.create(3);
            int gone = -1;
            for (int tick = 0; tick < 100 && gone < 0; tick++) {
                if (!tracer.step(field, position, velocity, random, FlowTracer.Settings.DEFAULT)) {
                    gone = tick;
                }
                position.add(velocity);
            }
            if (opening) {
                helper.assertTrue(gone >= 0, "a tracer blown at a vent didn't go in, it's at " + position);
            } else {
                helper.assertTrue(gone < 0, "a tracer blown at a plain wall vanished at tick " + gone);
            }
        }
        helper.succeed();
    }

    private static List<FlowFieldS2CPacket.Cell> cells(int sizeX, int sizeY, int sizeZ, OctTest open, CellVelocity velocity) {
        return cells(sizeX, sizeY, sizeZ, open, velocity, (x, y, z) -> false);
    }

    /**
     * Cells over {@code sizeX × sizeY × sizeZ} octs from the origin, holding the octs {@code open} accepts, with each
     * cell's velocity from {@code velocity} given the cell's first oct, and an opening where {@code opening} accepts it.
     */
    private static List<FlowFieldS2CPacket.Cell> cells(int sizeX, int sizeY, int sizeZ, OctTest open, CellVelocity velocity, OctTest opening) {
        List<FlowFieldS2CPacket.Cell> cells = new ArrayList<>();
        Vector3d cellVelocity = new Vector3d();
        for (int cellX = 0; cellX < sizeX; cellX += 4) {
            for (int cellY = 0; cellY < sizeY; cellY += 4) {
                for (int cellZ = 0; cellZ < sizeZ; cellZ += 4) {
                    long mask = 0;
                    for (int x = 0; x < 4; x++) {
                        for (int y = 0; y < 4; y++) {
                            for (int z = 0; z < 4; z++) {
                                if (open.test(cellX + x, cellY + y, cellZ + z)) {
                                    mask |= OctreeMasks.bit(x, y, z);
                                }
                            }
                        }
                    }
                    if (mask == 0) {
                        continue;
                    }
                    velocity.at(cellX, cellY, cellZ, cellVelocity);
                    cells.add(new FlowFieldS2CPacket.Cell(cellX, cellY, cellZ, mask, (float) cellVelocity.x, (float) cellVelocity.y, (float) cellVelocity.z, opening.test(cellX, cellY, cellZ)));
                }
            }
        }
        return cells;
    }

    @FunctionalInterface
    private interface OctTest {

        boolean test(long x, long y, long z);
    }

    @FunctionalInterface
    private interface CellVelocity {

        void at(long x, long y, long z, Vector3d out);
    }
}
