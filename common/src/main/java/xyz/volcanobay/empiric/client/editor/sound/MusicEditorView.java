package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.sound.SoundSamples;
import xyz.volcanobay.empiric.core.sound.music.SampleInstruments;
import xyz.volcanobay.empiric.api.sound.EmpiricSounds;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.core.data.DataException;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.data.value.DataObject;
import xyz.volcanobay.empiric.core.entry.DataEntry;
import xyz.volcanobay.empiric.core.sound.SoundDefinition;
import xyz.volcanobay.empiric.core.sound.music.MidiSongFile;
import xyz.volcanobay.empiric.core.sound.fx.EffectPresets;
import xyz.volcanobay.empiric.core.sound.fx.Effects;
import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.sound.music.NoteGenerator;
import xyz.volcanobay.empiric.core.sound.music.NoteRecorder;
import xyz.volcanobay.empiric.core.sound.music.Pitch;
import xyz.volcanobay.empiric.core.sound.music.Scale;
import xyz.volcanobay.empiric.core.sound.music.SongComposition;
import xyz.volcanobay.empiric.core.sound.music.SongDocument;
import xyz.volcanobay.empiric.core.sound.music.SongMigration;
import xyz.volcanobay.empiric.core.sound.music.StateRule;
import xyz.volcanobay.empiric.core.ui.ContextEntry;
import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.UiPoint;
import xyz.volcanobay.empiric.core.ui.UiRoot;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.layout.Align;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.layout.Insets;
import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.ContextMenu;
import xyz.volcanobay.empiric.core.ui.widget.DockSpace;
import xyz.volcanobay.empiric.core.ui.widget.Checkbox;
import xyz.volcanobay.empiric.core.ui.widget.Dropdown;
import xyz.volcanobay.empiric.core.ui.widget.Label;
import xyz.volcanobay.empiric.core.ui.widget.NumberField;
import xyz.volcanobay.empiric.core.ui.widget.Panel;
import xyz.volcanobay.empiric.core.ui.widget.ScrollPanel;
import xyz.volcanobay.empiric.core.ui.widget.Slider;
import xyz.volcanobay.empiric.core.ui.widget.TextField;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Writes songs. A timeline arranges clips on instruments, a piano roll edits the selected clip, and a side panel holds
 * instrument, clip, section and game state settings. New notes stay in the song's key until that is turned off.
 */
public final class MusicEditorView extends Panel implements EditorActions {

    private static final String[] NOTE_NAMES = {"C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"};
    private static final List<Double> SNAPS = List.of(1.0, 0.5, 0.25, 0.125, 1.0 / 3);
    private static final int SIDE_WIDTH = 200;
    private static final float FLASH_SECONDS = 0.22f;
    private static final String CLICK = "__click";
    static final String ALL_SOUNDS = "All";
    static final String SAMPLES = "Samples";
    static final int LANE_HEIGHT = 96;
    private static final String LAYOUT_MUSIC = "h0.760(v0.400(timeline,*notes|steps|mixer|effects|automation|playtest|record),*track|clip|chords|parts|game)";
    private static final String LAYOUT_SOUND = "v0.760(h0.240(sound_inputs,sound_graph),sound_wave)";
    private static final String SOUND_PANEL = "sound_";
    private static final String LAYOUT_MIXING = "h0.760(v0.350(timeline,*mixer|effects|automation|playtest),*track|clip|game)";
    private static final int KEY_F = 70;
    private static final int KEY_Z = 90;
    private static final int[] TYPING_KEYS = {65, 87, 83, 69, 68, 70, 84, 71, 89, 72, 85, 74, 75};
    private static final int KEY_M = 77;
    private static final int KEY_COMMA = 44;
    private static final int KEY_PERIOD = 46;
    static final Map<String, List<String>> FAMILIES = families();
    private static final int KEY_N = 78;
    private static final int KEY_R = 82;
    private static final String FALLBACK_SOUND = "empiric:music/pluck";

    /** An editing area that takes copy, paste and delete keys after it was last clicked. */
    interface EditTarget {
        boolean editKey(int key, int modifiers);
    }

    private record Flash(long nanos, float level) {
    }

    private record MidiKey(int pitch, float velocity, boolean on) {
    }

    record Preset(String name, String values) {
    }

    record Progression(String name, List<Integer> degrees) {
    }

    static final List<Preset> PRESETS = List.of(
            new Preset("Gentle melody", "style=melody step=0.5 density=0.45 rhythm=natural syncopation=0.1 shape=arch form=AABA motif=2 chord_tones=0.6 move=2 breathe=0.5 gate=1.0 low=3 high=12 start=7 velocity=0.5 accent=0.15"),
            new Preset("Catchy hook", "style=melody step=0.25 density=0.4 rhythm=natural syncopation=0.4 shape=wave form=AABA motif=1 chord_tones=0.5 move=3 breathe=0.4 gate=0.8 low=5 high=14 start=9 velocity=0.55 accent=0.2 variation=0.1"),
            new Preset("Soaring lead", "style=melody step=0.5 density=0.5 rhythm=natural syncopation=0.2 shape=rise form=ABAC motif=2 chord_tones=0.6 move=4 breathe=0.35 gate=1.2 low=7 high=17 start=11 velocity=0.55 accent=0.2"),
            new Preset("Busy runs", "style=melody step=0.25 density=0.8 rhythm=natural syncopation=0.1 shape=wave form=ABAB motif=1 chord_tones=0.3 move=2 breathe=0.15 gate=0.85 low=3 high=14 start=8 velocity=0.45 accent=0.2"),
            new Preset("Rising arpeggio", "style=arpeggio pattern=up step=0.25 density=1.0 rhythm=steady chord_size=3 octaves=2 gate=0.9 low=0 high=21 start=5 velocity=0.45 accent=0.2"),
            new Preset("Flowing arpeggio", "style=arpeggio pattern=up_down step=0.5 density=1.0 rhythm=steady chord_size=4 octaves=2 gate=1.0 low=0 high=21 start=5 velocity=0.45 accent=0.15"),
            new Preset("Block chords", "style=chords pattern=held step=1.0 chord_size=3 spread=0.0 strum=0.0 gate=1.0 low=0 high=14 start=5 velocity=0.45 accent=0.05"),
            new Preset("Rich pad", "style=chords pattern=held step=1.0 chord_size=4 spread=0.7 strum=0.0 gate=1.0 low=-4 high=14 start=4 velocity=0.4 accent=0.05"),
            new Preset("Off-beat stabs", "style=chords pattern=rhythm rhythm=offbeat step=0.5 density=0.25 chord_size=3 gate=0.35 low=0 high=14 start=5 velocity=0.5 accent=0.1"),
            new Preset("Strummed chords", "style=chords pattern=rhythm rhythm=natural step=1.0 density=0.5 syncopation=0.1 chord_size=3 strum=0.5 gate=0.95 low=0 high=14 start=5 velocity=0.5 accent=0.15"),
            new Preset("Simple bass", "style=bass pattern=root step=1.0 density=0.5 rhythm=natural syncopation=0.05 gate=0.9 low=-14 high=-1 start=-7 velocity=0.6 accent=0.15"),
            new Preset("Driving bass", "style=bass pattern=octave step=0.5 density=1.0 rhythm=steady gate=0.7 low=-14 high=0 start=-7 velocity=0.55 accent=0.2"),
            new Preset("Walking bass", "style=bass pattern=walking step=1.0 density=1.0 rhythm=steady gate=0.95 low=-14 high=-1 start=-7 velocity=0.6 accent=0.1"),
            new Preset("Syncopated bass", "style=bass pattern=root_fifth step=0.25 density=0.35 rhythm=natural syncopation=0.55 gate=0.7 low=-14 high=-1 start=-7 velocity=0.6 accent=0.2"),
            new Preset("Four on the floor", "style=pulse step=1.0 density=1.0 rhythm=steady gate=0.5 low=0 high=0 start=0 velocity=0.7 accent=0.1"),
            new Preset("Off-beat pulse", "style=pulse step=0.5 density=0.5 rhythm=offbeat gate=0.4 low=0 high=0 start=0 velocity=0.5 accent=0.0"),
            new Preset("Five of eight", "style=pulse step=0.5 density=0.625 rhythm=euclidean gate=0.5 low=0 high=0 start=0 velocity=0.6 accent=0.15"),
            new Preset("Tresillo", "style=pulse step=0.5 density=0.375 rhythm=euclidean gate=0.6 low=0 high=0 start=0 velocity=0.65 accent=0.1"));

    static final List<Progression> PROGRESSIONS = List.of(
            new Progression("Pop: I V vi IV", List.of(0, 4, 5, 3)),
            new Progression("Sad pop: vi IV I V", List.of(5, 3, 0, 4)),
            new Progression("Doo-wop: I vi IV V", List.of(0, 5, 3, 4)),
            new Progression("Jazz: ii V I I", List.of(1, 4, 0, 0)),
            new Progression("Folk: I IV I V", List.of(0, 3, 0, 4)),
            new Progression("Epic: i VI III VII", List.of(0, 5, 2, 6)),
            new Progression("Dark: i iv v i", List.of(0, 3, 4, 0)),
            new Progression("Rock: i VII VI VII", List.of(0, 6, 5, 6)),
            new Progression("Tense: i II i VII", List.of(0, 1, 0, 6)),
            new Progression("Drone: i", List.of(0)));

    final MusicEditorEnvironment environment;
    private final SongTimeline timeline = new SongTimeline(this);
    private final PianoRoll roll = new PianoRoll(this);
    private final StepGrid steps = new StepGrid(this);
    final DockSpace dock = new DockSpace();
    final Widget stepBar = new Widget();
    private final Widget mixerPage = page();
    final Keyframes keyframes = new Keyframes(this);
    final Widget stepEditors = new Widget();
    private EditorActions soundActions;
    private final Dropdown<String> commands = new Dropdown<>(String.class, List.of(""));
    private Map<String, Runnable> commandActions = Map.of();
    private boolean curvesShown;
    private boolean exporting;
    private volatile String exportResult;
    private final Widget effectsPage = page();
    private final EffectChainEditor effects = new EffectChainEditor(this, effectsPage);
    private final Widget automationPage = page();
    private final Widget playtestPage = page();
    private final Widget recordPage = page();
    private final Checkbox recordBox = new Checkbox("Rec", false);
    final Checkbox scriptBox = new Checkbox("Run this script while playing", false);
    final Checkbox captureBox = new Checkbox("Record Game panel slider moves", false);
    final Checkbox quantizeBox = new Checkbox("Line recorded notes up with the grid", true);
    private final NoteRecorder recorder = new NoteRecorder();
    private final Map<Integer, Integer> typedKeys = new HashMap<>();
    private final Queue<MidiKey> midiKeys = new ConcurrentLinkedQueue<>();
    String playtestState = "";
    String midiInput = "";
    private String lastLowerTrack;
    private String trackShape = "";
    private boolean recording;
    private boolean wasScripted;
    private int typingOctave = 5;
    int selectedPad = -1;
    String padFamily;
    private CurveLane automationLane;
    private final Label status = new Label("");
    private final Label timeLabel = new Label("1.1");
    private final TransportButton playButton = new TransportButton(TransportButton.Icon.PLAY, this::togglePlay);
    final Dropdown<String> picker = new Dropdown<>(String.class, List.of(""));
    private final Dropdown<String> midiPicker = new Dropdown<>(String.class, List.of(""));
    private final NumberField bpmField = new NumberField(120).compact().step(1).range(20, 400);
    private final NumberField beatsField = new NumberField(4).compact().step(1).range(1, 16).integer(true);
    private final Dropdown<String> keyPicker = new Dropdown<>(String.class, List.of(NOTE_NAMES));
    private final Dropdown<String> scalePicker = new Dropdown<>(String.class, new ArrayList<>(Scale.names()));
    private final Checkbox loopBox = new Checkbox("Loop", true);
    private final Checkbox keyBox = new Checkbox("Stay in key", true);
    private final Checkbox clickBox = new Checkbox("Click", false);
    private final Checkbox followBox = new Checkbox("Follow", true);
    private final Dropdown<Double> snapPicker = new Dropdown<>(Double.class, SNAPS);
    private final Dropdown<Integer> chordPicker = new Dropdown<>(Integer.class, List.of(1, 3, 4));
    private final Widget trackPage = page();
    final Widget clipPage = page();
    private final Widget chordPage = page();
    private final Widget sectionPage = page();
    private final Widget statePage = page();
    final SectionsPanel sectionsPanel = new SectionsPanel(this, sectionPage);
    final GameStatesPanel gameStatesPanel = new GameStatesPanel(this, statePage);
    final ChordsPanel chordsPanel = new ChordsPanel(this, chordPage);
    final GeneratorPanel generatorPanel = new GeneratorPanel(this);
    final MixerPanel mixerPanel = new MixerPanel(this, mixerPage);
    final DrumKitPanel drumKitPanel = new DrumKitPanel(this);
    final PlaytestPanel playtestPanel = new PlaytestPanel(this, playtestPage);
    final RecordPanel recordPanel = new RecordPanel(this, recordPage);
    final Map<String, Float> liveStates = new HashMap<>();
    private final Set<String> soloed = new HashSet<>();
    private final Map<Long, List<MusicSong.Note>> generatedCache = new HashMap<>();
    private final Map<String, Flash> flashes = new HashMap<>();
    private MusicSong cacheSong;
    private String cacheClip;
    int stateVersion;
    private int cacheVersion;
    private double flashHead = -1;
    private SongDocument document;
    private MusicSong lastSong;
    String id = "";
    String selectedTrack;
    private String familyTrack;
    private String chosenFamily;
    String selectedClip;
    private int selectedPlacement = -1;
    private String problem;
    String message = "";
    private String pendingOpen;
    private MusicSong importWarnedFor;
    private MusicSong closeWarnedFor;
    boolean inspectorDirty;
    private boolean syncing;
    double restBeat;
    private boolean scrubbing;
    private boolean conditionValueShown;
    private EditTarget active;
    private final Widget songFileBar;
    private final Widget songSettingsBar;
    private final Widget songTransport;
    private boolean soundWorkspace;
    private String songLayout = LAYOUT_MUSIC;
    private String soundLayout = LAYOUT_SOUND;
    private Consumer<String> soundOpener;

    public MusicEditorView(MusicEditorEnvironment environment) {
        this.environment = environment;
        style("panel", "panel_border");
        fill();
        padding(Insets.of(4));
        layout(FlexLayout.column(3).align(Align.STRETCH));
        Widget topBar = new Widget();
        topBar.layout(FlexLayout.row(3).align(Align.CENTER));
        WorkspaceTabs tabs = new WorkspaceTabs(this::isSoundWorkspace, this::setSoundWorkspace);
        tabs.width(Length.fill(1));
        topBar.add(tabs);
        commands.width(Length.px(90));
        commands.labels(name -> name.isEmpty() ? "Search" : name);
        commands.setValue("");
        commands.hint("Find any panel, action or effect (Ctrl+P)");
        commands.onChange(this::runCommand);
        topBar.add(commands);
        topBar.add(new Button("Undo", this::undoActive).hint("Step back one edit in this workspace (Ctrl+Z)"));
        topBar.add(new Button("Redo", this::redoActive).hint("Step forward again in this workspace (Ctrl+Y or Ctrl+Shift+Z)"));
        topBar.add(new Button("Save", this::saveActive).hint("Save the song or sound you are working on (Ctrl+S)"));
        add(topBar);
        songFileBar = add(fileBar());
        songSettingsBar = add(songBar());
        timeline.width(Length.FILL);
        timeline.height(Length.FILL);
        timeline.hint("Use + Add track for a new instrument. Drag on a row to draw a clip. Drag clips to move, their right edge to repeat, Ctrl+drag to copy. Right click for more");
        dock.panel("timeline", "Timeline", timeline);
        roll.width(Length.FILL);
        roll.height(Length.FILL);
        roll.hint("Drag to draw notes. Drag the top ruler to move the playhead. Right click for options, Shift+drag selects, wheel scrolls, Ctrl+wheel zooms");
        steps.width(Length.FILL);
        steps.height(Length.FILL);
        steps.hint("Click or drag to paint drum hits. Shift+click a hit to change how hard it plays. Click a drum's name to hear it");
        dock.panel("notes", "Notes", roll);
        stepBar.layout(FlexLayout.row(3).align(Align.CENTER));
        stepBar.width(Length.FILL);
        Widget stepsPage = new Widget();
        stepsPage.width(Length.FILL);
        stepsPage.height(Length.FILL);
        stepsPage.layout(FlexLayout.column(3).align(Align.STRETCH));
        stepsPage.add(stepBar);
        stepEditors.layout(FlexLayout.column(2).align(Align.STRETCH));
        stepsPage.add(stepEditors);
        stepsPage.add(steps);
        dock.panel("steps", "Steps", stepsPage);
        dock.panel("mixer", "Mixer", scrolled(mixerPage));
        dock.panel("effects", "Effects", effectsPage);
        dock.panel("automation", "Automation", scrolled(automationPage));
        dock.panel("playtest", "Playtest", scrolled(playtestPage));
        dock.panel("record", "Record", scrolled(recordPage));
        dock.panel("track", "Track", scrolled(trackPage));
        dock.panel("clip", "Clip", scrolled(clipPage));
        dock.panel("chords", "Chords", scrolled(chordPage));
        dock.panel("parts", "Parts", scrolled(sectionPage));
        dock.panel("game", "Game", scrolled(statePage));
        dock.applyLayout(LAYOUT_MUSIC);
        add(dock);
        songTransport = add(transport());
        refreshPicker();
        refreshMidi();
    }

    private static Widget page() {
        Widget page = new Widget();
        page.padding(Insets.of(3));
        page.width(Length.FILL);
        page.layout(FlexLayout.column(3).align(Align.STRETCH));
        return page;
    }

    private static Widget scrolled(Widget content) {
        ScrollPanel panel = new ScrollPanel();
        panel.fill();
        panel.add(content);
        return panel;
    }

    /** Connects the sound workspace, so the shared bar can act on it and only one thing plays at a time. */
    void linkSound(EditorActions sound) {
        soundActions = sound;
    }

    private EditorActions active() {
        return soundWorkspace && soundActions != null ? soundActions : this;
    }

    private void undoActive() {
        active().undo();
    }

    private void redoActive() {
        active().redo();
    }

    private void saveActive() {
        active().save();
    }

    private Map<String, Runnable> commandList() {
        Map<String, Runnable> list = new LinkedHashMap<>();
        list.put("Save", this::saveActive);
        list.put("Undo", this::undoActive);
        list.put("Redo", this::redoActive);
        list.put("Play or stop the song", this::togglePlay);
        list.put("Go to Song workspace", () -> setSoundWorkspace(false));
        list.put("Go to Sound workspace", () -> setSoundWorkspace(true));
        list.put("Add track", this::addTrack);
        list.put("Add audio track", this::addAudioTrack);
        list.put("Add audio at playhead", () -> chooseAudio(selectedTrack, playheadBeat()));
        list.put("Split clip at playhead", this::splitAtPlayhead);
        list.put("Export WAV", this::exportWav);
        list.put("Export MIDI", this::exportMidi);
        list.put("Show or hide keyframe curves", this::toggleCurves);
        list.put("Edit master effects", this::openMasterEffects);
        for (String panel : dock.panelIds()) {
            list.put("Open panel: " + dock.title(panel), () -> dock.show(panel));
        }
        for (Effects.EffectType type : Effects.types()) {
            list.put("Add effect: " + type.title(), () -> {
                dock.show("effects");
                effects.addEffect(type.id());
            });
        }
        for (EffectPresets.Preset preset : EffectPresets.all()) {
            list.put("Add preset: " + preset.name(), () -> {
                dock.show("effects");
                effects.addPreset(preset.name());
            });
        }
        for (String sound : instruments()) {
            list.put("Use instrument: " + sound, () -> {
                MusicSong.Track track = selectedTrack == null ? null : document.track(selectedTrack);
                if (track != null) {
                    document.setTrack("", track.withSound(sound));
                    inspectorDirty = true;
                }
            });
        }
        return list;
    }

    /** Opens the search over every panel, action, effect and instrument. */
    public void openCommands() {
        if (document == null) {
            return;
        }
        commandActions = commandList();
        List<String> names = new ArrayList<>();
        names.add("");
        names.addAll(commandActions.keySet());
        commands.options(names);
        commands.setValue("");
        commands.open();
    }

    private void runCommand(String name) {
        Runnable action = commandActions.get(name);
        commands.setValue("");
        if (action != null) {
            action.run();
            inspectorDirty = true;
        }
    }

    /** The command names the search would offer. */
    public List<String> commandNames() {
        return List.copyOf(commandList().keySet());
    }

    /** Runs a command by name, as picking it from the search does. */
    public void runCommandNamed(String name) {
        commandActions = commandList();
        runCommand(name);
    }

    /** Changes the drum kit, as its controls do. */
    public void addPad() {
        drumKitPanel.addPad();
    }

    /** Changes the drum kit, as its controls do. */
    public void setPadSound(int pitch, String sound) {
        drumKitPanel.setPadSound(pitch, sound);
    }

    /** Changes the drum kit, as its controls do. */
    public void removePad(int pitch) {
        drumKitPanel.removePad(pitch);
    }

    private void toggleCurves() {
        curvesShown = !curvesShown;
    }

    boolean showsCurves() {
        return curvesShown;
    }

    /** Selects a track and opens its keyframes. */
    void openTrackKeyframes(String trackId) {
        selectTrack(trackId);
        dock.show("automation");
    }

    void showMessage(String text) {
        message = text;
        updateStatus();
    }

    private void exportWav() {
        if (document == null || exporting) {
            return;
        }
        validate();
        if (problem != null) {
            showMessage("Fix the problem before exporting");
            return;
        }
        exporting = true;
        showMessage("Rendering audio...");
        MusicSong song = audible();
        Map<String, Float> states = new HashMap<>(liveStates);
        String name = id.substring(id.indexOf(':') + 1).replace('/', '_');
        Thread worker = new Thread(() -> {
            try {
                exportResult = "Exported to " + environment.exportWav(name, song, states);
            } catch (IOException | RuntimeException e) {
                exportResult = "Export failed. " + e.getMessage();
            }
        }, "Empiric song export");
        worker.setDaemon(true);
        worker.start();
    }

    private Widget fileBar() {
        Widget bar = new Widget();
        bar.layout(FlexLayout.row(3).align(Align.CENTER));
        picker.width(Length.px(170));
        picker.onChange(this::picked);
        bar.add(picker);
        bar.add(SoundEditorView.folderButton(() -> runFolder(() -> environment.openSongFolder(id))).hint("Open the folder this song is saved in"));
        bar.add(new Button("Panels", this::openPanelsMenu).hint("Open or close panels, or switch to a ready-made layout"));
        bar.add(new Button("New", this::newSong).hint("Start a new song"));
        bar.add(new Button("Curves", this::toggleCurves).hint("Show keyframe curves under each track in the timeline"));
        bar.add(gap());
        bar.add(new Label("MIDI").textColor("text_dim"));
        midiPicker.width(Length.px(120));
        midiPicker.labels(name -> name.isEmpty() ? "No files" : name);
        bar.add(midiPicker);
        bar.add(SoundEditorView.folderButton(this::openFolder).hint("Open the MIDI folder, then put files there to import them"));
        bar.add(new Button("Import", this::importMidi).hint("Load the chosen MIDI file as a new song"));
        bar.add(gap());
        bar.add(new Button("Export >", this::openExportMenu).hint("Save this song as a MIDI file or render it to a WAV audio file"));
        return bar;
    }

    private Widget songBar() {
        Widget bar = new Widget();
        bar.layout(FlexLayout.row(3).align(Align.CENTER));
        bar.add(new Label("Tempo").textColor("text_dim"));
        bpmField.width(Length.px(44));
        bpmField.hint("Speed in beats per minute");
        bpmField.onChange(value -> settingsChanged("bpm"));
        bar.add(bpmField);
        bar.add(new Label("Beats").textColor("text_dim"));
        beatsField.width(Length.px(32));
        beatsField.hint("Beats in each bar. 4 fits most music, 3 feels like a waltz");
        beatsField.onChange(value -> settingsChanged("beats"));
        bar.add(beatsField);
        bar.add(new Label("Key").textColor("text_dim"));
        keyPicker.width(Length.px(40));
        keyPicker.hint("The home note the song is built around");
        keyPicker.onChange(value -> settingsChanged("key"));
        bar.add(keyPicker);
        scalePicker.width(Length.px(104));
        scalePicker.labels(MusicEditorView::pretty);
        scalePicker.hint("Which notes sound at home. Major feels bright, minor feels darker");
        scalePicker.onChange(value -> settingsChanged("scale"));
        bar.add(scalePicker);
        loopBox.hint("Start again after the last bar");
        loopBox.onChange(value -> settingsChanged("loop"));
        bar.add(loopBox);
        bar.add(gap());
        keyBox.hint("New and moved notes land on notes of the scale, so they always fit");
        bar.add(keyBox);
        bar.add(new Label("Grid").textColor("text_dim"));
        snapPicker.width(Length.px(58));
        snapPicker.labels(MusicEditorView::snapName);
        snapPicker.setValue(0.25);
        snapPicker.hint("How finely notes line up in time");
        bar.add(snapPicker);
        bar.add(new Label("Draw").textColor("text_dim"));
        chordPicker.width(Length.px(62));
        chordPicker.labels(size -> size == 1 ? "Note" : size == 3 ? "Chord" : "Rich");
        chordPicker.hint("Draw one note, a three note chord, or a richer four note chord");
        bar.add(chordPicker);
        return bar;
    }

    private Widget transport() {
        Widget row = new Widget();
        row.layout(FlexLayout.row(3).align(Align.CENTER));
        row.add(new TransportButton(TransportButton.Icon.RESTART, this::playFromStart).hint("Play from the start (Enter)"));
        row.add(playButton.hint("Play or stop (Space)"));
        row.add(new TransportButton(TransportButton.Icon.STOP, this::stop).hint("Stop (X)"));
        timeLabel.width(Length.px(44));
        row.add(timeLabel);
        recordBox.hint("Record notes into the selected clip while it plays (R). Keys A to K play notes, Z and X change octave");
        recordBox.onChange(this::setRecording);
        row.add(recordBox);
        clickBox.hint("Play a click on every beat. It is never saved into the song");
        clickBox.onChange(value -> refreshSound());
        row.add(clickBox);
        followBox.hint("Scroll to keep the playhead in view");
        row.add(followBox);
        status.textColor("text_dim");
        status.width(Length.fill(1));
        row.add(status);
        return row;
    }

    private static Widget gap() {
        Widget gap = new Widget();
        gap.width(Length.px(6));
        return gap;
    }

    private static Map<String, List<String>> families() {
        Map<String, List<String>> families = new LinkedHashMap<>();
        families.put("Keys", List.of("piano", "electric_piano", "organ", "harpsichord", "clavinet"));
        families.put("Mallets", List.of("bell", "music_box", "marimba", "xylophone", "vibraphone", "kalimba", "glockenspiel", "steel_drum"));
        families.put("Plucked", List.of("pluck", "guitar", "nylon_guitar", "electric_guitar", "harp", "banjo", "pizzicato"));
        families.put("Strings", List.of("strings", "violin", "viola", "cello", "double_bass"));
        families.put("String articulations", List.of("violin_staccato", "violin_tremolo", "pizzicato", "viola_staccato", "viola_tremolo",
                "viola_pizzicato", "cello_staccato", "cello_tremolo", "cello_pizzicato", "double_bass_staccato", "double_bass_tremolo",
                "double_bass_pizzicato"));
        families.put("Winds", List.of("flute", "ocarina", "clarinet", "oboe", "saxophone", "choir"));
        families.put("Brass", List.of("brass", "trumpet", "french_horn", "trombone", "tuba", "synth_brass"));
        families.put("Synths", List.of("saw_lead", "square_lead", "chiptune", "supersaw"));
        families.put("Pads", List.of("pad", "warm_pad", "glass_pad", "dark_pad"));
        families.put("Bass", List.of("bass", "sub_bass", "electric_bass", "upright_bass", "acid_bass", "fm_bass"));
        families.put(SAMPLES, List.of());
        families.put("Drums", List.of("kick", "snare", "closed_hat", "open_hat", "clap", "tom", "rim", "shaker", "crash", "ride"));
        return families;
    }

    static String shortSound(String sound) {
        if (SampleInstruments.isSample(sound)) {
            String sample = SampleInstruments.sampleId(sound);
            return sample.substring(sample.indexOf(':') + 1);
        }
        return sound.substring(sound.indexOf(':') + 1).replaceFirst("^music/", "");
    }

    static String familyOf(String sound) {
        if (SampleInstruments.isSample(sound)) {
            return SAMPLES;
        }
        String name = shortSound(sound);
        for (Map.Entry<String, List<String>> family : FAMILIES.entrySet()) {
            if (family.getValue().contains(name)) {
                return family.getKey();
            }
        }
        return ALL_SOUNDS;
    }

    static String pretty(String name) {
        String spaced = name.replace('_', ' ');
        return spaced.isEmpty() ? spaced : spaced.substring(0, 1).toUpperCase(Locale.ROOT) + spaced.substring(1);
    }

    private static String snapName(double step) {
        if (step == 1) {
            return "Beat";
        }
        if (step == 0.5) {
            return "1/2";
        }
        if (step == 0.25) {
            return "1/4";
        }
        return step == 0.125 ? "1/8" : "Triplet";
    }

    private void refreshPicker() {
        List<String> ids = new ArrayList<>();
        for (DataEntry<MusicSong> entry : EmpiricSounds.MUSIC.entries()) {
            ids.add(entry.id());
        }
        if (!id.isEmpty() && !ids.contains(id)) {
            ids.add(id);
        }
        if (ids.isEmpty()) {
            ids.add("");
        }
        picker.options(ids);
        picker.setValue(id);
    }

    private void refreshMidi() {
        try {
            List<String> files = new ArrayList<>(environment.midiFiles());
            if (files.isEmpty()) {
                files.add("");
            }
            midiPicker.options(files);
            if (!files.contains(midiPicker.value())) {
                midiPicker.setValue(files.getFirst());
            }
        } catch (IOException e) {
            message = "Couldn't read the MIDI folder: " + e.getMessage();
        }
    }

    /** Opens a song by id. An unknown id starts a new song with that id. */
    public boolean open(String newId) {
        MusicSong loaded = EmpiricSounds.MUSIC.get(newId);
        load(newId, loaded == null ? SongDocument.starter(defaultSound()) : loaded);
        message = loaded == null ? "New song" : "";
        updateStatus();
        return true;
    }

    /** Opens a song that isn't in the game's data under an id. */
    public void openSong(String newId, MusicSong song) {
        load(newId, song);
        updateStatus();
    }

    private void load(String newId, MusicSong song) {
        environment.stop();
        id = newId;
        document = new SongDocument(SongDocument.migrated(song));
        lastSong = null;
        pendingOpen = null;
        importWarnedFor = null;
        closeWarnedFor = null;
        restBeat = 0;
        selectedPlacement = -1;
        selectedTrack = song.tracks().isEmpty() ? null : song.tracks().getFirst().id();
        selectedClip = null;
        soloed.clear();
        timeline.clearClipboard();
        liveStates.clear();
        for (String state : song.states().keys()) {
            liveStates.put(state, (float) song.states().getDouble(state, 0));
        }
        if (!song.placements().isEmpty()) {
            select(0);
        } else if (!song.clips().isEmpty()) {
            selectedClip = song.clips().getFirst().id();
        }
        roll.open(selectedClip);
        syncFields();
        refreshPicker();
        inspectorDirty = true;
        validate();
    }

    private String defaultSound() {
        Map<String, SoundDefinition> definitions = EmpiricSounds.DEFINITIONS.definitions();
        if (definitions.containsKey(FALLBACK_SOUND) || EmpiricSounds.instrument(FALLBACK_SOUND) != null) {
            return FALLBACK_SOUND;
        }
        List<String> instruments = instruments();
        return instruments.isEmpty() ? FALLBACK_SOUND : instruments.getFirst();
    }

    static List<String> instruments() {
        List<String> found = new ArrayList<>();
        for (Map.Entry<String, SoundDefinition> entry : EmpiricSounds.DEFINITIONS.definitions().entrySet()) {
            if (entry.getValue().inputIndex("frequency") >= 0) {
                found.add(entry.getKey());
            }
        }
        found.sort(null);
        List<String> samples = new ArrayList<>();
        for (String sample : SoundSamples.ids()) {
            samples.add(SampleInstruments.soundId(sample));
        }
        samples.sort(null);
        found.addAll(samples);
        return found;
    }

    private void syncFields() {
        syncing = true;
        MusicSong song = document.song();
        bpmField.setValue(song.bpm());
        beatsField.setValue((double) song.beatsPerBar());
        scalePicker.setValue(song.scale());
        loopBox.setValue(song.loop());
        try {
            keyPicker.setValue(NOTE_NAMES[Math.floorMod(Pitch.parse(song.key()), 12)]);
        } catch (IllegalArgumentException e) {
            keyPicker.setValue("C");
        }
        syncing = false;
    }

    private void settingsChanged(String field) {
        if (syncing || document == null) {
            return;
        }
        MusicSong song = document.song();
        int octave = 3;
        try {
            octave = Math.floorDiv(Pitch.parse(song.key()), 12) - 1;
        } catch (IllegalArgumentException e) {
            message = "";
        }
        document.setSettings(field, Math.max(1, bpmField.number()), Math.max(1, (int) beatsField.number()), keyPicker.value() + octave, scalePicker.value(), loopBox.value());
    }

    private void picked(String choice) {
        if (syncing || choice == null || choice.isEmpty() || choice.equals(id)) {
            return;
        }
        if (document != null && document.isDirty() && !choice.equals(pendingOpen)) {
            pendingOpen = choice;
            message = id + " has unsaved changes. Pick " + choice + " again to discard them.";
            syncing = true;
            picker.setValue(id);
            syncing = false;
            updateStatus();
            return;
        }
        open(choice);
    }

    private void newSong() {
        String candidate = "empiric:song_1";
        int number = 1;
        while (EmpiricSounds.MUSIC.get(candidate) != null || candidate.equals(id)) {
            number++;
            candidate = "empiric:song_" + number;
        }
        if (document != null && document.isDirty() && !"new".equals(pendingOpen)) {
            pendingOpen = "new";
            message = id + " has unsaved changes. Press New again to discard them.";
            updateStatus();
            return;
        }
        load(candidate, SongDocument.starter(defaultSound()));
        message = "New song. Drag in the piano roll to draw notes";
        updateStatus();
    }

    /** Writes the song to its file. */
    public boolean save() {
        if (document == null) {
            return false;
        }
        validate();
        if (problem != null) {
            message = "Fix the problem before saving";
            updateStatus();
            return false;
        }
        try {
            String path = environment.save(id, document.song());
            document.markSaved();
            message = "Saved to " + path + ". Run /reload to use it in game";
            updateStatus();
            return true;
        } catch (IOException e) {
            message = "Couldn't save: " + e.getMessage();
            updateStatus();
            return false;
        }
    }

    /** Steps back one edit. */
    public boolean undo() {
        if (document == null || !document.undo()) {
            message = "Nothing to undo";
            updateStatus();
            return false;
        }
        afterHistory();
        return true;
    }

    /** Steps forward one undone edit. */
    public boolean redo() {
        if (document == null || !document.redo()) {
            message = "Nothing to redo";
            updateStatus();
            return false;
        }
        afterHistory();
        return true;
    }

    private void afterHistory() {
        if (selectedPlacement >= document.song().placements().size()) {
            selectedPlacement = -1;
        }
        if (selectedClip != null && document.clip(selectedClip) == null) {
            selectedClip = null;
            roll.open(null);
        }
        if (selectedTrack != null && document.track(selectedTrack) == null) {
            selectedTrack = document.song().tracks().isEmpty() ? null : document.song().tracks().getFirst().id();
        }
        syncFields();
        inspectorDirty = true;
        message = "";
        validate();
    }

    /** Loads the MIDI file chosen in the list as a new song. */
    public boolean importMidi() {
        String file = midiPicker.value();
        refreshMidi();
        if (file == null || file.isEmpty() || !file.equals(midiPicker.value())) {
            message = "Put a .mid file in the MIDI folder, then choose it";
            updateStatus();
            return false;
        }
        if (document != null && document.isDirty() && importWarnedFor != document.song()) {
            importWarnedFor = document.song();
            message = id + " has unsaved changes. Press Import again to discard them.";
            updateStatus();
            return false;
        }
        try {
            MidiSongFile.Import imported = MidiSongFile.read(environment.readMidi(file), defaultSound());
            String base = file.toLowerCase(Locale.ROOT).replaceAll("\\.midi?$", "").replaceAll("[^a-z0-9_]+", "_");
            load("empiric:" + (base.isEmpty() ? "imported" : base), imported.song());
            document.markUnsaved();
            int notes = 0;
            for (MusicSong.Clip clip : imported.song().clips()) {
                notes += clip.notes().size();
            }
            message = "Imported " + notes + " notes. Save to keep it" + (imported.warnings().isEmpty() ? "" : ". " + imported.warnings().getFirst());
            updateStatus();
            return true;
        } catch (IOException | DataException e) {
            importWarnedFor = null;
            message = "Couldn't import: " + e.getMessage();
            updateStatus();
            return false;
        }
    }

    /** Writes the song to the MIDI folder. */
    public boolean exportMidi() {
        if (document == null) {
            return false;
        }
        try {
            byte[] file = MidiSongFile.write(document.song());
            String name = id.replace(':', '_').replace('/', '_') + ".mid";
            String path = environment.writeMidi(name, file);
            List<String> warnings = MidiSongFile.exportWarnings(document.song());
            message = "Exported to " + path + (warnings.isEmpty() ? "" : ". " + warnings.getFirst());
            refreshMidi();
            updateStatus();
            return true;
        } catch (IOException | DataException e) {
            message = "Couldn't export: " + e.getMessage();
            updateStatus();
            return false;
        }
    }

    private void openExportMenu() {
        List<ContextEntry> entries = new ArrayList<>();
        entries.add(ContextEntry.of("As MIDI", this::exportMidi));
        entries.add(ContextEntry.of("As WAV", this::exportWav));
        entries.add(ContextEntry.of("Open exports folder", () -> runFolder(environment::openExportsFolder)));
        root().openPopup(new ContextMenu(entries), root().pointerX(), root().pointerY());
    }

    private void runFolder(Runnable open) {
        try {
            open.run();
        } catch (RuntimeException e) {
            showMessage("Couldn't open the folder: " + e.getMessage());
        }
    }

    private void openFolder() {
        try {
            environment.openMidiFolder();
            refreshMidi();
            updateStatus();
        } catch (RuntimeException e) {
            message = "Couldn't open the folder: " + e.getMessage();
            updateStatus();
        }
    }

    private void togglePlay() {
        if (environment.isPlaying()) {
            double heard = environment.beat();
            if (heard >= 0) {
                restBeat = heard;
            }
            stop();
        } else {
            play(restBeat);
        }
    }

    private void playFromStart() {
        restBeat = 0;
        play(0);
    }

    private void play(double beat) {
        if (document == null) {
            return;
        }
        validate();
        if (problem != null) {
            message = "Fix the problem before playing";
            updateStatus();
            return;
        }
        if (soundActions != null) {
            soundActions.stop();
        }
        environment.play(audible(), Math.max(0, beat), new HashMap<>(liveStates));
        lastSong = document.song();
    }

    /** Stops playback. */
    public void stop() {
        environment.stop();
    }

    /** Moves the playhead while it is being dragged. Playback jumps there on release. */
    void scrub(double beat) {
        restBeat = Math.max(0, beat);
        scrubbing = true;
    }

    void endScrub() {
        scrubbing = false;
        if (environment.isPlaying()) {
            play(restBeat);
        }
    }

    boolean isSounding() {
        return environment.isPlaying();
    }

    void activate(EditTarget target) {
        active = target;
    }

    private boolean routeEditKey(int key, int modifiers) {
        return active != null && active.editKey(key, modifiers);
    }

    /** The song as heard, with every track outside the solo set silenced. */
    private MusicSong audible() {
        MusicSong song = document.song();
        List<MusicSong.Track> tracks = new ArrayList<>();
        Set<String> carrying = soloCarriers(song);
        for (MusicSong.Track track : song.tracks()) {
            boolean silent = track.muted() || !soloed.isEmpty() && !soloed.contains(track.id()) && !carrying.contains(track.id());
            tracks.add(track.withMuted(silent));
        }
        List<MusicSong.Clip> clips = song.clips();
        List<MusicSong.Placement> placements = song.placements();
        if (!soloed.isEmpty()) {
            placements = soloPlacements(song, tracks);
        }
        double end = 0;
        for (MusicSong.Placement placement : placements) {
            MusicSong.Clip clip = document.clip(placement.clip());
            end = Math.max(end, placement.beat() + placement.span(clip == null ? 0 : clip.length()));
        }
        if (clickBox.value() && end > 0) {
            int beats = Math.max(1, song.beatsPerBar());
            List<MusicSong.Note> clicks = new ArrayList<>();
            for (int beat = 0; beat < beats; beat++) {
                clicks.add(new MusicSong.Note(beat, 0.1, 60, beat == 0 ? 0.9 : 0.45));
            }
            tracks.add(new MusicSong.Track(CLICK, "Click", Empiric.id("music/rim").toString(), 0.7, 2, false));
            clips = new ArrayList<>(clips);
            clips.add(new MusicSong.Clip(CLICK, "Click", beats, clicks, DataObject.EMPTY));
            placements = new ArrayList<>(placements);
            placements.add(new MusicSong.Placement(CLICK, CLICK, 0, 1, end, DataObject.EMPTY, DataObject.EMPTY, DataObject.EMPTY));
        } else if (soloed.isEmpty()) {
            return song;
        }
        return new MusicSong(song.bpm(), song.beatsPerBar(), song.key(), song.scale(), song.chords(), song.barsPerChord(), song.loop(), song.states(),
                tracks, clips, placements, song.sections(), song.playtest(), song.master());
    }

    private Set<String> soloCarriers(MusicSong song) {
        Set<String> carrying = new HashSet<>();
        for (String id : soloed) {
            addCarriers(document.track(id), carrying);
        }
        return carrying;
    }

    private void addCarriers(MusicSong.Track track, Set<String> carrying) {
        if (track == null) {
            return;
        }
        if (!track.output().isEmpty() && carrying.add(track.output())) {
            addCarriers(document.track(track.output()), carrying);
        }
        for (MusicSong.Send send : track.sends()) {
            if (carrying.add(send.target())) {
                addCarriers(document.track(send.target()), carrying);
            }
        }
    }

    private List<MusicSong.Placement> soloPlacements(MusicSong song, List<MusicSong.Track> tracks) {
        List<MusicSong.Placement> kept = new ArrayList<>();
        for (MusicSong.Placement placement : song.placements()) {
            if (soloed.contains(placement.track())) {
                kept.add(placement);
            }
        }
        return kept;
    }

    private void refreshSound() {
        if (environment.isPlaying() && !environment.update(audible())) {
            play(Math.max(0, environment.beat()));
        }
    }

    /** Turns the beat click on or off. */
    public void setClick(boolean on) {
        clickBox.setValue(on);
        refreshSound();
    }

    private void restartIfPlaying() {
        if (environment.isPlaying()) {
            play(Math.max(0, environment.beat()));
        }
    }

    boolean isSoloed(String track) {
        return soloed.contains(track);
    }

    /** Whether a track can't be heard right now, through its mute or another track's solo. */
    boolean isSilenced(MusicSong.Track track) {
        return track.muted() || !soloed.isEmpty() && !soloed.contains(track.id());
    }

    void toggleSolo(String track) {
        if (!soloed.remove(track)) {
            soloed.add(track);
        }
        restartIfPlaying();
    }

    void toggleMute(String id) {
        MusicSong.Track track = document.track(id);
        if (track != null) {
            document.setTrack("", track.withMuted(!track.muted()));
            restartIfPlaying();
        }
    }

    private void validate() {
        try {
            new SongComposition(document.song());
            problem = null;
        } catch (DataException e) {
            problem = e.getMessage();
        }
    }

    @Override
    protected void tick() {
        if (document == null) {
            return;
        }
        String finished = exportResult;
        if (finished != null) {
            exportResult = null;
            exporting = false;
            showMessage(finished);
        }
        MusicSong song = document.song();
        List<String> trackIds = new ArrayList<>();
        for (MusicSong.Track track : song.tracks()) {
            trackIds.add(track.id());
        }
        String shape = trackIds.toString();
        if (!shape.equals(trackShape)) {
            trackShape = shape;
            inspectorDirty = true;
        }
        MusicSong.Track shown = selectedTrack == null ? null : document.track(selectedTrack);
        String lowerKey = shown == null ? null : shown.id() + (shown.pads().isEmpty() ? "" : "#kit");
        if (!Objects.equals(lowerKey, lastLowerTrack)) {
            lastLowerTrack = lowerKey;
            syncNotesTab();
        }
        drumKitPanel.followKitClip();
        drainMidi();
        if (song != lastSong) {
            boolean first = lastSong == null;
            boolean audioChanged = !first && !audioParts(lastSong).equals(audioParts(song));
            lastSong = song;
            validate();
            updateStatus();
            if (!first && problem == null && environment.isPlaying() && (audioChanged || !environment.update(audible()))) {
                play(Math.max(0, environment.beat()));
            }
        }
        if (inspectorDirty && !isEditingField()) {
            inspectorDirty = false;
            rebuildInspector();
        }
        if (!isEditingField()) {
            effects.sync();
        }
        boolean sounding = environment.isPlaying();
        if (recording && !sounding) {
            setRecording(false);
            recordBox.setValue(false);
        }
        runScript(sounding);
        playButton.icon(sounding ? TransportButton.Icon.PAUSE : TransportButton.Icon.PLAY);
        double beat = playheadBeat();
        int beats = Math.max(1, song.beatsPerBar());
        double at = Math.max(0, beat < 0 ? restBeat : beat);
        timeLabel.setValue((int) Math.floor(at / beats) + 1 + "." + ((int) Math.floor(at % beats) + 1));
        if (sounding && !scrubbing && followBox.value()) {
            timeline.follow(beat);
            double inClip = clipPlayhead();
            if (inClip >= 0) {
                roll.follow(inClip);
            }
        }
    }

    private boolean isEditingField() {
        UiRoot root = root();
        return root != null && root.focused() != null && root.focused().capturesKeyboard();
    }

    /** Handles an editor keybind, leaving keys alone while typing in a field or using a popup. */
    public boolean shortcut(int key, int modifiers) {
        boolean control = Keys.control(modifiers);
        if (control && key == Keys.S) {
            save();
            return true;
        }
        UiRoot root = root();
        if (root == null || !root.popups().isEmpty() || picker.isOpen()) {
            return false;
        }
        Widget focused = root.focused();
        if (focused != null && focused.capturesKeyboard()) {
            return false;
        }
        if (recording && !control && typeNote(key)) {
            return true;
        }
        if (control) {
            if (key == Keys.Y || key == Keys.Z && Keys.shift(modifiers)) {
                redo();
                return true;
            }
            if (key == Keys.Z) {
                undo();
                return true;
            }
            return routeEditKey(key, modifiers);
        }
        if (key == Keys.HOME) {
            scrub(0);
            endScrub();
            return true;
        }
        if (key == Keys.SPACE) {
            togglePlay();
            return true;
        }
        if ((key == Keys.ENTER || key == Keys.KEYPAD_ENTER) && !(focused instanceof Button)) {
            playFromStart();
            return true;
        }
        if (key == Keys.X) {
            stop();
            return true;
        }
        if (focused != null && focused != active) {
            return false;
        }
        return viewKey(key, modifiers) || routeEditKey(key, modifiers);
    }

    private boolean viewKey(int key, int modifiers) {
        if (key == KEY_R) {
            recordBox.setValue(!recordBox.value());
            setRecording(recordBox.value());
            return true;
        }
        if (key == KEY_F) {
            timeline.fit();
            roll.fit();
            return true;
        }
        if (key == KEY_COMMA || key == KEY_PERIOD) {
            int bar = Math.max(1, document.song().beatsPerBar());
            double at = Math.max(0, playheadBeat());
            double target = key == KEY_PERIOD ? (Math.floor(at / bar + 1e-6) + 1) * bar : (Math.ceil(at / bar - 1e-6) - 1) * bar;
            scrub(Math.max(0, target));
            endScrub();
            return true;
        }
        if (selectedTrack != null && document.track(selectedTrack) != null && modifiers == 0) {
            if (key == KEY_M) {
                toggleMute(selectedTrack);
                return true;
            }
            if (key == Keys.S) {
                toggleSolo(selectedTrack);
                return true;
            }
        }
        return false;
    }

    /** Asks to close. With unsaved changes, the first call warns and returns false. */
    public boolean confirmClose() {
        if (document != null && document.isDirty() && closeWarnedFor != document.song()) {
            closeWarnedFor = document.song();
            message = "Unsaved song. Press Escape again to discard it.";
            updateStatus();
            return false;
        }
        return true;
    }

    void updateStatus() {
        String prefix = id.isEmpty() ? "" : id + (document != null && document.isDirty() ? " * " : "  ");
        status.setValue(prefix + (problem != null ? "Problem: " + problem : message));
    }

    /** The scale shown in the toolbar. */
    public String shownScale() {
        return scalePicker.value();
    }

    /** Where a song beat is drawn across the timeline. */
    public int timelineX(double beat) {
        return timeline.screenX(beat);
    }

    /** Where a clip beat is drawn across the piano roll. */
    public int pianoRollX(double beat) {
        return roll.screenX(beat);
    }

    /** How many beats the song lasts, at least one bar. */
    double songBeats() {
        MusicSong song = document.song();
        double end = Math.max(1, song.beatsPerBar());
        for (MusicSong.Placement placement : song.placements()) {
            MusicSong.Clip clip = document.clip(placement.clip());
            end = Math.max(end, placement.beat() + placement.span(clip == null ? 0 : clip.length()));
        }
        return end;
    }

    /** Sets a drum hit, as clicking the step grid does. */
    public void setDrumStep(int pitch, int step, boolean on) {
        steps.setStep(pitch, step, on);
    }

    private void syncNotesTab() {
        MusicSong.Track track = selectedTrack == null ? null : document.track(selectedTrack);
        boolean kit = track != null && !track.pads().isEmpty();
        if (kit && dock.isShowing("notes")) {
            dock.show("steps");
        } else if (!kit && dock.isShowing("steps")) {
            dock.show("notes");
        }
    }

    /** Starts or stops recording into the selected clip. */
    public void setRecording(boolean on) {
        if (on == recording) {
            return;
        }
        if (on) {
            if (selectedClip == null || document.clip(selectedClip) == null) {
                recordBox.setValue(false);
                message = "Select a clip to record into";
                updateStatus();
                return;
            }
            recording = true;
            document.beginGesture();
            message = "Recording. Keys A to K play notes, Z and X change octave";
            updateStatus();
            if (!environment.isPlaying()) {
                play(restBeat);
            }
            return;
        }
        recording = false;
        for (MusicSong.Note note : recorder.releaseAll(recordBeat())) {
            addRecorded(note);
        }
        typedKeys.clear();
        document.endGesture();
        message = "";
        updateStatus();
    }

    private double recordBeat() {
        return Math.max(0, playheadBeat());
    }

    private void pressNote(int pitch, float velocity) {
        previewPitch(pitch);
        if (!recording) {
            return;
        }
        MusicSong.Clip clip = document.clip(selectedClip);
        if (clip == null) {
            return;
        }
        double inClip = clipPlayhead();
        recorder.press(pitch, velocity, inClip >= 0 ? inClip : recordBeat() % clip.length(), recordBeat());
    }

    private void releaseNote(int pitch) {
        MusicSong.Note note = recorder.release(pitch, recordBeat());
        if (note != null && recording) {
            addRecorded(note);
        }
    }

    private void addRecorded(MusicSong.Note note) {
        MusicSong.Clip clip = selectedClip == null ? null : document.clip(selectedClip);
        if (clip == null) {
            return;
        }
        double beat = note.beat();
        double length = note.length();
        if (quantizeBox.value()) {
            double step = snap();
            beat = Math.round(beat / step) * step;
            length = Math.max(step, Math.round(length / step) * step);
        }
        beat = beat >= clip.length() ? beat - clip.length() : beat;
        List<MusicSong.Note> notes = new ArrayList<>(clip.notes());
        notes.add(new MusicSong.Note(beat, length, note.pitch(), note.velocity()));
        document.setNotes(clip.id(), notes);
    }

    private boolean typeNote(int key) {
        if (key == KEY_Z || key == Keys.X) {
            typingOctave = Math.max(1, Math.min(8, typingOctave + (key == Keys.X ? 1 : -1)));
            message = "Typing octave " + typingOctave;
            updateStatus();
            return true;
        }
        for (int i = 0; i < TYPING_KEYS.length; i++) {
            if (TYPING_KEYS[i] == key) {
                if (!typedKeys.containsKey(key)) {
                    int pitch = typingOctave * 12 + i;
                    typedKeys.put(key, pitch);
                    pressNote(pitch, 0.75f);
                }
                return true;
            }
        }
        return false;
    }

    /** Handles a key being let go, for notes held while recording. */
    public boolean keyUp(int key) {
        Integer pitch = typedKeys.remove(key);
        if (pitch == null) {
            return false;
        }
        releaseNote(pitch);
        return true;
    }

    /** Feeds in a key from a MIDI keyboard, as the connected device does. */
    public void midiKey(int pitch, float velocity, boolean on) {
        midiKeys.add(new MidiKey(pitch, velocity, on));
    }

    private void drainMidi() {
        MidiKey key = midiKeys.poll();
        while (key != null) {
            if (key.on()) {
                pressNote(key.pitch(), key.velocity());
            } else {
                releaseNote(key.pitch());
            }
            key = midiKeys.poll();
        }
    }

    /** Lets go of outside devices when the editor closes. */
    public void closeInputs() {
        if (recording) {
            setRecording(false);
            recordBox.setValue(false);
        }
        environment.closeMidiInput();
        midiInput = "";
    }

    private void runScript(boolean sounding) {
        boolean scripted = sounding && scriptBox.value();
        if (wasScripted && !scripted) {
            inspectorDirty = true;
        }
        wasScripted = scripted;
        if (!scripted) {
            return;
        }
        double beat = Math.max(0, environment.beat());
        for (MusicSong.StateCurve curve : document.song().playtest()) {
            if (curve.points().isEmpty()) {
                continue;
            }
            float value = (float) MusicSong.Point.valueAt(curve.points(), beat);
            if (Math.abs(value - liveStates.getOrDefault(curve.state(), Float.NaN)) >= 0.004f || !liveStates.containsKey(curve.state())) {
                liveStates.put(curve.state(), value);
                stateVersion++;
                environment.setState(curve.state(), value);
            }
        }
    }

    /** Turns the playtest script on or off. */
    public void setScriptRunning(boolean on) {
        scriptBox.setValue(on);
    }

    /** The current value of a game state in the editor. */
    public float liveState(String state) {
        return liveStates.getOrDefault(state, 0f);
    }

    void captureState(String state, float value) {
        if (!captureBox.value() || !environment.isPlaying()) {
            return;
        }
        double beat = Math.max(0, environment.beat());
        List<MusicSong.Point> points = new ArrayList<>(scriptPoints(state));
        points.removeIf(point -> Math.abs(point.beat() - beat) < 0.125);
        int at = 0;
        while (at < points.size() && points.get(at).beat() < beat) {
            at++;
        }
        points.add(at, new MusicSong.Point(beat, value));
        setScriptPoints(state, points);
    }

    List<MusicSong.Point> scriptPoints(String state) {
        for (MusicSong.StateCurve curve : document.song().playtest()) {
            if (curve.state().equals(state)) {
                return curve.points();
            }
        }
        return List.of();
    }

    /** Replaces one state's line in the playtest script. */
    public void setScriptPoints(String state, List<MusicSong.Point> points) {
        List<MusicSong.StateCurve> script = new ArrayList<>();
        for (MusicSong.StateCurve curve : document.song().playtest()) {
            if (!curve.state().equals(state)) {
                script.add(curve);
            }
        }
        if (!points.isEmpty()) {
            script.add(new MusicSong.StateCurve(state, List.copyOf(points)));
        }
        document.setPlaytest("playtest_" + state, script);
    }

    /** The timeline widget. */
    public Widget timeline() {
        return timeline;
    }

    /** The piano roll widget. */
    public Widget pianoRoll() {
        return roll;
    }

    public SongDocument document() {
        return document;
    }

    String selectedClip() {
        return selectedClip;
    }

    MusicEditorEnvironment environment() {
        return environment;
    }

    String selectedTrack() {
        return selectedTrack;
    }

    /** The index of the selected clip placement, or -1. */
    public int selectedPlacement() {
        return selectedPlacement;
    }

    boolean inKey() {
        return keyBox.value();
    }

    double snap() {
        return snapPicker.value() == null ? 0.25 : snapPicker.value();
    }

    int chordSize() {
        return chordPicker.value() == null ? 1 : chordPicker.value();
    }

    double noteLength() {
        return snap();
    }

    float noteVelocity() {
        return 0.75f;
    }

    /** Selects a placement and shows its clip. */
    void select(int placement) {
        selectedPlacement = placement;
        MusicSong.Placement chosen = document.song().placements().get(placement);
        selectedClip = chosen.clip();
        selectedTrack = chosen.track();
        roll.open(selectedClip);
        inspectorDirty = true;
    }

    public void selectTrack(String track) {
        selectedTrack = track;
        if (effects != null) {
            effects.leaveMaster();
        }
        inspectorDirty = true;
    }

    void removePlacement(int index) {
        document.removePlacement(index);
        selectedPlacement = -1;
        inspectorDirty = true;
    }

    void removeTrack(String track) {
        document.removeTrack(track);
        selectedPlacement = -1;
        afterHistory();
    }

    void deleteClip(String clip) {
        document.removeClip(clip);
        selectedPlacement = -1;
        afterHistory();
    }

    void makeSeparate(int index) {
        MusicSong.Placement placement = document.song().placements().get(index);
        String copy = document.duplicateClip(placement.clip());
        document.setPlacement(index, placement.withClip(copy));
        select(index);
    }

    /** Starts playing from a beat and leaves the playhead there when it stops. */
    public void playFrom(double beat) {
        restBeat = beat;
        play(beat);
    }

    void addSectionAt(double beat) {
        int beats = Math.max(1, document.song().beatsPerBar());
        document.addSection((int) Math.floor(beat / beats), 4);
        inspectorDirty = true;
    }

    void placementsChanged() {
        if (selectedPlacement >= document.song().placements().size()) {
            selectedPlacement = -1;
        }
        inspectorDirty = true;
    }

    int selectedTrackColor() {
        List<MusicSong.Track> tracks = document.song().tracks();
        for (int i = 0; i < tracks.size(); i++) {
            if (tracks.get(i).id().equals(selectedTrack)) {
                return SongTimeline.TRACK_COLORS[i % SongTimeline.TRACK_COLORS.length];
            }
        }
        return SongTimeline.TRACK_COLORS[0];
    }

    /** A short description of when a placement plays, or an empty string if it always does. */
    String conditionText(MusicSong.Placement placement) {
        return placement.rule().describe();
    }

    /** Whether a placement's conditions hold at the current state sliders. */
    boolean conditionMet(MusicSong.Placement placement) {
        return StateRule.holds(placement.above(), placement.below(), placement.outside(), this::stateValue);
    }

    private List<MusicSong.Note> generatedNotes(int index, int pass) {
        MusicSong song = document.song();
        if (song != cacheSong || stateVersion != cacheVersion || !Objects.equals(selectedClip, cacheClip) || generatedCache.size() > 1024) {
            generatedCache.clear();
            cacheSong = song;
            cacheVersion = stateVersion;
            cacheClip = selectedClip;
        }
        long key = (long) index << 32 | pass & 0xFFFFFFFFL;
        List<MusicSong.Note> cached = generatedCache.get(key);
        if (cached != null) {
            return cached;
        }
        MusicSong.Clip clip;
        double start;
        if (index >= 0 && index < song.placements().size()) {
            MusicSong.Placement placement = song.placements().get(index);
            clip = document.clip(placement.clip());
            start = clip == null ? 0 : placement.origin() + pass * clip.length();
        } else {
            clip = selectedClip == null ? null : document.clip(selectedClip);
            start = clip == null ? 0 : pass * clip.length();
        }
        List<MusicSong.Note> notes = List.of();
        if (clip != null && !clip.melody().keys().isEmpty()) {
            try {
                NoteGenerator.Settings base = NoteGenerator.Settings.read(clip.id(), clip.melody());
                NoteGenerator.Settings settings = SongComposition.keyframedSettings(clip, base, start, this::stateValue);
                float amount = settings.state().isEmpty() ? 0 : (float) stateValue(settings.state());
                notes = NoteGenerator.generate(settings, clip.id(), NoteGenerator.Harmony.of(song), start, clip.length(), pass, amount);
            } catch (DataException e) {
                notes = List.of();
            }
        }
        generatedCache.put(key, notes);
        return notes;
    }

    /** The written and generated notes of one pass through a placement. */
    List<MusicSong.Note> passNotes(int index, int pass) {
        MusicSong.Clip clip = document.clip(document.song().placements().get(index).clip());
        List<MusicSong.Note> generated = generatedNotes(index, pass);
        if (clip == null || generated.isEmpty()) {
            return clip == null ? List.of() : clip.notes();
        }
        List<MusicSong.Note> all = new ArrayList<>(clip.notes());
        all.addAll(generated);
        return all;
    }

    /** The generated notes to show in the piano roll, for the pass the playhead is in. */
    List<MusicSong.Note> rollGenerated() {
        List<MusicSong.Placement> placements = document.song().placements();
        boolean matches = selectedPlacement >= 0 && selectedPlacement < placements.size() && placements.get(selectedPlacement).clip().equals(selectedClip);
        int index = matches ? selectedPlacement : -1;
        return generatedNotes(index, rollPass(index));
    }

    private int rollPass(int index) {
        if (index < 0) {
            return 0;
        }
        MusicSong.Placement placement = document.song().placements().get(index);
        MusicSong.Clip clip = document.clip(placement.clip());
        double beat = playheadBeat();
        if (clip == null || beat < placement.beat() || beat >= placement.beat() + placement.span(clip.length())) {
            return clip == null ? 0 : (int) Math.floor(placement.offset() / clip.length() + 1e-6);
        }
        return (int) Math.floor((beat - placement.origin()) / clip.length());
    }

    /** Lights up the tracks whose notes the playhead just passed. */
    void updateFlashes() {
        double head = environment.isPlaying() && !scrubbing ? environment.beat() : -1;
        if (head < 0) {
            flashHead = -1;
            return;
        }
        double from = flashHead;
        flashHead = head;
        if (from < 0) {
            return;
        }
        if (head < from || head - from > 2) {
            from = Math.max(-0.001, head - 0.05);
        }
        MusicSong song = document.song();
        long now = System.nanoTime();
        for (int i = 0; i < song.placements().size(); i++) {
            MusicSong.Placement placement = song.placements().get(i);
            MusicSong.Clip clip = document.clip(placement.clip());
            MusicSong.Track track = document.track(placement.track());
            if (clip == null || track == null || isSilenced(track) || !conditionMet(placement)) {
                continue;
            }
            double first = placement.beat();
            double last = first + placement.span(clip.length());
            double low = Math.max(from, first - 1e-6);
            double high = Math.min(head, last - 1e-6);
            if (high <= low) {
                continue;
            }
            int firstPass = Math.max(0, (int) Math.floor((low - placement.origin()) / clip.length()));
            int lastPass = (int) Math.floor((high - placement.origin()) / clip.length());
            for (int pass = firstPass; pass <= lastPass; pass++) {
                for (MusicSong.Note note : passNotes(i, pass)) {
                    double at = placement.origin() + pass * clip.length() + note.beat();
                    if (note.beat() < clip.length() && at > low && at <= high) {
                        flashes.put(track.id(), new Flash(now, (float) Math.max(0.45, note.velocity())));
                    }
                }
            }
        }
    }

    /** How brightly a track is lit, from 0 to 1. */
    float flash(String track) {
        Flash flash = flashes.get(track);
        if (flash == null) {
            return 0;
        }
        float age = (System.nanoTime() - flash.nanos()) / 1e9f;
        if (age > FLASH_SECONDS) {
            flashes.remove(track);
            return 0;
        }
        return flash.level() * (1 - age / FLASH_SECONDS);
    }

    private double stateValue(String name) {
        return liveStates.getOrDefault(name, (float) document.song().states().getDouble(name, 0));
    }

    void previewPitch(int pitch) {
        MusicSong.Track track = selectedTrack == null ? null : document.track(selectedTrack);
        if (track == null) {
            return;
        }
        if (track.pads().isEmpty()) {
            environment.previewNote(track.sound(), pitch, 0.7f);
            return;
        }
        for (MusicSong.Pad pad : track.pads()) {
            if (pad.pitch() == pitch) {
                environment.previewNote(pad.sound(), pitch, 0.7f);
            }
        }
    }

    double playheadBeat() {
        return !scrubbing && environment.isPlaying() ? environment.beat() : restBeat;
    }

    /** Whether the clip panel is showing the value of a game state condition. */
    public boolean showsConditionValue() {
        return conditionValueShown;
    }

    /** Makes a placement depend on a game state, or always play if the state is empty. */
    public void choosePlacementState(int index, String state, boolean above, double value) {
        setPlacementRule(index, new StateRule(state, above ? StateRule.Kind.ABOVE : StateRule.Kind.BELOW, value, value));
        inspectorDirty = true;
    }

    private void setPlacementRule(int index, StateRule rule) {
        document.setPlacement(index, document.song().placements().get(index).withRule(rule));
    }

    /** The song beat for a position in the open clip, within the repeat the playhead is in. */
    double songBeatInClip(double clipBeat) {
        if (selectedPlacement < 0 || selectedPlacement >= document.song().placements().size()) {
            return clipBeat;
        }
        MusicSong.Placement placement = document.song().placements().get(selectedPlacement);
        MusicSong.Clip clip = document.clip(placement.clip());
        if (clip == null) {
            return clipBeat;
        }
        double beat = playheadBeat();
        int repeat = 0;
        if (beat >= placement.beat() && beat < placement.beat() + placement.span(clip.length())) {
            repeat = (int) Math.floor((beat - placement.origin()) / clip.length());
        }
        return placement.origin() + repeat * clip.length() + clipBeat;
    }

    /** Where the playhead is inside the open clip, or -1 if it is outside the selected placement. */
    double clipPlayhead() {
        if (selectedPlacement < 0 || selectedPlacement >= document.song().placements().size()) {
            return -1;
        }
        double beat = playheadBeat();
        MusicSong.Placement placement = document.song().placements().get(selectedPlacement);
        MusicSong.Clip clip = document.clip(placement.clip());
        if (clip == null || beat < placement.beat() || beat >= placement.beat() + placement.span(clip.length())) {
            return -1;
        }
        return (beat - placement.origin()) % clip.length();
    }

    private void rebuildInspector() {
        buildTrackPage();
        buildClipPage();
        chordsPanel.build();
        sectionsPanel.build();
        gameStatesPanel.build();
        drumKitPanel.buildStepBar();
        mixerPanel.build();
        buildAutomationPage();
        playtestPanel.build();
        recordPanel.build();
        requestLayout();
    }

    static Widget row(String label, Widget control) {
        Widget row = new Widget();
        row.layout(FlexLayout.row(3).align(Align.CENTER));
        Label text = new Label(label).textColor("text_dim");
        text.width(Length.px(70));
        row.add(text);
        control.width(Length.fill(1));
        row.add(control);
        return row;
    }

    static Label heading(String text) {
        return new Label(text).textColor("text");
    }

    static Label note(String text) {
        Label label = new Label(text).textColor("text_dim").wrap(true);
        label.width(Length.FILL);
        return label;
    }

    static NumberField number(double value, double step, double min, double max, Consumer<Double> change) {
        NumberField field = new NumberField(value).compact().step(step).range(min, max);
        field.onChange(change);
        return field;
    }

    private void buildTrackPage() {
        trackPage.clear();
        trackPage.add(new Button("Add track", this::addTrack).hint("Add an instrument row to the timeline"));
        MusicSong.Track track = selectedTrack == null ? null : document.track(selectedTrack);
        if (track == null) {
            trackPage.add(note("Press + Add track in the timeline to start."));
            return;
        }
        String trackId = track.id();
        TextField name = new TextField(track.name());
        name.onChange(value -> {
            MusicSong.Track current = document.track(trackId);
            if (current != null) {
                document.setTrack("track_name", current.withName(value));
            }
        });
        trackPage.add(row("Name", name));
        if (!track.pads().isEmpty()) {
            trackPage.add(note("This track is a drum kit. Paint its beat in the Steps tab below."));
            trackPage.add(new Button("Use one sound instead", () -> {
                MusicSong.Track current = document.track(trackId);
                if (current != null) {
                    document.setTrack("", current.withPads(List.of()).withSound(defaultSound()));
                    syncNotesTab();
                    inspectorDirty = true;
                }
            }));
        } else if (track.sound().isEmpty()) {
            trackPage.add(note("This track plays audio clips. Its volume, effects and keyframes shape them like any other track."));
            trackPage.add(new Button("Add audio at playhead", () -> chooseAudio(trackId, playheadBeat())).hint("Place a recording from the samples folder"));
            trackPage.add(new Button("Give it an instrument", () -> {
                MusicSong.Track current = document.track(trackId);
                if (current != null) {
                    document.setTrack("", current.withSound(defaultSound()));
                    inspectorDirty = true;
                }
            }).hint("Play notes on this track as well"));
        } else {
            String family = trackId.equals(familyTrack) ? chosenFamily : familyOf(track.sound());
            List<String> familyNames = new ArrayList<>(FAMILIES.keySet());
            familyNames.add(ALL_SOUNDS);
            Dropdown<String> familyPicker = new Dropdown<>(String.class, familyNames);
            familyPicker.setValue(family);
            familyPicker.hint("Narrows the sound list to one kind of instrument");
            familyPicker.onChange(value -> {
                familyTrack = trackId;
                chosenFamily = value;
                inspectorDirty = true;
            });
            trackPage.add(row("Family", familyPicker));
            List<String> sounds = new ArrayList<>();
            for (String candidate : instruments()) {
                if (family.equals(ALL_SOUNDS) || family.equals(familyOf(candidate))) {
                    sounds.add(candidate);
                }
            }
            if (!sounds.contains(track.sound())) {
                sounds.add(track.sound());
            }
            Dropdown<String> sound = new Dropdown<>(String.class, sounds);
            sound.labels(value -> pretty(shortSound(value)));
            sound.setValue(track.sound());
            sound.onChange(value -> {
                MusicSong.Track current = document.track(trackId);
                if (current != null) {
                    String renamed = current.name().matches("Track \\d+") ? pretty(shortSound(value)) : current.name();
                    document.setTrack("", current.withName(renamed).withSound(value));
                    previewPitch(60);
                    inspectorDirty = true;
                }
            });
            trackPage.add(row("Sound", sound));
            if (family.equals(SAMPLES)) {
                trackPage.add(note(sounds.isEmpty() || sounds.equals(List.of(track.sound()))
                        ? "No samples yet. Put Ogg files in the samples folder, then press Rescan."
                        : "A sample plays at its own speed on C4, and faster or slower above and below it."));
                Widget sampleButtons = new Widget();
                sampleButtons.width(Length.FILL);
                sampleButtons.layout(FlexLayout.row(3).align(Align.CENTER));
                sampleButtons.add(new Button("Samples folder", () -> runFolder(environment::openSamplesFolder)).hint("Open the folder in the game directory where Ogg files become samples"));
                sampleButtons.add(new Button("Rescan", () -> {
                    showMessage("Found " + environment.reloadSamples() + " samples");
                    inspectorDirty = true;
                }).hint("Load files added to the samples folder"));
                trackPage.add(sampleButtons);
            }
            if (!SampleInstruments.isSample(track.sound())) {
                trackPage.add(new Button("Edit this sound", () -> editSound(track.sound())).hint("Open this instrument in the Sound tab"));
            }
            trackPage.add(new Button("Make drum kit", () -> {
                MusicSong.Track current = document.track(trackId);
                if (current != null) {
                    document.setTrack("", current.withPads(drumKitPanel.defaultKit()).withPolyphony(Math.max(current.polyphony(), 8)));
                    syncNotesTab();
                    inspectorDirty = true;
                }
            }).hint("Turns this track into a full drum kit with a step grid"));
        }
        Slider volume = new Slider(0, 1.5, 0.01);
        volume.setValue(track.volume());
        volume.onChange(value -> {
            MusicSong.Track current = document.track(trackId);
            if (current != null) {
                document.setTrack("track_volume", current.withVolume(value));
            }
        });
        trackPage.add(keyframes.row("Volume", volume, trackTarget(trackId, "volume")));
        NumberField notes = number(track.polyphony(), 1, 1, 64, value -> {
            MusicSong.Track current = document.track(trackId);
            if (current != null) {
                document.setTrack("track_poly", current.withPolyphony(Math.max(1, value.intValue())));
            }
        });
        notes.integer(true);
        notes.hint("How many notes can ring at once. 1 makes a new note cut off the last, which suits basses");
        trackPage.add(row("Notes at once", notes));
        trackPage.add(new Button("Remove track", () -> {
            removeTrack(trackId);
        }));
    }

    void addTrack() {
        selectedTrack = document.addTrack(defaultSound());
        inspectorDirty = true;
    }

    /** Adds a track for audio clips, which needs no instrument. */
    public void addAudioTrack() {
        String id = document.addTrack("");
        MusicSong.Track track = document.track(id);
        document.setTrack("", track.withName("Audio " + id.substring(id.lastIndexOf('_') + 1)));
        selectedTrack = id;
        inspectorDirty = true;
    }

    /** Opens a list of recordings to place as an audio clip on a track, or on a new audio track if none is given. */
    void chooseAudio(String track, double beat) {
        List<String> recordings = new ArrayList<>(SoundSamples.recordingIds());
        recordings.sort(null);
        List<ContextEntry> entries = new ArrayList<>();
        for (String recording : recordings) {
            String seconds = String.format(Locale.ROOT, "%.1f s", SoundSamples.seconds(recording));
            entries.add(ContextEntry.of(recording + "  " + seconds, () -> addAudio(track, beat, recording)));
        }
        if (!recordings.isEmpty()) {
            entries.add(ContextEntry.SEPARATOR);
        }
        entries.add(ContextEntry.of("Open samples folder", () -> runFolder(environment::openSamplesFolder)));
        entries.add(ContextEntry.of("Look for new files", () -> showMessage("Found " + environment.reloadSamples() + " recordings")));
        root().openPopup(new ContextMenu(entries), root().pointerX(), root().pointerY());
    }

    /**
     * Places a recording as an audio clip.
     *
     * @param track the track to put it on, or null for a new audio track
     * @return the placement's index, or -1 if the recording isn't loaded
     */
    public int addAudio(String track, double beat, String recording) {
        double seconds = SoundSamples.seconds(recording);
        if (!(seconds > 0)) {
            showMessage("Recording " + recording + " isn't loaded");
            return -1;
        }
        MusicSong.Track target = track == null ? null : document.track(track);
        if (target == null) {
            addAudioTrack();
            target = document.track(selectedTrack);
        }
        String name = recording.substring(recording.lastIndexOf('/') + 1);
        name = pretty(name.substring(name.indexOf(':') + 1));
        String clip = document.addAudioClip(recording, name, seconds);
        int index = document.place(target.id(), clip, Math.max(0, beat));
        select(index);
        return index;
    }

    /** Cuts the selected clip in two at the playhead. */
    public void splitAtPlayhead() {
        if (selectedPlacement < 0 || selectedPlacement >= document.song().placements().size()) {
            showMessage("Select a clip to split first");
            return;
        }
        int second = document.splitPlacement(selectedPlacement, playheadBeat());
        if (second < 0) {
            showMessage("Move the playhead inside the selected clip to split it");
            return;
        }
        select(second);
    }

    private static List<Object> audioParts(MusicSong song) {
        Map<String, MusicSong.Clip> audio = new HashMap<>();
        for (MusicSong.Clip clip : song.clips()) {
            if (clip.isAudio()) {
                audio.put(clip.id(), clip);
            }
        }
        List<Object> parts = new ArrayList<>();
        if (audio.isEmpty()) {
            return parts;
        }
        parts.add(song.bpm());
        for (MusicSong.Placement placement : song.placements()) {
            MusicSong.Clip clip = audio.get(placement.clip());
            if (clip != null) {
                parts.add(placement);
                parts.add(clip.audio());
                parts.add(clip.length());
            }
        }
        return parts;
    }

    private void buildAudioClipPage(MusicSong.Clip clip) {
        String clipId = clip.id();
        TextField name = new TextField(clip.name());
        name.onChange(value -> {
            MusicSong.Clip current = document.clip(clipId);
            if (current != null) {
                document.setClip("clip_name", current.withName(value));
            }
        });
        clipPage.add(row("Name", name));
        double seconds = SoundSamples.seconds(clip.audio());
        clipPage.add(note(seconds > 0
                ? String.format(Locale.ROOT, "Plays %s, %.1f seconds, at its own speed whatever the tempo.", clip.audio(), seconds)
                : "Recording " + clip.audio() + " isn't loaded. Put it in the samples folder and look for new files."));
        clipPage.add(note("Drag either edge in the timeline to trim it. Right click it to split it."));
        int index = selectedPlacement;
        MusicSong.Placement placement = index >= 0 && index < document.song().placements().size() ? document.song().placements().get(index) : null;
        if (placement != null && placement.clip().equals(clipId)) {
            double span = placement.span(clip.length());
            Slider volume = new Slider(0, 2, 0.01);
            volume.format(value -> Math.round(value * 100) + "%");
            volume.setValue(placement.volume());
            volume.hint("How loud this clip plays here. 100% is the recording's own level");
            volume.onChange(value -> setLevel(index, value, Double.NaN, Double.NaN));
            clipPage.add(row("Volume", volume));
            Slider fadeIn = new Slider(0, Math.max(0.25, span), 0.25);
            fadeIn.format(value -> String.format(Locale.ROOT, "%.2f beats", value));
            fadeIn.setValue(placement.fadeIn());
            fadeIn.hint("How many beats it takes to rise from silence at its start");
            fadeIn.onChange(value -> setLevel(index, Double.NaN, value, Double.NaN));
            clipPage.add(row("Fade in", fadeIn));
            Slider fadeOut = new Slider(0, Math.max(0.25, span), 0.25);
            fadeOut.format(value -> String.format(Locale.ROOT, "%.2f beats", value));
            fadeOut.setValue(placement.fadeOut());
            fadeOut.hint("How many beats it takes to fall to silence at its end");
            fadeOut.onChange(value -> setLevel(index, Double.NaN, Double.NaN, value));
            clipPage.add(row("Fade out", fadeOut));
            clipPage.add(new Button("Split at playhead", this::splitAtPlayhead).hint("Cut this clip in two where the playhead is"));
        }
        buildConditionControls();
        clipPage.add(new Button("Delete clip", () -> {
            deleteClip(clipId);
        }).hint("Removes it everywhere it is placed"));
    }

    /**
     * Changes an audio placement's volume and fades, as its sliders do. NaN keeps a value as it is.
     */
    public void setLevel(int index, double volume, double fadeIn, double fadeOut) {
        if (index < 0 || index >= document.song().placements().size()) {
            return;
        }
        MusicSong.Placement placement = document.song().placements().get(index);
        double newVolume = Double.isNaN(volume) ? placement.volume() : Math.max(0, volume);
        double newIn = Double.isNaN(fadeIn) ? placement.fadeIn() : Math.max(0, fadeIn);
        double newOut = Double.isNaN(fadeOut) ? placement.fadeOut() : Math.max(0, fadeOut);
        document.setPlacement("audio_level_" + index, index, placement.withLevel(newVolume, newIn, newOut));
    }

    private void buildClipPage() {
        clipPage.clear();
        MusicSong.Clip clip = selectedClip == null ? null : document.clip(selectedClip);
        if (clip == null) {
            clipPage.add(note("Click a clip in the timeline, or drag on a row to draw one."));
            return;
        }
        if (clip.isAudio()) {
            buildAudioClipPage(clip);
            return;
        }
        String clipId = clip.id();
        TextField name = new TextField(clip.name());
        name.onChange(value -> {
            MusicSong.Clip current = document.clip(clipId);
            if (current != null) {
                document.setClip("clip_name", current.withName(value));
            }
        });
        clipPage.add(row("Name", name));
        clipPage.add(note("Drag the bright edge in the piano roll to set how long this clip loops."));
        clipPage.add(new Button("Make separate copy", () -> {
            if (selectedPlacement >= 0) {
                makeSeparate(selectedPlacement);
            } else {
                document.duplicateClip(clipId);
            }
        }).hint("Clips placed more than once share their notes. This gives this one its own"));
        buildConditionControls();
        clipPage.add(heading("Generate notes"));
        boolean generated = !clip.melody().keys().isEmpty();
        Checkbox generate = new Checkbox("Generate this clip", generated);
        generate.hint("Writes a part that follows the song's chords. Its notes show faintly in the piano roll");
        generate.onChange(on -> {
            MusicSong.Clip current = document.clip(clipId);
            if (current != null) {
                document.setClip("", new MusicSong.Clip(clipId, current.name(), current.length(), current.notes(), on ? presetObject(PRESETS.getFirst(), DataObject.EMPTY) : DataObject.EMPTY, current.automation()));
                inspectorDirty = true;
            }
        });
        clipPage.add(generate);
        if (generated) {
            generatorPanel.buildGenerator(clipId, clip);
        }
        clipPage.add(new Button("Delete clip", () -> {
            deleteClip(clipId);
        }).hint("Removes it everywhere it is placed"));
    }

    static DataObject presetObject(Preset preset, DataObject previous) {
        DataNode node = DataNode.object();
        DataNode old = previous.node();
        for (String key : List.of("idea", "lift", "state", "state_chance", "state_velocity", "state_height")) {
            if (previous.has(key)) {
                node.put(key, old.get(key).copy());
            }
        }
        for (String pair : preset.values().split(" ")) {
            int split = pair.indexOf('=');
            String key = pair.substring(0, split);
            String value = pair.substring(split + 1);
            if (value.matches("-?\\d+")) {
                node.put(key, DataNode.of(Integer.parseInt(value)));
            } else if (value.matches("-?\\d+\\.\\d+")) {
                node.put(key, DataNode.of(Double.parseDouble(value)));
            } else {
                node.put(key, DataNode.of(value));
            }
        }
        return DataObject.of(node);
    }

    private void buildConditionControls() {
        conditionValueShown = false;
        if (selectedPlacement < 0 || selectedPlacement >= document.song().placements().size()) {
            return;
        }
        MusicSong.Placement placement = document.song().placements().get(selectedPlacement);
        int index = selectedPlacement;
        clipPage.add(heading("Plays when"));
        addRule(clipPage, placement.rule(), "Always", rule -> setPlacementRule(index, rule));
        conditionValueShown = !placement.rule().state().isEmpty();
    }

    void addRule(Widget page, StateRule rule, String none, Consumer<StateRule> apply) {
        List<String> states = stateChoices();
        if (!states.contains(rule.state())) {
            states.add(rule.state());
        }
        Dropdown<String> state = new Dropdown<>(String.class, states);
        state.labels(value -> value.isEmpty() ? none : value);
        state.setValue(rule.state());
        Dropdown<Integer> kind = Dropdown.indexed("Above", "Below", "Between", "Outside");
        kind.setValue(rule.kind().ordinal());
        NumberField low = new NumberField(rule.low()).compact().step(0.05).range(0, 1);
        NumberField high = new NumberField(rule.high()).compact().step(0.05).range(0, 1);
        Supplier<StateRule> current = () -> new StateRule(state.value(), StateRule.Kind.values()[kind.value()], low.number(), high.number());
        state.onChange(value -> {
            apply.accept(current.get());
            inspectorDirty = true;
        });
        kind.onChange(value -> {
            apply.accept(current.get());
            inspectorDirty = true;
        });
        low.onChange(value -> apply.accept(current.get()));
        high.onChange(value -> apply.accept(current.get()));
        page.add(row("Game state", state));
        if (rule.state().isEmpty()) {
            if (states.size() == 1) {
                page.add(new Button("Create a game state", () -> dock.show("game")).hint("Opens the Game panel, where states are added"));
            }
            return;
        }
        page.add(row("Must be", kind));
        switch (rule.kind()) {
            case ABOVE -> page.add(row("Value", low));
            case BELOW -> page.add(row("Value", high));
            default -> {
                page.add(row("From", low));
                page.add(row("To", high));
            }
        }
    }

    private List<String> stateChoices() {
        List<String> states = new ArrayList<>();
        states.add("");
        states.addAll(document.song().states().keys());
        return states;
    }

    /** Rebuilds the side and lower panels right away. */
    public void rebuildPanels() {
        rebuildInspector();
    }

    /** How many beats the song lasts. */
    public double songLength() {
        return songBeats();
    }

    /** The workspace holding every editor panel. */
    public DockSpace dock() {
        return dock;
    }

    /** Puts back the arrangements saved last time, or the default ones, and shows the song workspace. */
    public void restoreLayout() {
        String saved = environment.loadLayout();
        int split = saved.indexOf(' ');
        String song = split < 0 ? saved : saved.substring(0, split);
        String sound = split < 0 ? "" : saved.substring(split + 1);
        soundWorkspace = false;
        applySongWorkspaceChrome();
        if (song.isEmpty() || !dock.applyLayout(song)) {
            dock.applyLayout(LAYOUT_MUSIC);
        } else {
            removeSoundPanels();
            if (!song.contains("effects") && dock.isOpen("mixer")) {
                dock.dock("effects", "mixer", DockSpace.Zone.CENTER);
            }
            if (!dock.isOpen("timeline") && dock.layoutState().isEmpty()) {
                dock.applyLayout(LAYOUT_MUSIC);
            }
        }
        songLayout = dock.layoutState();
        soundLayout = isSoundLayout(sound) ? sound : LAYOUT_SOUND;
    }

    private void removeSoundPanels() {
        for (String id : dock.panelIds()) {
            if (id.startsWith(SOUND_PANEL) && dock.isOpen(id)) {
                dock.close(id);
            }
        }
    }

    private boolean isSoundLayout(String layout) {
        if (layout.isEmpty() || !layout.contains(SOUND_PANEL)) {
            return false;
        }
        String current = dock.layoutState();
        boolean valid = dock.applyLayout(layout);
        dock.applyLayout(current);
        return valid;
    }

    /** Remembers the current arrangements for next time. */
    public void saveLayout() {
        rememberLayout();
        environment.saveLayout(songLayout + " " + soundLayout);
    }

    private void rememberLayout() {
        if (soundWorkspace) {
            soundLayout = dock.layoutState();
        } else {
            songLayout = dock.layoutState();
        }
    }

    /** Whether the sound workspace is showing instead of the song workspace. */
    public boolean isSoundWorkspace() {
        return soundWorkspace;
    }

    /** Switches between the song workspace and the sound workspace, each keeping its own arrangement. */
    public void setSoundWorkspace(boolean sound) {
        if (sound == soundWorkspace) {
            return;
        }
        rememberLayout();
        soundWorkspace = sound;
        dock.applyLayout(sound ? soundLayout : songLayout);
        applySongWorkspaceChrome();
        requestLayout();
    }

    private void applySongWorkspaceChrome() {
        songFileBar.visible(!soundWorkspace);
        songSettingsBar.visible(!soundWorkspace);
        songTransport.visible(!soundWorkspace);
    }

    /** Sets what opens a sound in the sound workspace, so a track can jump to the sound it plays. */
    public void onEditSound(Consumer<String> opener) {
        soundOpener = opener;
    }

    /** Opens a sound in the sound workspace. */
    public void editSound(String sound) {
        if (soundOpener != null) {
            soundOpener.accept(sound);
        }
        setSoundWorkspace(true);
    }

    /** The menu that adds an effect to the selected track. */
    public Widget effectsAddPicker() {
        return effects.addPicker();
    }

    /** The first EQ curve in the Effects panel, or null. */
    public Widget effectsCurve() {
        return effects.curve();
    }

    /** The on and off button of the effect being edited. */
    public Widget effectsBypass(int index) {
        return effects.bypassButtons().get(index);
    }

    /** Adds a preset to the selected track, as the Presets menu does. */
    public void effectsAddPreset(String name) {
        effects.addPreset(name);
    }

    /** Splits the selected track into a new bus, as the New bus button does. */
    public void effectsNewBus() {
        effects.addBusSend();
    }

    /** The graph of the selected track's effects. */
    public Widget effectsGraph() {
        return effects.graph();
    }

    /** Where an effect's node sits in the graph. */
    public double effectsNodeX(int index) {
        return effects.graph().nodeCenterX(index);
    }

    /** Where an effect's node sits vertically in the graph. */
    public double effectsNodeY(int index) {
        return effects.graph().nodeCenterY(index);
    }

    /** Where an effect's output port is, locally in the graph. */
    public UiPoint effectsOutput(int index) {
        return effects.graph().nodeOutput(index);
    }

    /** Moves an effect within a simple chain. */
    public void effectsMove(int index, int target) {
        effects.moveTo(index, target);
    }

    /** Wires one effect, or the track's sound with -1, into another. */
    public void effectsConnect(int from, int to) {
        effects.graph().connectEffects(from, to);
    }

    /** Wires an effect to the track's output as well. */
    public void effectsConnectOutput(int from) {
        effects.graph().connectToOutput(from);
    }

    private void openPanelsMenu() {
        List<ContextEntry> entries = new ArrayList<>();
        entries.add(ContextEntry.of("Music layout", () -> dock.applyLayout(LAYOUT_MUSIC)));
        entries.add(ContextEntry.of("Mixing layout", () -> dock.applyLayout(LAYOUT_MIXING)));
        for (String id : dock.panelIds()) {
            if (id.startsWith(SOUND_PANEL)) {
                continue;
            }
            boolean open = dock.isOpen(id);
            entries.add(ContextEntry.of((open ? "[x] " : "[  ] ") + dock.title(id), () -> {
                if (open) {
                    dock.close(id);
                } else {
                    dock.show(id);
                }
            }));
        }
        root().openPopup(new ContextMenu(entries), root().pointerX(), root().pointerY());
    }

    /** The step grid widget. */
    public Widget stepGrid() {
        return steps;
    }

    /** The drawn automation curve being shown, or null. */
    public Widget automationLane() {
        return automationLane;
    }

    /** Shows the master output's effects in the Effects panel. */
    public void openMasterEffects() {
        effects.editMaster();
        dock.show("effects");
    }

    /** Whether the Effects panel is showing the master output. */
    public boolean isEditingMasterEffects() {
        return effects.isEditingMaster();
    }

    private void buildAutomationPage() {
        automationPage.clear();
        automationLane = null;
        MusicSong.Track track = selectedTrack == null ? null : document.track(selectedTrack);
        if (track == null) {
            automationPage.add(note("Select a track to see its keyframes."));
            return;
        }
        List<Keyframes.Target> targets = new ArrayList<>();
        for (String target : MusicSong.Automation.MIXER_TARGETS) {
            if (track.automationFor(target) != null) {
                targets.add(trackTarget(track.id(), target));
            }
        }
        for (MusicSong.Pad pad : track.pads()) {
            if (track.automationFor(MusicSong.Automation.PAD_PREFIX + pad.pitch()) != null) {
                targets.add(padTarget(track.id(), pad));
            }
        }
        targets.addAll(effects.keyframeTargets());
        MusicSong.Clip clip = selectedClip == null ? null : document.clip(selectedClip);
        if (clip != null) {
            for (MusicSong.Automation automation : clip.automation()) {
                targets.add(clipTarget(clip.id(), pretty(automation.target()), automation.target(), 0));
            }
        }
        if (targets.isEmpty()) {
            automationPage.add(note("Nothing is keyframed yet. Press the diamond beside any slider or number to tie it to a curve or a game state, and it will be listed here."));
            return;
        }
        for (Keyframes.Target target : targets) {
            automationPage.add(heading(target.label()));
            automationPage.add(keyframes.editor(target, lane -> {
                if (automationLane == null) {
                    automationLane = (CurveLane) lane;
                }
            }));
        }
    }

    Keyframes keyframes() {
        return keyframes;
    }

    /** Rebuilds the panels after a keyframe is added, opened or removed. */
    void keyframesChanged() {
        inspectorDirty = true;
        effects.refresh();
    }

    /** The keyframe diamond of a value, for example {@code track/lead/pan}, or null if it isn't on screen. */
    public Widget keyframeMarker(String id) {
        return keyframes.markerFor(id);
    }

    Keyframes.Target trackTarget(String trackId, String key) {
        MusicSong.Track track = document.track(trackId);
        double value = 0;
        if (track != null) {
            value = switch (key) {
                case "volume" -> track.volume();
                case "pan" -> track.mix().pan();
                case "reverb" -> track.mix().reverb();
                case "echo" -> track.mix().echo();
                case "bass" -> track.mix().bass();
                default -> track.mix().treble();
            };
        }
        return new Keyframes.Target("track/" + trackId + "/" + key, key, pretty(key), targetMin(key), targetMax(key), value,
                () -> automationOf(trackId, key), automation -> setAutomation(trackId, key, automation));
    }

    /** The keyframes of how much of a track is sent to another. */
    Keyframes.Target sendTarget(String trackId, MusicSong.Send send) {
        String key = MusicSong.Automation.SEND_PREFIX + send.target();
        MusicSong.Track receiver = document.track(send.target());
        String name = receiver == null || receiver.name().isEmpty() ? send.target() : receiver.name();
        return new Keyframes.Target("track/" + trackId + "/" + key, key, "Send to " + name, 0, 1.5, send.amount(),
                () -> automationOf(trackId, key), automation -> setAutomation(trackId, key, automation));
    }

    /** Adds an empty track that exists to receive and process other tracks' sound. */
    String addBus() {
        String id = document.addTrack(defaultSound());
        MusicSong.Track bus = document.track(id);
        int number = 1;
        for (MusicSong.Track track : document.song().tracks()) {
            if (track.name().startsWith("Bus ")) {
                number++;
            }
        }
        document.setTrack("", bus.withName("Bus " + number));
        inspectorDirty = true;
        return id;
    }

    Keyframes.Target padTarget(String trackId, MusicSong.Pad pad) {
        String key = MusicSong.Automation.PAD_PREFIX + pad.pitch();
        return new Keyframes.Target("track/" + trackId + "/" + key, key, pad.name() + " level", 0, 1.5, pad.volume(),
                () -> automationOf(trackId, key), automation -> setAutomation(trackId, key, automation));
    }

    MusicSong.Automation automationOf(String trackId, String key) {
        MusicSong.Track track = document.track(trackId);
        return track == null ? null : track.automationFor(key);
    }

    private Keyframes.Target clipTarget(String clipId, String label, String key, double value) {
        return new Keyframes.Target("clip/" + clipId + "/" + key, key, label, clipMin(key), clipMax(key), value, () -> {
            MusicSong.Clip clip = document.clip(clipId);
            return clip == null ? null : clip.automationFor(key);
        }, automation -> setClipAutomation(clipId, key, automation));
    }

    Widget clipRow(String clipId, String label, String key, double value, Widget control) {
        return keyframes.row(label, control, clipTarget(clipId, label, key, value));
    }

    private void setClipAutomation(String clipId, String key, MusicSong.Automation automation) {
        MusicSong.Clip clip = document.clip(clipId);
        if (clip == null) {
            return;
        }
        List<MusicSong.Automation> list = new ArrayList<>();
        for (MusicSong.Automation entry : clip.automation()) {
            if (!entry.target().equals(key)) {
                list.add(entry);
            }
        }
        if (automation != null) {
            list.add(automation);
        }
        document.setClip("keyframe_" + clipId + "_" + key, clip.withAutomation(List.copyOf(list)));
    }

    private static double clipMin(String key) {
        return switch (key) {
            case "low", "high", "start" -> -28;
            case "octave" -> -3;
            case "lift" -> -14;
            case "motif", "move", "octaves" -> 1;
            case "rotate" -> -16;
            case "chord_size" -> 2;
            case "gate", "velocity" -> 0.05;
            default -> 0;
        };
    }

    private static double clipMax(String key) {
        return switch (key) {
            case "low", "high", "start" -> 35;
            case "octave" -> 3;
            case "motif" -> 8;
            case "move" -> 7;
            case "octaves" -> 4;
            case "rotate" -> 16;
            case "chord_size" -> 6;
            case "gate" -> 1.5;
            case "lift" -> 14;
            default -> 1;
        };
    }

    private static double targetMin(String target) {
        return target.equals("pan") ? -1 : 0;
    }

    private static double targetMax(String target) {
        return target.equals("volume") ? 1.5 : 1;
    }

    /** Sets or removes (with null) one automation on a track. */
    public void setAutomation(String trackId, String target, MusicSong.Automation automation) {
        MusicSong.Track track = document.track(trackId);
        if (track == null) {
            return;
        }
        List<MusicSong.Automation> list = new ArrayList<>();
        for (MusicSong.Automation entry : track.automation()) {
            if (!entry.target().equals(target)) {
                list.add(entry);
            }
        }
        if (automation != null) {
            list.add(automation);
        }
        document.setTrack("automation_" + trackId + "_" + target, track.withAutomation(List.copyOf(list)));
    }

    static NumberField integer(int value, int min, int max, Consumer<Integer> change) {
        NumberField field = number(value, 1, min, max, amount -> change.accept(amount.intValue()));
        field.integer(true);
        return field;
    }

}
