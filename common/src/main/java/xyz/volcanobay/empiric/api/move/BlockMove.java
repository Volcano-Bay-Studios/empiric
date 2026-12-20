package xyz.volcanobay.empiric.api.move;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import xyz.volcanobay.empiric.api.oct.OctPos;

import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * Blocks that were moved by a translation, as when Sable splits them off into a new sub-level, or sent to the same
 * shape in another level. Whatever moved them builds it and hands it to
 * {@link xyz.volcanobay.empiric.system.BlockMoveSystem.Captured#restore}, or to
 * {@link xyz.volcanobay.empiric.system.BlockMoveSystem#carry} with the move itself.
 *
 * @param from   the level the blocks left
 * @param to     the level the blocks are in now, which may be the same one
 * @param blocks where the blocks were, in {@code from}
 * @param target where a block that was at a position in {@code from} is now, in {@code to}
 */
public record BlockMove(Level from, Level to, Set<BlockPos> blocks, UnaryOperator<BlockPos> target) {

    public BlockMove {
        blocks = Set.copyOf(blocks);
    }

    /**
     * Whether the block at {@code pos} in {@code from} moved.
     */
    public boolean moved(BlockPos pos) {
        return blocks.contains(pos);
    }

    /**
     * Where a moved block at {@code pos} in {@code from} is now.
     */
    public BlockPos newPos(BlockPos pos) {
        return target.apply(pos);
    }

    /**
     * Where a moved oct is now. Octants keep their place in the block, since the move is a translation.
     */
    public OctPos newPos(OctPos pos) {
        return new OctPos(newPos(pos.pos()), pos.octant());
    }
}
