package xyz.volcanobay.empiric.api.move;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

/**
 * Carries data kept by position along with blocks that move, such as block modules, temperatures or the gas of a room.
 * Register one with {@code @Register("name")} on a static field. Whatever moves blocks calls
 * {@link xyz.volcanobay.empiric.system.BlockMoveSystem#capture} before the move and restores the result after it, so
 * every registered carrier takes its data from the old positions and puts it at the new ones.
 *
 * @param <T> what the carrier takes from the blocks
 */
public interface BlockCarrier<T> {

    /**
     * Takes this carrier's data from blocks that are about to move, or returns null if they have none. The blocks are
     * still in place. Data that would be lost or spill when they leave, such as a room's gas, can be taken out of the
     * world here.
     */
    @Nullable
    T capture(Level level, Set<BlockPos> blocks);

    /**
     * Puts the captured data at the blocks' new positions, once they have moved.
     */
    void restore(BlockMove move, T captured);

    /**
     * A carrier made of two functions.
     */
    static <T> BlockCarrier<T> of(BiFunction<Level, Set<BlockPos>, T> capture, BiConsumer<BlockMove, T> restore) {
        return new BlockCarrier<>() {
            @Override
            public T capture(Level level, Set<BlockPos> blocks) {
                return capture.apply(level, blocks);
            }

            @Override
            public void restore(BlockMove move, T captured) {
                restore.accept(move, captured);
            }
        };
    }
}
