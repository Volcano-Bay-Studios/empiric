package xyz.volcanobay.empiric.client.editor.sound;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import xyz.volcanobay.empiric.api.sound.EmpiricSounds;
import xyz.volcanobay.empiric.core.data.DataException;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.sound.SoundDefinition;
import xyz.volcanobay.empiric.core.sound.SoundEngine;
import xyz.volcanobay.empiric.core.sound.SoundFormat;
import xyz.volcanobay.empiric.core.sound.SoundGraph;
import xyz.volcanobay.empiric.core.sound.SoundInput;
import xyz.volcanobay.empiric.core.sound.SoundNodeType;
import xyz.volcanobay.empiric.core.sound.SoundVoice;
import xyz.volcanobay.empiric.core.sound.editor.SoundEditHistory;
import xyz.volcanobay.empiric.core.sound.editor.SoundGraphDocument;
import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.UiCanvas;
import xyz.volcanobay.empiric.core.ui.UiRoot;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.circuit.CircuitNode;
import xyz.volcanobay.empiric.core.ui.graph.GraphPalette;
import xyz.volcanobay.empiric.core.ui.graph.NodeGraphView;
import xyz.volcanobay.empiric.core.ui.graph.NodeWidget;
import xyz.volcanobay.empiric.core.ui.layout.Align;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.layout.Insets;
import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.DockSpace;
import xyz.volcanobay.empiric.core.ui.widget.Dropdown;
import xyz.volcanobay.empiric.core.ui.widget.Label;
import xyz.volcanobay.empiric.core.ui.widget.NumberField;
import xyz.volcanobay.empiric.core.ui.widget.Panel;
import xyz.volcanobay.empiric.core.ui.widget.ScrollPanel;
import xyz.volcanobay.empiric.core.ui.widget.Slider;
import xyz.volcanobay.empiric.core.ui.widget.Splitter;
import xyz.volcanobay.empiric.core.ui.widget.TextArea;
import xyz.volcanobay.empiric.data.JsonNodes;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Edits one sound definition with its node graph, a slider per input, a waveform of the current draft and a live audition.
 * Changes are picked up every tick, so the waveform and any playing audition follow the graph.
 */
public final class SoundEditorView extends Panel implements EditorActions {

    /** The node palette the editor offers. */
    public static final GraphPalette PALETTE = SoundGraphDocument.createPalette("empiric:sound_editor", EmpiricSounds.NODES, EmpiricSounds.DEFINITIONS::source);

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final int SCOPE_SAMPLES = 96000;
    private static final int SIDE_WIDTH = 170;
    private static final int FIT_MARGIN = 24;
    private static final float MAX_FIT_ZOOM = 1.5f;
    private static final int KEY_F = 70;
    private static final int MAX_SCOPE_SAMPLES = 60 * SoundFormat.SAMPLE_RATE;
    private static final int SCOPE_CHUNK = SoundFormat.SAMPLE_RATE / 2;
    private static final int KEY_L = 76;
    private static final int KEY_N = 78;
    private static final int KEY_R = 82;
    private static final int KEY_Y = 89;
    private static final int KEY_Z = 90;
    private static final int HISTORY_LIMIT = 100;
    private static final int EDIT_MERGE_TICKS = 10;

    private final SoundEditorEnvironment environment;
    private final Map<String, Float> values = new LinkedHashMap<>();
    private final NodeGraphView graphView = new NodeGraphView(PALETTE);
    private final SoundWaveform waveform = new SoundWaveform();
    private final Label status = new Label();
    private final ScrollPanel inputs = new ScrollPanel();
    private final Panel settings = new Panel();
    private final Widget settingsForm = new Widget();
    private final Button settingsApply = new Button("Apply JSON", this::applySettings);
    private final Label settingsTitle = new Label();
    private final TextArea settingsText = new TextArea();
    private final NumberField tailField = new NumberField(0).step(0.05).range(0, 30);
    private final NumberField holdField = new NumberField(1).step(0.05).range(0, 30);
    private final TransportButton playButton = new TransportButton(TransportButton.Icon.PLAY, this::togglePlay);
    private final TransportButton loopButton = new TransportButton(TransportButton.Icon.LOOP, this::toggleLoop);
    private final Label timeLabel = new Label("0.000 s");
    private final Dropdown<String> picker;
    private SoundGraphDocument document;
    private SoundDefinition definition;
    private DataNode signature;
    private DataNode savedSignature;
    private String id = "";
    private String inputLayout = "";
    private String problem;
    private String message = "";
    private String pendingOpen;
    private CircuitNode selected;
    private boolean scopeDirty;
    private boolean closeWarned;
    private boolean revertWarned;
    private boolean fitPending;
    private SoundEngine scopeEngine;
    private final SoundEditHistory<SoundGraphDocument.Snapshot> history = new SoundEditHistory<>(HISTORY_LIMIT);
    private final Dropdown<String> lodPicker = new Dropdown<>(String.class, List.of(""));
    private static final String SEPARATE = "separate";
    private static final String LEGATO = "legato";
    private final Dropdown<String> notesPicker = new Dropdown<>(String.class, List.of(SEPARATE, LEGATO));
    private final NumberField lodDistanceField = new NumberField(0).compact().step(4).range(0, 1024);
    private SoundGraphDocument.Snapshot stableState;
    private SoundGraphDocument.Snapshot latestState;
    private int editTicks;
    private boolean syncingFields;
    private CircuitNode settingsPending;
    private final Widget sidePanel;
    private final Widget toolbarRow;
    private Runnable onPlay;
    private final Widget transportRow;
    private boolean looping;
    private boolean loopArmed;
    private long seed = 1;

    public SoundEditorView(SoundEditorEnvironment environment) {
        this.environment = environment;
        style("panel", "panel_border");
        fill();
        padding(Insets.of(4));
        layout(FlexLayout.column(3).align(Align.STRETCH));

        picker = new Dropdown<>(String.class, new ArrayList<>(EmpiricSounds.DEFINITIONS.definitions().keySet()));
        picker.width(Length.px(170));
        picker.onChange(this::picked);
        toolbarRow = add(toolbar());

        Widget middle = new Widget();
        middle.fill();
        middle.layout(FlexLayout.row(3).align(Align.STRETCH));
        sidePanel = side();
        middle.add(sidePanel);
        middle.add(new Splitter(sidePanel, true).limits(120, 520).keeping(graphView, 220));
        graphView.fill();
        graphView.nodeStyle(new SoundGraphStyle());
        graphView.onSelect(this::showSettings);
        middle.add(graphView);
        add(middle);

        add(Splitter.stacked(waveform, false).limits(40, 2000).keeping(middle, 120));
        transportRow = add(transport());
        waveform.height(Length.px(72));
        waveform.head(environment::position);
        waveform.onSeek(this::seek);
        waveform.hint("Click to move the playhead. Wheel zooms, Shift+wheel, a sideways swipe or right drag scrolls (Home resets)");
        add(waveform);
    }

    /** Moves this editor's views into panels of a shared workspace, where this widget keeps running them. */
    public void dockInto(DockSpace dock) {
        clear();
        Widget graphPage = new Widget();
        graphPage.fill();
        graphPage.layout(FlexLayout.column(3).align(Align.STRETCH));
        graphPage.add(toolbarRow);
        graphPage.add(graphView);
        Widget wavePage = new Widget();
        wavePage.fill();
        wavePage.layout(FlexLayout.column(3).align(Align.STRETCH));
        wavePage.add(transportRow);
        waveform.height(Length.FILL);
        wavePage.add(waveform);
        sidePanel.width(Length.FILL);
        sidePanel.height(Length.FILL);
        dock.panel("sound_graph", "Sound graph", graphPage);
        dock.panel("sound_wave", "Waveform", wavePage);
        dock.panel("sound_inputs", "Sound inputs", sidePanel);
        dock.addController(this);
    }

    /** Sets what runs just before a sound starts playing. */
    void onPlay(Runnable action) {
        onPlay = action;
    }

    private Widget toolbar() {
        Widget toolbar = new Widget();
        toolbar.layout(FlexLayout.row(3).align(Align.CENTER));
        toolbar.add(picker);
        toolbar.add(folderButton(this::openFolder).hint("Open the folder this sound is saved in"));
        toolbar.add(new Button("New seed", this::nextSeed).hint("Roll new randomness for this draft (N)"));
        toolbar.add(new Button("Fit", this::requestFit).hint("Frame the whole graph (F)"));
        toolbar.add(spacer());
        toolbar.add(new Button("Apply", this::apply).hint("Use this draft in game until the next reload, without saving (Ctrl+Enter)"));
        toolbar.add(new Button("Revert", this::revert).hint("Throw away changes since the last load (Ctrl+R)"));
        toolbar.add(spacer());
        toolbar.add(new Label("Tail").textColor("text_dim"));
        tailField.width(Length.px(70));
        tailField.hint("Seconds the sound keeps playing after it is released");
        tailField.onChange(value -> {
            if (document != null) {
                document.setTail(value);
            }
        });
        toolbar.add(tailField);
        toolbar.add(new Label("Hold").textColor("text_dim"));
        holdField.width(Length.px(60));
        holdField.hint("Seconds the preview holds the note before releasing it. 0 holds it until you press stop");
        holdField.onChange(value -> scopeDirty = true);
        toolbar.add(holdField);
        return toolbar;
    }

    private Widget transport() {
        Widget row = new Widget();
        row.layout(FlexLayout.row(3).align(Align.CENTER));
        row.add(new TransportButton(TransportButton.Icon.RESTART, this::replay).hint("Play from the start (Enter)"));
        row.add(playButton.hint("Play, pause or resume (Space)"));
        row.add(new TransportButton(TransportButton.Icon.STOP, this::stop).hint("Stop (X)"));
        row.add(loopButton.hint("Repeat the part of the sound in view (L)"));
        row.add(spacer());
        timeLabel.width(Length.px(52));
        row.add(timeLabel);
        status.textColor("text_dim");
        status.width(Length.fill(1));
        row.add(status);
        row.add(new Button("Fit wave", waveform::fit).hint("Show the whole audible sound (Home)"));
        return row;
    }

    private static Widget spacer() {
        Widget spacer = new Widget();
        spacer.width(Length.px(6));
        return spacer;
    }

    private Widget soundBox() {
        Panel box = new Panel().style("field", "panel_border");
        box.padding(Insets.of(4));
        box.layout(FlexLayout.column(3).align(Align.STRETCH));
        box.add(heading("Distance detail"));
        lodPicker.labels(value -> value.isEmpty() ? "None" : value);
        lodPicker.hint("A cheaper sound to play far from the listener");
        lodPicker.onChange(value -> {
            if (!syncingFields && document != null) {
                document.setLod(value);
            }
        });
        box.add(lodPicker);
        Widget distance = new Widget();
        distance.layout(FlexLayout.row(3).align(Align.CENTER));
        Label distanceLabel = new Label("From blocks").textColor("text_dim");
        distanceLabel.width(Length.fill(1));
        distance.add(distanceLabel);
        lodDistanceField.width(Length.px(62));
        lodDistanceField.hint("How far away the cheaper sound takes over");
        lodDistanceField.onChange(value -> {
            if (!syncingFields && document != null) {
                document.setLodDistance(value);
            }
        });
        distance.add(lodDistanceField);
        box.add(distance);
        box.add(heading("Overlapping notes"));
        notesPicker.labels(value -> value.equals(LEGATO) ? "Slur into one" : "Play separately");
        notesPicker.hint("Whether a note that overlaps the one before it in music carries it on, like a violin slur");
        notesPicker.onChange(value -> {
            if (!syncingFields && document != null) {
                document.setLegato(value.equals(LEGATO));
            }
        });
        box.add(notesPicker);
        box.add(heading("Export"));
        Widget exports = new Widget();
        exports.layout(FlexLayout.row(3).align(Align.CENTER));
        Button datapack = new Button("Datapack", () -> export(false));
        datapack.width(Length.fill(1));
        exports.add(datapack.hint("Write this sound and what it uses into a datapack folder"));
        Button resources = new Button("Resources", () -> export(true));
        resources.width(Length.fill(1));
        exports.add(resources.hint("Write this sound, what it uses and its recordings into a resource pack folder"));
        box.add(exports);
        return box;
    }

    private void syncSoundFields() {
        syncingFields = true;
        List<String> choices = new ArrayList<>();
        choices.add("");
        for (String other : EmpiricSounds.DEFINITIONS.definitions().keySet()) {
            if (!other.equals(id)) {
                choices.add(other);
            }
        }
        if (!document.lod().isEmpty() && !choices.contains(document.lod())) {
            choices.add(document.lod());
        }
        lodPicker.options(choices);
        lodPicker.setValue(document.lod());
        lodDistanceField.setValue(document.lodDistance());
        tailField.setValue(document.tail());
        notesPicker.setValue(document.legato() ? LEGATO : SEPARATE);
        syncingFields = false;
    }

    private static Label heading(String text) {
        return new Label(text).textColor("accent");
    }

    private Widget side() {
        Widget side = new Widget();
        side.width(Length.px(SIDE_WIDTH));
        side.layout(FlexLayout.column(3).align(Align.STRETCH));
        Panel inputsBox = new Panel().style("field", "panel_border");
        inputsBox.fill();
        inputsBox.padding(Insets.of(4));
        inputsBox.layout(FlexLayout.column(3).align(Align.STRETCH));
        inputsBox.add(heading("Inputs"));
        inputs.fill();
        inputs.content().layout(FlexLayout.column(3).align(Align.STRETCH));
        inputsBox.add(inputs);
        side.add(inputsBox);
        side.add(soundBox());
        settings.style("field", "panel_border");
        settings.padding(Insets.of(4));
        settings.layout(FlexLayout.column(3).align(Align.STRETCH));
        settingsTitle.textColor("accent");
        settings.add(settingsTitle);
        settingsForm.layout(FlexLayout.column(2).align(Align.STRETCH));
        settings.add(settingsForm);
        settingsText.rows(6);
        settings.add(settingsText);
        settings.add(settingsApply.hint("Use this JSON for the node's list settings"));
        settings.visible(false);
        side.add(settings);
        return side;
    }

    /**
     * Opens a definition, or an empty draft if the id has none.
     *
     * @return false if the definition can't be edited in the graph
     */
    public boolean open(String newId) {
        SoundDefinition loaded = EmpiricSounds.DEFINITIONS.definition(newId);
        SoundGraph source = loaded != null ? loaded.graph() : EmpiricSounds.DEFINITIONS.get(newId);
        if (source == null) {
            source = SoundGraph.DEFAULT;
        }
        SoundGraphDocument opened;
        try {
            opened = SoundGraphDocument.of(source, EmpiricSounds.NODES, EmpiricSounds.DEFINITIONS::source);
        } catch (DataException e) {
            message = "Can't open " + newId + ": " + e.getMessage();
            updateStatus();
            return false;
        }
        loopArmed = false;
        environment.stop();
        waveform.reset();
        id = newId;
        document = opened;
        pendingOpen = null;
        closeWarned = false;
        revertWarned = false;
        selected = null;
        values.clear();
        inputLayout = "";
        signature = null;
        message = loaded == null && source == SoundGraph.DEFAULT ? "New sound, it saves to " + environment.savePath(newId) : "";
        graphView.setValue(document.graph());
        syncSoundFields();
        settings.visible(false);
        settingsForm.clear();
        fitPending = true;
        picker.setValue(newId);
        savedSignature = signatureOf(document.toGraph());
        refresh();
        history.clear();
        stableState = document.snapshot();
        latestState = stableState;
        editTicks = 0;
        return true;
    }

    /** Opens a sound, or warns first if the open one has unsaved changes. Asking again discards them. */
    public void requestOpen(String choice) {
        picked(choice);
    }

    private void openFolder() {
        try {
            environment.openFolder(id);
        } catch (RuntimeException e) {
            message = "Couldn't open the folder: " + e.getMessage();
            updateStatus();
        }
    }

    static TransportButton folderButton(Runnable open) {
        return new TransportButton(TransportButton.Icon.FOLDER, open);
    }

    private void picked(String choice) {
        if (choice == null || choice.equals(id)) {
            return;
        }
        if (isDirty() && !choice.equals(pendingOpen)) {
            pendingOpen = choice;
            message = id + " has unsaved changes. Pick " + choice + " again to discard them.";
            picker.setValue(id);
            updateStatus();
            return;
        }
        open(choice);
    }

    private static DataNode signatureOf(SoundGraph graph) {
        DataNode result = DataNode.object();
        result.put("inputs", graph.inputs().node().copy());
        result.put("nodes", graph.nodes().node().copy());
        result.put("output", DataNode.of(graph.output()));
        result.put("tail", DataNode.of(graph.tail()));
        result.put("lod", DataNode.of(graph.lod()));
        result.put("lod_distance", DataNode.of(graph.lodDistance()));
        result.put("legato", DataNode.of(graph.legato()));
        return result;
    }

    @Override
    protected void tick() {
        if (document != null) {
            refresh();
        }
        if (fitPending) {
            fitGraph();
        }
        trackHistory();
        if (settingsPending != null) {
            CircuitNode pending = settingsPending;
            settingsPending = null;
            showSettings(pending);
        }
        boolean sounding = environment.isPlaying() && !environment.isPaused();
        playButton.icon(sounding ? TransportButton.Icon.PAUSE : TransportButton.Icon.PLAY);
        long position = environment.position();
        timeLabel.setValue(String.format(Locale.ROOT, "%.3f s", (position < 0 ? waveform.cursor() : position) / (double) SoundFormat.SAMPLE_RATE));
    }

    /**
     * Handles an editor keybind. Save and apply work everywhere, and the rest are left alone while typing in a field
     * or using a popup.
     *
     * @return true if the key was used
     */
    public boolean shortcut(int key, int modifiers) {
        boolean control = Keys.control(modifiers);
        boolean enter = key == Keys.ENTER || key == Keys.KEYPAD_ENTER;
        if (control && key == Keys.S) {
            save();
            return true;
        }
        if (control && enter) {
            apply();
            return true;
        }
        UiRoot root = root();
        if (root == null || picker.isOpen() || !root.popups().isEmpty()) {
            return false;
        }
        Widget focused = root.focused();
        if (focused != null && focused.capturesKeyboard()) {
            return false;
        }
        if (control) {
            if (key == KEY_R) {
                revert();
                return true;
            }
            if (key == KEY_Y || key == KEY_Z && Keys.shift(modifiers)) {
                redo();
                return true;
            }
            if (key == KEY_Z) {
                undo();
                return true;
            }
            return false;
        }
        if (key == Keys.SPACE) {
            togglePlay();
            return true;
        }
        if (enter && !(focused instanceof Button)) {
            replay();
            return true;
        }
        if (key == Keys.X) {
            stop();
            return true;
        }
        if (key == KEY_L) {
            toggleLoop();
            return true;
        }
        if (key == Keys.HOME) {
            waveform.fit();
            return true;
        }
        if (key == KEY_F) {
            requestFit();
            return true;
        }
        if (key == KEY_N) {
            nextSeed();
            return true;
        }
        return false;
    }

    /** The waveform view. */
    public SoundWaveform waveform() {
        return waveform;
    }

    private void trackHistory() {
        if (document == null || fitPending || stableState == null) {
            return;
        }
        SoundGraphDocument.Snapshot now = document.snapshot();
        if (!now.sameAs(latestState)) {
            if (editTicks == 0) {
                history.record(stableState);
            }
            latestState = now;
            editTicks = EDIT_MERGE_TICKS;
        } else if (editTicks > 0) {
            editTicks--;
            if (editTicks == 0) {
                stableState = latestState;
            }
        }
    }

    private void settleHistory() {
        SoundGraphDocument.Snapshot now = document.snapshot();
        if (editTicks == 0 && !now.sameAs(stableState)) {
            history.record(stableState);
        }
        stableState = now;
        latestState = now;
        editTicks = 0;
    }

    /** Steps back one edit. @return false if there is nothing to undo */
    public boolean undo() {
        if (document == null) {
            return false;
        }
        settleHistory();
        return restoreState(history.undo(stableState), "Nothing to undo");
    }

    /** Steps forward one undone edit. @return false if there is nothing to redo */
    public boolean redo() {
        if (document == null) {
            return false;
        }
        settleHistory();
        return restoreState(history.redo(stableState), "Nothing to redo");
    }

    private boolean restoreState(SoundGraphDocument.Snapshot state, String nothing) {
        if (state == null) {
            message = nothing;
            updateStatus();
            return false;
        }
        document.restore(state);
        stableState = state;
        latestState = state;
        graphView.commit();
        syncSoundFields();
        showSettings(null);
        message = "";
        refresh();
        updateStatus();
        return true;
    }

    /**
     * Writes the draft and everything it uses into an export pack folder.
     *
     * @param resourcePack true for a resource pack, false for a datapack
     * @return false if it couldn't be written
     */
    public boolean export(boolean resourcePack) {
        if (definition == null) {
            message = "Fix the problem before exporting";
            updateStatus();
            return false;
        }
        SoundGraph draft = definition.graph();
        Function<String, SoundGraph> resolver = other -> other.equals(id) ? draft : EmpiricSounds.DEFINITIONS.source(other);
        SoundGraphDocument.Dependencies needed = SoundGraphDocument.dependencies(draft, resolver);
        Map<String, SoundGraph> graphs = new LinkedHashMap<>();
        graphs.put(id, draft);
        for (String other : needed.graphs()) {
            SoundGraph found = resolver.apply(other);
            if (found != null) {
                graphs.put(other, found);
            }
        }
        try {
            String path = environment.export(graphs, needed.samples(), resourcePack);
            String note = !resourcePack && !needed.samples().isEmpty() ? ". Its recordings need a resource pack" : "";
            message = "Exported " + graphs.size() + " to " + path + note;
            updateStatus();
            return true;
        } catch (IOException | RuntimeException e) {
            message = "Couldn't export: " + e.getMessage();
            updateStatus();
            return false;
        }
    }

    private void requestFit() {
        fitPending = true;
        fitGraph();
    }

    private void fitGraph() {
        if (document == null || graphView.width() <= 0 || graphView.height() <= 0) {
            return;
        }
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        for (CircuitNode node : document.graph().nodes) {
            NodeWidget widget = graphView.nodeWidget(node.id);
            if (widget == null || widget.width() <= 0) {
                return;
            }
            minX = Math.min(minX, widget.x());
            minY = Math.min(minY, widget.y());
            maxX = Math.max(maxX, widget.x() + widget.width());
            maxY = Math.max(maxY, widget.y() + widget.height());
        }
        fitPending = false;
        if (stableState != null && editTicks == 0) {
            stableState = document.snapshot();
            latestState = stableState;
        }
        if (minX > maxX) {
            return;
        }
        float zoomX = (graphView.width() - FIT_MARGIN * 2) / Math.max(1, maxX - minX);
        float zoomY = (graphView.height() - FIT_MARGIN * 2) / Math.max(1, maxY - minY);
        graphView.view((minX + maxX) / 2, (minY + maxY) / 2, Math.min(MAX_FIT_ZOOM, Math.min(zoomX, zoomY)));
    }

    /** Plays the draft, or pauses or resumes it if it is already sounding. */
    public void togglePlay() {
        if (!environment.isPlaying()) {
            play();
            return;
        }
        boolean pausing = !environment.isPaused();
        environment.setPaused(pausing);
        message = pausing ? "Paused" : "";
        updateStatus();
    }

    private void revert() {
        if (isDirty() && !revertWarned) {
            revertWarned = true;
            message = "Unsaved changes. Revert again to discard them.";
            updateStatus();
            return;
        }
        open(id);
    }

    private void refresh() {
        SoundGraph graph;
        try {
            graph = document.toGraph();
        } catch (DataException e) {
            fail(e.getMessage());
            return;
        }
        DataNode current = signatureOf(graph);
        if (current.equals(signature)) {
            if (scopeDirty) {
                renderScope();
            }
            return;
        }
        signature = current;
        closeWarned = false;
        revertWarned = false;
        SoundDefinition compiled;
        try {
            SoundGraph draft = graph;
            compiled = SoundDefinition.compile(draft, EmpiricSounds.NODES, other -> other.equals(id) ? draft : EmpiricSounds.DEFINITIONS.source(other));
        } catch (DataException e) {
            fail(e.getMessage());
            signature = current;
            return;
        }
        boolean wasPlaying = environment.isPlaying();
        boolean restart = wasPlaying && !environment.isPaused();
        definition = compiled;
        problem = null;
        rebuildInputs();
        renderScope();
        if (restart) {
            play();
        } else if (wasPlaying) {
            loopArmed = false;
            environment.stop();
        }
        updateStatus();
    }

    private void fail(String reason) {
        if (!reason.equals(problem)) {
            problem = reason;
            updateStatus();
        }
        if (definition != null) {
            environment.stop();
        }
        definition = null;
        signature = null;
        scopeEngine = null;
        waveform.samples(new float[0]);
    }

    private void rebuildInputs() {
        StringBuilder layout = new StringBuilder();
        for (int i = 0; i < definition.inputCount(); i++) {
            SoundInput input = definition.input(i);
            layout.append(input.name()).append(':').append(input.min()).append(':').append(input.max()).append(':').append(input.unit()).append(';');
        }
        if (layout.toString().equals(inputLayout)) {
            return;
        }
        inputLayout = layout.toString();
        Map<String, Float> kept = new LinkedHashMap<>(values);
        values.clear();
        inputs.content().clear();
        for (int i = 0; i < definition.inputCount(); i++) {
            SoundInput input = definition.input(i);
            Float previous = kept.get(input.name());
            float value = input.clamp(previous == null ? input.defaultValue() : previous);
            values.put(input.name(), value);
            String unit = input.unit().isEmpty() ? "" : " " + input.unit();
            Widget header = new Widget();
            header.layout(FlexLayout.row(3).align(Align.CENTER));
            Label name = new Label(input.name()).textColor("text_dim");
            name.width(Length.fill(1));
            header.add(name);
            Label shown = new Label(String.format(Locale.ROOT, "%.3f%s", value, unit));
            header.add(shown);
            inputs.add(header);
            Slider slider = new Slider(input.min(), input.max(), 0).format(amount -> "");
            slider.height(Length.px(8));
            slider.setValue((double) value);
            slider.onChange(amount -> {
                shown.setValue(String.format(Locale.ROOT, "%.3f%s", amount, unit));
                setInput(input.name(), amount.floatValue());
            });
            inputs.add(slider);
        }
        requestLayout();
    }

    /** Sets an input, which updates the waveform and any playing audition. */
    public void setInput(String name, float value) {
        if (!values.containsKey(name)) {
            return;
        }
        values.put(name, value);
        environment.set(name, value);
        scopeDirty = true;
    }

    private void renderScope() {
        scopeDirty = false;
        if (definition == null) {
            return;
        }
        scopeEngine = new SoundEngine();
        SoundVoice voice = scopeEngine.play(definition, seed, 0);
        for (Map.Entry<String, Float> value : values.entrySet()) {
            scopeEngine.set(voice, value.getKey(), value.getValue(), 0);
        }
        long hold = holdSamples();
        if (hold >= 0) {
            scopeEngine.stop(voice, hold);
        }
        int wanted = (int) Math.min(MAX_SCOPE_SAMPLES, Math.max(SCOPE_SAMPLES, waveform.viewEnd()));
        waveform.samples(scopeEngine.renderOffline(wanted));
    }

    /** How long previews hold the note, or -1 to hold until stopped. Sounds with no envelope can't ring out, so they hold. */
    private long holdSamples() {
        double seconds = holdField.value();
        if (definition == null || !definition.hasEnvelope() || seconds <= 0) {
            return -1;
        }
        return Math.round(seconds * SoundFormat.SAMPLE_RATE);
    }

    /** Sets how many seconds previews hold the note, where 0 holds it until stopped. */
    public void setHold(double seconds) {
        holdField.setValue(seconds);
    }

    private void updateScope() {
        if (scopeEngine == null || !waveform.sounding() || waveform.length() >= MAX_SCOPE_SAMPLES) {
            return;
        }
        long needed = Math.max(waveform.viewEnd(), environment.position()) + SCOPE_CHUNK;
        if (waveform.length() < needed) {
            waveform.append(scopeEngine.renderOffline(SCOPE_CHUNK));
        }
    }

    /** Starts hearing the current draft from the playhead. */
    public void play() {
        playFrom(waveform.cursor());
    }

    /** Moves the playhead to the start and plays. */
    public void replay() {
        waveform.cursor(0);
        play();
    }

    /** Moves the playhead, keeping any audition playing or paused from the new place. */
    public void seek(long sample) {
        waveform.cursor(sample);
        if (environment.isPlaying()) {
            boolean paused = environment.isPaused();
            playFrom(waveform.cursor());
            if (paused) {
                environment.setPaused(true);
            }
        }
    }

    private void playFrom(long start) {
        if (onPlay != null) {
            onPlay.run();
        }
        if (definition == null) {
            message = "Fix the problem before playing";
        } else if (environment.play(definition, seed, values, start, holdSamples())) {
            waveform.follow(!looping);
            loopArmed = true;
            message = "";
        } else {
            message = "Audio is off, so nothing can play";
        }
        updateStatus();
    }

    /** Releases the audition. */
    public void stop() {
        loopArmed = false;
        environment.stop();
    }

    private void toggleLoop() {
        looping = !looping;
        loopButton.active(looping);
        waveform.follow(!looping && environment.isPlaying());
    }

    /** Restarts the audition if looping is on and it has reached the end of the sound. */
    public void updateLoop() {
        if (!looping) {
            loopArmed = environment.isPlaying();
            return;
        }
        if (!loopArmed || environment.isPaused()) {
            return;
        }
        long position = environment.position();
        if (position < waveform.loopStart() || position >= waveform.loopEnd()) {
            playFrom(waveform.loopStart());
        }
    }

    @Override
    protected void draw(UiCanvas canvas, float partialTick) {
        updateScope();
        updateLoop();
        super.draw(canvas, partialTick);
    }

    private void nextSeed() {
        seed++;
        scopeDirty = true;
        if (environment.isPlaying() && !environment.isPaused()) {
            play();
        }
    }

    /** Uses the draft in game until the next reload. */
    public boolean apply() {
        if (definition == null) {
            message = "Fix the problem before applying";
            updateStatus();
            return false;
        }
        EmpiricSounds.DEFINITIONS.override(id, definition.graph());
        message = "Applied until the next reload";
        updateStatus();
        return true;
    }

    /** Writes the definition to its file and applies it. */
    public boolean save() {
        if (definition == null) {
            message = "Fix the problem before saving";
            updateStatus();
            return false;
        }
        try {
            String path = environment.save(id, definition.graph());
            EmpiricSounds.DEFINITIONS.override(id, definition.graph());
            savedSignature = signature;
            message = "Saved to " + path;
            updateStatus();
            return true;
        } catch (IOException e) {
            message = "Couldn't save: " + e.getMessage();
            updateStatus();
            return false;
        }
    }

    private void showSettings(CircuitNode node) {
        selected = node;
        settingsForm.clear();
        if (node != null && document != null && document.isEmbed(node)) {
            showEmbedSettings(node);
            return;
        }
        if (node == null || document == null || !document.hasParams(node)) {
            settings.visible(false);
            requestLayout();
            return;
        }
        SoundNodeType type = EmpiricSounds.NODES.get(node.type);
        DataNode params = document.params(node.id);
        DataNode listSettings = DataNode.object();
        for (String name : type.params()) {
            DataNode value = params.get(name);
            boolean numeric = value != null && value.kind() == DataNode.Kind.NUMBER;
            Double fallback = type.paramDefault(name);
            if (!numeric && fallback == null) {
                if (value != null) {
                    listSettings.put(name, value.copy());
                }
                continue;
            }
            settingsForm.add(settingRow(node.id, name, numeric ? value.asNumber().doubleValue() : fallback));
        }
        boolean hasList = false;
        for (String param : type.params()) {
            hasList |= type.paramDefault(param) == null;
        }
        settingsTitle.setValue(node.text("name", node.type));
        settingsText.setText(GSON.toJson(JsonNodes.toJson(listSettings)));
        settingsText.visible(hasList);
        settingsApply.visible(hasList);
        settings.visible(true);
        requestLayout();
    }

    private void showEmbedSettings(CircuitNode node) {
        List<String> choices = new ArrayList<>();
        choices.add("");
        for (String other : EmpiricSounds.DEFINITIONS.definitions().keySet()) {
            if (!other.equals(id)) {
                choices.add(other);
            }
        }
        String current = document.embedGraph(node);
        if (!choices.contains(current)) {
            choices.add(current);
        }
        Dropdown<String> chooser = new Dropdown<>(String.class, choices);
        chooser.labels(value -> value.isEmpty() ? "Choose a sound" : value);
        chooser.setValue(current);
        chooser.onChange(value -> {
            document.setEmbedGraph(node, value);
            settingsPending = node;
        });
        settingsForm.add(chooser);
        for (String input : document.embedInputNames(node)) {
            if (document.graph().linkInto(node.id, input) != null) {
                continue;
            }
            Widget row = new Widget();
            row.layout(FlexLayout.row(3).align(Align.CENTER));
            Label label = new Label(input).textColor("text_dim");
            label.width(Length.fill(1));
            row.add(label);
            NumberField field = new NumberField(document.embedValue(node, input)).compact().step(0.01);
            field.width(Length.px(62));
            field.onChange(value -> document.setEmbedValue(node, input, value));
            row.add(field);
            settingsForm.add(row);
        }
        settingsTitle.setValue(node.text("name", "Sound"));
        settingsText.visible(false);
        settingsApply.visible(false);
        settings.visible(true);
        requestLayout();
    }

    private Widget settingRow(int node, String name, double value) {
        Widget row = new Widget();
        row.layout(FlexLayout.row(3).align(Align.CENTER));
        Label label = new Label(name.replace('_', ' ')).textColor("text_dim");
        label.width(Length.fill(1));
        row.add(label);
        NumberField field = new NumberField(value).compact().step(Math.abs(value) >= 10 ? 10 : 0.01);
        field.integer(name.equals("count"));
        field.width(Length.px(62));
        field.onChange(amount -> {
            DataNode number = amount == Math.rint(amount) ? DataNode.of(amount.longValue()) : DataNode.of(amount.doubleValue());
            document.params(node).put(name, number);
        });
        row.add(field);
        return row;
    }

    /**
     * Applies the JSON in the settings box to the selected node.
     *
     * @return false if the text isn't a JSON object
     */
    public boolean applySettings() {
        if (selected == null || document == null) {
            return false;
        }
        try {
            DataNode parsed = JsonNodes.toNode(JsonParser.parseString(settingsText.text()));
            if (!parsed.isObject()) {
                message = "Settings must be a JSON object";
                updateStatus();
                return false;
            }
            DataNode merged = document.params(selected.id).copy();
            for (Map.Entry<String, DataNode> entry : parsed.entries().entrySet()) {
                merged.put(entry.getKey(), entry.getValue());
            }
            document.setParams(selected.id, merged);
            message = "";
            refresh();
            showSettings(selected);
            updateStatus();
            return true;
        } catch (JsonParseException e) {
            message = "Settings aren't valid JSON: " + e.getMessage();
            updateStatus();
            return false;
        }
    }

    private void updateStatus() {
        String prefix = id.isEmpty() ? "" : id + (isDirty() ? " * " : "  ");
        String detail = problem != null ? "Problem: " + problem : message;
        status.setValue(prefix + detail);
    }

    /** Whether the draft differs from what was opened or saved. */
    public boolean isDirty() {
        if (document == null) {
            return false;
        }
        if (signature != null) {
            return !signature.equals(savedSignature);
        }
        return problem != null;
    }

    /**
     * Asks to close. With unsaved changes, the first call warns and returns false.
     */
    public boolean confirmClose() {
        if (isDirty() && !closeWarned) {
            closeWarned = true;
            message = "Unsaved changes. Press Escape again to discard them.";
            updateStatus();
            return false;
        }
        return true;
    }

    public SoundGraphDocument document() {
        return document;
    }

    public SoundDefinition definition() {
        return definition;
    }

    public String problem() {
        return problem;
    }

    public String status() {
        return status.text();
    }

    public float waveformPeak() {
        return waveform.peak();
    }

    public List<String> inputNames() {
        return List.copyOf(values.keySet());
    }

    /** Selects a node as a click would, showing its settings. */
    public void selectNode(int node) {
        graphView.select(node);
    }

    /** Replaces the text in the settings box. */
    public void setSettingsText(String text) {
        settingsText.setText(text);
    }
}
