package xyz.volcanobay.empiric.gametest;

import net.minecraft.gametest.framework.GameTestHelper;
import xyz.volcanobay.empiric.api.sound.EmpiricSounds;
import xyz.volcanobay.empiric.client.editor.sound.SoundEditorEnvironment;
import xyz.volcanobay.empiric.client.editor.sound.SoundEditorView;
import xyz.volcanobay.empiric.client.editor.sound.SoundWaveform;
import xyz.volcanobay.empiric.core.sound.SoundDefinition;
import xyz.volcanobay.empiric.core.sound.SoundFormat;
import xyz.volcanobay.empiric.core.sound.SoundGraph;
import xyz.volcanobay.empiric.core.sound.editor.SoundGraphDocument;
import xyz.volcanobay.empiric.core.ui.HeadlessHost;
import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.UiPoint;
import xyz.volcanobay.empiric.core.ui.UiRoot;
import xyz.volcanobay.empiric.core.circuit.CircuitNode;
import xyz.volcanobay.empiric.core.ui.widget.TextField;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class SoundEditorGameTests {

    private static final String METAL = "empiric:impact/metal";
    private static final String DRAFT = "empiric:test/editor_draft";

    private SoundEditorGameTests() {
    }

    private static void settle(UiRoot root) {
        for (int i = 0; i < 2; i++) {
            root.tick();
            root.layout();
        }
    }

    private static CircuitNode named(SoundGraphDocument document, String name) {
        for (CircuitNode node : document.graph().nodes) {
            if (name.equals(node.values.get("name"))) {
                return node;
            }
        }
        throw new IllegalStateException("No node " + name);
    }

    static void editor(GameTestHelper helper) {
        TestEnvironment environment = new TestEnvironment();
        SoundEditorView view = new SoundEditorView(environment);
        UiRoot root = new UiRoot(view, null, new HeadlessHost());
        root.resize(720, 420);
        try {
            helper.assertTrue(view.open(METAL), "metal didn't open");
            settle(root);
            helper.assertTrue(view.definition() != null, "metal didn't compile: " + view.problem());
            helper.assertTrue(!view.isDirty(), "opening a sound marked it changed");
            helper.assertTrue(view.inputNames().containsAll(List.of("mass", "force", "damping")), "inputs were " + view.inputNames());
            float quiet = setForce(view, root, 0.1f);
            float loud = setForce(view, root, 1f);
            helper.assertTrue(loud > quiet * 2, "the waveform didn't follow the force slider, " + quiet + " then " + loud);

            view.play();
            helper.assertTrue(environment.lastHold == SoundFormat.SAMPLE_RATE, "the preview held for " + environment.lastHold);
            view.setHold(0);
            view.play();
            helper.assertTrue(environment.lastHold == -1, "a hold of 0 didn't last until stopped");
            view.setHold(1);
            environment.plays = 0;
            view.play();
            helper.assertTrue(environment.playing && environment.values.get("force") == 1f, "play didn't send the slider values");
            view.setInput("mass", 5);
            helper.assertTrue(environment.values.get("mass") == 5f, "a slider change didn't reach the audition");

            CircuitNode body = named(view.document(), "body");
            view.selectNode(body.id);
            view.setSettingsText("not json");
            helper.assertTrue(!view.applySettings(), "bad JSON was accepted");
            view.setSettingsText("{\"frequency\": 200, \"count\": 8}");
            helper.assertTrue(view.applySettings(), "valid settings were refused");
            settle(root);
            helper.assertTrue(view.isDirty(), "changing settings didn't mark the sound changed");
            helper.assertTrue(environment.plays == 2, "a graph change didn't restart the audition");

            view.setSettingsText("{\"count\": 0}");
            view.applySettings();
            settle(root);
            helper.assertTrue(view.problem() != null && view.definition() == null, "an invalid graph showed no problem");
            helper.assertTrue(!view.save() && environment.saved == null, "an invalid graph was saved");
            view.setSettingsText("{\"frequency\": 200, \"count\": 8}");
            view.applySettings();
            settle(root);
            helper.assertTrue(view.problem() == null && view.definition() != null, "fixing the graph didn't clear the problem");

            helper.assertTrue(view.save() && METAL.equals(environment.savedId), "save didn't reach the file");
            helper.assertTrue(!view.isDirty(), "saving left the sound marked changed");
            SoundDefinition applied = EmpiricSounds.DEFINITIONS.definition(METAL);
            helper.assertTrue(applied.graph() == environment.saved, "saving didn't update the loaded definition");
            EmpiricSounds.DEFINITIONS.clearOverride(METAL);

            view.shortcut(Keys.X, 0);
            helper.assertTrue(!environment.playing, "X didn't stop");
            view.shortcut(Keys.SPACE, 0);
            helper.assertTrue(environment.playing && !environment.paused, "Space didn't play");
            view.shortcut(Keys.SPACE, 0);
            helper.assertTrue(environment.paused, "Space didn't pause");
            view.shortcut(Keys.SPACE, 0);
            helper.assertTrue(environment.playing && !environment.paused, "Space didn't resume");
            int plays = environment.plays;
            view.shortcut(Keys.ENTER, 0);
            helper.assertTrue(environment.plays == plays + 1, "Enter didn't replay");
            TextField typing = new TextField();
            view.add(typing);
            root.layout();
            root.focus(typing);
            helper.assertTrue(!view.shortcut(Keys.SPACE, 0) && !environment.paused, "Space fired while typing");
            environment.savedId = null;
            helper.assertTrue(view.shortcut(Keys.S, Keys.CONTROL) && METAL.equals(environment.savedId), "Ctrl+S didn't save while typing");
            root.focus(null);
            view.remove(typing);
            EmpiricSounds.DEFINITIONS.clearOverride(METAL);

            view.play();
            int beforeLoop = environment.plays;
            view.updateLoop();
            helper.assertTrue(environment.plays == beforeLoop, "the sound restarted without loop on");
            view.shortcut(76, 0);
            view.updateLoop();
            helper.assertTrue(environment.plays == beforeLoop, "loop restarted before the end");
            environment.heard = Long.MAX_VALUE;
            view.updateLoop();
            helper.assertTrue(environment.plays == beforeLoop + 1, "loop didn't restart at the end");
            view.stop();
            view.updateLoop();
            helper.assertTrue(!environment.playing, "loop restarted after Stop");
            view.shortcut(76, 0);
            environment.heard = 0;

            SoundWaveform wave = view.waveform();
            double fitted = wave.viewLength();
            wave.zoomAt(50, 4);
            double zoomed = wave.viewLength();
            helper.assertTrue(zoomed < fitted, "the waveform didn't zoom in");
            wave.panColumns(30);
            helper.assertTrue(wave.viewStart() > 0, "the waveform didn't scroll");
            wave.panColumns(-1000000);
            helper.assertTrue(wave.viewStart() == 0 && wave.viewLength() == zoomed, "the waveform scrolled past its start");
            UiPoint origin = wave.toLocal(0, 0);
            helper.assertTrue(root.scroll(20 - origin.x(), 20 - origin.y(), -2.5, 0) && wave.viewStart() > 0, "a sideways scroll didn't move the waveform");
            wave.panColumns(-1000000);
            view.play();
            view.seek(1000);
            helper.assertTrue(environment.lastStart == 1000 && wave.cursor() == 1000, "seeking didn't restart from the playhead");
            view.stop();
            wave.cursor(0);
            view.shortcut(Keys.HOME, 0);
            helper.assertTrue(wave.viewLength() == fitted, "Home didn't reset the waveform");

            double tailBefore = view.document().tail();
            view.document().setTail(tailBefore + 1);
            helper.assertTrue(view.undo() && view.document().tail() == tailBefore, "undo didn't restore the edit");
            helper.assertTrue(view.redo() && view.document().tail() == tailBefore + 1, "redo didn't bring the edit back");
            helper.assertTrue(view.undo() && !view.undo(), "undo went past the first state");
            helper.assertTrue(view.export(false) && environment.exported >= 1, "export wrote nothing");

            helper.assertTrue(view.open(DRAFT), "a new sound didn't open");
            settle(root);
            helper.assertTrue(view.definition() == null && view.problem() != null, "an empty sound should need an output");
            helper.assertTrue(view.document().graph().nodes.size() == 1, "a new sound should start with only an output");
            helper.succeed();
        } finally {
            EmpiricSounds.DEFINITIONS.clearOverride(METAL);
            root.dispose();
        }
    }

    private static float setForce(SoundEditorView view, UiRoot root, float force) {
        view.setInput("force", force);
        settle(root);
        return view.waveformPeak();
    }

    static final class TestEnvironment implements SoundEditorEnvironment {

        private long lastHold;

        private final Map<String, Float> values = new HashMap<>();
        private boolean playing;
        private boolean paused;
        private int plays;
        private long heard;
        private int exported;
        private long lastStart;
        private String savedId;
        private SoundGraph saved;

        @Override
        public String savePath(String id) {
            return "test/" + id;
        }

        @Override
        public String save(String id, SoundGraph graph) {
            savedId = id;
            saved = graph;
            return savePath(id);
        }

        @Override
        public boolean play(SoundDefinition definition, long seed, Map<String, Float> inputs, long start, long hold) {
            plays++;
            lastHold = hold;
            lastStart = start;
            playing = true;
            paused = false;
            values.clear();
            values.putAll(inputs);
            return true;
        }

        @Override
        public void set(String input, float value) {
            values.put(input, value);
        }

        @Override
        public void stop() {
            playing = false;
            paused = false;
        }

        @Override
        public String export(Map<String, SoundGraph> graphs, java.util.Set<String> samples, boolean resourcePack) {
            exported = graphs.size();
            return "test/export";
        }

        @Override
        public long position() {
            return playing ? heard : -1;
        }

        @Override
        public void setPaused(boolean value) {
            paused = value;
        }

        @Override
        public boolean isPaused() {
            return paused;
        }

        @Override
        public boolean isPlaying() {
            return playing;
        }
    }
}
