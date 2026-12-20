package xyz.volcanobay.empiric.api.part;

import org.jetbrains.annotations.Nullable;

/**
 * A type module that decides where its part goes instead of, or before, standing it on a surface.
 */
public interface PlacementRule {

    /**
     * @return Null to leave it to the next rule and then to a surface
     */
    @Nullable Placement.Result place(PlacementContext ctx);
}
