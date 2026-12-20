package xyz.volcanobay.empiric.api.atmosphere.flow;

import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.oct.OctPos;

/**
 * An opening from a room's air to something else, such as a vent into a pipe, a hole into a vacuum or a duct into
 * another room. Declare it every tick it stays open with {@code RoomFlowSystem.open}. Gas moves through it by the
 * pressure difference, {@code ΔP = ½·ρ·v²} when slow and choked at the speed of sound when fast.
 *
 * @param area                 Open area in m², 1 for a whole block face
 * @param dischargeCoefficient The share of the area the stream really uses, 0.6 to 0.8 for a sharp edged hole
 * @param fan                  Pressure in Pa a fan adds pushing gas out of the room, negative to pull it in
 * @param target               What is on the far side
 */
public record Opening(double area, double dischargeCoefficient, double fan, Target target) {

    /**
     * A plain hole with a discharge coefficient of 0.7 and no fan.
     */
    public Opening(double area, Target target) {
        this(area, 0.7, 0, target);
    }

    /**
     * The space whose gas fills the opening's far side, a {@link Volume} such as a pipe's.
     */
    public static Target volume(Volume volume) {
        return new Space(volume);
    }

    /**
     * Nothing at all on the far side. Gas leaves at the speed of sound and is gone.
     */
    public static Target vacuum() {
        return Vacuum.INSTANCE;
    }

    /**
     * Whatever air holds an oct on the far side, another room's cell or the open air.
     */
    public static Target at(OctPos oct) {
        return new Toward(oct);
    }

    public sealed interface Target permits Space, Vacuum, Toward {
    }

    public record Space(Volume volume) implements Target {
    }

    public enum Vacuum implements Target {
        INSTANCE
    }

    public record Toward(OctPos oct) implements Target {
    }
}
