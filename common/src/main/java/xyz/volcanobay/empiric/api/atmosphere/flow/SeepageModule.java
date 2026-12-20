package xyz.volcanobay.empiric.api.atmosphere.flow;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.attachment.LevelAttachment;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.system.SeepageSystem;

/**
 * Holds the seepage paths cached for a level.
 */
public class SeepageModule extends Module<LevelAttachment> {

    private SeepageSystem.Paths paths;

    @ApiStatus.Internal
    @Nullable
    public SeepageSystem.Paths paths() {
        return paths;
    }

    @ApiStatus.Internal
    public void setPaths(@Nullable SeepageSystem.Paths paths) {
        this.paths = paths;
    }

    @Override
    protected void onDetach() {
        paths = null;
    }
}
