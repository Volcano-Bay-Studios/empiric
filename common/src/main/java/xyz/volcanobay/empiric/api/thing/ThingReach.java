package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.api.part.module.PointSpec;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.system.HeldThings;

/**
 * Where an entity's slot or hand reaches for an attachment of a thing the same entity holds elsewhere, such as an off
 * hand on the {@link ThingAttachments#FOREGRIP foregrip} of a weapon in the main hand.
 */
public final class ThingReach {

    private ThingReach() {
    }

    /**
     * Looks through the things the entity holds, which are those in its main hand, its off hand and then its body slots.
     * A thing's child parts aren't searched.
     *
     * @param attachmentId an attachment id such as {@link ThingAttachments#FOREGRIP}
     * @return A new matrix from the attachment's frame to world coordinates in blocks, or null if the entity holds no
     * thing with the attachment
     */
    public static @Nullable Matrix4d target(Entity entity, String attachmentId, float partialTick) {
        if (entity instanceof Player player) {
            for (InteractionHand hand : InteractionHand.values()) {
                Thing held = HeldThings.get(player, hand);
                Matrix4d found = held == null ? null : frame(held, attachmentId, held.toRootPixels(), entity.blockPosition().getX(), entity.blockPosition().getY(), entity.blockPosition().getZ());
                if (found != null) {
                    return found;
                }
            }
        }
        EntityThingRoot root = EntityThings.find(entity);
        if (root == null) {
            return null;
        }
        double x = Mth.lerp(partialTick, entity.xo, entity.getX());
        double y = Mth.lerp(partialTick, entity.yo, entity.getY());
        double z = Mth.lerp(partialTick, entity.zo, entity.getZ());
        for (Thing thing : root.all().values()) {
            Matrix4d found = frame(thing, attachmentId, root.toEntity(thing, partialTick), x, y, z);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /**
     * @return The world frame of the slot's {@link SlotSpec#reach reach} attachment if the slot has one and is empty,
     * as for {@link #target(Entity, String, float)}, or null
     */
    public static @Nullable Matrix4d target(Entity entity, SlotSpec slot, float partialTick) {
        if (slot.reach.isEmpty()) {
            return null;
        }
        EntityThingRoot root = EntityThings.find(entity);
        if (root != null && root.get(slot.id) != null) {
            return null;
        }
        return target(entity, slot.reach, partialTick);
    }

    private static @Nullable Matrix4d frame(Thing thing, String attachmentId, Matrix4f pixels, double x, double y, double z) {
        PointSpec attachment = ThingAttachments.get(thing.type(), attachmentId);
        if (attachment == null) {
            return null;
        }
        return new Matrix4d().translation(x, y, z).scale(1 / 16.0).mul(new Matrix4d(pixels.mul(ThingAttachments.frame(attachment))));
    }
}
