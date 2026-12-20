package xyz.volcanobay.empiric.client.sound;

import xyz.volcanobay.empiric.api.sound.SoundPlay;
import xyz.volcanobay.empiric.api.sound.SoundSourceHook;

/** Plays procedural sounds on this client only. Call on the client thread. */
public final class ClientSounds {

    private ClientSounds() {
    }

    /** Starts a sound and returns its voice, or null if audio is off or the definition isn't loaded. */
    public static ClientSoundVoice play(SoundPlay play) {
        return ClientSoundSystem.playLocal(play);
    }

    /** Adds a hook that sees every OpenAL source the sound engine uses. */
    public static void addSourceHook(SoundSourceHook hook) {
        OpenAlSoundOutput.addHook(hook);
    }
}
