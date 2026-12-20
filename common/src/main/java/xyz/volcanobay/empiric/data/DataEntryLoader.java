package xyz.volcanobay.empiric.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.content.DataHosts;
import xyz.volcanobay.empiric.content.ContentPackages;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.entry.DataEntryType;
import xyz.volcanobay.empiric.system.DataSyncSystem;

import java.io.Reader;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

public final class DataEntryLoader implements PreparableReloadListener {

    public static final DataEntryLoader INSTANCE = new DataEntryLoader();
    private static final Map<String, Map<String, DataNode>> OVERLAY = new ConcurrentHashMap<>();

    private DataEntryLoader() {
    }

    @Override
    public CompletableFuture<Void> reload(PreparationBarrier barrier, ResourceManager manager, ProfilerFiller preparationsProfiler, ProfilerFiller reloadProfiler, Executor backgroundExecutor, Executor gameExecutor) {
        return CompletableFuture.supplyAsync(() -> prepare(manager), backgroundExecutor)
                .thenCompose(barrier::wait)
                .thenAcceptAsync(prepared -> apply(prepared, manager), gameExecutor);
    }

    private static Map<DataEntryType<?>, Map<String, DataNode>> prepare(ResourceManager manager) {
        Map<DataEntryType<?>, Map<String, DataNode>> prepared = new HashMap<>();
        for (DataEntryType<?> type : EmpiricCore.data().types()) {
            prepared.put(type, read(manager, type));
        }
        return prepared;
    }

    /**
     * Every file of the type in the resources, by entry id, with files saved to a mod's source folder laid on top.
     */
    public static Map<String, DataNode> read(ResourceManager manager, DataEntryType<?> type) {
        FileToIdConverter converter = FileToIdConverter.json(type.directory());
        Map<String, DataNode> files = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, Resource> resource : converter.listMatchingResources(manager).entrySet()) {
            ResourceLocation id = converter.fileToId(resource.getKey());
            try (Reader reader = resource.getValue().openAsReader()) {
                JsonReader json = new JsonReader(reader);
                json.setLenient(true);
                JsonElement element = JsonParser.parseReader(json);
                files.put(id.toString(), JsonNodes.toNode(element));
            } catch (Exception e) {
                Empiric.LOGGER.error("Couldn't read {} entry {}", type.id(), id, e);
            }
        }
        Map<String, DataNode> overlay = OVERLAY.get(type.id());
        if (overlay != null) {
            overlay.forEach((id, node) -> {
                if (node.isNull()) {
                    files.remove(id);
                } else {
                    files.put(id, node.copy());
                }
            });
        }
        return files;
    }

    /**
     * Records a file saved where the running game doesn't read it, such as a mod's source resources in development, so
     * reloads use it until the game restarts. A null node records a deleted file.
     */
    public static void overlay(DataEntryType<?> type, String id, DataNode node) {
        OVERLAY.computeIfAbsent(type.id(), key -> new ConcurrentHashMap<>()).put(id, node == null ? DataNode.NULL : node.copy());
    }

    /**
     * Forgets a file recorded with {@link #overlay}.
     */
    public static void clearOverlay(DataEntryType<?> type, String id) {
        Map<String, DataNode> overlay = OVERLAY.get(type.id());
        if (overlay != null) {
            overlay.remove(id);
        }
    }

    /**
     * Reloads one type from the server's resources and sends it to every player, without a full reload. Returns the
     * entries that couldn't be read at all.
     */
    public static Map<String, Exception> reloadType(MinecraftServer server, DataEntryType<?> type) {
        ContentPackages.invalidate();
        Map<String, Exception> errors = type.load(read(server.getResourceManager(), type));
        errors.forEach((id, error) -> Empiric.LOGGER.error("Couldn't load {} entry {}: {}", type.id(), id, error.getMessage()));
        DataHosts.reload(server.getResourceManager());
        DataSyncSystem.broadcast(type);
        return errors;
    }

    private static void apply(Map<DataEntryType<?>, Map<String, DataNode>> prepared, ResourceManager manager) {
        ContentPackages.invalidate();
        prepared.forEach((type, files) -> {
            Map<String, Exception> errors = type.load(files);
            errors.forEach((id, error) -> Empiric.LOGGER.error("Couldn't load {} entry {}: {}", type.id(), id, error.getMessage()));
            type.problems().forEach((id, lines) -> lines.forEach(line -> Empiric.LOGGER.warn("Problem in {} entry {}, {}", type.id(), id, line)));
            Empiric.LOGGER.info("Loaded {} {} entries", type.entries().size(), type.id());
        });
        DataHosts.reload(manager);
        DataSyncSystem.broadcast();
    }

    @Override
    public String getName() {
        return "EmpiricDataEntries";
    }
}
