package xyz.volcanobay.empiric.api.event;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import xyz.volcanobay.empiric.core.module.CancellableEvent;

/**
 * Raised on the server when a player uses (right-clicks) an entity, on that entity's modules, before vanilla handles
 * it. {@link #consume} ends the use with a result and skips vanilla's handling.
 */
public class UseEntityEvent extends CancellableEvent {

    private final ServerPlayer player;
    private final Entity target;
    private final InteractionHand hand;
    private InteractionResult result;

    public UseEntityEvent(ServerPlayer player, Entity target, InteractionHand hand) {
        this.player = player;
        this.target = target;
        this.hand = hand;
    }

    public ServerPlayer player() {
        return player;
    }

    public Entity target() {
        return target;
    }

    public InteractionHand hand() {
        return hand;
    }

    public ItemStack stack() {
        return player.getItemInHand(hand);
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
