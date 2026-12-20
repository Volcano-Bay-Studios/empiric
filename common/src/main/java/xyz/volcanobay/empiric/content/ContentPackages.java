package xyz.volcanobay.empiric.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.core.content.ContentCategory;
import xyz.volcanobay.empiric.core.content.ContentFile;
import xyz.volcanobay.empiric.core.content.ContentHash;
import xyz.volcanobay.empiric.core.content.ContentManifest;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.entry.DataInheritance;
import xyz.volcanobay.empiric.data.JsonNodes;
import xyz.volcanobay.empiric.platform.Platform;
import xyz.volcanobay.empiric.system.WorldModuleSystem;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * What the server offers joining players. These are the assets of every loaded mod that depends on empiric and of every world
 * datapack. A player gets the files of the mods they haven't installed (or have in another version) and of every
 * datapack, so data-only content and empiric mods work on a client that only has empiric. Data never downloads, since
 * the server syncs the entries it loads. Prototypes are only summarised for the join prompt.
 * <p>
 * A datapack can mark its assets as optional in its {@code pack.mcmeta}:
 * <pre>{@code {"pack": {...}, "empiric": {"optional": true}}}</pre>
 */
public final class ContentPackages {

    /**
     * The asset folders read from datapacks, which can't be listed whole.
     */
    private static final List<String> ASSET_FOLDERS = List.of("atlases", "blockstates", "font", "lang", "models", "particles", "post_effect", "shaders", "sounds", "texts", "textures");
    private static final List<String> ASSET_FILES = List.of("sounds.json");
    private static final Map<String, Scanned> MOD_CACHE = new ConcurrentHashMap<>();

    private static volatile Snapshot current = new Snapshot(ContentManifest.EMPTY, Map.of());
    private static volatile boolean stale = true;

    private ContentPackages() {
    }

    /**
     * @param manifest what joining players are offered
     * @param byHash   how to read each file, by hash
     */
    public record Snapshot(ContentManifest manifest, Map<String, IoSupplier<InputStream>> byHash) {
    }

    /**
     * Where content comes from, a mod or a datapack. Its id is {@code mod:<id>} or {@code datapack:<id>}.
     */
    public interface Source {

        String id();

        String name();

        String version();

        boolean optional();

        /**
         * Lists its files under {@code assets/} or {@code data/}, with paths such as
         * {@code assets/mod/textures/block/foo.png}.
         */
        void files(PackType type, FileVisitor visitor);
    }

    @FunctionalInterface
    public interface FileVisitor {
        void accept(String path, IoSupplier<InputStream> open);
    }

    private record Scanned(List<ContentFile> files, Map<String, IoSupplier<InputStream>> byHash, Map<String, List<String>> summary) {
    }

    /**
     * The current snapshot, scanned again first if data reloaded since.
     */
    public static Snapshot current() {
        if (stale) {
            MinecraftServer server = WorldModuleSystem.server();
            if (server != null) {
                rescan(server);
            }
        }
        return current;
    }

    /**
     * Whether data reloaded since the last scan.
     */
    public static boolean isStale() {
        return stale;
    }

    public static ContentManifest manifest() {
        return current().manifest();
    }

    /**
     * Marks the snapshot out of date. Data reloads call this, and the next look scans again.
     */
    public static void invalidate() {
        stale = true;
    }

    public static synchronized Snapshot rescan(MinecraftServer server) {
        List<Source> sources = new ArrayList<>();
        for (Platform.ModSource mod : Platform.mods()) {
            if (mod.usesEmpiric() && !mod.id().equals(Empiric.MODID)) {
                sources.add(new ModFolder(mod));
            }
        }
        List<PackResources> packs = server.getResourceManager().listPacks().filter(pack -> pack.location().source() == PackSource.WORLD).toList();
        for (PackResources pack : packs) {
            sources.add(new Datapack(pack));
        }
        current = scan(sources);
        stale = false;
        if (!current.manifest().isEmpty()) {
            Empiric.LOGGER.info("Offering {} files from {} content sources to joining players", current.manifest().files().size(), current.manifest().packs().size());
        }
        return current;
    }

    /**
     * Builds a snapshot from sources. Mods are read once, since they can't change while the game runs.
     */
    public static Snapshot scan(List<Source> sources) {
        List<ContentManifest.Pack> packs = new ArrayList<>();
        List<ContentFile> files = new ArrayList<>();
        Map<String, IoSupplier<InputStream>> byHash = new HashMap<>();
        Map<String, List<String>> summary = new LinkedHashMap<>();
        for (Source source : sources) {
            Scanned scanned = source instanceof ModFolder ? MOD_CACHE.computeIfAbsent(source.id() + "@" + source.version(), key -> read(source)) : read(source);
            if (scanned.files().isEmpty() && scanned.summary().isEmpty()) {
                continue;
            }
            packs.add(new ContentManifest.Pack(source.id(), source.name(), source.version(), source.optional()));
            files.addAll(scanned.files());
            byHash.putAll(scanned.byHash());
            scanned.summary().forEach((key, names) -> {
                List<String> list = summary.computeIfAbsent(key, name -> new ArrayList<>());
                for (String name : names) {
                    if (!list.contains(name)) {
                        list.add(name);
                    }
                }
            });
        }
        return new Snapshot(new ContentManifest(packs, files, summary), byHash);
    }

    /**
     * A folder laid out like a datapack, read as a world datapack. For tests and tools.
     */
    public static Source folder(String id, Path root) {
        return new Datapack(new PathPackResources(new PackLocationInfo(id, Component.literal(id), PackSource.WORLD, Optional.empty()), root));
    }

    private static Scanned read(Source source) {
        List<ContentFile> files = new ArrayList<>();
        Map<String, IoSupplier<InputStream>> byHash = new HashMap<>();
        Map<String, List<String>> summary = new LinkedHashMap<>();
        boolean keep = source instanceof Datapack;
        source.files(PackType.CLIENT_RESOURCES, (path, open) -> {
            try (InputStream in = open.get()) {
                byte[] bytes = in.readAllBytes();
                String hash = ContentHash.of(bytes);
                ContentCategory category = ContentCategory.of(path);
                files.add(new ContentFile(path, source.id(), hash, bytes.length, category, source.optional() && category.canBeOptional()));
                byHash.put(hash, keep ? () -> new ByteArrayInputStream(bytes) : open);
            } catch (IOException | RuntimeException e) {
                Empiric.LOGGER.error("Couldn't read {} in {}", path, source.id(), e);
            }
        });
        source.files(PackType.SERVER_DATA, (path, open) -> {
            if (!path.endsWith(".json")) {
                return;
            }
            try (Reader reader = new InputStreamReader(open.get(), StandardCharsets.UTF_8)) {
                JsonReader json = new JsonReader(reader);
                json.setLenient(true);
                summarize(path, JsonNodes.toNode(JsonParser.parseReader(json)), summary);
            } catch (IOException | RuntimeException e) {
                Empiric.LOGGER.error("Couldn't read {} in {}", path, source.id(), e);
            }
        });
        files.sort(Comparator.comparing(ContentFile::path));
        return new Scanned(files, byHash, summary);
    }

    private record ModFolder(Platform.ModSource mod) implements Source {

        @Override
        public String id() {
            return "mod:" + mod.id();
        }

        @Override
        public String name() {
            return mod.id();
        }

        @Override
        public String version() {
            return mod.version();
        }

        @Override
        public boolean optional() {
            return false;
        }

        @Override
        public void files(PackType type, FileVisitor visitor) {
            Path root = type == PackType.CLIENT_RESOURCES ? mod.assets() : mod.data();
            if (root == null) {
                return;
            }
            List<Path> paths;
            try (Stream<Path> walk = Files.walk(root)) {
                paths = walk.filter(Files::isRegularFile).sorted().toList();
            } catch (IOException e) {
                Empiric.LOGGER.error("Couldn't list the resources of {}", mod.id(), e);
                return;
            }
            for (Path path : paths) {
                String relative = root.relativize(path).toString().replace('\\', '/');
                if (type == PackType.SERVER_DATA && !isPrototype(relative)) {
                    continue;
                }
                visitor.accept(type.getDirectory() + "/" + relative, () -> Files.newInputStream(path));
            }
        }
    }

    private record Datapack(PackResources pack) implements Source {

        @Override
        public String id() {
            return "datapack:" + pack.packId();
        }

        @Override
        public String name() {
            return pack.packId();
        }

        @Override
        public String version() {
            return "1";
        }

        @Override
        public boolean optional() {
            IoSupplier<InputStream> meta = pack.getRootResource("pack.mcmeta");
            if (meta == null) {
                return false;
            }
            try (Reader reader = new InputStreamReader(meta.get(), StandardCharsets.UTF_8)) {
                JsonElement root = JsonParser.parseReader(reader);
                JsonObject empiric = root.isJsonObject() && root.getAsJsonObject().get("empiric") instanceof JsonObject object ? object : null;
                return empiric != null && empiric.has("optional") && empiric.get("optional").getAsBoolean();
            } catch (IOException | RuntimeException e) {
                return false;
            }
        }

        @Override
        public void files(PackType type, FileVisitor visitor) {
            for (String namespace : new TreeSet<>(pack.getNamespaces(type))) {
                String prefix = type.getDirectory() + "/" + namespace + "/";
                if (type == PackType.SERVER_DATA) {
                    pack.listResources(type, namespace, "prototypes", (location, open) -> visitor.accept(prefix + location.getPath(), open));
                    continue;
                }
                for (String folder : ASSET_FOLDERS) {
                    pack.listResources(type, namespace, folder, (location, open) -> visitor.accept(prefix + location.getPath(), open));
                }
                for (String file : ASSET_FILES) {
                    IoSupplier<InputStream> open = pack.getResource(type, ResourceLocation.fromNamespaceAndPath(namespace, file));
                    if (open != null) {
                        visitor.accept(prefix + file, open);
                    }
                }
            }
        }
    }

    private static boolean isPrototype(String relative) {
        String[] parts = relative.split("/", 3);
        return parts.length == 3 && parts[1].equals("prototypes");
    }

    /**
     * Adds what a prototype file brings to the join prompt's summary. That is its host block, item or entity, and its modules.
     */
    private static void summarize(String path, DataNode node, Map<String, List<String>> summary) {
        String[] parts = path.split("/", 3);
        if (parts.length < 3 || !parts[2].startsWith("prototypes/") || !node.isObject() || DataInheritance.isAbstract(node)) {
            return;
        }
        String id = parts[1] + ":" + parts[2].substring("prototypes/".length(), parts[2].length() - ".json".length());
        DataNode host = node.get("host");
        if (host != null && host.isObject()) {
            if (host.get("block") != null) {
                summary.computeIfAbsent("Blocks", key -> new ArrayList<>()).add(id);
            }
            if (host.get("item") != null || host.get("block") != null) {
                summary.computeIfAbsent("Items", key -> new ArrayList<>()).add(id);
            }
            if (host.get("entity") != null) {
                summary.computeIfAbsent("Entities", key -> new ArrayList<>()).add(id);
            }
        }
        DataNode modules = node.get("modules");
        if (modules != null && modules.isObject()) {
            List<String> list = summary.computeIfAbsent("Modules", key -> new ArrayList<>());
            for (String module : modules.entries().keySet()) {
                if (!list.contains(module)) {
                    list.add(module);
                }
            }
        }
    }
}
