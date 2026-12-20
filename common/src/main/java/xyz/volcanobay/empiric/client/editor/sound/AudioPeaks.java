package xyz.volcanobay.empiric.client.editor.sound;

import xyz.volcanobay.empiric.core.sound.SoundSamples;

import java.util.HashMap;
import java.util.Map;

/**
 * A rough outline of each recording for drawing its waveform. Each value is the loudest sample in a short stretch, so
 * a waveform at any zoom only reads a few values per pixel. Outlines are made when first drawn and remade when the
 * recording reloads.
 */
final class AudioPeaks {

    /** How many samples each value covers. */
    static final int BUCKET = 256;

    private static final Map<String, Outline> OUTLINES = new HashMap<>();

    private record Outline(float[] source, float[] peaks) {
    }

    private AudioPeaks() {
    }

    /** The outline of a recording, or null if it isn't loaded. */
    static float[] of(String recording) {
        float[][] stereo = SoundSamples.stereo(recording);
        if (stereo == null) {
            OUTLINES.remove(recording);
            return null;
        }
        Outline known = OUTLINES.get(recording);
        if (known != null && known.source() == stereo[0]) {
            return known.peaks();
        }
        float[] left = stereo[0];
        float[] right = stereo[1];
        float[] peaks = new float[(left.length + BUCKET - 1) / BUCKET];
        for (int bucket = 0; bucket < peaks.length; bucket++) {
            int end = Math.min(left.length, (bucket + 1) * BUCKET);
            float peak = 0;
            for (int i = bucket * BUCKET; i < end; i++) {
                peak = Math.max(peak, Math.max(Math.abs(left[i]), Math.abs(right[i])));
            }
            peaks[bucket] = Math.min(1, peak);
        }
        OUTLINES.put(recording, new Outline(left, peaks));
        return peaks;
    }

    /** The loudest value between two sample positions, or 0 outside the recording. */
    static float peak(float[] peaks, long from, long to) {
        int first = (int) Math.max(0, Math.floorDiv(from, BUCKET));
        int last = (int) Math.min(peaks.length - 1L, Math.floorDiv(Math.max(from, to - 1), BUCKET));
        float peak = 0;
        for (int bucket = first; bucket <= last; bucket++) {
            peak = Math.max(peak, peaks[bucket]);
        }
        return peak;
    }
}
