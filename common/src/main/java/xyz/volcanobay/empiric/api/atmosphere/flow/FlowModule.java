package xyz.volcanobay.empiric.api.atmosphere.flow;

import org.jetbrains.annotations.ApiStatus;
import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.api.attachment.LevelAttachment;
import xyz.volcanobay.empiric.api.oct.OctPos;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.system.OutdoorWakeSystem;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Holds the awake rooms and the outdoor wakes of a level. Both are dropped when it detaches.
 */
public class FlowModule extends Module<LevelAttachment> {

    private final Set<AtmosphereNetwork> awake = new LinkedHashSet<>();
    private final List<OutdoorWake> wakes = new ArrayList<>();
    private List<List<RoomField>> breaches = new ArrayList<>();
    private List<OctPos> requests = new ArrayList<>();

    @ApiStatus.Internal
    public Set<AtmosphereNetwork> awake() {
        return awake;
    }

    @ApiStatus.Internal
    public List<OutdoorWake> wakes() {
        return wakes;
    }

    @ApiStatus.Internal
    public List<List<RoomField>> breaches() {
        return breaches;
    }

    @ApiStatus.Internal
    public List<List<RoomField>> takeBreaches() {
        List<List<RoomField>> taken = breaches;
        breaches = new ArrayList<>();
        return taken;
    }

    @ApiStatus.Internal
    public List<OctPos> requests() {
        return requests;
    }

    @ApiStatus.Internal
    public List<OctPos> takeRequests() {
        List<OctPos> taken = requests;
        requests = new ArrayList<>();
        return taken;
    }

    @Override
    protected void onDetach() {
        for (AtmosphereNetwork room : awake) {
            room.setFlowField(null);
        }
        awake.clear();
        OutdoorWakeSystem.forget(wakes);
        wakes.clear();
        breaches.clear();
        requests.clear();
    }
}
