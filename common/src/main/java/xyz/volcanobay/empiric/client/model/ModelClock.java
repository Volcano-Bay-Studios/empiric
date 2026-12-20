package xyz.volcanobay.empiric.client.model;

import net.minecraft.client.Minecraft;

public final class ModelClock {

    private ModelClock() {
    }

    public static float partialTick() {
        return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
    }

    public static double now(float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        return (minecraft.level == null ? 0 : minecraft.level.getGameTime()) + partialTick;
    }
}
