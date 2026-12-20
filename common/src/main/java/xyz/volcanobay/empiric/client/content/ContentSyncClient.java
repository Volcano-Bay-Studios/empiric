package xyz.volcanobay.empiric.client.content;

import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.client.ui.WidgetScreen;
import xyz.volcanobay.empiric.core.content.ContentCache;
import xyz.volcanobay.empiric.core.content.ContentCategory;
import xyz.volcanobay.empiric.core.content.ContentFile;
import xyz.volcanobay.empiric.core.content.ContentManifest;
import xyz.volcanobay.empiric.core.content.ContentTrust;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.data.JsonNodes;
import xyz.volcanobay.empiric.networking.packet.ContentPackets;
import xyz.volcanobay.empiric.platform.Platform;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * The client half of the content download. It decides from the saved trust whether to ask, shows the sync screen and
 * the code warning, downloads what the cache lacks with a progress screen, and tells the server when it is done. All of
 * it runs on the client thread. The loader glue moves packets there.
 */
public final class ContentSyncClient {

    private static Session session;

    private ContentSyncClient() {
    }

    /**
     * How the loader's glue talks to the server while joining.
     */
    public interface Link {

        void send(CustomPacketPayload payload);

        void disconnect(Component reason);
    }

    public static Path folder() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("empiric");
    }

    public static ContentCache cache() {
        return new ContentCache(folder().resolve("content-cache"));
    }

    private static ContentTrustStore trustStore() {
        return new ContentTrustStore(folder().resolve("content-trust.json"));
    }

    /**
     * The key trust is saved under. It is the server's address, or {@code local} for a world on this machine.
     */
    private static String serverKey() {
        ServerData server = Minecraft.getInstance().getCurrentServer();
        return server == null ? "local" : server.ip;
    }

    public static void handleManifest(ContentPackets.Manifest packet, Link link) {
        reset();
        ContentManifest manifest;
        try {
            manifest = ContentManifest.fromNode(JsonNodes.toNode(JsonParser.parseString(packet.json())));
        } catch (RuntimeException e) {
            link.disconnect(Component.literal("The server sent a broken content list"));
            return;
        }
        manifest = manifest.without(ContentSyncClient::installed);
        String server = serverKey();
        ContentTrust trust = trustStore().get(server);
        ContentTrust.Plan plan = ContentTrust.plan(manifest, trust);
        session = new Session(manifest, link, server, plan, trust);
        if (plan.askContent()) {
            session.askContent();
        } else if (plan.choice() == ContentTrust.Choice.TRUST && plan.askCode()) {
            session.askCode(trust != null && trust.always());
        } else {
            session.decided(plan.choice(), trust != null && trust.always(), trust != null && trust.codeAlways());
        }
    }

    /**
     * Whether the player already has a source, meaning a mod installed in the same version.
     */
    private static boolean installed(ContentManifest.Pack pack) {
        if (!pack.id().startsWith("mod:")) {
            return false;
        }
        String id = pack.id().substring("mod:".length());
        return Platform.mods().stream().anyMatch(mod -> mod.id().equals(id) && mod.version().equals(pack.version()));
    }

    public static void handleChunk(ContentPackets.Chunk packet) {
        if (session != null) {
            session.chunk(packet);
        }
    }

    /**
     * Drops a download that the connection ended before it finished.
     */
    public static void reset() {
        if (session != null) {
            session.closeDownload();
        }
        session = null;
    }

    static final class Session {

        final ContentManifest manifest;
        final Link link;
        final String server;
        final ContentTrust.Plan plan;
        final ContentTrust previous;
        final ContentCache cache = cache();
        final Deque<ContentFile> queue = new ArrayDeque<>();
        ContentDownloadView progress;
        ContentCache.Download download;
        long received;
        long total;
        boolean switching;

        Session(ContentManifest manifest, Link link, String server, ContentTrust.Plan plan, ContentTrust previous) {
            this.manifest = manifest;
            this.link = link;
            this.server = server;
            this.plan = plan;
            this.previous = previous;
        }

        void askContent() {
            show(new ContentPromptView(manifest, false, (choice, always) -> {
                if (choice == null) {
                    decline();
                } else if (choice == ContentTrust.Choice.TRUST && plan.askCode()) {
                    askCode(always);
                } else {
                    decided(choice, always, previous != null && previous.codeAlways());
                }
            }));
        }

        void askCode(boolean always) {
            show(new ContentPromptView(manifest, true, (choice, codeAlways) -> {
                if (choice == null) {
                    decline();
                } else {
                    decided(choice, always, codeAlways);
                }
            }));
        }

        private void show(ContentPromptView view) {
            switching = true;
            Minecraft.getInstance().setScreen(new WidgetScreen(Component.literal("Server content"), view, () -> {
                if (!switching && !view.answered()) {
                    decline();
                }
            }));
            switching = false;
        }

        void decline() {
            session = null;
            link.disconnect(Component.literal("You declined this server's content"));
        }

        void decided(ContentTrust.Choice choice, boolean always, boolean codeAlways) {
            trustStore().put(server, ContentTrust.decided(manifest, choice, always, codeAlways));
            if (choice == ContentTrust.Choice.SKIP) {
                finish("skip");
                return;
            }
            List<ContentFile> missing = manifest.missing(cache);
            if (missing.isEmpty()) {
                finish("trust");
                return;
            }
            queue.addAll(missing);
            total = missing.stream().mapToLong(ContentFile::size).sum();
            boolean code = plan.codeChanged() && missing.stream().anyMatch(file -> file.category() == ContentCategory.CODE);
            progress = new ContentDownloadView(code, () -> link.disconnect(Component.literal("You cancelled the content download")));
            switching = true;
            Minecraft.getInstance().setScreen(new WidgetScreen(Component.literal("Downloading server content"), progress, null));
            switching = false;
            next();
        }

        private void next() {
            ContentFile file = queue.poll();
            if (file == null) {
                progress.update("Done", 1);
                finish("trust");
                return;
            }
            try {
                download = cache.begin(file.hash(), file.size());
            } catch (IOException e) {
                fail("Couldn't write to the content cache: " + e.getMessage());
                return;
            }
            progress.update(file.category().label() + ": " + file.path(), fraction());
            DataNode action = DataNode.object();
            action.put("action", DataNode.of("get"));
            action.put("hash", DataNode.of(file.hash()));
            link.send(new ContentPackets.Action(JsonNodes.toJson(action).toString()));
            if (file.size() == 0) {
                completeDownload();
            }
        }

        void chunk(ContentPackets.Chunk packet) {
            if (download == null || !download.hash().equals(packet.hash())) {
                return;
            }
            try {
                if (packet.data().length > 0) {
                    download.append(packet.data());
                    received += packet.data().length;
                }
                progress.update(null, fraction());
                if (download.complete() && download.size() > 0) {
                    completeDownload();
                }
            } catch (IOException e) {
                fail(e.getMessage());
            }
        }

        private void completeDownload() {
            try {
                download.finish();
            } catch (IOException e) {
                fail(e.getMessage());
                return;
            }
            download = null;
            next();
        }

        private double fraction() {
            return total == 0 ? 1 : (double) received / total;
        }

        private void fail(String reason) {
            Empiric.LOGGER.error("Content download failed: {}", reason);
            closeDownload();
            session = null;
            link.disconnect(Component.literal("The content download failed: " + reason));
        }

        void closeDownload() {
            if (download != null) {
                try {
                    download.close();
                } catch (IOException ignored) {
                }
                download = null;
            }
        }

        /**
         * Loads the trusted assets, then tells the server, so the player only enters the world once they are in.
         */
        private void finish(String choice) {
            session = null;
            CompletableFuture<Void> ready = choice.equals("trust") ? ContentResources.activate(manifest, cache) : CompletableFuture.completedFuture(null);
            ready.whenComplete((ignored, error) -> Minecraft.getInstance().execute(() -> {
                if (error != null) {
                    Empiric.LOGGER.error("Couldn't load the server's assets", error);
                }
                DataNode action = DataNode.object();
                action.put("action", DataNode.of("done"));
                action.put("choice", DataNode.of(choice));
                link.send(new ContentPackets.Action(JsonNodes.toJson(action).toString()));
            }));
        }
    }
}
