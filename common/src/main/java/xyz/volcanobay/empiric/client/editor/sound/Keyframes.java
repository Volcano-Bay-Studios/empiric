package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.sound.music.Modulators;
import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.ui.Keys;
import xyz.volcanobay.empiric.core.ui.UiCanvas;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.layout.Align;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.layout.Insets;
import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.widget.Dropdown;
import xyz.volcanobay.empiric.core.ui.widget.NumberField;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The editor's one keyframe system. Any value can show a small diamond beside its control. Clicking it ties the value to
 * a drawn curve or a game state, and opens that link's settings under the control. Right clicking removes it.
 */
final class Keyframes {

    private static final int SIZE = 11;
    private static final int LANE_HEIGHT = 56;
    private static final int OFF = 0xFF596170;
    private static final int ON = 0xFFFFD166;
    private static final int OPEN = 0xFF7FE0C3;

    private final MusicEditorView view;
    private final Set<String> open = new HashSet<>();
    private final Map<String, Marker> markers = new HashMap<>();

    /**
     * A value that can be keyframed.
     *
     * @param id identifies it across rebuilds of the panels
     * @param key the automation target stored in the song
     * @param label its name
     * @param min its lowest value
     * @param max its highest value
     * @param value its value without keyframes
     * @param get reads its keyframes, or null
     * @param set writes its keyframes, or removes them with null
     */
    record Target(String id, String key, String label, double min, double max, double value, Supplier<MusicSong.Automation> get, Consumer<MusicSong.Automation> set) {
    }

    Keyframes(MusicEditorView view) {
        this.view = view;
    }

    /** The diamond for a value that is on screen, or null. */
    Widget markerFor(String id) {
        return markers.get(id);
    }

    /** A labelled control with its diamond, and the link's settings under it when open. */
    Widget row(String label, Widget control, Target target) {
        Widget line = MusicEditorView.row(label, control);
        line.add(marker(target));
        lock(control, target);
        if (!open.contains(target.id()) || target.get().get() == null) {
            return line;
        }
        Widget column = new Widget();
        column.layout(FlexLayout.column(2).align(Align.STRETCH));
        column.add(line);
        column.add(editor(target, null));
        return column;
    }

    /** A diamond on its own, for controls in a compact strip. */
    Widget marker(Target target) {
        Marker marker = new Marker(target);
        markers.put(target.id(), marker);
        return marker;
    }

    /** Stops a control being dragged while keyframes are deciding its value. */
    void lock(Widget control, Target target) {
        MusicSong.Automation automation = target.get().get();
        control.enabled(automation == null || !automation.isActive());
    }

    /** Adds a value's link settings to a page if its diamond is open. */
    void addOpenEditor(Widget page, Target target) {
        if (open.contains(target.id()) && target.get().get() != null) {
            page.add(editor(target, null));
        }
    }

    /**
     * The settings of a value's link.
     *
     * @param laneShown receives the curve if one is shown, or may be null
     */
    Widget editor(Target target, Consumer<Widget> laneShown) {
        MusicSong.Automation current = target.get().get();
        Widget box = new Widget();
        box.padding(Insets.of(3));
        box.layout(FlexLayout.column(2).align(Align.STRETCH));
        if (current == null) {
            return box;
        }
        Dropdown<Integer> mode = Dropdown.indexed("Off", "Draw a curve", "Follow a game state", "Move automatically");
        mode.setValue(current.state().isEmpty() ? 1 : Modulators.isModulator(current.state()) ? 3 : 2);
        mode.onChange(value -> changeMode(target, value));
        box.add(MusicEditorView.row("Keyframes", mode));
        if (current.state().isEmpty()) {
            CurveLane lane = new CurveLane(view, target.min(), target.max(), () -> points(target),
                    points -> target.set().accept(new MusicSong.Automation(target.key(), "", target.min(), target.max(), List.copyOf(points))));
            lane.height(Length.px(LANE_HEIGHT));
            lane.width(Length.FILL);
            lane.hint("Click to add a point, drag to move it, right click to remove it");
            box.add(lane);
            if (laneShown != null) {
                laneShown.accept(lane);
            }
            return box;
        }
        if (Modulators.isModulator(current.state())) {
            addModulator(box, target, current);
            return box;
        }
        List<String> names = new ArrayList<>(view.document().song().states().keys());
        if (!names.contains(current.state())) {
            names.add(current.state());
        }
        Dropdown<String> state = new Dropdown<>(String.class, names);
        state.setValue(current.state());
        state.onChange(value -> updateLink(target, value, null, null));
        box.add(MusicEditorView.row("Game state", state));
        double step = (target.max() - target.min()) / 20;
        NumberField low = new NumberField(current.low()).compact().step(step).range(target.min(), target.max());
        low.onChange(value -> updateLink(target, null, value, null));
        box.add(MusicEditorView.row("At 0", low));
        NumberField high = new NumberField(current.high()).compact().step(step).range(target.min(), target.max());
        high.onChange(value -> updateLink(target, null, null, value));
        box.add(MusicEditorView.row("At 1", high));
        return box;
    }

    private void addModulator(Widget box, Target target, MusicSong.Automation current) {
        List<String> shapes = new ArrayList<>(Modulators.SHAPES);
        shapes.add(Modulators.FOLLOW);
        String shown = Modulators.shape(current.state());
        Dropdown<String> shape = new Dropdown<>(String.class, shapes);
        shape.labels(name -> switch (name) {
            case "sine" -> "Smooth wave";
            case "triangle" -> "Triangle";
            case "square" -> "On and off";
            case "saw" -> "Ramp up";
            case "random" -> "Random steps";
            case "drift" -> "Slow drift";
            default -> "Follow a track";
        });
        shape.setValue(shown);
        shape.hint("How the value moves by itself");
        shape.onChange(name -> {
            if (name.equals(Modulators.FOLLOW)) {
                updateLink(target, Modulators.follower(firstTrack()), null, null);
            } else {
                double beats = Modulators.isFollower(target.get().get().state()) ? 4 : Modulators.beats(target.get().get().state());
                updateLink(target, Modulators.timed(name, beats), null, null);
            }
            view.keyframesChanged();
        });
        box.add(MusicEditorView.row("Movement", shape));
        if (Modulators.isFollower(current.state())) {
            List<String> ids = new ArrayList<>();
            for (MusicSong.Track track : view.document().song().tracks()) {
                ids.add(track.id());
            }
            String followed = Modulators.argument(current.state());
            if (!ids.contains(followed)) {
                ids.add(followed);
            }
            Dropdown<String> source = new Dropdown<>(String.class, ids);
            source.labels(id -> {
                MusicSong.Track track = view.document().track(id);
                return track == null || track.name().isEmpty() ? id : track.name();
            });
            source.setValue(followed);
            source.onChange(id -> updateLink(target, Modulators.follower(id), null, null));
            box.add(MusicEditorView.row("Track", source));
        } else {
            NumberField beats = new NumberField(Modulators.beats(current.state())).compact().step(0.25).range(0.25, 128);
            beats.hint("How many beats one full movement takes");
            beats.onChange(value -> updateLink(target, Modulators.timed(Modulators.shape(target.get().get().state()), value), null, null));
            box.add(MusicEditorView.row("Beats", beats));
        }
        double step = (target.max() - target.min()) / 20;
        NumberField low = new NumberField(current.low()).compact().step(step).range(target.min(), target.max());
        low.onChange(value -> updateLink(target, null, value, null));
        box.add(MusicEditorView.row("Lowest", low));
        NumberField high = new NumberField(current.high()).compact().step(step).range(target.min(), target.max());
        high.onChange(value -> updateLink(target, null, null, value));
        box.add(MusicEditorView.row("Highest", high));
    }

    private String firstTrack() {
        List<MusicSong.Track> tracks = view.document().song().tracks();
        return tracks.isEmpty() ? "" : tracks.getFirst().id();
    }

    private List<MusicSong.Point> points(Target target) {
        MusicSong.Automation automation = target.get().get();
        return automation == null ? List.of() : automation.points();
    }

    private void changeMode(Target target, int mode) {
        if (mode == 0) {
            remove(target);
            return;
        }
        if (mode == 1) {
            target.set().accept(seeded(target));
        } else if (mode == 3) {
            target.set().accept(new MusicSong.Automation(target.key(), Modulators.timed("sine", 4), target.min(), target.max(), List.of()));
        } else {
            List<String> names = new ArrayList<>(view.document().song().states().keys());
            target.set().accept(new MusicSong.Automation(target.key(), names.isEmpty() ? "state" : names.getFirst(), target.min(), target.max(), List.of()));
        }
        view.keyframesChanged();
    }

    private static MusicSong.Automation seeded(Target target) {
        double value = Math.max(target.min(), Math.min(target.max(), target.value()));
        return new MusicSong.Automation(target.key(), "", target.min(), target.max(), List.of(new MusicSong.Point(0, value)));
    }

    private void updateLink(Target target, String state, Double low, Double high) {
        MusicSong.Automation current = target.get().get();
        if (current != null) {
            target.set().accept(new MusicSong.Automation(target.key(), state != null ? state : current.state(), low != null ? low : current.low(),
                    high != null ? high : current.high(), current.points()));
        }
    }

    private void remove(Target target) {
        open.remove(target.id());
        target.set().accept(null);
        view.keyframesChanged();
    }

    private void press(Target target) {
        if (target.get().get() == null) {
            target.set().accept(seeded(target));
            open.add(target.id());
        } else if (!open.remove(target.id())) {
            open.add(target.id());
        }
        view.keyframesChanged();
    }

    private final class Marker extends Widget {

        private final Target target;

        private Marker(Target target) {
            this.target = target;
            width(Length.px(SIZE));
            height(Length.px(SIZE));
            hint("Keyframe: tie this to a curve, a game state or automatic movement. Right click removes it");
        }

        @Override
        protected boolean interactive() {
            return true;
        }

        @Override
        protected boolean pointerDown(double x, double y, int button) {
            if (button == Keys.LEFT_BUTTON) {
                Keyframes.this.press(target);
                return true;
            }
            if (button == Keys.RIGHT_BUTTON && target.get().get() != null) {
                Keyframes.this.remove(target);
                return true;
            }
            return false;
        }

        @Override
        protected void draw(UiCanvas canvas, float partialTick) {
            boolean active = target.get().get() != null;
            int color = !active ? OFF : open.contains(target.id()) ? OPEN : ON;
            int middle = SIZE / 2;
            for (int row = 0; row < SIZE; row++) {
                int reach = middle - Math.abs(row - middle);
                if (active) {
                    canvas.fill(middle - reach, row, middle + reach + 1, row + 1, color);
                } else {
                    canvas.fill(middle - reach, row, middle - reach + 1, row + 1, color);
                    canvas.fill(middle + reach, row, middle + reach + 1, row + 1, color);
                }
            }
        }
    }
}
