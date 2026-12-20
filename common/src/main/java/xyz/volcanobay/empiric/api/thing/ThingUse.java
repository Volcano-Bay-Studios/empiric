package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import xyz.volcanobay.empiric.api.event.EmpiricEvents;
import xyz.volcanobay.empiric.api.event.ThingEvents;
import xyz.volcanobay.empiric.api.part.PartItem;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.PlacementFailure;
import xyz.volcanobay.empiric.api.part.module.HoldMode;
import xyz.volcanobay.empiric.api.part.module.RackUnits;
import xyz.volcanobay.empiric.api.part.module.SlotKind;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.system.HeldThings;

/**
 * What a player's use does to the things in the slots of the part they aim at.
 */
public final class ThingUse {

    private ThingUse() {
    }

    /**
     * Uses what the player aims at among the things in slots. The use of a thing goes to its modules, and an empty
     * hand takes it out. The use of an empty slot goes to the modules of its owner, and a held part is put in. On a
     * client it only predicts whether the server will take the use, so the held item doesn't also place itself.
     *
     * @param stack What the player holds in the hand, empty for none
     * @return Whether the use was handled
     */
    public static boolean use(Player player, InteractionHand hand, ItemStack stack) {
        Level level = player.level();
        Vec3 from = player.getEyePosition();
        Vec3 to = from.add(player.getViewVector(1.0f).scale(player.blockInteractionRange()));
        ThingTarget target = ThingAim.pick(level, from, to);
        if (target == null) {
            return false;
        }
        if (level.isClientSide) {
            if (!predicts(target, stack)) {
                return false;
            }
            predictMove(target, player, hand, stack);
            return true;
        }
        if (target.thing() != null) {
            return useThing(target, player, hand, stack);
        }
        return useSlot(target, player, hand, stack);
    }

    private static boolean useThing(ThingTarget target, Player player, InteractionHand hand, ItemStack stack) {
        Thing child = target.thing();
        if (child.hasModules() && EmpiricEvents.raise(child, new ThingEvents.Used(child, player, hand, stack)).isCancelled()) {
            return true;
        }
        if (!stack.isEmpty()) {
            return false;
        }
        ThingPlace from = Things.where(child);
        ThingPlace inHand = new ThingPlace.InHand(player, hand);
        if (Things.move(child, inHand, Things.RemoveReason.PLAYER)) {
            return true;
        }
        resync(player, from, inHand);
        SlotSpec spec = specOf(target);
        if (spec != null && spec.hold != HoldMode.FRICTION) {
            player.displayClientMessage(Component.translatable("message.empiric.thing.held"), true);
            return true;
        }
        return false;
    }

    /**
     * Does on the client what the server will most likely do, so the thing moves at once. An empty hand takes a thing
     * out of a friction slot, and a held part of one goes into an empty slot. Uses that modules may take are left to the
     * server.
     */
    private static void predictMove(ThingTarget target, Player player, InteractionHand hand, ItemStack stack) {
        Thing owner = target.owner();
        if (owner != null && owner.hasModules()) {
            return;
        }
        SlotSpec spec = specOf(target);
        if (spec == null) {
            return;
        }
        Thing thing = target.thing();
        if (thing != null) {
            if (stack.isEmpty() && !thing.hasModules() && spec.hold == HoldMode.FRICTION) {
                Things.move(thing, new ThingPlace.InHand(player, hand), Things.RemoveReason.PLAYER);
            }
            return;
        }
        Thing held = HeldThings.get(player, hand);
        if (held != null && stack.getCount() == 1 && !player.isCreative() && target.slot() != null) {
            Things.move(held, placeFor(target, spec, held.type()), Things.RemoveReason.PLAYER);
        }
    }

    /**
     * Where a thing of the type would go if a player let go of it at the target, with the pose a use would give it.
     *
     * @return The place in the empty slot or body point aimed at, or null if the target is a thing or has no slot
     */
    public static @Nullable ThingPlace placeFor(ThingTarget target, PartType type) {
        if (target.thing() != null || target.slot() == null) {
            return null;
        }
        SlotSpec spec = specOf(target);
        return spec == null ? null : placeFor(target, spec, type);
    }

    private static ThingPlace placeFor(ThingTarget target, SlotSpec spec, PartType type) {
        Pose pose = poseFor(spec, type, target);
        if (target.owner() == null) {
            return new ThingPlace.OnBody(target.entity(), target.slot(), pose);
        }
        return new ThingPlace.InSlot(target.owner(), target.slot(), pose);
    }

    private static void resync(Player player, @Nullable ThingPlace... places) {
        if (player instanceof ServerPlayer server) {
            ThingMoves.resync(server, places);
        }
    }

    /**
     * @return The description of the slot or body point the target is or is in, or null if it has none
     */
    private static @Nullable SlotSpec specOf(ThingTarget target) {
        if (target.thing() != null && target.thing().parent() != null) {
            return target.thing().slotSpec();
        }
        if (target.slot() == null) {
            return null;
        }
        if (target.owner() == null) {
            return target.entity() == null ? null : BodyPoints.get(target.entity(), target.slot());
        }
        return ThingSlots.get(target.owner().type(), target.slot());
    }

    private static boolean useSlot(ThingTarget target, Player player, InteractionHand hand, ItemStack stack) {
        Thing owner = target.owner();
        String slot = target.slot();
        if (owner != null && owner.hasModules() && EmpiricEvents.raise(owner, new ThingEvents.SlotUsed(owner, slot, player, hand, stack)).isCancelled()) {
            return true;
        }
        if (stack.isEmpty() || !(stack.getItem() instanceof PartItem)) {
            return false;
        }
        SlotSpec spec = specOf(target);
        if (spec == null) {
            return false;
        }
        PartType type = ((PartItem) stack.getItem()).type();
        ThingPlace to = placeFor(target, spec, type);
        Thing held = HeldThings.get(player, hand);
        boolean put;
        if (held != null && stack.getCount() == 1 && !player.isCreative() && held.type() == type) {
            put = Things.move(held, to, Things.RemoveReason.PLAYER);
        } else {
            HeldThings.handOver(stack);
            Thing child = Things.unpack(stack.copyWithCount(1), Side.SERVER);
            put = owner == null ? EntityThings.of(target.entity()).put(slot, child, poseFor(spec, type, target)) : Things.insert(owner, child, slot, poseFor(spec, type, target));
            if (put && !player.isCreative()) {
                stack.shrink(1);
            }
        }
        if (!put) {
            resync(player, to, new ThingPlace.InHand(player, hand));
            String key = PlacementFailure.BLOCKED.key();
            if (key != null) {
                player.displayClientMessage(Component.translatable(key), true);
            }
            return true;
        }
        Level level = player.level();
        PartType sounding = owner == null ? type : owner.type();
        BlockPos at = owner == null ? target.entity().blockPosition() : owner.root().anchor();
        level.playSound(null, at, sounding.cell().defaultBlockState().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.6f, 1.0f);
        return true;
    }

    /**
     * @return Whether a use at the target will be taken by the server, so the client should not do anything else
     */
    public static boolean predicts(ThingTarget target, ItemStack stack) {
        if (target.thing() != null) {
            return stack.isEmpty() && specOf(target) != null;
        }
        if (!(stack.getItem() instanceof PartItem item)) {
            return false;
        }
        SlotSpec spec = specOf(target);
        if (spec == null) {
            return false;
        }
        return ThingAttachments.accepts(spec, item.type(), stack);
    }

    private static Pose poseFor(SlotSpec spec, PartType type, ThingTarget target) {
        if (spec.kind == SlotKind.SOCKET) {
            return Pose.IDENTITY;
        }
        Vector3f local = new Matrix4f(target.box().toBlock()).invert().transformPosition((float) target.hit().x, (float) target.hit().y, (float) target.hit().z, new Vector3f());
        float x = clamp(local.x - type.width() / 2f, spec.width - type.width());
        float z = clamp(local.z - type.depth() / 2f, spec.depth - type.depth());
        float y = 0;
        if (spec.unitHeight > 0) {
            RackUnits units = PartModules.RACK_UNITS.get(type);
            int tall = units == null ? 1 : Math.max(1, units.units);
            y = clamp((float) Math.floor(local.y / spec.unitHeight) * spec.unitHeight, spec.height - tall * spec.unitHeight);
        }
        return Pose.of(x, y, z, 0);
    }

    private static float clamp(float value, float max) {
        return Math.max(0, Math.min(value, Math.max(0, max)));
    }
}
