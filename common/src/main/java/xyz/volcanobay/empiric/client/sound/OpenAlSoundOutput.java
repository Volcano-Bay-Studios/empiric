package xyz.volcanobay.empiric.client.sound;

import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;
import org.lwjgl.openal.EXTFloat32;
import org.lwjgl.system.MemoryUtil;
import xyz.volcanobay.empiric.api.sound.SoundSourceHook;
import xyz.volcanobay.empiric.core.sound.fx.MixGraph;
import xyz.volcanobay.empiric.core.sound.ManagedVoice;
import xyz.volcanobay.empiric.core.sound.SoundBusSettings;
import xyz.volcanobay.empiric.core.sound.SoundFormat;
import xyz.volcanobay.empiric.core.sound.SoundOutput;
import xyz.volcanobay.empiric.core.sound.SoundVoiceManager;

import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.Arrays;

final class OpenAlSoundOutput implements SoundOutput {

    private static final int BUFFER_CAPACITY = 12;
    private static final int MIN_QUEUE = 4;
    private static final int MAX_QUEUE = 10;
    private static final int DRAIN_SLOTS = 8;
    private static final float MIX_REVERB_DECAY = 2.2f;
    private static final float MIX_ECHO_FEEDBACK = 0.35f;
    private static volatile SoundSourceHook[] hooks = new SoundSourceHook[0];

    private final int maxVoices;
    private final float[] silence = new float[SoundFormat.BLOCK_SIZE];
    private Slot[] slots = new Slot[0];
    private FloatBuffer floats;
    private ShortBuffer shorts;
    private boolean useFloat;
    private boolean useEfx;
    private int underruns;
    private volatile int queueTarget = MIN_QUEUE;
    private volatile SoundBusSettings[] busSettings = new SoundBusSettings[0];
    private SoundBusSettings[] appliedBuses;
    private final int[] reverbSlots = new int[SoundVoiceManager.MAX_BUSES];
    private final int[] reverbEffects = new int[SoundVoiceManager.MAX_BUSES];
    private final int[] echoSlots = new int[SoundVoiceManager.MAX_BUSES];
    private final int[] echoEffects = new int[SoundVoiceManager.MAX_BUSES];
    private int auxSends;
    private int mixReverbSlot;
    private int mixReverbEffect;
    private int mixEchoSlot;
    private int mixEchoEffect;
    private int mixSendFilter;

    private final MixGraph mix;
    private final float[] mixLeft = new float[SoundFormat.BLOCK_SIZE];
    private final float[] mixRight = new float[SoundFormat.BLOCK_SIZE];
    private final int[] mixBuffers = new int[BUFFER_CAPACITY];
    private final int[] mixFree = new int[BUFFER_CAPACITY];
    private int mixFreeCount;
    private int mixSource;
    private boolean mixPlaying;
    private FloatBuffer mixFloats;
    private ShortBuffer mixShorts;

    OpenAlSoundOutput(int maxVoices, MixGraph mix) {
        this.maxVoices = maxVoices;
        this.mix = mix;
    }

    private void openMixSource() {
        if (useFloat) {
            mixFloats = MemoryUtil.memAllocFloat(SoundFormat.BLOCK_SIZE * 2);
        } else {
            mixShorts = MemoryUtil.memAllocShort(SoundFormat.BLOCK_SIZE * 2);
        }
        mixSource = AL10.alGenSources();
        AL10.alSourcei(mixSource, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
        AL10.alSourcei(mixSource, AL10.AL_LOOPING, AL10.AL_FALSE);
        AL10.alSource3f(mixSource, AL10.AL_POSITION, 0, 0, 0);
        for (int i = 0; i < BUFFER_CAPACITY; i++) {
            mixBuffers[i] = AL10.alGenBuffers();
            mixFree[i] = mixBuffers[i];
        }
        mixFreeCount = BUFFER_CAPACITY;
        mixPlaying = false;
    }

    private void closeMixSource() {
        if (mixSource == 0) {
            return;
        }
        AL10.alSourceStop(mixSource);
        AL10.alSourcei(mixSource, AL10.AL_BUFFER, 0);
        AL10.alDeleteSources(mixSource);
        for (int buffer : mixBuffers) {
            AL10.alDeleteBuffers(buffer);
        }
        mixSource = 0;
        if (mixFloats != null) {
            MemoryUtil.memFree(mixFloats);
            mixFloats = null;
        }
        if (mixShorts != null) {
            MemoryUtil.memFree(mixShorts);
            mixShorts = null;
        }
    }

    private void reclaimMix() {
        if (mixSource == 0) {
            return;
        }
        int processed = AL10.alGetSourcei(mixSource, AL10.AL_BUFFERS_PROCESSED);
        for (int i = 0; i < processed; i++) {
            mixFree[mixFreeCount++] = AL10.alSourceUnqueueBuffers(mixSource);
        }
        if (mixPlaying && AL10.alGetSourcei(mixSource, AL10.AL_SOURCE_STATE) == AL10.AL_STOPPED) {
            mixPlaying = false;
        }
    }

    /**
     * Renders the mixed tracks for the block just rendered and queues them as one stereo stream.
     *
     * @param advanced whether the timeline moved on, so audio clips play this block rather than hold in place
     * @param blockStart where the block starts on the timeline
     */
    void finishBlock(boolean advanced, long blockStart) {
        if (mixSource == 0 || !mix.isAwake()) {
            return;
        }
        if (advanced) {
            mix.playAudio(blockStart);
        }
        mix.render(mixLeft, mixRight);
        if (mixFreeCount == 0) {
            return;
        }
        if (!mixPlaying) {
            Arrays.fill(silence, 0);
            while (mixFreeCount > 1 && BUFFER_CAPACITY - mixFreeCount < queueTarget - 1) {
                queueMix(silence, silence);
            }
        }
        queueMix(mixLeft, mixRight);
        if (!mixPlaying) {
            AL10.alSourcePlay(mixSource);
            mixPlaying = true;
        }
    }

    private void queueMix(float[] left, float[] right) {
        int buffer = mixFree[--mixFreeCount];
        if (useFloat) {
            mixFloats.clear();
            for (int i = 0; i < SoundFormat.BLOCK_SIZE; i++) {
                mixFloats.put(Math.max(-1, Math.min(1, left[i])));
                mixFloats.put(Math.max(-1, Math.min(1, right[i])));
            }
            mixFloats.flip();
            AL10.alBufferData(buffer, EXTFloat32.AL_FORMAT_STEREO_FLOAT32, mixFloats, SoundFormat.SAMPLE_RATE);
        } else {
            mixShorts.clear();
            for (int i = 0; i < SoundFormat.BLOCK_SIZE; i++) {
                mixShorts.put((short) (Math.max(-1, Math.min(1, left[i])) * 32767));
                mixShorts.put((short) (Math.max(-1, Math.min(1, right[i])) * 32767));
            }
            mixShorts.flip();
            AL10.alBufferData(buffer, AL10.AL_FORMAT_STEREO16, mixShorts, SoundFormat.SAMPLE_RATE);
        }
        AL10.alSourceQueueBuffers(mixSource, buffer);
    }

    static synchronized void addHook(SoundSourceHook hook) {
        SoundSourceHook[] grown = Arrays.copyOf(hooks, hooks.length + 1);
        grown[hooks.length] = hook;
        hooks = grown;
    }

    /** Sets every bus's effects. Safe from any thread, and applied on the audio thread. */
    void setBuses(SoundBusSettings[] settings) {
        busSettings = settings;
    }

    private void applyBuses() {
        SoundBusSettings[] settings = busSettings;
        if (settings == appliedBuses) {
            return;
        }
        appliedBuses = settings;
        if (auxSends < 1) {
            return;
        }
        for (int bus = 0; bus < settings.length; bus++) {
            applyReverb(bus, settings[bus]);
            if (auxSends >= 2) {
                applyEcho(bus, settings[bus]);
            }
        }
        for (Slot slot : slots) {
            if (slot.voice != null) {
                routeSends(slot.source, slot.voice.bus());
                slot.reverbSend = -1;
                slot.echoSend = -1;
            }
        }
    }

    private void applyReverb(int bus, SoundBusSettings settings) {
        if (settings.reverb() <= 0) {
            if (reverbSlots[bus] != 0) {
                EXTEfx.alAuxiliaryEffectSloti(reverbSlots[bus], EXTEfx.AL_EFFECTSLOT_EFFECT, EXTEfx.AL_EFFECT_NULL);
            }
            return;
        }
        if (reverbSlots[bus] == 0) {
            reverbSlots[bus] = EXTEfx.alGenAuxiliaryEffectSlots();
            reverbEffects[bus] = EXTEfx.alGenEffects();
            EXTEfx.alEffecti(reverbEffects[bus], EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_REVERB);
        }
        float decay = (float) Math.max(EXTEfx.AL_REVERB_MIN_DECAY_TIME, Math.min(EXTEfx.AL_REVERB_MAX_DECAY_TIME, settings.reverbDecay()));
        EXTEfx.alEffectf(reverbEffects[bus], EXTEfx.AL_REVERB_DECAY_TIME, decay);
        EXTEfx.alAuxiliaryEffectSloti(reverbSlots[bus], EXTEfx.AL_EFFECTSLOT_EFFECT, reverbEffects[bus]);
        EXTEfx.alAuxiliaryEffectSlotf(reverbSlots[bus], EXTEfx.AL_EFFECTSLOT_GAIN, (float) Math.min(1, settings.reverb()));
    }

    private void applyEcho(int bus, SoundBusSettings settings) {
        if (settings.echo() <= 0) {
            if (echoSlots[bus] != 0) {
                EXTEfx.alAuxiliaryEffectSloti(echoSlots[bus], EXTEfx.AL_EFFECTSLOT_EFFECT, EXTEfx.AL_EFFECT_NULL);
            }
            return;
        }
        if (echoSlots[bus] == 0) {
            echoSlots[bus] = EXTEfx.alGenAuxiliaryEffectSlots();
            echoEffects[bus] = EXTEfx.alGenEffects();
            EXTEfx.alEffecti(echoEffects[bus], EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_ECHO);
        }
        float delay = (float) Math.max(EXTEfx.AL_ECHO_MIN_DELAY, Math.min(EXTEfx.AL_ECHO_MAX_DELAY, settings.echoDelay()));
        float feedback = (float) Math.max(EXTEfx.AL_ECHO_MIN_FEEDBACK, Math.min(EXTEfx.AL_ECHO_MAX_FEEDBACK, settings.echoFeedback()));
        EXTEfx.alEffectf(echoEffects[bus], EXTEfx.AL_ECHO_DELAY, delay);
        EXTEfx.alEffectf(echoEffects[bus], EXTEfx.AL_ECHO_FEEDBACK, feedback);
        EXTEfx.alAuxiliaryEffectSloti(echoSlots[bus], EXTEfx.AL_EFFECTSLOT_EFFECT, echoEffects[bus]);
        EXTEfx.alAuxiliaryEffectSlotf(echoSlots[bus], EXTEfx.AL_EFFECTSLOT_GAIN, (float) Math.min(1, settings.echo()));
    }

    private void routeSends(int source, int bus) {
        if (auxSends < 1 || hooks.length > 0) {
            return;
        }
        AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, reverbSlots[bus], 0, EXTEfx.AL_FILTER_NULL);
        if (auxSends >= 2) {
            AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, echoSlots[bus], 1, EXTEfx.AL_FILTER_NULL);
        }
    }

    private void openMixEffects() {
        if (mixSendFilter != 0) {
            return;
        }
        mixSendFilter = EXTEfx.alGenFilters();
        EXTEfx.alFilteri(mixSendFilter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
        EXTEfx.alFilterf(mixSendFilter, EXTEfx.AL_LOWPASS_GAINHF, 1);
        mixReverbSlot = EXTEfx.alGenAuxiliaryEffectSlots();
        mixReverbEffect = EXTEfx.alGenEffects();
        EXTEfx.alEffecti(mixReverbEffect, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_REVERB);
        EXTEfx.alEffectf(mixReverbEffect, EXTEfx.AL_REVERB_DECAY_TIME, MIX_REVERB_DECAY);
        EXTEfx.alAuxiliaryEffectSloti(mixReverbSlot, EXTEfx.AL_EFFECTSLOT_EFFECT, mixReverbEffect);
        if (auxSends >= 2) {
            mixEchoSlot = EXTEfx.alGenAuxiliaryEffectSlots();
            mixEchoEffect = EXTEfx.alGenEffects();
            EXTEfx.alEffecti(mixEchoEffect, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_ECHO);
            EXTEfx.alEffectf(mixEchoEffect, EXTEfx.AL_ECHO_DELAY, EXTEfx.AL_ECHO_MAX_DELAY);
            EXTEfx.alEffectf(mixEchoEffect, EXTEfx.AL_ECHO_FEEDBACK, MIX_ECHO_FEEDBACK);
            EXTEfx.alAuxiliaryEffectSloti(mixEchoSlot, EXTEfx.AL_EFFECTSLOT_EFFECT, mixEchoEffect);
        }
    }

    private void closeMixEffects() {
        if (mixSendFilter == 0) {
            return;
        }
        EXTEfx.alDeleteAuxiliaryEffectSlots(mixReverbSlot);
        EXTEfx.alDeleteEffects(mixReverbEffect);
        if (mixEchoSlot != 0) {
            EXTEfx.alDeleteAuxiliaryEffectSlots(mixEchoSlot);
            EXTEfx.alDeleteEffects(mixEchoEffect);
        }
        EXTEfx.alDeleteFilters(mixSendFilter);
        mixSendFilter = 0;
        mixReverbSlot = 0;
        mixReverbEffect = 0;
        mixEchoSlot = 0;
        mixEchoEffect = 0;
    }

    private void applyVoiceMix(Slot slot, ClientSoundVoice voice) {
        int source = slot.source;
        float pan = voice.pan;
        if (pan != slot.pan) {
            slot.pan = pan;
            double angle = pan * Math.PI / 2;
            AL10.alSource3f(source, AL10.AL_POSITION, (float) Math.sin(angle), 0, (float) -Math.cos(angle));
        }
        if (!useEfx) {
            return;
        }
        float bass = voice.bass;
        float treble = voice.treble;
        if (bass != slot.bass || treble != slot.treble) {
            slot.bass = bass;
            slot.treble = treble;
            if (bass >= 1 && treble >= 1) {
                AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
            } else {
                EXTEfx.alFilteri(slot.filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_BANDPASS);
                EXTEfx.alFilterf(slot.filter, EXTEfx.AL_BANDPASS_GAIN, 1);
                EXTEfx.alFilterf(slot.filter, EXTEfx.AL_BANDPASS_GAINLF, bass);
                EXTEfx.alFilterf(slot.filter, EXTEfx.AL_BANDPASS_GAINHF, treble);
                AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, slot.filter);
            }
        }
        if (auxSends < 1 || hooks.length > 0) {
            return;
        }
        float reverb = voice.reverbSend;
        if (reverb != slot.reverbSend) {
            slot.reverbSend = reverb;
            routeMixSend(source, 0, reverb, mixReverbSlotFor(reverb), reverbSlots[voice.bus()]);
        }
        if (auxSends >= 2) {
            float echo = voice.echoSend;
            if (echo != slot.echoSend) {
                slot.echoSend = echo;
                if (echo > 0) {
                    openMixEffects();
                }
                routeMixSend(source, 1, echo, mixEchoSlot, echoSlots[voice.bus()]);
            }
        }
    }

    private int mixReverbSlotFor(float amount) {
        if (amount > 0) {
            openMixEffects();
        }
        return mixReverbSlot;
    }

    private void routeMixSend(int source, int send, float amount, int mixSlot, int busSlot) {
        if (amount <= 0) {
            AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, busSlot, send, EXTEfx.AL_FILTER_NULL);
            return;
        }
        EXTEfx.alFilterf(mixSendFilter, EXTEfx.AL_LOWPASS_GAIN, amount);
        AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, mixSlot, send, mixSendFilter);
    }

    private void closeBuses() {
        closeMixEffects();
        for (int bus = 0; bus < SoundVoiceManager.MAX_BUSES; bus++) {
            if (reverbSlots[bus] != 0) {
                EXTEfx.alDeleteAuxiliaryEffectSlots(reverbSlots[bus]);
                EXTEfx.alDeleteEffects(reverbEffects[bus]);
                reverbSlots[bus] = 0;
            }
            if (echoSlots[bus] != 0) {
                EXTEfx.alDeleteAuxiliaryEffectSlots(echoSlots[bus]);
                EXTEfx.alDeleteEffects(echoEffects[bus]);
                echoSlots[bus] = 0;
            }
        }
        appliedBuses = null;
    }

    int underruns() {
        return underruns;
    }

    /** How many milliseconds of audio are kept queued. It grows after a dropout. */
    int queueMillis() {
        return queueTarget * SoundFormat.BLOCK_SIZE * 1000 / SoundFormat.SAMPLE_RATE;
    }

    int slotCount() {
        return slots.length;
    }

    void open() {
        useFloat = AL10.alIsExtensionPresent("AL_EXT_FLOAT32");
        useEfx = ALC10.alcIsExtensionPresent(ALC10.alcGetContextsDevice(ALC10.alcGetCurrentContext()), "ALC_EXT_EFX");
        auxSends = useEfx ? ALC10.alcGetInteger(ALC10.alcGetContextsDevice(ALC10.alcGetCurrentContext()), EXTEfx.ALC_MAX_AUXILIARY_SENDS) : 0;
        if (useFloat) {
            floats = MemoryUtil.memAllocFloat(SoundFormat.BLOCK_SIZE);
        } else {
            shorts = MemoryUtil.memAllocShort(SoundFormat.BLOCK_SIZE);
        }
        Slot[] created = new Slot[maxVoices + DRAIN_SLOTS];
        int count = 0;
        AL10.alGetError();
        while (count < created.length) {
            int source = AL10.alGenSources();
            if (AL10.alGetError() != AL10.AL_NO_ERROR) {
                break;
            }
            created[count++] = new Slot(source, useEfx ? EXTEfx.alGenFilters() : 0);
        }
        slots = Arrays.copyOf(created, count);
        openMixSource();
    }

    void close() {
        for (Slot slot : slots) {
            AL10.alSourceStop(slot.source);
            AL10.alSourcei(slot.source, AL10.AL_BUFFER, 0);
            AL10.alDeleteSources(slot.source);
            for (int buffer : slot.buffers) {
                AL10.alDeleteBuffers(buffer);
            }
            if (useEfx) {
                EXTEfx.alDeleteFilters(slot.filter);
            }
            if (slot.voice != null) {
                slot.voice.slot = null;
            }
        }
        slots = new Slot[0];
        closeMixSource();
        closeBuses();
        if (floats != null) {
            MemoryUtil.memFree(floats);
            floats = null;
        }
        if (shorts != null) {
            MemoryUtil.memFree(shorts);
            shorts = null;
        }
    }

    void setPaused(boolean paused) {
        if (mixSource != 0 && mixPlaying) {
            if (paused) {
                AL10.alSourcePause(mixSource);
            } else {
                AL10.alSourcePlay(mixSource);
            }
        }
        for (Slot slot : slots) {
            if (slot.voice == null && !slot.draining) {
                continue;
            }
            if (paused) {
                AL10.alSourcePause(slot.source);
            } else if (slot.playing) {
                AL10.alSourcePlay(slot.source);
            }
        }
    }

    void reclaim() {
        applyBuses();
        reclaimMix();
        boolean ranDry = false;
        for (Slot slot : slots) {
            if (slot.voice == null && !slot.draining) {
                continue;
            }
            int processed = AL10.alGetSourcei(slot.source, AL10.AL_BUFFERS_PROCESSED);
            for (int i = 0; i < processed; i++) {
                slot.free[slot.freeCount++] = AL10.alSourceUnqueueBuffers(slot.source);
            }
            if (slot.draining) {
                if (slot.freeCount == BUFFER_CAPACITY) {
                    finishDrain(slot);
                }
            } else if (slot.playing && AL10.alGetSourcei(slot.source, AL10.AL_SOURCE_STATE) == AL10.AL_STOPPED) {
                slot.playing = false;
                underruns++;
                ranDry = true;
            }
        }
        if (ranDry && queueTarget < MAX_QUEUE) {
            queueTarget++;
        }
    }

    private void finishDrain(Slot slot) {
        AL10.alSourceStop(slot.source);
        AL10.alSourcei(slot.source, AL10.AL_BUFFER, 0);
        slot.draining = false;
        slot.playing = false;
        for (SoundSourceHook hook : hooks) {
            hook.stopped(slot.source);
        }
    }

    boolean hasActiveSources() {
        if (mix.isAwake()) {
            return true;
        }
        for (Slot slot : slots) {
            if (slot.voice != null) {
                return true;
            }
        }
        return false;
    }

    /** Whether a playing source is below its queue target and every playing source has room for a block. */
    boolean needsBlock() {
        boolean needed = false;
        if (mixSource != 0 && mix.isAwake()) {
            if (mixFreeCount == 0) {
                return false;
            }
            needed = BUFFER_CAPACITY - mixFreeCount < queueTarget;
        }
        for (Slot slot : slots) {
            if (slot.voice == null) {
                continue;
            }
            if (slot.freeCount == 0) {
                return false;
            }
            if (BUFFER_CAPACITY - slot.freeCount < queueTarget) {
                needed = true;
            }
        }
        return needed;
    }

    @Override
    public boolean acquire(ManagedVoice managed) {
        ClientSoundVoice voice = (ClientSoundVoice) managed;
        if (voice.mixChannel != null) {
            return true;
        }
        for (Slot slot : slots) {
            if (slot.voice == null && !slot.draining) {
                slot.voice = voice;
                voice.slot = slot;
                configure(slot, voice);
                for (SoundSourceHook hook : hooks) {
                    hook.started(slot.source, voice.x, voice.y, voice.z);
                }
                return true;
            }
        }
        return false;
    }

    private void configure(Slot slot, ClientSoundVoice voice) {
        int source = slot.source;
        slot.muffle = 0;
        AL10.alSourcei(source, AL10.AL_LOOPING, AL10.AL_FALSE);
        AL10.alSourcef(source, AL10.AL_PITCH, 1);
        if (useEfx) {
            AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
        }
        if (voice.isPositional()) {
            AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_FALSE);
            AL10.alSourcei(source, AL10.AL_DISTANCE_MODEL, AL11.AL_LINEAR_DISTANCE);
            AL10.alSourcef(source, AL10.AL_MAX_DISTANCE, voice.range);
            AL10.alSourcef(source, AL10.AL_ROLLOFF_FACTOR, 1);
            AL10.alSourcef(source, AL10.AL_REFERENCE_DISTANCE, 0);
        } else {
            AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
            AL10.alSourcei(source, AL10.AL_DISTANCE_MODEL, AL10.AL_NONE);
            AL10.alSource3f(source, AL10.AL_POSITION, 0, 0, 0);
            AL10.alSource3f(source, AL10.AL_VELOCITY, 0, 0, 0);
        }
        routeSends(source, voice.bus());
        slot.pan = 0;
        slot.bass = 1;
        slot.treble = 1;
        slot.reverbSend = -1;
        slot.echoSend = -1;
    }

    @Override
    public void submit(ManagedVoice managed, float[] samples, int count) {
        ClientSoundVoice voice = (ClientSoundVoice) managed;
        MixGraph.Channel channel = voice.mixChannel;
        if (channel != null) {
            float gain = voice.sourceGain;
            float from = Float.isNaN(voice.mixedGain) ? gain : voice.mixedGain;
            voice.mixedGain = gain;
            channel.add(samples, count, from, gain);
            return;
        }
        Slot slot = voice.slot;
        if (slot == null) {
            return;
        }
        update(slot, voice);
        if (slot.freeCount == 0) {
            return;
        }
        if (!slot.playing) {
            while (slot.freeCount > 1 && BUFFER_CAPACITY - slot.freeCount < queueTarget - 1) {
                queueSilence(slot, count);
            }
        }
        queue(slot, samples, count);
        if (!slot.playing) {
            AL10.alSourcePlay(slot.source);
            slot.playing = true;
        }
    }

    private void update(Slot slot, ClientSoundVoice voice) {
        int source = slot.source;
        AL10.alSourcef(source, AL10.AL_GAIN, voice.sourceGain);
        if (voice.isPositional()) {
            float x = voice.x;
            float y = voice.y;
            float z = voice.z;
            AL10.alSource3f(source, AL10.AL_POSITION, x, y, z);
            AL10.alSource3f(source, AL10.AL_VELOCITY, voice.velocityX, voice.velocityY, voice.velocityZ);
            for (SoundSourceHook hook : hooks) {
                hook.moved(source, x, y, z);
            }
        }
        if (voice.mixed) {
            applyVoiceMix(slot, voice);
            return;
        }
        float muffle = voice.muffle;
        if (useEfx && muffle != slot.muffle) {
            slot.muffle = muffle;
            if (muffle <= 0) {
                AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
            } else {
                EXTEfx.alFilteri(slot.filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
                EXTEfx.alFilterf(slot.filter, EXTEfx.AL_LOWPASS_GAIN, 1);
                EXTEfx.alFilterf(slot.filter, EXTEfx.AL_LOWPASS_GAINHF, 1 - muffle);
                AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, slot.filter);
            }
        }
    }

    private void queueSilence(Slot slot, int count) {
        int buffer = slot.free[--slot.freeCount];
        if (useFloat) {
            floats.clear();
            for (int i = 0; i < count; i++) {
                floats.put(0f);
            }
            floats.flip();
            AL10.alBufferData(buffer, EXTFloat32.AL_FORMAT_MONO_FLOAT32, floats, SoundFormat.SAMPLE_RATE);
        } else {
            shorts.clear();
            for (int i = 0; i < count; i++) {
                shorts.put((short) 0);
            }
            shorts.flip();
            AL10.alBufferData(buffer, AL10.AL_FORMAT_MONO16, shorts, SoundFormat.SAMPLE_RATE);
        }
        AL10.alSourceQueueBuffers(slot.source, buffer);
    }

    private void queue(Slot slot, float[] samples, int count) {
        int buffer = slot.free[--slot.freeCount];
        if (useFloat) {
            floats.clear();
            floats.put(samples, 0, count);
            floats.flip();
            AL10.alBufferData(buffer, EXTFloat32.AL_FORMAT_MONO_FLOAT32, floats, SoundFormat.SAMPLE_RATE);
        } else {
            shorts.clear();
            for (int i = 0; i < count; i++) {
                shorts.put((short) (Math.max(-1, Math.min(1, samples[i])) * 32767));
            }
            shorts.flip();
            AL10.alBufferData(buffer, AL10.AL_FORMAT_MONO16, shorts, SoundFormat.SAMPLE_RATE);
        }
        AL10.alSourceQueueBuffers(slot.source, buffer);
    }

    @Override
    public void release(ManagedVoice managed) {
        ClientSoundVoice voice = (ClientSoundVoice) managed;
        Slot slot = voice.slot;
        if (slot == null) {
            return;
        }
        voice.slot = null;
        slot.voice = null;
        slot.draining = true;
        if (slot.freeCount == BUFFER_CAPACITY) {
            finishDrain(slot);
        }
    }

    static final class Slot {

        private final int source;
        private final int filter;
        private final int[] buffers = new int[BUFFER_CAPACITY];
        private final int[] free = new int[BUFFER_CAPACITY];
        private int freeCount = BUFFER_CAPACITY;
        private ClientSoundVoice voice;
        private boolean draining;
        private boolean playing;
        private float muffle;
        private float pan;
        private float bass = 1;
        private float treble = 1;
        private float reverbSend = -1;
        private float echoSend = -1;

        private Slot(int source, int filter) {
            this.source = source;
            this.filter = filter;
            for (int i = 0; i < BUFFER_CAPACITY; i++) {
                buffers[i] = AL10.alGenBuffers();
                free[i] = buffers[i];
            }
            if (filter != 0) {
                EXTEfx.alFilteri(filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
            }
        }
    }
}
