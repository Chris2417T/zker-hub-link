package com.zkerhub.link.app;

/**
 * One of the twenty built-in chimes (DECISIONS S46, S82; B-2): the notes of {@link ChimeCatalogue} rendered as the mockup's
 * tone() makes them (an ideal wave, an exponential rise over 12 ms and an exponential fall to the end of the note), added
 * together and clamped, as 16-bit mono samples. A short fade at the very end stops a note that runs past the chime's length
 * (S35). Pure Java, so a test can check length, onsets, frequencies and peak. Volume is whole percent. The sound's numbers
 * and formulas are in the catalogue.
 */
final class ChimeWave {
    private ChimeWave() {
    }

    /** The first chime, as it was before there were more. */
    static short[] render(int rateHz, long lengthMs, long fadeMs, int volumePct) {
        return render(rateHz, lengthMs, fadeMs, volumePct, 0);
    }

    static short[] render(int rateHz, long lengthMs, long fadeMs, int volumePct, int sound) {
        int n = (int) (rateHz * lengthMs / Theme.MS_PER_S);
        short[] out = new short[Math.max(0, n)];
        double[] sum = new double[out.length];
        double gain = ChimeCatalogue.gain(volumePct);
        for (ChimeCatalogue.Note note : ChimeCatalogue.notes(sound, lengthMs / (double) Theme.MS_PER_S)) {
            int from = Math.max(0, (int) Math.round(note.start * rateHz));
            int to = Math.min(n, (int) Math.round((note.start + note.dur) * rateHz));
            for (int i = from; i < to; i++) {
                double t = i / (double) rateHz - note.start;
                sum[i] += ChimeCatalogue.wave(note, t) * ChimeCatalogue.envelope(gain * note.gain, note.dur, t);
            }
        }
        // The fade never reaches back past the middle, however short the chime
        long fade = Math.min(rateHz * fadeMs / Theme.MS_PER_S, n / 2);
        for (int i = 0; i < n; i++) {
            double env = fade > 0 && n - 1 - i < fade ? (n - 1 - i) / (double) fade : 1;
            out[i] = ChimeCatalogue.sample(sum[i] * env);
        }
        return out;
    }
}
