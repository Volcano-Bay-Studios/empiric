package xyz.volcanobay.empiric.client.studio;

import xyz.volcanobay.empiric.api.client.studio.StudioContext;
import xyz.volcanobay.empiric.api.graph.BehaviorGraphIO;
import xyz.volcanobay.empiric.api.graph.GraphBehaviors;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.bind.Property;
import xyz.volcanobay.empiric.core.circuit.Circuit;
import xyz.volcanobay.empiric.core.ui.graph.NodeGraphView;
import xyz.volcanobay.empiric.core.ui.layout.Align;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.layout.Insets;
import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.DataTreeEditor;
import xyz.volcanobay.empiric.core.ui.widget.Label;

import java.util.ArrayList;
import java.util.List;

final class BehaviorGraphEditor extends Widget {

    private static final int SHOWN_PROBLEMS = 4;
    private static final int FIT_PADDING = 24;
    private static final int FIT_DELAY = 3;

    private final StudioDocument document;
    private final StudioContext context;
    private final List<String> path;
    private final boolean preview;
    private final NodeGraphView graphView;
    private final Label count = new Label("");
    private final Label problemCount = new Label("");
    private final Widget problemStrip = new Widget().layout(FlexLayout.column(1).align(Align.STRETCH));
    private Circuit graph = new Circuit();
    private String unreadable;
    private long seenVersion = -1;
    private long writtenVersion = -1;
    private int fitDelay = FIT_DELAY;
    private String shownProblems = "";

    BehaviorGraphEditor(StudioDocument document, StudioContext context, List<String> path, boolean preview, Runnable expand) {
        this.document = document;
        this.context = context;
        this.path = List.copyOf(path);
        this.preview = preview;
        layout(FlexLayout.column(2).align(Align.STRETCH));
        fill();

        graphView = new NodeGraphView(GraphBehaviors.palette());
        graphView.bind(new Property<>() {
            @Override
            public Circuit get() {
                return graph;
            }

            @Override
            public void set(Circuit value) {
                graph = value;
                write();
            }

            @Override
            public boolean writable() {
                return !preview && document.writable();
            }
        });
        graphView.fill();

        if (!preview) {
            Widget toolbar = new Widget().layout(FlexLayout.row(6).align(Align.CENTER));
            toolbar.padding(Insets.of(2, 1));
            toolbar.add(count);
            toolbar.add(new Widget().width(Length.FILL));
            toolbar.add(problemCount);
            Button fit = new Button("Fit").flat(true).onPress(this::fit);
            fit.hint("Frames every node");
            toolbar.add(fit);
            Button tidy = new Button("Tidy").flat(true).onPress(graphView::tidy);
            tidy.hint("Arranges the nodes in columns");
            toolbar.add(tidy);
            Button frame = new Button("Frame").flat(true).onPress(graphView::addFrame);
            frame.hint("Adds a frame around the selected node, or in the middle of the view. Double click its title to rename it");
            toolbar.add(frame);
            if (expand != null) {
                Button graphPanel = new Button("Graph panel").icon("icon.prototype").flat(true).onPress(expand);
                graphPanel.hint("Shows this graph in the large Graph panel");
                toolbar.add(graphPanel);
            }
            add(toolbar);
        }
        add(graphView);
        if (!preview) {
            problemStrip.padding(Insets.of(4, 1));
            add(problemStrip);
        }
        problemCount.textColor("error");
        load();
    }

    static StudioContext contextOf(Widget widget) {
        for (Widget at = widget; at != null; at = at.parent()) {
            if (at instanceof BehaviorGraphEditor editor) {
                return editor.context;
            }
        }
        return null;
    }

    @Override
    protected void tick() {
        if (document.version != seenVersion) {
            if (document.version != writtenVersion) {
                load();
            }
            seenVersion = document.version;
            refreshInfo();
        }
        if (fitDelay > 0 && graphView.width() > 0 && !graph.nodes.isEmpty()) {
            fitDelay--;
            if (fitDelay == 0) {
                fit();
            }
        }
    }

    private void load() {
        DataNode node = DataNode.at(document.content(), path);
        unreadable = null;
        try {
            graph = BehaviorGraphIO.read(node);
        } catch (RuntimeException e) {
            graph = new Circuit();
            unreadable = e.getMessage() == null ? "The graph can't be read" : e.getMessage();
        }
        seenVersion = document.version;
        if (preview) {
            fitDelay = FIT_DELAY;
        }
        refreshInfo();
    }

    private void write() {
        if (preview || !document.writable() || unreadable != null) {
            return;
        }
        DataNode existing = DataNode.at(document.content(), path);
        DataNode next = existing != null && existing.isObject() ? existing.copy() : DataNode.object();
        DataNode written = BehaviorGraphIO.write(graph);
        next.remove("nodes");
        next.remove("links");
        next.put("nodes", written.get("nodes") == null ? DataNode.array() : written.get("nodes"));
        next.put("links", written.get("links") == null ? DataNode.array() : written.get("links"));
        document.set(path, next);
        writtenVersion = document.version;
    }

    private void refreshInfo() {
        count.setValue(graph.nodes.size() + (graph.nodes.size() == 1 ? " node" : " nodes"));
        List<String> problems = new ArrayList<>();
        if (unreadable != null) {
            problems.add(unreadable);
        } else {
            GraphBehaviors.compile(graph, problems);
        }
        problemCount.setValue(problems.isEmpty() ? "" : problems.size() + (problems.size() == 1 ? " problem" : " problems"));
        String key = String.join("\n", problems);
        if (key.equals(shownProblems)) {
            return;
        }
        shownProblems = key;
        problemStrip.clear();
        for (int i = 0; i < problems.size() && i < SHOWN_PROBLEMS; i++) {
            problemStrip.add(new Label(problems.get(i)).textColor("error").wrap(true));
        }
        if (problems.size() > SHOWN_PROBLEMS) {
            problemStrip.add(new Label("and " + (problems.size() - SHOWN_PROBLEMS) + " more").textColor("text_dim"));
        }
    }

    private void fit() {
        float[] rects = graphView.obstacles();
        if (rects.length == 0 || graphView.width() <= 0 || graphView.height() <= 0) {
            graphView.view(0, 0, 1);
            return;
        }
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        for (int i = 0; i + 3 < rects.length; i += 4) {
            minX = Math.min(minX, rects[i]);
            minY = Math.min(minY, rects[i + 1]);
            maxX = Math.max(maxX, rects[i] + rects[i + 2]);
            maxY = Math.max(maxY, rects[i + 1] + rects[i + 3]);
        }
        float zoom = Math.min(graphView.width() / (maxX - minX + FIT_PADDING * 2), graphView.height() / (maxY - minY + FIT_PADDING * 2));
        graphView.view((minX + maxX) / 2, (minY + maxY) / 2, Math.min(1, zoom));
    }
}
