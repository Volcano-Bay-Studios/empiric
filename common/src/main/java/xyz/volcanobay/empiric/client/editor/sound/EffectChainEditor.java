package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.data.value.DataObject;
import xyz.volcanobay.empiric.core.sound.fx.EffectPresets;
import xyz.volcanobay.empiric.core.sound.fx.EffectRouting;
import xyz.volcanobay.empiric.core.sound.fx.Effects;
import xyz.volcanobay.empiric.core.sound.fx.MixGraph;
import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.layout.Align;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.layout.Insets;
import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.Dropdown;
import xyz.volcanobay.empiric.core.ui.widget.TextField;
import xyz.volcanobay.empiric.core.ui.widget.Label;
import xyz.volcanobay.empiric.core.ui.widget.ScrollPanel;
import xyz.volcanobay.empiric.core.ui.widget.Slider;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Locale;

/** The Effects panel. It shows the selected track's effects as a graph, with the settings of the chosen effect below. */
final class EffectChainEditor {


    private final MusicEditorView view;
    private final Widget controls = new Widget();
    private final Widget settings = new Widget();
    private final EffectGraphView graph = new EffectGraphView(this);
    private final List<Button> bypassButtons = new ArrayList<>();
    private String shownTrack;
    private List<MusicSong.Effect> shownEffects;
    private String shownOutput;
    private List<MusicSong.Send> shownSends;
    private Dropdown<String> addPicker;
    private EqCurve curve;
    private int selected;
    private int eqBand = 3;
    private boolean stale;
    private boolean editingMaster;
    private boolean namingPreset;
    private List<EffectPresets.Preset> saved;
    private List<MusicSong.Effect> copied;
    private String masterOpenedFrom;

    EffectChainEditor(MusicEditorView view, Widget page) {
        this.view = view;
        page.height(Length.FILL);
        controls.layout(FlexLayout.row(3).align(Align.CENTER));
        settings.width(Length.FILL);
        settings.padding(Insets.of(3));
        settings.layout(FlexLayout.column(3).align(Align.STRETCH));
        ScrollPanel scroll = new ScrollPanel();
        scroll.size(Length.fill(2), Length.FILL);
        scroll.add(settings);
        graph.size(Length.fill(3), Length.FILL);
        Widget body = new Widget();
        body.size(Length.FILL, Length.fill(1));
        body.layout(FlexLayout.row(3).align(Align.STRETCH));
        body.add(graph);
        body.add(scroll);
        page.add(controls);
        page.add(body);
    }

    Dropdown<String> addPicker() {
        return addPicker;
    }

    EqCurve curve() {
        return curve;
    }

    List<Button> bypassButtons() {
        return bypassButtons;
    }

    EffectGraphView graph() {
        return graph;
    }

    int selected() {
        return selected;
    }

    List<MusicSong.Effect> chain() {
        MusicSong.Track track = track();
        return track == null ? List.of() : track.effects();
    }

    String inputSummary() {
        MusicSong.Track track = track();
        if (track == null) {
            return "";
        }
        int incoming = 0;
        for (MusicSong.Track other : view.document().song().tracks()) {
            boolean feeds = other.output().equals(track.id());
            for (MusicSong.Send send : other.sends()) {
                feeds |= send.target().equals(track.id());
            }
            if (feeds) {
                incoming++;
            }
        }
        return incoming == 0 ? nameOf(track) : "+ " + incoming + (incoming == 1 ? " track" : " tracks");
    }

    String outputName() {
        MusicSong.Track track = track();
        if (track == null || track.output().isEmpty()) {
            return "Main";
        }
        MusicSong.Track target = view.document().track(track.output());
        return target == null ? "Main" : nameOf(target);
    }

    private static String nameOf(MusicSong.Track track) {
        return track.name().isEmpty() ? track.id() : track.name();
    }

    /** Rebuilds the panel if the selection or chain changed some other way, such as undo. */
    void sync() {
        MusicSong.Track track = track();
        String id = track == null ? null : track.id();
        List<MusicSong.Effect> effects = track == null ? null : track.effects();
        String output = track == null ? null : track.output();
        boolean sameTrack = id == null ? shownTrack == null : id.equals(shownTrack);
        boolean sameOutput = output == null ? shownOutput == null : output.equals(shownOutput);
        List<MusicSong.Send> sends = track == null ? null : track.sends();
        if (!sameTrack) {
            selected = 0;
        }
        if (stale || !sameTrack || effects != shownEffects || sends != shownSends || !sameOutput) {
            build();
        }
    }

    /** Asks for the panel to be rebuilt on the next update. */
    void refresh() {
        stale = true;
    }

    /** Shows the settings of one EQ band. */
    void selectBand(int band) {
        eqBand = band;
        stale = true;
    }

    int eqBand() {
        return eqBand;
    }

    /** Every keyframed effect setting on the selected track. */
    List<Keyframes.Target> keyframeTargets() {
        List<Keyframes.Target> targets = new ArrayList<>();
        MusicSong.Track track = track();
        if (track == null) {
            return targets;
        }
        for (MusicSong.Send send : track.sends()) {
            if (track.automationFor(MusicSong.Automation.SEND_PREFIX + send.target()) != null) {
                targets.add(view.sendTarget(track.id(), send));
            }
        }
        for (int i = 0; i < track.effects().size(); i++) {
            MusicSong.Effect effect = track.effects().get(i);
            Effects.EffectType type = Effects.type(effect.type());
            if (type == null) {
                continue;
            }
            for (Effects.Param param : type.params()) {
                if (effect.automationFor(param.key()) != null) {
                    targets.add(target(track.id(), i, type, param));
                }
            }
        }
        return targets;
    }

    private Keyframes.Target target(String trackId, int index, Effects.EffectType type, Effects.Param param) {
        double value = params(index).getDouble(param.key(), param.fallback());
        return new Keyframes.Target("fx/" + trackId + "/" + index + "/" + param.key(), param.key(), type.title() + " " + param.label(),
                param.min(), param.max(), value, () -> {
            List<MusicSong.Effect> chain = chain();
            return index < chain.size() ? chain.get(index).automationFor(param.key()) : null;
        }, automation -> setAutomation(index, param.key(), automation));
    }

    private void setAutomation(int index, String key, MusicSong.Automation automation) {
        MusicSong.Track track = track();
        if (track == null || index >= track.effects().size()) {
            return;
        }
        List<MusicSong.Effect> effects = new ArrayList<>(track.effects());
        MusicSong.Effect effect = effects.get(index);
        List<MusicSong.Automation> list = new ArrayList<>();
        for (MusicSong.Automation entry : effect.automation()) {
            if (!entry.target().equals(key)) {
                list.add(entry);
            }
        }
        if (automation != null) {
            list.add(automation);
        }
        effects.set(index, new MusicSong.Effect(effect.type(), effect.enabled(), effect.params(), List.copyOf(list), effect.inputs(), effect.toOutput()));
        shownEffects = effects;
        view.document().setTrack("fxkey_" + track.id() + "_" + index + "_" + key, track.withEffects(effects));
    }

    private MusicSong.Track track() {
        if (view.document() == null) {
            return null;
        }
        String id = view.selectedTrack();
        if (editingMaster && Objects.equals(id, masterOpenedFrom)) {
            return view.document().song().master();
        }
        editingMaster = false;
        return id == null ? null : view.document().track(id);
    }

    /** Shows the master output's effects until another track is selected. */
    void editMaster() {
        editingMaster = true;
        masterOpenedFrom = view.selectedTrack();
        stale = true;
    }

    /** Goes back to showing the selected track's effects. */
    void leaveMaster() {
        if (editingMaster) {
            editingMaster = false;
            stale = true;
        }
    }

    boolean isEditingMaster() {
        return track() != null && MusicSong.MASTER.equals(track().id());
    }

    /** Fills the controls and the chosen effect's settings from the selected track. */
    void build() {
        stale = false;
        controls.clear();
        settings.clear();
        addPicker = null;
        curve = null;
        bypassButtons.clear();
        MusicSong.Track track = track();
        shownTrack = track == null ? null : track.id();
        shownEffects = track == null ? null : track.effects();
        shownOutput = track == null ? null : track.output();
        shownSends = track == null ? null : track.sends();
        graph.show(track);
        if (track == null) {
            settings.add(new Label("Select a track to add effects to it.").textColor("text_dim"));
            settings.requestLayout();
            return;
        }
        addPicker = addMenu();
        addPicker.width(Length.px(110));
        controls.add(addPicker);
        Dropdown<String> presets = presetMenu();
        presets.width(Length.px(90));
        controls.add(presets);
        Dropdown<String> chain = chainMenu();
        chain.width(Length.px(70));
        controls.add(chain);
        TextField presetName = null;
        if (namingPreset) {
            presetName = new TextField();
            presetName.placeholder("Preset name, then Enter");
            presetName.width(Length.px(130));
            presetName.onSubmit(this::savePreset);
            controls.add(presetName);
            controls.add(new Button("Cancel", this::cancelNaming));
        }
        if (MusicSong.MASTER.equals(track.id())) {
            controls.add(new Label("Master: affects the whole song").textColor("text_dim"));
            selected = Math.max(0, Math.min(track.effects().size() - 1, selected));
            if (track.effects().isEmpty()) {
                settings.add(new Label("The master has no effects. Add one to change the whole song.").textColor("text_dim"));
            } else {
                settings.add(card(track, selected));
            }
            controls.requestLayout();
            settings.requestLayout();
            return;
        }
        selected = Math.max(0, Math.min(track.effects().size() - 1, selected));
        if (track.effects().isEmpty()) {
            settings.add(new Label("This track has no effects. Add one to change its sound.").textColor("text_dim"));
        } else {
            settings.add(card(track, selected));
        }
        settings.add(routing(track));
        addSendRows(track);
        controls.requestLayout();
        settings.requestLayout();
        if (presetName != null && controls.root() != null) {
            controls.root().focus(presetName);
        }
    }

    private Widget routing(MusicSong.Track track) {
        Widget row = new Widget();
        row.width(Length.FILL);
        row.layout(FlexLayout.row(3).align(Align.CENTER));
        row.add(new Label("Sends to").textColor("text_dim"));
        Dropdown<String> output = outputPicker(track);
        output.width(Length.fill(1));
        row.add(output);
        row.add(new Button("+ Split", this::addSend).hint("Send a copy of this track's sound to another track as well"));
        row.add(new Button("+ New bus", this::addBusSend).hint("Make an empty track to process this sound, and send a copy to it"));
        return row;
    }

    private Dropdown<String> chainMenu() {
        List<String> options = new ArrayList<>(List.of("", "save", "copy"));
        if (copied != null) {
            options.add("paste");
        }
        Dropdown<String> menu = new Dropdown<>(String.class, options);
        menu.labels(option -> switch (option) {
            case "save" -> "Save as preset";
            case "copy" -> "Copy effects";
            case "paste" -> "Paste effects";
            default -> "Chain";
        });
        menu.setValue("");
        menu.hint("Save, copy or paste this track's whole effect chain");
        menu.onChange(option -> {
            switch (option) {
                case "save" -> {
                    namingPreset = true;
                    stale = true;
                }
                case "copy" -> copyChain();
                case "paste" -> pasteChain();
                default -> {
                }
            }
        });
        return menu;
    }

    private void cancelNaming() {
        namingPreset = false;
        stale = true;
    }

    private void addSendRows(MusicSong.Track track) {
        if (track.sends().isEmpty()) {
            return;
        }
        settings.add(new Label("Copies of this sound").textColor("text_dim"));
        for (int i = 0; i < track.sends().size(); i++) {
            MusicSong.Send send = track.sends().get(i);
            int index = i;
            Slider amount = new Slider(0, 1.5, 0.01);
            amount.setValue(send.amount());
            amount.onChange(value -> setSendAmount(index, value));
            Keyframes.Target target = view.sendTarget(track.id(), send);
            Widget row = view.keyframes().row(target.label().substring("Send to ".length()), amount, target);
            settings.add(row);
            settings.add(new Button("Remove copy", () -> removeSend(index)).hint("Stop sending to this track"));
        }
    }

    private List<String> sendChoices(MusicSong.Track track) {
        MusicSong song = view.document().song();
        List<String> choices = new ArrayList<>();
        for (MusicSong.Track other : song.tracks()) {
            boolean used = other.id().equals(track.output());
            for (MusicSong.Send send : track.sends()) {
                used |= send.target().equals(other.id());
            }
            if (!used && !other.id().equals(track.id()) && !MixGraph.wouldLoop(song, track.id(), other.id())) {
                choices.add(other.id());
            }
        }
        return choices;
    }

    /** Sends a copy of the selected track to the first track that can take it, or to a new bus. */
    void addSend() {
        MusicSong.Track track = track();
        if (track == null) {
            return;
        }
        List<String> choices = sendChoices(track);
        if (choices.isEmpty()) {
            addBusSend();
        } else {
            sendTo(track, choices.getFirst());
        }
    }

    void addBusSend() {
        MusicSong.Track track = track();
        if (track != null) {
            String bus = view.addBus();
            sendTo(view.document().track(track.id()), bus);
        }
    }

    private void sendTo(MusicSong.Track track, String target) {
        List<MusicSong.Send> sends = new ArrayList<>(track.sends());
        sends.add(new MusicSong.Send(target, 1));
        view.document().setTrack("", track.withSends(List.copyOf(sends)));
    }

    private void setSendAmount(int index, double amount) {
        MusicSong.Track track = track();
        if (track == null || index >= track.sends().size()) {
            return;
        }
        List<MusicSong.Send> sends = new ArrayList<>(track.sends());
        sends.set(index, new MusicSong.Send(sends.get(index).target(), amount));
        shownSends = List.copyOf(sends);
        view.document().setTrack("send_" + track.id() + "_" + index, track.withSends(shownSends));
    }

    private void removeSend(int index) {
        MusicSong.Track track = track();
        if (track == null || index >= track.sends().size()) {
            return;
        }
        List<MusicSong.Send> sends = new ArrayList<>(track.sends());
        MusicSong.Send removed = sends.remove(index);
        view.setAutomation(track.id(), MusicSong.Automation.SEND_PREFIX + removed.target(), null);
        view.document().setTrack("", view.document().track(track.id()).withSends(List.copyOf(sends)));
    }

    /** The names of the tracks receiving copies of the selected track's sound. */
    List<String> sendNames() {
        MusicSong.Track track = track();
        List<String> names = new ArrayList<>();
        if (track != null) {
            for (MusicSong.Send send : track.sends()) {
                MusicSong.Track receiver = view.document().track(send.target());
                names.add(receiver == null ? send.target() : nameOf(receiver));
            }
        }
        return names;
    }

    /** Shows one effect's settings. */
    void select(int index) {
        if (index != selected) {
            selected = index;
            build();
            graph.highlight(selected);
        }
    }

    private Dropdown<String> outputPicker(MusicSong.Track track) {
        MusicSong song = view.document().song();
        List<String> options = new ArrayList<>();
        options.add("");
        for (MusicSong.Track other : song.tracks()) {
            if (!other.id().equals(track.id()) && !MixGraph.wouldLoop(song, track.id(), other.id())) {
                options.add(other.id());
            }
        }
        Dropdown<String> picker = new Dropdown<>(String.class, options);
        picker.labels(id -> {
            if (id.isEmpty()) {
                return "Main output";
            }
            MusicSong.Track target = view.document().track(id);
            return target == null ? id : nameOf(target);
        });
        picker.setValue(options.contains(track.output()) ? track.output() : "");
        picker.onChange(this::setOutput);
        return picker;
    }

    /** Sends the selected track's sound into another track, or to the main output if empty. */
    void setOutput(String output) {
        MusicSong.Track track = track();
        if (track == null || track.output().equals(output)) {
            return;
        }
        view.document().setTrack("", track.withOutput(output));
    }

    private Dropdown<String> presetMenu() {
        List<String> names = new ArrayList<>();
        names.add("");
        for (EffectPresets.Preset preset : allPresets()) {
            names.add(preset.name());
        }
        Dropdown<String> picker = new Dropdown<>(String.class, names);
        picker.labels(name -> name.isEmpty() ? "Presets" : name);
        picker.setValue("");
        picker.hint("Adds a ready-made set of effects to the end of this track's chain");
        picker.onChange(name -> {
            if (!name.isEmpty()) {
                addPreset(name);
            }
        });
        return picker;
    }

    private static List<MusicSong.Effect> shifted(List<MusicSong.Effect> chain, int by) {
        int[][] inputs = EffectRouting.inputs(chain);
        boolean[] outputs = EffectRouting.outputs(chain);
        List<MusicSong.Effect> moved = new ArrayList<>();
        for (int i = 0; i < chain.size(); i++) {
            List<Integer> next = new ArrayList<>();
            for (int input : inputs[i]) {
                next.add(input < 0 ? input : input + by);
            }
            moved.add(chain.get(i).withRouting(next.isEmpty() ? List.of(EffectRouting.NONE) : List.copyOf(next), outputs[i]));
        }
        return moved;
    }

    private List<EffectPresets.Preset> allPresets() {
        if (saved == null) {
            saved = new ArrayList<>(view.environment().loadPresets());
        }
        List<EffectPresets.Preset> all = new ArrayList<>(EffectPresets.all());
        all.addAll(saved);
        return all;
    }

    /** Saves the selected track's chain under a name, replacing any saved chain with that name. */
    void savePreset(String name) {
        MusicSong.Track track = track();
        String trimmed = name.trim();
        namingPreset = false;
        stale = true;
        if (track == null || trimmed.isEmpty() || track.effects().isEmpty()) {
            return;
        }
        allPresets();
        saved.removeIf(preset -> preset.name().equals(trimmed));
        saved.add(new EffectPresets.Preset(trimmed, track.effects()));
        try {
            view.environment().savePresets(saved);
            view.showMessage("Saved preset " + trimmed);
        } catch (IOException e) {
            view.showMessage("Couldn't save the preset. " + e.getMessage());
        }
        stale = true;
    }

    /** Remembers the selected track's chain so it can be pasted on another track. */
    void copyChain() {
        MusicSong.Track track = track();
        if (track != null && !track.effects().isEmpty()) {
            copied = track.effects();
            view.showMessage("Copied " + copied.size() + (copied.size() == 1 ? " effect" : " effects"));
            stale = true;
        }
    }

    /** Replaces the selected track's chain with the copied one. */
    void pasteChain() {
        MusicSong.Track track = track();
        if (track != null && copied != null) {
            selected = 0;
            view.document().setTrack("", track.withEffects(copied));
            stale = true;
        }
    }

    /** Adds a preset's effects to the end of the selected track's chain and shows the first. */
    void addPreset(String name) {
        MusicSong.Track track = track();
        if (track == null) {
            return;
        }
        for (EffectPresets.Preset preset : allPresets()) {
            if (preset.name().equals(name)) {
                List<MusicSong.Effect> effects = new ArrayList<>(track.effects());
                selected = effects.size();
                effects.addAll(EffectRouting.isBranched(preset.effects()) || EffectRouting.isBranched(effects) ? shifted(preset.effects(), effects.size()) : preset.effects());
                view.document().setTrack("", track.withEffects(effects));
                stale = true;
                return;
            }
        }
    }

    private Dropdown<String> sourcePicker(MusicSong.Track track, int index, MusicSong.Effect effect) {
        List<String> options = new ArrayList<>();
        options.add("");
        for (MusicSong.Track other : view.document().song().tracks()) {
            if (!other.id().equals(track.id())) {
                options.add(other.id());
            }
        }
        String current = effect.params().getString(Effects.SOURCE, "");
        if (!options.contains(current)) {
            current = "";
        }
        Dropdown<String> picker = new Dropdown<>(String.class, options);
        picker.labels(id -> {
            if (id.isEmpty()) {
                return "Choose a track";
            }
            MusicSong.Track other = view.document().track(id);
            return other == null ? id : nameOf(other);
        });
        picker.setValue(current);
        picker.hint("This track gets quieter whenever the chosen track plays");
        picker.onChange(id -> setSource(index, id));
        return picker;
    }

    /** Sets which track a ducker listens to. */
    void setSource(int index, String source) {
        MusicSong.Track track = track();
        if (track == null || index >= track.effects().size()) {
            return;
        }
        List<MusicSong.Effect> effects = new ArrayList<>(track.effects());
        MusicSong.Effect effect = effects.get(index);
        DataNode node = effect.params().node().copy();
        node.put(Effects.SOURCE, DataNode.of(source));
        effects.set(index, new MusicSong.Effect(effect.type(), effect.enabled(), DataObject.of(node), effect.automation(), effect.inputs(), effect.toOutput()));
        view.document().setTrack("", track.withEffects(effects));
    }

    private Dropdown<String> addMenu() {
        List<String> options = new ArrayList<>();
        options.add("");
        for (Effects.EffectType type : Effects.types()) {
            options.add(type.id());
        }
        Dropdown<String> picker = new Dropdown<>(String.class, options);
        picker.labels(id -> {
            Effects.EffectType type = id.isEmpty() ? null : Effects.type(id);
            return type == null ? "+ Add effect" : type.title();
        });
        picker.setValue("");
        picker.onChange(id -> {
            if (!id.isEmpty()) {
                addEffect(id);
            }
        });
        return picker;
    }

    /** Adds an effect to the end of the selected track's chain and shows it. */
    void addEffect(String type) {
        MusicSong.Track track = track();
        if (track == null) {
            return;
        }
        List<MusicSong.Effect> effects = new ArrayList<>(track.effects());
        effects.add(new MusicSong.Effect(type, true, DataObject.EMPTY));
        selected = effects.size() - 1;
        view.document().setTrack("", track.withEffects(effects));
    }

    void toggle(int index) {
        MusicSong.Track track = track();
        if (track == null || index >= track.effects().size()) {
            return;
        }
        List<MusicSong.Effect> effects = new ArrayList<>(track.effects());
        MusicSong.Effect effect = effects.get(index);
        effects.set(index, new MusicSong.Effect(effect.type(), !effect.enabled(), effect.params(), effect.automation(), effect.inputs(), effect.toOutput()));
        view.document().setTrack("", track.withEffects(effects));
    }

    /** Applies an edit made by wiring the graph. */
    void graphEdited(List<MusicSong.Effect> next) {
        MusicSong.Track track = track();
        if (track == null) {
            return;
        }
        selected = Math.max(0, Math.min(next.size() - 1, selected));
        view.document().setTrack("fx_graph_" + track.id(), track.withEffects(next));
        stale = true;
    }

    void moveTo(int index, int target) {
        MusicSong.Track track = track();
        if (track == null || EffectRouting.isBranched(track.effects()) || index == target || index >= track.effects().size() || target < 0 || target >= track.effects().size()) {
            return;
        }
        List<MusicSong.Effect> effects = new ArrayList<>(track.effects());
        effects.add(target, effects.remove(index));
        selected = target;
        view.document().setTrack("", track.withEffects(effects));
    }

    void remove(int index) {
        MusicSong.Track track = track();
        if (track == null || index >= track.effects().size()) {
            return;
        }
        List<MusicSong.Effect> effects = EffectRouting.remove(track.effects(), index);
        if (selected >= index) {
            selected = Math.max(0, selected - 1);
        }
        view.document().setTrack("", track.withEffects(effects));
    }

    /** Changes settings of one effect, merging repeated changes into one undo step. */
    void setParams(int index, String[] keys, double[] values) {
        MusicSong.Track track = track();
        if (track == null || index >= track.effects().size()) {
            return;
        }
        List<MusicSong.Effect> effects = new ArrayList<>(track.effects());
        MusicSong.Effect effect = effects.get(index);
        DataNode node = effect.params().node().copy();
        for (int i = 0; i < keys.length; i++) {
            node.put(keys[i], DataNode.of(values[i]));
        }
        effects.set(index, new MusicSong.Effect(effect.type(), effect.enabled(), DataObject.of(node), effect.automation(), effect.inputs(), effect.toOutput()));
        shownEffects = effects;
        view.document().setTrack("fx_" + track.id() + "_" + index + "_" + keys[0], track.withEffects(effects));
    }

    DataObject params(int index) {
        MusicSong.Track track = track();
        return track == null || index >= track.effects().size() ? DataObject.EMPTY : track.effects().get(index).params();
    }

    boolean spectrum(double[] frequencies, double[] decibels) {
        return shownTrack != null && view.environment().trackSpectrum(shownTrack, frequencies, decibels);
    }

    private Widget card(MusicSong.Track track, int index) {
        MusicSong.Effect effect = track.effects().get(index);
        Effects.EffectType type = Effects.type(effect.type());
        Widget card = new Widget();
        card.layout(FlexLayout.column(2).align(Align.STRETCH));
        if (track.effects().size() > 1 && !EffectRouting.isBranched(track.effects())) {
            Widget move = new Widget();
            move.layout(FlexLayout.row(3).align(Align.CENTER));
            if (index > 0) {
                move.add(new Button("Earlier", () -> moveTo(index, index - 1)).hint("Move this effect earlier in the chain"));
            }
            if (index < track.effects().size() - 1) {
                move.add(new Button("Later", () -> moveTo(index, index + 1)).hint("Move this effect later in the chain"));
            }
            card.add(move);
        }
        Widget header = new Widget();
        header.layout(FlexLayout.row(3).align(Align.CENTER));
        Button power = new Button(effect.enabled() ? "On" : "Off", () -> toggle(index));
        power.hint("Turn this effect on or off without losing its settings");
        bypassButtons.add(power);
        header.add(power);
        Label title = new Label(type == null ? effect.type() : type.title());
        title.width(Length.fill(1));
        header.add(title);
        header.add(new Button("Remove", () -> remove(index)).hint("Remove this effect"));
        card.add(header);
        if (type == null) {
            return card;
        }
        if (type.id().equals("empiric:eq")) {
            curve = new EqCurve(this, index);
            curve.height(Length.px(110));
            card.add(curve);
            card.add(new Label("Drag a dot to boost or cut. Scroll for width. Right click resets.").textColor("text_dim"));
            int first = (eqBand - 1) * 3;
            for (int i = first; i < first + 3; i++) {
                Effects.Param param = type.params().get(i);
                card.add(view.keyframes().row(param.label(), control(index, effect, param), target(track.id(), index, type, param)));
            }
            return card;
        }
        if (type.id().equals(Effects.DUCK)) {
            card.add(MusicEditorView.row("Listens to", sourcePicker(track, index, effect)));
        }
        for (Effects.Param param : type.params()) {
            card.add(view.keyframes().row(param.label(), control(index, effect, param), target(track.id(), index, type, param)));
        }
        return card;
    }

    private Widget control(int index, MusicSong.Effect effect, Effects.Param param) {
        double value = effect.params().getDouble(param.key(), param.fallback());
        String[] keys = {param.key()};
        if (!param.choices().isEmpty()) {
            Dropdown<Integer> choice = Dropdown.indexed(param.choices().toArray(new String[0]));
            choice.setValue((int) Math.round(value));
            choice.onChange(picked -> setParams(index, keys, new double[]{picked}));
            return choice;
        }
        if (param.log()) {
            double ratio = Math.log(param.max() / param.min());
            Slider slider = new Slider(0, 1, 0.002);
            slider.format(amount -> number(param.min() * Math.exp(amount * ratio)) + param.unit());
            slider.setValue(Math.log(value / param.min()) / ratio);
            slider.onChange(amount -> setParams(index, keys, new double[]{param.min() * Math.exp(amount * ratio)}));
            return slider;
        }
        Slider slider = new Slider(param.min(), param.max(), (param.max() - param.min()) / 200);
        slider.format(amount -> number(amount) + param.unit());
        slider.setValue(value);
        slider.onChange(amount -> setParams(index, keys, new double[]{amount}));
        return slider;
    }

    private static String number(double value) {
        double size = Math.abs(value);
        if (size >= 100) {
            return String.valueOf(Math.round(value));
        }
        return String.format(Locale.ROOT, size >= 10 ? "%.1f" : "%.2f", value);
    }
}
