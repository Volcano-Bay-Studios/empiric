package xyz.volcanobay.empiric.api.content;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import xyz.volcanobay.empiric.Empiric;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The base types a prototype's block or entity can be built as, picked with {@code "type"} in its {@code host.block}
 * or {@code host.entity} section. Other mods add their own, for behaviour data can't describe, by registering them
 * from their {@code EmpiricPlugin} or anywhere else that runs before registries fill. A client that joins a server
 * with data blocks from a mod it lacks needs that mod's types, or it can't join.
 */
public final class DataHostTypes {

    public static final ResourceLocation DEFAULT = Empiric.id("default");

    private static final Map<ResourceLocation, Function<DataSettings, ? extends DataBlock>> BLOCKS = new LinkedHashMap<>();
    private static final Map<ResourceLocation, EntityType.EntityFactory<? extends DataEntity>> ENTITIES = new LinkedHashMap<>();

    static {
        block(DEFAULT, DataBlock::new);
        entity(DEFAULT, DataEntity::new);
    }

    private DataHostTypes() {
    }

    /**
     * Adds a block type. The factory must pass the settings on to {@link DataBlock}'s constructor.
     */
    public static synchronized void block(ResourceLocation id, Function<DataSettings, ? extends DataBlock> factory) {
        BLOCKS.put(id, factory);
    }

    public static synchronized void entity(ResourceLocation id, EntityType.EntityFactory<? extends DataEntity> factory) {
        ENTITIES.put(id, factory);
    }

    /**
     * The ids of every block type, the default first.
     */
    public static synchronized List<ResourceLocation> blockTypes() {
        return List.copyOf(BLOCKS.keySet());
    }

    /**
     * The ids of every entity type, the default first.
     */
    public static synchronized List<ResourceLocation> entityTypes() {
        return List.copyOf(ENTITIES.keySet());
    }

    /**
     * The block type, or null if no mod registered it.
     */
    public static synchronized Function<DataSettings, ? extends DataBlock> block(ResourceLocation id) {
        return BLOCKS.get(id);
    }

    /**
     * The entity type, or null if no mod registered it.
     */
    public static synchronized EntityType.EntityFactory<? extends DataEntity> entity(ResourceLocation id) {
        return ENTITIES.get(id);
    }
}
