package xyz.volcanobay.empiric.client.sound;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.sound.EmpiricSounds;
import xyz.volcanobay.empiric.core.data.DataException;
import xyz.volcanobay.empiric.core.sound.SoundDefinition;
import xyz.volcanobay.empiric.core.sound.SoundFormat;
import xyz.volcanobay.empiric.core.sound.fx.MixGraph;
import xyz.volcanobay.empiric.core.sound.music.AudioCue;
import xyz.volcanobay.empiric.core.sound.music.MusicBackend;
import xyz.volcanobay.empiric.core.sound.music.Modulators;
import xyz.volcanobay.empiric.core.sound.music.MusicMix;
import xyz.volcanobay.empiric.core.sound.music.MusicClock;
import xyz.volcanobay.empiric.core.sound.music.MusicComposition;
import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.sound.music.MusicSequencer;
import xyz.volcanobay.empiric.core.sound.music.Pitch;
import xyz.volcanobay.empiric.core.sound.music.SongComposition;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Plays one piece of procedural music at a time on the music volume slider, in place of vanilla music. Pieces come from
 * {@link EmpiricSounds#MUSIC} files or from {@link #register}. Call everything here on the client thread.
 */
public final class ClientMusic {

    private static final long LOOKAHEAD = SoundFormat.SAMPLE_RATE / 4;
    private static final long LATE_LIMIT = SoundFormat.SAMPLE_RATE / 10;
    private static final Map<String, Piece> PIECES = new LinkedHashMap<>();
    private static final Map<String, Float> STATES = new HashMap<>();
    private static MusicSequencer<ClientSoundVoice> playing;
    private static String playingId;
    private static long playingSeed;
    private static SongComposition playingSong;
    private static MusicClock playingClock;
    private static boolean previewing;
    private static double previewStart;

    /**
     * A piece of music written in code.
     *
     * @param bpm its starting beats per minute
     * @param beatsPerBar how many beats each bar has
     * @param polyphony how many notes each instrument can hold, for those that shouldn't use the default
     */
    public record Piece(MusicComposition composition, double bpm, int beatsPerBar, Map<String, Integer> polyphony) {
    }

    private static final class Backend implements MusicBackend<ClientSoundVoice> {

        @Override
        public long position() {
            return ClientSoundSystem.musicClock();
        }

        @Override
        public ClientSoundVoice start(SoundDefinition definition, long seed, float frequency, float velocity, long sample, long length) {
            return ClientSoundSystem.playNote(definition, seed, frequency, velocity, sample, length);
        }

        @Override
        public ClientSoundVoice start(String channel, SoundDefinition definition, long seed, float frequency, float velocity, long sample, long length) {
            MixGraph.Channel routed = ClientSoundSystem.MIX.channel(channel);
            return ClientSoundSystem.playNote(routed, definition, seed, frequency, velocity, sample, length);
        }

        @Override
        public void channelMix(String channel, MusicMix mix) {
            MixGraph.Channel routed = ClientSoundSystem.MIX.channel(channel);
            if (routed != null) {
                routed.setMix(mix);
            }
        }

        @Override
        public void channelEffect(String channel, int effect, String param, float value) {
            MixGraph.Channel routed = ClientSoundSystem.MIX.channel(channel);
            if (routed != null) {
                routed.setEffect(effect, param, value);
            }
        }

        @Override
        public void release(ClientSoundVoice voice, long sample) {
            ClientSoundSystem.releaseNote(voice, sample);
        }

        @Override
        public boolean slur(ClientSoundVoice voice, float frequency, float velocity, long sample, long end) {
            return ClientSoundSystem.slurNote(voice, frequency, velocity, sample, end);
        }

        @Override
        public void mix(ClientSoundVoice voice, MusicMix mix) {
            voice.applyMix(mix);
        }

        @Override
        public void startAudio(AudioCue cue) {
            ClientSoundSystem.MIX.play(cue);
        }

        @Override
        public void stopAudio(Object owner, long sample) {
            ClientSoundSystem.MIX.stopAudio(owner, sample);
        }
    }

    static {
        EmpiricSounds.MUSIC.onReload(() -> Minecraft.getInstance().execute(ClientMusic::reloaded));
    }

    private ClientMusic() {
    }

    /** Measures a track with effects as it plays, returning false if it has none or is silent. */
    public static boolean trackSpectrum(String track, double[] frequencies, double[] decibels) {
        MixGraph.Channel channel = ClientSoundSystem.MIX.channel(track);
        return channel != null && channel.spectrum(frequencies, decibels);
    }

    /** A track's recent peak level, where 1 is full scale. */
    public static float trackLevel(String track) {
        return ClientSoundSystem.MIX.level(track);
    }

    /** Adds a piece written in code. It takes priority over a file with the same id. */
    public static void register(String id, Piece piece) {
        PIECES.put(id, piece);
    }

    /** The pieces registered in code. */
    public static Set<String> pieces() {
        return PIECES.keySet();
    }

    /**
     * Starts a piece, replacing any playing one.
     *
     * @param seed decides the piece's randomness
     * @return what went wrong, or null if it started
     */
    public static String play(String id, long seed) {
        Piece piece = PIECES.get(id);
        MusicSong score = null;
        if (piece == null) {
            score = EmpiricSounds.MUSIC.get(id);
            if (score == null) {
                return "No music named " + id;
            }
            try {
                piece = pieceOf(score);
            } catch (DataException e) {
                return "Music " + id + " has a problem. " + e.getMessage();
            }
        }
        stop();
        ClientSoundSystem.MIX.configure(score);
        MusicClock clock = new MusicClock(piece.bpm(), ClientSoundSystem.musicClock() + LOOKAHEAD);
        playing = new MusicSequencer<>(new Backend(), clock, piece.composition(), EmpiricSounds::instrument, seed, piece.beatsPerBar(), LOOKAHEAD, LATE_LIMIT);
        playingClock = clock;
        previewing = false;
        playingId = id;
        playingSeed = seed;
        playingSong = piece.composition() instanceof SongComposition composition ? composition : null;
        applyPolyphony(piece);
        for (Map.Entry<String, Float> state : STATES.entrySet()) {
            playing.setState(state.getKey(), state.getValue());
        }
        return null;
    }

    private static Piece pieceOf(MusicSong score) {
        SongComposition composition = new SongComposition(score);
        return new Piece(composition, composition.bpm(), composition.beatsPerBar(), composition.polyphony());
    }

    private static void applyPolyphony(Piece piece) {
        for (Map.Entry<String, Integer> limit : piece.polyphony().entrySet()) {
            playing.polyphony(limit.getKey(), limit.getValue());
        }
    }

    private static void reloaded() {
        if (playing == null || previewing || PIECES.containsKey(playingId)) {
            return;
        }
        MusicSong score = EmpiricSounds.MUSIC.get(playingId);
        if (score == null) {
            report("Music " + playingId + " no longer exists, so it stopped");
            stop();
            return;
        }
        try {
            int bar = playingSong == null ? 0 : playingSong.cursor();
            SongComposition composition = new SongComposition(score, bar);
            if (composition.beatsPerBar() != playing.beatsPerBar()) {
                play(playingId, playingSeed);
                return;
            }
            if (playingSong != null) {
                composition.continueFrom(playingSong);
            }
            ClientSoundSystem.MIX.configure(score);
            playingSong = composition;
            playing.setComposition(composition);
            applyPolyphony(new Piece(composition, composition.bpm(), composition.beatsPerBar(), composition.polyphony()));
        } catch (DataException e) {
            report("Music " + playingId + " has a problem, so it keeps its last version. " + e.getMessage());
        }
    }

    private static void report(String message) {
        Empiric.LOGGER.warn(message);
        if (Minecraft.getInstance().player != null) {
            Minecraft.getInstance().player.displayClientMessage(Component.literal(message), false);
        }
    }

    /** Shows why a piece couldn't start. */
    public static void playOrReport(String id, long seed) {
        String problem = play(id, seed);
        if (problem != null) {
            report(problem);
        }
    }

    /** Stops the music. Notes already sounding ring out. */
    public static void stop() {
        if (playing != null) {
            playing.stop();
            playing = null;
            playingId = null;
            playingSong = null;
            playingClock = null;
            previewing = false;
        }
    }

    /**
     * Plays a song from the editor, replacing any music.
     *
     * @param startBeat the beat of the song to start from
     * @throws DataException if the song has a mistake
     */
    public static void preview(MusicSong song, double startBeat, long seed, Map<String, Float> states) {
        int startBar = (int) Math.floor(startBeat / Math.max(1, song.beatsPerBar()));
        SongComposition composition = new SongComposition(song, startBar);
        composition.skipBefore(startBeat);
        stop();
        ClientSoundSystem.MIX.configure(song);
        double offset = startBeat - startBar * (double) song.beatsPerBar();
        long lead = (long) (offset * 60 / song.bpm() * SoundFormat.SAMPLE_RATE);
        MusicClock clock = new MusicClock(song.bpm(), ClientSoundSystem.musicClock() + LOOKAHEAD - lead);
        previewStart = startBeat;
        playing = new MusicSequencer<>(new Backend(), clock, composition, EmpiricSounds::instrument, seed, composition.beatsPerBar(), LOOKAHEAD, LATE_LIMIT);
        playingClock = clock;
        playingSong = composition;
        playingId = "";
        playingSeed = seed;
        previewing = true;
        for (Map.Entry<String, Integer> limit : composition.polyphony().entrySet()) {
            playing.polyphony(limit.getKey(), limit.getValue());
        }
        for (Map.Entry<String, Float> state : states.entrySet()) {
            playing.setState(state.getKey(), state.getValue());
        }
    }

    /**
     * Swaps the song being previewed for an edited version from its next bar.
     *
     * @return false if the bar length changed, so the preview needs restarting
     * @throws DataException if the song has a mistake
     */
    public static boolean updatePreview(MusicSong song) {
        if (!previewing || playing == null) {
            return true;
        }
        SongComposition composition = new SongComposition(song, playingSong.cursor());
        if (composition.beatsPerBar() != playing.beatsPerBar()) {
            return false;
        }
        composition.continueFrom(playingSong);
        ClientSoundSystem.MIX.configure(song);
        playingSong = composition;
        playing.setComposition(composition);
        for (Map.Entry<String, Integer> limit : composition.polyphony().entrySet()) {
            playing.polyphony(limit.getKey(), limit.getValue());
        }
        return true;
    }

    /** Sets a state on the preview only. */
    public static void previewState(String name, float value) {
        if (previewing && playing != null) {
            playing.setState(name, value);
        }
    }

    /** Whether the editor's preview is what's playing. */
    public static boolean isPreviewing() {
        return previewing && playing != null;
    }

    /** The beat of the song being heard in the preview, or -1. */
    public static double previewBeat() {
        if (!previewing || playing == null) {
            return -1;
        }
        double beat = playingClock.beatAt(ClientSoundSystem.musicClock() - ClientSoundSystem.latencySamples());
        if (beat < 0) {
            return -1;
        }
        int beats = playing.beatsPerBar();
        long bar = (long) Math.floor(beat / beats);
        int songBar = playingSong.songBar(bar);
        if (songBar < 0) {
            return -1;
        }
        double position = songBar * (double) beats + (beat - bar * (double) beats);
        return bar == 0 ? Math.max(position, previewStart) : position;
    }

    /** Sounds one note right away, for trying pitches in the editor. */
    public static void previewNote(String sound, int pitch, float velocity) {
        SoundDefinition definition = EmpiricSounds.instrument(sound);
        if (definition != null && definition.inputIndex("frequency") >= 0) {
            ClientSoundSystem.playNote(definition, System.nanoTime(), (float) Pitch.frequency(pitch), velocity, ClientSoundSystem.musicClock() + SoundFormat.BLOCK_SIZE * 2L, SoundFormat.SAMPLE_RATE / 4);
        }
    }

    public static boolean isPlaying() {
        return playing != null;
    }

    /** Sets a game state value for the music to react to from its next bar. It carries over to later pieces. */
    public static void setState(String name, float value) {
        STATES.put(name, value);
        if (playing != null) {
            playing.setState(name, value);
        }
    }

    static void frame() {
        if (playing != null) {
            if (playingSong != null) {
                for (String follower : playingSong.followers()) {
                    playing.setState(follower, ClientSoundSystem.MIX.meter(Modulators.argument(follower)).follow());
                }
            }
            playing.pump();
        }
    }
}
