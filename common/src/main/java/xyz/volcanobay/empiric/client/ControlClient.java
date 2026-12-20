package xyz.volcanobay.empiric.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import xyz.volcanobay.empiric.api.thing.ControlPhase;
import xyz.volcanobay.empiric.api.thing.ControlTarget;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingAim;
import xyz.volcanobay.empiric.api.thing.ThingClientOptions;
import xyz.volcanobay.empiric.api.thing.ThingControls;

public final class ControlClient {

    private static final double LOOK_SCALE = 0.15;

    private static final Vector2f NONE = new Vector2f();

    private static @Nullable ControlTarget aimed;
    private static @Nullable Thing hoveredThing;
    private static @Nullable String hoveredId;
    private static @Nullable Thing dragThing;
    private static @Nullable String dragId;
    private static Vector2f lastAt = new Vector2f();
    private static double lookYaw;
    private static double lookPitch;
    private static boolean looked;

    private ControlClient() {
    }

    public static @Nullable ControlTarget aimed() {
        return aimed;
    }

    public static boolean dragging() {
        return dragThing != null;
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            clear();
            return;
        }
        if (dragThing != null) {
            drag(minecraft, player);
            return;
        }
        aimed = ThingClientOptions.controls() ? pick(minecraft, player) : null;
        Thing thing = aimed == null ? null : aimed.thing();
        String id = aimed == null ? null : aimed.control().id;
        if (thing == hoveredThing && (id == null ? hoveredId == null : id.equals(hoveredId))) {
            return;
        }
        if (hoveredThing != null && hoveredId != null) {
            ThingControls.request(hoveredThing, hoveredId, ControlPhase.LEAVE, lastAt, NONE, 0);
        }
        hoveredThing = thing;
        hoveredId = id;
        if (aimed != null) {
            lastAt = new Vector2f(aimed.at());
            ThingControls.request(thing, id, ControlPhase.HOVER, lastAt, NONE, 0);
        }
    }

    public static boolean use() {
        if (dragThing != null) {
            return true;
        }
        if (!ThingClientOptions.controls() || aimed == null) {
            return false;
        }
        ControlTarget target = aimed;
        dragThing = target.thing();
        dragId = target.control().id;
        lastAt = new Vector2f(target.at());
        lookYaw = 0;
        lookPitch = 0;
        looked = false;
        ThingControls.request(dragThing, dragId, ControlPhase.PRESS, lastAt, NONE, 0);
        return true;
    }

    public static boolean scroll(double amount) {
        if (!ThingClientOptions.controls() || amount == 0) {
            return false;
        }
        float scroll = (float) Math.signum(amount);
        if (dragThing != null) {
            ThingControls.request(dragThing, dragId, ControlPhase.SCROLL, lastAt, NONE, scroll);
            return true;
        }
        if (aimed == null) {
            return false;
        }
        ThingControls.request(aimed.thing(), aimed.control().id, ControlPhase.SCROLL, aimed.at(), NONE, scroll);
        return true;
    }

    public static void look(double yaw, double pitch) {
        lookYaw += yaw * LOOK_SCALE;
        lookPitch = Mth.clamp(lookPitch + pitch * LOOK_SCALE, -180, 180);
        looked = true;
    }

    private static void drag(Minecraft minecraft, LocalPlayer player) {
        Thing thing = dragThing;
        String id = dragId;
        if (!minecraft.options.keyUse.isDown() || thing.root() == null) {
            ThingControls.request(thing, id, ControlPhase.RELEASE, lastAt, NONE, 0);
            dragThing = null;
            dragId = null;
            looked = false;
            return;
        }
        if (!looked) {
            return;
        }
        looked = false;
        Vec3 from = player.getEyePosition();
        float pitch = Mth.clamp((float) (player.getXRot() + lookPitch), -90, 90);
        float yaw = (float) (player.getYRot() + lookYaw);
        Vec3 to = from.add(Vec3.directionFromRotation(pitch, yaw).scale(player.blockInteractionRange()));
        Vector2f at = ThingControls.pointAt(thing, id, from, to);
        if (at == null) {
            return;
        }
        Vector2f moved = new Vector2f(at).sub(lastAt);
        lastAt = at;
        ThingControls.request(thing, id, ControlPhase.DRAG, at, moved, 0);
    }

    private static @Nullable ControlTarget pick(Minecraft minecraft, LocalPlayer player) {
        Vec3 from = player.getEyePosition();
        Vec3 to = from.add(player.getViewVector(1.0f).scale(player.blockInteractionRange()));
        ControlTarget target = ThingAim.pickControl(minecraft.level, from, to);
        if (target == null) {
            return null;
        }
        // A control on a part in the grid is inside the part block's own hit, so that hit doesn't hide it
        if (ThingAim.hides(minecraft.level, minecraft.hitResult, from, target.block(), target.entity(), target.distance(), true)) {
            return null;
        }
        return target;
    }

    private static void clear() {
        aimed = null;
        hoveredThing = null;
        hoveredId = null;
        dragThing = null;
        dragId = null;
        looked = false;
    }
}
