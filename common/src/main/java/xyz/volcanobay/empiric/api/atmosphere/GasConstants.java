package xyz.volcanobay.empiric.api.atmosphere;

import xyz.volcanobay.empiric.core.flow.GasField;

/**
 * Constants of gas physics shared by the atmosphere, flow and chemistry code.
 */
public final class GasConstants {

    /**
     * The ideal gas constant, in J/(mol K).
     */
    public static final double R = GasField.R;

    /**
     * The molar mass of dry air, in kg/mol.
     */
    public static final double AIR_MOLAR_MASS = 0.029;

    /**
     * The molar heat capacity of air at constant volume, in J/(mol K).
     */
    public static final double AIR_MOLAR_CV = 20.8;

    /**
     * The ratio of air's heat capacities.
     */
    public static final double AIR_GAMMA = 1.4;

    private GasConstants() {
    }
}
