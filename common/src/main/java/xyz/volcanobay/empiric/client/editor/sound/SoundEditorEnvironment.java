package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.sound.SoundDefinition;
import xyz.volcanobay.empiric.core.sound.SoundGraph;

import java.io.IOException;
import java.util.Map;
import java.util.Set;

/**
 * What the sound editor needs from outside itself, so it can run without a game client in tests.
 */
public interface SoundEditorEnvironment {

    /** Where a definition would be saved. */
    String savePath(String id);

    /**
     * Writes a definition to its file.
     *
     * @return the path written
     */
    String save(String id, SoundGraph graph) throws IOException;

    /**
     * Writes definitions into an export pack folder, along with any recordings a resource pack can carry.
     *
     * @param graphs definitions by id
     * @param samples ids of the recordings they play
     * @param resourcePack true for a resource pack, false for a datapack
     * @return the pack folder
     */
    String export(Map<String, SoundGraph> graphs, Set<String> samples, boolean resourcePack) throws IOException;

    /**
     * Starts auditioning a definition, replacing any audition already playing.
     *
     * @param start the sample to begin hearing it from
     * @param hold how many samples the note is held before it is released, or below 0 to hold until stopped
     * @return false if audio is unavailable
     */
    boolean play(SoundDefinition definition, long seed, Map<String, Float> inputs, long start, long hold);

    /** Changes an input of the playing audition. */
    void set(String input, float value);

    /** Releases the playing audition. */
    void stop();

    /** Holds the playing audition in place or lets it continue. */
    void setPaused(boolean paused);

    /** Whether the playing audition is held in place. */
    boolean isPaused();

    /** The sample of the audition being heard now, or -1 if nothing is playing. */
    long position();

    /** Whether an audition is still sounding. */
    boolean isPlaying();

    /** Opens the folder a sound is saved in. */
    default void openFolder(String id) {
    }
}
