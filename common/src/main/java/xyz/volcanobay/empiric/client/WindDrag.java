package xyz.volcanobay.empiric.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.networking.packet.WindS2CPacket;
import xyz.volcanobay.empiric.system.EntityDragSystem;

/**
 * Pushes the local player with the wind the server last sent. The player's velocity only exists on the client, so the
 * drag is worked out here. Wind older than {@link #STALE_TICKS} is dropped, which is how leaving the gas ends it.
 */
public final class WindDrag {

    private static final int STALE_TICKS = 3;

    private static final Vector3d WIND = new Vector3d();
    private static double density;
    private static int age = STALE_TICKS;

    private WindDrag() {
    }

    public static void apply(WindS2CPacket packet) {
        WIND.set(packet.x(), packet.y(), packet.z());
        density = packet.density();
        age = 0;
    }

    public static void clientTick() {
        if (age >= STALE_TICKS) {
            return;
        }
        age++;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.isSpectator() || player.getAbilities().flying) {
            return;
        }
        EntityDragSystem.push(player, density, WIND);
    }
}
