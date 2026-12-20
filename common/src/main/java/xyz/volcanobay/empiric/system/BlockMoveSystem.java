package xyz.volcanobay.empiric.system;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import xyz.volcanobay.empiric.api.move.BlockCarrier;
import xyz.volcanobay.empiric.api.move.BlockMove;

import java.util.*;

/**
 * Runs every registered {@link BlockCarrier} for blocks that move, so what Empiric and its addons keep by position
 * follows them.
 */
public final class BlockMoveSystem {

    private static final Map<String, BlockCarrier<?>> CARRIERS = new LinkedHashMap<>();

    private BlockMoveSystem() {
    }

    public static synchronized void register(String id, BlockCarrier<?> carrier) {
        if (CARRIERS.putIfAbsent(id, carrier) != null) {
            throw new IllegalStateException("The block carrier " + id + " is already registered");
        }
    }

    /**
     * Takes what every carrier keeps for the blocks. Call it while the blocks are still in place, then call
     * {@link Captured#restore} once they have moved. Server only.
     *
     * <p>This is the hook for anything that moves blocks, such as a mod that lands a rocket by turning its sub-level back
     * into world blocks, or one that sends a structure to another dimension. Sable's assembly and splits already call it.
     * When the whole move happens at once, {@link #carry} does both halves.
     */
    public static Captured capture(Level level, Collection<BlockPos> blocks) {
        Set<BlockPos> moving = Set.copyOf(blocks);
        List<Taken<?>> taken = new ArrayList<>();
        for (BlockCarrier<?> carrier : CARRIERS.values()) {
            Taken<?> entry = take(carrier, level, moving);
            if (entry != null) {
                taken.add(entry);
            }
        }
        return new Captured(taken);
    }

    /**
     * Captures what the carriers keep for {@code move}'s blocks in its {@code from} level, runs {@code relocate}, which
     * must place the blocks at their new positions in {@code to} and take them away from the old ones, then restores
     * everything at the new positions. The two levels may differ. Server only.
     */
    public static void carry(BlockMove move, Runnable relocate) {
        Captured captured = capture(move.from(), move.blocks());
        relocate.run();
        captured.restore(move);
    }

    private static <T> Taken<T> take(BlockCarrier<T> carrier, Level level, Set<BlockPos> blocks) {
        T data = carrier.capture(level, blocks);
        return data == null ? null : new Taken<>(carrier, data);
    }

    /**
     * What the carriers took from blocks about to move.
     */
    public static final class Captured {

        private final List<Taken<?>> taken;

        private Captured(List<Taken<?>> taken) {
            this.taken = taken;
        }

        /**
         * Puts everything taken at the blocks' new positions. Call it once, after the blocks moved.
         */
        public void restore(BlockMove move) {
            for (Taken<?> entry : taken) {
                entry.restore(move);
            }
        }
    }

    private record Taken<T>(BlockCarrier<T> carrier, T data) {

        void restore(BlockMove move) {
            carrier.restore(move, data);
        }
    }
}
