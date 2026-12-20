package xyz.volcanobay.empiric.api.atmosphere.flow;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import xyz.volcanobay.empiric.api.data.DataTargets;
import xyz.volcanobay.empiric.oct.FullOctBlock;
import xyz.volcanobay.empiric.system.FlowSystem;
import xyz.volcanobay.empiric.system.SealingSystem;

/**
 * How gas sees an oct. Room membership ({@code AtmosphereSystem.ATMOSPHERE}) and the passability masks both classify
 * octs here, so rooms and flow always agree on which octs hold air.
 *
 * <p>An oct is {@link #OPEN} when it is air or a block with no collision shape and no fluid, such as grass or a torch,
 * and {@link #SOLID} otherwise. With {@code FlowSystem.SEALING}, a block with {@link SealingBlockData} gets its class
 * from its permeability instead.
 */
public final class AtmosphereVoxels {

    /**
     * Gas can't enter or cross the oct.
     */
    public static final int SOLID = 0;
    /**
     * The oct is open air.
     */
    public static final int OPEN = 1;
    /**
     * An open block such as a grate. It joins rooms and holds gas in proportion to its permeability.
     */
    public static final int POROUS = 2;
    /**
     * A semi-sealed block. It keeps rooms apart, and gas only seeps through it.
     */
    public static final int SEEP = 3;

    /**
     * The network class of open air.
     */
    public static final int NETWORK_OPEN = 1;
    /**
     * The network class of a porous block. Its gas fraction is read from the block.
     */
    public static final int NETWORK_POROUS = 2;

    /**
     * The highest permeability that still keeps rooms apart.
     */
    public static final double SEMI_SEALED_MAX = 0.25;

    private AtmosphereVoxels() {
    }

    /**
     * The class of an oct holding {@code state}, one of the constants of this class.
     */
    public static int classify(BlockState state) {
        if (state.isAir()) {
            return OPEN;
        }
        if (FlowSystem.SEALING.isEnabled() && SealingSystem.DATA.find(DataTargets.BLOCKS, state.getBlock()) != null) {
            double permeability = SealingSystem.permeability(state);
            if (permeability <= 0) {
                return SOLID;
            }
            return permeability <= SEMI_SEALED_MAX ? SEEP : POROUS;
        }
        return hasNoCollision(state) ? OPEN : SOLID;
    }

    private static boolean hasNoCollision(BlockState state) {
        if (!state.getFluidState().isEmpty() || state.getBlock() instanceof FullOctBlock || state.is(Blocks.MOVING_PISTON)) {
            return false;
        }
        return state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
    }

    /**
     * The class of an oct in the atmosphere network, 0 when it doesn't join rooms.
     */
    public static int networkClass(BlockState state) {
        int voxelClass = classify(state);
        if (voxelClass == OPEN) {
            return NETWORK_OPEN;
        }
        return voxelClass == POROUS ? NETWORK_POROUS : 0;
    }

    /**
     * Whether an oct holding {@code state} belongs to the room around it.
     */
    public static boolean joinsRoom(BlockState state) {
        return passes(classify(state));
    }

    /**
     * Whether gas flows freely through octs of the class.
     */
    public static boolean passes(int voxelClass) {
        return voxelClass == OPEN || voxelClass == POROUS;
    }

    /**
     * The share of an oct's volume that holds gas, 1 for air and the permeability for open blocks. 0 for anything
     * gas can't flow into.
     */
    public static double gasFraction(BlockState state) {
        int voxelClass = classify(state);
        if (voxelClass == OPEN) {
            return 1;
        }
        return voxelClass == POROUS ? Math.min(1, SealingSystem.permeability(state)) : 0;
    }
}
