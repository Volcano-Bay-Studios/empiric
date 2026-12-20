package xyz.volcanobay.empiric.client.editor.sound;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import xyz.volcanobay.empiric.api.sound.EmpiricSounds;
import xyz.volcanobay.empiric.client.sound.ClientSoundSystem;
import xyz.volcanobay.empiric.client.sound.ClientSoundVoice;
import xyz.volcanobay.empiric.core.sound.SoundDefinition;
import xyz.volcanobay.empiric.core.sound.SoundGraph;
import xyz.volcanobay.empiric.data.JsonNodes;
import xyz.volcanobay.empiric.platform.Platform;
import xyz.volcanobay.empiric.studio.SourceFolders;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The sound editor on a real client. In development it saves into the mod's source resources, otherwise into
 * {@code <gameDir>/empiric/sounds}.
 */
final class ClientSoundEditorEnvironment implements SoundEditorEnvironment {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static final int DATA_PACK_FORMAT = 48;
    private static final int RESOURCE_PACK_FORMAT = 34;

    private ClientSoundVoice voice;
    private long startSample;

    private static Path path(String id) {
        return dataFile(id, "empiric_sounds", "sounds");
    }

    static Path dataFile(String id, String dataFolder, String gameFolder) {
        ResourceLocation location = ResourceLocation.parse(id);
        Path game = Minecraft.getInstance().gameDirectory.toPath().toAbsolutePath().normalize();
        if (Platform.isDevelopment()) {
            Path resources = SourceFolders.findOrFirst(game, location.getNamespace());
            if (resources != null) {
                return resources.resolve("data/" + location.getNamespace() + "/" + dataFolder + "/" + location.getPath() + ".json");
            }
        }
        return game.resolve("empiric/" + gameFolder).resolve(location.getNamespace()).resolve(location.getPath() + ".json");
    }

    @Override
    public void openFolder(String id) {
        Path folder = path(id.isEmpty() ? "empiric:sound" : id).getParent();
        try {
            Files.createDirectories(folder);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        Util.getPlatform().openPath(folder);
    }

    @Override
    public String savePath(String id) {
        return path(id).toString();
    }

    @Override
    public String save(String id, SoundGraph graph) throws IOException {
        Path path = path(id);
        Files.createDirectories(path.getParent());
        Files.writeString(path, GSON.toJson(JsonNodes.toJson(EmpiricSounds.DEFINITIONS.write(graph))) + "\n");
        return path.toString();
    }

    @Override
    public String export(Map<String, SoundGraph> graphs, Set<String> samples, boolean resourcePack) throws IOException {
        Path game = Minecraft.getInstance().gameDirectory.toPath().toAbsolutePath().normalize();
        Path pack = game.resolve("empiric/exports").resolve(resourcePack ? "resourcepack" : "datapack");
        Files.createDirectories(pack);
        Path meta = pack.resolve("pack.mcmeta");
        if (!Files.exists(meta)) {
            int format = resourcePack ? RESOURCE_PACK_FORMAT : DATA_PACK_FORMAT;
            Files.writeString(meta, "{\n  \"pack\": {\n    \"pack_format\": " + format + ",\n    \"description\": \"Exported Empiric sounds\"\n  }\n}\n");
        }
        String root = resourcePack ? "assets" : "data";
        for (Map.Entry<String, SoundGraph> graph : graphs.entrySet()) {
            ResourceLocation location = ResourceLocation.parse(graph.getKey());
            Path file = inside(pack, root + "/" + location.getNamespace() + "/empiric_sounds/" + location.getPath() + ".json");
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(JsonNodes.toJson(EmpiricSounds.DEFINITIONS.write(graph.getValue()))) + "\n");
        }
        if (resourcePack) {
            for (String sample : samples) {
                copySample(pack, ResourceLocation.parse(sample));
            }
        }
        return pack.toString();
    }

    private static void copySample(Path pack, ResourceLocation sample) throws IOException {
        ResourceLocation file = ResourceLocation.fromNamespaceAndPath(sample.getNamespace(), "empiric_samples/" + sample.getPath() + ".ogg");
        Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(file);
        if (resource.isEmpty()) {
            return;
        }
        Path target = inside(pack, "assets/" + file.getNamespace() + "/" + file.getPath());
        Files.createDirectories(target.getParent());
        try (InputStream input = resource.get().open()) {
            Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static Path inside(Path pack, String relative) throws IOException {
        Path file = pack.resolve(relative).normalize();
        if (!file.startsWith(pack)) {
            throw new IOException(relative + " is outside the pack");
        }
        return file;
    }

    @Override
    public boolean play(SoundDefinition definition, long seed, Map<String, Float> inputs, long start, long hold) {
        stop();
        voice = ClientSoundSystem.audition(definition, seed, inputs, start, hold);
        if (voice == null) {
            return false;
        }
        startSample = start;
        for (Map.Entry<String, Float> input : inputs.entrySet()) {
            voice.set(input.getKey(), input.getValue());
        }
        return true;
    }

    @Override
    public void set(String input, float value) {
        if (voice != null) {
            voice.set(input, value);
        }
    }

    @Override
    public void stop() {
        if (voice != null) {
            voice.setPaused(false);
            voice.stop();
            voice = null;
        }
    }

    @Override
    public void setPaused(boolean paused) {
        if (voice != null) {
            voice.setPaused(paused);
        }
    }

    @Override
    public boolean isPaused() {
        return voice != null && voice.isPaused();
    }

    @Override
    public long position() {
        if (!isPlaying()) {
            return -1;
        }
        return Math.max(startSample, voice.position() - ClientSoundSystem.latencySamples());
    }

    @Override
    public boolean isPlaying() {
        return voice != null && !voice.isFinished();
    }
}
