package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import xyz.volcanobay.empiric.api.part.Frames;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.module.Attachments;
import xyz.volcanobay.empiric.api.part.module.HoldSpec;
import xyz.volcanobay.empiric.api.part.module.PointSpec;
import xyz.volcanobay.empiric.api.part.module.SlotKind;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;

import java.util.List;

/**
 * The attachments of parts, which are the named points a part plugs into sockets by.
 */
public final class ThingAttachments {

    /**
     * The attachment a hand closes on. A hand is a socket that accepts it.
     */
    public static final String HELD = "held";
    /**
     * The attachment a second hand reaches for when the part is wielded in two hands.
     */
    public static final String FOREGRIP = "foregrip";

    private ThingAttachments() {
    }

    /**
     * @return The attachments of the type, or an empty list if it has none
     */
    public static List<PointSpec> attachments(PartType type) {
        Attachments attachments = PartModules.ATTACHMENTS.get(type);
        return attachments == null ? List.of() : attachments.attachments;
    }

    /**
     * @return The attachment of the type with the id, or null if there is none
     */
    public static @Nullable PointSpec get(PartType type, String id) {
        Attachments attachments = PartModules.ATTACHMENTS.get(type);
        return attachments == null ? null : attachments.get(id);
    }

    /**
     * @return A new matrix from the attachment's frame to the part's pixels. Unlike a point, an attachment with no
     * direction faces +z.
     */
    public static Matrix4f frame(PointSpec point) {
        float yaw = point.yaw == null ? 0 : point.yaw;
        float pitch = point.pitch == null ? 0 : point.pitch;
        float roll = point.roll == null ? 0 : point.roll;
        return Frames.rotate(new Matrix4f().translate(point.x, point.y, point.z), yaw, pitch, roll);
    }

    /**
     * @return A new matrix from the type's {@link #HELD} attachment frame to its pixels. A type without one is held by
     * the middle of its width and height and a sixth of its depth from the back, without a turn.
     */
    public static Matrix4f heldFrame(PartType type) {
        PointSpec held = get(type, HELD);
        if (held != null) {
            return frame(held);
        }
        HoldSpec hold = PartModules.HOLD.get(type);
        if (hold != null) { // Remove after 0.2.19
            return new Matrix4f().translate(hold.grip(type)).mul(hold.rotationMatrix().invert());
        }
        return new Matrix4f().translate(HoldSpec.defaultGrip(type));
    }

    /**
     * @param handFrame the fist's frame in pixels, with +z forward out of the fist and +y up
     * @return A new matrix from the type's pixels to the hand frame's space, so its held attachment lands on the fist
     */
    public static Matrix4f toHand(Matrix4fc handFrame, PartType type) {
        return new Matrix4f(handFrame).mul(heldFrame(type).invert());
    }

    /**
     * @return The attachment the part would be placed by in the socket, which is the first entry of the socket's
     * accepted list that names an attachment of the type, or null if there is none or the slot isn't a socket
     */
    public static @Nullable PointSpec matching(SlotSpec spec, PartType type) {
        if (spec.kind != SlotKind.SOCKET) {
            return null;
        }
        for (String accepted : spec.accepts) {
            PointSpec point = accepted.startsWith("#") ? null : get(type, accepted);
            if (point != null) {
                return point;
            }
        }
        return null;
    }

    /**
     * @return Whether the slot takes a child of the type with the stack. An empty accepted list takes anything. An entry
     * matches by an item tag the stack is in, the id of the type, or an attachment of the type.
     */
    public static boolean accepts(SlotSpec spec, PartType type, ItemStack stack) {
        if (spec.accepts.isEmpty()) {
            return true;
        }
        for (String accepted : spec.accepts) {
            if (accepted.startsWith("#")) {
                ResourceLocation tag = ResourceLocation.tryParse(accepted.substring(1));
                if (tag != null && stack.is(TagKey.create(Registries.ITEM, tag))) {
                    return true;
                }
            } else if (accepted.equals(type.id().toString()) || get(type, accepted) != null) {
                return true;
            }
        }
        return false;
    }
}
