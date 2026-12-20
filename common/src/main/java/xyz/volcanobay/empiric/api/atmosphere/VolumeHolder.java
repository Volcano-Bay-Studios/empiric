package xyz.volcanobay.empiric.api.atmosphere;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.core.module.Module;

/**
 * A module holding a {@link Volume} that simulates on its own. Every tick its solids dissolve, its reactions run and
 * its states change, until a tick changes nothing. Then it settles and stays untouched until its contents, temperature
 * or size change. Implement it on a module and the volume simulation picks it up, on worker threads.
 */
public interface VolumeHolder {

    /**
     * The volume to simulate, or null for none.
     */
    @Nullable
    Volume simulatedVolume();

    /**
     * How well the volume is stirred, from 0 to 1, which speeds up dissolving and reactions.
     */
    default double mixing() {
        return 0;
    }

    /**
     * Whether reactions run on the whole volume. False when they run some other way.
     */
    default boolean reactsInVolume() {
        return true;
    }

    /**
     * Called after the simulation changed the volume. By default it marks the module dirty, so it saves and syncs.
     */
    default void volumeSimulated() {
        if (this instanceof Module<?> module) {
            module.markDirty();
        }
    }
}
