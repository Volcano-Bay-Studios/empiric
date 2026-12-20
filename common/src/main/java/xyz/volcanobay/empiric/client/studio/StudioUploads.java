package xyz.volcanobay.empiric.client.studio;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import xyz.volcanobay.empiric.api.network.PacketTarget;
import xyz.volcanobay.empiric.networking.packet.StudioUploadC2SPacket;
import xyz.volcanobay.empiric.studio.StudioSystem;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

// Sends files from the player's computer into a pack, in pieces small enough for packets from a client.
final class StudioUploads {

    private StudioUploads() {
    }

    // Asks with the system's file dialog. Null when cancelled.
    static String pick() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            String[] patterns = {"*.png", "*.ogg", "*.json", "*.mcmeta", "*.txt"};
            PointerBuffer filters = stack.mallocPointer(patterns.length);
            for (String pattern : patterns) {
                filters.put(stack.UTF8(pattern));
            }
            filters.flip();
            return TinyFileDialogs.tinyfd_openFileDialog("Upload to the pack", "", filters, "Textures, sounds and models", false);
        }
    }

    // Textures, sounds and models go in their usual folders under the pack's namespace.
    static String suggest(String pack, String file) {
        String name = Path.of(file).getFileName().toString().toLowerCase(Locale.ROOT).replace(' ', '_');
        String namespace = pack.contains("/") ? pack.substring(pack.indexOf('/') + 1) : "minecraft";
        String folder;
        if (name.endsWith(".png") || name.endsWith(".png.mcmeta")) {
            folder = "textures/block/";
        } else if (name.endsWith(".ogg")) {
            folder = "sounds/";
        } else if (name.endsWith(".json")) {
            folder = "models/block/";
        } else {
            folder = "";
        }
        return "assets/" + namespace + "/" + folder + name;
    }

    // Returns why the file can't be sent, or null. The server answers with an uploaded event.
    static String send(String pack, String file, String target) {
        if (pack.isEmpty()) {
            return "Pick a pack to save to first";
        }
        if (!target.startsWith("assets/")) {
            return "The path in the pack starts with assets/";
        }
        byte[] bytes;
        try {
            Path path = Path.of(file);
            if (Files.size(path) > StudioSystem.MAX_UPLOAD) {
                return "The file is over " + StudioSystem.MAX_UPLOAD / (1024 * 1024) + " MB";
            }
            bytes = Files.readAllBytes(path);
        } catch (IOException | RuntimeException e) {
            return "Couldn't read " + file;
        }
        int size = StudioUploadC2SPacket.CHUNK_SIZE;
        int total = Math.max(1, (bytes.length + size - 1) / size);
        for (int i = 0; i < total; i++) {
            byte[] piece = Arrays.copyOfRange(bytes, i * size, Math.min(bytes.length, (i + 1) * size));
            PacketTarget.server().send(new StudioUploadC2SPacket(pack, target, i, total, piece));
        }
        return null;
    }
}
