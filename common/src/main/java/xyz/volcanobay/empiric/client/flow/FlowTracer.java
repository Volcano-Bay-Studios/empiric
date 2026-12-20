package xyz.volcanobay.empiric.client.flow;

import net.minecraft.util.RandomSource;
import org.joml.Vector3d;

/**
 * One point carried by the gas. It follows the smoothed wind plus its own random eddy velocity, which grows with the
 * wind, so a stream of tracers spreads out and splits around obstacles instead of all following one line.
 */
public final class FlowTracer {

    private static final double STILL_JITTER = 0.05;
    /**
     * In a cell with an opening, wind faster than this in m/s going at least {@link #SWALLOW_SHARE} of its speed into
     * the wall a tracer is cut at carries the tracer in through the opening.
     */
    private static final double SWALLOW_SPEED = 0.5;
    private static final double SWALLOW_SHARE = 0.5;

    private final Vector3d eddy = new Vector3d();
    private final Vector3d wind = new Vector3d();
    private int outside;

    /**
     * Moves the tracer's velocity on by one tick and cuts it so the next move stays out of walls. The caller then adds
     * the velocity to the position.
     *
     * @param velocity in blocks per tick, changed in place
     * @return false once the tracer has been out of the flow for {@code settings.fadeTicks()} ticks, or when the gas
     * carried it into an opening in a wall
     */
    public boolean step(ClientFlowField field, Vector3d position, Vector3d velocity, RandomSource random, Settings settings) {
        if (field.sample(position, wind)) {
            outside = 0;
        } else {
            wind.zero();
            outside++;
            if (outside >= settings.fadeTicks()) {
                return false;
            }
        }
        double sigma = settings.turbulence() * wind.length() + STILL_JITTER;
        double decay = Math.exp(-1.0 / 20 / settings.turbulenceTime());
        double kick = sigma * Math.sqrt(1 - decay * decay);
        eddy.mul(decay).add(random.nextGaussian() * kick, random.nextGaussian() * kick, random.nextGaussian() * kick);
        double follow = 1 - Math.exp(-1.0 / 20 / settings.response());
        double windSpeed = wind.length();
        double windX = wind.x;
        double windY = wind.y;
        double windZ = wind.z;
        velocity.lerp(wind.add(eddy).div(20), follow);
        double beforeX = velocity.x;
        double beforeY = velocity.y;
        double beforeZ = velocity.z;
        field.clip(position, velocity);
        double cut = Math.sqrt((beforeX - velocity.x) * (beforeX - velocity.x) + (beforeY - velocity.y) * (beforeY - velocity.y) + (beforeZ - velocity.z) * (beforeZ - velocity.z));
        if (cut > 1.0E-6 && windSpeed > SWALLOW_SPEED && field.hasOpening(position)) {
            double into = ((beforeX - velocity.x) * windX + (beforeY - velocity.y) * windY + (beforeZ - velocity.z) * windZ) / cut;
            return into < SWALLOW_SHARE * windSpeed;
        }
        return true;
    }

    /**
     * @param response       how long in seconds a tracer takes to pick up a change in the wind
     * @param turbulence     the eddy speed as a fraction of the wind speed
     * @param turbulenceTime how long in seconds an eddy lasts
     * @param fadeTicks      how long a tracer lasts outside the flow
     */
    public record Settings(double response, double turbulence, double turbulenceTime, int fadeTicks) {

        public static final Settings DEFAULT = new Settings(0.1, 0.2, 0.3, 10);
    }
}
