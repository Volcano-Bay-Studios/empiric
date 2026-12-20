package xyz.volcanobay.empiric.api.event;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2fc;
import xyz.volcanobay.empiric.api.action.ActionSpec;
import xyz.volcanobay.empiric.api.part.module.ControlSpec;
import xyz.volcanobay.empiric.api.part.module.PortSpec;
import xyz.volcanobay.empiric.api.thing.ControlPhase;
import xyz.volcanobay.empiric.api.thing.FieldRef;
import xyz.volcanobay.empiric.api.thing.Pose;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.ThingRoot;
import xyz.volcanobay.empiric.api.thing.Things;
import xyz.volcanobay.empiric.core.circuit.CircuitRecord;
import xyz.volcanobay.empiric.core.module.CancellableEvent;

import java.util.List;
import java.util.UUID;

/**
 * Events raised on the modules of a {@link Thing} on the server, and only when it has modules. Handle one with a
 * {@code @Subscribe} method that takes its class.
 */
public final class ThingEvents {

    private ThingEvents() {
    }

    /**
     * What every thing event carries.
     */
    public abstract static class Base extends CancellableEvent {

        private final Thing thing;

        protected Base(Thing thing) {
            this.thing = thing;
        }

        public Thing thing() {
            return thing;
        }
    }

    /**
     * A player used the thing. Cancelling means a handler took the use, and nothing after it runs.
     */
    public static class Used extends Base {

        private final Player player;
        private final InteractionHand hand;
        private final ItemStack stack;

        public Used(Thing thing, Player player, InteractionHand hand, ItemStack stack) {
            super(thing);
            this.player = player;
            this.hand = hand;
            this.stack = stack;
        }

        public Player player() {
            return player;
        }

        public InteractionHand hand() {
            return hand;
        }

        /**
         * @return What the player holds, which is empty for a use with an empty hand
         */
        public ItemStack stack() {
            return stack;
        }
    }

    /**
     * A player used an empty slot of the thing, or the free room of a bay or surface. Cancelling means a handler took
     * the use, and the held part is not put in.
     */
    public static class SlotUsed extends Base {

        private final String slot;
        private final Player player;
        private final InteractionHand hand;
        private final ItemStack stack;

        public SlotUsed(Thing owner, String slot, Player player, InteractionHand hand, ItemStack stack) {
            super(owner);
            this.slot = slot;
            this.player = player;
            this.hand = hand;
            this.stack = stack;
        }

        public String slot() {
            return slot;
        }

        public Player player() {
            return player;
        }

        public InteractionHand hand() {
            return hand;
        }

        /**
         * @return What the player holds, which is empty for a use with an empty hand
         */
        public ItemStack stack() {
            return stack;
        }
    }

    /**
     * Something is about to be put into a slot of the thing. Cancelling refuses it.
     */
    public static class Inserting extends Base {

        private final Thing child;
        private final String slot;
        private final Pose pose;

        public Inserting(Thing parent, Thing child, String slot, Pose pose) {
            super(parent);
            this.child = child;
            this.slot = slot;
            this.pose = pose;
        }

        public Thing child() {
            return child;
        }

        public String slot() {
            return slot;
        }

        public Pose pose() {
            return pose;
        }
    }

    /**
     * Something is about to be taken out of a slot of the thing. Cancelling refuses it, except for a forced removal,
     * which doesn't raise this.
     */
    public static class Removing extends Base {

        private final Thing child;
        private final String slot;
        private final Things.RemoveReason reason;

        public Removing(Thing parent, Thing child, String slot, Things.RemoveReason reason) {
            super(parent);
            this.child = child;
            this.slot = slot;
            this.reason = reason;
        }

        public Thing child() {
            return child;
        }

        public String slot() {
            return slot;
        }

        public Things.RemoveReason reason() {
            return reason;
        }
    }

    /**
     * Something was put into a slot of the thing.
     */
    public static class ChildAdded extends Base {

        private final Thing child;
        private final String slot;

        public ChildAdded(Thing parent, Thing child, String slot) {
            super(parent);
            this.child = child;
            this.slot = slot;
        }

        public Thing child() {
            return child;
        }

        public String slot() {
            return slot;
        }
    }

    /**
     * Something was taken out of a slot of the thing.
     */
    public static class ChildRemoved extends Base {

        private final Thing child;
        private final String slot;

        public ChildRemoved(Thing parent, Thing child, String slot) {
            super(parent);
            this.child = child;
            this.slot = slot;
        }

        public Thing child() {
            return child;
        }

        public String slot() {
            return slot;
        }
    }

    /**
     * Raised on a thing when it is put into a thing or taken out of one. The old or new parent is null when it had or
     * has none.
     */
    public static class ParentChanged extends Base {

        private final @Nullable Thing oldParent;
        private final @Nullable Thing newParent;

        public ParentChanged(Thing thing, @Nullable Thing oldParent, @Nullable Thing newParent) {
            super(thing);
            this.oldParent = oldParent;
            this.newParent = newParent;
        }

        public @Nullable Thing oldParent() {
            return oldParent;
        }

        public @Nullable Thing newParent() {
            return newParent;
        }
    }

    /**
     * Raised every server tick for a thing whose type has {@link xyz.volcanobay.empiric.api.part.PartModules#TICKS} or
     * a behavior graph that needs ticks.
     */
    public static class Ticked extends Base {

        public Ticked(Thing thing) {
            super(thing);
        }
    }

    /**
     * Raised on a thing, on the server and on a client, when a module field changed through
     * {@link xyz.volcanobay.empiric.api.thing.ModuleFields#write} or was reported with
     * {@link xyz.volcanobay.empiric.api.thing.ModuleFields#changed}. Plain assignment to a field raises nothing.
     * Cancelling does nothing.
     */
    public static class FieldChanged extends Base {

        private final FieldRef ref;
        private final @Nullable Object oldValue;
        private final @Nullable Object newValue;

        public FieldChanged(Thing thing, FieldRef ref, @Nullable Object oldValue, @Nullable Object newValue) {
            super(thing);
            this.ref = ref;
            this.oldValue = oldValue;
            this.newValue = newValue;
        }

        public FieldRef ref() {
            return ref;
        }

        /**
         * @return The old value as a Boolean, Double or String
         */
        public @Nullable Object oldValue() {
            return oldValue;
        }

        /**
         * @return The new value as a Boolean, Double or String
         */
        public @Nullable Object newValue() {
            return newValue;
        }
    }

    /**
     * Raised on a thing by {@link xyz.volcanobay.empiric.api.graph.GraphBehaviors#fire} and by the event_out node of
     * its behavior graph. The thing's graphs read it with their event_in nodes. Cancelling does nothing.
     */
    public static class BehaviorEvent extends Base {

        private final String name;
        private final @Nullable Player player;
        private final @Nullable CircuitRecord data;

        public BehaviorEvent(Thing thing, String name) {
            this(thing, name, null);
        }

        public BehaviorEvent(Thing thing, String name, @Nullable Player player) {
            this(thing, name, player, null);
        }

        public BehaviorEvent(Thing thing, String name, @Nullable Player player, @Nullable CircuitRecord data) {
            super(thing);
            this.name = name;
            this.player = player;
            this.data = data;
        }

        /**
         * @return What the event carries, such as what a projectile hit, which event_in nodes give as data, or null
         */
        public @Nullable CircuitRecord data() {
            return data;
        }

        public String name() {
            return name;
        }

        /**
         * @return The player who caused the event, or null
         */
        public @Nullable Player player() {
            return player;
        }
    }

    /**
     * Raised on a thing when it is put into a slot of an entity. Cancelling does nothing.
     */
    public static class EnteredRoot extends Base {

        private final ThingRoot root;
        private final String slot;

        public EnteredRoot(Thing thing, ThingRoot root, String slot) {
            super(thing);
            this.root = root;
            this.slot = slot;
        }

        public ThingRoot root() {
            return root;
        }

        public String slot() {
            return slot;
        }
    }

    /**
     * Raised on a thing when it is taken out of a slot of an entity. Cancelling does nothing.
     */
    public static class LeftRoot extends Base {

        private final ThingRoot root;
        private final String slot;

        public LeftRoot(Thing thing, ThingRoot root, String slot) {
            super(thing);
            this.root = root;
            this.slot = slot;
        }

        public ThingRoot root() {
            return root;
        }

        public String slot() {
            return slot;
        }
    }

    /**
     * A player's pointer did something to a control of the thing, on the server. Cancelling stops the control's own
     * change of its value, and the player's client gets the true value back.
     */
    public static class ControlPointed extends Base {

        private final Player player;
        private final ControlSpec control;
        private final ControlPhase phase;
        private final Vector2fc at;
        private final Vector2fc moved;
        private final float scroll;

        /**
         * @param at    Where the pointer meets the control's front, in pixels of its frame
         * @param moved How far it moved since the last drag, in the same pixels
         */
        public ControlPointed(Thing thing, Player player, ControlSpec control, ControlPhase phase, Vector2fc at, Vector2fc moved, float scroll) {
            super(thing);
            this.player = player;
            this.control = control;
            this.phase = phase;
            this.at = at;
            this.moved = moved;
            this.scroll = scroll;
        }

        public Player player() {
            return player;
        }

        public ControlSpec control() {
            return control;
        }

        public ControlPhase phase() {
            return phase;
        }

        public Vector2fc at() {
            return at;
        }

        public Vector2fc moved() {
            return moved;
        }

        public float scroll() {
            return scroll;
        }
    }

    /**
     * A control's value is about to change on the server. A handler can change the new value, which is still kept in
     * the control's range, or cancel to keep the old one.
     */
    public static class ControlChanging extends Base {

        private final Player player;
        private final ControlSpec control;
        private final double oldValue;
        private double newValue;

        public ControlChanging(Thing thing, Player player, ControlSpec control, double oldValue, double newValue) {
            super(thing);
            this.player = player;
            this.control = control;
            this.oldValue = oldValue;
            this.newValue = newValue;
        }

        public Player player() {
            return player;
        }

        public ControlSpec control() {
            return control;
        }

        public double oldValue() {
            return oldValue;
        }

        public double newValue() {
            return newValue;
        }

        public void setNewValue(double value) {
            this.newValue = value;
        }
    }

    /**
     * Raised on a thing whose type has ports when the ports moved or are going away, so the wire or pipe system holding
     * them can stretch, disconnect or drop its ends. It comes for the thing and for each of its descendants with ports.
     * Moving with its root, such as an entity walking, raises nothing, so read the ports' place each tick if that
     * matters. Cancelling does nothing.
     */
    public static class PortsMoved extends Base {

        /**
         * Why the ports changed.
         */
        public enum Cause {
            /**
             * The thing or one of its ancestors moved to another place or parent. The ports are at their new place.
             */
            MOVED,
            /**
             * It is about to be packed into an item, and then leaves the world.
             */
            PACKED,
            /**
             * It is about to be destroyed.
             */
            DESTROYED
        }

        private final List<PortSpec> ports;
        private final Cause cause;

        public PortsMoved(Thing thing, List<PortSpec> ports, Cause cause) {
            super(thing);
            this.ports = List.copyOf(ports);
            this.cause = cause;
        }

        public List<PortSpec> ports() {
            return ports;
        }

        public Cause cause() {
            return cause;
        }
    }

    /**
     * A player or code asks to run an action of the thing on the server, after the reach and {@code when} checks.
     * Cancelling refuses it, so its event doesn't fire.
     */
    public static class ActionRequested extends Base {

        private final @Nullable Player player;
        private final ActionSpec action;

        public ActionRequested(Thing thing, @Nullable Player player, ActionSpec action) {
            super(thing);
            this.player = player;
            this.action = action;
        }

        /**
         * @return The player asking, or null when code runs the action
         */
        public @Nullable Player player() {
            return player;
        }

        public ActionSpec action() {
            return action;
        }
    }

    /**
     * A dock link of the thing was made or removed, which comes for both things of the link. The other thing may not be
     * loaded when a link ends. Cancelling does nothing.
     */
    public static class DockChanged extends Base {

        private final String port;
        private final UUID other;
        private final boolean docked;
        private final boolean asMount;

        /**
         * @param port    The port of the mount the link is at
         * @param other   The id of the thing on the other end
         * @param docked  Whether the link was made, and not removed
         * @param asMount Whether this thing is the mount, and not the docked thing
         */
        public DockChanged(Thing thing, String port, UUID other, boolean docked, boolean asMount) {
            super(thing);
            this.port = port;
            this.other = other;
            this.docked = docked;
            this.asMount = asMount;
        }

        public String port() {
            return port;
        }

        public UUID other() {
            return other;
        }

        public boolean docked() {
            return docked;
        }

        public boolean asMount() {
            return asMount;
        }
    }
}
