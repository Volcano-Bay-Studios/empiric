package xyz.volcanobay.empiric.client.studio.preview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.client.studio.Studio;
import xyz.volcanobay.empiric.api.client.studio.StudioContext;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewContributor;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewPose;
import xyz.volcanobay.empiric.api.client.studio.preview.PreviewScene;
import xyz.volcanobay.empiric.api.content.DataSettings;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.studio.preview.PreviewItem;
import xyz.volcanobay.empiric.client.studio.StudioDocument;
import xyz.volcanobay.empiric.content.DataParts;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.data.JsonNodes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Builds the part, block or entity a Preview shows from its document, and holds the items its contributors collect.
 */
public final class PreviewSceneBuilder implements PreviewScene {

    private final StudioContext context;
    private final OrbitCamera camera = new OrbitCamera();
    private final List<PreviewItem> items = new ArrayList<>();
    private final Set<String> flags = new HashSet<>();
    private final Map<PreviewContributor, Object> states = new IdentityHashMap<>();
    private StudioDocument document;
    private PartType type;
    private BlockState block;
    private Entity entity;
    private Mode mode;
    private String problem;
    private List<String> selected;
    private List<String> seenFocus;
    private boolean rebuildRequested;

    public PreviewSceneBuilder(StudioContext context) {
        this.context = context;
    }

    /**
     * Starts showing another document, with nothing selected.
     */
    public void show(StudioDocument shown) {
        document = shown;
        selected = null;
        rebuildRequested = true;
    }

    public boolean rebuildRequested() {
        return rebuildRequested;
    }

    /**
     * The reason nothing is shown, or null.
     */
    public String problem() {
        return problem;
    }

    /**
     * Builds the scene from the document and collects the items.
     *
     * @param dragging whether a handle is being dragged, which keeps the camera where it is
     */
    public void build(boolean dragging) {
        rebuildRequested = false;
        items.clear();
        type = null;
        block = null;
        entity = null;
        mode = null;
        problem = null;
        if (document == null) {
            return;
        }
        DataNode effective = document.effective();
        DataNode host = effective.isObject() ? effective.get("host") : null;
        boolean part = isSection(host, DataSettings.PART);
        boolean placed = isSection(host, DataSettings.BLOCK);
        EntityType<?> entityType = part || placed ? null : entityType(effective, isSection(host, DataSettings.ENTITY));
        if (!part && !placed && entityType == null) {
            problem = "This file has no part, block or entity to show";
            return;
        }
        if (entityType != null) {
            entity = Minecraft.getInstance().level == null ? null : entityType.create(Minecraft.getInstance().level);
            if (entity == null) {
                problem = "Can't make a " + BuiltInRegistries.ENTITY_TYPE.getKey(entityType) + " to show";
                return;
            }
        }
        JsonObject hostJson = host != null && host.isObject() ? JsonNodes.toJson(host).getAsJsonObject().deepCopy() : new JsonObject();
        if (!part) {
            hostJson.add(DataSettings.PART, JsonParser.parseString("{\"size\": [16, 16, 16]}"));
        }
        JsonObject moduleJson = new JsonObject();
        DataNode modules = effective.isObject() ? effective.get("modules") : null;
        if (modules != null && modules.isObject()) {
            for (Map.Entry<String, DataNode> entry : withoutNulls(modules).entries().entrySet()) {
                if (TypeAttachment.isTypeModule(entry.getKey())) {
                    moduleJson.add(entry.getKey(), JsonNodes.toJson(entry.getValue()));
                }
            }
        }
        ResourceLocation id = ResourceLocation.tryParse(document.id());
        DataSettings settings = new DataSettings(id == null ? ResourceLocation.withDefaultNamespace("preview") : id, hostJson, moduleJson);
        PartType built;
        try {
            built = DataParts.create(settings);
        } catch (RuntimeException e) {
            entity = null;
            problem = e.getMessage();
            return;
        }
        type = built;
        if (entity != null) {
            mode = Mode.ENTITY;
            camera.target().set(0.5f, entity.getBbHeight() / 2, 0.5f);
            camera.distance(Math.max(2.2f, entity.getBbHeight() * 2.2f));
        } else {
            mode = part ? Mode.PART : Mode.BLOCK;
            if (!part) {
                ResourceLocation appearance = ResourceLocation.tryParse(settings.appearance());
                block = appearance == null ? null : BuiltInRegistries.BLOCK.get(appearance).defaultBlockState();
            }
            if (!dragging) {
                camera.target().set(type.width() / 32f, type.height() / 32f, type.depth() / 32f);
            }
        }
        collect();
    }

    /**
     * Collects every contributor's items again, without building the part type again.
     */
    public void collect() {
        items.clear();
        if (type == null) {
            return;
        }
        for (PreviewContributor contributor : Studio.previews()) {
            contributor.collect(this, items::add);
        }
    }

    /**
     * Whether any contributor wants the items collected every frame. Asks every contributor.
     */
    public boolean live() {
        boolean live = false;
        for (PreviewContributor contributor : Studio.previews()) {
            live |= contributor.live(this);
        }
        return live;
    }

    /**
     * Selects what the form last focused, when that changed.
     */
    public void syncFocus() {
        List<String> focused = context.focusedPath();
        if (focused != seenFocus) {
            seenFocus = focused;
            if (focused != null) {
                selected = focused;
            }
        }
    }

    // The entity type to show. That is the prototype's own when it is a registered entity, else the first entity it applies to.
    private EntityType<?> entityType(DataNode effective, boolean hosted) {
        ResourceLocation own = ResourceLocation.tryParse(document.id());
        if (hosted && own != null && BuiltInRegistries.ENTITY_TYPE.containsKey(own)) {
            return BuiltInRegistries.ENTITY_TYPE.get(own);
        }
        DataNode targets = effective.isObject() ? effective.get("entities") : null;
        if (targets != null && targets.isArray()) {
            for (DataNode target : targets.elements()) {
                String name = target.isNull() ? "" : target.asString();
                ResourceLocation id = name.startsWith("#") ? null : ResourceLocation.tryParse(name);
                if (id != null && BuiltInRegistries.ENTITY_TYPE.containsKey(id)) {
                    return BuiltInRegistries.ENTITY_TYPE.get(id);
                }
            }
        }
        if (hosted) {
            problem = "Restart the game to see a new entity type";
        }
        return null;
    }

    private static boolean isSection(DataNode host, String key) {
        DataNode section = host != null && host.isObject() ? host.get(key) : null;
        return section != null && section.isObject();
    }

    private static DataNode withoutNulls(DataNode node) {
        DataNode copy = DataNode.object();
        node.entries().forEach((key, value) -> {
            if (!value.isNull()) {
                copy.put(key, value);
            }
        });
        return copy;
    }

    @Override
    public StudioDocument document() {
        return document;
    }

    @Override
    public DataNode effective() {
        return document.effective();
    }

    @Override
    public PartType type() {
        return type;
    }

    @Override
    public Entity entity() {
        return entity;
    }

    @Override
    public BlockState block() {
        return block;
    }

    @Override
    public Mode mode() {
        return mode;
    }

    @Override
    public StudioContext context() {
        return context;
    }

    @Override
    public List<String> selected() {
        return selected;
    }

    @Override
    public void select(List<String> path) {
        selected = path;
        if (path == null) {
            return;
        }
        seenFocus = path;
        context.focus(path);
    }

    @Override
    public boolean flag(String name) {
        return flags.contains(name);
    }

    @Override
    public void flag(String name, boolean on) {
        boolean changed = on ? flags.add(name) : flags.remove(name);
        if (changed) {
            rebuildRequested = true;
        }
    }

    @Override
    public void rebuild() {
        rebuildRequested = true;
    }

    @Override
    public List<PreviewItem> items() {
        return Collections.unmodifiableList(items);
    }

    @Override
    public @Nullable PreviewItem selectedItem() {
        if (selected == null) {
            return null;
        }
        for (PreviewItem item : items) {
            if (selected.equals(item.path())) {
                return item;
            }
        }
        return null;
    }

    @Override
    public @Nullable PreviewPose pose() {
        if (type == null) {
            return null;
        }
        for (PreviewContributor contributor : Studio.previews()) {
            PreviewPose pose = contributor.pose(this);
            if (pose != null) {
                return pose;
            }
        }
        return null;
    }

    @Override
    public OrbitCamera camera() {
        return camera;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T state(PreviewContributor owner, Supplier<T> create) {
        return (T) states.computeIfAbsent(owner, key -> create.get());
    }
}
