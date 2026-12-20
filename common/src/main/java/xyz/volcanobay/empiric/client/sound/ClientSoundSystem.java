package xyz.volcanobay.empiric.client.sound;

import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.sound.EmpiricSounds;
import xyz.volcanobay.empiric.api.sound.ServerSound;
import xyz.volcanobay.empiric.api.sound.SoundPlay;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.sound.fx.MixGraph;
import xyz.volcanobay.empiric.core.sound.SoundBusSettings;
import xyz.volcanobay.empiric.core.sound.SoundDefinition;
import xyz.volcanobay.empiric.core.sound.SoundFormat;
import xyz.volcanobay.empiric.core.sound.SoundSamples;
import xyz.volcanobay.empiric.core.sound.SoundVoiceManager;
import xyz.volcanobay.empiric.data.JsonNodes;
import xyz.volcanobay.empiric.networking.packet.SoundDebugS2CPacket;
import xyz.volcanobay.empiric.networking.packet.SoundInputS2CPacket;
import xyz.volcanobay.empiric.networking.packet.SoundStartS2CPacket;
import xyz.volcanobay.empiric.networking.packet.SoundStopS2CPacket;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.Reader;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class ClientSoundSystem {

    private static final float MUSIC_PRIORITY = 5;
    private static final int MAX_RENDERED_VOICES = 32;
    private static final double MAX_DOPPLER_SPEED = 100;
    private static final float VELOCITY_SMOOTHING = 0.25f;

    private static final double LOD_RETURN = 0.9;
    static final MixGraph MIX = new MixGraph();
    private static final OpenAlSoundOutput OUTPUT = new OpenAlSoundOutput(MAX_RENDERED_VOICES, MIX);
    private static final SoundVoiceManager MANAGER = new SoundVoiceManager(OUTPUT, MAX_RENDERED_VOICES);
    private static final Map<Integer, ClientSoundVoice> VOICES = new HashMap<>();
    private static final Set<String> WARNED = new HashSet<>();
    private static final Vector3d LAST_LISTENER = new Vector3d();
    private static SoundAudioThread thread;
    private static boolean paused;
    private static int nextLocalId = -1;
    private static long lastFrame;
    private static boolean hasLastListener;

    static {
        EmpiricSounds.BUSES.onReload(ClientSoundSystem::applyBuses);
    }

    private ClientSoundSystem() {
    }

    private static void applyBuses() {
        SoundSource[] categories = SoundSource.values();
        SoundBusSettings[] settings = new SoundBusSettings[categories.length];
        for (int i = 0; i < categories.length; i++) {
            SoundBusSettings loaded = EmpiricSounds.BUSES.get("empiric:" + categories[i].getName());
            settings[i] = loaded == null ? SoundBusSettings.DEFAULT : loaded;
            MANAGER.setBus(i, settings[i]);
        }
        OUTPUT.setBuses(settings);
    }

    public static synchronized void start() {
        if (thread != null) {
            return;
        }
        thread = new SoundAudioThread(OUTPUT, MANAGER, paused);
        thread.start();
    }

    public static synchronized void shutdown() {
        ClientMusic.stop();
        if (thread == null) {
            return;
        }
        thread.shutdown();
        thread = null;
    }

    public static synchronized void setPaused(boolean value) {
        paused = value;
        MANAGER.setClockPaused(value);
        if (thread != null) {
            thread.setPausedState(value);
        }
    }

    public static void stopAll() {
        ClientMusic.stop();
        MANAGER.stopAll();
        VOICES.clear();
    }

    public static void reloadResources(ResourceManager manager) {
        FileToIdConverter converter = FileToIdConverter.json("empiric_sounds");
        Map<String, DataNode> files = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, Resource> resource : converter.listMatchingResources(manager).entrySet()) {
            ResourceLocation id = converter.fileToId(resource.getKey());
            try (Reader reader = resource.getValue().openAsReader()) {
                files.put(id.toString(), JsonNodes.toNode(JsonParser.parseReader(reader)));
            } catch (Exception e) {
                Empiric.LOGGER.error("Couldn't read sound definition {}: {}", id, e.getMessage());
            }
        }
        ClientSoundSamples.reload(manager);
        EmpiricSounds.DEFINITIONS.loadResources(files);
        EmpiricSounds.DEFINITIONS.compileErrors().forEach((id, error) -> Empiric.LOGGER.error("Couldn't compile sound definition {}: {}", id, error));
        WARNED.clear();
    }

    /** The folder in the game directory where Ogg files become samples with ids like {@code local:drums/kick}. */
    public static Path samplesFolder() throws IOException {
        Path folder = Minecraft.getInstance().gameDirectory.toPath().resolve("empiric/samples");
        Files.createDirectories(folder);
        return folder;
    }

    /**
     * Loads every sample again from resource packs and the samples folder.
     *
     * @return how many samples are loaded
     */
    public static int reloadSamples() {
        ClientSoundSamples.reload(Minecraft.getInstance().getResourceManager());
        return SoundSamples.recordingIds().size();
    }

    static ClientSoundVoice playLocal(SoundPlay play) {
        return start(play.toPacket(nextLocalId--, play.seedOr(System.nanoTime())));
    }

    /** How many samples of audio are queued ahead of what the listener hears. */
    public static int latencySamples() {
        return OUTPUT.queueMillis() * SoundFormat.SAMPLE_RATE / 1000;
    }

    /**
     * Starts a definition with no position, for previewing, or returns null if audio is off.
     *
     * @param inputs input values to hold from the first sample
     * @param start the sample to begin hearing it from
     */
    public static ClientSoundVoice audition(SoundDefinition definition, long seed, Map<String, Float> inputs, long start, long hold) {
        if (thread == null) {
            return null;
        }
        ClientSoundVoice voice = new ClientSoundVoice(nextLocalId--, definition, seed, SoundSource.MASTER, 0);
        voice.setPriority(10);
        voice.setGain(1);
        for (Map.Entry<String, Float> input : inputs.entrySet()) {
            int index = definition.inputIndex(input.getKey());
            if (index >= 0) {
                voice.presetInput(index, input.getValue());
            }
        }
        voice.setLength(hold);
        voice.startAt(start);
        refresh(voice, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), 0, Vec3.ZERO);
        MANAGER.play(voice);
        VOICES.put(voice.id, voice);
        return voice;
    }

    static long musicClock() {
        return MANAGER.clock();
    }

    static ClientSoundVoice playNote(SoundDefinition definition, long seed, float frequency, float velocity, long sample, long length) {
        return playNote(null, definition, seed, frequency, velocity, sample, length);
    }

    static ClientSoundVoice playNote(MixGraph.Channel channel, SoundDefinition definition, long seed, float frequency, float velocity, long sample, long length) {
        if (thread == null) {
            return null;
        }
        ClientSoundVoice voice = new ClientSoundVoice(nextLocalId--, definition, seed, SoundSource.MUSIC, 0);
        voice.setPriority(MUSIC_PRIORITY);
        voice.setGain(1);
        voice.presetInput(definition.inputIndex("frequency"), frequency);
        int velocityInput = definition.inputIndex("velocity");
        if (velocityInput >= 0) {
            voice.presetInput(velocityInput, velocity);
        }
        voice.setLength(length);
        voice.mixChannel = channel;
        refresh(voice, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), 0, Vec3.ZERO);
        MANAGER.playAt(voice, sample);
        VOICES.put(voice.id, voice);
        return voice;
    }

    static void releaseNote(ClientSoundVoice voice, long sample) {
        MANAGER.releaseAt(voice, sample);
    }

    static boolean slurNote(ClientSoundVoice voice, float frequency, float velocity, long sample, long end) {
        return MANAGER.slurAt(voice, sample, end, frequency, velocity);
    }

    public static void handleStart(SoundStartS2CPacket packet) {
        start(packet);
    }

    private static ClientSoundVoice start(SoundStartS2CPacket packet) {
        if (thread == null) {
            return null;
        }
        SoundDefinition definition = EmpiricSounds.DEFINITIONS.definition(packet.definition());
        if (definition == null) {
            if (WARNED.add(packet.definition())) {
                Empiric.LOGGER.warn("Unknown procedural sound {}", packet.definition());
            }
            return null;
        }
        ClientSoundVoice voice = new ClientSoundVoice(packet.id(), definition, packet.seed(), packet.category(), packet.range());
        voice.setPriority(packet.priority());
        voice.setGain(packet.gain());
        voice.setMuffle(packet.muffle());
        voice.worldPosition.set(packet.position());
        if (packet.entity() >= 0 && Minecraft.getInstance().level != null) {
            voice.entity = Minecraft.getInstance().level.getEntity(packet.entity());
        }
        refresh(voice, Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), 0, Vec3.ZERO);
        MANAGER.play(voice);
        packet.inputs().forEach((name, value) -> setInput(voice, name, value));
        VOICES.put(voice.id, voice);
        return voice;
    }

    public static void handleInput(SoundInputS2CPacket packet) {
        ClientSoundVoice voice = VOICES.get(packet.id());
        if (voice != null) {
            setInput(voice, packet.input(), packet.value());
        }
    }

    public static void handleStop(SoundStopS2CPacket packet) {
        if (packet.id() == SoundStopS2CPacket.ALL) {
            for (ClientSoundVoice voice : VOICES.values()) {
                MANAGER.stop(voice);
            }
            return;
        }
        ClientSoundVoice voice = VOICES.get(packet.id());
        if (voice != null) {
            MANAGER.stop(voice);
        }
    }

    static void setInput(ClientSoundVoice voice, String input, float value) {
        if (input.equals(ServerSound.GAIN)) {
            voice.setGain(value);
            return;
        }
        if (input.equals(ServerSound.MUFFLE)) {
            voice.setMuffle(value);
            return;
        }
        int index = voice.definition().inputIndex(input);
        if (index >= 0) {
            MANAGER.set(voice, index, value);
        }
    }

    static void stop(ClientSoundVoice voice) {
        MANAGER.stop(voice);
    }

    public static void frame(Camera camera) {
        long now = System.nanoTime();
        double seconds = lastFrame == 0 ? 0 : (now - lastFrame) / 1e9;
        lastFrame = now;
        Vec3 listener = camera.getPosition();
        Vec3 listenerVelocity = Vec3.ZERO;
        if (hasLastListener && seconds > 0) {
            listenerVelocity = new Vec3((listener.x - LAST_LISTENER.x) / seconds, (listener.y - LAST_LISTENER.y) / seconds, (listener.z - LAST_LISTENER.z) / seconds);
            if (listenerVelocity.length() > MAX_DOPPLER_SPEED) {
                listenerVelocity = Vec3.ZERO;
            }
        }
        LAST_LISTENER.set(listener.x, listener.y, listener.z);
        hasLastListener = true;
        Iterator<ClientSoundVoice> voices = VOICES.values().iterator();
        while (voices.hasNext()) {
            ClientSoundVoice voice = voices.next();
            if (voice.isFinished()) {
                voices.remove();
            } else {
                refresh(voice, listener, seconds, listenerVelocity);
            }
        }
        ClientMusic.frame();
    }

    private static void refresh(ClientSoundVoice voice, Vec3 listener, double seconds, Vec3 listenerVelocity) {
        Options options = Minecraft.getInstance().options;
        float category = voice.category == SoundSource.MASTER ? 1 : options.getSoundSourceVolume(voice.category);
        float master = options.getSoundSourceVolume(SoundSource.MASTER);
        float sourceGain = voice.gain * category;
        voice.sourceGain = sourceGain;
        if (!voice.isPositional()) {
            voice.setAudibility(sourceGain * master);
            return;
        }
        Entity entity = voice.entity;
        if (entity != null) {
            if (entity.isRemoved()) {
                voice.entity = null;
            } else {
                Vec3 position = entity.getPosition(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
                voice.worldPosition.set(position.x, position.y, position.z);
            }
        }
        Vector3d position = voice.worldPosition;
        updateVelocity(voice, seconds, listenerVelocity);
        voice.x = (float) position.x;
        voice.y = (float) position.y;
        voice.z = (float) position.z;
        double distance = position.distance(listener.x, listener.y, listener.z);
        if (voice.hasLod()) {
            double switchAt = voice.definition().graph().lodDistance() * (voice.isLowDetail() ? LOD_RETURN : 1);
            voice.setLowDetail(distance > switchAt);
        }
        float attenuation = (float) Math.max(0, 1 - distance / voice.range);
        voice.setAudibility(attenuation * sourceGain * master);
    }

    private static void updateVelocity(ClientSoundVoice voice, double seconds, Vec3 listenerVelocity) {
        Vector3d position = voice.worldPosition;
        if (voice.hasLastPosition && seconds > 0) {
            double vx = (position.x - voice.lastPosition.x) / seconds - listenerVelocity.x;
            double vy = (position.y - voice.lastPosition.y) / seconds - listenerVelocity.y;
            double vz = (position.z - voice.lastPosition.z) / seconds - listenerVelocity.z;
            if (vx * vx + vy * vy + vz * vz > MAX_DOPPLER_SPEED * MAX_DOPPLER_SPEED) {
                vx = 0;
                vy = 0;
                vz = 0;
            }
            voice.velocityX += ((float) vx - voice.velocityX) * VELOCITY_SMOOTHING;
            voice.velocityY += ((float) vy - voice.velocityY) * VELOCITY_SMOOTHING;
            voice.velocityZ += ((float) vz - voice.velocityZ) * VELOCITY_SMOOTHING;
        }
        voice.lastPosition.set(position);
        voice.hasLastPosition = true;
    }

    public static void handleDebug(SoundDebugS2CPacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        String running = thread == null ? "audio off" : paused ? "paused" : "running";
        String summary = String.format("Sound %s, %d voices, %d rendered, budget %d/%d, load %.0f%%, %d sources, %d underruns, queue %d ms", running, MANAGER.voiceCount(), MANAGER.renderedCount(), MANAGER.budget(), MANAGER.maxBudget(), MANAGER.load() * 100, OUTPUT.slotCount(), OUTPUT.underruns(), OUTPUT.queueMillis());
        minecraft.gui.getChat().addMessage(Component.literal(summary).withStyle(ChatFormatting.GRAY));
        if (!packet.listVoices()) {
            return;
        }
        for (SoundSource category : SoundSource.values()) {
            float reduction = MANAGER.busReduction(category.ordinal());
            if (reduction > 0.05f) {
                minecraft.gui.getChat().addMessage(Component.literal(String.format("Bus %s compressing by %.1f dB", category.getName(), reduction)).withStyle(ChatFormatting.GRAY));
            }
        }
        for (ClientSoundVoice voice : VOICES.values()) {
            if (voice.isFinished()) {
                continue;
            }
            StringBuilder line = new StringBuilder("#").append(voice.id).append(" ").append(voice.category.getName()).append(String.format(" audibility %.2f", voice.audibility()));
            if (voice.hasLod()) {
                line.append(voice.isLowDetail() ? " low detail" : " full detail");
            }
            for (int i = 0; i < voice.definition().inputCount(); i++) {
                line.append(" ").append(voice.definition().input(i).name());
            }
            minecraft.gui.getChat().addMessage(Component.literal(line.toString()).withStyle(ChatFormatting.AQUA));
        }
    }
}
