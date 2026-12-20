package xyz.volcanobay.empiric.client.sound;

import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.core.sound.SoundFormat;
import xyz.volcanobay.empiric.core.sound.SoundSamples;

import javax.sound.sampled.AudioFormat;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Decodes the Ogg recordings in {@code assets/<namespace>/empiric_samples/} and the game's {@code empiric/samples}
 * folder. Every recording up to {@value #MAX_SECONDS} seconds can play as an audio clip in stereo. Those up to
 * {@value #MAX_INSTRUMENT_SECONDS} seconds can also play in sample nodes and as instruments.
 */
final class ClientSoundSamples {

    private static final int MAX_SECONDS = 600;
    private static final int MAX_INSTRUMENT_SECONDS = 120;
    private static final String LOCAL = "local:";

    private ClientSoundSamples() {
    }

    private record Loaded(Map<String, float[]> mono, Map<String, float[][]> stereo) {

        void add(String id, float[][] recording) {
            stereo.put(id, recording);
            if (recording[0].length <= MAX_INSTRUMENT_SECONDS * SoundFormat.SAMPLE_RATE) {
                mono.put(id, SoundSamples.mixDown(recording));
            }
        }
    }

    /** Loads every recording and replaces the ones in {@link SoundSamples}. */
    static void reload(ResourceManager manager) {
        Loaded loaded = new Loaded(new HashMap<>(), new HashMap<>());
        FileToIdConverter converter = new FileToIdConverter("empiric_samples", ".ogg");
        for (Map.Entry<ResourceLocation, Resource> resource : converter.listMatchingResources(manager).entrySet()) {
            ResourceLocation id = converter.fileToId(resource.getKey());
            try (InputStream input = resource.getValue().open()) {
                read(loaded, id.toString(), input);
            } catch (IOException | RuntimeException e) {
                Empiric.LOGGER.error("Couldn't read sound sample {}: {}", id, e.getMessage());
            }
        }
        loadFolder(loaded);
        SoundSamples.replace(loaded.mono(), loaded.stereo());
    }

    private static void read(Loaded loaded, String id, InputStream input) throws IOException {
        float[][] recording = decode(input);
        if (recording != null) {
            loaded.add(id, recording);
        } else {
            Empiric.LOGGER.error("Sound sample {} is longer than {} seconds", id, MAX_SECONDS);
        }
    }

    private static void loadFolder(Loaded loaded) {
        Path folder;
        try {
            folder = ClientSoundSystem.samplesFolder();
        } catch (IOException | RuntimeException e) {
            Empiric.LOGGER.error("Couldn't open the samples folder: {}", e.getMessage());
            return;
        }
        List<Path> files;
        try (Stream<Path> walk = Files.walk(folder)) {
            files = walk.filter(path -> Files.isRegularFile(path) && path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".ogg")).toList();
        } catch (IOException e) {
            Empiric.LOGGER.error("Couldn't list the samples folder: {}", e.getMessage());
            return;
        }
        for (Path file : files) {
            String relative = folder.relativize(file).toString().replace('\\', '/');
            String id = LOCAL + relative.substring(0, relative.length() - ".ogg".length()).toLowerCase(Locale.ROOT).replace(' ', '_');
            try (InputStream input = Files.newInputStream(file)) {
                read(loaded, id, input);
            } catch (IOException | RuntimeException e) {
                Empiric.LOGGER.error("Couldn't read sound sample {}: {}", file, e.getMessage());
            }
        }
    }

    private static float[][] decode(InputStream input) throws IOException {
        try (JOrbisAudioStream stream = new JOrbisAudioStream(input)) {
            AudioFormat format = stream.getFormat();
            int limit = (int) (MAX_SECONDS * format.getSampleRate()) * format.getChannels();
            FloatArrayList decoded = new FloatArrayList();
            boolean more = true;
            while (more && decoded.size() <= limit) {
                more = stream.readChunk(decoded::add);
            }
            if (decoded.size() > limit) {
                return null;
            }
            return SoundSamples.convertStereo(decoded.toFloatArray(), format.getChannels(), format.getSampleRate());
        }
    }
}
