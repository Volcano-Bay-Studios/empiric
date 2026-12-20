package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.sound.fx.EffectPresets;
import xyz.volcanobay.empiric.core.sound.music.MusicSong;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * What the music editor needs from outside itself, so it can run without a game client in tests.
 */
public interface MusicEditorEnvironment {

    /**
     * Writes a song to its file.
     *
     * @return the path written
     */
    String save(String id, MusicSong song) throws IOException;

    /** Plays a song from a beat, replacing anything playing. */
    void play(MusicSong song, double startBeat, Map<String, Float> states);

    /**
     * Swaps the playing song for an edited one from its next bar.
     *
     * @return false if playback has to restart to take the change
     */
    boolean update(MusicSong song);

    void stop();

    boolean isPlaying();

    /** The beat of the song being heard, or -1 if nothing is playing. */
    double beat();

    /** Changes a game state for the playing song only. */
    void setState(String name, float value);

    /** Sounds one note right away. */
    void previewNote(String sound, int pitch, float velocity);

    /** The MIDI files in the import folder. */
    List<String> midiFiles() throws IOException;

    byte[] readMidi(String name) throws IOException;

    /**
     * Writes a MIDI file to the folder.
     *
     * @return the path written
     */
    String writeMidi(String name, byte[] data) throws IOException;

    /** Opens the MIDI folder in the system's file browser. */
    void openMidiFolder();

    /** Hears notes from a connected MIDI keyboard. It may be called from another thread. */
    interface MidiNoteListener {

        /** @param on true when a key goes down and false when it comes up */
        void note(int pitch, float velocity, boolean on);
    }

    /** The names of connected MIDI keyboards. */
    default float trackLevel(String track) {
        return 0;
    }

    default boolean trackSpectrum(String track, double[] frequencies, double[] decibels) {
        return false;
    }

    /** The names of the connected MIDI inputs. */
    default List<String> midiInputs() {
        return List.of();
    }

    /** Starts listening to a MIDI keyboard in place of any other, returning whether it opened. */
    default boolean openMidiInput(String name, MidiNoteListener listener) {
        return false;
    }

    /** Stops listening to the MIDI keyboard. */
    default void closeMidiInput() {
    }

    /**
     * Renders a song to a WAV file in the exports folder.
     *
     * @return where it was written
     */
    default String exportWav(String name, MusicSong song, Map<String, Float> states) throws IOException {
        throw new IOException("Exporting isn't available here");
    }

    /** The effect chains the user has saved. */
    default List<EffectPresets.Preset> loadPresets() {
        return List.of();
    }

    /** Stores the user's effect chains. */
    default void savePresets(List<EffectPresets.Preset> presets) throws IOException {
    }

    /** Opens the folder a song is saved in. */
    default void openSongFolder(String id) {
    }

    /** Opens the folder that WAV exports are written to. */
    default void openExportsFolder() {
    }

    /** Opens the folder where Ogg files can be added as samples. */
    default void openSamplesFolder() {
    }

    /**
     * Loads the samples again, picking up files added to the samples folder.
     *
     * @return how many samples are loaded
     */
    default int reloadSamples() {
        return 0;
    }

    /** The saved workspace arrangement, or empty if there is none. */
    default String loadLayout() {
        return "";
    }

    /** Saves the workspace arrangement for next time. */
    default void saveLayout(String layout) {
    }
}
