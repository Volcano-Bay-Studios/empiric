package xyz.volcanobay.empiric.api.thing;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.data.DataTargets;
import xyz.volcanobay.empiric.api.part.Frames;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.module.SlotSpec;
import xyz.volcanobay.empiric.api.part.module.Slots;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.prototype.Prototype;
import xyz.volcanobay.empiric.api.prototype.Prototypes;
import xyz.volcanobay.empiric.core.data.value.DataObject;
import xyz.volcanobay.empiric.core.entry.DataEntry;
import xyz.volcanobay.empiric.core.entry.DataEntrySystem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The body points of entities, where they hold things, which are slots on the {@link SlotSpec#anchor anchor} they name.
 * Empiric gives no entity any points. Mods register them in code for an entity type or tag, and a prototype for the
 * entity gives its {@code empiric:slots} as points on the body. A prototype's point replaces a code point with the same
 * id. An entity that is a {@link ThingCarrier} gives its own points and frames, which win over all of these.
 */
public final class BodyPoints {

    private static final Map<EntityType<?>, Map<String, SlotSpec>> BY_TYPE = new LinkedHashMap<>();
    private static final Map<TagKey<EntityType<?>>, Map<String, SlotSpec>> BY_TAG = new LinkedHashMap<>();

    private static final Map<EntityType<?>, Map<String, SlotSpec>> CACHE = new ConcurrentHashMap<>();
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private BodyPoints() {
    }

    /**
     * A socket point for code, holding by friction.
     *
     * @param anchor  An id from {@link BodyAnchors}
     * @param accepts Part ids or {@code #}item tags. None accepts any part
     */
    public static SlotSpec socket(String id, String anchor, float x, float y, float z, String... accepts) {
        SlotSpec point = SlotSpec.socket(id, x, y, z, accepts);
        point.anchor = anchor;
        return point;
    }

    public static void registerData(DataEntrySystem data) {
        Prototypes.TYPE.onReload(BodyPoints::invalidate);
    }

    /**
     * Gives every entity of the type the points. A later point with the same id replaces an earlier one.
     */
    public static synchronized void register(EntityType<?> type, SlotSpec... points) {
        Map<String, SlotSpec> map = BY_TYPE.computeIfAbsent(type, key -> new LinkedHashMap<>());
        for (SlotSpec point : points) {
            map.put(point.id, point);
        }
        CACHE.clear();
    }

    /**
     * Gives every entity whose type is in the tag the points. Points registered for the type itself win.
     */
    public static synchronized void register(TagKey<EntityType<?>> tag, SlotSpec... points) {
        Map<String, SlotSpec> map = BY_TAG.computeIfAbsent(tag, key -> new LinkedHashMap<>());
        for (SlotSpec point : points) {
            map.put(point.id, point);
        }
        CACHE.clear();
    }

    /**
     * @return The entity's points by id, tag points first, then type points, then prototype points, then a carrier's own
     */
    public static Map<String, SlotSpec> all(Entity entity) {
        Map<String, SlotSpec> base = forType(entity.getType());
        if (entity instanceof ThingCarrier carrier) {
            Map<String, SlotSpec> points = new LinkedHashMap<>(base);
            points.putAll(carrier.carriedPoints());
            return points;
        }
        return base;
    }

    public static boolean hasAny(Entity entity) {
        return !forType(entity.getType()).isEmpty() || entity instanceof ThingCarrier carrier && !carrier.carriedPoints().isEmpty();
    }

    public static @Nullable SlotSpec get(Entity entity, String id) {
        if (entity instanceof ThingCarrier carrier) {
            SlotSpec carried = carrier.carriedPoints().get(id);
            if (carried != null) {
                return carried;
            }
        }
        return forType(entity.getType()).get(id);
    }

    /**
     * Drops what is worked out per entity type, after the prototypes or the tags changed.
     */
    public static synchronized void invalidate() {
        CACHE.clear();
    }

    private static Map<String, SlotSpec> forType(EntityType<?> type) {
        Map<String, SlotSpec> cached = CACHE.get(type);
        if (cached != null) {
            return cached;
        }
        return build(type);
    }

    private static synchronized Map<String, SlotSpec> build(EntityType<?> type) {
        Map<String, SlotSpec> points = new LinkedHashMap<>();
        for (Map.Entry<TagKey<EntityType<?>>, Map<String, SlotSpec>> entry : BY_TAG.entrySet()) {
            if (type.is(entry.getKey())) {
                points.putAll(entry.getValue());
            }
        }
        Map<String, SlotSpec> typed = BY_TYPE.get(type);
        if (typed != null) {
            points.putAll(typed);
        }
        points.putAll(prototypePoints(type));
        Map<String, SlotSpec> built = Collections.unmodifiableMap(points);
        CACHE.put(type, built);
        return built;
    }

    private static Map<String, SlotSpec> prototypePoints(EntityType<?> type) {
        Map<String, SlotSpec> points = new LinkedHashMap<>();
        DataEntry<Prototype> covering = Prototypes.TYPE.findEntry(DataTargets.ENTITY_TYPES, type);
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        DataEntry<Prototype> own = Prototypes.TYPE.entry(key.toString());
        if (own != null && !own.value().host.has("entity")) {
            own = null;
        }
        if (covering != null && (own == null || !covering.id().equals(own.id()))) {
            addPrototypePoints(covering, false, points);
        }
        if (own != null) {
            addPrototypePoints(own, true, points);
        }
        return points;
    }

    private static void addPrototypePoints(DataEntry<Prototype> entry, boolean host, Map<String, SlotSpec> points) {
        List<String> problems = new ArrayList<>();
        Slots slots = PartModules.SLOTS.get(TypeAttachment.read(entry.value().modules, problems));
        if (slots != null) {
            for (SlotSpec spec : slots.slots) {
                points.put(spec.id, spec);
            }
        }
        if (host && givesUnsupportedModules(entry) && WARNED.add(entry.id())) {
            Empiric.LOGGER.warn("Prototype {} gives its entity ports or controls, which aren't supported on entities yet", entry.id());
        }
    }

    private static boolean givesUnsupportedModules(DataEntry<Prototype> entry) {
        DataObject ports = entry.value().modules.get(PartModules.PORTS.id());
        DataObject controls = entry.value().modules.get(PartModules.CONTROLS.id());
        return ports != null && ports.node() != null && !ports.node().isNull() || controls != null && controls.node() != null && !controls.node().isNull();
    }

    /**
     * @return A new matrix from the point's frame to pixels from the entity's position at the partial tick, on the
     * point's {@link BodyAnchors anchor}, or as a {@link ThingCarrier} places it
     */
    public static Matrix4f frame(Entity entity, SlotSpec point, float partialTick) {
        if (entity instanceof ThingCarrier carrier) {
            return carrier.carriedFrame(point, partialTick);
        }
        Matrix4f matrix = BodyAnchors.frame(entity, point.anchor, partialTick);
        return Frames.rotate(matrix.translate(point.x, point.y, point.z), point.yaw, point.pitch, point.roll);
    }
}
