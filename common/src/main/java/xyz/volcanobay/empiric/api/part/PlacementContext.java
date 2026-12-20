package xyz.volcanobay.empiric.api.part;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * What a {@link PlacementRule} is asked about.
 *
 * @param host     The block the part would be in
 * @param face     The face of the block the part would sit on, UP for the floor
 * @param aim      The point aimed at, in pixels of the face's frame, where x and z run along the face and y out from it
 * @param rotation Quarter turns the part would have
 * @param turn     Degrees past the quarter turns, 0 off the floor
 */
public record PlacementContext(Level level, PartType type, BlockPos host, Direction face, Vec3 aim, int rotation, float turn) {

    /**
     * @param u Along x of the face's frame, the corner of the part's footprint
     * @param v Along z of the face's frame, the corner of the part's footprint
     * @return The spot with the part flat on the face at that corner
     */
    public Spot spot(int u, int v, int rotation) {
        return Placement.onFace(host, face, type, u, v, 0, rotation, turn);
    }
}
