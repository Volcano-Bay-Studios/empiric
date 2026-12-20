package xyz.volcanobay.empiric.studio;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.world.level.storage.LevelResource;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.entry.DataEntryType;
import xyz.volcanobay.empiric.platform.Platform;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Every file Studio can show, from world datapacks, mods and vanilla. Files are grouped by category: an empiric data
 * type's folder (such as {@code prototypes}), a vanilla folder (such as {@code recipe} or {@code worldgen/biome}), or an
 * asset folder (such as {@code assets:textures}). Listings are cached until {@link #invalidate()}.
 */
public final class StudioIndex {

    public static final String ASSETS = "assets:";
    private static final Set<String> ASSET_EXTENSIONS = Set.of(".json", ".png", ".ogg", ".mcmeta", ".txt", ".vsh", ".fsh", ".glsl");
    private static final List<String> VANILLA_DIRS = List.of("recipe", "loot_table", "advancement", "predicate", "item_modifier");
    private static final Map<String, List<StudioFile>> FILES = new HashMap<>();
    private static final Map<String, Set<String>> PATHS = new HashMap<>();
    private static final List<StudioPack> EXTRA = new ArrayList<>();
    private static List<String> knownDirs;

    private StudioIndex() {
    }

    /**
     * One file.
     *
     * @param path     from the pack's root, such as {@code data/empiric/prototypes/vent.json}
     * @param category what kind of file it is
     * @param id       {@code namespace:path} within the category, without {@code .json}
     */
    public record StudioFile(String path, String category, String id) {
    }

    public static synchronized void invalidate() {
        FILES.clear();
        PATHS.clear();
        knownDirs = null;
    }

    /**
     * Adds a pack before all others until {@link #removePack}, for game tests.
     */
    public static synchronized void addPack(StudioPack pack) {
        EXTRA.add(pack);
        FILES.remove(pack.id());
        PATHS.remove(pack.id());
    }

    public static synchronized void removePack(StudioPack pack) {
        EXTRA.remove(pack);
        FILES.remove(pack.id());
        PATHS.remove(pack.id());
    }

    /**
     * Every pack, the one that wins first: world datapacks, then mods, then vanilla.
     */
    public static List<StudioPack> packs(MinecraftServer server) {
        List<StudioPack> packs;
        synchronized (StudioIndex.class) {
            packs = new ArrayList<>(EXTRA);
        }
        Path datapacks = server.getWorldPath(LevelResource.DATAPACK_DIR).toAbsolutePath().normalize();
        List<PackResources> loaded = server.getResourceManager().listPacks().toList();
        PackResources vanilla = null;
        for (int i = loaded.size() - 1; i >= 0; i--) {
            PackResources pack = loaded.get(i);
            if (pack.packId().equals("vanilla")) {
                vanilla = pack;
            }
            if (pack.location().source() != PackSource.WORLD) {
                continue;
            }
            String name = pack.packId().startsWith("file/") ? pack.packId().substring("file/".length()) : pack.packId();
            Path folder = datapacks.resolve(name);
            String title = pack.location().title().getString();
            if (Files.isDirectory(folder)) {
                packs.add(new StudioPack("world/" + name, title, "world", folder.resolve("data"), folder.resolve("assets"), folder, pack));
            } else {
                packs.add(new StudioPack("world/" + name, title, "world", null, null, null, pack));
            }
        }
        Path game = server.getServerDirectory().toAbsolutePath().normalize();
        Set<Path> claimed = new HashSet<>();
        for (Platform.ModSource mod : Platform.mods()) {
            if (mod.id().equals("minecraft") || (mod.data() == null && mod.assets() == null)) {
                continue;
            }
            // Only a mod loaded from folders is being developed here. A jar's namespace can also appear in a source
            // folder, as when a mod overrides another's shaders, and that folder isn't the jar's
            Path source = Platform.isDevelopment() && mod.folders() ? SourceFolders.find(game, mod.id()) : null;
            if (source != null && !claimed.add(source.toAbsolutePath().normalize())) {
                source = null;
            }
            if (source != null) {
                packs.add(new StudioPack("mod/" + mod.id(), mod.id() + " (source)", "source", source.resolve("data"), source.resolve("assets"), source, null));
            } else if (mod.data() != null) {
                packs.add(new StudioPack("mod/" + mod.id(), mod.id(), "mod", mod.data(), mod.assets(), null, null));
            }
        }
        if (vanilla != null) {
            packs.add(new StudioPack("vanilla", "Minecraft", "vanilla", null, null, null, vanilla));
        }
        return packs;
    }

    public static StudioPack pack(MinecraftServer server, String id) {
        for (StudioPack pack : packs(server)) {
            if (pack.id().equals(id)) {
                return pack;
            }
        }
        return null;
    }

    public static synchronized List<StudioFile> files(StudioPack pack) {
        List<StudioFile> cached = FILES.get(pack.id());
        if (cached == null) {
            cached = scan(pack);
            FILES.put(pack.id(), cached);
        }
        return cached;
    }

    /**
     * The categories of a pack with how many files each holds, sorted.
     */
    public static Map<String, Integer> categories(StudioPack pack) {
        Map<String, Integer> counts = new HashMap<>();
        for (StudioFile file : files(pack)) {
            counts.merge(file.category(), 1, Integer::sum);
        }
        Map<String, Integer> sorted = new LinkedHashMap<>();
        counts.keySet().stream().sorted(Comparator.comparing((String category) -> category.startsWith(ASSETS)).thenComparing(category -> category))
                .forEach(category -> sorted.put(category, counts.get(category)));
        return sorted;
    }

    /**
     * The empiric data type a category holds, or null.
     */
    public static DataEntryType<?> type(String category) {
        for (DataEntryType<?> type : EmpiricCore.data().types()) {
            if (type.directory().equals(category)) {
                return type;
            }
        }
        return null;
    }

    /**
     * What a file at this path is, or null when Studio doesn't show such files.
     */
    public static StudioFile classify(String path) {
        String[] parts = path.split("/", 3);
        if (parts.length < 3) {
            return null;
        }
        String namespace = parts[1];
        String rest = parts[2];
        if (parts[0].equals("data")) {
            if (!rest.endsWith(".json")) {
                return null;
            }
            String category = category(rest);
            String id = rest.substring(category.length() + 1, rest.length() - ".json".length());
            return new StudioFile(path, category, namespace + ":" + id);
        }
        if (parts[0].equals("assets")) {
            int dot = rest.lastIndexOf('.');
            if (dot < 0 || !ASSET_EXTENSIONS.contains(rest.substring(dot).toLowerCase(Locale.ROOT))) {
                return null;
            }
            int slash = rest.indexOf('/');
            String folder = slash < 0 ? "" : rest.substring(0, slash);
            String id = slash < 0 ? rest : rest.substring(slash + 1);
            return new StudioFile(path, ASSETS + folder, namespace + ":" + id);
        }
        return null;
    }

    /**
     * The path of a file in a category, the reverse of {@link #classify}. Ids of data files have no {@code .json}.
     */
    public static String path(String category, String id) {
        ResourceLocation location = ResourceLocation.parse(id);
        if (category.startsWith(ASSETS)) {
            String folder = category.substring(ASSETS.length());
            return "assets/" + location.getNamespace() + "/" + (folder.isEmpty() ? "" : folder + "/") + location.getPath();
        }
        return "data/" + location.getNamespace() + "/" + category + "/" + location.getPath() + ".json";
    }

    private static String category(String rest) {
        for (String dir : knownDirs()) {
            if (rest.startsWith(dir + "/")) {
                return dir;
            }
        }
        int slash = rest.indexOf('/');
        if (rest.startsWith("tags/")) {
            int next = rest.indexOf('/', "tags/".length());
            return next < 0 ? "tags" : rest.substring(0, next);
        }
        return slash < 0 ? "" : rest.substring(0, slash);
    }

    /**
     * Folders that hold one kind of file, longest first so {@code worldgen/biome} wins over {@code worldgen}.
     */
    private static synchronized List<String> knownDirs() {
        if (knownDirs == null) {
            Set<String> dirs = new LinkedHashSet<>(VANILLA_DIRS);
            for (DataEntryType<?> type : EmpiricCore.data().types()) {
                dirs.add(type.directory());
            }
            List<RegistryDataLoader.RegistryData<?>> dynamic = new ArrayList<>(RegistryDataLoader.WORLDGEN_REGISTRIES);
            dynamic.addAll(RegistryDataLoader.DIMENSION_REGISTRIES);
            for (RegistryDataLoader.RegistryData<?> data : dynamic) {
                dirs.add(Registries.elementsDirPath(data.key()));
                dirs.add(Registries.tagsDirPath(data.key()));
            }
            for (ResourceKey<? extends Registry<?>> key : BuiltInRegistries.REGISTRY.registryKeySet()) {
                dirs.add(Registries.tagsDirPath(key));
            }
            List<String> sorted = new ArrayList<>(dirs);
            sorted.sort(Comparator.comparingInt(String::length).reversed());
            knownDirs = sorted;
        }
        return knownDirs;
    }

    private static List<StudioFile> scan(StudioPack pack) {
        List<StudioFile> files = new ArrayList<>();
        if (pack.dataRoot() != null) {
            walk(pack.dataRoot(), "data", files);
        } else if (pack.resources() != null) {
            list(pack.resources(), files);
        }
        if (pack.assetsRoot() != null) {
            walk(pack.assetsRoot(), "assets", files);
        }
        files.sort(Comparator.comparing(StudioFile::category).thenComparing(StudioFile::id));
        return files;
    }

    private static void walk(Path root, String prefix, List<StudioFile> files) {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(Files::isRegularFile).forEach(file -> {
                String relative = root.relativize(file).toString().replace('\\', '/');
                StudioFile classified = classify(prefix + "/" + relative);
                if (classified != null) {
                    files.add(classified);
                }
            });
        } catch (IOException | RuntimeException e) {
            Empiric.LOGGER.warn("Studio couldn't list {}: {}", root, e.toString());
        }
    }

    private static void list(PackResources pack, List<StudioFile> files) {
        Set<String> tops = new LinkedHashSet<>();
        for (String dir : knownDirs()) {
            int slash = dir.indexOf('/');
            tops.add(slash < 0 ? dir : dir.substring(0, slash));
        }
        for (String namespace : pack.getNamespaces(PackType.SERVER_DATA)) {
            for (String top : tops) {
                pack.listResources(PackType.SERVER_DATA, namespace, top, (location, supplier) -> {
                    StudioFile classified = classify("data/" + location.getNamespace() + "/" + location.getPath());
                    if (classified != null) {
                        files.add(classified);
                    }
                });
            }
        }
    }

    /**
     * The text of a file in a pack, or null if it can't be read.
     */
    public static String read(StudioPack pack, String path) {
        try {
            if (path.startsWith("data/") && pack.dataRoot() != null) {
                return Files.readString(pack.dataRoot().resolve(path.substring("data/".length())), StandardCharsets.UTF_8);
            }
            if (path.startsWith("assets/") && pack.assetsRoot() != null) {
                return Files.readString(pack.assetsRoot().resolve(path.substring("assets/".length())), StandardCharsets.UTF_8);
            }
            if (pack.resources() != null) {
                String[] parts = path.split("/", 3);
                PackType type = parts[0].equals("assets") ? PackType.CLIENT_RESOURCES : PackType.SERVER_DATA;
                IoSupplier<InputStream> supplier = pack.resources().getResource(type, ResourceLocation.fromNamespaceAndPath(parts[1], parts[2]));
                if (supplier == null) {
                    return null;
                }
                try (InputStream stream = supplier.get()) {
                    return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
        return null;
    }

    /**
     * Whether the file exists in the pack.
     */
    public static synchronized boolean contains(StudioPack pack, String path) {
        Set<String> paths = PATHS.get(pack.id());
        if (paths == null) {
            paths = new HashSet<>();
            for (StudioFile file : files(pack)) {
                paths.add(file.path());
            }
            PATHS.put(pack.id(), paths);
        }
        return paths.contains(path);
    }

    /**
     * The first pack in order that holds the path, which is the one the game uses, or null.
     */
    public static String winner(List<StudioPack> packs, String path) {
        for (StudioPack pack : packs) {
            if (contains(pack, path)) {
                return pack.id();
            }
        }
        return null;
    }
}
