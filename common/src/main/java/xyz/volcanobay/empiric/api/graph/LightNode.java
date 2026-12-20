package xyz.volcanobay.empiric.api.graph;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.client.ClientLights;
import xyz.volcanobay.empiric.core.circuit.CircuitKinds;

/**
 * A point light. It shows while {@code on} is true, and for {@code lifetime} ticks after each {@code in} pulse, so a
 * muzzle flash is a light with a short lifetime and a flashlight is one switched by {@code on}.
 * <p>
 * The light is only drawn on clients, from the graph's frame passes, so it follows {@code at} every frame. A pulse
 * counts up the node's state, which syncs to clients. Each client lights the light when it sees a new count, and the
 * player who caused the pulse sees it at once through prediction.
 */
final class LightNode implements GraphEvaluator {

    static final double RADIUS = 8;
    static final double LIFETIME = 2;

    @Override
    public void evaluate(GraphNodeRun run) {
        if (run.isFrame()) {
            ClientLights.frame(run.thing(), run.key(), run.state(), run.bool("on"), () -> settings(run));
            return;
        }
        if (run.pulsed("in")) {
            String count = run.state();
            run.setState(String.valueOf(count == null ? 1 : Long.parseLong(count) + 1));
            run.pulse("then");
        }
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    public boolean everyFrame() {
        return true;
    }

    private static ClientLights.Settings settings(GraphNodeRun run) {
        float[] color = color(run.input("color"));
        return new ClientLights.Settings(position(run), color[0], color[1], color[2], (float) run.number("brightness", 1), (float) run.number("radius", RADIUS), (int) Math.round(run.number("lifetime", LIFETIME)));
    }

    private static Vec3 position(GraphNodeRun run) {
        Object at = run.input("at");
        if (at instanceof Vec3 vector) {
            return vector;
        }
        if (at instanceof Matrix4dc frame) {
            Vector3d translation = frame.getTranslation(new Vector3d());
            return new Vec3(translation.x, translation.y, translation.z);
        }
        return run.position();
    }

    // A vector of red, green and blue from 0 to 1, or hex text such as #ffaa00. White by default
    private static float[] color(Object value) {
        if (value instanceof Vec3 vector) {
            return new float[]{(float) vector.x, (float) vector.y, (float) vector.z};
        }
        String text = value == null ? "" : CircuitKinds.asText(value).trim();
        if (text.startsWith("#")) {
            text = text.substring(1);
        }
        try {
            int rgb = Integer.parseInt(text, 16);
            return new float[]{(rgb >> 16 & 0xFF) / 255f, (rgb >> 8 & 0xFF) / 255f, (rgb & 0xFF) / 255f};
        } catch (NumberFormatException e) {
            return new float[]{1, 1, 1};
        }
    }
}
