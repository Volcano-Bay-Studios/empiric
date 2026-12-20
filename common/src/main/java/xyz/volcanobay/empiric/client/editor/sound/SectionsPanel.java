package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.sound.music.StateRule;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.Dropdown;
import xyz.volcanobay.empiric.core.ui.widget.TextField;
import java.util.ArrayList;
import java.util.List;
import xyz.volcanobay.empiric.core.ui.Widget;

/** Edits the song's parts and the rules that jump between them. */
final class SectionsPanel {

    private final MusicEditorView view;
    private final Widget page;

    SectionsPanel(MusicEditorView view, Widget page) {
        this.view = view;
        this.page = page;
    }

    void build() {
        page.clear();
        page.add(MusicEditorView.note("Parts name stretches of the song. A part can jump to another when it ends, depending on the game."));
        page.add(new Button("Add part at playhead", () -> {
            int beats = Math.max(1, view.document().song().beatsPerBar());
            view.document().addSection((int) Math.floor(view.restBeat / beats), 4);
            view.inspectorDirty = true;
        }));
        List<MusicSong.Section> sections = view.document().song().sections();
        List<String> targets = new ArrayList<>();
        targets.add("");
        for (MusicSong.Section section : sections) {
            targets.add(section.name());
        }
        for (int i = 0; i < sections.size(); i++) {
            buildSection(i, sections.get(i), targets);
        }
    }

    void buildSection(int index, MusicSong.Section section, List<String> targets) {
        page.add(MusicEditorView.heading("Part " + (index + 1)));
        TextField name = new TextField(section.name());
        name.onSubmit(value -> {
            String trimmed = value.trim();
            MusicSong.Section current = view.document().song().sections().get(index);
            if (!trimmed.isEmpty() && !trimmed.equals(current.name()) && !targets.contains(trimmed)) {
                view.document().setSection("", index, new MusicSong.Section(trimmed, current.bar(), current.bars(), current.next(), current.branches()));
                view.inspectorDirty = true;
            }
        });
        name.hint("Press Enter to rename");
        page.add(MusicEditorView.row("Name", name));
        page.add(MusicEditorView.row("First bar", MusicEditorView.integer(section.bar() + 1, 1, 9999, value -> {
            MusicSong.Section current = view.document().song().sections().get(index);
            view.document().setSection("section_bar", index, new MusicSong.Section(current.name(), value - 1, current.bars(), current.next(), current.branches()));
        })));
        page.add(MusicEditorView.row("Bars", MusicEditorView.integer(section.bars(), 1, 512, value -> {
            MusicSong.Section current = view.document().song().sections().get(index);
            view.document().setSection("section_bars", index, new MusicSong.Section(current.name(), current.bar(), value, current.next(), current.branches()));
        })));
        Dropdown<String> next = new Dropdown<>(String.class, targets);
        next.labels(value -> value.isEmpty() ? "Carry on" : value);
        next.setValue(section.next());
        next.hint("Where to go when this part ends. Choosing itself repeats it");
        next.onChange(value -> {
            MusicSong.Section current = view.document().song().sections().get(index);
            view.document().setSection("", index, new MusicSong.Section(current.name(), current.bar(), current.bars(), value, current.branches()));
        });
        page.add(MusicEditorView.row("Then", next));
        buildBranch(index, section, targets);
        page.add(new Button("Remove part", () -> {
            view.document().removeSection(index);
            view.inspectorDirty = true;
        }));
    }

    void buildBranch(int index, MusicSong.Section section, List<String> targets) {
        MusicSong.Branch branch = section.branches().isEmpty() ? null : section.branches().getFirst();
        StateRule rule = branch == null ? StateRule.NONE : branch.rule();
        page.add(MusicEditorView.heading("Jump early"));
        view.addRule(page, rule, "Never", changed -> setBranch(index, changed, null, targets));
        if (branch != null) {
            Dropdown<String> target = new Dropdown<>(String.class, targets);
            target.labels(value -> value.isEmpty() ? "Nowhere" : value);
            target.setValue(branch.to());
            target.onChange(value -> {
                setBranch(index, view.document().song().sections().get(index).branches().getFirst().rule(), value, targets);
                view.inspectorDirty = true;
            });
            page.add(MusicEditorView.row("Go to", target));
            buildTransition(index, branch);
        }
    }

    void buildTransition(int index, MusicSong.Branch branch) {
        Dropdown<String> timing = new Dropdown<>(String.class, MusicSong.Branch.TIMINGS);
        timing.labels(value -> switch (value) {
            case MusicSong.Branch.NEXT_BAR -> "Next bar";
            case MusicSong.Branch.NEXT_PHRASE -> "Next 4-bar phrase";
            default -> "When this section ends";
        });
        timing.setValue(branch.timing());
        timing.hint("How quickly the music reacts once the condition is true");
        timing.onChange(value -> setTransition(index, value, null, null, null));
        page.add(MusicEditorView.row("When", timing));
        page.add(MusicEditorView.row("Fade in", MusicEditorView.number(branch.fade(), 0.25, 0, 32, value -> setTransition(index, null, null, null, value))
                .hint("Beats the new section takes to fade in while old notes ring out")));
        List<String> clipIds = new ArrayList<>();
        clipIds.add("");
        for (MusicSong.Clip clip : view.document().song().clips()) {
            clipIds.add(clip.id());
        }
        Dropdown<String> stinger = new Dropdown<>(String.class, clipIds);
        stinger.labels(value -> value.isEmpty() ? "None" : value);
        stinger.setValue(clipIds.contains(branch.stinger()) ? branch.stinger() : "");
        stinger.hint("A short clip played once at the moment of the jump");
        stinger.onChange(value -> {
            setTransition(index, null, value, null, null);
            view.inspectorDirty = true;
        });
        page.add(MusicEditorView.row("Stinger", stinger));
        if (!branch.stinger().isEmpty()) {
            List<String> trackIds = new ArrayList<>();
            for (MusicSong.Track track : view.document().song().tracks()) {
                trackIds.add(track.id());
            }
            Dropdown<String> track = new Dropdown<>(String.class, trackIds);
            track.labels(value -> {
                MusicSong.Track found = view.document().track(value);
                return found == null || found.name().isEmpty() ? value : found.name();
            });
            if (trackIds.contains(branch.stingerTrack())) {
                track.setValue(branch.stingerTrack());
            }
            track.onChange(value -> setTransition(index, null, null, value, null));
            page.add(MusicEditorView.row("Plays on", track));
        }
    }

    void setTransition(int index, String timing, String stinger, String stingerTrack, Double fade) {
        MusicSong.Section current = view.document().song().sections().get(index);
        if (current.branches().isEmpty()) {
            return;
        }
        MusicSong.Branch old = current.branches().getFirst();
        String nextStinger = stinger != null ? stinger : old.stinger();
        String nextTrack = stingerTrack != null ? stingerTrack : old.stingerTrack();
        if (!nextStinger.isEmpty() && nextTrack.isEmpty() && view.selectedTrack != null) {
            nextTrack = view.selectedTrack;
        }
        List<MusicSong.Branch> branches = new ArrayList<>(current.branches());
        branches.set(0, old.withTransition(timing != null ? timing : old.timing(), nextStinger, nextTrack, fade != null ? fade : old.fade()));
        view.document().setSection("section_transition", index, new MusicSong.Section(current.name(), current.bar(), current.bars(), current.next(), List.copyOf(branches)));
    }

    void setBranch(int index, StateRule rule, String to, List<String> targets) {
        MusicSong.Section current = view.document().song().sections().get(index);
        List<MusicSong.Branch> branches = new ArrayList<>(current.branches());
        String destination = to != null ? to : branches.isEmpty() ? "" : branches.getFirst().to();
        MusicSong.Branch previous = branches.isEmpty() ? MusicSong.Branch.DEFAULT : branches.removeFirst();
        if (destination.isEmpty()) {
            for (String target : targets) {
                if (!target.isEmpty() && !target.equals(current.name())) {
                    destination = target;
                    break;
                }
            }
        }
        if (destination.isEmpty() && targets.size() > 1) {
            destination = current.name();
        }
        if (!rule.state().isEmpty() && !destination.isEmpty()) {
            branches.addFirst(MusicSong.Branch.of(destination, rule).withTransition(previous.timing(), previous.stinger(), previous.stingerTrack(), previous.fade()));
        }
        view.document().setSection("section_branch", index, new MusicSong.Section(current.name(), current.bar(), current.bars(), current.next(), branches));
    }
}
