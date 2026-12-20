package xyz.volcanobay.empiric.api.sound;

import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.networking.packet.SoundInputS2CPacket;
import xyz.volcanobay.empiric.networking.packet.SoundStopS2CPacket;

/**
 * A sound started from the server. Each change is a packet, so use it for occasional changes. For values that change
 * every tick, drive the voice from the client instead.
 */
public final class ServerSound {

    /** The input name that changes a voice's volume. */
    public static final String GAIN = "$gain";
    /** The input name that changes a voice's muffling, from 0 to 1. */
    public static final String MUFFLE = "$muffle";

    private final int id;
    private final PacketTarget target;

    /** @param target the players who were sent the sound */
    public ServerSound(int id, PacketTarget target) {
        this.id = id;
        this.target = target;
    }

    public int id() {
        return id;
    }

    /** Changes a definition input, or {@link #GAIN} or {@link #MUFFLE}. */
    public void set(String input, float value) {
        target.send(new SoundInputS2CPacket(id, input, value));
    }

    /** Releases the sound. Its envelopes play out, or it fades quickly if it has none. */
    public void stop() {
        target.send(new SoundStopS2CPacket(id));
    }
}
