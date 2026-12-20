package xyz.volcanobay.empiric.api.atmosphere;

import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.SelfSpec;

import java.util.HashMap;

/**
 * The air of a dimension: what open air is made of, and the temperature everything in the dimension settles to.
 */
@SelfSpec
public class LevelAtmosphere {

    /**
     * Ambient temperature in degrees Celsius.
     */
    @Data
    public double temperature = 24.0;

    /**
     * Surface pressure in kilopascals.
     */
    @Data
    public double pressure = 101.325;

    /**
     * Mole fraction of each gas by chemical id. The fractions are normalised, so they only need to be in proportion.
     */
    @Data
    public HashMap<String, Double> composition = new HashMap<>();

    /**
     * Which air counts as outdoors, part of the planet's atmosphere. {@code "sky"} is air that reaches the top of the
     * build height, {@code "unloaded"} is air that reaches unloaded chunks, and {@code "auto"} picks {@code "unloaded"}
     * for dimensions with a ceiling and {@code "sky"} otherwise.
     */
    @Data
    public String outdoors = "auto";

    /**
     * The height in blocks where {@link #temperature} and {@link #pressure} hold. Air above it is thinner and colder, and
     * air below it denser and warmer, when {@link #scaleHeight} or {@link #lapseRate} is set.
     */
    @Data
    public double seaLevel = 63;

    /**
     * How many blocks up the pressure falls by a factor of e, as {@code p = pressure * exp(-(y - seaLevel) / scaleHeight)}.
     * 0 keeps the pressure the same at every height. Earth's is about 8500, so packs that want the air to thin within the
     * build height set it far lower.
     */
    @Data
    public double scaleHeight = 0;

    /**
     * How many degrees the air cools per block up, down to {@link #minTemperature}. 0 keeps the temperature the same at
     * every height. Earth's is about 0.0065.
     */
    @Data
    public double lapseRate = 0;

    /**
     * The coldest the air gets with height, in degrees Celsius.
     */
    @Data
    public double minTemperature = -270;

    /**
     * Whether the air changes with height.
     */
    public boolean variesWithHeight() {
        return scaleHeight > 0 || lapseRate != 0;
    }

    /**
     * The air's temperature at a world height, in degrees Celsius.
     */
    public double temperatureAt(double y) {
        return lapseRate == 0 ? temperature : Math.max(minTemperature, temperature - lapseRate * (y - seaLevel));
    }

    /**
     * The air's pressure at a world height, in kilopascals.
     */
    public double pressureAt(double y) {
        return scaleHeight > 0 ? pressure * Math.exp(-(y - seaLevel) / scaleHeight) : pressure;
    }

    /**
     * This air as it is at a world height. That is this same object when the air doesn't change with height, and otherwise a copy with that height's temperature and pressure.
     */
    public LevelAtmosphere at(double y) {
        if (!variesWithHeight()) {
            return this;
        }
        LevelAtmosphere copy = new LevelAtmosphere();
        copy.temperature = temperatureAt(y);
        copy.pressure = pressureAt(y);
        copy.composition = composition;
        copy.outdoors = outdoors;
        copy.seaLevel = y;
        return copy;
    }

    /**
     * The ambient temperature in tenths of a degree Celsius, the unit temperature cells use.
     */
    public int ambient() {
        return (int) Math.round(temperature * 10);
    }

    public double kelvin() {
        return temperature + 273.15;
    }
}
