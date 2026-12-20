package xyz.volcanobay.empiric.api.graph;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.circuit.CircuitBudget;
import xyz.volcanobay.empiric.core.circuit.CircuitNode;
import xyz.volcanobay.empiric.core.circuit.CircuitRecord;
import xyz.volcanobay.empiric.core.circuit.CircuitRun;
import xyz.volcanobay.empiric.core.circuit.CompiledCircuit;
import xyz.volcanobay.empiric.core.module.Side;

import java.util.function.Consumer;

/**
 * One run of a thing's behavior graph. On the server its changes go to {@code apply}, which queues them for the main
 * thread when the run is part of a parallel wave. Clients predict, keeping guessed state in a {@link Prediction}.
 */
final class BehaviorRun extends CircuitRun implements GraphNodeRun {

    private final Thing thing;
    private final boolean server;
    private final @Nullable BehaviorModule module;
    private final @Nullable Player actor;
    private final @Nullable Prediction prediction;
    private final boolean predicting;
    private final @Nullable Consumer<Runnable> changes;
    private final @Nullable CircuitRecord data;

    private BehaviorRun(CompiledCircuit graph, CircuitBudget budget, Thing thing, @Nullable String event, boolean tick, @Nullable Prediction prediction, boolean predicting, @Nullable Player actor, @Nullable CircuitRecord data, @Nullable Consumer<Runnable> changes) {
        super(graph, budget, event, tick);
        this.thing = thing;
        this.server = thing.side() == Side.SERVER && prediction == null;
        this.module = BehaviorModule.TYPE.get(thing);
        this.actor = actor;
        this.prediction = prediction;
        this.predicting = predicting;
        this.data = data;
        this.changes = changes;
    }

    private BehaviorRun(CompiledCircuit inner, BehaviorRun caller, String statePrefix) {
        super(inner, caller, statePrefix);
        this.thing = caller.thing;
        this.server = caller.server;
        this.module = caller.module;
        this.actor = caller.actor;
        this.prediction = caller.prediction;
        this.predicting = caller.predicting;
        this.data = caller.data;
        this.changes = caller.changes;
    }

    /**
     * Runs the graph from the seeds.
     *
     * @param changes Where changes go, or null to apply them at once
     * @return false if the budget ran out
     */
    static boolean run(CompiledCircuit graph, CircuitBudget budget, Thing thing, int[] seeds, @Nullable String event, boolean tick, @Nullable Prediction prediction, boolean predicting, @Nullable Player actor, @Nullable CircuitRecord data, @Nullable Consumer<Runnable> changes) {
        return new BehaviorRun(graph, budget, thing, event, tick, prediction, predicting, actor, data, changes).run(seeds);
    }

    /**
     * Runs the graph's frame pass on a client, reading guesses from {@code prediction} if there is one.
     *
     * @return false if the budget ran out
     */
    static boolean frame(CompiledCircuit graph, CircuitBudget budget, Thing thing, @Nullable Prediction prediction) {
        return new BehaviorRun(graph, budget, thing, null, false, prediction, false, null, null, null).runFrame();
    }

    @Override
    protected CircuitRun inner(CompiledCircuit inner, String statePrefix) {
        return new BehaviorRun(inner, this, statePrefix);
    }

    @Override
    protected @Nullable String storedState(String key) {
        String synced = module == null ? null : module.states.get(key);
        return prediction == null ? synced : prediction.state(key, synced);
    }

    @Override
    protected void storeState(String key, @Nullable String value) {
        if (prediction != null) {
            if (predicting) {
                prediction.guessState(key, value, !isTick());
            }
            return;
        }
        if (!server || module == null) {
            return;
        }
        if (value == null) {
            module.states.remove(key);
        } else {
            module.states.put(key, value);
        }
    }

    @Override
    protected void apply(Runnable change) {
        if (changes == null) {
            change.run();
        } else {
            changes.accept(change);
        }
    }

    @Override
    protected void failed(CircuitNode node, RuntimeException e) {
        EmpiricCore.modules().reportError("Behavior node " + node.id + " (" + node.type + ") failed on " + thing.type().id(), e);
    }

    @Override
    public Thing thing() {
        return thing;
    }

    @Override
    public @Nullable Player actor() {
        return actor;
    }

    @Override
    public @Nullable CircuitRecord eventData() {
        return data;
    }

    @Override
    public Vec3 position() {
        Vec3 position = thing.position();
        return position == null ? Vec3.ZERO : position;
    }

    @Override
    public boolean isServer() {
        return server;
    }

    @Override
    public void fire(String event) {
        later(() -> GraphBehaviors.fire(thing, event, actor));
    }
}
