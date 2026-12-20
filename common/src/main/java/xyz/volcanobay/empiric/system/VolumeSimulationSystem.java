package xyz.volcanobay.empiric.system;

import xyz.volcanobay.empiric.api.atmosphere.Volume;
import xyz.volcanobay.empiric.api.atmosphere.VolumeHolder;
import xyz.volcanobay.empiric.api.chemistry.sim.VolumeSimulation;
import xyz.volcanobay.empiric.core.system.DeltaTime;
import xyz.volcanobay.empiric.core.system.EmpiricSystem;
import xyz.volcanobay.empiric.core.system.Execute;
import xyz.volcanobay.empiric.core.system.SystemPhase;

import java.util.concurrent.atomic.LongAdder;

/**
 * Simulates every {@link VolumeHolder}'s volume each tick, in parallel, and lets a volume settle once a step changes
 * nothing. A settled volume wakes on its next change.
 */
@EmpiricSystem(value = "volume_simulation", phase = SystemPhase.LATE)
public final class VolumeSimulationSystem {

    private static final LongAdder SIMULATED = new LongAdder();
    private static final LongAdder CHANGED = new LongAdder();
    private static final LongAdder SETTLED = new LongAdder();
    private static Stats last = new Stats(0, 0, 0);

    @Execute
    public void simulate(VolumeHolder holder, @DeltaTime double dt) {
        Volume volume = holder.simulatedVolume();
        if (volume == null) {
            return;
        }
        if (volume.isReservoir() || volume.isSettled()) {
            SETTLED.increment();
            return;
        }
        SIMULATED.increment();
        int before = volume.version();
        VolumeSimulation.step(volume, holder.mixing(), dt, holder.reactsInVolume());
        if (volume.version() != before) {
            CHANGED.increment();
            holder.volumeSimulated();
        } else {
            volume.settle();
        }
    }

    /**
     * Closes the tick's counts. Main thread, after the late phase.
     */
    public static void endTick() {
        last = new Stats(SIMULATED.sumThenReset(), CHANGED.sumThenReset(), SETTLED.sumThenReset());
    }

    /**
     * What the last tick did.
     */
    public static Stats lastTick() {
        return last;
    }

    /**
     * @param simulated Volumes stepped
     * @param changed   Of those, the ones the step changed
     * @param settled   Volumes skipped because nothing changed them since they settled
     */
    public record Stats(long simulated, long changed, long settled) {
    }
}
