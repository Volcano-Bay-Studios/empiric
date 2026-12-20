package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.sound.music.SongMigration;
import xyz.volcanobay.empiric.core.ui.Widget;
import xyz.volcanobay.empiric.core.ui.layout.Align;
import xyz.volcanobay.empiric.core.ui.layout.FlexLayout;
import xyz.volcanobay.empiric.core.ui.layout.Length;
import xyz.volcanobay.empiric.core.ui.widget.Button;
import xyz.volcanobay.empiric.core.ui.widget.Label;
import xyz.volcanobay.empiric.core.ui.widget.Slider;
import java.util.function.BiFunction;

/** Shows a fader strip for every track and the master. */
final class MixerPanel {

    private final MusicEditorView view;
    private final Widget page;

    MixerPanel(MusicEditorView view, Widget page) {
        this.view = view;
        this.page = page;
    }

    void build() {
        page.clear();
        MusicSong song = view.document().song();
        if (song.tracks().isEmpty()) {
            page.add(MusicEditorView.note("Add a track to mix it."));
            return;
        }
        page.add(MusicEditorView.note("Pan moves a track left or right. Room and Echo send it to shared reverb and echo tracks. FX opens its effects."));
        page.add(masterStrip(song.master()));
        for (String target : MusicSong.Automation.MIXER_TARGETS) {
            view.keyframes.addOpenEditor(page, view.trackTarget(MusicSong.MASTER, target));
        }
        for (MusicSong.Track track : song.tracks()) {
            String trackId = track.id();
            Widget strip = new Widget();
            strip.layout(FlexLayout.row(3).align(Align.CENTER));
            Button name = new Button(track.name().isEmpty() ? trackId : track.name(), () -> view.selectTrack(trackId));
            name.width(Length.px(72));
            strip.add(name);
            strip.add(new LevelMeter(view, trackId));
            strip.add(new Button(track.muted() ? "Unmute" : "M", () -> {
                view.toggleMute(trackId);
                view.inspectorDirty = true;
            }).hint("Mute"));
            strip.add(new Button(view.isSoloed(trackId) ? "Unsolo" : "S", () -> {
                view.toggleSolo(trackId);
                view.inspectorDirty = true;
            }).hint("Solo"));
            Slider volume = new Slider(0, 1.5, 0.01);
            volume.setValue(track.volume());
            volume.onChange(value -> {
                MusicSong.Track current = view.document().track(trackId);
                if (current != null) {
                    view.document().setTrack("mix_volume_" + trackId, current.withVolume(value));
                }
            });
            addFader(strip, "Vol", volume, view.trackTarget(trackId, "volume"));
            MusicSong.Mix mix = track.mix();
            addFader(strip, "Pan", mixFader(trackId, "pan", -1, mix.pan(), (old, v) -> new MusicSong.Mix(v, old.reverb(), old.echo(), old.bass(), old.treble())), view.trackTarget(trackId, "pan"));
            addFader(strip, "Room", sharedSendFader(track, SongMigration.ROOM), sharedSendTarget(track, SongMigration.ROOM));
            addFader(strip, "Echo", sharedSendFader(track, SongMigration.ECHO), sharedSendTarget(track, SongMigration.ECHO));
            strip.add(new Button(track.effects().isEmpty() ? "FX" : "FX " + track.effects().size(), () -> {
                view.selectTrack(trackId);
                view.dock.show("effects");
            }).hint("Open this track's effects"));
            page.add(strip);
            for (String target : MusicSong.Automation.MIXER_TARGETS) {
                view.keyframes.addOpenEditor(page, view.trackTarget(trackId, target));
            }
            view.keyframes.addOpenEditor(page, sharedSendTarget(track, SongMigration.ROOM));
            view.keyframes.addOpenEditor(page, sharedSendTarget(track, SongMigration.ECHO));
        }
    }

    Widget masterStrip(MusicSong.Track master) {
        Widget strip = new Widget();
        strip.layout(FlexLayout.row(3).align(Align.CENTER));
        Button name = new Button("Master", view::openMasterEffects);
        name.hint("The final output of the whole song. Click to edit its effects");
        name.width(Length.px(72));
        strip.add(name);
        strip.add(new LevelMeter(view, MusicSong.MASTER));
        Slider volume = new Slider(0, 1.5, 0.01);
        volume.setValue(master.volume());
        volume.onChange(value -> view.document().setTrack("mix_volume_master", view.document().song().master().withVolume(value)));
        addFader(strip, "Vol", volume, view.trackTarget(MusicSong.MASTER, "volume"));
        return strip;
    }

    void addFader(Widget strip, String label, Slider slider, Keyframes.Target target) {
        strip.add(new Label(label).textColor("text_dim"));
        slider.width(Length.fill(1));
        strip.add(slider);
        strip.add(view.keyframes.marker(target));
        view.keyframes.lock(slider, target);
    }

    static double sharedAmount(MusicSong.Track track, String bus) {
        for (MusicSong.Send send : track.sends()) {
            if (send.target().equals(bus)) {
                return send.amount();
            }
        }
        return 0;
    }

    Slider sharedSendFader(MusicSong.Track track, String bus) {
        String trackId = track.id();
        Slider slider = new Slider(0, 1, 0.01);
        slider.setValue(sharedAmount(track, bus));
        slider.onChange(amount -> {
            view.document().setSharedSend("mix_" + bus + "_" + trackId, trackId, bus, amount);
        });
        return slider;
    }

    Keyframes.Target sharedSendTarget(MusicSong.Track track, String bus) {
        String trackId = track.id();
        String key = MusicSong.Automation.SEND_PREFIX + bus;
        String label = bus.equals(SongMigration.ROOM) ? "Room" : "Echo";
        return new Keyframes.Target("track/" + trackId + "/" + key, key, label, 0, 1, sharedAmount(track, bus),
                () -> view.automationOf(trackId, key), automation -> {
                    MusicSong.Track current = view.document().track(trackId);
                    if (automation != null && current != null && sharedAmount(current, bus) <= 0) {
                        view.document().setSharedSend("", trackId, bus, 0.001);
                    }
                    view.setAutomation(trackId, key, automation);
                });
    }

    Slider mixFader(String trackId, String key, double min, double value, BiFunction<MusicSong.Mix, Double, MusicSong.Mix> change) {
        Slider slider = new Slider(min, 1, 0.01);
        slider.setValue(value);
        slider.onChange(amount -> {
            MusicSong.Track current = view.document().track(trackId);
            if (current != null) {
                view.document().setTrack("mix_" + key + "_" + trackId, current.withMix(change.apply(current.mix(), amount)));
            }
        });
        return slider;
    }
}
