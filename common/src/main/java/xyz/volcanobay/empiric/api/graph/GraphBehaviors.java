package xyz.volcanobay.empiric.api.graph;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4dc;
import xyz.volcanobay.empiric.api.attachment.TypeAttachment;
import xyz.volcanobay.empiric.api.module.HolderModuleType;
import xyz.volcanobay.empiric.core.circuit.CircuitKinds;
import xyz.volcanobay.empiric.core.circuit.CircuitRecord;
import xyz.volcanobay.empiric.core.data.DataContext;
import xyz.volcanobay.empiric.core.data.Encoding;
import xyz.volcanobay.empiric.core.data.tree.TreeDataBuffer;
import xyz.volcanobay.empiric.core.module.Module;
import xyz.volcanobay.empiric.core.circuit.CircuitCompiler;
import xyz.volcanobay.empiric.core.circuit.CircuitNodes;
import xyz.volcanobay.empiric.core.circuit.NodeTypes;
import xyz.volcanobay.empiric.core.circuit.CompiledCircuit;
import xyz.volcanobay.empiric.core.circuit.NodeEvaluator;
import xyz.volcanobay.empiric.core.circuit.NodeType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.data.GameDataType;
import xyz.volcanobay.empiric.api.event.EmpiricEvents;
import xyz.volcanobay.empiric.api.event.ThingEvents;
import xyz.volcanobay.empiric.api.action.Actions;
import xyz.volcanobay.empiric.api.part.PartModules;
import xyz.volcanobay.empiric.api.part.PartType;
import xyz.volcanobay.empiric.api.prototype.ModuleChecks;
import xyz.volcanobay.empiric.api.thing.Thing;
import xyz.volcanobay.empiric.api.thing.Things;
import xyz.volcanobay.empiric.core.EmpiricCore;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.entry.DataEntry;
import xyz.volcanobay.empiric.core.entry.DataEntrySystem;
import xyz.volcanobay.empiric.core.module.ModuleEvents;
import xyz.volcanobay.empiric.core.module.Side;
import xyz.volcanobay.empiric.core.registry.Register;
import xyz.volcanobay.empiric.core.ui.graph.GraphNodeType;
import xyz.volcanobay.empiric.core.ui.graph.GraphPalette;
import xyz.volcanobay.empiric.core.circuit.Circuit;
import xyz.volcanobay.empiric.studio.GraphSuggestions;
import xyz.volcanobay.empiric.studio.StudioSystem;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Behavior graphs make things dynamic from data. A prototype gives its things a graph with the {@code empiric:behavior}
 * type module, inline or as a reference to a file in {@code data/<namespace>/behaviors/}:
 * <pre>{@code
 * "modules": {
 *   "empiric:behavior": {
 *     "nodes": [
 *       {"id": 1, "type": "field_in", "values": {"field": "mymod:switch.on"}},
 *       {"id": 2, "type": "not"},
 *       {"id": 3, "type": "field_out", "values": {"field": "empiric:model_state.state"}}
 *     ],
 *     "links": [
 *       {"from": 1, "output": "value", "to": 2, "input": "in"},
 *       {"from": 2, "output": "out", "to": 3, "input": "in"}
 *     ]
 *   }
 * }
 * }</pre>
 * or {@code "empiric:behavior": {"ref": "mymod:flashlight"}}.
 *
 * <p>The graph is compiled once for each type, and a graph with a problem doesn't run at all. A thing with a graph gets a
 * runner module, and a state module too if the graph has stateful nodes. A run starts when a field a field_in node reads
 * changes through {@code ModuleFields}, when an event_in node's event fires, and on ticks for graphs with timers. The
 * server runs graphs and syncs the fields they write. Clients run the same graph when synced fields change and only
 * predict, so their field_out nodes set local values, and they leave memory nodes to the server. Besides the events
 * above, a thing gets {@link #PARENT_CHANGED} when it moves to another parent or slot, and a thing in a block gets
 * {@link #PLACED}, {@link #NEIGHBOR_CHANGED} and {@link #REDSTONE} when the block is placed, a neighbor changes or its
 * redstone signal changes. A run that a player started, through a use, action or control, knows that player as its actor.
 *
 * <p>The node types, their ports and their settings are described by {@link #palette()}. Nodes read a setting named like
 * an unlinked input as that input's value. Value kinds are {@code bool}, {@code number}, {@code text} and {@code pulse}.
 */
public final class GraphBehaviors {

    public static final String EQUIPPED = "equipped";
    public static final String UNEQUIPPED = "unequipped";
    public static final String MOVED = "moved";
    public static final String TICKED = "ticked";
    public static final String PARENT_CHANGED = "parent_changed";
    public static final String PLACED = "placed";
    public static final String NEIGHBOR_CHANGED = "neighbor_changed";
    public static final String REDSTONE = "redstone";
    /**
     * A {@link Vec3} value, such as a velocity or an offset.
     */
    public static final String VECTOR = "vector";
    /**
     * A {@link Matrix4dc} value, a position and rotation in the world. Nodes make new frames and never change one.
     */
    public static final String FRAME = "frame";
    /**
     * A {@link Thing} value, valid for one run. Nodes take null as none and do nothing with it.
     */
    public static final String THING = "thing";
    /**
     * A live {@link Module} value, such as a thing's module handed to another graph or thing.
     */
    public static final String MODULE = "module";
    /**
     * An {@link Entity} value, such as the player who started a run or what a projectile hit.
     */
    public static final String ENTITY = "entity";
    public static final String PALETTE_ID = "empiric:behavior";
    public static final String SUBSCRIBER = "empiric:behaviors";
    public static final List<String> EVENTS = List.of(EQUIPPED, UNEQUIPPED, MOVED, TICKED, PARENT_CHANGED, PLACED, NEIGHBOR_CHANGED, REDSTONE);

    /**
     * Graphs that type modules name with {@code "ref"}, from {@code data/<namespace>/behaviors/}.
     */
    public static final GameDataType<Circuit> BEHAVIORS = GameDataType.builder(Empiric.id("behaviors"), Circuit.class, Circuit::new).build();

    @Register("behavior")
    public static final HolderModuleType<BehaviorGraphModule, TypeAttachment, Object> GRAPH_MODULE = HolderModuleType.TYPE.builder(BehaviorGraphModule.class, BehaviorGraphModule::new).build();

    private static final Map<String, CompiledCircuit> FILES = new ConcurrentHashMap<>();
    private static int nodeTypeCount = -1;
    private static volatile int generation;
    private static GraphPalette palette;
    private static volatile boolean prediction = true;
    private static volatile IntSupplier latency = () -> 0;
    private static volatile Supplier<@Nullable Player> localActor = () -> null;

    private GraphBehaviors() {
    }

    /**
     * Adds Empiric's value kinds to circuits. Runs before any {@code @Nodes} class is read.
     */
    public static void registerKinds() {
        CircuitKinds.register(VECTOR, Vec3.class, Vec3.ZERO);
        CircuitKinds.register(FRAME, Matrix4dc.class, null);
        CircuitKinds.register(THING, Thing.class, null);
        CircuitKinds.register(MODULE, Module.class, null);
        CircuitKinds.register(ENTITY, Entity.class, null);
    }

    public static void registerData(DataEntrySystem data) {
        data.register(BEHAVIORS);
        BEHAVIORS.onReload(GraphBehaviors::reloaded);
        StudioSystem.check(BEHAVIORS, (id, node) -> check(node));
    }

    /**
     * @return The name of the event Empiric fires after the control with that id changed a value
     */
    public static String controlEvent(String id) {
        return "control:" + id;
    }

    /**
     * @return The name of the event Empiric fires when the action with that id runs, see
     * {@link xyz.volcanobay.empiric.api.action.Actions}
     */
    public static String actionEvent(String id) {
        return "action:" + id;
    }

    /**
     * Fires a named event on a thing. Its graph runs the event_in nodes that name it, and {@link ThingEvents.BehaviorEvent}
     * goes to the thing's modules. Mods use names like {@code "action:toggle"}. Call it on the thread that owns the thing.
     * Firing on a client only predicts and sends nothing to the server.
     */
    public static void fire(Thing thing, String event) {
        fire(thing, event, null);
    }

    /**
     * Fires a named event as {@link #fire(Thing, String)} does, with the player who caused it. Graph nodes can read the
     * player as {@link GraphNodeRun#actor}.
     */
    public static void fire(Thing thing, String event, @Nullable Player player) {
        fire(thing, event, player, null);
    }

    /**
     * Fires a named event as {@link #fire(Thing, String, Player)} does, carrying a record that event_in nodes give as
     * their data output.
     */
    public static void fire(Thing thing, String event, @Nullable Player player, @Nullable CircuitRecord data) {
        EmpiricEvents.raise(thing, new ThingEvents.BehaviorEvent(thing, event, player, data));
    }

    /**
     * @return Whether the thing's type has a behavior graph that compiled
     */
    public static boolean hasGraph(Thing thing) {
        return compiled(thing.type()) != null;
    }

    /**
     * Turns client prediction on or off. It is on by default. With it off a client only shows what the server synced.
     */
    public static void setPrediction(boolean enabled) {
        prediction = enabled;
    }

    public static boolean isPrediction() {
        return prediction;
    }

    /**
     * Sets where the client reads its round trip time to the server, in milliseconds. A prediction is held for about
     * twice that, at least 250 ms and at most 1500 ms.
     */
    public static void setLatency(IntSupplier source) {
        latency = source;
    }

    static int latency() {
        return latency.getAsInt();
    }

    /**
     * Sets where a client finds the player that its own controls and uses act as. Events a client raises with no player
     * given use it as their actor.
     */
    public static void setLocalActor(Supplier<@Nullable Player> source) {
        localActor = source;
    }

    static @Nullable Player localActor() {
        return localActor.get();
    }

    // Studio's check of an unsaved behaviors file, which reads it and compiles it as a reload would
    private static List<String> check(DataNode node) {
        List<String> problems = new ArrayList<>();
        try {
            compile(BehaviorGraphIO.read(node), problems);
        } catch (RuntimeException e) {
            return List.of("nodes: " + e.getMessage());
        }
        List<String> lines = new ArrayList<>();
        for (String problem : problems) {
            lines.add("nodes: " + problem);
        }
        return lines;
    }

    public static void bootstrap() {
        ModuleChecks.register(GRAPH_MODULE.id(), GraphBehaviors::checkModule);
        GraphSuggestions.eventSource(PartModules.CONTROLS.id(), GraphBehaviors::controlEvents);
        Actions.bootstrap();
        EmpiricCore.modules().subscribe(SUBSCRIBER, BehaviorModule.TYPE);
        EmpiricCore.modules().listen(ModuleEvents.SYNCED, (module, fields) -> {
            if (module.attachment() instanceof Thing thing && thing.side() == Side.CLIENT) {
                BehaviorModule runner = BehaviorModule.TYPE.get(thing);
                if (runner != null) {
                    runner.synced(module, fields);
                }
            }
        });
    }

    /**
     * The node types a behavior graph can hold. Built-in nodes are added the first time this is asked for. Loops are
     * allowed, because {@link #compile} checks them itself and only accepts loops that go through a memory node.
     */
    public static synchronized GraphPalette palette() {
        if (palette == null) {
            GraphPalette existing = GraphPalette.get(PALETTE_ID);
            GraphPalette created = existing != null ? existing : GraphPalette.register(PALETTE_ID);
            created.allowCycles(true);
            palette = created;
            BuiltInNodes.register(created);
        }
        addNodeTypes(palette);
        return palette;
    }

    private static void addNodeTypes(GraphPalette into) {
        if (nodeTypeCount == NodeTypes.all().size()) {
            return;
        }
        for (NodeType type : NodeTypes.all()) {
            if (into.type(type.id()) == null) {
                String category = NodeTypes.category(type.id());
                into.add(GraphNodeType.of(type).category(category.isEmpty() ? "Nodes" : category));
            }
        }
        nodeTypeCount = NodeTypes.all().size();
        generation++;
    }

    /**
     * @return Whether the graph has to run on ticks, because it has a timer or listens for {@link #TICKED}
     */
    public static boolean ticks(CompiledCircuit graph) {
        return graph.tickers().length > 0 || graph.listening(TICKED) != null;
    }

    /**
     * The node type a graph node names, or null.
     */
    static @Nullable NodeType nodeType(String id) {
        GraphNodeType type = palette().type(id);
        return type == null ? null : type.node();
    }

    /**
     * The behavior files {@code call} nodes run.
     */
    static final CircuitNodes.Library FILES_LIBRARY = new CircuitNodes.Library() {
        @Override
        public @Nullable Circuit source(String id) {
            return BEHAVIORS.get(id);
        }

        @Override
        public @Nullable CompiledCircuit compiled(String id) {
            Circuit source = source(id);
            if (source == null) {
                return null;
            }
            CompiledCircuit cached = FILES.get(id);
            if (cached == null) {
                cached = compile(source, new ArrayList<>());
                if (cached != null) {
                    FILES.put(id, cached);
                }
            }
            return cached;
        }
    };

    /**
     * Adds a node type that needs its own evaluator, such as one with state or settings, to {@link #palette()}. Nodes
     * that only compute or act are simpler as {@code @Node} methods.
     */
    public static void register(GraphNodeType type, GraphEvaluator evaluator) {
        palette().add(type);
        type.node().evaluator(evaluator);
        generation++;
    }

    static int generation() {
        return generation;
    }

    /**
     * Checks a graph and sorts it for running. It reports bad node types and settings, links to missing or mismatched
     * ports, field references that don't name a usable field of a thing module, and loops that don't go through a
     * latch, flip or delay.
     *
     * @param problems Gets a line for each problem
     * @return The compiled graph, or null if there were problems
     */
    public static @Nullable CompiledCircuit compile(Circuit graph, List<String> problems) {
        return CircuitCompiler.compile(graph, GraphBehaviors::nodeType, problems);
    }

    /**
     * Compiles the graph a type module holds or names.
     */
    public static @Nullable CompiledCircuit compile(BehaviorGraphModule graphModule, List<String> problems) {
        Circuit graph = graphModule.graph();
        if (graph == null) {
            problems.add("no behavior graph named " + graphModule.ref);
            return null;
        }
        return compile(graph, problems);
    }

    /**
     * @return The compiled graph of the type's {@code empiric:behavior} type module, or null if it has none or it has problems
     */
    public static @Nullable CompiledCircuit compiled(PartType type) {
        BehaviorGraphModule graphModule = GRAPH_MODULE.get(type);
        return graphModule == null ? null : graphModule.compiled();
    }

    private static void checkModule(DataNode node, List<String> lines) {
        try {
            BehaviorGraphModule graphModule = new BehaviorGraphModule();
            DataContext context = EmpiricCore.specs().context(Encoding.KEYED).with(DataContext.PROBLEMS, lines);
            EmpiricCore.specs().objectSpec(BehaviorGraphModule.class).update(TreeDataBuffer.reader(node), graphModule, context);
            compile(graphModule, lines);
        } catch (RuntimeException e) {
            lines.add(e.getMessage());
        }
    }

    private static List<String> controlEvents(DataNode node) {
        List<String> names = new ArrayList<>();
        DataNode list = node.isObject() ? node.get("controls") : null;
        if (list == null || !list.isArray()) {
            return names;
        }
        for (DataNode control : list.elements()) {
            String id = control.isObject() ? control.getString("id", "") : "";
            if (!id.isEmpty()) {
                names.add(controlEvent(id));
            }
        }
        return names;
    }

    /**
     * Runs a new thing's graph once, on the server, after its modules were attached.
     */
    public static void started(Thing thing) {
        BehaviorModule runner = BehaviorModule.TYPE.get(thing);
        if (runner != null) {
            runner.start();
        }
    }

    private static void reloaded() {
        generation++;
        FILES.clear();
        Things.invalidateViews();
        for (DataEntry<Circuit> entry : BEHAVIORS.entries()) {
            List<String> lines = new ArrayList<>();
            compile(entry.value(), lines);
            if (!lines.isEmpty()) {
                lines.forEach(line -> Empiric.LOGGER.warn("Problem in behavior {}, {}", entry.id(), line));
            }
        }
    }
}
