package xyz.volcanobay.empiric.api.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.core.module.ModuleType;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a registered data block, item or entity was made from. It is its prototype id and the prototype's {@code host}
 * section, read once at startup. The same settings are sent to clients that lack the mod, so a type must build an
 * equal object from them on both sides.
 *
 * @param id      the prototype id, which is also the registry id
 * @param host    the prototype's {@code host} object, with {@code block}, {@code item}, {@code entity} and {@code part} sections
 * @param modules the prototype's type modules, by module id
 */
public record DataSettings(ResourceLocation id, JsonObject host, JsonObject modules) {

    public DataSettings(ResourceLocation id, JsonObject host) {
        this(id, host, new JsonObject());
    }

    public static final String BLOCK = "block";
    public static final String ITEM = "item";
    public static final String ENTITY = "entity";
    public static final String PART = "part";

    public static final String THING = "thing";

    public static final String LIGHT = "light";
    public static final String HARDNESS = "hardness";
    public static final String COLLISION = "collision";
    public static final String APPEARANCE = "appearance";
    public static final String MODEL = "model";
    public static final String MODEL_OFF = "model_off";
    public static final String STACK = "stack";
    public static final String FILL = "fill";
    public static final String STACKING = "stacking";
    public static final String SIZE = "size";
    public static final String WIDTH = "width";
    public static final String HEIGHT = "height";

    public static final int DEFAULT_LIGHT = 0;
    public static final double DEFAULT_HARDNESS = 1.5;
    public static final boolean DEFAULT_COLLISION = true;
    public static final String DEFAULT_APPEARANCE = "minecraft:stone";
    public static final int DEFAULT_STACK = 64;
    private static final Set<ResourceLocation> LEGACY_WARNED = ConcurrentHashMap.newKeySet();
    public static final boolean DEFAULT_FILL = false;
    public static final double DEFAULT_ENTITY_SIZE = 0.5;
    public static final int DEFAULT_PART_SIZE = 8;

    /**
     * The light level of a lit block, from 0 to 15.
     */
    public int light() {
        return Math.clamp((int) number(BLOCK, LIGHT, DEFAULT_LIGHT), 0, 15);
    }

    public float hardness() {
        return (float) number(BLOCK, HARDNESS, DEFAULT_HARDNESS);
    }

    public boolean collision() {
        return bool(BLOCK, COLLISION, DEFAULT_COLLISION);
    }

    /**
     * Whether the block is a block thing, which {@code host.block.thing} decides. Without it, a block whose type
     * modules include slots, ports or controls is one.
     */
    public boolean blockThing() {
        JsonElement value = value(BLOCK, THING);
        if (value != null) {
            return value.getAsBoolean();
        }
        return has(PartModules.SLOTS) || has(PartModules.PORTS) || has(PartModules.CONTROLS);
    }

    private boolean has(ModuleType<?, ?> type) {
        if (type.id() == null) {
            return false;
        }
        JsonElement value = modules.get(type.id());
        return value != null && !value.isJsonNull();
    }

    /**
     * The id of the block a data block looks like when it has no model.
     */
    public String appearance() {
        return string(BLOCK, APPEARANCE, DEFAULT_APPEARANCE);
    }

    /**
     * How many items fit in a stack, from 1 to 99. The old {@code host.item.stacking} of {@code "none"} still reads as 1.
     */
    public int stack() {
        if (legacyStacking("none")) {
            return 1;
        }
        return Math.clamp((int) number(ITEM, STACK, DEFAULT_STACK), 1, 99);
    }

    /**
     * Whether a part's stack grows taller with its count, from {@code host.item.fill}. The old {@code host.item.stacking}
     * of {@code "fill"} still reads as true.
     */
    public boolean fill() {
        if (legacyStacking("fill")) {
            return true;
        }
        return bool(ITEM, FILL, DEFAULT_FILL);
    }

    private boolean legacyStacking(String mode) {
        String legacy = string(ITEM, STACKING, null);
        if (legacy == null || !legacy.trim().equalsIgnoreCase(mode)) {
            return false;
        }
        if (LEGACY_WARNED.add(id)) {
            Empiric.LOGGER.warn("{} uses host.item.stacking \"{}\", which is replaced by host.item.fill and a stack of 1", id, mode);
        }
        return true;
    }

    /**
     * A section of the host, or null if it has none.
     */
    public JsonObject section(String name) {
        JsonElement value = host.get(name);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : null;
    }

    public boolean has(String section) {
        return section(section) != null;
    }

    public boolean bool(String section, String key, boolean fallback) {
        JsonElement value = value(section, key);
        return value == null ? fallback : value.getAsBoolean();
    }

    public double number(String section, String key, double fallback) {
        JsonElement value = value(section, key);
        return value == null ? fallback : value.getAsDouble();
    }

    public String string(String section, String key, String fallback) {
        JsonElement value = value(section, key);
        return value == null ? fallback : value.getAsString();
    }

    /**
     * The base type a section names under {@code "type"}, or {@link DataHostTypes#DEFAULT}.
     */
    public ResourceLocation type(String section) {
        String type = string(section, "type", null);
        return type == null ? DataHostTypes.DEFAULT : ResourceLocation.parse(type);
    }

    /**
     * Whether the block fills its whole space, which is when it gives no {@code shape} or {@code "full"}.
     */
    public boolean fullBlock() {
        JsonElement shape = value(BLOCK, "shape");
        return shape == null || shape.isJsonPrimitive() && "full".equals(shape.getAsString());
    }

    /**
     * The outline of the block, which is {@code shape} as a box in pixels, or a full block if it gives none.
     */
    public VoxelShape shape() {
        JsonElement shape = value(BLOCK, "shape");
        if (shape == null || !shape.isJsonArray() || shape.getAsJsonArray().size() != 6) {
            return Shapes.block();
        }
        JsonArray values = shape.getAsJsonArray();
        Vector3d from = new Vector3d(pixel(values, 0), pixel(values, 1), pixel(values, 2));
        Vector3d to = new Vector3d(pixel(values, 3), pixel(values, 4), pixel(values, 5));
        return Block.box(Math.min(from.x, to.x), Math.min(from.y, to.y), Math.min(from.z, to.z), Math.max(from.x, to.x), Math.max(from.y, to.y), Math.max(from.z, to.z));
    }

    private static double pixel(JsonArray values, int index) {
        return Math.clamp(values.get(index).getAsDouble(), 0, 16);
    }

    private JsonElement value(String section, String key) {
        JsonObject object = section(section);
        JsonElement value = object == null ? null : object.get(key);
        return value == null || value.isJsonNull() ? null : value;
    }
}
