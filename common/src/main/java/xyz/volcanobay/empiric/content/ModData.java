package xyz.volcanobay.empiric.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.platform.Platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Reads the data files of mods that use empiric.
 */
public final class ModData {

    private ModData() {
    }

    /**
     * Whether a mod's data is read for content, which is when it uses empiric or is empiric itself and has a data folder.
     */
    public static boolean readable(Platform.ModSource mod) {
        return (mod.usesEmpiric() || mod.id().equals(Empiric.MODID)) && mod.data() != null;
    }

    /**
     * Every json file under {@code data/<namespace>/<directory>/}, by id, with files that don't parse skipped.
     */
    public static Map<String, JsonElement> readJson(Path data, String directory, String label) {
        Map<String, JsonElement> found = new TreeMap<>();
        if (!Files.isDirectory(data)) {
            return found;
        }
        try (Stream<Path> namespaces = Files.list(data)) {
            for (Path namespace : namespaces.filter(Files::isDirectory).toList()) {
                Path folder = namespace.resolve(directory);
                if (!Files.isDirectory(folder)) {
                    continue;
                }
                try (Stream<Path> files = Files.walk(folder)) {
                    for (Path file : files.filter(path -> path.toString().endsWith(".json")).toList()) {
                        String path = folder.relativize(file).toString().replace('\\', '/');
                        String id = namespace.getFileName().toString() + ":" + path.substring(0, path.length() - ".json".length());
                        try {
                            found.put(id, JsonParser.parseString(Files.readString(file)));
                        } catch (IOException | RuntimeException e) {
                            Empiric.LOGGER.warn("Couldn't read {} {}: {}", label, id, e.getMessage());
                        }
                    }
                }
            }
        } catch (IOException e) {
            Empiric.LOGGER.warn("Couldn't list {}s in {}: {}", label, data, e.getMessage());
        }
        return found;
    }
}
