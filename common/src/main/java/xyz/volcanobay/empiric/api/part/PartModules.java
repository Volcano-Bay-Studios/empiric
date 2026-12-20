package xyz.volcanobay.empiric.api.part;

import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.module.HolderModuleType;
import xyz.volcanobay.empiric.api.part.module.*;
import xyz.volcanobay.empiric.core.registry.Register;

public final class PartModules {

    /**
     * Entities collide with it.
     */
    @Register("solid")
    public static final HolderModuleType<Flag, TypeAttachment, Object> SOLID = HolderModuleType.TYPE.builder(Flag.class, Flag::new).build();
    /**
     * It turns to face away from the player placing it.
     */
    @Register("rotatable")
    public static final HolderModuleType<Flag, TypeAttachment, Object> ROTATABLE = HolderModuleType.TYPE.builder(Flag.class, Flag::new).build();
    /**
     * It sits flat on the face of the block it is placed against, so it can go on walls and ceilings.
     */
    @Register("mounts")
    public static final HolderModuleType<Flag, TypeAttachment, Object> MOUNTS = HolderModuleType.TYPE.builder(Flag.class, Flag::new).build();
    /**
     * It's only ever held, never placed.
     */
    @Register("handheld")
    public static final HolderModuleType<Flag, TypeAttachment, Object> HANDHELD = HolderModuleType.TYPE.builder(Flag.class, Flag::new).build();
    /**
     * Its model is drawn once, single sided, rather than as translucent back and front faces.
     */
    @Register("opaque")
    public static final HolderModuleType<Flag, TypeAttachment, Object> OPAQUE = HolderModuleType.TYPE.builder(Flag.class, Flag::new).build();
    /**
     * An empty hand picks it up only while sneaking.
     */
    @Register("sneak_pickup")
    public static final HolderModuleType<Flag, TypeAttachment, Object> SNEAK_PICKUP = HolderModuleType.TYPE.builder(Flag.class, Flag::new).build();
    /**
     * Its thing gets a {@code ThingEvents.Ticked} every server tick, if the thing has modules. A type with a behavior
     * graph that needs ticks gets them without this type module.
     */
    @Register("ticks")
    public static final HolderModuleType<Flag, TypeAttachment, Object> TICKS = HolderModuleType.TYPE.builder(Flag.class, Flag::new).build();
    /**
     * What its body is aimed at and outlined by, instead of its shapes, for sloped or turned faces. Data gives a
     * {@code "boxes"} list, see {@link HitboxSpec}.
     */
    @Register("hitboxes")
    public static final HolderModuleType<Hitboxes, TypeAttachment, Object> HITBOXES = HolderModuleType.TYPE.builder(Hitboxes.class, Hitboxes::new).build();
    @Register("support")
    public static final HolderModuleType<Support, TypeAttachment, Object> SUPPORT = HolderModuleType.TYPE.builder(Support.class, Support::new).build();
    @Register("shapes")
    public static final HolderModuleType<Shapes, TypeAttachment, Object> SHAPES = HolderModuleType.TYPE.builder(Shapes.class, Shapes::new).build();
    @Register("slots")
    public static final HolderModuleType<Slots, TypeAttachment, Object> SLOTS = HolderModuleType.TYPE.builder(Slots.class, Slots::new).build();
    /**
     * Where wires and pipes attach, see {@link xyz.volcanobay.empiric.api.thing.ThingPorts}.
     */
    @Register("ports")
    public static final HolderModuleType<Ports, TypeAttachment, Object> PORTS = HolderModuleType.TYPE.builder(Ports.class, Ports::new).build();
    @Register("rack_units")
    public static final HolderModuleType<RackUnits, TypeAttachment, Object> RACK_UNITS = HolderModuleType.TYPE.builder(RackUnits.class, RackUnits::new).build();
    /**
     * Buttons, switches, dials and sliders worked by the pointer, see {@code ThingControls}.
     */
    @Register("controls")
    public static final HolderModuleType<Controls, TypeAttachment, Object> CONTROLS = HolderModuleType.TYPE.builder(Controls.class, Controls::new).build();

    /**
     * How the part sits in a hand when it is held, see {@link HoldSpec}.
     *
     * @deprecated Give the part {@code held} and {@code foregrip} attachments instead.
     */
    @Deprecated(forRemoval = true)
    // Remove after 0.2.19
    @Register("hold")
    public static final HolderModuleType<HoldSpec, TypeAttachment, Object> HOLD = HolderModuleType.TYPE.builder(HoldSpec.class, HoldSpec::new).build();
    /**
     * Named points on the part, such as where a light shines from, see {@link PointSpec}.
     */
    @Register("points")
    public static final HolderModuleType<Points, TypeAttachment, Object> POINTS = HolderModuleType.TYPE.builder(Points.class, Points::new).build();
    /**
     * Named points where the part plugs into a socket that accepts the attachment's id, see {@link PointSpec}.
     */
    @Register("attachments")
    public static final HolderModuleType<Attachments, TypeAttachment, Object> ATTACHMENTS = HolderModuleType.TYPE.builder(Attachments.class, Attachments::new).build();

    private PartModules() {
    }
}
