package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.data.value.DataObject;
import xyz.volcanobay.empiric.core.sound.fx.EffectRouting;
import xyz.volcanobay.empiric.core.sound.fx.Effects;
import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.ui.UiPoint;
import xyz.volcanobay.empiric.core.circuit.CircuitLink;
import xyz.volcanobay.empiric.core.circuit.CircuitNode;
import xyz.volcanobay.empiric.core.ui.graph.GraphNodeType;
import xyz.volcanobay.empiric.core.ui.graph.GraphPalette;
import xyz.volcanobay.empiric.core.circuit.CircuitPort;
import xyz.volcanobay.empiric.core.circuit.Circuit;
import xyz.volcanobay.empiric.core.ui.graph.NodeGraphView;
import xyz.volcanobay.empiric.core.ui.graph.NodeWidget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * One track's effects on the shared node editor. Wires between nodes are the audio path, so a track can split into
 * parallel paths and merge them again.
 */
final class EffectGraphView extends NodeGraphView {

    private static final String KIND = "audio";
    private static final String IN = "empiric:track_in";
    private static final String OUT = "empiric:track_out";
    private static final String PORTS = "ports";
    private static final int COLUMN = 125;
    private static final int ROW = 52;
    private static final int NODE_WIDTH = 95;
    private static GraphPalette shared;

    private final EffectChainEditor editor;
    private final Map<Integer, MusicSong.Effect> byNode = new HashMap<>();
    private List<Integer> order = new ArrayList<>();
    private String shownTrack;
    private List<MusicSong.Effect> shown = List.of();
    private boolean loading;
    private boolean fitPending;
    private int inNode;
    private int outNode;

    EffectGraphView(EffectChainEditor editor) {
        super(effectPalette());
        this.editor = editor;
        nodeStyle(new SoundGraphStyle(this::isOff));
        onSelect(node -> {
            if (node != null && order.contains(node.id)) {
                editor.select(order.indexOf(node.id));
            }
        });
    }

    private static GraphPalette effectPalette() {
        if (shared != null) {
            return shared;
        }
        Function<CircuitNode, List<CircuitPort>> ports = node -> {
            int count = (int) node.number(PORTS, 1);
            List<CircuitPort> list = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                list.add(new CircuitPort("in" + i, i == 0 ? "in" : "+", KIND));
            }
            return list;
        };
        shared = GraphPalette.register("empiric:effect_graph");
        shared.add(GraphNodeType.of(IN).title("Notes").category("Graph").output("out", KIND));
        shared.add(GraphNodeType.of(OUT).title("Output").category("Graph").dynamicInputs(KIND, ports));
        for (Effects.EffectType type : Effects.types()) {
            shared.add(GraphNodeType.of(type.id()).title(type.title()).category("Effects").width(NODE_WIDTH)
                    .dynamicInputs(KIND, ports).output("out", KIND));
        }
        return shared;
    }

    private boolean isOff(int node) {
        MusicSong.Effect effect = byNode.get(node);
        return effect != null && !effect.enabled();
    }

    /** Shows a track's effects, keeping the layout if only their settings changed. */
    void show(MusicSong.Track track) {
        String id = track == null ? null : track.id();
        List<MusicSong.Effect> effects = track == null ? List.of() : track.effects();
        if (id != null && id.equals(shownTrack) && sameWiring(shown, effects) && order.size() == effects.size()) {
            for (int i = 0; i < effects.size(); i++) {
                byNode.put(order.get(i), effects.get(i));
            }
            shown = effects;
            return;
        }
        shownTrack = id;
        shown = effects;
        rebuild(effects);
    }

    private static boolean sameWiring(List<MusicSong.Effect> a, List<MusicSong.Effect> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            MusicSong.Effect first = a.get(i);
            MusicSong.Effect second = b.get(i);
            if (!first.type().equals(second.type()) || !first.inputs().equals(second.inputs()) || first.toOutput() != second.toOutput()) {
                return false;
            }
        }
        return true;
    }

    private void rebuild(List<MusicSong.Effect> effects) {
        loading = true;
        Circuit graph = new Circuit();
        byNode.clear();
        order = new ArrayList<>();
        int[][] inputs = EffectRouting.inputs(effects);
        boolean[] outputs = EffectRouting.outputs(effects);
        int[] depth = new int[effects.size()];
        int deepest = 0;
        Map<Integer, Integer> perColumn = new HashMap<>();
        for (int i = 0; i < effects.size(); i++) {
            int column = 1;
            for (int input : inputs[i]) {
                if (input >= 0) {
                    column = Math.max(column, depth[input] + 1);
                }
            }
            depth[i] = column;
            deepest = Math.max(deepest, column);
            perColumn.merge(column, 1, Integer::sum);
        }
        CircuitNode in = graph.add(IN, 0, 0);
        CircuitNode out = graph.add(OUT, (deepest + 1) * COLUMN, 0);
        inNode = in.id;
        outNode = out.id;
        Map<Integer, Integer> placed = new HashMap<>();
        for (int i = 0; i < effects.size(); i++) {
            int row = placed.merge(depth[i], 1, Integer::sum) - 1;
            float y = (row - (perColumn.get(depth[i]) - 1) / 2f) * ROW;
            CircuitNode node = graph.add(effects.get(i).type(), depth[i] * COLUMN, y);
            order.add(node.id);
            byNode.put(node.id, effects.get(i));
        }
        int[] used = new int[effects.size()];
        int outPorts = 0;
        for (int i = 0; i < effects.size(); i++) {
            for (int input : inputs[i]) {
                int from = input == EffectRouting.TRACK ? in.id : order.get(input);
                graph.node(order.get(i)).set(PORTS, (double) (used[i] + 2));
                graph.connect(from, "out", order.get(i), "in" + used[i]);
                used[i]++;
            }
            if (outputs[i]) {
                out.set(PORTS, (double) (outPorts + 2));
                graph.connect(order.get(i), "out", out.id, "in" + outPorts);
                outPorts++;
            }
        }
        if (effects.isEmpty()) {
            graph.connect(in.id, "out", out.id, "in0");
            out.set(PORTS, 2.0);
        }
        setValue(graph);
        syncWidgets();
        loading = false;
        fitPending = true;
    }

    @Override
    protected boolean allowsAnchors() {
        return false;
    }

    @Override
    public void commit() {
        if (loading) {
            super.commit();
            return;
        }
        insertDryPath();
        updatePorts();
        super.commit();
        List<MusicSong.Effect> next = read();
        if (!next.equals(shown)) {
            shown = next;
            editor.graphEdited(next);
        }
    }

    private void insertDryPath() {
        Circuit graph = graph();
        if (order.isEmpty() && byNode.isEmpty() && graph.nodes.size() == 2) {
            return;
        }
        CircuitLink direct = null;
        for (CircuitLink link : graph.links) {
            if (link.from == inNode && link.to == outNode) {
                direct = link;
            }
        }
        if (direct == null) {
            return;
        }
        String input = direct.input;
        graph.disconnect(direct);
        CircuitNode in = graph.node(inNode);
        CircuitNode out = graph.node(outNode);
        CircuitNode dry = graph.add("empiric:gain", (in.x + out.x) / 2, in.y + ROW * 1.5f);
        graph.connect(in.id, "out", dry.id, "in0");
        graph.connect(dry.id, "out", out.id, input);
    }

    private void updatePorts() {
        Circuit graph = graph();
        for (CircuitNode node : graph.nodes) {
            if (node.id == inNode) {
                continue;
            }
            int highest = -1;
            for (CircuitLink link : graph.links) {
                if (link.to == node.id) {
                    highest = Math.max(highest, Integer.parseInt(link.input.substring(2)));
                }
            }
            node.set(PORTS, (double) (highest + 2));
        }
    }

    private List<MusicSong.Effect> read() {
        Circuit graph = graph();
        List<CircuitNode> pending = new ArrayList<>();
        for (CircuitNode node : graph.nodes) {
            if (node.id != inNode && node.id != outNode) {
                pending.add(node);
            }
        }
        pending.sort(Comparator.<CircuitNode>comparingDouble(node -> node.x).thenComparingInt(node -> node.id));
        List<CircuitNode> sorted = new ArrayList<>();
        while (!pending.isEmpty()) {
            CircuitNode ready = null;
            for (CircuitNode node : pending) {
                if (feedersPlaced(graph, node, pending)) {
                    ready = node;
                    break;
                }
            }
            if (ready == null) {
                ready = pending.getFirst();
            }
            pending.remove(ready);
            sorted.add(ready);
        }
        List<Integer> nextOrder = new ArrayList<>();
        for (CircuitNode node : sorted) {
            nextOrder.add(node.id);
        }
        List<MusicSong.Effect> result = new ArrayList<>();
        for (CircuitNode node : sorted) {
            List<CircuitLink> into = new ArrayList<>();
            boolean toOutput = false;
            for (CircuitLink link : graph.links) {
                if (link.to == node.id) {
                    into.add(link);
                }
                toOutput |= link.from == node.id && link.to == outNode;
            }
            into.sort(Comparator.comparingInt(link -> Integer.parseInt(link.input.substring(2))));
            List<Integer> inputs = new ArrayList<>();
            for (CircuitLink link : into) {
                inputs.add(link.from == inNode ? EffectRouting.TRACK : nextOrder.indexOf(link.from));
            }
            if (inputs.isEmpty()) {
                inputs.add(EffectRouting.NONE);
            }
            MusicSong.Effect effect = byNode.get(node.id);
            if (effect == null) {
                effect = new MusicSong.Effect(node.type, true, DataObject.EMPTY);
                byNode.put(node.id, effect);
            }
            result.add(effect.withRouting(List.copyOf(inputs), toOutput));
        }
        order = nextOrder;
        byNode.keySet().retainAll(order);
        List<MusicSong.Effect> simple = simplified(result);
        for (int i = 0; i < order.size(); i++) {
            byNode.put(order.get(i), simple.get(i));
        }
        return List.copyOf(simple);
    }

    private boolean feedersPlaced(Circuit graph, CircuitNode node, List<CircuitNode> pending) {
        for (CircuitLink link : graph.links) {
            if (link.to != node.id) {
                continue;
            }
            for (CircuitNode other : pending) {
                if (other.id == link.from) {
                    return false;
                }
            }
        }
        return true;
    }

    private static List<MusicSong.Effect> simplified(List<MusicSong.Effect> effects) {
        for (int i = 0; i < effects.size(); i++) {
            MusicSong.Effect effect = effects.get(i);
            int expected = i == 0 ? EffectRouting.TRACK : i - 1;
            if (effect.inputs().size() != 1 || effect.inputs().getFirst() != expected || effect.toOutput() != (i == effects.size() - 1)) {
                return effects;
            }
        }
        List<MusicSong.Effect> chain = new ArrayList<>();
        for (MusicSong.Effect effect : effects) {
            chain.add(effect.withRouting(List.of(), false));
        }
        return chain;
    }

    /** Highlights an effect's node. */
    void highlight(int index) {
        if (index >= 0 && index < order.size()) {
            CircuitNode current = selectedNode();
            if (current == null || current.id != order.get(index)) {
                select(order.get(index));
            }
        }
    }

    /** Wires one effect's output into another, for a split or merge. */
    void connectEffects(int from, int to) {
        Circuit graph = graph();
        int target = order.get(to);
        int port = 0;
        for (CircuitLink link : graph.links) {
            if (link.to == target) {
                port = Math.max(port, Integer.parseInt(link.input.substring(2)) + 1);
            }
        }
        graph.node(target).set(PORTS, (double) (port + 2));
        graph.connect(from < 0 ? inNode : order.get(from), "out", target, "in" + port);
        commit();
    }

    /** Wires one effect's output to the track's output as well. */
    void connectToOutput(int from) {
        Circuit graph = graph();
        int port = 0;
        for (CircuitLink link : graph.links) {
            if (link.to == outNode) {
                port = Math.max(port, Integer.parseInt(link.input.substring(2)) + 1);
            }
        }
        graph.node(outNode).set(PORTS, (double) (port + 2));
        graph.connect(order.get(from), "out", outNode, "in" + port);
        commit();
    }

    double nodeCenterX(int index) {
        NodeWidget widget = nodeWidget(order.get(index));
        return panX() + (widget.x() + widget.width() / 2.0) * zoom();
    }

    UiPoint nodeOutput(int index) {
        NodeWidget widget = nodeWidget(order.get(index));
        UiPoint port = widget.portPoint(widget.type().outputs().getFirst(), false);
        return new UiPoint(panX() + port.x() * zoom(), panY() + port.y() * zoom());
    }

    double nodeCenterY(int index) {
        NodeWidget widget = nodeWidget(order.get(index));
        return panY() + (widget.y() + widget.titleHeight() / 2.0) * zoom();
    }

    @Override
    protected void tick() {
        super.tick();
        if (!fitPending || width() <= 0 || height() <= 0) {
            return;
        }
        fitPending = false;
        float minX = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        for (CircuitNode node : graph().nodes) {
            minX = Math.min(minX, node.x);
            maxX = Math.max(maxX, node.x + NODE_WIDTH);
            minY = Math.min(minY, node.y);
            maxY = Math.max(maxY, node.y + ROW);
        }
        float zoomX = (width() - 16f) / Math.max(1, maxX - minX);
        float zoomY = (height() - 16f) / Math.max(1, maxY - minY);
        view((minX + maxX) / 2, (minY + maxY) / 2, Math.min(1, Math.min(zoomX, zoomY)));
    }
}
