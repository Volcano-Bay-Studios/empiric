package xyz.volcanobay.empiric.api.atmosphere.flow;

import net.minecraft.resources.ResourceLocation;
import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.SelfSpec;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * How well a block lets gas through, from the {@code empiric:atmosphere/sealing} block data. Blocks without an entry
 * are airtight unless they have no collision shape. Only used while {@code FlowSystem.SEALING} is subscribed.
 *
 * <p>Permeability runs from 0 to 1. A block at 0 is airtight. A block above 0 and up to
 * {@link AtmosphereVoxels#SEMI_SEALED_MAX} is semi-sealed, so it keeps rooms apart and only lets gas seep through. A
 * block above that is open, so it joins the rooms on both sides and its octs hold gas in proportion to it.
 */
@SelfSpec
public class SealingBlockData {

    /**
     * The permeability when no state rule matches, from 0 to 1.
     */
    @Data
    public double permeability = 0;
    /**
     * Rules checked in order. The first whose properties all match gives the permeability.
     */
    @Data
    public List<StateRule> states = new ArrayList<>();
    /**
     * The pressure difference in kPa that breaks the block, or 0 for never.
     */
    @Data
    public double maxPressureDiffKpa = 0;
    /**
     * Phases that can't pass the block, for filters.
     */
    @Data
    public List<Volume.State> blockedPhases = new ArrayList<>();
    /**
     * Chemicals that can't pass the block, for filters.
     */
    @Data
    public List<ResourceLocation> blockedChemicals = new ArrayList<>();

    /**
     * A permeability for block states whose properties have the given values, such as {@code {"open": "true"}}.
     */
    @SelfSpec
    public static class StateRule {

        @Data
        public Map<String, String> when = new HashMap<>();
        @Data
        public double permeability = 0;
    }
}
