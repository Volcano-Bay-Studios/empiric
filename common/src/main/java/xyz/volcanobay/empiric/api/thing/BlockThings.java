package xyz.volcanobay.empiric.api.thing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.EmpiricApi;
import xyz.volcanobay.empiric.api.content.DataBlock;
import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.system.HeldThings;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Full blocks that are things, so slots, ports, controls and mounts work on them as on parts. Register a block with the
 * part type that describes it, and every placed block of it gets a {@link BlockThingRoot} holding its thing. The type's
 * size should be the block's, 16 by 16 by 16.
 */
public final class BlockThings {

    private static final Map<Block, PartType> TYPES = new ConcurrentHashMap<>();
    private static final Map<PartType, Block> BLOCKS = new ConcurrentHashMap<>();
    // Blocks given before the registry made them, looked up on first use
    private static final List<Pending> PENDING = new ArrayList<>();
    private static final Map<Block, BlockFrame> FRAMES = new ConcurrentHashMap<>();

    private record Pending(Supplier<? extends Block> block, PartType type, @Nullable BlockFrame frame) {
    }

    /**
     * Gives the frame from a block thing's pixels (0 to 16) to the block's pixels for a block state, so the slots,
     * ports and controls of the thing turn and shift with the block.
     */
    @FunctionalInterface
    public interface BlockFrame {

        /**
         * @return A new matrix for the state, which the caller may change
         */
        Matrix4f frame(BlockState state);
    }

    private BlockThings() {
    }

    /**
     * Makes every block of {@code block} a thing of {@code type}. Call it once the block is registered, before worlds load.
     */
    public static void register(Block block, PartType type) {
        register(block, type, null);
    }

    /**
     * {@link #register(Block, PartType)} with a frame that turns the block's things with its state. A block without
     * one gets its data block frame if it is a data block, or no turn at all.
     */
    public static void register(Block block, PartType type, @Nullable BlockFrame frame) {
        if (TYPES.putIfAbsent(block, type) != null) {
            throw new IllegalStateException(block + " is already a block thing");
        }
        BLOCKS.putIfAbsent(type, block);
        if (frame != null) {
            FRAMES.put(block, frame);
        }
        EmpiricApi.subscribe(Empiric.MODID, BlockThingRoot.TYPE);
    }

    /**
     * {@link #register(Block, PartType)} for a block the registry makes later.
     */
    public static void register(Supplier<? extends Block> block, PartType type) {
        register(block, type, null);
    }

    /**
     * {@link #register(Block, PartType, BlockFrame)} for a block the registry makes later.
     */
    public static synchronized void register(Supplier<? extends Block> block, PartType type, @Nullable BlockFrame frame) {
        PENDING.add(new Pending(block, type, frame));
        EmpiricApi.subscribe(Empiric.MODID, BlockThingRoot.TYPE);
    }

    /**
     * Changes the part type of an already registered block, or makes the block a thing. Blocks already placed keep
     * their old thing until they load again.
     *
     * @param type The new type, or null to stop the block being a thing
     */
    public static synchronized void replace(Block block, @Nullable PartType type) {
        PartType old = TYPES.remove(block);
        FRAMES.remove(block);
        if (old != null) {
            BLOCKS.remove(old, block);
        }
        if (type != null) {
            TYPES.put(block, type);
            BLOCKS.putIfAbsent(type, block);
            EmpiricApi.subscribe(Empiric.MODID, BlockThingRoot.TYPE);
        }
    }

    /**
     * @return The part type blocks of this state are, or null if the block isn't registered
     */
    public static @Nullable PartType typeOf(BlockState state) {
        if (!PENDING.isEmpty()) {
            resolve();
        }
        return TYPES.isEmpty() ? null : TYPES.get(state.getBlock());
    }

    /**
     * @return A new matrix from the pixels (0 to 16) of the block thing in a block of this state to the block's own
     * pixels. It is the frame the block was registered with, or the frame of a data block, or the identity.
     */
    public static Matrix4f frame(BlockState state) {
        if (!PENDING.isEmpty()) {
            resolve();
        }
        BlockFrame registered = FRAMES.get(state.getBlock());
        if (registered != null) {
            return registered.frame(state);
        }
        if (state.getBlock() instanceof DataBlock data) {
            return data.thingFrame(state);
        }
        return new Matrix4f();
    }

    /**
     * @return The block registered for the part type, or null if there is none
     */
    public static @Nullable Block blockOf(PartType type) {
        if (!PENDING.isEmpty()) {
            resolve();
        }
        return BLOCKS.get(type);
    }

    private static synchronized void resolve() {
        for (Pending pending : PENDING) {
            register(pending.block().get(), pending.type(), pending.frame());
        }
        PENDING.clear();
    }

    /**
     * @return The root of the block at {@code pos}, or null if it isn't a block thing. For a cell of a multiblock this
     * is the root of its core block.
     */
    public static @Nullable BlockThingRoot root(Level level, BlockPos pos) {
        if (!BlockThingRoot.TYPE.isEnabled()) {
            return null;
        }
        return BlockThingRoot.TYPE.get(level, DataBlock.corePos(level.getBlockState(pos), pos));
    }

    /**
     * @return The thing the block at {@code pos} is, or null if it isn't a block thing. For a cell of a multiblock this
     * is the thing of its core block.
     */
    public static @Nullable Thing find(Level level, BlockPos pos) {
        BlockThingRoot root = root(level, pos);
        return root == null ? null : root.thing();
    }

    /**
     * Fires a behavior graph event on the block's thing and every thing in its slots, as
     * {@link GraphBehaviors#fire} does. Server only. It does nothing if the block isn't a block thing.
     */
    public static void fire(Level level, BlockPos pos, String event, @Nullable Player actor) {
        Thing thing = find(level, pos);
        if (thing != null) {
            fire(thing, event, actor);
        }
    }

    static void fire(Thing thing, String event, @Nullable Player actor) {
        if (thing.hasModules()) {
            GraphBehaviors.fire(thing, event, actor);
        }
        for (Thing child : new ArrayList<>(thing.children())) {
            fire(child, event, actor);
        }
    }

    /**
     * Lifts the block's thing into the player's empty hand. If the hand can't take it, the block is put back.
     *
     * @return Whether the thing is now in the hand
     */
    public static boolean liftInto(Player player, InteractionHand hand, BlockPos pos) {
        Level level = player.level();
        if (level.isClientSide) {
            return false;
        }
        Thing thing = find(level, pos);
        return thing != null && Things.move(thing, new ThingPlace.InHand(player, hand), Things.RemoveReason.PLAYER);
    }

    /**
     * Makes a free thing a block at {@code pos}, in place of what is there, which must be replaceable. The thing keeps
     * its id, modules and children.
     *
     * @return Whether it was placed, which needs the thing to be free and its type to be a registered block
     */
    public static boolean place(Level level, BlockPos pos, Thing thing) {
        if (level.isClientSide || thing.parent() != null || thing.root() != null || thing.isLive()) {
            return false;
        }
        Block block = blockOf(thing.type());
        BlockState old = level.getBlockState(pos);
        if (block == null || !old.canBeReplaced()) {
            return false;
        }
        level.setBlock(pos, block.defaultBlockState(), 3);
        BlockThingRoot root = root(level, pos);
        if (root != null && root.install(thing)) {
            return true;
        }
        level.setBlock(pos, old, 3);
        return false;
    }

    /**
     * Takes the thing out of the player's hand and places it as a block at {@code pos}. If it can't be placed, it goes
     * back into the hand.
     *
     * @return Whether the thing was placed
     */
    public static boolean placeFrom(Player player, InteractionHand hand, BlockPos pos) {
        Level level = player.level();
        if (level.isClientSide) {
            return false;
        }
        Thing thing = HeldThings.get(player, hand);
        return thing != null && Things.move(thing, new ThingPlace.AsBlock(level, pos), Things.RemoveReason.PLAYER);
    }

    /**
     * Moves just the block at {@code pos} into a new Sable sub-level. The block's thing goes with it.
     *
     * @return The sub-level, or null if the block couldn't be assembled
     */
    public static @Nullable ServerSubLevel assemble(ServerLevel level, BlockPos pos) {
        BoundingBox3i bounds = BoundingBox3i.from(List.of(pos)).expand(1, 1, 1);
        return SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos), bounds);
    }
}
