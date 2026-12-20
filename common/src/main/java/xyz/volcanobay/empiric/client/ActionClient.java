package xyz.volcanobay.empiric.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import xyz.volcanobay.empiric.api.action.Actions;
import xyz.volcanobay.empiric.api.thing.ThingClientOptions;

public final class ActionClient {

    private static boolean useHeld;
    private static boolean attackHeld;

    private ActionClient() {
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (!minecraft.options.keyUse.isDown()) {
            useHeld = false;
        }
        if (!minecraft.options.keyAttack.isDown()) {
            attackHeld = false;
        }
    }

    public static boolean use() {
        if (useHeld) {
            return true;
        }
        if (!press(Actions.USE, Actions.USE_SNEAK)) {
            return false;
        }
        useHeld = true;
        return true;
    }

    public static boolean attack() {
        if (!press(Actions.ATTACK, Actions.ATTACK_SNEAK)) {
            return false;
        }
        attackHeld = true;
        return true;
    }

    public static boolean holdsAttack() {
        return attackHeld;
    }

    private static boolean press(String input, String sneakInput) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !ThingClientOptions.actions()) {
            return false;
        }
        if (!Actions.trigger(player, player.isShiftKeyDown() ? sneakInput : input)) {
            return false;
        }
        player.swing(InteractionHand.MAIN_HAND);
        return true;
    }
}
