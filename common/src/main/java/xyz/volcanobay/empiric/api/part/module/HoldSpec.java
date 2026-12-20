package xyz.volcanobay.empiric.api.part.module;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.part.Frames;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.thing.ThingAttachments;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.module.Module;

/**
 * How a part sits in a hand. Every value is in pixels or degrees in the part's own unrotated frame, the same one its
 * shapes and slots use.
 *
 * <p>The hand frame is the frame of the closed fist. Its +z points forward out of the fist and its +y is up. With a
 * zero yaw, pitch and roll the part's +z (its depth axis) points forward out of the fist, its +y is up, and the grip is the point
 * of the part the fist closes on. The yaw, pitch and roll turn the part in the hand about the grip, as a yaw about Y, then a
 * pitch about X and then a roll about Z. A positive pitch tilts the part's +z up, as for a slot.
 *
 * @deprecated Give the part {@code held} and {@code foregrip} attachments instead, see
 * {@link xyz.volcanobay.empiric.api.thing.ThingAttachments#heldFrame}.
 */
@Deprecated(forRemoval = true)
// Remove after 0.2.19
public class HoldSpec extends Module<TypeAttachment> {

    /**
     * The point the fist closes on, or null for the default. The default is the middle of the width and of the height,
     * and a sixth of the depth from the min corner, which is a third of the depth behind the middle.
     */
    @Data(optional = true)
    public Vector3f grip;
    /**
     * The yaw, pitch and roll in degrees of the part in the hand.
     */
    @Data
    public float yaw;
    @Data
    public float pitch;
    @Data
    public float roll;
    /**
     * Where a second hand holds the part when it is wielded in two hands, or null if it isn't.
     */
    @Data(optional = true)
    public Vector3f foregrip;

    /**
     * @return The part type's hold, or one with the default grip and no rotation if it gives none
     */
    public static HoldSpec of(PartType type) {
        HoldSpec spec = PartModules.HOLD.get(type);
        return spec == null ? new HoldSpec() : spec;
    }

    /**
     * @return A new vector of the grip a part has when it gives none, in pixels
     */
    public static Vector3f defaultGrip(PartType type) {
        return new Vector3f(type.width() / 2f, type.height() / 2f, type.depth() / 6f);
    }

    /**
     * @return A new vector of the grip in pixels, which is the default if none is given
     */
    public Vector3f grip(PartType type) {
        return grip == null ? defaultGrip(type) : new Vector3f(grip);
    }

    /**
     * @return The foregrip in pixels as a new vector, or null if the part isn't held in two hands
     */
    public @Nullable Vector3f foregrip() {
        return foregrip == null ? null : new Vector3f(foregrip);
    }

    /**
     * @return A new matrix that turns the part's directions into the hand's
     */
    public Matrix4f rotationMatrix() {
        return Frames.rotate(new Matrix4f(), yaw, pitch, roll);
    }

    /**
     * @param handFrame  the fist's frame in pixels, with +z forward out of the fist and +y up
     * @param fistOffset where the grip sits in the hand frame in pixels, which is zero to hold the part right at the fist
     * @return A new matrix from the part's pixels to the hand frame's space, so the grip lands on the fist plus the
     * offset with the rotation applied
     */
    public Matrix4f frame(Matrix4fc handFrame, PartType type, Vector3fc fistOffset) {
        return new Matrix4f(handFrame).translate(fistOffset).mul(rotationMatrix()).translate(grip(type).negate());
    }

    /**
     * Works out {@link #frame} for the type's own held attachment, or its hold, or the default one if it gives none.
     */
    public static Matrix4f toHand(Matrix4fc handFrame, PartType type, Vector3fc fistOffset) {
        return ThingAttachments.toHand(new Matrix4f(handFrame).translate(fistOffset), type);
    }
}
