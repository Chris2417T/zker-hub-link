package com.zkerhub.link.app;

/**
 * The twenty gear tones (DECISIONS G1, G3): short synthesized sounds, a port of the table in the gear-tones proposal. Each tone is a few
 * notes in our own code, so there are no sound files and no licences. Pure data: a tone is a name and a list of notes, and
 * {@link GearToneWave} turns the notes into samples. What is stored is the tone's id, 1 to 20, so a tone can be taken out later without
 * moving the others.
 */
final class GearToneCatalogue {
    static final int COUNT = 20;
    static final int FIRST_ID = 1;
    /** The wave of a note; the first four are {@link ChimeCatalogue}'s, and noise is low-passed random numbers. */
    static final int SINE = ChimeCatalogue.SINE;
    static final int TRIANGLE = ChimeCatalogue.TRIANGLE;
    static final int SQUARE = ChimeCatalogue.SQUARE;
    static final int SAWTOOTH = ChimeCatalogue.SAWTOOTH;
    static final int NOISE = 4;

    /** The columns of a note row: start, length (ms), frequency, the frequency a sweep ends on (0 for a steady note), wave, gain, attack (ms), noise low-pass (Hz). */
    static final int START = 0;
    static final int LENGTH = 1;
    static final int FREQ = 2;
    static final int FREQ_END = 3;
    static final int WAVE = 4;
    static final int GAIN = 5;
    static final int ATTACK = 6;
    static final int LOW_PASS = 7;

    private static final String[] NAMES = {"Glass tick", "Soft pop", "Low knock", "Step up", "Step down", "Wood block", "Felt key", "Desk bell",
        "Latch", "Bubble", "Fifth hum", "Marble", "Beep pair", "Triad", "Echo dot", "Air puff", "Spark", "Deep gong", "Tap-tap", "Swell"};

    private static double[] n(double start, double len, double freq, double freqEnd, int wave, double gain, double attack) {
        return new double[] {start, len, freq, freqEnd, wave, gain, attack, 0};
    }

    private static double[] noise(double start, double len, double gain, double attack, double lowPass) {
        return new double[] {start, len, 0, 0, NOISE, gain, attack, lowPass};
    }

    private static final double[][][] NOTES = {
        {n(0, 70, 2400, 0, SINE, 1, 2), n(0, 50, 3600, 0, SINE, .3, 2)},
        {n(0, 90, 900, 300, SINE, 1, 3)},
        {n(0, 150, 150, 90, SINE, 1, 3), noise(0, 40, .5, 1, 600)},
        {n(0, 90, 660, 0, SINE, 1, 6), n(110, 120, 880, 0, SINE, 1, 6)},
        {n(0, 90, 880, 0, SINE, 1, 6), n(110, 140, 660, 0, SINE, 1, 6)},
        {n(0, 60, 1100, 0, TRIANGLE, 1, 1), n(0, 40, 1650, 0, SINE, .4, 1)},
        {n(0, 260, 523, 0, TRIANGLE, 1, 8), n(0, 200, 1046, 0, SINE, .25, 8)},
        {n(0, 450, 1568, 0, SINE, .8, 3), n(0, 250, 4234, 0, SINE, .25, 3)},
        {noise(0, 25, .9, 1, 3500), n(45, 30, 1800, 0, TRIANGLE, .7, 1)},
        {n(0, 110, 400, 1200, SINE, 1, 4)},
        {n(0, 180, 330, 0, TRIANGLE, .7, 10), n(0, 180, 495, 0, TRIANGLE, .5, 10)},
        {n(0, 45, 2000, 0, SINE, 1, 1), n(70, 40, 1700, 0, SINE, .8, 1), n(125, 35, 1450, 0, SINE, .6, 1)},
        {n(0, 45, 750, 0, SQUARE, .35, 2), n(90, 45, 750, 0, SQUARE, .35, 2)},
        {n(0, 250, 784, 0, SINE, .5, 4), n(50, 250, 988, 0, SINE, .5, 4), n(100, 250, 1175, 0, SINE, .5, 4)},
        {n(0, 260, 1200, 0, SINE, 1, 4), n(180, 220, 1200, 0, SINE, .3, 4)},
        {noise(0, 130, 1, 18, 1200)},
        {n(0, 60, 3000, 3600, SINE, .8, 1), n(20, 60, 4500, 0, SINE, .3, 1)},
        {n(0, 500, 220, 0, SINE, .8, 6), n(0, 350, 554, 0, SINE, .35, 6), n(0, 200, 880, 0, SINE, .15, 6)},
        {n(0, 30, 1300, 0, TRIANGLE, 1, 1), n(90, 30, 1300, 0, TRIANGLE, 1, 1)},
        {n(0, 240, 523, 0, SINE, .5, 120), n(0, 240, 659, 0, SINE, .5, 120)},
    };

    private GearToneCatalogue() {
    }

    /** A stored id brought to a tone that exists: anything below the first or above the last is the first. */
    static int clamp(int id) {
        return id < FIRST_ID || id > FIRST_ID + COUNT - 1 ? FIRST_ID : id;
    }

    static String name(int id) {
        return NAMES[clamp(id) - FIRST_ID];
    }

    /** The notes of a tone, one {@code double[]} per note, indexed by the column names above. */
    static double[][] notes(int id) {
        return NOTES[clamp(id) - FIRST_ID];
    }

    /** The end of the last note, in whole milliseconds: how long the tone sounds. */
    static long lengthMs(int id) {
        double end = 0;
        for (double[] note : notes(id)) {
            end = Math.max(end, note[START] + note[LENGTH]);
        }
        return Math.round(end);
    }

    /** The ids of the tone chips in list order. */
    static long[] chipIds() {
        long[] ids = new long[COUNT];
        for (int i = 0; i < COUNT; i++) {
            ids[i] = FIRST_ID + i;
        }
        return ids;
    }

    /** The chip names in the order of {@link #chipIds()}: the number and the name. */
    static String[] chipNames() {
        String[] names = new String[COUNT];
        for (int i = 0; i < COUNT; i++) {
            names[i] = (FIRST_ID + i) + " " + NAMES[i];
        }
        return names;
    }
}
