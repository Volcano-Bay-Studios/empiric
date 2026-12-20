package xyz.volcanobay.empiric.studio;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.level.storage.LevelResource;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.content.ContentPackages;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.entry.DataEntryType;
import xyz.volcanobay.empiric.core.entry.DataInheritance;
import xyz.volcanobay.empiric.data.DataEntryLoader;
import xyz.volcanobay.empiric.data.JsonNodes;
import xyz.volcanobay.empiric.networking.packet.StudioS2CPacket;
import xyz.volcanobay.empiric.networking.packet.StudioUploadC2SPacket;
import xyz.volcanobay.empiric.platform.Platform;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;

/**
 * The server half of Empiric Studio. A client sends requests as JSON (list packs and files, read, save, delete, check,
 * search) and gets a reply with the same {@code req} number. Saving an empiric data file reloads only its type and sends
 * it to every player. Saving a vanilla file waits for a full reload, which any editor can start. Only players with the
 * {@value #PERMISSION} permission can open Studio or send it anything.
 */
public final class StudioSystem {

    public static final String PERMISSION = "empiric.edit";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final int SEARCH_LIMIT = 100;
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final Set<String> PENDING = new LinkedHashSet<>();
    private static final Map<String, List<BiFunction<String, DataNode, List<String>>>> EXTRA_CHECKS = new ConcurrentHashMap<>();
    private static boolean reloading;

    static {
        check(Prototypes.TYPE, Prototypes::check);
    }

    private StudioSystem() {
    }

    /**
     * What the server remembers about one player's open Studio.
     */
    public static final class Session {

        String editing = "";
        Upload upload;
    }

    private static final class Upload {

        final String pack;
        final String path;
        final int total;
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int next;

        Upload(String pack, String path, int total) {
            this.pack = pack;
            this.path = path;
            this.total = total;
        }
    }

    /**
     * The largest file Studio takes from a client.
     */
    public static final int MAX_UPLOAD = 8 * 1024 * 1024;
    private static final Set<String> UPLOAD_EXTENSIONS = Set.of(".png", ".ogg", ".json", ".mcmeta", ".txt");

    /**
     * Takes one piece of an uploaded asset. When the last piece arrives the file is written into the pack, and clients
     * in the world are sent the new content manifest, so they fetch only the changed file.
     */
    public static void upload(ServerPlayer player, StudioUploadC2SPacket packet) {
        if (!canEdit(player)) {
            return;
        }
        Session session = SESSIONS.computeIfAbsent(player.getUUID(), id -> new Session());
        if (packet.index() == 0) {
            session.upload = new Upload(packet.pack(), packet.path(), packet.total());
        }
        Upload upload = session.upload;
        DataNode reply = DataNode.object();
        reply.put("event", DataNode.of("uploaded"));
        reply.put("path", DataNode.of(packet.path()));
        if (upload == null || !upload.pack.equals(packet.pack()) || !upload.path.equals(packet.path()) || upload.next != packet.index() || packet.total() != upload.total) {
            session.upload = null;
            reply.put("error", DataNode.of("The upload of " + packet.path() + " arrived out of order"));
            send(player, reply);
            return;
        }
        if (upload.bytes.size() + packet.data().length > MAX_UPLOAD) {
            session.upload = null;
            reply.put("error", DataNode.of(packet.path() + " is over " + MAX_UPLOAD / (1024 * 1024) + " MB"));
            send(player, reply);
            return;
        }
        upload.bytes.writeBytes(packet.data());
        upload.next++;
        if (upload.next < upload.total) {
            return;
        }
        session.upload = null;
        String error = writeUpload(player.server, upload.pack, upload.path, upload.bytes.toByteArray(), reply);
        if (error != null) {
            reply.put("error", DataNode.of(error));
        }
        send(player, reply);
        if (error == null) {
            DataNode event = DataNode.object();
            event.put("event", DataNode.of("changed"));
            event.put("pack", DataNode.of(upload.pack));
            event.put("path", DataNode.of(upload.path));
            event.put("pending", DataNode.of(PENDING.size()));
            broadcast(player.server, event, player);
        }
    }

    /**
     * Writes an uploaded asset, returning why it couldn't, or null. Public for game tests.
     */
    public static String writeUpload(MinecraftServer server, String packId, String path, byte[] bytes, DataNode reply) {
        StudioPack pack = find(StudioIndex.packs(server), packId);
        Path file = target(pack, path);
        int dot = path.lastIndexOf('.');
        String extension = dot < 0 ? "" : path.substring(dot).toLowerCase(Locale.ROOT);
        if (!path.startsWith("assets/") || file == null) {
            return "Can't upload to " + path + (pack == null ? "" : " in " + pack.title());
        }
        if (!UPLOAD_EXTENSIONS.contains(extension)) {
            return "Studio takes .png, .ogg, .json, .mcmeta and .txt files";
        }
        if (bytes.length > MAX_UPLOAD) {
            return path + " is over " + MAX_UPLOAD / (1024 * 1024) + " MB";
        }
        if (extension.equals(".png") && !startsWith(bytes, new byte[]{(byte) 0x89, 'P', 'N', 'G'})) {
            return path + " isn't a PNG image";
        }
        if (extension.equals(".ogg") && !startsWith(bytes, new byte[]{'O', 'g', 'g', 'S'})) {
            return path + " isn't an Ogg file";
        }
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, bytes);
        } catch (IOException e) {
            return "Couldn't write " + path + ": " + e.getMessage();
        }
        StudioIndex.invalidate();
        ContentPackages.invalidate();
        reply.put("pack", DataNode.of(pack.id()));
        reply.put("changed", DataNode.of(true));
        return null;
    }

    private static boolean startsWith(byte[] bytes, byte[] prefix) {
        if (bytes.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Adds a check that Studio runs on unsaved files of a data type after the usual one, whether that is reading them
     * with the type's spec or a check set with {@link #checker}. It gets the entry id and the file with its parents
     * merged in, and returns problem lines in the same form as the usual check.
     */
    public static void check(DataEntryType<?> type, BiFunction<String, DataNode, List<String>> check) {
        EXTRA_CHECKS.computeIfAbsent(type.id(), key -> new CopyOnWriteArrayList<>()).add(check);
    }

    public static boolean canEdit(ServerPlayer player) {
        return Platform.hasPermission(player, PERMISSION);
    }

    /**
     * Opens Studio for the player. The event may name a file to show ({@code pack} and {@code path}) or a new one to
     * start ({@code create} with {@code category}, {@code id} and {@code content}).
     */
    public static boolean open(ServerPlayer player, DataNode event) {
        if (!canEdit(player)) {
            return false;
        }
        SESSIONS.computeIfAbsent(player.getUUID(), id -> new Session());
        event.put("event", DataNode.of("open"));
        send(player, event);
        return true;
    }

    public static void handle(ServerPlayer player, String json) {
        if (!canEdit(player)) {
            return;
        }
        DataNode action;
        try {
            action = JsonNodes.toNode(JsonParser.parseString(json));
        } catch (RuntimeException e) {
            return;
        }
        if (action.getString("action", "").equals("close")) {
            SESSIONS.remove(player.getUUID());
            return;
        }
        Session session = SESSIONS.computeIfAbsent(player.getUUID(), id -> new Session());
        DataNode reply;
        try {
            reply = action.getString("action", "").equals("try") ? tryOn(player, action) : request(player.server, session, action);
        } catch (RuntimeException e) {
            Empiric.LOGGER.error("Studio request {} failed", action.getString("action", ""), e);
            reply = DataNode.object();
            reply.put("error", DataNode.of(e.getMessage() == null ? e.toString() : e.getMessage()));
        }
        reply.put("req", DataNode.of(action.getNumber("req", 0)));
        send(player, reply);
        if (reply.getBoolean("changed", false)) {
            DataNode event = DataNode.object();
            event.put("event", DataNode.of("changed"));
            event.put("pack", action.get("pack") == null ? DataNode.of("") : action.get("pack"));
            event.put("path", action.get("path") == null ? DataNode.of("") : action.get("path"));
            event.put("pending", DataNode.of(PENDING.size()));
            broadcast(player.server, event, player);
        }
    }

    /**
     * Runs one request without checking permissions and returns the reply. Game tests call it with a new session.
     */
    public static DataNode request(MinecraftServer server, Session session, DataNode action) {
        DataNode reply = DataNode.object();
        switch (action.getString("action", "")) {
            case "packs" -> packs(server, session, reply);
            case "files" -> files(server, action, reply);
            case "read" -> read(server, action, reply);
            case "schema" -> schema(action, reply);
            case "ids" -> ids(server, action, reply);
            case "inherited" -> inherited(action, reply);
            case "check" -> reply.put("problems", lines(check(server, action.getString("category", ""), action.getString("id", ""), action.get("content"))));
            case "save" -> save(server, action, reply);
            case "delete" -> delete(server, action, reply);
            case "search" -> search(server, action, reply);
            case "editing" -> {
                StudioPack pack = StudioIndex.pack(server, action.getString("pack", ""));
                if (pack != null && pack.writable()) {
                    session.editing = pack.id();
                }
                reply.put("editing", DataNode.of(session.editing));
            }
            case "reload" -> reload(server, reply);
            case "newPack" -> newPack(server, session, action, reply);
            case "override" -> override(server, session, action, reply);
            default -> reply.put("error", DataNode.of("Unknown request " + action.getString("action", "")));
        }
        return reply;
    }

    private static void packs(MinecraftServer server, Session session, DataNode reply) {
        List<StudioPack> packs = StudioIndex.packs(server);
        DataNode list = DataNode.array();
        String firstWritable = "";
        boolean editingFound = false;
        for (StudioPack pack : packs) {
            DataNode node = DataNode.object();
            node.put("id", DataNode.of(pack.id()));
            node.put("title", DataNode.of(pack.title()));
            node.put("kind", DataNode.of(pack.kind()));
            node.put("writable", DataNode.of(pack.writable()));
            DataNode categories = DataNode.array();
            StudioIndex.categories(pack).forEach((category, count) -> {
                DataNode entry = DataNode.object();
                entry.put("id", DataNode.of(category));
                entry.put("count", DataNode.of(count));
                DataEntryType<?> type = StudioIndex.type(category);
                entry.put("type", DataNode.of(type == null ? "" : type.id()));
                categories.add(entry);
            });
            node.put("categories", categories);
            list.add(node);
            if (pack.writable() && firstWritable.isEmpty() && (pack.kind().equals("world") || !Platform.isDevelopment() || pack.id().equals("mod/" + Empiric.MODID))) {
                firstWritable = pack.id();
            }
            editingFound |= pack.writable() && pack.id().equals(session.editing);
        }
        if (!editingFound) {
            session.editing = firstWritable;
        }
        reply.put("packs", list);
        reply.put("editing", DataNode.of(session.editing));
        reply.put("pending", DataNode.of(PENDING.size()));
        DataNode types = DataNode.array();
        for (DataEntryType<?> type : EmpiricCore.data().types()) {
            DataNode entry = DataNode.object();
            entry.put("id", DataNode.of(type.id()));
            entry.put("category", DataNode.of(type.directory()));
            types.add(entry);
        }
        reply.put("types", types);
    }

    private static void files(MinecraftServer server, DataNode action, DataNode reply) {
        List<StudioPack> packs = StudioIndex.packs(server);
        StudioPack pack = find(packs, action.getString("pack", ""));
        String category = action.getString("category", "");
        DataNode list = DataNode.array();
        if (pack != null) {
            DataEntryType<?> type = StudioIndex.type(category);
            for (StudioIndex.StudioFile file : StudioIndex.files(pack)) {
                if (!file.category().equals(category)) {
                    continue;
                }
                list.add(fileNode(packs, pack, file, type));
            }
        }
        reply.put("files", list);
    }

    private static DataNode fileNode(List<StudioPack> packs, StudioPack pack, StudioIndex.StudioFile file, DataEntryType<?> type) {
        DataNode node = DataNode.object();
        node.put("id", DataNode.of(file.id()));
        node.put("path", DataNode.of(file.path()));
        node.put("category", DataNode.of(file.category()));
        String winner = StudioIndex.winner(packs, file.path());
        node.put("winner", DataNode.of(winner == null ? "" : winner));
        boolean problems = type != null && pack.id().equals(winner) && type.problems().containsKey(file.id());
        node.put("problems", DataNode.of(problems));
        return node;
    }

    private static StudioPack find(List<StudioPack> packs, String id) {
        for (StudioPack pack : packs) {
            if (pack.id().equals(id)) {
                return pack;
            }
        }
        return null;
    }

    private static void read(MinecraftServer server, DataNode action, DataNode reply) {
        List<StudioPack> packs = StudioIndex.packs(server);
        StudioPack pack = find(packs, action.getString("pack", ""));
        String path = action.getString("path", "");
        StudioIndex.StudioFile file = StudioIndex.classify(path);
        if (pack == null || file == null) {
            reply.put("error", DataNode.of("No file " + path));
            return;
        }
        reply.put("pack", DataNode.of(pack.id()));
        reply.put("path", DataNode.of(path));
        reply.put("category", DataNode.of(file.category()));
        reply.put("id", DataNode.of(file.id()));
        reply.put("writable", DataNode.of(pack.writable()));
        String winner = StudioIndex.winner(packs, path);
        reply.put("winner", DataNode.of(winner == null ? "" : winner));
        if (!path.endsWith(".json")) {
            reply.put("binary", DataNode.of(true));
            return;
        }
        String text = StudioIndex.read(pack, path);
        if (text == null) {
            reply.put("error", DataNode.of("Couldn't read " + path));
            return;
        }
        DataNode content = parse(text);
        if (content == null) {
            reply.put("text", DataNode.of(text));
            reply.put("problems", lines(List.of("The file isn't valid JSON")));
            return;
        }
        reply.put("content", content);
        DataEntryType<?> type = file.category().startsWith(StudioIndex.ASSETS) ? null : StudioIndex.type(file.category());
        if (type != null) {
            reply.put("type", DataNode.of(type.id()));
            reply.put("inheritable", DataNode.of(type.isInheritable()));
            if (type.isInheritable()) {
                reply.put("inherited", inherited(type, file.id(), content));
            }
        }
        reply.put("checked", DataNode.of(type != null || StudioValidators.has(file.category())));
        List<String> problems = new ArrayList<>(check(server, file.category(), file.id(), content));
        if (type != null && pack.id().equals(winner)) {
            for (String line : type.problems().getOrDefault(file.id(), List.of())) {
                if (!problems.contains(line)) {
                    problems.add(line);
                }
            }
        }
        reply.put("problems", lines(problems));
    }

    private static DataNode parse(String text) {
        try {
            JsonReader reader = new JsonReader(new StringReader(text));
            reader.setLenient(true);
            return JsonNodes.toNode(JsonParser.parseReader(reader));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * The parents of an entry merged in order, as the entry inherits them.
     */
    public static DataNode inherited(DataEntryType<?> type, String id, DataNode content) {
        DataNode merged = DataNode.object();
        if (content == null || !content.isObject()) {
            return merged;
        }
        for (String parent : DataInheritance.parents(id, content)) {
            DataNode resolved = type.resolved().get(parent);
            if (resolved == null) {
                resolved = type.sources().get(parent);
            }
            if (resolved != null && resolved.isObject()) {
                DataInheritance.merge(merged, resolved.copy());
            }
        }
        merged.remove(DataInheritance.PARENT);
        merged.remove(DataInheritance.ABSTRACT);
        return merged;
    }

    private static void inherited(DataNode action, DataNode reply) {
        DataEntryType<?> type = EmpiricCore.data().type(action.getString("type", ""));
        if (type == null) {
            reply.put("error", DataNode.of("No data type " + action.getString("type", "")));
            return;
        }
        reply.put("inherited", inherited(type, action.getString("id", ""), action.get("content")));
    }

    private static void schema(DataNode action, DataNode reply) {
        DataEntryType<?> type = EmpiricCore.data().type(action.getString("type", ""));
        if (type == null) {
            reply.put("error", DataNode.of("No data type " + action.getString("type", "")));
            return;
        }
        reply.put("schema", type.schema().toNode());
        reply.put("type", DataNode.of(type.id()));
    }

    private static void ids(MinecraftServer server, DataNode action, DataNode reply) {
        String registry = action.getString("registry", "");
        Set<String> ids = new TreeSet<>();
        Set<String> tags = new TreeSet<>();
        DataEntryType<?> type = EmpiricCore.data().type(registry);
        if (type != null) {
            ids.addAll(type.sources().keySet());
        } else {
            ResourceLocation location = ResourceLocation.tryParse(registry);
            if (location != null) {
                Optional<? extends Registry<?>> found = server.registryAccess().registry(ResourceKey.createRegistryKey(location));
                found.ifPresent(entries -> {
                    entries.keySet().forEach(key -> ids.add(key.toString()));
                    entries.getTagNames().forEach(tag -> tags.add("#" + tag.location()));
                });
            }
        }
        reply.put("registry", DataNode.of(registry));
        reply.put("ids", strings(ids));
        reply.put("tags", strings(tags));
    }

    /**
     * What's wrong with a file before it's saved. Empiric data is read with its type's spec, vanilla data with its codec.
     */
    public static List<String> check(MinecraftServer server, String category, String id, DataNode content) {
        if (content == null) {
            return List.of();
        }
        DataEntryType<?> type = category.startsWith(StudioIndex.ASSETS) ? null : StudioIndex.type(category);
        if (type != null) {
            DataNode full = content;
            if (type.isInheritable() && content.isObject()) {
                full = inherited(type, id, content);
                DataNode own = content.copy();
                own.remove(DataInheritance.PARENT);
                own.remove(DataInheritance.ABSTRACT);
                DataInheritance.merge(full, own);
            }
            List<String> problems = new ArrayList<>();
            try {
                type.parse(id, full, problems);
            } catch (RuntimeException e) {
                problems.add(e.getMessage() == null ? e.toString() : e.getMessage());
            }
            for (BiFunction<String, DataNode, List<String>> extra : EXTRA_CHECKS.getOrDefault(type.id(), List.of())) {
                problems.addAll(extra.apply(id, full));
            }
            return problems;
        }
        if (StudioValidators.has(category)) {
            return StudioValidators.check(server.registryAccess(), category, content);
        }
        return List.of();
    }

    private static Path target(StudioPack pack, String path) {
        if (pack == null || !pack.writable() || path.contains("..") || path.contains("\\") || StudioIndex.classify(path) == null) {
            return null;
        }
        Path file = pack.writeRoot().resolve(path).normalize();
        return file.startsWith(pack.writeRoot()) ? file : null;
    }

    private static void save(MinecraftServer server, DataNode action, DataNode reply) {
        List<StudioPack> packs = StudioIndex.packs(server);
        StudioPack pack = find(packs, action.getString("pack", ""));
        String path = action.getString("path", "");
        Path file = target(pack, path);
        DataNode content = action.get("content");
        if (file == null) {
            reply.put("error", DataNode.of(pack == null ? "No pack " + action.getString("pack", "") : "Can't write " + path + " in " + pack.title()));
            return;
        }
        if (content == null || !path.endsWith(".json")) {
            reply.put("error", DataNode.of("Only JSON can be saved this way"));
            return;
        }
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(JsonNodes.toJson(content)) + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            reply.put("error", DataNode.of("Couldn't write " + path + ": " + e.getMessage()));
            return;
        }
        applied(server, StudioIndex.packs(server), pack, path, content, reply);
    }

    private static void delete(MinecraftServer server, DataNode action, DataNode reply) {
        List<StudioPack> packs = StudioIndex.packs(server);
        StudioPack pack = find(packs, action.getString("pack", ""));
        String path = action.getString("path", "");
        Path file = target(pack, path);
        if (file == null) {
            reply.put("error", DataNode.of("Can't delete " + path + " here"));
            return;
        }
        try {
            if (!Files.deleteIfExists(file)) {
                reply.put("error", DataNode.of(path + " isn't in " + pack.title()));
                return;
            }
        } catch (IOException e) {
            reply.put("error", DataNode.of("Couldn't delete " + path + ": " + e.getMessage()));
            return;
        }
        applied(server, packs, pack, path, null, reply);
    }

    /**
     * Makes a saved or deleted file take effect and fills the reply with what went wrong.
     */
    private static void applied(MinecraftServer server, List<StudioPack> packs, StudioPack pack, String path, DataNode content, DataNode reply) {
        StudioIndex.invalidate();
        if (path.startsWith("assets/")) {
            ContentPackages.invalidate();
        }
        reply.put("changed", DataNode.of(true));
        StudioIndex.StudioFile file = StudioIndex.classify(path);
        List<String> problems = new ArrayList<>();
        DataEntryType<?> type = path.startsWith("data/") ? StudioIndex.type(file.category()) : null;
        if (type != null) {
            if (pack.kind().equals("source")) {
                DataEntryLoader.overlay(type, file.id(), content);
            }
            Map<String, Exception> errors = DataEntryLoader.reloadType(server, type);
            Exception error = errors.get(file.id());
            if (error != null) {
                problems.add(error.getMessage() == null ? error.toString() : error.getMessage());
            }
            if (content != null) {
                for (String line : check(server, file.category(), file.id(), content)) {
                    if (!problems.contains(line)) {
                        problems.add(line);
                    }
                }
            }
        } else if (path.startsWith("data/")) {
            if (content != null) {
                problems.addAll(StudioValidators.check(server.registryAccess(), file.category(), content));
            }
            if (!pack.kind().equals("source")) {
                PENDING.add(path);
            }
        }
        String winner = StudioIndex.winner(StudioIndex.packs(server), path);
        if (content != null && winner != null && !winner.equals(pack.id())) {
            problems.add("The game uses the copy in " + winner + ", which comes before this pack");
        }
        if (pack.kind().equals("source") && type == null) {
            problems.add("Saved to the mod's source. The game picks this file up after a rebuild");
        }
        reply.put("problems", lines(problems));
        reply.put("pending", DataNode.of(PENDING.size()));
    }

    private static DataNode tryOn(ServerPlayer player, DataNode action) {
        DataNode reply = DataNode.object();
        String id = action.getString("id", "");
        DataNode content = action.get("content");
        if (!action.getString("type", "").equals(Prototypes.TYPE.id()) || content == null || !content.isObject()) {
            reply.put("error", DataNode.of("Only prototypes can be tried in the world"));
            return reply;
        }
        DataNode full = inherited(Prototypes.TYPE, id, content);
        DataNode own = content.copy();
        own.remove(DataInheritance.PARENT);
        own.remove(DataInheritance.ABSTRACT);
        DataInheritance.merge(full, own);
        try {
            reply.put("message", DataNode.of(StudioTargets.tryOn(player, Prototypes.TYPE.parse(id, full, new ArrayList<>()).value())));
        } catch (RuntimeException e) {
            reply.put("error", DataNode.of("Couldn't read the prototype: " + e.getMessage()));
        }
        return reply;
    }

    private static void reload(MinecraftServer server, DataNode reply) {
        reload(server, server.getPackRepository().getSelectedIds(), reply);
    }

    private static void reload(MinecraftServer server, Collection<String> packs, DataNode reply) {
        if (reloading) {
            reply.put("pending", DataNode.of(PENDING.size()));
            return;
        }
        reloading = true;
        server.reloadResources(packs).whenComplete((done, error) -> server.execute(() -> {
            reloading = false;
            StudioIndex.invalidate();
            DataNode event = DataNode.object();
            event.put("event", DataNode.of("reloaded"));
            if (error != null) {
                event.put("error", DataNode.of("The reload failed: " + error.getMessage()));
            } else {
                PENDING.clear();
            }
            event.put("pending", DataNode.of(PENDING.size()));
            broadcast(server, event, null);
        }));
        reply.put("reloading", DataNode.of(true));
    }

    // Makes the pack folder, turns it on with a full reload, and saves to it from then on.
    private static void newPack(MinecraftServer server, Session session, DataNode action, DataNode reply) {
        String id = action.getString("id", "").trim().toLowerCase(Locale.ROOT);
        String namespace = action.getString("namespace", id).trim().toLowerCase(Locale.ROOT);
        String title = action.getString("title", id).trim();
        String description = action.getString("description", "").trim();
        if (!id.matches("[a-z0-9_-][a-z0-9_.-]*")) {
            reply.put("error", DataNode.of("A pack id may only use a-z, 0-9, _, - and ., and may not start with ."));
            return;
        }
        if (!ResourceLocation.isValidNamespace(namespace) || namespace.isEmpty()) {
            reply.put("error", DataNode.of("\"" + namespace + "\" isn't a valid namespace"));
            return;
        }
        Path folder = server.getWorldPath(LevelResource.DATAPACK_DIR).resolve(id);
        if (Files.exists(folder)) {
            reply.put("error", DataNode.of("There is a pack called " + id + " already"));
            return;
        }
        try {
            Files.createDirectories(folder.resolve("data").resolve(namespace));
            Files.createDirectories(folder.resolve("assets").resolve(namespace));
            DataNode pack = DataNode.object();
            pack.put("description", DataNode.of(description.isEmpty() ? title : description));
            pack.put("pack_format", DataNode.of(SharedConstants.getCurrentVersion().getPackVersion(PackType.SERVER_DATA)));
            DataNode empiric = DataNode.object();
            empiric.put("title", DataNode.of(title.isEmpty() ? id : title));
            empiric.put("optional", DataNode.of(action.getBoolean("optional", false)));
            DataNode meta = DataNode.object();
            meta.put("pack", pack);
            meta.put("empiric", empiric);
            Files.writeString(folder.resolve("pack.mcmeta"), GSON.toJson(JsonNodes.toJson(meta)) + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            reply.put("error", DataNode.of("Couldn't make the pack: " + e.getMessage()));
            return;
        }
        server.getPackRepository().reload();
        List<String> selected = new ArrayList<>(server.getPackRepository().getSelectedIds());
        selected.add("file/" + id);
        session.editing = "world/" + id;
        reply.put("editing", DataNode.of(session.editing));
        reload(server, selected, reply);
    }

    // The copy goes to the same path in the editing pack, which comes first, so the game uses it.
    private static void override(MinecraftServer server, Session session, DataNode action, DataNode reply) {
        List<StudioPack> packs = StudioIndex.packs(server);
        StudioPack from = find(packs, action.getString("pack", ""));
        StudioPack into = find(packs, session.editing);
        String path = action.getString("path", "");
        if (into == null || !into.kind().equals("world")) {
            reply.put("error", DataNode.of("Overrides go into a world pack. Make one with New pack, or pick one to save to"));
            return;
        }
        Path file = target(into, path);
        if (from == null || file == null) {
            reply.put("error", DataNode.of("Can't override " + path));
            return;
        }
        reply.put("pack", DataNode.of(into.id()));
        reply.put("path", DataNode.of(path));
        if (Files.exists(file)) {
            return;
        }
        String text = StudioIndex.read(from, path);
        if (text == null) {
            reply.put("error", DataNode.of("Couldn't read " + path));
            return;
        }
        DataNode content = parse(text);
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, content == null ? text : GSON.toJson(JsonNodes.toJson(content)) + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            reply.put("error", DataNode.of("Couldn't write " + path + ": " + e.getMessage()));
            return;
        }
        DataNode applied = DataNode.object();
        applied(server, packs, into, path, content, applied);
        reply.put("changed", DataNode.of(true));
        reply.put("pending", applied.get("pending"));
    }

    private static void search(MinecraftServer server, DataNode action, DataNode reply) {
        String query = action.getString("query", "").toLowerCase(Locale.ROOT).trim();
        DataNode list = DataNode.array();
        if (!query.isEmpty()) {
            List<StudioPack> packs = StudioIndex.packs(server);
            int found = 0;
            for (StudioPack pack : packs) {
                for (StudioIndex.StudioFile file : StudioIndex.files(pack)) {
                    if (found >= SEARCH_LIMIT) {
                        break;
                    }
                    if (file.id().toLowerCase(Locale.ROOT).contains(query) || file.category().toLowerCase(Locale.ROOT).contains(query)) {
                        DataNode node = fileNode(packs, pack, file, null);
                        node.put("pack", DataNode.of(pack.id()));
                        list.add(node);
                        found++;
                    }
                }
            }
        }
        reply.put("files", list);
    }

    /**
     * Clears what this module keeps between server runs.
     */
    public static void serverStopped() {
        SESSIONS.clear();
        PENDING.clear();
        reloading = false;
        StudioIndex.invalidate();
    }

    private static void broadcast(MinecraftServer server, DataNode event, ServerPlayer except) {
        for (UUID id : SESSIONS.keySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null && player != except) {
                send(player, event);
            }
        }
    }

    private static void send(ServerPlayer player, DataNode message) {
        String json = JsonNodes.toJson(message).toString();
        if (json.length() > StudioS2CPacket.MAX_LENGTH) {
            DataNode error = DataNode.object();
            error.put("req", message.get("req") == null ? DataNode.of(0) : message.get("req"));
            error.put("error", DataNode.of("The reply is too large to send"));
            json = JsonNodes.toJson(error).toString();
        }
        PacketTarget.player(player).trySend(new StudioS2CPacket(json));
    }

    private static DataNode lines(List<String> lines) {
        DataNode list = DataNode.array();
        lines.forEach(line -> list.add(DataNode.of(line)));
        return list;
    }

    private static DataNode strings(Set<String> values) {
        DataNode list = DataNode.array();
        values.forEach(value -> list.add(DataNode.of(value)));
        return list;
    }
}
