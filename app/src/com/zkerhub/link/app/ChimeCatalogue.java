package com.zkerhub.link.app;

/**
 * The twenty chimes (DECISIONS S46, S73, S82, S160; B-2). Each is a port of the mockup's {@code CHIMES} list
 * (settings-interaction-01.html): a few notes of one waveform, made in our own code, so there are no sound files and
 * no licences. Pure data: a chime is a name and a list of {@link Note}s for a given length. {@link ChimeWave} turns the
 * notes into samples.
 */
final class ChimeCatalogue {
    static final int COUNT = 20;

    /**
     * What is stored for a chime is its id, not its place in the list. Marimba (7) and Low hum (11) were removed (S160), so
     * their ids are never used again and a stored one reads as Ding; the other ten keep the ids they always had, and the ten
     * new chimes are 12 to 21. The list the owner sees is {@link #IDS} in order.
     */
    private static final int[] IDS = {0, 1, 2, 3, 4, 5, 6, 8, 9, 10, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21};
    private static final int MAX_ID = 21;

    static final int SINE = 0;
    static final int SQUARE = 1;
    static final int TRIANGLE = 2;
    static final int SAWTOOTH = 3;

    /** The mockup's volume factor: a chime at 100 % has a gain of this. */
    static final double VOLUME_SCALE = 0.6;
    /** The envelope's start and end level, and the length of its rise (the mockup's tone()). */
    static final double FLOOR = 0.0001;
    static final double MIN_PEAK = 0.0002;
    static final double RISE_S = 0.012;

    /** By id; a removed chime has none. */
    private static final String[] NAMES = {"Ding", "Ding-dong", "Triple beep", "Rising", "Falling", "Soft bell", "Double pip",
        null, "Alert", "Chord", "Tick-tock", null, "Pulse", "Siren", "Chirps", "Klaxon", "Sonar", "Staccato", "Arpeggio",
        "Warble", "Zap", "Fanfare"};

    /** One note, in seconds. {@code freqEnd} is 0 for a steady note, else the frequency it sweeps to by its end. */
    static final class Note {
        final double start;
        final double dur;
        final double freq;
        final double freqEnd;
        final int wave;
        /** The note's gain as a share of the chime's gain. */
        final double gain;

        Note(double start, double dur, double freq, int wave, double gain, double freqEnd) {
            this.start = start;
            this.dur = dur;
            this.freq = freq;
            this.wave = wave;
            this.gain = gain;
            this.freqEnd = freqEnd;
        }
    }

    private ChimeCatalogue() {
    }

    /** The id of the chime at a place in the list, 0 to {@link #COUNT} - 1. */
    static int id(int place) {
        return IDS[Math.max(0, Math.min(COUNT - 1, place))];
    }

    /** A stored id brought to a chime that exists: below 0 or a removed chime reads as Ding, above the last as the last. */
    static int clamp(int index) {
        int i = Math.min(MAX_ID, index);
        return i < 0 || NAMES[i] == null ? 0 : i;
    }

    /** The ids of the chime chips in list order: the one list Guided setup and the Chime page both show. */
    static long[] chipIds() {
        long[] ids = new long[COUNT];
        for (int place = 0; place < COUNT; place++) {
            ids[place] = IDS[place];
        }
        return ids;
    }

    /** The chip names, in the order of {@link #chipIds()}: place number and the name of the chime with that id. */
    static String[] chipNames() {
        String[] names = new String[COUNT];
        for (int place = 0; place < COUNT; place++) {
            names[place] = "♪ " + (place + 1) + " " + name(IDS[place]);
        }
        return names;
    }

    /** The chime after this one, back to the first after the last: what a tap on the quick button chooses (S67). */
    static int next(int index) {
        int i = clamp(index);
        for (int place = 0; place < COUNT; place++) {
            if (IDS[place] == i) {
                return IDS[place + 1 >= COUNT ? 0 : place + 1];
            }
        }
        return 0;
    }

    static String name(int index) {
        return NAMES[clamp(index)];
    }

    /** The last place in the list, for a stepper's range. */
    static int last() {
        return COUNT - 1;
    }

    private static Note n(double start, double dur, double freq, int wave, double gain) {
        return new Note(start, dur, freq, wave, gain, 0);
    }

    /** The notes of a chime whose length is {@code len} seconds, exactly as the mockup's CHIMES entry builds them. */
    static Note[] notes(int index, double len) {
        switch (clamp(index)) {
            case 0:
                return new Note[] {n(0, len, 880, SINE, 1)};
            case 1:
                return new Note[] {n(0, len * .5, 660, SINE, 1), n(len * .5, len * .5, 523, SINE, 1)};
            case 2: {
                Note[] out = new Note[3];
                for (int i = 0; i < 3; i++) {
                    out[i] = n(i * len / 3, len / 3 * .7, 1000, SQUARE, 1);
                }
                return out;
            }
            case 3:
                return new Note[] {new Note(0, len, 500, SINE, 1, 1000)};
            case 4:
                return new Note[] {new Note(0, len, 1000, SINE, 1, 500)};
            case 5:
                return new Note[] {n(0, len * 1.4, 1318, SINE, 1), n(0, len * .8, 2636, SINE, .25)};
            case 6:
                return new Note[] {n(0, len * .35, 1500, TRIANGLE, 1.6), n(len * .5, len * .35, 1500, TRIANGLE, 1.6)};
            case 8: {
                Note[] out = new Note[4];
                for (int i = 0; i < 4; i++) {
                    out[i] = n(i * len / 4, len / 4 * .9, i % 2 == 1 ? 600 : 800, SAWTOOTH, 1.5);
                }
                return out;
            }
            case 9:
                return new Note[] {n(0, len, 523, SINE, .57), n(0, len, 659, SINE, .57), n(0, len, 784, SINE, .57)};
            case 10:
                return new Note[] {n(0, len * .25, 2000, SQUARE, 1), n(len * .5, len * .25, 1500, SQUARE, 1)};
            case 12: {
                Note[] out = new Note[4];
                for (int i = 0; i < 4; i++) {
                    out[i] = n(i * len / 4, len / 4 * .7, 1200, SQUARE, 1);
                }
                return out;
            }
            case 13:
                return new Note[] {new Note(0, len * .5, 800, SQUARE, 1, 1600), new Note(len * .5, len * .5, 1600, SQUARE, 1, 800)};
            case 14:
                return new Note[] {n(0, len * .25, 1400, SQUARE, 1), n(len * .25, len * .25, 1800, SQUARE, 1), n(len * .5, len * .3, 2200, SQUARE, 1)};
            case 15: {
                Note[] out = new Note[3];
                for (int i = 0; i < 3; i++) {
                    out[i] = n(i * len / 3, len / 3 * .9, i % 2 == 1 ? 1250 : 1000, SQUARE, 1);
                }
                return out;
            }
            case 16:
                return new Note[] {n(0, len * .6, 1500, SINE, 1), n(len * .5, len * .5, 1500, SINE, 1)};
            case 17:
                return new Note[] {n(0, len * .2, 1800, SQUARE, 1), n(len * .3, len * .2, 1800, SQUARE, 1),
                    n(len * .6, len * .2, 1800, SQUARE, 1)};
            case 18:
                return new Note[] {n(0, len * .3, 880, SQUARE, 1), n(len * .3, len * .3, 1108, SQUARE, 1),
                    n(len * .6, len * .3, 1318, SQUARE, 1)};
            case 19: {
                Note[] out = new Note[6];
                for (int i = 0; i < 6; i++) {
                    out[i] = n(i * len / 6, len / 6 * .9, i % 2 == 1 ? 1800 : 1400, SQUARE, 1);
                }
                return out;
            }
            case 20:
                return new Note[] {new Note(0, len, 3000, SQUARE, 1, 1000)};
            default:
                return new Note[] {n(0, len * .3, 1000, SQUARE, 1), n(len * .35, len * .3, 1000, SQUARE, 1),
                    n(len * .7, len * .3, 1500, SQUARE, 1)};
        }
    }

    /** The gain of a chime at a volume in whole percent: the mockup's volume x 0.6. */
    static double gain(int volumePct) {
        return Math.max(0, Math.min(100, volumePct)) / 100.0 * VOLUME_SCALE;
    }

    /** A summed signal (1 is full scale) clamped, as 16-bit samples. */
    static short sample(double sum) {
        return (short) Math.round(Math.max(-1, Math.min(1, sum)) * 32767);
    }

    /** The mockup's tone() envelope at time t into a note of length dur and peak gain g: exponential rise, exponential fall. */
    static double envelope(double g, double dur, double t) {
        double peak = Math.max(g, MIN_PEAK);
        if (t < RISE_S) {
            return FLOOR * Math.pow(peak / FLOOR, t / RISE_S);
        }
        return peak * Math.pow(FLOOR / peak, (t - RISE_S) / Math.max(dur - RISE_S, 1e-6));
    }

    /** The note's wave at time t into it: a sweep integrates the frequency, so the phase gains half the change over t. */
    static double wave(Note note, double t) {
        double phase = note.freq * t;
        if (note.freqEnd != 0) {
            phase += (note.freqEnd - note.freq) * t * t / (2 * note.dur);
        }
        double p = phase - Math.floor(phase);
        // The Web Audio OscillatorType waves, ideal
        if (note.wave == SQUARE) {
            return p < 0.5 ? 1 : -1;
        }
        if (note.wave == TRIANGLE) {
            return p < 0.25 ? 4 * p : p < 0.75 ? 2 - 4 * p : 4 * p - 4;
        }
        if (note.wave == SAWTOOTH) {
            return p < 0.5 ? 2 * p : 2 * p - 2;
        }
        return Math.sin(2 * Math.PI * p);
    }


}
