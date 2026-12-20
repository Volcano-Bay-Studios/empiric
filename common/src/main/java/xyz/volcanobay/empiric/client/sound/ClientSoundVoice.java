package xyz.volcanobay.empiric.client.sound;

import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.api.sound.EmpiricSounds;
import xyz.volcanobay.empiric.core.sound.ManagedVoice;
import xyz.volcanobay.empiric.core.sound.fx.MixGraph;
import xyz.volcanobay.empiric.core.sound.SoundDefinition;
import xyz.volcanobay.empiric.core.sound.music.MusicMix;

/** A procedural sound playing on this client. Call its methods on the client thread. */
public final class ClientSoundVoice extends ManagedVoice {

    final int id;
    final SoundSource category;
    final float range;
    final Vector3d worldPosition = new Vector3d();
    final Vector3d lastPosition = new Vector3d();
    Entity entity;
    OpenAlSoundOutput.Slot slot;
    boolean hasLastPosition;
    float gain;
    volatile float x;
    volatile float y;
    volatile float z;
    volatile float velocityX;
    volatile float velocityY;
    volatile float velocityZ;
    volatile float sourceGain;
    volatile float muffle;
    volatile boolean mixed;
    volatile MixGraph.Channel mixChannel;
    float mixedGain = Float.NaN;
    volatile float pan;
    volatile float reverbSend;
    volatile float echoSend;
    volatile float bass = 1;
    volatile float treble = 1;

    ClientSoundVoice(int id, SoundDefinition definition, long seed, SoundSource category, float range) {
        super(definition, seed, lodOf(definition));
        this.id = id;
        this.category = category;
        this.range = range;
        setBus(category.ordinal());
    }

    private static SoundDefinition lodOf(SoundDefinition definition) {
        String lod = definition.graph().lod();
        return lod.isEmpty() ? null : EmpiricSounds.DEFINITIONS.definition(lod);
    }

    public int id() {
        return id;
    }

    public SoundSource category() {
        return category;
    }

    /** Whether the sound has a world position. */
    public boolean isPositional() {
        return range > 0;
    }

    /** Moves the sound and stops it following an entity. */
    public void setPosition(double newX, double newY, double newZ) {
        entity = null;
        worldPosition.set(newX, newY, newZ);
    }

    /** @param gain the volume, where 1 is unchanged */
    public void setGain(float gain) {
        this.gain = Math.max(0, gain);
    }

    /** @param muffle how much high frequency is removed, from 0 (none) to 1 (fully muffled) */
    public void setMuffle(float muffle) {
        this.muffle = Math.max(0, Math.min(1, muffle));
    }

    /** Applies a music track's mix. */
    void applyMix(MusicMix mix) {
        setGain(mix.gain());
        pan = mix.pan();
        reverbSend = mix.reverb();
        echoSend = mix.echo();
        bass = mix.bass();
        treble = mix.treble();
        mixed = true;
    }

    /** Changes a definition input. An unknown name is ignored. */
    public void set(String input, float value) {
        ClientSoundSystem.setInput(this, input, value);
    }

    /** Releases the sound. Its envelopes play out, or it fades quickly if it has none. */
    public void stop() {
        ClientSoundSystem.stop(this);
    }
}
