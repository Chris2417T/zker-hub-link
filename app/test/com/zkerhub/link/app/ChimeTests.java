package com.zkerhub.link.app;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * B-2 chimes (DECISIONS S73, refuter-87 K34 to K41): the synthesized sounds, the one-at-a-time sequencer with its
 * preview, the sound and channel choices read at the start of each chime, rising volume and the stored choices. Plain
 * JVM. K42 (ducking on the 7X) and K43 (the page on a screen) are not run here.
 */
public final class ChimeTests {
    interface Body {
        void run() throws Exception;
    }

    private static final List<String> failures = new ArrayList<>();
    private static int passed;
    private static Path probeDir;

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("K34 the chimes have no click at the start, the end, the pulse joins or a repeat", ChimeTests::noClick);
        run("K34 the catalogue: distinct named sounds, a cycle that wraps", ChimeTests::catalogue);
        run("S82 the names are the mockup's, in order", ChimeTests::mockupNames);
        run("S82 each note sounds at the mockup's frequency, sweeps at start and end", ChimeTests::mockupFrequencies);
        run("S160 the 20 chimes: all as loud as Ding and unclipped, 800 to 3000 Hz, no longer than the longest, old ids kept", ChimeTests::newChimes);
        run("S160a the Settings grid: values are ids, one button per chime, no name or id twice", ChimeTests::soundGrid);
        run("J1 Guided setup and Settings build one chime list: ids and names alike, every chime reachable, old wizard values read by the S160 rule", ChimeTests::sharedList);
        run("S82 each note starts when the mockup says, within 2 ms", ChimeTests::mockupOnsets);
        run("K35 the list is in a non-UI class; no UI enum over nine values and no UI switch", ChimeTests::listPlacement);
        run("K36 a second tap stops a preview within 50 ms; a preview and a warning give one track", ChimeTests::previewRules);
        run("brief 118 a tap on the sound grid during a preview stops it and plays the new sound from the start", ChimeTests::previewAgain);
        run("K36 every focus request has one release", ChimeTests::focusPairs);
        run("K37 K38 the gap is the engine's by the clock; chimes never overlap and none is dropped", ChimeTests::gapsByClock);
        run("K39 rising volume is clamped, resets on a new warning, and goes through track.setVolume", ChimeTests::risingVolume);
        run("K40 a sound change mid-chime lets it finish; chime off cancels within 50 ms", ChimeTests::soundChange);
        run("K41 a channel switch applies from the next chime; the usage values live in Theme", ChimeTests::channelChange);
        run("store: the sound and channel are clamped, defaulted and round-trip", ChimeTests::storage);
        run("hook: cycleChime and the chime name exist for the quick button; the page rows exist", ChimeTests::hookAndPage);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " chime cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   chime " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL chime " + name + ": " + t);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void eq(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }

    private static String source(String name) throws Exception {
        return new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/" + name + ".java")), StandardCharsets.UTF_8);
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) {
            n++;
        }
        return n;
    }

    /* ------------------------------------------------------------------ fakes */

    private static final class Clock implements Anim.Clock {
        long t = 1000;

        @Override
        public long now() {
            return t;
        }
    }

    private static final class Track implements ChimeSequencer.Handle {
        final int sound;
        final int channel;
        final long length;
        final long startedAt;
        final Clock clock;
        int releases;
        long releasedAt = -1;
        boolean faded;

        Track(Clock clock, long length, int sound, int channel) {
            this.clock = clock;
            this.length = length;
            this.sound = sound;
            this.channel = channel;
            this.startedAt = clock.t;
        }

        @Override
        public boolean done() {
            return false;
        }

        @Override
        public void release() {
            releases++;
            releasedAt = clock.t;
        }

        @Override
        public void fadeOutAndRelease() {
            faded = true;
            release();
        }

        boolean live() {
            return releases == 0;
        }
    }

    private static final class Rig implements ChimeSequencer.Device, ChimeSequencer.Choice {
        final Clock clock = new Clock();
        final List<Track> started = new ArrayList<>();
        int sound;
        int channel;
        final ChimeSequencer seq = new ChimeSequencer(this, clock, this);

        @Override
        public ChimeSequencer.Handle start(int volumePct, long lengthMs, int soundNow, int channelNow) {
            Track t = new Track(clock, lengthMs, soundNow, channelNow);
            started.add(t);
            return t;
        }

        @Override
        public int sound() {
            return sound;
        }

        @Override
        public int channel() {
            return channel;
        }

        int live() {
            int n = 0;
            for (Track t : started) {
                n += t.live() ? 1 : 0;
                check(t.releases <= 1, "a track was released twice");
            }
            return n;
        }

        void advance(long ms) {
            clock.t += ms;
            seq.poll();
        }
    }

    /* ------------------------------------------------------------------ K34 */

    static void noClick() {
        double full = Theme.CHIME_FULL_SCALE;
        double edge = Theme.CHIME_EDGE_LEVEL * full;
        double jump = Theme.CHIME_JUMP_MAX * full;
        for (int place = 0; place < ChimeCatalogue.COUNT; place++) {
            int sound = ChimeCatalogue.id(place);
            for (long length : new long[] {200, 500, 2000}) {
                for (int volume : new int[] {10, 100}) {
                    short[] w = ChimeWave.render(Theme.CHIME_RATE_HZ, length, Theme.CHIME_FADE_MS, volume, sound);
                    String at = " (" + ChimeCatalogue.name(sound) + ", " + length + " ms, " + volume + " %)";
                    eq((int) (Theme.CHIME_RATE_HZ * length / Theme.MS_PER_S), w.length);
                    check(Math.abs(w[0]) <= edge, "start ramp" + at + ": " + w[0]);
                    check(Math.abs(w[w.length - 1]) <= edge, "end ramp" + at + ": " + w[w.length - 1]);
                    // Every note joins in silence: its envelope starts and ends at the floor
                    // (where no other note is sounding: overlapping notes add by design)
                    double[][] notes = mockNotes(sound, length / 1000.0);
                    for (double[] note : notes) {
                        int from = (int) Math.round(note[0] * Theme.CHIME_RATE_HZ);
                        int to = (int) Math.round((note[0] + note[1]) * Theme.CHIME_RATE_HZ);
                        if (from > 0 && from < w.length && alone(notes, note, note[0])) {
                            check(Math.abs(w[from]) <= edge, "note start join at " + from + at + ": " + w[from]);
                        }
                        if (to < w.length && alone(notes, note, note[0] + note[1])) {
                            check(Math.abs(w[to]) <= edge, "note end join at " + to + at + ": " + w[to]);
                        }
                    }
                    int worst = 0;
                    int peak = 0;
                    for (int i = 1; i < w.length; i++) {
                        worst = Math.max(worst, Math.abs(w[i] - w[i - 1]));
                    }
                    for (short s : w) {
                        peak = Math.max(peak, Math.abs(s));
                    }
                    // Square and sawtooth notes jump by design (S82); everything else keeps the limit
                    check(jumpsByDesign(sound) || worst <= jump, "largest step " + worst + " over " + jump + at);
                    // A repeat with no gap at all joins the end to the start
                    check(Math.abs(w[0] - w[w.length - 1]) <= jump, "repeat join" + at);
                    check(peak <= 32767, "no clipping" + at);
                    if (volume == 100) {
                        // The mockup's volume x 0.6 and its quietest notes (gain 0.15) put the peak near a sixth of full scale
                        check(peak > full / 8, "audible" + at + ": " + peak);
                    }
                }
            }
        }
    }

    static void catalogue() {
        eq(20, ChimeCatalogue.COUNT);
        Set<String> names = new HashSet<>();
        List<short[]> waves = new ArrayList<>();
        for (int i = 0; i < ChimeCatalogue.COUNT; i++) {
            String n = ChimeCatalogue.name(ChimeCatalogue.id(i));
            check(n != null && !n.isEmpty() && n.length() <= 24, "a short name: " + n);
            check(names.add(n), "distinct name " + n);
            short[] w = ChimeWave.render(Theme.CHIME_RATE_HZ, 500, Theme.CHIME_FADE_MS, 100, ChimeCatalogue.id(i));
            for (short[] other : waves) {
                check(!Arrays.equals(other, w), n + " sounds like another chime");
            }
            waves.add(w);
        }
        eq(0, ChimeCatalogue.clamp(-5));
        eq(ChimeCatalogue.id(ChimeCatalogue.COUNT - 1), ChimeCatalogue.clamp(500));
        eq(1, ChimeCatalogue.next(0));
        eq(0, ChimeCatalogue.next(ChimeCatalogue.id(ChimeCatalogue.COUNT - 1)));
        // The removed ids are skipped
        eq(8, ChimeCatalogue.next(6));
        eq(12, ChimeCatalogue.next(10));
        eq(1, ChimeCatalogue.next(-3));
        // The 4-argument render is the first chime, as it was before B-2
        check(Arrays.equals(ChimeWave.render(Theme.CHIME_RATE_HZ, 500, 40, 60), ChimeWave.render(Theme.CHIME_RATE_HZ, 500, 40, 60, 0)),
                "the old render is chime 0");
    }

    /* ------------------------------------------------------------------ S82 the mockup's twelve */

    private static final String[] MOCK_NAMES = {"Ding", "Ding-dong", "Triple beep", "Rising", "Falling", "Soft bell", "Double pip",
        "Alert", "Chord", "Tick-tock", "Pulse", "Siren", "Chirps", "Klaxon", "Sonar", "Staccato", "Arpeggio", "Warble", "Zap",
        "Fanfare"};
    private static final int SINE = 0;
    private static final int SQUARE = 1;
    private static final int TRIANGLE = 2;
    private static final int SAWTOOTH = 3;

    private static double[] mockNote(double start, double dur, double f, int wave, double gain, double f2) {
        return new double[] {start, dur, f, f2, wave, gain};
    }

    /**
     * The mockup's CHIMES (settings-interaction-01.html:259-272), written out a second time from the spec, for length L in
     * seconds: {start, duration, frequency, sweep end (0 = none), wave, gain share}.
     */
    private static double[][] mockNotes(int i, double L) {
        switch (i) {
            case 0:
                return new double[][] {mockNote(0, L, 880, SINE, 1, 0)};
            case 1:
                return new double[][] {mockNote(0, L * .5, 660, SINE, 1, 0), mockNote(L * .5, L * .5, 523, SINE, 1, 0)};
            case 2:
                return new double[][] {mockNote(0, L / 3 * .7, 1000, SQUARE, 1, 0), mockNote(L / 3, L / 3 * .7, 1000, SQUARE, 1, 0),
                    mockNote(2 * L / 3, L / 3 * .7, 1000, SQUARE, 1, 0)};
            case 3:
                return new double[][] {mockNote(0, L, 500, SINE, 1, 1000)};
            case 4:
                return new double[][] {mockNote(0, L, 1000, SINE, 1, 500)};
            case 5:
                return new double[][] {mockNote(0, L * 1.4, 1318, SINE, 1, 0), mockNote(0, L * .8, 2636, SINE, .25, 0)};
            case 6:
                return new double[][] {mockNote(0, L * .35, 1500, TRIANGLE, 1.6, 0), mockNote(L * .5, L * .35, 1500, TRIANGLE, 1.6, 0)};
            case 8:
                return new double[][] {mockNote(0, L / 4 * .9, 800, SAWTOOTH, 1.5, 0), mockNote(L / 4, L / 4 * .9, 600, SAWTOOTH, 1.5, 0),
                    mockNote(2 * L / 4, L / 4 * .9, 800, SAWTOOTH, 1.5, 0), mockNote(3 * L / 4, L / 4 * .9, 600, SAWTOOTH, 1.5, 0)};
            case 9:
                return new double[][] {mockNote(0, L, 523, SINE, .57, 0), mockNote(0, L, 659, SINE, .57, 0), mockNote(0, L, 784, SINE, .57, 0)};
            case 10:
                return new double[][] {mockNote(0, L * .25, 2000, SQUARE, 1, 0), mockNote(L * .5, L * .25, 1500, SQUARE, 1, 0)};
            case 12: {
                double[][] out = new double[4][];
                for (int k = 0; k < 4; k++) {
                    out[k] = mockNote(k * L / 4, L / 4 * .7, 1200, SQUARE, 1, 0);
                }
                return out;
            }
            case 13:
                return new double[][] {mockNote(0, L * .5, 800, SQUARE, 1, 1600), mockNote(L * .5, L * .5, 1600, SQUARE, 1, 800)};
            case 14:
                return new double[][] {mockNote(0, L * .25, 1400, SQUARE, 1, 0), mockNote(L * .25, L * .25, 1800, SQUARE, 1, 0),
                    mockNote(L * .5, L * .3, 2200, SQUARE, 1, 0)};
            case 15: {
                double[][] out = new double[3][];
                for (int k = 0; k < 3; k++) {
                    out[k] = mockNote(k * L / 3, L / 3 * .9, k % 2 == 1 ? 1250 : 1000, SQUARE, 1, 0);
                }
                return out;
            }
            case 16:
                return new double[][] {mockNote(0, L * .6, 1500, SINE, 1, 0), mockNote(L * .5, L * .5, 1500, SINE, 1, 0)};
            case 17:
                return new double[][] {mockNote(0, L * .2, 1800, SQUARE, 1, 0), mockNote(L * .3, L * .2, 1800, SQUARE, 1, 0),
                    mockNote(L * .6, L * .2, 1800, SQUARE, 1, 0)};
            case 18:
                return new double[][] {mockNote(0, L * .3, 880, SQUARE, 1, 0), mockNote(L * .3, L * .3, 1108, SQUARE, 1, 0),
                    mockNote(L * .6, L * .3, 1318, SQUARE, 1, 0)};
            case 19: {
                double[][] out = new double[6][];
                for (int k = 0; k < 6; k++) {
                    out[k] = mockNote(k * L / 6, L / 6 * .9, k % 2 == 1 ? 1800 : 1400, SQUARE, 1, 0);
                }
                return out;
            }
            case 20:
                return new double[][] {mockNote(0, L, 3000, SQUARE, 1, 1000)};
            default:
                return new double[][] {mockNote(0, L * .3, 1000, SQUARE, 1, 0), mockNote(L * .35, L * .3, 1000, SQUARE, 1, 0),
                    mockNote(L * .7, L * .3, 1500, SQUARE, 1, 0)};
        }
    }

    private static boolean jumpsByDesign(int sound) {
        for (double[] n : mockNotes(sound, 1)) {
            if (n[4] == SQUARE || n[4] == SAWTOOTH) {
                return true;
            }
        }
        return false;
    }

    /** True when no note other than {@code self} is sounding at time t. */
    private static boolean alone(double[][] notes, double[] self, double t) {
        for (double[] n : notes) {
            if (n != self && t > n[0] - 0.001 && t < n[0] + n[1] + 0.001) {
                return false;
            }
        }
        return true;
    }

    /** The old chimes a new one is held to (S160): the survivors, by their ids. */
    private static final int[] OLD_IDS = {0, 1, 2, 3, 4, 5, 6, 8, 9, 10};

    static double rms(short[] w) {
        double sum = 0;
        for (short v : w) {
            sum += (double) v * v;
        }
        return Math.sqrt(sum / w.length);
    }

    /** The frequency of most power over the whole chime (a Hann-windowed DFT in 25 Hz steps, 100 to 8000 Hz), and the share of the power in 800 to 3000 Hz. */
    static double[] spectrum(short[] w) {
        double best = 0;
        double bestHz = 0;
        double band = 0;
        double all = 0;
        for (double hz = 100; hz <= 8000; hz += 25) {
            double p = power(w, 0, w.length, hz);
            all += p;
            if (hz >= 800 && hz <= 3000) {
                band += p;
            }
            if (p > best) {
                best = p;
                bestHz = hz;
            }
        }
        return new double[] {bestHz, band / all};
    }

    static void newChimes() {
        eq(20, ChimeCatalogue.COUNT);
        Set<String> names = new HashSet<>();
        for (int place = 0; place < ChimeCatalogue.COUNT; place++) {
            check(names.add(ChimeCatalogue.name(ChimeCatalogue.id(place))), "20 distinct names");
        }
        eq(20, names.size());
        check(!names.contains("Marimba") && !names.contains("Low hum"), "Marimba and Low hum are gone");
        // The ten old ones keep their ids
        String[] old = {"Ding", "Ding-dong", "Triple beep", "Rising", "Falling", "Soft bell", "Double pip", "Alert", "Chord", "Tick-tock"};
        for (int i = 0; i < OLD_IDS.length; i++) {
            eq(old[i], ChimeCatalogue.name(OLD_IDS[i]));
        }
        for (long length : new long[] {500, 1000, 2000}) {
            double ding = rms(ChimeWave.render(Theme.CHIME_RATE_HZ, length, Theme.CHIME_FADE_MS, 100, 0));
            double longest = 0;
            for (int id : OLD_IDS) {
                for (ChimeCatalogue.Note n : ChimeCatalogue.notes(id, length / 1000.0)) {
                    longest = Math.max(longest, (n.start + n.dur) / (length / 1000.0));
                }
            }
            for (int place = 0; place < ChimeCatalogue.COUNT; place++) {
                int id = ChimeCatalogue.id(place);
                String at = " (" + ChimeCatalogue.name(id) + ", " + length + " ms)";
                short[] w = ChimeWave.render(Theme.CHIME_RATE_HZ, length, Theme.CHIME_FADE_MS, 100, id);
                check(rms(w) >= 0.98 * ding, "within 2 % of Ding or louder" + at + ": " + rms(w) + " vs " + ding);
                int peak = 0;
                for (short v : w) {
                    peak = Math.max(peak, Math.abs((int) v));
                }
                check(peak < 32767, "no sample clipped" + at + ": " + peak);
                double end = 0;
                for (ChimeCatalogue.Note n : ChimeCatalogue.notes(id, length / 1000.0)) {
                    end = Math.max(end, (n.start + n.dur) / (length / 1000.0));
                }
                check(end <= longest + 1e-9, "no longer than the longest old chime" + at + ": " + end + " vs " + longest);
                if (length == 500 && id >= 12) {
                    double[] sp = spectrum(w);
                    check(sp[0] >= 800 && sp[0] <= 3000, "main frequency in 800 to 3000 Hz" + at + ": " + sp[0]);
                    check(sp[1] >= 0.5, "most of the energy in 800 to 3000 Hz" + at + ": " + sp[1]);
                }
            }
        }
    }

    /** The Settings sound grid (S160a): each button's value is the chime's id, one button per place, no name or id twice. */
    static void soundGrid() throws Exception {
        String page = source("SettingsActivity");
        check(page.contains("ChimeCatalogue.chipIds()"), "the Settings buttons come from the shared list");
        check(page.contains("ChimeCatalogue.chipNames()"), "the Settings button names come from the shared list");
        check(!page.contains("indexes[i] ="), "no second copy of the list in the page");
        Set<Integer> ids = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (int place = 0; place < ChimeCatalogue.COUNT; place++) {
            int id = ChimeCatalogue.id(place);
            check(ids.add(id), "id twice: " + id);
            check(names.add(ChimeCatalogue.name(id)), "name twice: " + ChimeCatalogue.name(id));
            eq(id, ChimeCatalogue.clamp(id));
        }
        eq(ChimeCatalogue.COUNT, ChimeCatalogue.last() + 1);
    }

    static void sharedList() throws Exception {
        long[] ids = ChimeCatalogue.chipIds();
        String[] names = ChimeCatalogue.chipNames();
        eq(ChimeCatalogue.COUNT, ids.length);
        eq(ChimeCatalogue.COUNT, names.length);
        for (int place = 0; place < ChimeCatalogue.COUNT; place++) {
            eq((long) ChimeCatalogue.id(place), ids[place]);
            String want = new String(Character.toChars(0x266A)) + " " + (place + 1) + " " + ChimeCatalogue.name(ChimeCatalogue.id(place));
            eq(want, names[place]);
        }
        // Every catalogue id is reachable, and a stored id lights the chip of that chime on both screens
        Set<Long> reachable = new HashSet<>();
        for (long id : ids) {
            reachable.add(id);
        }
        for (int id = 0; id <= 21; id++) {
            boolean exists = reachable.contains((long) id);
            eq(exists, ChimeCatalogue.clamp(id) == id);
        }
        check(reachable.contains(7L) == false && reachable.contains(11L) == false, "the removed ids have no chip");
        check(reachable.contains(20L) && reachable.contains(21L), "the newest chimes have chips");
        for (String file : new String[] {"SettingsActivity", "WizardPage"}) {
            String page = source(file);
            check(page.contains("ChimeCatalogue.chipIds()") && page.contains("ChimeCatalogue.chipNames()"), file + " uses the shared list");
            check(!page.contains("indexes[i] ="), file + " has no list of its own");
            check(!page.contains("ChimeCatalogue.name(i)"), file + " names no chime by its place");
        }
        // An old wizard value was a place in the list. 7 and 11 are no id: S160 reads them as Ding, which stays. Every other value
        // is an id Settings may have stored, so it stays that id (a place would be a guess); out of range reads as clamp.
        eq(0, ChimeCatalogue.clamp(7));
        eq(0, ChimeCatalogue.clamp(11));
        for (int id : new int[] {0, 6, 8, 10, 12, 19, 21}) {
            eq(id, ChimeCatalogue.clamp(id));
        }
        eq(0, ChimeCatalogue.clamp(-4));
        eq(21, ChimeCatalogue.clamp(500));
    }

    static void mockupNames() {
        eq(20, ChimeCatalogue.COUNT);
        eq(20, MOCK_NAMES.length);
        for (int i = 0; i < MOCK_NAMES.length; i++) {
            eq(MOCK_NAMES[i], ChimeCatalogue.name(ChimeCatalogue.id(i)));
        }
    }

    /** Power of the Hann-windowed samples at one frequency. */
    private static double power(short[] w, int from, int len, double hz) {
        double re = 0;
        double im = 0;
        for (int k = 0; k < len; k++) {
            double hann = 0.5 - 0.5 * Math.cos(Theme.TAU * (k + 0.5) / len);
            double ph = Theme.TAU * hz * (from + k) / Theme.CHIME_RATE_HZ;
            re += w[from + k] * hann * Math.cos(ph);
            im += w[from + k] * hann * Math.sin(ph);
        }
        return re * re + im * im;
    }

    /** The strongest frequency within 10 % of {@code around}, scanned in 0.1 % steps. */
    private static double dominant(short[] w, double fromS, double lenS, double around) {
        int from = (int) Math.round(fromS * Theme.CHIME_RATE_HZ);
        int len = (int) Math.round(lenS * Theme.CHIME_RATE_HZ);
        double best = 0;
        double bestHz = 0;
        for (double hz = around * 0.9; hz <= around * 1.1; hz *= 1.001) {
            double p = power(w, from, len, hz);
            if (p > best) {
                best = p;
                bestHz = hz;
            }
        }
        return bestHz;
    }

    static void mockupFrequencies() {
        double L = 1.0;
        for (int place = 0; place < ChimeCatalogue.COUNT; place++) {
            int sound = ChimeCatalogue.id(place);
            short[] w = ChimeWave.render(Theme.CHIME_RATE_HZ, 1000, Theme.CHIME_FADE_MS, 100, sound);
            for (double[] n : mockNotes(sound, L)) {
                boolean sweep = n[3] != 0;
                // The start window opens after the 12 ms rise; a sweep is also read late in the note (the level has fallen by then)
                double[][] windows = sweep ? new double[][] {{0.012, 0.06}, {0.82 * n[1], 0.06}} : new double[][] {{0.012, Math.min(0.06, n[1] - 0.012)}};
                for (double[] win : windows) {
                    double centre = win[0] + win[1] / 2;
                    double expect = sweep ? n[2] + (n[3] - n[2]) * centre / n[1] : n[2];
                    double got = dominant(w, n[0] + win[0], win[1], expect);
                    check(Math.abs(got - expect) <= 0.02 * expect, ChimeCatalogue.name(sound) + " note at " + n[0] + " s, window " + win[0]
                            + ": expected " + expect + " Hz, heard " + got + " Hz");
                }
            }
        }
    }

    static void mockupOnsets() {
        for (long length : new long[] {500, 1000, 2000}) {
            double L = length / 1000.0;
            for (int place = 0; place < ChimeCatalogue.COUNT; place++) {
                int sound = ChimeCatalogue.id(place);
                short[] w = ChimeWave.render(Theme.CHIME_RATE_HZ, length, Theme.CHIME_FADE_MS, 100, sound);
                double[][] notes = mockNotes(sound, L);
                for (double[] n : notes) {
                    // The notes starting together add; the crossing is where their summed envelope reaches 1 % of their summed peak
                    double peak = 0;
                    for (double[] m : notes) {
                        if (m[0] == n[0]) {
                            peak += 32767 * 0.6 * m[5];
                        }
                    }
                    double threshold = 0.01 * peak;
                    double expect = -1;
                    for (double t = 0; t < 0.012 && expect < 0; t += 0.00005) {
                        double sum = 0;
                        for (double[] m : notes) {
                            if (m[0] == n[0]) {
                                double top = Math.max(0.6 * m[5], 0.0002);
                                sum += 32767 * 0.0001 * Math.pow(top / 0.0001, t / 0.012);
                            }
                        }
                        if (sum >= threshold) {
                            expect = n[0] + t;
                        }
                    }
                    int from = Math.max(0, (int) Math.round((n[0] - 0.015) * Theme.CHIME_RATE_HZ));
                    int at = -1;
                    for (int i = from; i < w.length && at < 0; i++) {
                        if (Math.abs(w[i]) >= threshold) {
                            at = i;
                        }
                    }
                    check(at >= 0, ChimeCatalogue.name(sound) + " has a note at " + n[0] + " s (" + length + " ms)");
                    double heard = at / (double) Theme.CHIME_RATE_HZ;
                    check(Math.abs(heard - expect) <= 0.002, ChimeCatalogue.name(sound) + " (" + length + " ms): note due at " + expect
                            + " s, heard at " + heard + " s");
                }
            }
        }
    }

    /* ------------------------------------------------------------------ K35 */

    static void listPlacement() throws Exception {
        // The list is in ChimeCatalogue, which ProbeTests lists as a non-UI class (its test checks that the file exists)
        check(source("ChimeCatalogue").contains("COUNT"), "the catalogue holds the list");
        for (String ui : new String[] {"ChimePlayer", "ChimeSequencer", "ChimeWave", "SettingsActivity", "Widgets", "SpeedLimitActivity"}) {
            String src = source(ui);
            check(!src.contains("switch ("), ui + " has no switch");
            int at = src.indexOf("enum ");
            while (at >= 0) {
                int open = src.indexOf('{', at);
                int semi = src.indexOf(';', open);
                int close = src.indexOf('}', open);
                String body = src.substring(open + 1, semi >= 0 && semi < close ? semi : close);
                check(body.split(",").length <= 9, ui + " has a UI enum over nine values");
                at = src.indexOf("enum ", close);
            }
        }
        check(!source("SettingsActivity").contains("ChimeCatalogue.COUNT"), "the page does not spell out the count");
    }

    /* ------------------------------------------------------------------ K36 */

    static void previewAgain() {
        Rig r = new Rig();
        r.sound = 2;
        check(r.seq.previewAgain(60, 500), "a preview starts when none plays");
        eq(2, r.started.get(0).sound);
        // The owner taps another sound while it plays: the old one is stopped and the new one starts at once
        r.advance(100);
        r.sound = 5;
        check(r.seq.previewAgain(60, 500), "a tap during a preview starts the new chime");
        eq(2, r.started.size());
        check(r.started.get(0).faded && !r.started.get(0).live(), "the old preview was stopped");
        eq(5, r.started.get(1).sound);
        check(r.started.get(1).live() && r.seq.previewing() && r.live() == 1, "the new preview plays alone");
        // A warning chime still wins: no preview starts over it
        r.seq.cancel();
        r.seq.play(60, 500);
        check(!r.seq.previewAgain(60, 500), "no preview over a warning chime");
        eq(3, r.started.size());
        eq(1, r.live());
    }

    static void previewRules() {
        check(Theme.CHIME_FADE_STEPS * Theme.CHIME_STEP_MS <= 50, "a cancel fades out in 50 ms or less");
        Rig r = new Rig();
        check(r.seq.preview(60, 500), "a preview starts");
        eq(1, r.started.size());
        check(r.seq.previewing() && r.seq.active(), "previewing");
        // The second tap stops it: a fade-out and a release, at once by the clock
        long before = r.clock.t;
        check(!r.seq.preview(60, 500), "the second tap does not start another");
        check(r.started.get(0).faded && r.started.get(0).releasedAt == before, "stopped at once, with a fade");
        check(!r.seq.previewing() && !r.seq.active() && r.live() == 0, "nothing left");

        // A warning chime arrives during a preview: it wins, and there is one track
        r.seq.preview(60, 500);
        r.advance(100);
        r.seq.play(60, 500);
        eq(1, r.live());
        eq(3, r.started.size());
        check(r.started.get(2).live() && !r.seq.previewing(), "the warning plays, the preview is gone");
        check(r.started.get(1).releases == 1 && !r.started.get(1).faded, "the preview was released at once");

        // A preview during a warning chime does not start
        check(!r.seq.preview(60, 500), "no preview over a warning chime");
        eq(3, r.started.size());
        eq(1, r.live());
        r.seq.stopPreview();
        eq(1, r.live());

        // The preview ends by the clock, and the next one starts
        r.advance(500 + Theme.CHIME_END_MARGIN_MS);
        eq(0, r.live());
        check(r.seq.preview(60, 500), "a preview after the end");
        r.advance(500 + Theme.CHIME_END_MARGIN_MS);
        check(!r.seq.previewing() && r.live() == 0, "the preview ended on the clock");
        // stopPreview and cancel
        r.seq.preview(60, 500);
        r.seq.stopPreview();
        check(r.live() == 0 && !r.seq.previewing(), "stopPreview stops a preview");
        r.seq.preview(60, 500);
        r.seq.cancel();
        check(r.live() == 0 && !r.seq.previewing(), "cancel clears the preview");
        for (Track t : r.started) {
            eq(1, t.releases);
        }
    }

    static void focusPairs() throws Exception {
        String src = source("ChimePlayer");
        eq(1, count(src, "requestAudioFocus("));  // one place for every start (gear-tones G11a): each start holds its own ChimeFocus
        eq(1, count(src, "abandonAudioFocusRequest("));
        // The one release is guarded, so a marker, a clock end and a cancel together give back once
        int release = src.indexOf("public void release()");
        check(release > 0 && src.indexOf("if (done)", release) > release && src.indexOf("focus.abandon(", release) > release,
                "the release is guarded by done");
        // Every start the sequencer makes is released exactly once, on every path
        Rig r = new Rig();
        r.seq.play(60, 500);
        r.advance(500 + Theme.CHIME_END_MARGIN_MS);
        r.seq.play(60, 500);
        r.seq.cancel();
        r.seq.play(60, 500);
        r.seq.preview(60, 500);
        r.seq.preview(60, 500);
        r.advance(500 + Theme.CHIME_END_MARGIN_MS);
        r.seq.preview(60, 500);
        r.seq.play(60, 500);
        r.advance(500 + Theme.CHIME_END_MARGIN_MS);
        eq(0, r.live());
        for (Track t : r.started) {
            eq(1, t.releases);
        }
    }

    /* ------------------------------------------------------------------ K37, K38 */

    /** Feeds the engine the way DriveController does and plays through a sequencer on a fake clock. */
    private static final class Run {
        final Rig rig = new Rig();
        final WarningEngine engine;
        final Settings settings;
        final List<Long> chimeAt = new ArrayList<>();
        final List<Integer> volumes = new ArrayList<>();
        int maxLive;

        Run(Settings s) {
            settings = s;
            engine = new WarningEngine(s);
        }

        void feed(Output o) {
            if (o.cancel) {
                rig.seq.cancel();
            }
            for (Output.Chime c : o.chimes) {
                chimeAt.add(o.time);
                volumes.add(c.volume);
                rig.seq.play(c.volume, settings.chimeLengthMs);
            }
            maxLive = Math.max(maxLive, rig.live());
        }

        /** One step: the engine hears the speed, then the poll runs, as the real poll does every CHIME_POLL. */
        void step(long t, double kmh) {
            rig.clock.t = t;
            // The limit and the speed are fresh at every step, so neither goes stale (10 s and 2 s)
            feed(engine.onEvent(Event.limit(t, 50, false)));
            feed(engine.onEvent(Event.carSpeed(t, kmh)));
            rig.seq.poll();
            maxLive = Math.max(maxLive, rig.live());
        }

        void drive() {
            feed(engine.onEvent(Event.gear(rig.clock.t, Event.Gear.D)));
            feed(engine.onEvent(Event.limit(rig.clock.t, 50, false)));
        }
    }

    static void gapsByClock() throws Exception {
        for (long length : new long[] {200, 500, 2000}) {
            for (long gap : new long[] {0, 200, 5000, 10000}) {
                Settings s = Settings.defaults().toBuilder().chimeOn(true).minTimeMs(0).chimeLengthMs(length).chimeGapMs(gap).build();
                // A gap of 0 is the smallest the settings allow, and that is longer than the clock margin of the sequencer
                check(s.chimeGapMs > Theme.CHIME_END_MARGIN_MS, "the smallest gap is over the end margin: " + s.chimeGapMs);
                Run run = new Run(s);
                run.rig.clock.t = 0;
                run.drive();
                for (long t = 0; t <= 60_000; t += Theme.CHIME_POLL_MS) {
                    run.step(t, 80);
                }
                String at = " (length " + length + ", gap " + gap + ")";
                check(run.chimeAt.size() >= 3, "chimes were asked for" + at + ": " + run.chimeAt.size());
                eq(run.chimeAt.size(), run.rig.started.size());
                check(run.maxLive <= 1, "never two tracks" + at + ": " + run.maxLive);
                for (int i = 1; i < run.chimeAt.size(); i++) {
                    long period = run.chimeAt.get(i) - run.chimeAt.get(i - 1);
                    check(period >= length + s.chimeGapMs, "gap kept" + at + ": " + period);
                }
                for (int i = 0; i < run.rig.started.size() - 1; i++) {
                    Track t = run.rig.started.get(i);
                    check(t.releasedAt >= 0 && t.releasedAt - t.startedAt <= length + Theme.CHIME_END_MARGIN_MS + Theme.CHIME_POLL_MS,
                            "a track ends on the clock" + at + ": " + (t.releasedAt - t.startedAt));
                }
            }
        }
        for (String name : new String[] {"ChimeSequencer", "ChimePlayer"}) {
            check(!source(name).contains("postDelayed"), name + " has no postDelayed");
        }
        check(source("ChimeSequencer").contains("Anim.Clock"), "the sequencer reads an Anim.Clock");
    }

    /* ------------------------------------------------------------------ K39 */

    static void risingVolume() throws Exception {
        // Start above the maximum: the volume never goes over the maximum, or outside 10 to 100
        Settings odd = Settings.defaults().toBuilder().chimeOn(true).minTimeMs(0).rising(true, 100, 30, 10).build();
        Run run = new Run(odd);
        run.rig.clock.t = 0;
        run.drive();
        for (long t = 0; t < 30_000; t += Theme.CHIME_POLL_MS) {
            run.step(t, 70);
        }
        check(!run.volumes.isEmpty(), "chimes");
        for (int v : run.volumes) {
            check(v >= 10 && v <= 30, "clamped to the maximum: " + v);
        }
        // Out-of-range values are clamped by Settings
        Settings wild = Settings.defaults().toBuilder().rising(true, -50, 500, 0).build();
        check(wild.risingStart == 10 && wild.risingMax == 100 && wild.risingAt == 1, "rising values clamped");

        // The volume follows how far over the limit; a new warning starts again from the start volume
        Settings s = Settings.defaults().toBuilder().chimeOn(true).minTimeMs(0).rising(true, 30, 100, 10).build();
        Run two = new Run(s);
        two.rig.clock.t = 0;
        two.drive();
        for (long t = 0; t <= 20_000; t += Theme.CHIME_POLL_MS) {
            two.step(t, 51);
        }
        for (long t = 20_050; t <= 40_000; t += Theme.CHIME_POLL_MS) {
            two.step(t, 90);
        }
        int loudest = 0;
        for (int v : two.volumes) {
            loudest = Math.max(loudest, v);
        }
        eq(100, loudest);
        int first = two.volumes.get(0);
        check(first < 50, "a slight excess starts quiet: " + first);
        // Gear P ends the warning and clears it; the next warning's first chime is quiet again
        long t = 40_050;
        two.rig.clock.t = t;
        two.feed(two.engine.onEvent(Event.gear(t, Event.Gear.P)));
        check(two.rig.live() == 0, "park cancels the chime");
        // Slowed to just over the limit while parked, then into drive: the first chime of the new warning is quiet
        for (t += Theme.CHIME_POLL_MS; t <= 40_500; t += Theme.CHIME_POLL_MS) {
            two.step(t, 51);
        }
        int before = two.volumes.size();
        two.rig.clock.t = t;
        two.feed(two.engine.onEvent(Event.gear(t, Event.Gear.D)));
        for (; t <= 45_000; t += Theme.CHIME_POLL_MS) {
            two.step(t, 51);
        }
        check(two.volumes.size() > before, "a chime in the new warning");
        check(two.volumes.get(before) < 50, "the new warning starts quiet: " + two.volumes.get(before));

        // Volume goes through the track, and the system volume is never touched
        String player = source("ChimePlayer");
        check(player.contains("track.setVolume("), "the track volume is set on the track");
        for (String name : new String[] {"ChimePlayer", "ChimeSequencer", "ChimeWave", "SettingsActivity", "SpeedLimitActivity", "AppPrefs"}) {
            String src = source(name);
            check(!src.contains("setStreamVolume") && !src.contains("adjustStreamVolume"), name + " leaves the stream volume alone");
        }
    }

    /* ------------------------------------------------------------------ K40 */

    static void soundChange() {
        Rig r = new Rig();
        r.sound = 3;
        r.channel = 0;
        r.seq.play(60, 1000);
        eq(3, r.started.get(0).sound);
        // The owner picks another sound while it plays: the playing chime finishes, and nothing else starts
        r.sound = 8;
        r.advance(300);
        r.seq.play(60, 1000);
        r.seq.play(60, 1000);
        eq(1, r.started.size());
        eq(1, r.live());
        eq(3, r.started.get(0).sound);
        r.advance(700 + Theme.CHIME_END_MARGIN_MS);
        eq(0, r.live());
        r.seq.play(60, 1000);
        eq(8, r.started.get(1).sound);
        eq(1, r.live());

        // Chime off: the engine's cancel reaches the sequencer, which fades out and releases at once
        Settings on = Settings.defaults().toBuilder().chimeOn(true).minTimeMs(0).build();
        Run run = new Run(on);
        run.rig.clock.t = 0;
        run.drive();
        run.step(0, 80);
        run.step(Theme.CHIME_POLL_MS, 80);
        eq(1, run.rig.live());
        long t = Theme.CHIME_POLL_MS * 2;
        run.rig.clock.t = t;
        run.feed(run.engine.onEvent(Event.settings(t, on.toBuilder().chimeOn(false).build())));
        Track playing = run.rig.started.get(0);
        check(playing.faded && playing.releasedAt - t <= 50, "chime off cancels within 50 ms");
        eq(0, run.rig.live());
        check(Theme.CHIME_FADE_STEPS * Theme.CHIME_STEP_MS <= 50, "the fade is 50 ms or less");
    }

    /* ------------------------------------------------------------------ K41 */

    static void channelChange() {
        Rig r = new Rig();
        r.channel = Settings.CHANNEL_NAVIGATION;
        r.seq.play(60, 500);
        r.channel = Settings.CHANNEL_WARNING;
        r.advance(100);
        r.seq.play(60, 500);
        eq(1, r.started.size());
        eq(Settings.CHANNEL_NAVIGATION, r.started.get(0).channel);
        r.advance(400 + Theme.CHIME_END_MARGIN_MS);
        r.seq.play(60, 500);
        eq(Settings.CHANNEL_WARNING, r.started.get(1).channel);

        eq(12, Theme.audioUsage(Settings.CHANNEL_NAVIGATION));
        eq(4, Theme.audioUsage(Settings.CHANNEL_WARNING));
        eq(4, Theme.audioUsage(-1));
        eq(4, Theme.audioUsage(77));
        check(Theme.AUDIO_USAGE_NAVIGATION != Theme.AUDIO_USAGE_WARNING, "two different channels");
    }

    /* ------------------------------------------------------------------ store and hook */

    static void storage() {
        Settings d = Settings.defaults();
        eq(0, d.chimeSound);
        eq(Settings.CHANNEL_WARNING, d.chimeChannel);
        Settings big = d.toBuilder().chimeSound(99).chimeChannel(9).build();
        eq(ChimeCatalogue.id(ChimeCatalogue.COUNT - 1), big.chimeSound);
        eq(Settings.CHANNEL_WARNING, big.chimeChannel);
        Settings low = d.toBuilder().chimeSound(-4).chimeChannel(-1).build();
        eq(0, low.chimeSound);
        eq(0, low.chimeChannel);
        Map<String, Object> m = new HashMap<>();
        m.put(SettingsCodec.CHIME_SOUND, "loud");
        m.put(SettingsCodec.CHIME_CHANNEL, true);
        Settings wrong = SettingsCodec.settings(m);
        eq(0, wrong.chimeSound);
        eq(Settings.CHANNEL_WARNING, wrong.chimeChannel);
        m.put(SettingsCodec.CHIME_SOUND, 8);
        m.put(SettingsCodec.CHIME_CHANNEL, 1L);
        Settings ok = SettingsCodec.settings(m);
        eq(8, ok.chimeSound);
        // S160: the ids of the removed Marimba (7) and Low hum (11) read as Ding, however they come in
        for (int removed : new int[] {7, 11}) {
            m.put(SettingsCodec.CHIME_SOUND, removed);
            eq(0, SettingsCodec.settings(m).chimeSound);
            eq(0, d.toBuilder().chimeSound(removed).build().chimeSound);
            eq("Ding", ChimeCatalogue.name(removed));
        }
        m.put(SettingsCodec.CHIME_SOUND, 8);
        eq(1, ok.chimeChannel);
        Settings back = SettingsCodec.settings(SettingsCodec.encode(d.toBuilder().chimeSound(21).chimeChannel(1).build()));
        eq(21, back.chimeSound);
        eq(1, back.chimeChannel);
        check(Arrays.asList(SettingsCodec.RESET_KEYS).contains(SettingsCodec.CHIME_SOUND), "Reset puts the sound back");
        check(Arrays.asList(SettingsCodec.RESET_KEYS).contains(SettingsCodec.CHIME_CHANNEL), "Reset puts the channel back");
        // G12a: Warning is the default channel; a missing key reads Warning, a stored Navigation stays, and a fresh sequencer plays on Warning
        eq(Settings.CHANNEL_WARNING, SettingsCodec.settings(new HashMap<String, Object>()).chimeChannel);
        Map<String, Object> stored = new HashMap<>();
        stored.put(SettingsCodec.CHIME_CHANNEL, (long) Settings.CHANNEL_NAVIGATION);
        eq(Settings.CHANNEL_NAVIGATION, SettingsCodec.settings(stored).chimeChannel);
        eq(Settings.CHANNEL_NAVIGATION, SettingsCodec.settings(SettingsCodec.encode(d.toBuilder().chimeChannel(Settings.CHANNEL_NAVIGATION).build())).chimeChannel);
        eq(Settings.CHANNEL_WARNING, SettingsCodec.settings(SettingsCodec.encode(Settings.defaults())).chimeChannel);
        final java.util.List<Integer> chans = new java.util.ArrayList<>();
        ChimeSequencer fresh = new ChimeSequencer(new ChimeSequencer.Device() {
            @Override
            public ChimeSequencer.Handle start(int volumePct, long lengthMs, int sound, int channelNow) {
                chans.add(channelNow);
                return null;
            }
        }, () -> 0L);
        fresh.play(60, 500);
        eq(1, chans.size());
        eq(Settings.CHANNEL_WARNING, chans.get(0));
    }

    static void hookAndPage() throws Exception {
        String prefs = source("AppPrefs");
        check(prefs.contains("public int cycleChime()"), "cycleChime");
        check(prefs.contains("public String chimeName()"), "chimeName");
        String page = source("SettingsActivity");
        for (String key : new String[] {"CHIME_ON", "CHIME_SOUND", "CHIME_CHANNEL", "CHIME_REPEAT", "CHIME_LENGTH", "CHIME_GAP", "VOLUME",
            "RISING", "RISING_START", "RISING_MAX", "RISING_AT"}) {
            check(page.contains("SettingsCodec." + key + ","), "the Chime page has a row for " + key);
        }
        check(page.contains("\"Chime\"") || page.contains("|Chime|"), "a Chime page in the nav");
        check(page.contains("player.previewAgain()") && !page.contains("player.preview()"), "the sound grid plays the chosen chime from the start");
        check(!source("SpeedLimitActivity").contains("Test chime"), "Test chime removed from homepage Speed limit card");
    }
}
