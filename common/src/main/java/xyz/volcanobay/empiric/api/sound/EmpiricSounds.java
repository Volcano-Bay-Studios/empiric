package xyz.volcanobay.empiric.api.sound;

import xyz.volcanobay.empiric.core.entry.DataEntryType;
import xyz.volcanobay.empiric.core.registry.Register;
import xyz.volcanobay.empiric.core.sound.SoundBusSettings;
import xyz.volcanobay.empiric.core.sound.SoundDefinition;
import xyz.volcanobay.empiric.core.sound.SoundDefinitionType;
import xyz.volcanobay.empiric.core.sound.SoundNodeRegistry;
import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.sound.music.SampleInstruments;

import java.util.function.Function;

/**
 * The procedural sound registries.
 *
 * <p>Definitions load from {@code data/<namespace>/empiric_sounds/} and are synced to clients, and from {@code
 * assets/<namespace>/empiric_sounds/} on the client. When both have the same id, the data one wins.
 */
public final class EmpiricSounds {

    /** The node types definitions can use. Register custom nodes here before definitions load. */
    public static final SoundNodeRegistry NODES = SoundNodeRegistry.withBuiltins();

    @Register
    public static final SoundDefinitionType DEFINITIONS = new SoundDefinitionType("empiric:empiric_sounds", NODES);

    /**
     * Mixer bus settings, from {@code data/<namespace>/empiric_sound_buses/<category>.json}. Each vanilla sound category
     * has one bus, read from the {@code empiric} namespace, and a bus with no file has no effects.
     */
    @Register
    public static final DataEntryType<SoundBusSettings> BUSES = new DataEntryType<>("empiric:empiric_sound_buses", SoundBusSettings.class);

    /**
     * Music as editable files, from {@code data/<namespace>/empiric_music/<name>.json}. See {@link MusicSong} for the
     * format. Saving a file and running {@code /reload} updates a playing piece from its next bar.
     */
    @Register
    public static final DataEntryType<MusicSong> MUSIC = new DataEntryType<>("empiric:empiric_music", MusicSong.class, () -> MusicSong.DEFAULT);

    private static final Function<String, SoundDefinition> INSTRUMENTS = SampleInstruments.resolver(DEFINITIONS::definition, NODES);

    private EmpiricSounds() {
    }

    /**
     * Finds an instrument by sound id, including recordings named {@code sample:<recording id>}.
     *
     * @return the instrument, or null if there is none or its recording isn't loaded
     */
    public static SoundDefinition instrument(String sound) {
        return INSTRUMENTS.apply(sound);
    }
}
