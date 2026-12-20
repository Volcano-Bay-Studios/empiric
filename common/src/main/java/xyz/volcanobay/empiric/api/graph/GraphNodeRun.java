package xyz.volcanobay.empiric.api.graph;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.core.circuit.CircuitRecord;
import xyz.volcanobay.empiric.core.circuit.NodeRun;

/**
 * What a behavior node sees while it runs: the circuit run plus the thing it runs on and who started it.
 */
public interface GraphNodeRun extends NodeRun {

    Thing thing();

    /**
     * The player who started the run, through a use, an action or a control, or null.
     */
    @Nullable Player actor();

    /**
     * What the event that started the run carries, or null.
     */
    @Nullable CircuitRecord eventData();

    /**
     * Where the thing is, or the origin if it isn't in a level.
     */
    Vec3 position();

    /**
     * True on the server. Clients only predict, so nodes with effects do nothing there.
     */
    boolean isServer();

    /**
     * Fires a named event on the thing, as {@link GraphBehaviors#fire} does, once the run's changes apply.
     */
    void fire(String event);
}
