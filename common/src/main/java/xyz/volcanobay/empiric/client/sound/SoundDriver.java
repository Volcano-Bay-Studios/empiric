package xyz.volcanobay.empiric.client.sound;

import net.minecraft.sounds.SoundSource;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.api.sound.ProceduralSound;
import xyz.volcanobay.empiric.api.sound.SoundPlay;
import xyz.volcanobay.empiric.core.sound.SoundAggregator;

import java.util.HashMap;
import java.util.Map;

/**
 * Keeps one long-lived voice per group of emitters, such as one for all the leaks in a room, and updates it from
 * client state. Call {@link #begin}, then {@link #emit} for each emitter, then {@link #end}, once per client tick or
 * frame. No packets are sent.
 */
public final class SoundDriver {

    private static final int GRACE_UPDATES = 10;

    private final ProceduralSound sound;
    private final SoundSource category;
    private final float range;
    private final String[] inputs;
    private final SoundAggregator aggregator;
    private final Map<Long, ClientSoundVoice> voices = new HashMap<>();

    /**
     * @param category the volume slider the voices follow
     * @param range    the distance in blocks at which a voice fades to silence
     * @param inputs   the definition inputs, in the order {@link #emit} supplies them
     */
    public SoundDriver(ProceduralSound sound, SoundSource category, float range, String... inputs) {
        this.sound = sound;
        this.category = category;
        this.range = range;
        this.inputs = inputs;
        this.aggregator = new SoundAggregator(inputs.length, GRACE_UPDATES);
    }

    /** Starts a new update. */
    public void begin() {
        aggregator.begin();
    }

    /**
     * Adds one emitter.
     *
     * @param group  emitters with the same group share a voice
     * @param gain   the emitter's volume
     * @param values the input values, in constructor order
     */
    public void emit(long group, double x, double y, double z, float gain, float... values) {
        aggregator.add(group, x, y, z, gain, values);
    }

    /** Applies the update, starting, changing and releasing voices as needed. */
    public void end() {
        aggregator.end(this::release);
        for (SoundAggregator.Group group : aggregator.groups()) {
            ClientSoundVoice voice = voices.get(group.key());
            if (voice != null && voice.isFinished()) {
                voices.remove(group.key());
                voice = null;
            }
            if (voice == null) {
                if (group.gain() > 0) {
                    start(group);
                }
                continue;
            }
            voice.setPosition(group.x(), group.y(), group.z());
            voice.setGain(group.gain());
            if (group.gain() > 0) {
                for (int i = 0; i < inputs.length; i++) {
                    voice.set(inputs[i], group.input(i));
                }
            }
        }
    }

    /** Releases every voice. */
    public void stop() {
        for (ClientSoundVoice voice : voices.values()) {
            voice.stop();
        }
        voices.clear();
        aggregator.begin();
        for (int i = 0; i <= GRACE_UPDATES; i++) {
            aggregator.end(key -> {
            });
        }
    }

    /** How many voices this driver holds. */
    public int voiceCount() {
        return voices.size();
    }

    private void start(SoundAggregator.Group group) {
        SoundPlay play = sound.at(new Vector3d(group.x(), group.y(), group.z())).category(category).range(range).gain(group.gain());
        for (int i = 0; i < inputs.length; i++) {
            play.input(inputs[i], group.input(i));
        }
        ClientSoundVoice voice = ClientSounds.play(play);
        if (voice != null) {
            voices.put(group.key(), voice);
        }
    }

    private void release(long key) {
        ClientSoundVoice voice = voices.remove(key);
        if (voice != null) {
            voice.stop();
        }
    }
}
