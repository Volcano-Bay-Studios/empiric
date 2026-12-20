package xyz.volcanobay.empiric.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.chemistry.Chemical;
import xyz.volcanobay.empiric.api.chemistry.ChemicalRegistry;
import xyz.volcanobay.empiric.api.move.BlockMove;
import xyz.volcanobay.empiric.api.oct.OctLevel;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.system.AtmosphereSystem;
import xyz.volcanobay.empiric.system.BlockMoveSystem;
import xyz.volcanobay.empiric.system.TemperatureSystem;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * Blocks moved by {@link BlockMoveSystem#carry}, the hook for mods that land a rocket or send blocks to another
 * dimension.
 */
final class MoveGameTests {

    private static final int FLAGS = 3;

    private MoveGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(test.apply("move_to_another_dimension", helper -> helper.runAfterDelay(2, () -> toAnotherDimension(helper))));
    }

    /**
     * A sealed stone shell with carbon dioxide inside, a hot block, a block module and an oct module beside it moves from
     * the test level to the End, and everything arrives at the new place.
     */
    private static void toAnotherDimension(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerLevel end = level.getServer().getLevel(Level.END);
        helper.assertTrue(end != null, "the server has no End");
        BlockPos anchor = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos target = new BlockPos(anchor.getX(), 120, anchor.getZ());
        UnaryOperator<BlockPos> moved = pos -> target.offset(pos.subtract(anchor));
        List<BlockPos> blocks = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(anchor, anchor.offset(2, 2, 2))) {
            if (!pos.equals(anchor.offset(1, 1, 1))) {
                level.setBlock(pos, Blocks.STONE.defaultBlockState(), FLAGS);
                blocks.add(pos.immutable());
            }
        }
        BlockPos marked = anchor.offset(2, 2, 2);
        BlockPos hot = anchor.offset(2, 0, 0);
        OctPos oct = new OctPos(anchor.offset(3, 1, 1), 0);
        OctPos inside = new OctPos(anchor.offset(1, 1, 1), 0);
        BlockState pipe = EmpiricTestBlocks.PIPE.get().defaultBlockState();
        OctLevel.get(level).setOctState(oct.pos(), oct.octant(), pipe);
        blocks.add(oct.pos());
        int chunkX = target.getX() >> 4;
        int chunkZ = target.getZ() >> 4;
        end.setChunkForced(chunkX, chunkZ, true);
        end.getChunk(chunkX, chunkZ);
        try {
            EmpiricTestModules.MARKER.attach(level, marked).ticks = 1000;
            EmpiricTestModules.OCT_MARKER.attach(level, oct).label = "carried";
            for (int octant = 0; octant < 8; octant++) {
                TemperatureSystem.setKelvin(level, new OctPos(hot, octant), 450);
            }
            AtmosphereSystem.ATMOSPHERE.get(level).flush();
            AtmosphereNetwork room = AtmosphereSystem.ATMOSPHERE.get(level).getNetwork(inside);
            helper.assertTrue(room != null && !room.isWorldAtmosphere(), "the shell didn't seal a room");
            Chemical carbon = ChemicalRegistry.getChemical("empiric:carbon_dioxide");
            helper.assertTrue(carbon != null, "the chemistry registry didn't load carbon dioxide");
            room.getVolume().addChemical(carbon, 20, Volume.State.GAS);
            room.markDirty();

            BlockMoveSystem.carry(new BlockMove(level, end, Set.copyOf(blocks), moved), () -> {
                for (BlockPos pos : blocks) {
                    if (pos.equals(oct.pos())) {
                        OctLevel.get(end).setOctState(moved.apply(pos), oct.octant(), pipe);
                    } else {
                        end.setBlock(moved.apply(pos), level.getBlockState(pos), FLAGS);
                    }
                }
                for (BlockPos pos : blocks) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
                }
            });

            EmpiricTestModules.Marker marker = EmpiricTestModules.MARKER.get(end, moved.apply(marked));
            helper.assertTrue(marker != null && marker.ticks >= 1000, "the block module didn't move: " + marker);
            helper.assertTrue(EmpiricTestModules.MARKER.get(level, marked) == null, "the block module stayed behind");
            EmpiricTestModules.OctMarker octMarker = EmpiricTestModules.OCT_MARKER.get(end, new OctPos(moved.apply(oct.pos()), oct.octant()));
            helper.assertTrue(octMarker != null && "carried".equals(octMarker.label), "the oct module didn't move: " + octMarker);
            double kelvin = TemperatureSystem.kelvin(end, new OctPos(moved.apply(hot), 0));
            helper.assertTrue(Math.abs(kelvin - 450) < 0.01, "the heat didn't move, the block is at " + kelvin + " K");
            AtmosphereNetwork arrived = AtmosphereSystem.ATMOSPHERE.get(end).getNetwork(new OctPos(moved.apply(inside.pos()), inside.octant()));
            helper.assertTrue(arrived != null && !arrived.isWorldAtmosphere(), "the moved shell holds no room");
            double moles = arrived.getVolume().getChemicalAmount(carbon, Volume.State.GAS);
            helper.assertTrue(Math.abs(moles - 20) < 0.01, "the room's gas didn't move, it holds " + moles + " mol of carbon dioxide");
            helper.succeed();
        } finally {
            for (BlockPos pos : blocks) {
                end.setBlock(moved.apply(pos), Blocks.AIR.defaultBlockState(), FLAGS);
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
            }
            end.setChunkForced(chunkX, chunkZ, false);
        }
    }
}
