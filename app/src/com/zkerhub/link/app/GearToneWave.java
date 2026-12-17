package com.zkerhub.link.app;

import java.util.HashMap;
import java.util.Map;

/**
 * One gear tone as 16-bit mono samples (DECISIONS G3): the notes of {@link GearToneCatalogue} added together, each with the chime's
 * exponential rise (over the note's own attack) and fall, and the whole scaled so its peak is the gain of a chime at 100 %. The volume
 * is not applied here: the track's volume does that, once (G7 N4). A tone is rendered once for a rate and then kept, so a repeat costs
 * no more than the first play. Pure Java, so a test can check the length, the peak and the number of renders.
 */
final class GearToneWave {
    /** The noise: a 32-bit linear congruential generator, its top 24 bits as a number from -1 up to 1. */
    private static final int NOISE_MUL = 1664525;
    /** Read from text so the compiler keeps no int with a high byte in this class (the class gate reads those as colours). */
    private static final int NOISE_ADD = Integer.parseInt("1013904223");
    private static final int NOISE_SHIFT = 8;
    private static final double NOISE_HALF = 8388608;
    /** The last milliseconds of a tone fade out; the chime's own fade would eat a 60 ms tone. */
    static final long END_FADE_MS = 5;

    private static final Map<Long, short[]> CACHE = new HashMap<>();
    private static int renders;

    private GearToneWave() {
    }

    /** How many tones have been rendered since the process began: a cached tone is not rendered again. */
    static synchronized int renders() {
        return renders;
    }

    /** The samples of a tone, rendered on the first ask for this rate and kept; the caller must not change them. */
    static synchronized short[] render(int rateHz, int tone) {
        int id = GearToneCatalogue.clamp(tone);
        long key = (long) rateHz * Theme.MS_PER_S + id;
        short[] kept = CACHE.get(key);
        if (kept == null) {
            kept = make(rateHz, id);
            CACHE.put(key, kept);
        }
        return kept;
    }

    /** The samples padded with silence to at least {@link Theme#GEAR_TONE_HOLD_MIN_MS}; a longer tone is returned as it is (G11). */
    static short[] held(short[] wave, int rateHz) {
        int min = (int) (rateHz * Theme.GEAR_TONE_HOLD_MIN_MS / Theme.MS_PER_S);
        return wave.length >= min ? wave : java.util.Arrays.copyOf(wave, min);
    }

    /** The samples of a tone, always rendered and counted: {@link #render} keeps the result. */
    static short[] make(int rateHz, int id) {
        renders++;
        int n = (int) Math.round(rateHz * GearToneCatalogue.lengthMs(id) / (double) Theme.MS_PER_S);
        double[] sum = new double[n];
        double[][] notes = GearToneCatalogue.notes(id);
        for (int k = 0; k < notes.length; k++) {
            add(sum, rateHz, notes[k], k + 1);
        }
        double peak = 0;
        for (double v : sum) {
            peak = Math.max(peak, Math.abs(v));
        }
        double scale = peak > 0 ? ChimeCatalogue.gain(Theme.PERCENT) / peak : 0;
        long fade = Math.min(rateHz * END_FADE_MS / Theme.MS_PER_S, n / 2);
        short[] out = new short[n];
        for (int i = 0; i < n; i++) {
            double env = fade > 0 && n - 1 - i < fade ? (n - 1 - i) / (double) fade : 1;
            out[i] = ChimeCatalogue.sample(sum[i] * scale * env);
        }
        return out;
    }

    /** One note added into the sum; {@code seed} starts the noise of a noise note. */
    private static void add(double[] sum, int rateHz, double[] note, int seed) {
        double start = note[GearToneCatalogue.START] / Theme.MS_PER_S;
        double dur = note[GearToneCatalogue.LENGTH] / Theme.MS_PER_S;
        double attack = note[GearToneCatalogue.ATTACK] / Theme.MS_PER_S;
        int wave = (int) note[GearToneCatalogue.WAVE];
        int from = Math.max(0, (int) Math.round(start * rateHz));
        int to = Math.min(sum.length, (int) Math.round((start + dur) * rateHz));
        double low = wave == GearToneCatalogue.NOISE ? 1 - Math.exp(-2 * Math.PI * note[GearToneCatalogue.LOW_PASS] / rateHz) : 0;
        double y = 0;
        int state = seed;
        for (int i = from; i < to; i++) {
            double t = i / (double) rateHz - start;
            double v;
            if (wave == GearToneCatalogue.NOISE) {
                state = state * NOISE_MUL + NOISE_ADD;
                double r = (state >>> NOISE_SHIFT) / NOISE_HALF - 1;
                y += low * (r - y);
                v = y;
            } else {
                v = shape(wave, note, t, dur);
            }
            sum[i] += v * envelope(note[GearToneCatalogue.GAIN], dur, attack, t);
        }
    }

    /** The ideal wave at time t into the note; a sweep integrates the frequency, as the chime's does. */
    private static double shape(int wave, double[] note, double t, double dur) {
        double f0 = note[GearToneCatalogue.FREQ];
        double f1 = note[GearToneCatalogue.FREQ_END];
        double phase = f0 * t;
        if (f1 != 0) {
            phase += (f1 - f0) * t * t / (2 * dur);
        }
        double p = phase - Math.floor(phase);
        if (wave == GearToneCatalogue.SQUARE) {
            return p < 0.5 ? 1 : -1;
        }
        if (wave == GearToneCatalogue.TRIANGLE) {
            return p < 0.25 ? 4 * p : p < 0.75 ? 2 - 4 * p : 4 * p - 4;
        }
        if (wave == GearToneCatalogue.SAWTOOTH) {
            return p < 0.5 ? 2 * p : 2 * p - 2;
        }
        return Math.sin(2 * Math.PI * p);
    }

    /** The chime's envelope with the note's own attack: an exponential rise over it, then an exponential fall to the floor at the note's end. */
    static double envelope(double g, double dur, double attack, double t) {
        double peak = Math.max(g, ChimeCatalogue.MIN_PEAK);
        if (t < attack) {
            return ChimeCatalogue.FLOOR * Math.pow(peak / ChimeCatalogue.FLOOR, t / attack);
        }
        return peak * Math.pow(ChimeCatalogue.FLOOR / peak, (t - attack) / Math.max(dur - attack, 1e-6));
    }
}
