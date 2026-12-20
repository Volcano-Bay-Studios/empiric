package xyz.volcanobay.empiric.client;

import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.thing.Thing;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * The point lights that behavior graph nodes show, one per node on a thing. Graph frame passes call {@link #frame}
 * every rendered frame for each light node. A light no frame pass asked for this frame goes away.
 */
public final class ClientLights {

    /**
     * How a light looks this frame.
     *
     * @param lifetime Ticks a light lasts after it is lit
     */
    public record Settings(Vec3 at, float red, float green, float blue, float brightness, float radius, int lifetime) {
    }

    private record Key(Thing thing, String node) {
    }

    private static final class Light {

        private @Nullable String serial;
        private long until;
        private boolean seen;
        private @Nullable LightRenderHandle<PointLightData> handle;

        private void show(Settings settings) {
            if (handle == null || !handle.isValid()) {
                handle = VeilRenderSystem.renderer().getLightRenderer().addLight(new PointLightData());
            }
            handle.getLightData()
                    .setPosition(settings.at().x, settings.at().y, settings.at().z)
                    .setRadius(settings.radius())
                    .setColor(settings.red(), settings.green(), settings.blue())
                    .setBrightness(settings.brightness());
        }

        private void hide() {
            if (handle != null) {
                handle.free();
                handle = null;
            }
        }
    }

    private static final Map<Key, Light> LIGHTS = new HashMap<>();

    private ClientLights() {
    }

    /**
     * Shows or hides one node's light for this frame.
     *
     * @param serial   The node's count of times it was lit. A new count lights it for its lifetime. The count a light
     *                 has when it is first seen doesn't, so lights that went off before a player arrived stay dark
     * @param on       True to show the light whatever its lifetime
     * @param settings How the light looks, asked for only when it shows
     */
    public static void frame(Thing thing, String node, @Nullable String serial, boolean on, Supplier<Settings> settings) {
        Light light = LIGHTS.computeIfAbsent(new Key(thing, node), key -> {
            Light created = new Light();
            created.serial = serial;
            return created;
        });
        light.seen = true;
        long now = now();
        Settings current = null;
        if (!Objects.equals(light.serial, serial)) {
            light.serial = serial;
            current = settings.get();
            light.until = now + current.lifetime();
        }
        if (!on && now >= light.until) {
            light.hide();
            return;
        }
        light.show(current == null ? settings.get() : current);
    }

    /**
     * Starts a frame. Called before the graph frame passes.
     */
    public static void beginFrame() {
        for (Light light : LIGHTS.values()) {
            light.seen = false;
        }
    }

    /**
     * Ends a frame, removing the lights no frame pass asked for.
     */
    public static void endFrame() {
        Iterator<Light> lights = LIGHTS.values().iterator();
        while (lights.hasNext()) {
            Light light = lights.next();
            if (!light.seen) {
                light.hide();
                lights.remove();
            }
        }
    }

    private static long now() {
        return Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
    }
}
