package xyz.volcanobay.empiric.api.event;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import xyz.volcanobay.empiric.core.module.CancellableEvent;

/**
 * Raised on the server when a player uses a block, before the block or the held item react. It goes to the block's
 * modules, then to its block entity's modules. Handle it with a {@code @Subscribe} method that takes this class.
 * {@link #consume} ends the use with a result, and vanilla's handling is skipped. The client has already predicted its
 * own side of the use by then, so consume only uses that the client wouldn't act on, or resync what it changed.
 */
public class UseBlockEvent extends CancellableEvent {

    private final ServerPlayer player;
    private final Level level;
    private final InteractionHand hand;
    private final BlockHitResult hit;
    private InteractionResult result;

    public UseBlockEvent(ServerPlayer player, Level level, InteractionHand hand, BlockHitResult hit) {
        this.player = player;
        this.level = level;
        this.hand = hand;
        this.hit = hit;
    }

    public ServerPlayer player() {
        return player;
    }

    public Level level() {
        return level;
    }

    public BlockPos pos() {
        return hit.getBlockPos();
    }

    public InteractionHand hand() {
        return hand;
    }

    public ItemStack stack() {
        return player.getItemInHand(hand);
    }

    public BlockHitResult hit() {
        return hit;
    }

    /**
     * Ends the use with this result and stops the event.
     */
    public void consume(InteractionResult result) {
        this.result = result;
        cancel();
    }

    /**
     * The result a handler gave, or null if none consumed the use.
     */
    public InteractionResult result() {
        return result;
    }
}
