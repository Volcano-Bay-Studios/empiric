package xyz.volcanobay.empiric.system;

import xyz.volcanobay.empiric.api.atmosphere.module.AtmosphereNetwork;
import xyz.volcanobay.empiric.core.system.EmpiricSystem;
import xyz.volcanobay.empiric.core.system.Execute;
import xyz.volcanobay.empiric.core.system.ParallelSafe;
import xyz.volcanobay.empiric.core.system.SystemPhase;

/**
 * Steps every awake room's gas by one tick in the late phase, one room per task in parallel, after
 * {@link RoomFlowSystem#prepare} readied them on the main thread. A room waiting for its field builds it here instead,
 * and gets it next tick.
 */
@ParallelSafe
@EmpiricSystem(value = "room_flow", phase = SystemPhase.LATE)
public final class RoomFlowStepSystem {

    @Execute
    public void step(AtmosphereNetwork room) {
        RoomFlowSystem.step(room);
    }
}
