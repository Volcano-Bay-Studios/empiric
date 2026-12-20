package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.api.part.Spot;
import xyz.volcanobay.empiric.networking.packet.ThingMoveC2SPacket;

/**
 * Moves asked for by a player's client. The client moves the thing in its own world at once and asks the server, which
 * checks the player can reach both places and moves it for real. Moves into or out of a block are not predicted, and
 * wait for the server. If the server refuses, it sends the player the true state of both places.
 */
public final class ThingMoves {

    private ThingMoves() {
    }

    /**
     * Moves the thing on the client and asks the server to do the same. Call it on the client.
     *
     * @return Whether the client moved it, which the server may still undo
     */
    public static boolean request(Thing thing, ThingPlace to) {
        if (!Things.canMove(thing, to, Things.RemoveReason.PLAYER)) {
            return false;
        }
        CompoundTag tag = new CompoundTag();
        tag.putUUID("thing", thing.id());
        tag.put("to", encode(to));
        if (!(to instanceof ThingPlace.AsBlock) && !(Things.where(thing) instanceof ThingPlace.AsBlock) && !Things.move(thing, to, Things.RemoveReason.PLAYER)) {
            return false;
        }
        PacketTarget.server().send(new ThingMoveC2SPacket(tag));
        return true;
    }

    /**
     * Runs a move a client asked for.
     */
    public static void handle(ServerPlayer player, CompoundTag tag) {
        Level level = player.level();
        Thing thing = tag.hasUUID("thing") ? Things.find(level, tag.getUUID("thing")) : null;
        ThingPlace to = decode(tag.getCompound("to"), player);
        ThingPlace from = thing == null ? null : Things.where(thing);
        if (thing == null || to == null || from == null) {
            resync(player, from, to);
            return;
        }
        if (!from.reachableBy(player) || !to.reachableBy(player) || !Things.move(thing, to, Things.RemoveReason.PLAYER)) {
            resync(player, from, to);
        }
    }

    /**
     * Sends the player the true state of the places, after a move the client predicted was refused.
     */
    public static void resync(ServerPlayer player, @Nullable ThingPlace... places) {
        for (ThingPlace place : places) {
            if (place == null) {
                continue;
            }
            place.resync(player);
        }
    }

    static CompoundTag encode(ThingPlace place) {
        CompoundTag tag = new CompoundTag();
        switch (place) {
            case ThingPlace.InSlot slot -> {
                tag.putString("kind", "slot");
                tag.putUUID("parent", slot.parent().id());
                tag.putString("slot", slot.slot());
                tag.put("pose", slot.pose().save());
            }
            case ThingPlace.OnBody body -> {
                tag.putString("kind", "body");
                tag.putInt("entity", body.entity().getId());
                tag.putString("point", body.point());
                tag.put("pose", body.pose().save());
            }
            case ThingPlace.InHand hand -> {
                tag.putString("kind", "hand");
                tag.putInt("hand", hand.hand().ordinal());
            }
            case ThingPlace.AsBlock block -> {
                tag.putString("kind", "block");
                tag.putLong("pos", block.pos().asLong());
            }
            case ThingPlace.InGrid grid -> {
                Spot spot = grid.spot();
                tag.putString("kind", "grid");
                tag.putLong("host", spot.host().asLong());
                tag.putIntArray("pixels", new int[]{spot.x(), spot.y(), spot.z(), spot.rotation(), spot.face().get3DDataValue()});
                tag.putFloat("turn", spot.turn());
            }
        }
        return tag;
    }

    /**
     * @return The place, or null if it names nothing the player's level has
     */
    static @Nullable ThingPlace decode(CompoundTag tag, ServerPlayer player) {
        Level level = player.level();
        switch (tag.getString("kind")) {
            case "slot" -> {
                Thing parent = tag.hasUUID("parent") ? Things.find(level, tag.getUUID("parent")) : null;
                return parent == null ? null : new ThingPlace.InSlot(parent, tag.getString("slot"), Pose.load(tag.getCompound("pose")));
            }
            case "body" -> {
                Entity entity = level.getEntity(tag.getInt("entity"));
                return entity == null ? null : new ThingPlace.OnBody(entity, tag.getString("point"), Pose.load(tag.getCompound("pose")));
            }
            case "hand" -> {
                InteractionHand[] hands = InteractionHand.values();
                int hand = tag.getInt("hand");
                return hand < 0 || hand >= hands.length ? null : new ThingPlace.InHand(player, hands[hand]);
            }
            case "block" -> {
                return new ThingPlace.AsBlock(level, BlockPos.of(tag.getLong("pos")));
            }
            case "grid" -> {
                int[] pixels = tag.getIntArray("pixels");
                if (pixels.length < 4) {
                    return null;
                }
                Spot spot = new Spot(BlockPos.of(tag.getLong("host")), pixels[0], pixels[1], pixels[2], Math.floorMod(pixels[3], 4), tag.getFloat("turn"), pixels.length > 4 ? Direction.from3DDataValue(pixels[4]) : Direction.UP);
                return new ThingPlace.InGrid(level, spot);
            }
            default -> {
                return null;
            }
        }
    }
}
