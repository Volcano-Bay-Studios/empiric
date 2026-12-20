package xyz.volcanobay.empiric.api.event;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import xyz.volcanobay.empiric.core.module.CancellableEvent;

/**
 * The vanilla block hooks of a {@link xyz.volcanobay.empiric.api.content.DataBlock}, raised on the server on its
 * block's modules, then its block entity's. Handle one with a {@code @Subscribe} method that takes its class. Cancelling
 * skips what vanilla would do next where an event says so.
 */
public final class BlockEvents {

    private BlockEvents() {
    }

    /**
     * What every block event carries.
     */
    public abstract static class Base extends CancellableEvent {

        private final ServerLevel level;
        private final BlockPos pos;
        private final BlockState state;

        protected Base(ServerLevel level, BlockPos pos, BlockState state) {
            this.level = level;
            this.pos = pos;
            this.state = state;
        }

        public ServerLevel level() {
            return level;
        }

        public BlockPos pos() {
            return pos;
        }

        public BlockState state() {
            return state;
        }
    }

    /**
     * The block was set here, replacing {@code oldState}.
     */
    public static class Placed extends Base {

        private final BlockState oldState;
        private final boolean movedByPiston;

        public Placed(ServerLevel level, BlockPos pos, BlockState state, BlockState oldState, boolean movedByPiston) {
            super(level, pos, state);
            this.oldState = oldState;
            this.movedByPiston = movedByPiston;
        }

        public BlockState oldState() {
            return oldState;
        }

        public boolean movedByPiston() {
            return movedByPiston;
        }
    }

    /**
     * An entity placed the block with {@code stack}.
     */
    public static class PlacedBy extends Base {

        private final LivingEntity placer;
        private final ItemStack stack;

        public PlacedBy(ServerLevel level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
            super(level, pos, state);
            this.placer = placer;
            this.stack = stack;
        }

        public LivingEntity placer() {
            return placer;
        }

        public ItemStack stack() {
            return stack;
        }
    }

    /**
     * The block is being replaced by {@code newState}, which may be the same block in another state.
     */
    public static class Removed extends Base {

        private final BlockState newState;
        private final boolean movedByPiston;

        public Removed(ServerLevel level, BlockPos pos, BlockState state, BlockState newState, boolean movedByPiston) {
            super(level, pos, state);
            this.newState = newState;
            this.movedByPiston = movedByPiston;
        }

        public BlockState newState() {
            return newState;
        }

        public boolean movedByPiston() {
            return movedByPiston;
        }

        /**
         * Whether the block itself goes, not only its state.
         */
        public boolean blockChanged() {
            return !state().is(newState.getBlock());
        }
    }

    /**
     * A player is about to break the block. Cancelling doesn't stop the break.
     */
    public static class Breaking extends Base {

        private final Player player;

        public Breaking(ServerLevel level, BlockPos pos, BlockState state, Player player) {
            super(level, pos, state);
            this.player = player;
        }

        public Player player() {
            return player;
        }
    }

    /**
     * A player hit the block, starting to break it.
     */
    public static class Attacked extends Base {

        private final Player player;

        public Attacked(ServerLevel level, BlockPos pos, BlockState state, Player player) {
            super(level, pos, state);
            this.player = player;
        }

        public Player player() {
            return player;
        }
    }

    /**
     * A neighbour changed.
     */
    public static class NeighborChanged extends Base {

        private final Block neighbor;
        private final BlockPos neighborPos;
        private final boolean movedByPiston;

        public NeighborChanged(ServerLevel level, BlockPos pos, BlockState state, Block neighbor, BlockPos neighborPos, boolean movedByPiston) {
            super(level, pos, state);
            this.neighbor = neighbor;
            this.neighborPos = neighborPos;
            this.movedByPiston = movedByPiston;
        }

        public Block neighbor() {
            return neighbor;
        }

        public BlockPos neighborPos() {
            return neighborPos;
        }

        public boolean movedByPiston() {
            return movedByPiston;
        }
    }

    /**
     * A tick the block scheduled ran, or, if {@link #isRandom}, a random tick. Random ticks only come to blocks whose
     * prototype sets {@code "random_ticks": true}.
     */
    public static class Ticked extends Base {

        private final RandomSource random;
        private final boolean isRandom;

        public Ticked(ServerLevel level, BlockPos pos, BlockState state, RandomSource random, boolean isRandom) {
            super(level, pos, state);
            this.random = random;
            this.isRandom = isRandom;
        }

        public RandomSource random() {
            return random;
        }

        public boolean isRandom() {
            return isRandom;
        }
    }

    /**
     * An entity is inside the block's collision box, or touching it if the block has no collision.
     */
    public static class EntityInside extends Base {

        private final Entity entity;

        public EntityInside(ServerLevel level, BlockPos pos, BlockState state, Entity entity) {
            super(level, pos, state);
            this.entity = entity;
        }

        public Entity entity() {
            return entity;
        }
    }

    /**
     * An entity walked on the block.
     */
    public static class SteppedOn extends Base {

        private final Entity entity;

        public SteppedOn(ServerLevel level, BlockPos pos, BlockState state, Entity entity) {
            super(level, pos, state);
            this.entity = entity;
        }

        public Entity entity() {
            return entity;
        }
    }

    /**
     * An entity landed on the block. Cancelling skips its fall damage.
     */
    public static class FellOn extends Base {

        private final Entity entity;
        private final float distance;

        public FellOn(ServerLevel level, BlockPos pos, BlockState state, Entity entity, float distance) {
            super(level, pos, state);
            this.entity = entity;
            this.distance = distance;
        }

        public Entity entity() {
            return entity;
        }

        public float distance() {
            return distance;
        }
    }

    /**
     * A projectile hit the block.
     */
    public static class ProjectileHit extends Base {

        private final Projectile projectile;
        private final BlockHitResult hit;

        public ProjectileHit(ServerLevel level, BlockPos pos, BlockState state, Projectile projectile, BlockHitResult hit) {
            super(level, pos, state);
            this.projectile = projectile;
            this.hit = hit;
        }

        public Projectile projectile() {
            return projectile;
        }

        public BlockHitResult hit() {
            return hit;
        }
    }

    /**
     * Asks for the redstone power the block gives towards {@code direction}'s opposite side. Only blocks whose prototype
     * sets {@code "redstone": true} are asked. Set {@link #setPower}. It starts at 0.
     */
    public static class Signal extends Base {

        private final Direction direction;
        private final boolean direct;
        private int power;

        public Signal(ServerLevel level, BlockPos pos, BlockState state, Direction direction, boolean direct) {
            super(level, pos, state);
            this.direction = direction;
            this.direct = direct;
        }

        public Direction direction() {
            return direction;
        }

        /**
         * Whether this asks for strong power, which passes through the block it powers.
         */
        public boolean direct() {
            return direct;
        }

        public int power() {
            return power;
        }

        public void setPower(int power) {
            this.power = Math.clamp(power, 0, 15);
        }
    }

    /**
     * Asks what a comparator reading the block outputs. Only blocks whose prototype sets {@code "comparator": true} are
     * asked. Set {@link #setOutput}. It starts at 0.
     */
    public static class Comparator extends Base {

        private int output;

        public Comparator(ServerLevel level, BlockPos pos, BlockState state) {
            super(level, pos, state);
        }

        public int output() {
            return output;
        }

        public void setOutput(int output) {
            this.output = Math.clamp(output, 0, 15);
        }
    }
}
