package xyz.volcanobay.empiric.api.move;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.platform.ModCompat;
import xyz.volcanobay.empiric.system.SableSpace;

/**
 * Maps positions and directions in a Sable sub-level's plot to where they are in the world, by the sub-level's pose.
 * Safe to call without Sable, where nothing is on a sub-level.
 *
 * <p>Gas that {@link xyz.volcanobay.empiric.system.RoomFlowSystem} puts into a plot's open air already goes to the
 * world this way, so an engine on a sub-level needs nothing more for its exhaust to reach the world.
 */
public final class SubLevelSpace {

    private SubLevelSpace() {
    }

    /**
     * Where an oct of a sub-level's plot is in the world now, or null when the oct isn't in a plot.
     */
    @Nullable
    public static OctPos toWorld(Level level, OctPos pos) {
        return ModCompat.SABLE ? SableSpace.toWorld(level, pos) : null;
    }

    /**
     * The frame of the sub-level whose plot holds a block, or null when the block isn't in a plot.
     */
    @Nullable
    public static Frame frame(Level level, BlockPos pos) {
        return ModCompat.SABLE ? SableSpace.frame(level, pos) : null;
    }

    /**
     * Turns a direction at an oct of a sub-level's plot into the world's frame, in place, and returns it. A direction
     * outside any plot is left as it is.
     */
    public static Vector3d directionToWorld(Level level, OctPos pos, Vector3d direction) {
        return ModCompat.SABLE ? SableSpace.directionToWorld(level, pos, direction) : direction;
    }

    /**
     * A sub-level's pose as it is now, from its plot to the world and back. Positions are in blocks.
     */
    public interface Frame {

        /**
         * Moves a position in the plot to where it is in the world, in place, and returns it.
         */
        Vector3d toWorld(Vector3d position);

        /**
         * Moves a position in the world to where it is in the plot, in place, and returns it.
         */
        Vector3d toPlot(Vector3d position);

        /**
         * Turns a direction from the plot's frame to the world's, in place, and returns it.
         */
        Vector3d directionToWorld(Vector3d direction);

        /**
         * The world box that holds a box of the plot wherever the sub-level is turned.
         */
        default AABB boundsToWorld(AABB bounds) {
            Vector3d low = new Vector3d(Double.POSITIVE_INFINITY);
            Vector3d high = new Vector3d(Double.NEGATIVE_INFINITY);
            for (int corner = 0; corner < 8; corner++) {
                Vector3d point = toWorld(new Vector3d((corner & 1) == 0 ? bounds.minX : bounds.maxX, (corner & 2) == 0 ? bounds.minY : bounds.maxY, (corner & 4) == 0 ? bounds.minZ : bounds.maxZ));
                low.min(point);
                high.max(point);
            }
            return new AABB(low.x, low.y, low.z, high.x, high.y, high.z);
        }
    }
}
