package xyz.volcanobay.empiric.content.replay;

import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;

/**
 * Builds the value of a runtime registry entry from its {@link ReplayEntry#data()}. The same kind runs on the server
 * and on every client that joins, so it must build an equal value from the same data on both sides.
 */
public interface ReplayKind<T> {

    ResourceKey<? extends Registry<T>> registry();

    /**
     * Makes the value. Called while the registry is open for writing, so values with intrusive holders (blocks, items,
     * entity types) can be constructed here.
     */
    T create(ReplayEntry entry);

    /**
     * Brings a value that is already registered up to date with this entry's data, when the data changed since it was
     * made. A block that changes its state properties goes through {@link RegistryReplay#restructure}. Does nothing by
     * default.
     *
     * @return whether the value changed
     */
    default boolean update(T value, ReplayEntry entry) {
        return false;
    }
}
