package xyz.volcanobay.empiric.client.flow;

import foundry.veil.api.quasar.particle.QuasarParticle;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * The last few positions of one flow tracer, newest first, with the speed at each. Once its particle is gone the trail
 * shrinks from the tail until nothing is left.
 */
public final class FlowTrail {

    public static final int LENGTH = 20;

    private final QuasarParticle particle;
    private final boolean speedColor;
    private final Vector3d[] points = new Vector3d[LENGTH];
    private final double[] speeds = new double[LENGTH];
    private int head;
    private int size;

    FlowTrail(QuasarParticle particle, boolean speedColor) {
        this.particle = particle;
        this.speedColor = speedColor;
        for (int i = 0; i < LENGTH; i++) {
            points[i] = new Vector3d();
        }
    }

    /**
     * Adds the particle's position, with its speed in m/s.
     */
    void push(Vector3dc position, double speed) {
        head = (head + 1) % LENGTH;
        points[head].set(position);
        speeds[head] = speed;
        size = Math.min(size + 1, LENGTH);
    }

    /**
     * Shrinks a trail whose particle is gone. Returns false once it has no points left.
     */
    boolean tick() {
        if (!particle.isRemoved()) {
            return true;
        }
        size--;
        return size > 1;
    }

    public boolean isAlive() {
        return !particle.isRemoved();
    }

    /**
     * Where the particle is drawn this frame, which leads the newest point by up to a tick.
     */
    public Vector3dc renderHead() {
        return particle.getRenderData().getRenderPosition();
    }

    public boolean speedColor() {
        return speedColor;
    }

    public int size() {
        return size;
    }

    /**
     * The point {@code age} ticks old, 0 being the newest.
     */
    public Vector3dc point(int age) {
        return points[Math.floorMod(head - age, LENGTH)];
    }

    public double speed(int age) {
        return speeds[Math.floorMod(head - age, LENGTH)];
    }
}
