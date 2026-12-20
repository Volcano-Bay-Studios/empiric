package xyz.volcanobay.empiric.client.studio;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import xyz.volcanobay.empiric.api.client.studio.CompletionSource;
import xyz.volcanobay.empiric.api.client.studio.Studio;
import xyz.volcanobay.empiric.api.client.studio.StudioContext;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.part.PartTypes;
import xyz.volcanobay.empiric.api.part.module.PointSpec;
import xyz.volcanobay.empiric.api.thing.ThingAttachments;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.ui.widget.Completion;
import xyz.volcanobay.empiric.studio.GraphSuggestions;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Supplier;

/**
 * Suggestions for Studio's fields. Registries and their tags come from the client's own copy, so they need no request.
 * Data types come from the server through the view. Plain text fields are guessed from their name and format, such as
 * a {@code texture} field getting texture ids.
 */
final class StudioCompletion {

    private static final Map<String, List<String>> ASSETS = new HashMap<>();

    private StudioCompletion() {
    }

    static void clearCache() {
        ASSETS.clear();
    }

    static Completion.Completer forSchema(StudioContext context, List<String> path, Schema schema) {
        if (schema instanceof Schema.Ref ref) {
            return reference(context, ref);
        }
        if (schema instanceof Schema.RefOr refOr) {
            return reference(context, refOr.ref());
        }
        if (!(schema instanceof Schema.Text text)) {
            return null;
        }
        CompletionSource formatted = Studio.completionSource(text.format());
        if (formatted != null) {
            return formatted.create(context, path, schema);
        }
        for (CompletionSource fallback : Studio.completionFallbacks()) {
            Completion.Completer found = fallback.create(context, path, schema);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    static void registerBuiltIns() {
        Studio.completion("field_ref", (context, path, schema) -> fieldRefs(context));
        Studio.completion("chemical", (context, path, schema) -> categoryReference(context, "chemistry/chemicals"));
        Studio.completionFallback((context, path, schema) -> {
            String key = keyOf(path);
            if (key.contains("texture") || key.equals("icon") || key.endsWith("sprite")) {
                return ids(() -> assets("textures", ".png"), "icon.file_png", false);
            }
            return null;
        });
        Studio.completionFallback((context, path, schema) -> keyOf(path).contains("model") ? ids(() -> assets("models", ".json"), "icon.file_json", false) : null);
        Studio.completionFallback((context, path, schema) -> keyOf(path).contains("sound") ? ids(StudioCompletion::sounds, "icon.file_ogg", false) : null);
        Studio.completionFallback((context, path, schema) -> {
            String key = keyOf(path);
            if (key.contains("block") || key.equals("appearance") || key.equals("base")) {
                return registry(Registries.BLOCK.location(), tags(path, schema));
            }
            return null;
        });
        Studio.completionFallback((context, path, schema) -> keyOf(path).equals("accepts") ? ids(StudioCompletion::acceptable, "icon.file", true) : null);
        Studio.completionFallback((context, path, schema) -> keyOf(path).equals("id") && path.contains("attachments") ? ids(StudioCompletion::attachmentIds, "icon.file", false) : null);
        nameRule("item", Registries.ITEM.location(), true);
        nameRule("entity", Registries.ENTITY_TYPE.location(), true);
        nameRule("fluid", Registries.FLUID.location(), true);
        nameRule("biome", Registries.BIOME.location(), true);
        nameRule("particle", Registries.PARTICLE_TYPE.location(), false);
        Studio.completionFallback((context, path, schema) -> {
            String key = keyOf(path);
            if (key.contains("prototype") || key.equals("parent")) {
                return categoryReference(context, "prototypes");
            }
            return null;
        });
    }

    private static void nameRule(String word, ResourceLocation registry, boolean allowTags) {
        Studio.completionFallback((context, path, schema) -> keyOf(path).contains(word) ? registry(registry, allowTags && tags(path, schema)) : null);
    }

    private static Collection<String> attachmentIds() {
        TreeSet<String> found = new TreeSet<>();
        for (PartType type : PartTypes.all()) {
            for (PointSpec point : ThingAttachments.attachments(type)) {
                found.add(point.id);
            }
        }
        return found;
    }

    private static Collection<String> acceptable() {
        TreeSet<String> found = new TreeSet<>(attachmentIds());
        for (PartType type : PartTypes.all()) {
            found.add(type.id().toString());
        }
        Registry<?> items = clientRegistry(Registries.ITEM.location());
        if (items != null) {
            items.getTagNames().forEach(tag -> found.add("#" + tag.location()));
        }
        return found;
    }

    private static String keyOf(List<String> path) {
        return lastKey(path).toLowerCase(Locale.ROOT);
    }

    private static boolean tags(List<String> path, Schema schema) {
        return schema instanceof Schema.Text text && text.format().equals("id_or_tag") || keyOf(path).contains("tag");
    }

    private static Completion.Completer categoryReference(StudioContext context, String category) {
        String type = context.typeOfCategory(category);
        return type == null ? null : reference(context, new Schema.Ref(type, false));
    }

    private static Completion.Completer fieldRefs(StudioContext context) {
        return (text, cursor) -> {
            StudioDocument document = context.current();
            Map<String, String> fields = GraphSuggestions.fields(document == null ? new ArrayList<>() : document.modules());
            int end = Math.max(0, Math.min(cursor, text.length()));
            int start = Completion.tokenStart(text, end);
            if (start < end && text.charAt(start) == '!') {
                start++;
            }
            return Completion.match(text.substring(start, end), fields.entrySet(), Map.Entry::getKey, entry -> new Completion.Suggestion(entry.getKey(), entry.getKey(), entry.getValue(), null));
        };
    }

    private static String lastKey(List<String> path) {
        for (int i = path.size() - 1; i >= 0; i--) {
            String part = path.get(i);
            if (!part.chars().allMatch(Character::isDigit)) {
                return part;
            }
        }
        return "";
    }

    private static Completion.Completer reference(StudioContext context, Schema.Ref ref) {
        ResourceLocation location = ResourceLocation.tryParse(ref.registry());
        if (location != null && clientRegistry(location) != null) {
            return registry(location, ref.tags());
        }
        return ids(() -> context.options(ref), "icon.file_json", ref.tags());
    }

    private static Registry<?> clientRegistry(ResourceLocation location) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            return null;
        }
        return connection.registryAccess().registry(ResourceKey.createRegistryKey(location)).orElse(null);
    }

    private static Completion.Completer registry(ResourceLocation location, boolean tags) {
        return (text, cursor) -> {
            Registry<?> found = clientRegistry(location);
            if (found == null) {
                return List.of();
            }
            List<String> ids = new ArrayList<>();
            found.keySet().forEach(key -> ids.add(key.toString()));
            List<String> tagIds = new ArrayList<>();
            if (tags) {
                found.getTagNames().forEach(tag -> tagIds.add("#" + tag.location()));
            }
            return rank(text, cursor, ids, tagIds, "icon." + iconFor(location));
        };
    }

    private static String iconFor(ResourceLocation registry) {
        String path = registry.getPath();
        if (path.equals("block")) {
            return "prototype";
        }
        if (path.equals("item")) {
            return "loot";
        }
        if (path.equals("sound_event")) {
            return "file_ogg";
        }
        return "file";
    }

    private static Completion.Completer ids(Supplier<Collection<String>> values, String icon, boolean tags) {
        return (text, cursor) -> {
            List<String> ids = new ArrayList<>();
            List<String> tagIds = new ArrayList<>();
            for (String value : values.get()) {
                if (value.startsWith("#")) {
                    if (tags) {
                        tagIds.add(value);
                    }
                } else {
                    ids.add(value);
                }
            }
            return rank(text, cursor, ids, tagIds, icon);
        };
    }

    private static List<Completion.Suggestion> rank(String text, int cursor, List<String> ids, List<String> tags, String icon) {
        String token = text.substring(Completion.tokenStart(text, cursor), Math.min(cursor, text.length()));
        boolean tagOnly = token.startsWith("#");
        String query = tagOnly ? token.substring(1) : token;
        List<Completion.Suggestion> suggestions = new ArrayList<>();
        if (!tagOnly) {
            suggestions.addAll(Completion.match(query, ids, id -> id, id -> new Completion.Suggestion(id, id, null, icon)));
        }
        String detail = tagOnly ? null : "tag";
        suggestions.addAll(Completion.match(query, tags, tag -> tag.substring(1), tag -> new Completion.Suggestion(tag, tag, detail, "icon.tag")));
        return suggestions.size() > Completion.MAX_RESULTS ? suggestions.subList(0, Completion.MAX_RESULTS) : suggestions;
    }

    private static List<String> assets(String folder, String extension) {
        return ASSETS.computeIfAbsent(folder + extension, key -> {
            TreeSet<String> found = new TreeSet<>();
            Minecraft.getInstance().getResourceManager().listResources(folder, location -> location.getPath().endsWith(extension)).keySet().forEach(location -> {
                String path = location.getPath();
                found.add(location.getNamespace() + ":" + path.substring(folder.length() + 1, path.length() - extension.length()));
            });
            return List.copyOf(found);
        });
    }

    private static List<String> sounds() {
        return ASSETS.computeIfAbsent("sounds", key -> {
            TreeSet<String> found = new TreeSet<>();
            Minecraft.getInstance().getSoundManager().getAvailableSounds().forEach(location -> found.add(location.toString()));
            return List.copyOf(found);
        });
    }
}
