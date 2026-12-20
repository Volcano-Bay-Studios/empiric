package xyz.volcanobay.empiric.gametest;

import net.minecraft.gametest.framework.GameTestHelper;
import xyz.volcanobay.empiric.client.editor.sound.MusicEditorEnvironment;
import xyz.volcanobay.empiric.client.editor.sound.MusicEditorView;
import xyz.volcanobay.empiric.client.editor.sound.SoundEditorView;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.data.value.DataObject;
import xyz.volcanobay.empiric.core.sound.SoundFormat;
import xyz.volcanobay.empiric.core.sound.SoundSamples;
import xyz.volcanobay.empiric.core.sound.music.MidiSongFile;
import xyz.volcanobay.empiric.core.sound.fx.EffectRouting;
import xyz.volcanobay.empiric.core.sound.fx.EffectPresets;
import xyz.volcanobay.empiric.api.sound.EmpiricSounds;
import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.sound.music.SongComposition;
import xyz.volcanobay.empiric.core.sound.music.Pitch;
import xyz.volcanobay.empiric.core.sound.music.Scale;
import xyz.volcanobay.empiric.core.ui.HeadlessHost;
import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.UiPoint;
import xyz.volcanobay.empiric.core.ui.UiRoot;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.widget.DockSpace;
import xyz.volcanobay.empiric.core.ui.widget.Dropdown;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class MusicEditorGameTests {

    private static final String DRAFT = "empiric:test/music_draft";

    private MusicEditorGameTests() {
    }

    private static void settle(UiRoot root) {
        for (int i = 0; i < 2; i++) {
            root.tick();
            root.layout();
        }
    }

    private static void drag(UiRoot root, Widget widget, double fromX, double fromY, double toX, double toY) {
        UiPoint from = widget.toRoot(fromX, fromY);
        UiPoint to = widget.toRoot(toX, toY);
        root.pointerDown(from.x(), from.y(), Keys.LEFT_BUTTON);
        root.pointerDrag(to.x(), to.y(), to.x() - from.x(), to.y() - from.y(), Keys.LEFT_BUTTON);
        root.pointerUp(to.x(), to.y(), Keys.LEFT_BUTTON);
    }

    private static MusicSong layoutSong() {
        DataNode limit = DataNode.object();
        limit.put("intensity", DataNode.of(0.45));
        DataNode states = DataNode.object();
        states.put("intensity", DataNode.of(0.3));
        List<MusicSong.Note> notes = List.of(new MusicSong.Note(0, 1, 45, 0.7));
        List<MusicSong.Track> tracks = List.of(new MusicSong.Track("pad", "Pad", "empiric:music/pad", 1, 8, false),
                new MusicSong.Track("bass", "Bass", "empiric:music/bass", 1, 1, false),
                new MusicSong.Track("pluck", "Pluck", "empiric:music/pluck", 1, 6, false));
        List<MusicSong.Clip> clips = List.of(new MusicSong.Clip("pads", "Pads", 32, notes, DataObject.EMPTY),
                new MusicSong.Clip("bassline", "Bassline", 32, notes, DataObject.EMPTY),
                new MusicSong.Clip("fill", "Fill", 32, notes, DataObject.EMPTY),
                new MusicSong.Clip("plucks", "Plucks", 32, notes, DataObject.EMPTY));
        List<MusicSong.Placement> placements = List.of(new MusicSong.Placement("pad", "pads", 0, 1, DataObject.EMPTY, DataObject.EMPTY),
                new MusicSong.Placement("bass", "bassline", 0, 1, DataObject.EMPTY, DataObject.EMPTY),
                new MusicSong.Placement("bass", "fill", 0, 1, DataObject.of(limit), DataObject.EMPTY),
                new MusicSong.Placement("pluck", "plucks", 0, 1, DataObject.EMPTY, DataObject.EMPTY));
        return new MusicSong(84, 4, "A3", "minor", List.of(0, 5, 2, 6), 2, true, DataObject.of(states), tracks, clips, placements, List.of());
    }

    private static void click(UiRoot root, Widget widget, double x, double y) {
        UiPoint point = widget.toRoot(x, y);
        root.pointerDown(point.x(), point.y(), Keys.LEFT_BUTTON);
        root.pointerUp(point.x(), point.y(), Keys.LEFT_BUTTON);
        settle(root);
    }

    static void editor(GameTestHelper helper) {
        TestEnvironment environment = new TestEnvironment();
        MusicEditorView view = new MusicEditorView(environment);
        UiRoot root = new UiRoot(view, null, new HeadlessHost());
        root.resize(720, 500);
        view.open(DRAFT);
        settle(root);

        drag(root, view.pianoRoll(), 100, 60, 100, 60);
        settle(root);
        List<MusicSong.Note> notes = view.document().clip("clip_1").notes();
        helper.assertTrue(notes.size() == 1, "drawing made " + notes.size() + " notes");
        MusicSong song = view.document().song();
        int pitch = notes.getFirst().pitch();
        helper.assertTrue(Scale.named(song.scale()).snap(Pitch.parse(song.key()), pitch) == pitch, "the note left the key");
        helper.assertTrue(view.shortcut(Keys.Z, Keys.CONTROL) && view.document().clip("clip_1").notes().isEmpty(), "undo kept the note");
        helper.assertTrue(view.shortcut(Keys.Y, Keys.CONTROL) && view.document().clip("clip_1").notes().size() == 1, "redo lost the note");

        drag(root, view.timeline(), 300, 30, 345, 30);
        settle(root);
        song = view.document().song();
        helper.assertTrue(song.placements().size() == 2, "drawing a clip made " + song.placements().size() + " placements");
        MusicSong.Placement placed = song.placements().get(1);
        helper.assertTrue(placed.beat() == 16 && view.document().clip(placed.clip()).length() == 12, "the clip landed wrong");
        helper.assertTrue(view.undo() && view.document().song().placements().size() == 1, "one undo didn't remove the drawn clip");
        helper.assertTrue(view.redo(), "redo failed");

        helper.assertTrue(view.shortcut(Keys.SPACE, 0) && environment.playing, "space didn't play");
        helper.assertTrue(view.shortcut(Keys.SPACE, 0) && !environment.playing, "space didn't stop");

        helper.assertTrue(view.save() && environment.saved != null && !view.document().isDirty(), "save failed");
        helper.assertTrue(view.exportMidi() && environment.midi.size() == 1, "export failed");
        settle(root);
        helper.assertTrue(view.importMidi(), "import failed");
        int imported = 0;
        for (MusicSong.Clip clip : view.document().song().clips()) {
            imported += clip.notes().size();
        }
        helper.assertTrue(imported == 1, "import brought back " + imported + " notes");
        helper.assertTrue(view.document().isDirty(), "an imported song should count as unsaved");

        view.openSong("empiric:test/music_layout", layoutSong());
        settle(root);
        helper.assertTrue("minor".equals(view.shownScale()), "the toolbar showed scale " + view.shownScale());
        click(root, view.timeline(), 110, 60);
        helper.assertTrue(view.selectedPlacement() == 1, "the top bass lane selected " + view.selectedPlacement());
        click(root, view.timeline(), 110, 85);
        helper.assertTrue(view.selectedPlacement() == 2, "the overlapping bass lane selected " + view.selectedPlacement());
        for (Widget widget : List.of(view.timeline(), view.pianoRoll())) {
            UiPoint point = widget.toRoot(widget == view.timeline() ? 110 : 100, 60);
            root.pointerDown(point.x(), point.y(), Keys.RIGHT_BUTTON);
            root.pointerUp(point.x(), point.y(), Keys.RIGHT_BUTTON);
            helper.assertTrue(root.popups().size() == 1, "right click opened " + root.popups().size() + " menus");
            root.closePopups();
        }
        click(root, view.timeline(), 110, 60);
        click(root, view.pianoRoll(), 102, 5);
        helper.assertTrue(view.shortcut(Keys.SPACE, 0) && environment.startBeat == 2, "the piano roll playhead started at " + environment.startBeat);
        view.shortcut(Keys.SPACE, 0);

        int placements = view.document().song().placements().size();
        click(root, view.timeline(), 110, 60);
        helper.assertTrue(view.shortcut(Keys.C, Keys.CONTROL) && view.shortcut(Keys.V, Keys.CONTROL)
                && view.document().song().placements().size() == placements + 1, "copy and paste didn't add a clip");
        helper.assertTrue(view.undo() && view.document().song().placements().size() == placements, "one undo didn't remove the pasted clip");
        settle(root);

        click(root, view.timeline(), 110, 60);
        view.shortcut(Keys.HOME, 0);
        view.shortcut(Keys.SPACE, 0);
        click(root, view.timeline(), 85, 30);
        boolean bassSilent = environment.played.tracks().get(1).muted() && !environment.played.tracks().get(0).muted();
        helper.assertTrue(bassSilent, "solo didn't silence the other tracks");
        click(root, view.timeline(), 85, 30);
        helper.assertTrue(!environment.played.tracks().get(1).muted(), "unsolo left a track silent");
        helper.assertTrue(!view.document().isDirty() || view.document().song().tracks().stream().noneMatch(MusicSong.Track::muted), "solo changed the saved song");
        view.shortcut(Keys.SPACE, 0);

        click(root, view.timeline(), 110, 60);
        settle(root);
        helper.assertTrue(!view.showsConditionValue(), "an unconditional clip showed a value");
        view.choosePlacementState(view.selectedPlacement(), "intensity", true, 0.5);
        settle(root);
        helper.assertTrue(view.showsConditionValue(), "choosing a game state didn't show its fields");
        view.undo();
        settle(root);

        int tracks = view.document().song().tracks().size();
        click(root, view.timeline(), 20, 24 + 26 + 52 + 26 + 8);
        helper.assertTrue(view.document().song().tracks().size() == tracks + 1, "+ Add track didn't add a track");
        loopEdges(helper, root, view, environment);
        helper.succeed();
    }

    static void audioClips(GameTestHelper helper) {
        float[] left = new float[SoundFormat.SAMPLE_RATE * 2];
        float[] right = new float[left.length];
        Arrays.fill(left, 0.5f);
        Arrays.fill(right, 0.25f);
        SoundSamples.replace(Map.of(), Map.of("test:loop", new float[][]{left, right}));
        try {
            TestEnvironment environment = new TestEnvironment();
            MusicEditorView view = new MusicEditorView(environment);
            UiRoot root = new UiRoot(view, null, new HeadlessHost());
            root.resize(720, 500);
            view.open(DRAFT);
            settle(root);

            int tracks = view.document().song().tracks().size();
            int index = view.addAudio(null, 4, "test:loop");
            settle(root);
            MusicSong song = view.document().song();
            MusicSong.Placement placement = song.placements().get(index);
            MusicSong.Clip clip = view.document().clip(placement.clip());
            MusicSong.Track track = view.document().track(placement.track());
            helper.assertTrue(song.tracks().size() == tracks + 1 && track.sound().isEmpty(), "adding audio without a track didn't make an audio track");
            helper.assertTrue(clip.isAudio() && Math.abs(clip.length() - 2 * song.bpm() / 60) < 1e-9, "the audio clip lasts " + clip.length() + " beats");
            helper.assertTrue(placement.beat() == 4 && view.selectedPlacement() == index, "the audio clip wasn't placed and selected");
            new SongComposition(song);

            view.playFrom(0);
            int plays = environment.plays;
            view.setLevel(index, 0.5, 0.5, 0.25);
            settle(root);
            placement = view.document().song().placements().get(index);
            helper.assertTrue(placement.volume() == 0.5 && placement.fadeIn() == 0.5 && placement.fadeOut() == 0.25, "the level sliders didn't change the placement");
            helper.assertTrue(environment.plays == plays + 1, "changing an audio clip while playing didn't restart it");
            view.document().setClip("", clip.withName("Renamed"));
            settle(root);
            helper.assertTrue(environment.plays == plays + 1, "a change that doesn't touch the audio restarted playback");

            view.playFrom(5);
            environment.playing = false;
            view.splitAtPlayhead();
            settle(root);
            List<MusicSong.Placement> placements = view.document().song().placements();
            MusicSong.Placement first = placements.get(index);
            MusicSong.Placement second = placements.get(index + 1);
            helper.assertTrue(second.beat() == 5 && second.clip().equals(first.clip()) && Math.abs(second.offset() - 1) < 1e-9, "splitting at the playhead cut in the wrong place");
            helper.assertTrue(first.fadeOut() == 0 && second.fadeIn() == 0 && second.fadeOut() == 0.25, "splitting kept the wrong fades");

            MusicSong current = view.document().song();
            view.document().setSettings("", current.bpm() * 2, current.beatsPerBar(), current.key(), current.scale(), current.loop());
            helper.assertTrue(Math.abs(view.document().clip(first.clip()).length() - clip.length() * 2) < 1e-9, "doubling the tempo didn't double the clip's beats");
            helper.assertTrue(warnsAboutAudio(view.document().song()), "MIDI export didn't warn about audio clips");
        } finally {
            SoundSamples.replace(Map.of());
        }
        helper.succeed();
    }

    private static boolean warnsAboutAudio(MusicSong song) {
        for (String warning : MidiSongFile.exportWarnings(song)) {
            if (warning.contains("Audio")) {
                return true;
            }
        }
        return false;
    }

    private static void loopEdges(GameTestHelper helper, UiRoot root, MusicEditorView view, TestEnvironment environmentOf) {
        List<MusicSong.Note> notes = List.of(new MusicSong.Note(0, 1, 45, 0.7));
        MusicSong song = new MusicSong(120, 4, "A3", "minor", List.of(0), 2, true, DataObject.EMPTY,
                List.of(new MusicSong.Track("lead", "Lead", "empiric:music/pluck", 1, 4, false)),
                List.of(new MusicSong.Clip("riff", "Riff", 8, notes, DataObject.EMPTY)),
                List.of(new MusicSong.Placement("lead", "riff", 0, 1, DataObject.EMPTY, DataObject.EMPTY),
                        new MusicSong.Placement("lead", "riff", 16, 1, DataObject.EMPTY, DataObject.EMPTY)), List.of());
        view.openSong("empiric:test/music_loop", song);
        settle(root);
        int rowY = 24 + 13;

        drag(root, view.timeline(), view.timelineX(8) - 1, rowY, view.timelineX(12), rowY);
        settle(root);
        helper.assertTrue(view.document().clip("riff").length() == 12 && span(view, 0) == 12, "a matching timeline edge didn't move the clip's loop");
        helper.assertTrue(span(view, 1) == 8, "resizing one placement changed another to " + span(view, 1));

        click(root, view.timeline(), view.timelineX(2), rowY);
        drag(root, view.pianoRoll(), view.pianoRollX(12), 5, view.pianoRollX(4), 5);
        settle(root);
        helper.assertTrue(view.document().clip("riff").length() == 4, "the piano roll edge set length " + view.document().clip("riff").length());
        helper.assertTrue(span(view, 0) == 12 && span(view, 1) == 8, "the piano roll edge moved a timeline edge");

        drag(root, view.timeline(), view.timelineX(12) - 1, rowY, view.timelineX(16), rowY);
        settle(root);
        helper.assertTrue(span(view, 0) == 16 && view.document().clip("riff").length() == 4, "an out of sync timeline edge moved the piano roll edge");
        tools(helper, root, view, environmentOf);
    }

    private static void tools(GameTestHelper helper, UiRoot root, MusicEditorView view, TestEnvironment environment) {
        click(root, view.timeline(), view.timelineX(2), 24 + 13);
        double before = view.document().song().placements().get(view.selectedPlacement()).beat();
        helper.assertTrue(view.shortcut(Keys.RIGHT, 0), "the right arrow did nothing");
        helper.assertTrue(view.document().song().placements().get(view.selectedPlacement()).beat() == before + 4, "the arrow didn't move the clip a bar");
        view.undo();

        view.document().setNotes("riff", List.of(new MusicSong.Note(0.13, 0.9, 45, 0.7)));
        click(root, view.pianoRoll(), view.pianoRollX(3), 5);
        helper.assertTrue(view.shortcut(81, 0), "Q did nothing");
        MusicSong.Note fixed = view.document().clip("riff").notes().getFirst();
        helper.assertTrue(fixed.beat() == 0.25 && fixed.length() == 1, "quantize made " + fixed.beat() + " for " + fixed.length());

        view.setClick(true);
        view.shortcut(Keys.SPACE, 0);
        boolean clicking = environment.played.tracks().stream().anyMatch(track -> track.id().equals("__click"));
        view.shortcut(Keys.SPACE, 0);
        view.setClick(false);
        helper.assertTrue(clicking, "the click wasn't heard");
        helper.assertTrue(view.document().song().tracks().size() == 1, "the click was added to the saved song");
        bigTools(helper, root, view, environment);
        effectChain(helper, root, view);
        resizing(helper, root, view);
        sharedWorkspace(helper);
        dropdownSearch(helper);
    }

    private static void typeInto(UiRoot root, String text) {
        for (int i = 0; i < text.length(); i++) {
            root.character(text.charAt(i), 0);
        }
        root.layout();
    }

    private static void dropdownSearch(GameTestHelper helper) {
        List<String> names = new ArrayList<>(List.of("organ", "electric_piano", "piano", "harp", "flute", "cello", "kick", "snare"));
        Widget content = new Widget();
        content.layout(FlexLayout.column(2));
        Dropdown<String> sounds = content.add(new Dropdown<>(String.class, names));
        sounds.width(Length.px(60));
        Dropdown<String> small = content.add(new Dropdown<>(String.class, List.of("a", "b")));
        small.width(Length.px(60));
        UiRoot root = new UiRoot(content, null, new HeadlessHost());
        root.resize(300, 200);
        root.layout();

        click(root, sounds, 5, 5);
        helper.assertTrue(sounds.isOpen() && root.focused() != null && root.focused().capturesKeyboard(), "a long dropdown didn't focus its search");
        typeInto(root, "pia");
        root.key(Keys.ENTER, 0);
        helper.assertTrue("piano".equals(sounds.value()) && !sounds.isOpen(), "search picked " + sounds.value());

        click(root, sounds, 5, 5);
        typeInto(root, "pia");
        root.key(Keys.DOWN, 0);
        root.key(Keys.ENTER, 0);
        helper.assertTrue("electric_piano".equals(sounds.value()), "the arrow key picked " + sounds.value());

        click(root, sounds, 5, 5);
        typeInto(root, "zzz");
        root.key(Keys.ENTER, 0);
        helper.assertTrue(sounds.isOpen() && "electric_piano".equals(sounds.value()), "a search with no matches changed the value");
        root.key(Keys.ESCAPE, 0);
        helper.assertTrue(!sounds.isOpen(), "Escape didn't close the search");

        click(root, small, 5, 5);
        helper.assertTrue(small.isOpen() && (root.focused() == null || !root.focused().capturesKeyboard()), "a short dropdown showed a search");
        small.close();
    }

    private static void sharedWorkspace(GameTestHelper helper) {
        MusicEditorView music = new MusicEditorView(new TestEnvironment());
        SoundEditorView sounds = new SoundEditorView(new SoundEditorGameTests.TestEnvironment());
        sounds.dockInto(music.dock());
        music.restoreLayout();
        UiRoot root = new UiRoot(music, null, new HeadlessHost());
        root.resize(720, 500);
        music.open(DRAFT);
        sounds.open("empiric:music/piano");
        settle(root);
        DockSpace dock = music.dock();
        helper.assertTrue(dock.isOpen("timeline") && !dock.isOpen("sound_graph") && !dock.isOpen("sound_wave") && !dock.isOpen("sound_inputs"), "the song workspace shows sound editor panels");
        int songTop = dock.toRoot(0, 0).y() > 0 ? (int) dock.toRoot(0, 0).y() : 0;
        click(root, music, 64 + 10, 4 + 5);
        helper.assertTrue(music.isSoundWorkspace(), "the Sound tab didn't switch workspace");
        helper.assertTrue(!dock.isOpen("timeline") && dock.isOpen("sound_graph") && dock.isOpen("sound_wave") && dock.isOpen("sound_inputs"), "the sound workspace is wrong: " + dock.layoutState());
        helper.assertTrue(dock.toRoot(0, 0).y() < songTop, "the song controls still take room in the sound workspace");
        String[] opened = {null};
        music.onEditSound(id -> opened[0] = id);
        music.setSoundWorkspace(false);
        settle(root);
        helper.assertTrue(dock.isOpen("timeline") && !dock.isOpen("sound_graph"), "going back to the song workspace failed");
        music.editSound("empiric:music/bass");
        settle(root);
        helper.assertTrue("empiric:music/bass".equals(opened[0]) && music.isSoundWorkspace(), "editing a track's sound didn't open it");
        helper.assertTrue(dock.isShowing("sound_graph") && sounds.root() == root, "the sound editor isn't running in the workspace");
        UiPoint inside = dock.tab("sound_graph").toRoot(4, 30);
        helper.assertTrue("sound_graph".equals(dock.panelAt(inside.x(), inside.y())), "a click in the sound graph wasn't routed to it");
        helper.assertTrue(sounds.shortcut(Keys.SPACE, 0), "the sound editor ignored its keys inside the workspace");
        sounds.stop();
    }

    private static void resizing(GameTestHelper helper, UiRoot root, MusicEditorView view) {
        settle(root);
        DockSpace dock = view.dock();
        int tall = view.timeline().height();
        Widget bar = dock.dividers().get(1);
        drag(root, bar, bar.width() / 2.0, 2, bar.width() / 2.0, 32);
        settle(root);
        helper.assertTrue(Math.abs(view.timeline().height() - tall - 30) <= 1, "the timeline went from " + tall + " to " + view.timeline().height());
        Widget side = dock.dividers().getFirst();
        int wide = view.timeline().width();
        drag(root, side, 2, side.height() / 2.0, -38, side.height() / 2.0);
        settle(root);
        helper.assertTrue(Math.abs(view.timeline().width() - wide + 40) <= 1, "the timeline width went from " + wide + " to " + view.timeline().width());

        Widget tab = dock.tab("mixer");
        drag(root, tab, 4, 4, tab.toLocal(view.timeline().toRoot(view.timeline().width() - 8.0, 40).x(), 0).x(), tab.toLocal(0, view.timeline().toRoot(0, 40).y()).y());
        settle(root);
        helper.assertTrue(dock.isShowing("mixer") && dock.layoutState().indexOf("mixer") < dock.layoutState().indexOf("notes"), "dragging a tab didn't dock it: " + dock.layoutState());
        String arranged = dock.layoutState();
        helper.assertTrue(dock.applyLayout(arranged) && dock.layoutState().equals(arranged), "a saved layout didn't restore");
        dock.close("mixer");
        settle(root);
        helper.assertTrue(!dock.isOpen("mixer"), "closing a panel failed");
        dock.show("mixer");
        settle(root);
        helper.assertTrue(dock.isShowing("mixer"), "reopening a panel failed");
        helper.assertTrue(!dock.applyLayout("h0.5(broken"), "a broken layout was accepted");
        helper.assertTrue(dock.isOpen("timeline"), "a broken layout changed the panels");
    }

    private static void effectChain(GameTestHelper helper, UiRoot root, MusicEditorView view) {
        String track = view.document().song().tracks().getFirst().id();
        view.selectTrack(track);
        view.dock().show("effects");
        settle(root);
        click(root, view.effectsAddPicker(), 5, 5);
        typeInto(root, "EQ");
        root.key(Keys.ENTER, 0);
        settle(root);
        helper.assertTrue(view.document().track(track).effects().size() == 1, "picking EQ didn't add an effect");
        Widget curve = view.effectsCurve();
        helper.assertTrue(curve != null, "the EQ has no curve");
        double x = curve.width() * Math.log(1000 / 20.0) / Math.log(1000);
        double y = curve.height() / 2.0;
        drag(root, curve, x, y, x, y - 20);
        settle(root);
        double gain = view.document().track(track).effects().getFirst().params().getDouble("g3", 0);
        helper.assertTrue(gain > 3, "dragging an EQ dot set its gain to " + gain);
        click(root, view.effectsAddPicker(), 5, 5);
        typeInto(root, "Delay");
        root.key(Keys.ENTER, 0);
        settle(root);
        helper.assertTrue(view.effectsCurve() == null, "adding a delay didn't show its settings");
        Widget graph = view.effectsGraph();
        click(root, graph, view.effectsNodeX(0), view.effectsNodeY(0));
        helper.assertTrue(view.effectsCurve() != null, "clicking the EQ node didn't show it");
        List<MusicSong.Effect> beforeDrop = view.document().track(track).effects();
        UiPoint output = view.effectsOutput(0);
        UiPoint outputOnScreen = graph.toRoot(output.x(), output.y());
        UiPoint emptySpace = graph.toRoot(output.x() + 12, output.y() + 70);
        root.pointerDown(outputOnScreen.x(), outputOnScreen.y(), Keys.LEFT_BUTTON);
        root.pointerDrag(emptySpace.x(), emptySpace.y(), emptySpace.x() - outputOnScreen.x(), emptySpace.y() - outputOnScreen.y(), Keys.LEFT_BUTTON);
        root.pointerUp(emptySpace.x(), emptySpace.y(), Keys.LEFT_BUTTON);
        settle(root);
        helper.assertTrue(view.document().track(track).effects().equals(beforeDrop), "dropping a link on empty space changed the effects");
        view.effectsMove(0, 1);
        settle(root);
        helper.assertTrue("empiric:delay".equals(view.document().track(track).effects().getFirst().type()), "dragging a node didn't reorder the chain");
        view.document().undo();
        settle(root);
        view.document().undo();
        settle(root);
        click(root, graph, view.effectsNodeX(0), view.effectsNodeY(0));
        Widget power = view.effectsBypass(0);
        click(root, power, 3, 3);
        helper.assertTrue(!view.document().track(track).effects().getFirst().enabled(), "the bypass button did nothing");
        view.document().undo();
        settle(root);
        helper.assertTrue(view.document().track(track).effects().getFirst().enabled(), "undo didn't restore the effect");
        view.effectsAddPreset("Slapback");
        settle(root);
        view.effectsConnect(-1, 1);
        view.effectsConnectOutput(0);
        settle(root);
        helper.assertTrue(EffectRouting.isBranched(view.document().track(track).effects()), "wiring the graph didn't make a parallel path");
        new SongComposition(view.document().song());
        view.document().setTrack("", view.document().track(track).withEffects(List.of()));
        settle(root);
        keyframes(helper, root, view, track);
    }

    private static void keyframes(GameTestHelper helper, UiRoot root, MusicEditorView view, String track) {
        click(root, view.effectsAddPicker(), 5, 5);
        typeInto(root, "Delay");
        root.key(Keys.ENTER, 0);
        settle(root);
        String id = "fx/" + track + "/0/mix";
        Widget marker = view.keyframeMarker(id);
        helper.assertTrue(marker != null, "an effect setting has no keyframe toggle");
        click(root, marker, 5, 5);
        settle(root);
        MusicSong.Automation automation = view.document().track(track).effects().getFirst().automationFor("mix");
        helper.assertTrue(automation != null && automation.points().size() == 1, "pressing the keyframe toggle didn't add keyframes");
        helper.assertTrue(Math.abs(automation.points().getFirst().value() - 0.3) < 1e-6, "the first keyframe didn't keep the slider's value");
        view.dock().show("automation");
        view.rebuildPanels();
        settle(root);
        helper.assertTrue(view.automationLane() != null, "the Automation panel doesn't list the effect's keyframes");
        view.dock().show("effects");
        settle(root);
        UiPoint point = view.keyframeMarker(id).toRoot(5, 5);
        root.pointerDown(point.x(), point.y(), Keys.RIGHT_BUTTON);
        root.pointerUp(point.x(), point.y(), Keys.RIGHT_BUTTON);
        settle(root);
        helper.assertTrue(view.document().track(track).effects().getFirst().automationFor("mix") == null, "right click didn't remove the keyframes");
        view.document().setTrack("", view.document().track(track).withEffects(List.of()));
        settle(root);
        Widget volume = view.keyframeMarker("track/" + track + "/volume");
        helper.assertTrue(volume != null, "the mixer or track volume has no keyframe toggle");
        view.effectsAddPreset("Lo-fi");
        settle(root);
        helper.assertTrue(view.document().track(track).effects().size() == 2, "the Lo-fi preset didn't add its effects");
        view.document().setTrack("", view.document().track(track).withEffects(List.of()));
        settle(root);
        view.document().setTrack("", view.document().track(track).withVolume(0.5));
        helper.assertTrue(!view.confirmClose(), "closing with unsaved changes didn't warn");
        helper.assertTrue(view.confirmClose(), "a second Escape didn't close");
        view.document().setTrack("", view.document().track(track).withVolume(0.6));
        helper.assertTrue(!view.confirmClose(), "a new edit after the warning closed without warning again");
        List<MusicSong.Effect> chain = EffectPresets.all().getFirst().effects();
        MusicSong stored = MusicSong.DEFAULT.withTracks(List.of(new MusicSong.Track("preset_0", "Mine", "empiric:preset", 1, 1, false).withEffects(chain)));
        MusicSong loaded = EmpiricSounds.MUSIC.parse("empiric:effect_presets", EmpiricSounds.MUSIC.write(stored)).value();
        helper.assertTrue(loaded.tracks().getFirst().effects().equals(chain), "a saved effect chain changed when loaded");
        helper.assertTrue(view.commandNames().contains("Add effect: Chorus"), "search doesn't list effects");
        view.runCommandNamed("Add effect: Chorus");
        settle(root);
        helper.assertTrue(view.document().track(track).effects().size() == 1, "the search command didn't add an effect");
        view.document().setTrack("", view.document().track(track).withEffects(List.of()));
        settle(root);
        view.openMasterEffects();
        settle(root);
        helper.assertTrue(view.isEditingMasterEffects(), "the Master button didn't open the master's effects");
        view.effectsAddPreset("Warm");
        settle(root);
        helper.assertTrue(view.document().song().master().effects().size() == 2, "the preset didn't reach the master");
        helper.assertTrue(view.document().track(track).effects().isEmpty(), "editing the master changed the selected track");
        view.document().undo();
        view.selectTrack(track);
        settle(root);
        int before = view.document().song().tracks().size();
        view.effectsNewBus();
        settle(root);
        MusicSong.Track split = view.document().track(track);
        helper.assertTrue(view.document().song().tracks().size() == before + 1 && split.sends().size() == 1, "New bus didn't split the track");
        Widget sendMarker = view.keyframeMarker("track/" + track + "/send:" + split.sends().getFirst().target());
        helper.assertTrue(sendMarker != null, "a split has no keyframe toggle");
        view.document().removeTrack(split.sends().getFirst().target());
        settle(root);
        helper.assertTrue(view.document().track(track).sends().isEmpty(), "removing a bus left a send pointing at it");
        click(root, view.timeline(), view.timelineX(2), 24 + 13);
        MusicSong.Clip riff = view.document().clip("riff");
        DataNode melody = DataNode.object();
        melody.put("density", DataNode.of(0.5));
        view.document().setClip("", new MusicSong.Clip(riff.id(), riff.name(), riff.length(), riff.notes(), DataObject.of(melody)));
        view.dock().show("clip");
        view.rebuildPanels();
        settle(root);
        for (String key : List.of("density", "swing", "humanize", "gate", "low", "high", "octave", "velocity", "accent", "lift")) {
            helper.assertTrue(view.keyframeMarker("clip/riff/" + key) != null, "the generator's " + key + " has no keyframe toggle");
        }
        click(root, view.keyframeMarker("clip/riff/density"), 5, 5);
        settle(root);
        helper.assertTrue(view.document().clip("riff").automationFor("density") != null, "pressing a generator keyframe toggle did nothing");
        view.document().setClip("", riff);
        view.dock().show("track");
        settle(root);
    }

    private static void bigTools(GameTestHelper helper, UiRoot root, MusicEditorView view, TestEnvironment environment) {
        String clip = "riff";
        view.document().setNotes(clip, List.of());
        String track = view.document().song().tracks().getFirst().id();
        click(root, view.timeline(), view.timelineX(2), 24 + 13);
        view.document().setTrack("", view.document().track(track).withPads(List.of(new MusicSong.Pad(36, "Kick", "empiric:music/kick", 1))));
        settle(root);
        helper.assertTrue(view.dock().isShowing("steps"), "a kit track didn't open the step grid");
        settle(root);
        Widget grid = view.stepGrid();
        click(root, grid, 66 + (grid.width() - 66) * 0.02, 12 + 5);
        helper.assertTrue(view.document().clip(clip).notes().size() == 1, "clicking a drum step did nothing");
        click(root, grid, 66 + (grid.width() - 66) * 0.02, 12 + 5);
        helper.assertTrue(view.document().clip(clip).notes().isEmpty(), "clicking a drum step again didn't clear it");
        view.addPad();
        settle(root);
        helper.assertTrue(view.document().track(track).pads().size() == 2, "adding a drum failed");
        int added = view.document().track(track).pads().get(1).pitch();
        view.setPadSound(added, "empiric:music/snare");
        helper.assertTrue(view.document().track(track).pads().get(1).sound().equals("empiric:music/snare"), "changing a drum's sound failed");
        view.setDrumStep(added, 0, true);
        view.removePad(added);
        helper.assertTrue(view.document().track(track).pads().size() == 1 && view.document().clip(clip).notes().isEmpty(), "removing a drum left it or its hits");
        view.undo();
        helper.assertTrue(view.document().track(track).pads().size() == 2 && view.document().clip(clip).notes().size() == 1, "one undo didn't restore the drum");
        view.removePad(added);
        settle(root);
        view.setDrumStep(36, 4, true);
        helper.assertTrue(view.document().clip(clip).notes().size() == 1 && view.document().clip(clip).notes().getFirst().beat() == 1, "the step landed wrong");
        view.setDrumStep(36, 4, false);
        helper.assertTrue(view.document().clip(clip).notes().isEmpty(), "the step didn't clear");
        view.document().setTrack("", view.document().track(track).withPads(List.of()));
        settle(root);
        helper.assertTrue(view.dock().isShowing("notes"), "a plain track stayed on the step grid");

        int count = view.document().song().placements().size();
        int second = view.document().splitPlacement(0, 8);
        helper.assertTrue(second == 1 && view.document().song().placements().size() == count + 1, "split didn't make two clips");
        helper.assertTrue(view.document().song().placements().get(1).offset() == 8, "the second half lost its place");
        view.undo();

        view.setAutomation(track, "pan", new MusicSong.Automation("pan", "", 0, 1, List.of(new MusicSong.Point(0, -1))));
        helper.assertTrue(view.document().track(track).mixAt(0, name -> 0).pan() == -1, "automation didn't apply");
        view.setAutomation(track, "volume", new MusicSong.Automation("volume", "", 0, 1, List.of()));
        view.dock().show("automation");
        view.rebuildPanels();
        settle(root);
        Widget lane = view.automationLane();
        helper.assertTrue(lane != null, "the curve lane wasn't shown");
        click(root, lane, lane.width() / 2.0, lane.height() / 2.0);
        helper.assertTrue(view.document().track(track).automationFor("volume").points().size() == 1, "clicking the curve lane added nothing");
        UiPoint point = lane.toRoot(view.document().track(track).automationFor("volume").points().getFirst().beat() / view.songLength() * (lane.width() - 10) + 5, lane.height() / 2.0);
        root.pointerDown(point.x(), point.y(), Keys.RIGHT_BUTTON);
        root.pointerUp(point.x(), point.y(), Keys.RIGHT_BUTTON);
        settle(root);
        helper.assertTrue(view.document().track(track).automationFor("volume").points().isEmpty(), "right click didn't remove the point");
        view.setAutomation(track, "volume", null);
        view.dock().show("notes");
        view.setAutomation(track, "pan", null);

        view.document().setStates("", xyz.volcanobay.empiric.core.data.value.DataObject.EMPTY);
        DataNode states = DataNode.object();
        states.put("danger", DataNode.of(0.0));
        view.document().setStates("", DataObject.of(states));
        view.setScriptPoints("danger", List.of(new MusicSong.Point(0, 0.8)));
        view.setScriptRunning(true);
        view.shortcut(Keys.SPACE, 0);
        settle(root);
        helper.assertTrue(Math.abs(view.liveState("danger") - 0.8f) < 0.01f, "the playtest script set " + view.liveState("danger"));
        view.shortcut(Keys.SPACE, 0);
        view.setScriptRunning(false);
        settle(root);

        view.setRecording(true);
        helper.assertTrue(environment.playing, "recording didn't start the song");
        view.midiKey(60, 0.9f, true);
        settle(root);
        view.midiKey(60, 0f, false);
        settle(root);
        view.setRecording(false);
        view.shortcut(Keys.SPACE, 0);
        helper.assertTrue(view.document().clip(clip).notes().size() == 1, "recording wrote " + view.document().clip(clip).notes().size() + " notes");
        helper.assertTrue(view.undo() && view.document().clip(clip).notes().isEmpty(), "one undo didn't remove the take");

        view.setRecording(true);
        view.shortcut(65, 0);
        settle(root);
        view.keyUp(65);
        view.setRecording(false);
        view.shortcut(Keys.SPACE, 0);
        helper.assertTrue(view.document().clip(clip).notes().size() == 1 && view.document().clip(clip).notes().getFirst().pitch() == 60, "typing didn't record a C");
        view.undo();
        settle(root);

        int before = view.document().song().placements().size();
        click(root, view.timeline(), view.timelineX(2), 24 + 13);
        click(root, view.timeline(), view.timelineX(8), 5);
        view.shortcut(66, 0);
        settle(root);
        helper.assertTrue(view.document().song().placements().size() == before + 1, "the B key didn't split the clip");
        view.undo();
        settle(root);

        drag(root, view.timeline(), view.timelineX(0) + 1, 24 + 13, view.timelineX(4), 24 + 13);
        settle(root);
        MusicSong.Placement trimmed = view.document().song().placements().getFirst();
        helper.assertTrue(trimmed.beat() == 4 && trimmed.offset() == 4, "left edge trim made beat " + trimmed.beat() + " offset " + trimmed.offset());
        view.undo();
        settle(root);
    }

    private static double span(MusicEditorView view, int index) {
        MusicSong.Placement placement = view.document().song().placements().get(index);
        return placement.span(view.document().clip(placement.clip()).length());
    }

    private static final class TestEnvironment implements MusicEditorEnvironment {

        private final Map<String, byte[]> midi = new TreeMap<>();
        private MusicSong saved;
        private boolean playing;
        private double startBeat;
        private MusicSong played;
        private int plays;

        @Override
        public String save(String id, MusicSong song) {
            saved = song;
            return id;
        }

        @Override
        public void play(MusicSong song, double startBeat, Map<String, Float> states) {
            playing = true;
            this.startBeat = startBeat;
            played = song;
            plays++;
        }

        @Override
        public boolean update(MusicSong song) {
            return true;
        }

        @Override
        public void stop() {
            playing = false;
        }

        @Override
        public boolean isPlaying() {
            return playing;
        }

        @Override
        public double beat() {
            return playing ? 0 : -1;
        }

        @Override
        public void setState(String name, float value) {
        }

        @Override
        public void previewNote(String sound, int pitch, float velocity) {
        }

        @Override
        public List<String> midiFiles() {
            return new ArrayList<>(midi.keySet());
        }

        @Override
        public byte[] readMidi(String name) {
            return midi.get(name);
        }

        @Override
        public String writeMidi(String name, byte[] data) {
            midi.put(name, data);
            return name;
        }

        @Override
        public void openMidiFolder() {
        }
    }
}
