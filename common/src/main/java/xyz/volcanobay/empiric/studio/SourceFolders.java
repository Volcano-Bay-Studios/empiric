package xyz.volcanobay.empiric.studio;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Finds a mod's source resources in a development run by walking up from the game directory, so saves land in the
 * repository.
 */
public final class SourceFolders {

    private static final int SEARCH_DEPTH = 4;
    private static final List<String> RESOURCE_DIRS = List.of("common/src/main/resources", "src/main/resources");

    private SourceFolders() {
    }

    /**
     * The resources folder holding {@code data/<namespace>} or {@code assets/<namespace>}, or null.
     */
    public static Path find(Path game, String namespace) {
        Path dir = game;
        for (int depth = 0; dir != null && depth < SEARCH_DEPTH; depth++, dir = dir.getParent()) {
            for (String candidate : RESOURCE_DIRS) {
                Path resources = dir.resolve(candidate);
                if (Files.isDirectory(resources.resolve("data").resolve(namespace)) || Files.isDirectory(resources.resolve("assets").resolve(namespace))) {
                    return resources;
                }
            }
        }
        return null;
    }

    /**
     * Like {@link #find}, but falls back to the first resources folder found when none holds the namespace yet.
     */
    public static Path findOrFirst(Path game, String namespace) {
        Path found = find(game, namespace);
        if (found != null) {
            return found;
        }
        Path dir = game;
        for (int depth = 0; dir != null && depth < SEARCH_DEPTH; depth++, dir = dir.getParent()) {
            for (String candidate : RESOURCE_DIRS) {
                Path resources = dir.resolve(candidate);
                if (Files.isDirectory(resources)) {
                    return resources;
                }
            }
        }
        return null;
    }
}
