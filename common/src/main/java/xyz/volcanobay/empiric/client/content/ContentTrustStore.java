package xyz.volcanobay.empiric.client.content;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.core.content.ContentTrust;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * What the player decided for each server's content, saved in {@code empiric/content-trust.json} in the game folder.
 */
final class ContentTrustStore {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;

    ContentTrustStore(Path file) {
        this.file = file;
    }

    ContentTrust get(String server) {
        JsonObject entry = read().getAsJsonObject(server);
        if (entry == null) {
            return null;
        }
        try {
            return new ContentTrust(entry.get("content").getAsString(), entry.get("code").getAsString(),
                    ContentTrust.Choice.valueOf(entry.get("choice").getAsString()), entry.get("always").getAsBoolean(), entry.get("codeAlways").getAsBoolean());
        } catch (RuntimeException e) {
            return null;
        }
    }

    void put(String server, ContentTrust trust) {
        JsonObject root = read();
        JsonObject entry = new JsonObject();
        entry.addProperty("content", trust.contentHash());
        entry.addProperty("code", trust.codeHash());
        entry.addProperty("choice", trust.choice().name());
        entry.addProperty("always", trust.always());
        entry.addProperty("codeAlways", trust.codeAlways());
        root.add(server, entry);
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(root));
        } catch (IOException e) {
            Empiric.LOGGER.error("Couldn't save content trust to {}", file, e);
        }
    }

    private JsonObject read() {
        if (!Files.isRegularFile(file)) {
            return new JsonObject();
        }
        try {
            JsonElement element = JsonParser.parseString(Files.readString(file));
            return element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
        } catch (IOException | RuntimeException e) {
            Empiric.LOGGER.error("Couldn't read content trust from {}", file, e);
            return new JsonObject();
        }
    }
}
