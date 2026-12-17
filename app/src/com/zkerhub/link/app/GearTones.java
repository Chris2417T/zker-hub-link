package com.zkerhub.link.app;

import java.util.Map;

/**
 * The stored gear-tone settings as one value (DECISIONS G1 to G7): the master switch (off until the owner turns it on, G5), whether one tone
 * serves every gear or each gear has its own, and for each gear (P, R, N, D) whether it plays, which of the 20 tones, Once or Repeat and the
 * gap between repeats (the chime's range and step, G2). One volume for all. A stored value of the wrong type, or out of range, gives the
 * default or the clamped value for that one key and never an exception. Pure Java.
 */
final class GearTones {
    static final int P = 0;
    static final int R = 1;
    static final int N = 2;
    static final int D = 3;
    static final int GEARS = 4;
    static final String[] LETTERS = {"P", "R", "N", "D"};

    /** The defaults (G3): P Step down, R Beep pair repeating, N off, D Step up, one tone for all gears is Glass tick, 1 s between repeats, 40 %. */
    private static final int[] DEFAULT_TONE = {5, 13, 1, 4};
    private static final boolean[] DEFAULT_PLAY = {true, true, false, true};
    private static final boolean[] DEFAULT_REPEAT = {false, true, false, false};
    static final int DEFAULT_TONE_ALL = 1;
    static final long DEFAULT_GAP_MS = 1000;
    static final int DEFAULT_VOLUME = 40;
    /** The mark after a tone that repeats. */
    static final String REPEAT_MARK = " ↻";

    /** What one settled gear plays. */
    static final class Plan {
        final int tone;
        final boolean repeat;
        final long gapMs;
        final int volume;

        Plan(int tone, boolean repeat, long gapMs, int volume) {
            this.tone = tone;
            this.repeat = repeat;
            this.gapMs = gapMs;
            this.volume = volume;
        }
    }

    final boolean on;
    /** True when each gear has its own tone; false when one tone serves every gear that is on. */
    final boolean each;
    final int toneAll;
    final boolean repeatAll;
    final long gapAllMs;
    final boolean[] play = new boolean[GEARS];
    final int[] tone = new int[GEARS];
    final boolean[] repeat = new boolean[GEARS];
    final long[] gapMs = new long[GEARS];
    final int volume;
    /** How long a new gear must read the same before its tone plays, in ms (G13b). */
    final long settleMs;

    private GearTones(Map<String, ?> m) {
        on = SettingsCodec.bool(m, SettingsCodec.GEAR_ON, false);
        each = SettingsCodec.bool(m, SettingsCodec.GEAR_EACH, true);
        toneAll = tone(m, SettingsCodec.GEAR_TONE_ALL, DEFAULT_TONE_ALL);
        repeatAll = SettingsCodec.bool(m, SettingsCodec.GEAR_REPEAT_ALL, false);
        gapAllMs = gap(m, SettingsCodec.GEAR_GAP_ALL);
        for (int g = 0; g < GEARS; g++) {
            play[g] = SettingsCodec.bool(m, SettingsCodec.GEAR_PLAY[g], DEFAULT_PLAY[g]);
            tone[g] = tone(m, SettingsCodec.GEAR_TONE[g], DEFAULT_TONE[g]);
            repeat[g] = SettingsCodec.bool(m, SettingsCodec.GEAR_REPEAT[g], DEFAULT_REPEAT[g]);
            gapMs[g] = gap(m, SettingsCodec.GEAR_GAP[g]);
        }
        volume = Math.max(Theme.VOLUME_MIN, Math.min(Theme.VOLUME_MAX, SettingsCodec.integer(m, SettingsCodec.GEAR_VOLUME, DEFAULT_VOLUME)));
        settleMs = Math.max(0, Math.min(Theme.GEAR_SETTLE_MAX_MS, SettingsCodec.longValue(m, SettingsCodec.GEAR_SETTLE, Theme.GEAR_SETTLE_MS)));
    }

    /** The settings from stored values. */
    static GearTones from(Map<String, ?> stored) {
        return new GearTones(stored);
    }

    static GearTones defaults() {
        return new GearTones(new java.util.HashMap<String, Object>());
    }

    /** A stored tone id: one of the twenty, else this key's default. */
    private static int tone(Map<String, ?> m, String key, int fallback) {
        int v = SettingsCodec.integer(m, key, fallback);
        return v < GearToneCatalogue.FIRST_ID || v >= GearToneCatalogue.FIRST_ID + GearToneCatalogue.COUNT ? fallback : v;
    }

    /** A stored gap, held to the chime's range (G2). */
    private static long gap(Map<String, ?> m, String key) {
        return Math.max(Theme.CHIME_GAP_MIN, Math.min(Theme.CHIME_GAP_MAX, SettingsCodec.longValue(m, key, DEFAULT_GAP_MS)));
    }

    /** What a gear does, for the page's Play chips: 0 Off, 1 Once, 2 Repeat. */
    int playMode(int g) {
        return !play[g] ? 0 : repeat[g] ? 2 : 1;
    }

    /** The place of a gear in the arrays: P, R, N or D; -1 for an unknown one. */
    static int indexOf(Event.Gear gear) {
        // Event.Gear is P, R, N, D, then UNKNOWN: the same order as the arrays here
        return gear.ordinal() < GEARS ? gear.ordinal() : -1;
    }

    /** What a settled gear plays, or null when it plays nothing (that gear is off, or the gear is not one of P, R, N, D). The master switch is the caller's to ask. */
    Plan plan(Event.Gear gear) {
        int g = indexOf(gear);
        if (g < 0 || !play[g]) {
            return null;
        }
        return each ? new Plan(tone[g], repeat[g], gapMs[g], volume) : new Plan(toneAll, repeatAll, gapAllMs, volume);
    }

    /** The tone the test button plays: the gear's own, or the one for all; D's when no good gear is known (G7 N5). It plays even if that gear is off. */
    int testTone(Event.Gear gear) {
        int g = indexOf(gear);
        return !each ? toneAll : tone[g < 0 ? D : g];
    }

    /** The home row's second line (G3): "Off", "All: Glass tick", "D: Step up", with the repeat mark when it repeats, and "R: off" for a gear that plays nothing. */
    String summary(Event.Gear gear) {
        if (!on) {
            return "Off";
        }
        if (!each) {
            return "All: " + GearToneCatalogue.name(toneAll) + (repeatAll ? REPEAT_MARK : "");
        }
        int g = indexOf(gear) < 0 ? D : indexOf(gear);
        if (!play[g]) {
            return LETTERS[g] + ": off";
        }
        return LETTERS[g] + ": " + GearToneCatalogue.name(tone[g]) + (repeat[g] ? REPEAT_MARK : "");
    }

    /** The Now line of the Gear tones page. */
    String nowLine() {
        if (!on) {
            return "Now: off";
        }
        StringBuilder b = new StringBuilder("Now: on");
        if (!each) {
            b.append(" · all gears · ");
            for (int g = 0; g < GEARS; g++) {
                if (play[g]) {
                    b.append(LETTERS[g]);
                }
            }
            b.append(" · ").append(GearToneCatalogue.name(toneAll)).append(repeatAll ? ", repeats every " + Widgets.secondsText(gapAllMs) : "");
        } else {
            b.append(" · each gear");
            for (int g = 0; g < GEARS; g++) {
                b.append(" · ").append(LETTERS[g]).append(' ');
                b.append(play[g] ? GearToneCatalogue.name(tone[g]) + (repeat[g] ? ", repeats every " + Widgets.secondsText(gapMs[g]) : "") : "off");
            }
        }
        return b.append(" · ").append(volume).append(" %").toString();
    }
}
