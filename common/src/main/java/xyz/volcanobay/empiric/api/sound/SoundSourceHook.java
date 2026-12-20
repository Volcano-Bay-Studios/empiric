package xyz.volcanobay.empiric.api.sound;

/**
 * Lets other mods process the OpenAL sources used by procedural sounds, such as to add reverb. Every method runs on the
 * audio thread and must return quickly. Positions are world coordinates.
 */
public interface SoundSourceHook {

    /** Called when a source starts playing a voice. */
    void started(int source, float x, float y, float z);

    /** Called each audio block while a positional source plays. */
    void moved(int source, float x, float y, float z);

    /** Called after a source stops and before it is reused. */
    void stopped(int source);
}
