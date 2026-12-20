package xyz.volcanobay.empiric.api.graph;

import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.behavior.ClientTickBehavior;
import xyz.volcanobay.empiric.api.behavior.RenderBehavior;
import xyz.volcanobay.empiric.api.event.ThingEvents;
import xyz.volcanobay.empiric.api.module.ThingModuleType;
import xyz.volcanobay.empiric.api.thing.FieldRef;
import xyz.volcanobay.empiric.api.thing.ModuleFields;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.core.data.Data;
import xyz.volcanobay.empiric.core.circuit.CircuitBudget;
import xyz.volcanobay.empiric.core.circuit.CircuitRecord;
import xyz.volcanobay.empiric.core.circuit.CompiledCircuit;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.module.Subscribe;
import xyz.volcanobay.empiric.core.module.SyncedFields;
import xyz.volcanobay.empiric.core.registry.Register;
import xyz.volcanobay.empiric.core.system.CommandBuffer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Runs the behavior graph of a thing. It is attached to every thing whose type has a graph that compiled, and listens to
 * the events that start a run. It also holds what the stateful nodes of the graph remember, by node id. That is saved with
 * the thing and syncs to clients.
 */
public final class BehaviorModule extends Module<Thing> implements ClientTickBehavior, RenderBehavior {

    @Register("behavior_runner")
    public static final ThingModuleType<BehaviorModule> TYPE = ThingModuleType.builder(BehaviorModule.class, BehaviorModule::new)
            .autoAttach(thing -> GraphBehaviors.compiled(thing.type()) != null)
            .build();

    @Data
    public Map<String, String> states = new HashMap<>();

    private record Trigger(int[] seeds, @Nullable String event, boolean tick, @Nullable Prediction prediction, boolean predicting, @Nullable Player actor, @Nullable CircuitRecord data) {

        Trigger(int[] seeds, @Nullable String event, boolean tick, @Nullable Prediction prediction, boolean predicting, @Nullable Player actor) {
            this(seeds, event, tick, prediction, predicting, actor, null);
        }
    }

    private final ArrayDeque<Trigger> queue = new ArrayDeque<>();
    private final ArrayDeque<Trigger> inbox = new ArrayDeque<>();
    private boolean running;
    private @Nullable Trigger current;
    private boolean reapplying;
    private boolean overBudget;
    private @Nullable Prediction prediction;

    /**
     * Runs the whole graph once, so its outputs match the thing's fields as they are now.
     */
    public void start() {
        CompiledCircuit graph = graph();
        if (graph == null) {
            return;
        }
        trigger(new Trigger(graph.all(), null, false, local(), false, null));
    }

    /**
     * Runs an event the way a client does after the player caused it. The run reads and writes {@code prediction}
     * instead of the thing's saved state, so the thing's {@code states} stay as it is. Field outputs are
     * still written to the thing. Meant for tests.
     */
    public void simulate(Prediction prediction, String event) {
        CompiledCircuit graph = graph();
        int[] seeds = graph == null ? null : graph.listening(event);
        if (seeds != null) {
            trigger(new Trigger(seeds, event, false, prediction, true, null));
        }
    }

    /**
     * Ticks the graph the way a client does while it holds guesses. Meant for tests.
     */
    public void simulateTick(Prediction prediction) {
        tick(prediction);
    }

    void synced(Module<?> module, SyncedFields fields) {
        CompiledCircuit graph = graph();
        if (graph == null) {
            return;
        }
        Prediction guesses = local();
        if (module == this) {
            if (guesses != null) {
                guesses.syncedStates(states);
            }
            start();
            return;
        }
        Set<FieldRef> applied = guesses == null ? Set.of() : reconcile(module, fields, guesses);
        for (Object key : graph.watched()) {
            if (key instanceof FieldRef ref && ref.module().equals(module.type().id()) && fields.has(ref.field()) && !applied.contains(ref)) {
                trigger(new Trigger(graph.watching(ref), null, false, guesses, false, currentActor()));
            }
        }
    }

    @Subscribe
    void fieldChanged(ThingEvents.FieldChanged event) {
        CompiledCircuit graph = graph();
        if (graph == null) {
            return;
        }
        int[] seeds = graph.watching(event.ref());
        Prediction guesses;
        boolean predicting;
        boolean ticking = false;
        if (current != null) {
            guesses = current.prediction();
            predicting = current.predicting();
            ticking = current.tick();
        } else {
            guesses = local();
            predicting = guesses != null && !reapplying;
        }
        if (predicting && guesses != null && event.newValue() != null && (current != null || seeds != null)) {
            guesses.guessField(event.ref(), event.oldValue(), event.newValue(), !ticking);
        }
        if (seeds != null) {
            trigger(new Trigger(seeds, null, false, guesses, predicting, currentActor()));
        }
    }

    @Subscribe
    void behaviorEvent(ThingEvents.BehaviorEvent event) {
        receive(event.name(), true, event.player(), event.data());
    }

    @Subscribe
    void enteredRoot(ThingEvents.EnteredRoot event) {
        receive(GraphBehaviors.EQUIPPED, false, null, null);
    }

    @Subscribe
    void leftRoot(ThingEvents.LeftRoot event) {
        receive(GraphBehaviors.UNEQUIPPED, false, null, null);
    }

    @Subscribe
    void portsMoved(ThingEvents.PortsMoved event) {
        receive(GraphBehaviors.MOVED, false, null, null);
    }

    @Subscribe
    void parentChanged(ThingEvents.ParentChanged event) {
        receive(GraphBehaviors.PARENT_CHANGED, false, null, null);
    }

    @Subscribe
    void ticked(ThingEvents.Ticked event) {
        tick();
    }

    void tick() {
        tick(null);
    }

    @Override
    public void clientTick() {
        if (prediction == null || prediction.isEmpty()) {
            return;
        }
        if (!GraphBehaviors.isPrediction()) {
            prediction.clear();
            start();
            return;
        }
        Prediction.Expiry expiry = prediction.expire();
        for (Prediction.Revert revert : expiry.reverts()) {
            Module<?> module = ModuleFields.module(attachment(), revert.ref().module());
            if (module != null) {
                apply(module, revert.ref().field(), revert.value());
            }
        }
        if (expiry.any()) {
            start();
        }
        tick(prediction);
    }

    /**
     * Runs the graph's frame pass once per rendered frame, for nodes that follow the frame, such as lights.
     */
    @Override
    public void render(Context context) {
        if (context.stage() != Stage.AFTER_SKY) {
            return;
        }
        CompiledCircuit graph = graph();
        if (graph != null && graph.hasFramers() && !BehaviorRun.frame(graph, CircuitBudget.standard(), attachment(), prediction)) {
            warnOverBudget();
        }
    }

    private void tick(@Nullable Prediction guesses) {
        CompiledCircuit graph = graph();
        if (graph == null) {
            return;
        }
        int[] listening = graph.listening(GraphBehaviors.TICKED);
        int[] tickers = graph.tickers();
        if (tickers.length == 0 && listening == null) {
            return;
        }
        List<Integer> seeds = new ArrayList<>();
        for (int node : tickers) {
            String key = graph.stateKey(node);
            if (guesses != null && !guesses.hasState(key)) {
                continue;
            }
            String synced = states.get(key);
            String remembered = guesses == null ? synced : guesses.state(key, synced);
            if (graph.evaluator(node).awake(remembered)) {
                seeds.add(node);
            }
        }
        if (listening != null && (guesses == null || !guesses.isEmpty())) {
            for (int node : listening) {
                seeds.add(node);
            }
        }
        if (!seeds.isEmpty()) {
            trigger(new Trigger(seeds.stream().mapToInt(Integer::intValue).toArray(), GraphBehaviors.TICKED, true, guesses, guesses != null, currentActor()));
        }
    }

    private @Nullable Player currentActor() {
        return current == null ? null : current.actor();
    }

    private void receive(String name, boolean byPlayer, @Nullable Player actor, @Nullable CircuitRecord data) {
        CompiledCircuit graph = graph();
        int[] seeds = graph == null ? null : graph.listening(name);
        if (seeds == null) {
            return;
        }
        Prediction guesses;
        boolean predicting;
        if (current != null) {
            guesses = current.prediction();
            predicting = current.predicting();
        } else {
            guesses = local();
            predicting = byPlayer && guesses != null;
        }
        Player runActor = actor;
        if (runActor == null) {
            runActor = currentActor();
        }
        if (runActor == null && byPlayer && attachment().side() == Side.CLIENT) {
            runActor = GraphBehaviors.localActor();
        }
        trigger(new Trigger(seeds, name, false, guesses, predicting, runActor, data));
    }

    private @Nullable Prediction local() {
        if (attachment().side() != Side.CLIENT || !GraphBehaviors.isPrediction()) {
            return null;
        }
        if (prediction == null) {
            prediction = new Prediction(System::currentTimeMillis, GraphBehaviors::latency);
        }
        return prediction;
    }

    private Set<FieldRef> reconcile(Module<?> module, SyncedFields fields, Prediction guesses) {
        Set<FieldRef> applied = new HashSet<>();
        for (FieldRef ref : guesses.guessedFields()) {
            if (!ref.module().equals(module.type().id()) || !fields.has(ref.field())) {
                continue;
            }
            Object held = guesses.syncedField(ref, ModuleFields.read(module, ref.field()));
            if (held != null && apply(module, ref.field(), held)) {
                applied.add(ref);
            }
        }
        return applied;
    }

    private boolean apply(Module<?> module, String field, Object value) {
        reapplying = true;
        try {
            return ModuleFields.write(module, field, value);
        } finally {
            reapplying = false;
        }
    }

    private @Nullable CompiledCircuit graph() {
        return GraphBehaviors.compiled(attachment().type());
    }

    private void trigger(Trigger trigger) {
        if (attachment().side() == Side.SERVER && trigger.prediction() == null && attachment().isLive()) {
            inbox.add(trigger);
            BehaviorSystem.markPending();
            return;
        }
        queue.add(trigger);
        if (running) {
            return;
        }
        running = true;
        // The runs a trigger sets off share one budget, so a graph that keeps triggering itself stops
        CircuitBudget budget = CircuitBudget.standard();
        try {
            while (!queue.isEmpty()) {
                Trigger next = queue.poll();
                CompiledCircuit graph = graph();
                current = next;
                if (graph != null && !BehaviorRun.run(graph, budget, attachment(), next.seeds(), next.event(), next.tick(), next.prediction(), next.predicting(), next.actor(), next.data(), null)) {
                    warnOverBudget();
                    break;
                }
            }
        } finally {
            current = null;
            queue.clear();
            running = false;
        }
    }

    /**
     * Runs what the server queued since the last wave, from {@link BehaviorSystem} on a worker thread. Changes go to the
     * buffer and apply after the wave, when they can queue more runs. A graph with a node that needs the main thread
     * runs from the buffer instead. Runs the budget has no room for wait for the next wave.
     */
    void drain(CommandBuffer buffer) {
        if (inbox.isEmpty()) {
            return;
        }
        CompiledCircuit graph = graph();
        if (graph == null) {
            inbox.clear();
            return;
        }
        if (graph.mainThread()) {
            buffer.run(() -> runQueued(graph, null));
        } else {
            runQueued(graph, buffer::run);
        }
    }

    private void runQueued(CompiledCircuit graph, @Nullable Consumer<Runnable> buffer) {
        CircuitBudget budget = CircuitBudget.standard();
        int count = inbox.size();
        for (int i = 0; i < count && !inbox.isEmpty(); i++) {
            Trigger next = inbox.poll();
            Consumer<Runnable> changes = buffer == null ? null : change -> buffer.accept(() -> during(next, change));
            current = next;
            boolean finished;
            try {
                finished = BehaviorRun.run(graph, budget, attachment(), next.seeds(), next.event(), next.tick(), null, false, next.actor(), next.data(), changes);
            } finally {
                current = null;
            }
            if (!finished) {
                warnOverBudget();
                break;
            }
        }
        if (!inbox.isEmpty()) {
            BehaviorSystem.markPending();
        }
    }

    private void warnOverBudget() {
        if (!overBudget) {
            overBudget = true;
            Empiric.LOGGER.warn("The behavior graph of {} used its whole budget of {} node runs, so the rest of its runs were left", attachment().type().id(), CircuitBudget.DEFAULT_STEPS);
        }
    }

    private void during(Trigger trigger, Runnable change) {
        Trigger saved = current;
        current = trigger;
        try {
            change.run();
        } finally {
            current = saved;
        }
    }
}
