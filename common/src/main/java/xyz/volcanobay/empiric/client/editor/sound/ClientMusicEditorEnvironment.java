package xyz.volcanobay.empiric.client.editor.sound;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.sound.EmpiricSounds;
import xyz.volcanobay.empiric.client.sound.ClientMusic;
import xyz.volcanobay.empiric.client.sound.ClientSoundSystem;
import xyz.volcanobay.empiric.core.sound.fx.EffectPresets;
import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.sound.music.SongRenderer;
import xyz.volcanobay.empiric.data.JsonNodes;

import javax.sound.midi.MidiDevice;
import javax.sound.midi.MidiMessage;
import javax.sound.midi.MidiSystem;
import javax.sound.midi.MidiUnavailableException;
import javax.sound.midi.Receiver;
import javax.sound.midi.Sequencer;
import javax.sound.midi.ShortMessage;
import javax.sound.midi.Synthesizer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The music editor on a real client. In development songs save into the mod's source resources, otherwise into
 * {@code <gameDir>/empiric/music}. MIDI files live in {@code <gameDir>/empiric/midi}.
 */
final class ClientMusicEditorEnvironment implements MusicEditorEnvironment {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private long seed = 1;
    private MidiDevice midiDevice;

    private static Path game() {
        return Minecraft.getInstance().gameDirectory.toPath().toAbsolutePath().normalize();
    }

    private static Path midiFolder() throws IOException {
        Path folder = game().resolve("empiric/midi");
        Files.createDirectories(folder);
        return folder;
    }

    private static Path midiFile(String name) throws IOException {
        Path folder = midiFolder();
        Path file = folder.resolve(name).normalize();
        if (!file.startsWith(folder) || file.equals(folder)) {
            throw new IOException(name + " is outside the MIDI folder");
        }
        return file;
    }

    private static Path songPath(String id) {
        return ClientSoundEditorEnvironment.dataFile(id, "empiric_music", "music");
    }

    @Override
    public String save(String id, MusicSong song) throws IOException {
        Path path = songPath(id);
        Files.createDirectories(path.getParent());
        Files.writeString(path, GSON.toJson(JsonNodes.toJson(EmpiricSounds.MUSIC.write(song))) + "\n");
        return path.toString();
    }

    @Override
    public void play(MusicSong song, double startBeat, Map<String, Float> states) {
        seed++;
        ClientMusic.preview(song, startBeat, seed, states);
    }

    @Override
    public String exportWav(String name, MusicSong song, Map<String, Float> states) throws IOException {
        String safe = name.replaceAll("[^a-zA-Z0-9_.-]", "_");
        Path file = game().resolve("empiric/exports").resolve((safe.isEmpty() ? "song" : safe) + ".wav");
        SongRenderer.export(song, EmpiricSounds::instrument, 1, states, file);
        return file.toString();
    }

    private static Path presetsFile() {
        return game().resolve("empiric/effect_presets.json");
    }

    @Override
    public List<EffectPresets.Preset> loadPresets() {
        Path file = presetsFile();
        if (!Files.isRegularFile(file)) {
            return List.of();
        }
        try {
            MusicSong stored = EmpiricSounds.MUSIC.parse("empiric:effect_presets", JsonNodes.toNode(JsonParser.parseString(Files.readString(file)))).value();
            List<EffectPresets.Preset> presets = new ArrayList<>();
            for (MusicSong.Track track : stored.tracks()) {
                presets.add(new EffectPresets.Preset(track.name(), track.effects()));
            }
            return presets;
        } catch (IOException | RuntimeException e) {
            Empiric.LOGGER.warn("Couldn't read saved effect presets", e);
            return List.of();
        }
    }

    @Override
    public void savePresets(List<EffectPresets.Preset> presets) throws IOException {
        List<MusicSong.Track> tracks = new ArrayList<>();
        for (int i = 0; i < presets.size(); i++) {
            EffectPresets.Preset preset = presets.get(i);
            tracks.add(new MusicSong.Track("preset_" + i, preset.name(), "empiric:preset", 1, 1, false).withEffects(preset.effects()));
        }
        Path file = presetsFile();
        Files.createDirectories(file.getParent());
        Files.writeString(file, GSON.toJson(JsonNodes.toJson(EmpiricSounds.MUSIC.write(MusicSong.DEFAULT.withTracks(tracks)))) + "\n");
    }

    @Override
    public float trackLevel(String track) {
        return ClientMusic.trackLevel(track);
    }

    @Override
    public boolean trackSpectrum(String track, double[] frequencies, double[] decibels) {
        return ClientMusic.trackSpectrum(track, frequencies, decibels);
    }

    @Override
    public boolean update(MusicSong song) {
        return ClientMusic.updatePreview(song);
    }

    @Override
    public void stop() {
        if (ClientMusic.isPreviewing()) {
            ClientMusic.stop();
        }
    }

    @Override
    public boolean isPlaying() {
        return ClientMusic.isPreviewing();
    }

    @Override
    public double beat() {
        return ClientMusic.previewBeat();
    }

    @Override
    public void setState(String name, float value) {
        ClientMusic.previewState(name, value);
    }

    @Override
    public void previewNote(String sound, int pitch, float velocity) {
        ClientMusic.previewNote(sound, pitch, velocity);
    }

    @Override
    public List<String> midiFiles() throws IOException {
        List<String> names = new ArrayList<>();
        try (Stream<Path> files = Files.list(midiFolder())) {
            for (Path file : (Iterable<Path>) files::iterator) {
                String name = file.getFileName().toString();
                String lower = name.toLowerCase(Locale.ROOT);
                if (Files.isRegularFile(file) && (lower.endsWith(".mid") || lower.endsWith(".midi"))) {
                    names.add(name);
                }
            }
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    @Override
    public byte[] readMidi(String name) throws IOException {
        return Files.readAllBytes(midiFile(name));
    }

    @Override
    public String writeMidi(String name, byte[] data) throws IOException {
        Path file = midiFile(name);
        Files.write(file, data);
        return file.toString();
    }

    @Override
    public void openSongFolder(String id) {
        openFolder(songPath(id.isEmpty() ? "empiric:song" : id).getParent());
    }

    @Override
    public void openExportsFolder() {
        openFolder(game().resolve("empiric/exports"));
    }

    private static void openFolder(Path folder) {
        try {
            Files.createDirectories(folder);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        Util.getPlatform().openPath(folder);
    }

    @Override
    public void openSamplesFolder() {
        try {
            Util.getPlatform().openPath(ClientSoundSystem.samplesFolder());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public int reloadSamples() {
        return ClientSoundSystem.reloadSamples();
    }

    @Override
    public void openMidiFolder() {
        try {
            Util.getPlatform().openPath(midiFolder());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public List<String> midiInputs() {
        List<String> names = new ArrayList<>();
        for (MidiDevice.Info info : MidiSystem.getMidiDeviceInfo()) {
            try {
                MidiDevice device = MidiSystem.getMidiDevice(info);
                if (device.getMaxTransmitters() != 0 && !(device instanceof Sequencer) && !(device instanceof Synthesizer)) {
                    names.add(info.getName());
                }
            } catch (MidiUnavailableException e) {
                Empiric.LOGGER.debug("Skipped MIDI device {}", info.getName());
            }
        }
        return names;
    }

    @Override
    public boolean openMidiInput(String name, MidiNoteListener listener) {
        closeMidiInput();
        for (MidiDevice.Info info : MidiSystem.getMidiDeviceInfo()) {
            if (!info.getName().equals(name)) {
                continue;
            }
            try {
                MidiDevice device = MidiSystem.getMidiDevice(info);
                if (device.getMaxTransmitters() == 0 || device instanceof Sequencer || device instanceof Synthesizer) {
                    continue;
                }
                device.open();
                device.getTransmitter().setReceiver(new Receiver() {
                    @Override
                    public void send(MidiMessage message, long timeStamp) {
                        if (message instanceof ShortMessage note) {
                            boolean down = note.getCommand() == ShortMessage.NOTE_ON && note.getData2() > 0;
                            if (down || note.getCommand() == ShortMessage.NOTE_OFF || note.getCommand() == ShortMessage.NOTE_ON) {
                                listener.note(note.getData1(), note.getData2() / 127f, down);
                            }
                        }
                    }

                    @Override
                    public void close() {
                    }
                });
                midiDevice = device;
                return true;
            } catch (MidiUnavailableException e) {
                Empiric.LOGGER.warn("Couldn't open MIDI device {}", name, e);
            }
        }
        return false;
    }

    @Override
    public void closeMidiInput() {
        if (midiDevice != null) {
            midiDevice.close();
            midiDevice = null;
        }
    }

    private static Path layoutFile() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("empiric_editor_layout.txt");
    }

    @Override
    public String loadLayout() {
        Path file = layoutFile();
        try {
            return Files.isRegularFile(file) ? Files.readString(file).trim() : "";
        } catch (IOException e) {
            Empiric.LOGGER.warn("Couldn't read the editor layout", e);
            return "";
        }
    }

    @Override
    public void saveLayout(String layout) {
        Path file = layoutFile();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, layout);
        } catch (IOException e) {
            Empiric.LOGGER.warn("Couldn't save the editor layout", e);
        }
    }
}
