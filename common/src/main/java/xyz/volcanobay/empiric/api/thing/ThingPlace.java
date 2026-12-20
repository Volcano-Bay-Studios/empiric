package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.part.Parts;
import xyz.volcanobay.empiric.api.part.Spot;
import xyz.volcanobay.empiric.system.HeldThings;

/**
 * Somewhere a thing can be, as the target of {@link Things#move}.
 */
public sealed interface ThingPlace {

    @Nullable Level level();

    /**
     * @return The block the place is at, or null if it is in a thing that is not in the world
     */
    @Nullable BlockPos anchor();

    boolean mayLeave(Thing thing, Things.RemoveReason reason);

    boolean takes(Thing thing);

    boolean leave(Thing thing, Things.RemoveReason reason);

    boolean put(Thing thing, boolean back);

    void resync(ServerPlayer player);

    default boolean reachableBy(Player player) {
        BlockPos at = anchor();
        return at != null && ThingRoot.within(player, at);
    }

    /**
     * A slot of another thing.
     *
     * @param pose From the slot's frame, as {@link Things#insert} takes it
     */
    record InSlot(Thing parent, String slot, Pose pose) implements ThingPlace {

        @Override
        public Level level() {
            return parent.level();
        }

        @Override
        public @Nullable BlockPos anchor() {
            return parent.root() == null ? null : parent.root().anchor();
        }

        @Override
        public boolean mayLeave(Thing thing, Things.RemoveReason reason) {
            return Things.lets(thing.slotSpec(), reason);
        }

        @Override
        public boolean takes(Thing thing) {
            return Things.canHold(parent, thing, slot, pose);
        }

        @Override
        public boolean leave(Thing thing, Things.RemoveReason reason) {
            return Things.remove(thing, reason);
        }

        @Override
        public boolean put(Thing thing, boolean back) {
            if (back) {
                Things.link(parent, thing, slot, pose);
                return true;
            }
            return Things.insert(parent, thing, slot, pose);
        }

        @Override
        public void resync(ServerPlayer player) {
            ThingRoot root = parent.root();
            if (root != null) {
                root.changed();
            }
        }
    }

    /**
     * A body point of an entity.
     *
     * @param pose From the point's minimum corner for a bay or surface. Sockets ignore it
     */
    record OnBody(Entity entity, String point, Pose pose) implements ThingPlace {

        @Override
        public Level level() {
            return entity.level();
        }

        @Override
        public BlockPos anchor() {
            return entity.blockPosition();
        }

        @Override
        public boolean mayLeave(Thing thing, Things.RemoveReason reason) {
            return Things.lets(BodyPoints.get(entity, point), reason);
        }

        @Override
        public boolean takes(Thing thing) {
            return EntityThings.of(entity).canHold(point, thing, pose);
        }

        @Override
        public boolean leave(Thing thing, Things.RemoveReason reason) {
            return EntityThings.of(entity).take(point) == thing;
        }

        @Override
        public boolean put(Thing thing, boolean back) {
            return back ? EntityThings.of(entity).restore(point, thing, pose) : EntityThings.of(entity).put(point, thing, pose);
        }

        @Override
        public void resync(ServerPlayer player) {
            EntityThings.of(entity).changed();
        }
    }

    /**
     * A player's empty hand, where the thing is held as a stack of one.
     */
    record InHand(Player player, InteractionHand hand) implements ThingPlace {

        @Override
        public Level level() {
            return player.level();
        }

        @Override
        public BlockPos anchor() {
            return player.blockPosition();
        }

        @Override
        public boolean reachableBy(Player other) {
            return player == other;
        }

        @Override
        public boolean mayLeave(Thing thing, Things.RemoveReason reason) {
            return player.getItemInHand(hand).getCount() == 1;
        }

        @Override
        public boolean takes(Thing thing) {
            return player.getItemInHand(hand).isEmpty() && !thing.stack().isEmpty();
        }

        @Override
        public boolean leave(Thing thing, Things.RemoveReason reason) {
            return HeldThings.release(player, hand) == thing;
        }

        @Override
        public boolean put(Thing thing, boolean back) {
            return HeldThings.adopt(player, hand, thing);
        }

        @Override
        public void resync(ServerPlayer other) {
            other.inventoryMenu.sendAllDataToRemote();
        }
    }

    /**
     * A spot in the part grid of a level.
     */
    record InGrid(Level level, Spot spot) implements ThingPlace {

        @Override
        public BlockPos anchor() {
            return spot.normalized().host();
        }

        @Override
        public boolean mayLeave(Thing thing, Things.RemoveReason reason) {
            return true;
        }

        @Override
        public boolean takes(Thing thing) {
            Spot normal = spot.normalized();
            return Parts.canFit(level, normal, thing.type(), thing.count(), thing.id());
        }

        @Override
        public boolean leave(Thing thing, Things.RemoveReason reason) {
            return Parts.detach(level, spot.normalized().host(), thing.id()) == thing;
        }

        @Override
        public boolean put(Thing thing, boolean back) {
            return Parts.attach(level, spot, thing) != null;
        }

        @Override
        public void resync(ServerPlayer player) {
            BlockPos host = spot.normalized().host();
            player.connection.send(new ClientboundBlockUpdatePacket(level, host));
            BlockEntity entity = level.getBlockEntity(host);
            Packet<ClientGamePacketListener> update = entity == null ? null : entity.getUpdatePacket();
            if (update != null) {
                player.connection.send(update);
            }
        }
    }

    /**
     * A block of the thing's type in the world. Only the server puts it there or takes it out.
     */
    record AsBlock(Level level, BlockPos pos) implements ThingPlace {

        @Override
        public BlockPos anchor() {
            return pos;
        }

        @Override
        public boolean mayLeave(Thing thing, Things.RemoveReason reason) {
            return true;
        }

        @Override
        public boolean takes(Thing thing) {
            Block block = BlockThings.blockOf(thing.type());
            if (block == null || !level.getBlockState(pos).canBeReplaced()) {
                return false;
            }
            BlockState state = block.defaultBlockState();
            return state.canSurvive(level, pos) && level.isUnobstructed(state, pos, CollisionContext.empty());
        }

        @Override
        public boolean leave(Thing thing, Things.RemoveReason reason) {
            if (level.isClientSide) {
                return false;
            }
            BlockThingRoot root = BlockThings.root(level, pos);
            if (root == null || root.thing() != thing) {
                return false;
            }
            root.release();
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            return true;
        }

        @Override
        public boolean put(Thing thing, boolean back) {
            return !level.isClientSide && BlockThings.place(level, pos, thing);
        }

        @Override
        public void resync(ServerPlayer player) {
            player.connection.send(new ClientboundBlockUpdatePacket(level, pos));
            BlockThingRoot root = BlockThings.root(level, pos);
            if (root != null) {
                root.changed();
            }
        }
    }
}
