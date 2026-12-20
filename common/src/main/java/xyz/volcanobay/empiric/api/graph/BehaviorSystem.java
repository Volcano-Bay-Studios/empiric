package xyz.volcanobay.empiric.api.graph;

import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.system.CommandBuffer;
import xyz.volcanobay.empiric.core.system.EmpiricSystem;
import xyz.volcanobay.empiric.core.system.Execute;

/**
 * Runs the server's behavior graphs in parallel, one thing per unit of work. Graph runs only read the world, and
 * every change they make goes to the command buffer and applies on the main thread after the wave. Those changes can
 * queue more runs, so a tick runs up to {@link #MAX_WAVES} waves and leaves the rest for the next tick.
 */
@EmpiricSystem(value = "behavior_graphs", phase = BehaviorSystem.PHASE)
public final class BehaviorSystem {

    public static final String PHASE = "empiric:circuits";
    public static final int MAX_WAVES = 4;

    private static volatile boolean pending;

    @Execute
    public void run(BehaviorModule module, CommandBuffer buffer) {
        module.drain(buffer);
    }

    /**
     * Notes that a behavior module has queued runs.
     */
    static void markPending() {
        pending = true;
    }

    /**
     * True if some behavior module has runs queued for the next wave.
     */
    public static boolean hasPending() {
        return pending;
    }

    /**
     * Runs waves until nothing is queued or the tick's waves are used up. Called once per server tick.
     */
    public static void runWaves() {
        for (int wave = 0; wave < MAX_WAVES && pending; wave++) {
            pending = false;
            EmpiricCore.engine().systems().run(Side.SERVER, PHASE, 1.0 / 20);
        }
    }
}
