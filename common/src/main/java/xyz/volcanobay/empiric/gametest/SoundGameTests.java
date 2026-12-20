package xyz.volcanobay.empiric.gametest;

import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.sounds.SoundSource;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.api.sound.EmpiricSounds;
import xyz.volcanobay.empiric.api.sound.ProceduralSound;
import xyz.volcanobay.empiric.core.data.tree.DataNode;
import xyz.volcanobay.empiric.core.sound.SoundBusSettings;
import xyz.volcanobay.empiric.core.sound.SoundDefinition;
import xyz.volcanobay.empiric.core.sound.SoundEngine;
import xyz.volcanobay.empiric.core.sound.SoundFormat;
import xyz.volcanobay.empiric.core.sound.SoundGraph;
import xyz.volcanobay.empiric.core.sound.SoundVoice;
import xyz.volcanobay.empiric.core.sound.music.MusicSong;
import xyz.volcanobay.empiric.core.sound.music.Pitch;
import xyz.volcanobay.empiric.core.sound.music.SongComposition;
import xyz.volcanobay.empiric.data.JsonNodes;
import xyz.volcanobay.empiric.networking.packet.SoundInputS2CPacket;
import xyz.volcanobay.empiric.networking.packet.SoundStartS2CPacket;
import xyz.volcanobay.empiric.networking.packet.SoundStopS2CPacket;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Consumer;

final class SoundGameTests {

    private static final ProceduralSound THUD = ProceduralSound.of(Empiric.id("demo/thud"));
    private static final ProceduralSound GAS = ProceduralSound.of(Empiric.id("demo/gas"));

    private SoundGameTests() {
    }

    static List<TestFunction> tests(BiFunction<String, Consumer<GameTestHelper>, TestFunction> test) {
        return List.of(
                test.apply("sound_definitions_load", SoundGameTests::definitionsLoad),
                test.apply("sound_definitions_survive_sync", SoundGameTests::definitionsSurviveSync),
                test.apply("sound_packets_round_trip", SoundGameTests::packetsRoundTrip),
                test.apply("sound_impacts_are_physical", SoundGameTests::impactsArePhysical),
                test.apply("sound_flow_is_physical", SoundGameTests::flowIsPhysical),
                test.apply("sound_music_instruments", SoundGameTests::musicInstruments),
                test.apply("sound_string_family", SoundGameTests::stringFamily),
                test.apply("sound_brass_family", SoundGameTests::brassFamily),
                test.apply("sound_editor", SoundEditorGameTests::editor),
                test.apply("sound_music_editor", MusicEditorGameTests::editor),
                test.apply("sound_music_audio_clips", MusicEditorGameTests::audioClips));
    }

    private static float[] renderWith(ProceduralSound sound, int samples, String first, float firstValue, String second, float secondValue) {
        SoundEngine engine = new SoundEngine();
        SoundVoice voice = engine.play(sound.definition(), 99, 0);
        engine.set(voice, first, firstValue, 0);
        engine.set(voice, second, secondValue, 0);
        return engine.renderOffline(samples);
    }

    private static float peak(float[] samples) {
        float peak = 0;
        for (float sample : samples) {
            peak = Math.max(peak, Math.abs(sample));
        }
        return peak;
    }

    private static double rms(float[] samples, int from) {
        double sum = 0;
        for (int i = from; i < samples.length; i++) {
            sum += samples[i] * samples[i];
        }
        return Math.sqrt(sum / (samples.length - from));
    }

    private static int crossings(float[] samples, int from) {
        int count = 0;
        for (int i = from + 1; i < samples.length; i++) {
            if (samples[i - 1] < 0 && samples[i] >= 0) {
                count++;
            }
        }
        return count;
    }

    private static int ringSamples(float[] samples) {
        float threshold = peak(samples) * 0.01f;
        for (int i = samples.length - 1; i >= 0; i--) {
            if (Math.abs(samples[i]) > threshold) {
                return i;
            }
        }
        return 0;
    }

    private static void impactsArePhysical(GameTestHelper helper) {
        for (String material : List.of("stone", "wood", "metal", "glass", "dirt")) {
            ProceduralSound sound = ProceduralSound.of(Empiric.id("impact/" + material));
            helper.assertTrue(sound.definition() != null, "Missing impact " + material);
            float[] light = renderWith(sound, 9600, "mass", 0.5f, "force", 0.7f);
            float[] heavy = renderWith(sound, 9600, "mass", 20f, "force", 0.7f);
            float[] soft = renderWith(sound, 9600, "mass", 1f, "force", 0.2f);
            float[] hard = renderWith(sound, 9600, "mass", 1f, "force", 1f);
            helper.assertTrue(crossings(heavy, 0) < crossings(light, 0), material + " didn't get lower with mass");
            helper.assertTrue(peak(hard) > peak(soft), material + " didn't get louder with force");
            helper.assertTrue(peak(hard) > 0.02f, material + " is too quiet at " + peak(hard));
            helper.assertTrue(peak(renderWith(sound, 9600, "mass", 0.1f, "force", 1f)) <= 1, material + " clipped");
        }
        int metal = ringSamples(renderWith(ProceduralSound.of(Empiric.id("impact/metal")), 96000, "mass", 1f, "force", 0.7f));
        int dirt = ringSamples(renderWith(ProceduralSound.of(Empiric.id("impact/dirt")), 96000, "mass", 1f, "force", 0.7f));
        helper.assertTrue(metal > dirt * 2, "metal should ring longer than dirt, got " + metal + " and " + dirt);
        helper.succeed();
    }

    private static void flowIsPhysical(GameTestHelper helper) {
        for (String name : List.of("leak", "wind")) {
            ProceduralSound sound = ProceduralSound.of(Empiric.id("flow/" + name));
            helper.assertTrue(sound.definition() != null, "Missing flow sound " + name);
            float[] slow = renderWith(sound, 48000, "velocity", 0.4f, "aperture", 0.5f);
            float[] fast = renderWith(sound, 48000, "velocity", 0.8f, "aperture", 0.5f);
            double ratio = rms(fast, 24000) / rms(slow, 24000);
            helper.assertTrue(ratio > 20 && ratio < 120, name + " doubling velocity gave a loudness ratio of " + ratio + ", expected about 64");
            helper.assertTrue(crossings(fast, 24000) > crossings(slow, 24000), name + " didn't rise in pitch with velocity");
            helper.assertTrue(peak(renderWith(sound, 48000, "velocity", 1f, "aperture", 0f)) <= 1, name + " clipped");
        }
        helper.succeed();
    }

    private static float[] render(SoundDefinition definition) {
        SoundEngine engine = new SoundEngine();
        engine.play(definition, 99, 0);
        return engine.renderOffline(4800);
    }

    private static void definitionsLoad(GameTestHelper helper) {
        helper.assertTrue(EmpiricSounds.DEFINITIONS.compileErrors().isEmpty(), "Sound errors " + EmpiricSounds.DEFINITIONS.compileErrors());
        for (ProceduralSound sound : List.of(THUD, GAS)) {
            helper.assertTrue(sound.definition() != null, "Missing " + sound.id());
            float peak = 0;
            for (float sample : render(sound.definition())) {
                peak = Math.max(peak, Math.abs(sample));
            }
            helper.assertTrue(peak > 0.001f, sound.id() + " is silent");
        }
        helper.succeed();
    }

    private static final List<String> LIBRARY = List.of(
            "piano", "electric_piano", "organ", "harpsichord", "clavinet", "bell", "music_box", "marimba", "xylophone", "vibraphone",
            "kalimba", "glockenspiel", "steel_drum", "guitar", "nylon_guitar", "electric_guitar", "harp", "banjo", "pizzicato", "strings",
            "violin", "viola", "cello", "double_bass", "violin_staccato", "violin_tremolo", "viola_staccato", "viola_tremolo",
            "viola_pizzicato", "cello_staccato", "cello_tremolo", "cello_pizzicato", "double_bass_staccato", "double_bass_tremolo",
            "double_bass_pizzicato", "flute", "ocarina", "clarinet", "oboe", "saxophone", "brass", "trumpet", "french_horn", "trombone", "tuba", "synth_brass",
            "choir", "saw_lead", "square_lead", "chiptune", "supersaw", "warm_pad", "glass_pad", "dark_pad", "sub_bass", "electric_bass",
            "upright_bass", "acid_bass", "fm_bass", "kick", "snare", "closed_hat", "open_hat", "clap", "tom", "rim", "shaker", "crash",
            "ride");

    private static void musicInstruments(GameTestHelper helper) {
        for (String name : List.of("pad", "bass", "pluck")) {
            SoundDefinition instrument = EmpiricSounds.DEFINITIONS.definition(Empiric.id("music/" + name).toString());
            helper.assertTrue(instrument != null, name + " didn't load");
            helper.assertTrue(instrument.inputIndex("frequency") >= 0 && instrument.inputIndex("velocity") >= 0, name + " lacks note inputs");
            SoundEngine engine = new SoundEngine();
            SoundVoice voice = engine.play(instrument, 1, 0);
            engine.set(voice, "frequency", 220, 0);
            engine.set(voice, "velocity", 1, 0);
            engine.stop(voice, 24000);
            float[] out = engine.renderOffline(240000);
            float level = peak(out);
            helper.assertTrue(level > 0.02f && level < 1, name + " peaked at " + level);
            helper.assertTrue(engine.activeVoices() == 0, name + " never finished after release");
        }
        for (String name : LIBRARY) {
            SoundDefinition instrument = EmpiricSounds.DEFINITIONS.definition(Empiric.id("music/" + name).toString());
            helper.assertTrue(instrument != null, name + " didn't load");
            float loudest = 0;
            for (float frequency : new float[]{55, 220, 1760}) {
                SoundEngine engine = new SoundEngine();
                SoundVoice voice = engine.play(instrument, 1, 0);
                engine.set(voice, "frequency", frequency, 0);
                engine.set(voice, "velocity", 1, 0);
                engine.stop(voice, 24000);
                float[] out = engine.renderOffline(240000);
                for (float sample : out) {
                    helper.assertTrue(Float.isFinite(sample), name + " produced a bad sample at " + frequency);
                }
                float level = peak(out);
                helper.assertTrue(level > 0.005f, name + " is silent at " + frequency);
                helper.assertTrue(engine.activeVoices() == 0, name + " never finished at " + frequency);
                loudest = Math.max(loudest, level);
            }
            helper.assertTrue(loudest < 1, name + " peaked at " + loudest);
        }
        MusicSong score = EmpiricSounds.MUSIC.get(Empiric.id("ambient").toString());
        helper.assertTrue(score != null, "the ambient music file didn't load");
        new SongComposition(score);
        MusicSong partial = EmpiricSounds.MUSIC.parse("empiric:partial", JsonNodes.toNode(JsonParser.parseString("{\"bpm\": 90}"))).value();
        helper.assertTrue(partial.beatsPerBar() == 4 && "major".equals(partial.scale()) && partial.tracks() != null, "music file defaults are wrong");
        SoundBusSettings bus = EmpiricSounds.BUSES.parse("empiric:partial", JsonNodes.toNode(JsonParser.parseString("{\"reverb\": 0.4}"))).value();
        helper.assertTrue(bus.ratio() == SoundBusSettings.DEFAULT.ratio() && bus.reverbDecay() == SoundBusSettings.DEFAULT.reverbDecay(), "bus file defaults are wrong, ratio " + bus.ratio());
        helper.succeed();
    }

    private static void stringFamily(GameTestHelper helper) {
        Map<String, Integer> notes = Map.of("violin", 69, "viola", 62, "cello", 50, "double_bass", 38);
        for (Map.Entry<String, Integer> instrument : notes.entrySet()) {
            for (String articulation : List.of("", "_staccato", "_tremolo", "_pizzicato")) {
                String name = instrument.getKey() + articulation;
                if (name.equals("violin_pizzicato")) {
                    name = "pizzicato";
                }
                String id = Empiric.id("music/" + name).toString();
                SoundGraph graph = EmpiricSounds.DEFINITIONS.get(id);
                helper.assertTrue(graph != null, name + " didn't load");
                helper.assertTrue(graph.legato() == articulation.isEmpty(), name + " has the wrong legato setting");
                String json = JsonNodes.toJson(EmpiricSounds.DEFINITIONS.write(graph)).toString();
                SoundGraph synced = EmpiricSounds.DEFINITIONS.parse(id, JsonNodes.toNode(JsonParser.parseString(json))).value();
                helper.assertTrue(synced.legato() == graph.legato(), name + " lost its legato setting through sync");
                double frequency = Pitch.frequency(instrument.getValue());
                SoundEngine engine = new SoundEngine();
                SoundVoice voice = engine.play(SoundDefinition.compile(graph, EmpiricSounds.NODES), 3, 0);
                engine.set(voice, "frequency", (float) frequency, 0);
                engine.set(voice, "velocity", 0.7f, 0);
                engine.stop(voice, 72000);
                float[] out = engine.renderOffline(96000);
                int from = articulation.equals("_pizzicato") ? 2400 : 24000;
                double cents = 1200 * Math.log(pitch(out, from, from + 12000, frequency) / frequency) / Math.log(2);
                helper.assertTrue(Math.abs(cents) < 10, name + " played " + cents + " cents out of tune");
                float level = peak(out);
                helper.assertTrue(level > 0.05f && level < 0.6f, name + " peaked at " + level + ", out of line with the other strings");
            }
        }
        helper.succeed();
    }

    private static void brassFamily(GameTestHelper helper) {
        Map<String, Integer> notes = Map.of("trumpet", 67, "french_horn", 53, "trombone", 48, "tuba", 36);
        for (Map.Entry<String, Integer> instrument : notes.entrySet()) {
            String id = Empiric.id("music/" + instrument.getKey()).toString();
            SoundGraph graph = EmpiricSounds.DEFINITIONS.get(id);
            helper.assertTrue(graph != null && graph.legato(), instrument.getKey() + " didn't load as a legato sound");
            double frequency = Pitch.frequency(instrument.getValue());
            for (float velocity : new float[]{0.3f, 1}) {
                SoundEngine engine = new SoundEngine();
                SoundVoice voice = engine.play(SoundDefinition.compile(graph, EmpiricSounds.NODES), 5, 0);
                engine.set(voice, "frequency", (float) frequency, 0);
                engine.set(voice, "velocity", velocity, 0);
                engine.stop(voice, 72000);
                float[] out = engine.renderOffline(96000);
                double cents = 1200 * Math.log(pitch(out, 24000, 36000, frequency) / frequency) / Math.log(2);
                helper.assertTrue(Math.abs(cents) < 35, instrument.getKey() + " at velocity " + velocity + " played " + cents + " cents out, on the wrong note");
                float level = peak(out);
                helper.assertTrue(level > 0.03f && level < 0.9f, instrument.getKey() + " at velocity " + velocity + " peaked at " + level);
            }
        }
        helper.succeed();
    }

    /** The frequency a periodic signal repeats at, found near an expected one by autocorrelation. */
    private static double pitch(float[] samples, int from, int to, double expected) {
        int lowest = (int) (SoundFormat.SAMPLE_RATE / (expected * 1.2));
        int highest = (int) (SoundFormat.SAMPLE_RATE / (expected / 1.2)) + 2;
        double[] match = new double[highest + 2];
        for (int lag = lowest - 1; lag <= highest + 1; lag++) {
            double sum = 0;
            for (int i = from; i < to; i++) {
                sum += samples[i] * samples[i + lag];
            }
            match[lag] = sum;
        }
        int best = lowest;
        for (int lag = lowest; lag <= highest; lag++) {
            if (match[lag] > match[best]) {
                best = lag;
            }
        }
        double a = match[best - 1];
        double b = match[best];
        double c = match[best + 1];
        return SoundFormat.SAMPLE_RATE / (best + 0.5 * (a - c) / (a - 2 * b + c));
    }

    private static void definitionsSurviveSync(GameTestHelper helper) {
        for (ProceduralSound sound : List.of(THUD, GAS)) {
            SoundGraph graph = EmpiricSounds.DEFINITIONS.get(sound.id().toString());
            String json = JsonNodes.toJson(EmpiricSounds.DEFINITIONS.write(graph)).toString();
            DataNode node = JsonNodes.toNode(JsonParser.parseString(json));
            SoundGraph synced = EmpiricSounds.DEFINITIONS.parse(sound.id().toString(), node).value();
            SoundDefinition definition = SoundDefinition.compile(synced, EmpiricSounds.NODES);
            helper.assertTrue(Arrays.equals(render(sound.definition()), render(definition)), sound.id() + " changed through sync");
        }
        helper.succeed();
    }

    private static void packetsRoundTrip(GameTestHelper helper) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        SoundStartS2CPacket start = THUD.at(new Vector3d(1.5, 64, -3)).category(SoundSource.AMBIENT).range(48).gain(0.5f).priority(2).muffle(0.25f).input("force", 0.75f).toPacket(7, 1234L);
        SoundStartS2CPacket.CODEC.encode(buffer, start);
        helper.assertTrue(start.equals(SoundStartS2CPacket.CODEC.decode(buffer)), "Start packet changed");
        SoundInputS2CPacket input = new SoundInputS2CPacket(7, "force", 0.25f);
        SoundInputS2CPacket.CODEC.encode(buffer, input);
        helper.assertTrue(input.equals(SoundInputS2CPacket.CODEC.decode(buffer)), "Input packet changed");
        SoundStopS2CPacket stop = new SoundStopS2CPacket(7);
        SoundStopS2CPacket.CODEC.encode(buffer, stop);
        helper.assertTrue(stop.equals(SoundStopS2CPacket.CODEC.decode(buffer)), "Stop packet changed");
        helper.succeed();
    }
}
