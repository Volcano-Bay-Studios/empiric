package xyz.volcanobay.empiric.api.thing;

import xyz.volcanobay.empiric.core.circuit.CircuitKinds;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector2fc;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.action.Actions;
import xyz.volcanobay.empiric.api.event.EmpiricEvents;
import xyz.volcanobay.empiric.api.event.ThingEvents;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.module.ControlKind;
import xyz.volcanobay.empiric.api.part.module.ControlSpec;
import xyz.volcanobay.empiric.api.part.module.Controls;
import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.networking.packet.ControlPointerC2SPacket;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The pointer contract for controls. Whatever drives the pointer, Empiric's crosshair input, a mod's cursor mode or a
 * screen, calls {@link #request} on the client with the pointer's place on the control's front. The client moves the
 * value at once and the server checks the player can reach the thing, raises {@link ThingEvents.ControlPointed} and
 * {@link ThingEvents.ControlChanging} on its modules, sets the value and syncs it back. Send at most one drag a tick,
 * adding up the movement in between.
 */
public final class ThingControls {

    private static final double SCROLL_PARTS = 20;
    private static final float DIAL_DEAD_ZONE = 0.25f;
    private static final Set<String> WARNED = new HashSet<>();
    private ThingControls() {
    }

    /**
     * @return The controls of the type, or an empty list if it has none
     */
    public static List<ControlSpec> all(PartType type) {
        Controls controls = PartModules.CONTROLS.get(type);
        return controls == null ? List.of() : controls.controls;
    }

    public static @Nullable ControlSpec get(PartType type, String id) {
        Controls controls = PartModules.CONTROLS.get(type);
        return controls == null ? null : controls.get(id);
    }

    /**
     * @return A new matrix from the control's frame to the pixels of the thing it is on
     */
    public static Matrix4f frame(ControlSpec control) {
        return Controls.frame(control);
    }

    /**
     * @return A new matrix from the control's frame to world coordinates in blocks, or null if the thing's type has no
     * such control or the thing isn't in the world
     */
    public static @Nullable Matrix4d toWorld(Thing thing, String control) {
        ControlSpec spec = get(thing.type(), control);
        ThingRoot root = thing.root();
        if (spec == null || root == null) {
            return null;
        }
        BlockPos anchor = root.anchor();
        Matrix4f local = thing.toRootPixels().mul(Controls.frame(spec));
        return new Matrix4d().translation(anchor.getX(), anchor.getY(), anchor.getZ()).scale(1 / 16.0).mul(new Matrix4d(local));
    }

    /**
     * Where a line meets the plane of a control's front, which goes on past the control's edges so a drag can leave it.
     *
     * @param from In world coordinates
     * @return The point in pixels of the control's frame, or null if the line runs along the plane or the control isn't
     * in the world
     */
    public static @Nullable Vector2f pointAt(Thing thing, String control, Vec3 from, Vec3 to) {
        ControlSpec spec = get(thing.type(), control);
        Matrix4d world = toWorld(thing, control);
        if (spec == null || world == null) {
            return null;
        }
        Matrix4d local = world.invert(new Matrix4d());
        Vector3d start = local.transformPosition(new Vector3d(from.x, from.y, from.z));
        Vector3d end = local.transformPosition(new Vector3d(to.x, to.y, to.z));
        double dz = end.z - start.z;
        if (Math.abs(dz) < 1.0E-9) {
            return null;
        }
        double t = (spec.depth / 2 - start.z) / dz;
        return new Vector2f((float) (start.x + (end.x - start.x) * t), (float) (start.y + (end.y - start.y) * t));
    }

    /**
     * @return The control's value, or null if it keeps none or the thing lacks the module
     */
    public static @Nullable Double value(Thing thing, ControlSpec control) {
        Module<?> module = module(thing, control);
        return module == null ? null : read(module, control);
    }

    /**
     * Works a control from the client. It moves the value in the client's world at once and asks the server to do the
     * same. A press of a control that names an action also predicts that action, which the server then runs. Call it
     * on the client.
     *
     * @param at    Where the pointer meets the control's front, in pixels of its frame
     * @param moved How far it moved since the last drag sent, in the same pixels
     * @return Whether the thing has the control
     */
    public static boolean request(Thing thing, String control, ControlPhase phase, Vector2fc at, Vector2fc moved, float scroll) {
        ControlSpec spec = get(thing.type(), control);
        if (spec == null) {
            return false;
        }
        Module<?> module = module(thing, spec);
        if (phase == ControlPhase.PRESS) {
            if (!spec.action.isEmpty()) {
                Actions.predict(thing, spec.action);
            }
        }
        if (module != null) {
            double old = read(module, spec);
            double next = next(spec, old, phase, at, moved, scroll);
            if (next != old && write(module, spec, next) && spec.kind != ControlKind.BUTTON) {
                GraphBehaviors.fire(thing, GraphBehaviors.controlEvent(control));
            }
        }
        if (phase == ControlPhase.PRESS && spec.kind == ControlKind.BUTTON) {
            GraphBehaviors.fire(thing, GraphBehaviors.controlEvent(control));
        }
        CompoundTag tag = new CompoundTag();
        tag.putUUID("thing", thing.id());
        tag.putString("control", control);
        tag.putByte("phase", (byte) phase.ordinal());
        tag.putFloat("x", at.x());
        tag.putFloat("y", at.y());
        tag.putFloat("dx", moved.x());
        tag.putFloat("dy", moved.y());
        tag.putFloat("scroll", scroll);
        PacketTarget.server().send(new ControlPointerC2SPacket(tag));
        return true;
    }

    /**
     * Runs a pointer action a client sent.
     */
    public static void handle(ServerPlayer player, CompoundTag tag) {
        Thing thing = tag.hasUUID("thing") ? Things.find(player.level(), tag.getUUID("thing")) : null;
        ControlPhase[] phases = ControlPhase.values();
        int phase = tag.getByte("phase");
        if (thing == null || phase < 0 || phase >= phases.length || !reaches(player, thing)) {
            return;
        }
        Vector2f at = new Vector2f(tag.getFloat("x"), tag.getFloat("y"));
        Vector2f moved = new Vector2f(tag.getFloat("dx"), tag.getFloat("dy"));
        apply(player, thing, tag.getString("control"), phases[phase], at, moved, tag.getFloat("scroll"));
    }

    /**
     * Works a control on the server, with its events, as a client's {@link #request} does. A press of a control that
     * names an action also runs that action, see {@link Actions#run}.
     *
     * @return Whether the value changed, the control's action ran, or the action was taken by a control that keeps no
     * value
     */
    public static boolean apply(Player player, Thing thing, String control, ControlPhase phase, Vector2fc at, Vector2fc moved, float scroll) {
        ControlSpec spec = get(thing.type(), control);
        if (spec == null) {
            return false;
        }
        Module<?> module = module(thing, spec);
        if (thing.hasModules() && EmpiricEvents.raise(thing, new ThingEvents.ControlPointed(thing, player, spec, phase, at, moved, scroll)).isCancelled()) {
            resend(module, spec);
            return false;
        }
        boolean acted = phase == ControlPhase.PRESS && !spec.action.isEmpty() && Actions.run(player, thing, spec.action);
        boolean changed = module != null && changeValue(player, thing, module, spec, phase, at, moved, scroll);
        if (phase == ControlPhase.PRESS && spec.kind == ControlKind.BUTTON) {
            if (module != null && WARNED.add(thing.type().id() + control)) {
                Empiric.LOGGER.warn("Control {} of {} is a button with a field, which is deprecated and will be removed. Use an action or the control:{} event instead", control, thing.type().id(), control);
            }
            GraphBehaviors.fire(thing, GraphBehaviors.controlEvent(control), player);
            acted = true;
        }
        return module == null || acted || changed;
    }

    private static boolean changeValue(Player player, Thing thing, Module<?> module, ControlSpec spec, ControlPhase phase, Vector2fc at, Vector2fc moved, float scroll) {
        double old = read(module, spec);
        double next = next(spec, old, phase, at, moved, scroll);
        if (next == old) {
            if (phase == ControlPhase.RELEASE) {
                resend(module, spec);
            }
            return false;
        }
        ThingEvents.ControlChanging changing = EmpiricEvents.raise(thing, new ThingEvents.ControlChanging(thing, player, spec, old, next));
        if (changing.isCancelled()) {
            resend(module, spec);
            return false;
        }
        next = settle(spec, changing.newValue());
        if (!write(module, spec, next)) {
            resend(module, spec);
            return false;
        }
        if (spec.kind != ControlKind.BUTTON) {
            GraphBehaviors.fire(thing, GraphBehaviors.controlEvent(spec.id), player);
        }
        return true;
    }

    /**
     * @return The value the control moves to from {@code current}, kept in its range and on its steps
     */
    public static double next(ControlSpec spec, double current, ControlPhase phase, Vector2fc at, Vector2fc moved, float scroll) {
        double range = spec.max - spec.min;
        double step = spec.steps > 0 ? range / spec.steps : range / SCROLL_PARTS;
        double value = current;
        switch (spec.kind) {
            case BUTTON -> {
                if (phase == ControlPhase.PRESS) {
                    value = spec.max;
                } else if (phase == ControlPhase.RELEASE) {
                    value = spec.min;
                }
            }
            case SWITCH -> {
                if (phase == ControlPhase.PRESS) {
                    if (spec.steps <= 1) {
                        value = current >= (spec.min + spec.max) / 2 ? spec.min : spec.max;
                    } else {
                        value = current + step > spec.max + step / 2 ? spec.min : current + step;
                    }
                } else if (phase == ControlPhase.SCROLL) {
                    value = current + Math.signum(scroll) * (spec.steps > 0 ? step : range);
                }
            }
            case DIAL -> {
                if (phase == ControlPhase.DRAG) {
                    value = current + turned(at, moved) / spec.turn * range;
                } else if (phase == ControlPhase.SCROLL) {
                    value = current + Math.signum(scroll) * step;
                }
            }
            case SLIDER -> {
                if (phase == ControlPhase.DRAG) {
                    float travel = spec.travel > 0 ? spec.travel : spec.width;
                    value = travel <= 0 ? current : current + moved.x() / travel * range;
                } else if (phase == ControlPhase.SCROLL) {
                    value = current + Math.signum(scroll) * step;
                }
            }
        }
        return value == current ? current : settle(spec, value);
    }

    /**
     * @return Degrees the pointer went clockwise around the middle, as seen from the front
     */
    private static double turned(Vector2fc at, Vector2fc moved) {
        float fromX = at.x() - moved.x();
        float fromY = at.y() - moved.y();
        if (Math.hypot(fromX, fromY) < DIAL_DEAD_ZONE || Math.hypot(at.x(), at.y()) < DIAL_DEAD_ZONE) {
            return 0;
        }
        double delta = Math.toDegrees(Math.atan2(at.y(), at.x()) - Math.atan2(fromY, fromX));
        delta = ((delta + 540) % 360) - 180;
        return -delta;
    }

    private static double settle(ControlSpec spec, double value) {
        double low = Math.min(spec.min, spec.max);
        double high = Math.max(spec.min, spec.max);
        double kept = Math.max(low, Math.min(high, value));
        if (spec.steps > 0 && spec.max != spec.min) {
            double step = (spec.max - spec.min) / spec.steps;
            kept = spec.min + Math.round((kept - spec.min) / step) * step;
        }
        return kept;
    }

    private static boolean reaches(Player player, Thing thing) {
        ThingRoot root = thing.root();
        return root != null && root.reachableBy(player);
    }

    private static void resend(@Nullable Module<?> module, ControlSpec spec) {
        if (module != null && module.side() == Side.SERVER) {
            module.markDirty(spec.ref().field());
        }
    }

    private static @Nullable Module<?> module(Thing thing, ControlSpec spec) {
        FieldRef ref = spec.ref();
        if (ref == null) {
            return null;
        }
        Module<?> module = ModuleFields.module(thing, ref.module());
        String kind = module == null ? null : ModuleFields.kind(module, ref.field());
        return CircuitKinds.BOOL.equals(kind) || CircuitKinds.NUMBER.equals(kind) ? module : null;
    }

    private static double read(Module<?> module, ControlSpec spec) {
        Object value = ModuleFields.read(module, spec.ref().field());
        if (value instanceof Boolean flag) {
            return flag ? spec.max : spec.min;
        }
        return value instanceof Double number ? number : spec.min;
    }

    private static boolean write(Module<?> module, ControlSpec spec, double value) {
        if (CircuitKinds.BOOL.equals(ModuleFields.kind(module, spec.ref().field()))) {
            return ModuleFields.write(module, spec.ref().field(), value > (spec.min + spec.max) / 2);
        }
        return ModuleFields.write(module, spec.ref().field(), value);
    }
}
