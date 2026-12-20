package xyz.volcanobay.empiric.api.content;

import net.minecraft.resources.ResourceLocation;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.core.data.schema.Schema;
import xyz.volcanobay.empiric.core.data.tree.DataNode;

import java.util.ArrayList;
import java.util.List;

/**
 * What a prototype's {@code host} looks like, for editors. The host is read by hand in {@link DataSettings},
 * {@code DataHosts} and {@code DataParts}, so this is kept in step with them by a game test.
 */
public final class HostSchema {

    public static final List<String> RENDER_TYPES = List.of("solid", "cutout", "cutout_mipped", "translucent");
    public static final List<String> FACING_MODES = List.of("clicked_face", "look", "horizontal_look", "horizontal_clicked");

    private HostSchema() {
    }

    /**
     * The schema of the whole {@code host} object.
     */
    public static Schema describe() {
        DataNode defaults = DataNode.object();
        defaults.put("register", DataNode.of(true));
        return new Schema.Obj("Host", "Makes the prototype a real block, item, entity or part. Each kind is a section, and a prototype can have several, such as a block with its item", List.of(
                field("block", new Schema.Nullable(block()), "A placeable block"),
                field("item", new Schema.Nullable(item()), "An item for the block, entity or part. Needs one of them"),
                field("entity", new Schema.Nullable(entity()), "An entity, with a spawn item when there is no block"),
                field("part", new Schema.Nullable(part()), "A part that sits in a block's pixel grid, in slots, or in a hand"),
                field("models", new Schema.ListOf(models(), false), "Models stitched together to draw the part or block, in its pixels. Drawn on top of its own model"),
                field("register", Schema.BOOL, "Deprecated and ignored. Every prototype with a host registers")), null, defaults);
    }

    private static Schema.Obj models() {
        DataNode defaults = DataNode.object();
        defaults.put("group", DataNode.of(""));
        for (String key : List.of("offset", "pivot")) {
            defaults.put(key, vector(0));
        }
        defaults.put("scale", vector(1));
        for (String key : List.of("yaw", "pitch", "roll")) {
            defaults.put(key, DataNode.of(0.0));
        }
        Schema.Tuple tuple = new Schema.Tuple(List.of(Schema.DECIMAL, Schema.DECIMAL, Schema.DECIMAL));
        return new Schema.Obj("Model piece", "", List.of(
                field("id", Schema.TEXT, "What states and poses call it. Needs to differ between the models"),
                field("model", new Schema.Text("model"), "A model id"),
                field("group", Schema.TEXT, "A group path to draw only that group and the ones in it"),
                field("offset", tuple, "How far it moves, in pixels"),
                field("yaw", Schema.DECIMAL, "Degrees about the pivot, turned about Y first"),
                field("pitch", Schema.DECIMAL, "Degrees tilted about X, where positive tilts the front up"),
                field("roll", Schema.DECIMAL, "Degrees rolled about Z"),
                field("pivot", tuple, "What it turns and scales about, in pixels"),
                field("scale", tuple, "Scale on each axis")), null, defaults);
    }

    private static DataNode vector(double value) {
        DataNode node = DataNode.array();
        for (int i = 0; i < 3; i++) {
            node.add(DataNode.of(value));
        }
        return node;
    }

    private static Schema.Field field(String id, Schema schema, String doc) {
        return new Schema.Field(id, List.of(), schema, doc);
    }

    private static List<String> ids(List<ResourceLocation> ids) {
        List<String> names = new ArrayList<>();
        for (ResourceLocation id : ids) {
            names.add(id.toString());
        }
        return names;
    }

    public static Schema.Obj block() {
        DataNode defaults = DataNode.object();
        defaults.put("type", DataNode.of(DataHostTypes.DEFAULT.toString()));
        defaults.put(DataSettings.APPEARANCE, DataNode.of(DataSettings.DEFAULT_APPEARANCE));
        defaults.put(DataSettings.LIGHT, DataNode.of((long) DataSettings.DEFAULT_LIGHT));
        defaults.put(DataSettings.HARDNESS, DataNode.of(DataSettings.DEFAULT_HARDNESS));
        defaults.put(DataSettings.COLLISION, DataNode.of(DataSettings.DEFAULT_COLLISION));
        defaults.put("facing", DataNode.of(false));
        defaults.put("facing_mode", DataNode.of("clicked_face"));
        defaults.put("redstone", DataNode.of(false));
        defaults.put("comparator", DataNode.of(false));
        defaults.put("random_ticks", DataNode.of(false));
        defaults.put("render_type", DataNode.of("solid"));
        return new Schema.Obj("Block", "", List.of(
                field("type", new Schema.Choice(ids(DataHostTypes.blockTypes())), "The base block class. Mods can add their own"),
                field(DataSettings.APPEARANCE, new Schema.Ref("minecraft:block", false), "The block it looks like when it has no model"),
                field(DataSettings.MODEL, new Schema.Text("model"), "A block model id, drawn turned to the block's facing"),
                field(DataSettings.MODEL_OFF, new Schema.Text("model"), "The model while the block isn't lit"),
                field(DataSettings.LIGHT, Schema.INT.range(0, 15), "Light it gives off, 0 to 15"),
                field(DataSettings.HARDNESS, Schema.DECIMAL.range(-1, 100), "How long it takes to break. -1 can't be broken"),
                field(DataSettings.COLLISION, Schema.BOOL, "Whether entities bump into it"),
                field("shape", new Schema.Tuple(List.of(Schema.DECIMAL.range(0, 16), Schema.DECIMAL.range(0, 16), Schema.DECIMAL.range(0, 16),
                        Schema.DECIMAL.range(0, 16), Schema.DECIMAL.range(0, 16), Schema.DECIMAL.range(0, 16))),
                        "The box it fills in pixels, from x1 y1 z1 to x2 y2 z2. Leave unset, or write \"full\", for a full block"),
                field("facing", Schema.BOOL, "Turns to face the player who placed it"),
                field("facing_mode", new Schema.Choice(FACING_MODES), "How facing is chosen. clicked_face faces the side clicked, look faces the player including up and down, horizontal_look faces the player sideways, horizontal_clicked uses the side clicked when it is a side and the player's direction otherwise"),
                field("redstone", Schema.BOOL, "Gives a redstone signal"),
                field("comparator", Schema.BOOL, "Gives a comparator signal"),
                field("random_ticks", Schema.BOOL, "Gets random ticks, like crops"),
                field("render_type", new Schema.Choice(RENDER_TYPES), "How its model is drawn. Cutout for holes, translucent for glass"),
                field("screen", new Schema.Text("id"), "A module screen to open when used"),
                field(DataSettings.THING, Schema.BOOL, "Makes the block a thing, so its slots, ports and controls work. On by itself when the prototype has any of them"),
                field("particles", new Schema.ListOf(particles(), false), "Particles it gives off")), null, defaults);
    }

    private static Schema.Obj particles() {
        DataNode defaults = DataNode.object();
        defaults.put("count", DataNode.of(1L));
        defaults.put("chance", DataNode.of(1.0));
        defaults.put("speed", DataNode.of(0.02));
        return new Schema.Obj("Particles", "", List.of(
                field("type", new Schema.Ref("minecraft:particle_type", false), "A simple particle type"),
                field("count", Schema.INT.range(0, 64), "How many each time"),
                field("chance", Schema.DECIMAL.range(0, 1), "The chance each display tick"),
                field("speed", Schema.DECIMAL, "How fast they move")), null, defaults);
    }

    public static Schema.Obj item() {
        DataNode defaults = DataNode.object();
        defaults.put(DataSettings.STACK, DataNode.of((long) DataSettings.DEFAULT_STACK));
        defaults.put(DataSettings.FILL, DataNode.of(DataSettings.DEFAULT_FILL));
        return new Schema.Obj("Item", "", List.of(
                field("name", Schema.TEXT, "Its name, as text or a translation key"),
                field("description", new Schema.ListOf(Schema.TEXT, false), "Lines shown under the name"),
                field(DataSettings.APPEARANCE, new Schema.Ref("minecraft:item", false), "The item it looks like when it has no model"),
                field(DataSettings.STACK, Schema.INT.range(1, 99), "How many fit in a stack"),
                field(DataSettings.FILL, Schema.BOOL, "For a part, whether a stack grows a layer of the part's height for each item. Use a stack of 1 for items that must not stack"),
                field("tab", new Schema.ListOf(new Schema.Ref("minecraft:creative_mode_tab", false), true), "Creative tabs it shows in")), null, defaults);
    }

    public static Schema.Obj entity() {
        DataNode defaults = DataNode.object();
        defaults.put("type", DataNode.of(DataHostTypes.DEFAULT.toString()));
        defaults.put(DataSettings.WIDTH, DataNode.of(DataSettings.DEFAULT_ENTITY_SIZE));
        defaults.put(DataSettings.HEIGHT, DataNode.of(DataSettings.DEFAULT_ENTITY_SIZE));
        return new Schema.Obj("Entity", "", List.of(
                field("type", new Schema.Choice(ids(DataHostTypes.entityTypes())), "The base entity class. Mods can add their own"),
                field(DataSettings.WIDTH, Schema.DECIMAL.range(0.05, 16), "Width in blocks"),
                field(DataSettings.HEIGHT, Schema.DECIMAL.range(0.05, 16), "Height in blocks"),
                field(DataSettings.APPEARANCE, new Schema.Ref("minecraft:block", false), "A block drawn as the entity")), null, defaults);
    }

    public static Schema.Obj part() {
        DataNode defaults = DataNode.object();
        DataNode size = DataNode.array();
        for (int i = 0; i < 3; i++) {
            size.add(DataNode.of((long) DataSettings.DEFAULT_PART_SIZE));
        }
        defaults.put(DataSettings.SIZE, size);
        return new Schema.Obj("Part", "", List.of(
                field(DataSettings.SIZE, new Schema.Tuple(List.of(Schema.INT.range(1, PartType.MAX_SIZE), Schema.INT.range(1, PartType.MAX_SIZE), Schema.INT.range(1, PartType.MAX_SIZE))), "Width, height and depth in pixels"),
                field(DataSettings.MODEL, new Schema.Text("model"), "A model id. Without a model or pieces the part is drawn as its item, filling its box"),
                field("particles", new Schema.Ref("minecraft:block", false), "The block whose texture it breaks into and is drawn with")), null, defaults);
    }
}
