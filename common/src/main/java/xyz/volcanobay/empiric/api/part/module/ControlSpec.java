package xyz.volcanobay.empiric.api.part.module;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.thing.FieldRef;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.data.SelfSpec;

/**
 * A button, switch, dial or slider on a thing, worked by the pointer. Its frame is at x, y, z (its middle, in the
 * thing's pixels) turned by yaw, tilted by pitch and rolled, and its front faces the frame's +z. The pointer is read where
 * it meets the front face, in pixels of the frame's x and y.
 *
 * <p>Its value lives in a synced {@code @Data} field of one of the thing's modules, named by {@link #field} as a full
 * field reference such as {@code mymod:switch.on}. The field may be a boolean or a number. The client moves it at once and the server applies the same
 * change and sends the true value back. A control without a field still raises its pointer events. A button raises the
 * thing's {@code control:<id>} event on every press, with or without a field. A control that names an {@link #action}
 * runs that action of the thing when it is pressed, through
 * {@link xyz.volcanobay.empiric.api.action.Actions}.
 */
@SelfSpec
public class ControlSpec {

    @Data
    public String id = "";
    @Data
    public ControlKind kind = ControlKind.BUTTON;
    @Data
    public float x;
    @Data
    public float y;
    @Data
    public float z;
    @Data
    public float width = 2;
    @Data
    public float height = 2;
    @Data
    public float depth = 1;
    @Data
    public float yaw;
    @Data
    public float pitch;
    @Data
    public float roll;
    /**
     * The id of the module type holding the value, or empty for none
     *
     * @deprecated Put the module in {@link #field}, as {@code module.field}.
     */
    @Deprecated(forRemoval = true)
    @Data
    public String module = "";
    /**
     * The synced field holding the value, as {@code namespace:module.field}, or empty for none
     */
    @Data
    public String field = "";

    private transient String parsed;
    private transient FieldRef ref;
    @Data
    public double min;
    @Data
    public double max = 1;
    /**
     * How many even steps the range has, or 0 for any value in it
     */
    @Data
    public int steps;
    /**
     * Degrees a dial turns for its whole range
     */
    @Data
    public float turn = 270;
    /**
     * Pixels a slider is dragged for its whole range, or 0 for its width
     */
    @Data
    public float travel;
    /**
     * The id of an action of the thing that pressing the control runs, or empty for none
     */
    @Data
    public String action = "";

    public static ControlSpec button(String id, float x, float y, float z, float width, float height, float depth) {
        return of(id, ControlKind.BUTTON, x, y, z, width, height, depth);
    }

    public static ControlSpec toggle(String id, float x, float y, float z, float width, float height, float depth) {
        return of(id, ControlKind.SWITCH, x, y, z, width, height, depth);
    }

    public static ControlSpec dial(String id, float x, float y, float z, float width, float height, float depth) {
        return of(id, ControlKind.DIAL, x, y, z, width, height, depth);
    }

    public static ControlSpec slider(String id, float x, float y, float z, float width, float height, float depth) {
        return of(id, ControlKind.SLIDER, x, y, z, width, height, depth);
    }

    private static ControlSpec of(String id, ControlKind kind, float x, float y, float z, float width, float height, float depth) {
        ControlSpec spec = new ControlSpec();
        spec.id = id;
        spec.kind = kind;
        spec.x = x;
        spec.y = y;
        spec.z = z;
        spec.width = width;
        spec.height = height;
        spec.depth = depth;
        return spec;
    }

    /**
     * Keeps its value in a synced field of a module of the thing.
     *
     * @param ref the module type id, a dot and the field id, such as {@code mymod:switch.on}
     */
    public ControlSpec bind(String ref) {
        this.field = ref;
        return this;
    }

    /**
     * @deprecated Use {@link #bind(String)} with {@code module.field}.
     */
    @Deprecated(forRemoval = true)
    public ControlSpec bind(String module, String field) {
        return bind(module + "." + field);
    }

    /**
     * @return The field the control keeps its value in, or null if it keeps none or the reference is malformed
     */
    public @Nullable FieldRef ref() {
        if (!field.equals(parsed)) {
            ref = FieldRef.parse(field);
            parsed = field;
        }
        return ref;
    }

    public ControlSpec range(double min, double max) {
        this.min = min;
        this.max = max;
        return this;
    }

    public ControlSpec steps(int steps) {
        this.steps = steps;
        return this;
    }

    public ControlSpec facing(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = pitch;
        return this;
    }

    public ControlSpec turn(float degrees) {
        this.turn = degrees;
        return this;
    }

    public ControlSpec travel(float pixels) {
        this.travel = pixels;
        return this;
    }

    /**
     * Runs the thing's action with that id each time the control is pressed, as well as changing its value.
     */
    public ControlSpec action(String action) {
        this.action = action;
        return this;
    }
}
