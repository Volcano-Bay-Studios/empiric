package xyz.volcanobay.empiric.api.atmosphere.flow;

import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.ApiStatus;
import xyz.volcanobay.empiric.api.attachment.LevelAttachment;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.system.JetSystem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds the wind the jets of a level made this tick and the jets that ran.
 */
public class JetsModule extends Module<LevelAttachment> {

    private Map<Entity, JetSystem.Gust> gusts = new HashMap<>();
    private final List<JetSystem.Placement> placements = new ArrayList<>();

    @ApiStatus.Internal
    public Map<Entity, JetSystem.Gust> gusts() {
        return gusts;
    }

    @ApiStatus.Internal
    public Map<Entity, JetSystem.Gust> takeGusts() {
        Map<Entity, JetSystem.Gust> taken = gusts;
        gusts = new HashMap<>();
        return taken;
    }

    @ApiStatus.Internal
    public List<JetSystem.Placement> placements() {
        return placements;
    }

    @ApiStatus.Internal
    public void clear() {
        gusts.clear();
        placements.clear();
    }

    @Override
    protected void onDetach() {
        clear();
    }
}
