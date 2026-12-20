package xyz.volcanobay.empiric.api.atmosphere.flow;

import net.minecraft.world.phys.Vec3;
import xyz.volcanobay.empiric.api.atmosphere.GasConstants;
import xyz.volcanobay.empiric.api.chemistry.Chemical;

import java.util.Map;

/**
 * A stream of gas leaving a nozzle, such as a rocket, a burner or a vent with a fan behind it. Hand it to
 * {@code JetSystem.emit} every tick it runs.
 *
 * @param origin       The nozzle's mouth, in block coordinates
 * @param direction    Which way it blows, normalized
 * @param massFlow     In kg/s
 * @param composition  Each gas' share of the moles, summing to 1
 * @param kelvin       The gas' temperature as it leaves
 * @param exhaustSpeed How fast it leaves, in m/s
 */
public record JetSource(Vec3 origin, Vec3 direction, double massFlow, Map<Chemical, Double> composition, double kelvin,
                        double exhaustSpeed) {

    public JetSource {
        direction = direction.normalize();
        composition = Map.copyOf(composition);
    }

    /**
     * A jet of one gas.
     */
    public static JetSource of(Vec3 origin, Vec3 direction, double massFlow, Chemical chemical, double kelvin, double exhaustSpeed) {
        return new JetSource(origin, direction, massFlow, Map.of(chemical, 1.0), kelvin, exhaustSpeed);
    }

    /**
     * The mean molar mass of its gas in kg/mol.
     */
    public double molarMass() {
        double mass = 0;
        double total = 0;
        for (Map.Entry<Chemical, Double> entry : composition.entrySet()) {
            mass += entry.getValue() * Math.max(1.0E-4, entry.getKey().getMolecularWeight() / 1000);
            total += entry.getValue();
        }
        return total > 0 ? mass / total : GasConstants.AIR_MOLAR_MASS;
    }

    /**
     * The moles it lets out each second.
     */
    public double molesPerSecond() {
        return massFlow / molarMass();
    }

    /**
     * The momentum it carries each second in N, its thrust.
     */
    public double thrust() {
        return massFlow * exhaustSpeed;
    }
}
