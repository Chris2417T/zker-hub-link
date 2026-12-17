package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/** What a sprint measures: a start and an end speed in km/h or mph, a preset or a custom pair, and the split rows in between (designer-01 section 1). */
final class SprintMeasure {
    static final int KMH = 0;
    static final int MPH = 1;
    static final int SPLIT_AUTO = 0;
    static final int SPLIT_EVERY_A = 1;
    static final int SPLIT_EVERY_B = 2;
    static final int SPLIT_OFF = 3;

    final int start;
    final int end;
    final int unit;

    private SprintMeasure(int start, int end, int unit) {
        this.start = start;
        this.end = end;
        this.unit = unit;
    }

    /** Every preset, in the order of designer-01 section 1: standing km/h, standing mph, rolling km/h, rolling mph. */
    static List<SprintMeasure> presets() {
        List<SprintMeasure> out = new ArrayList<>();
        for (int e : Theme.SPRINT_STANDING_KMH) {
            out.add(new SprintMeasure(0, e, KMH));
        }
        for (int e : Theme.SPRINT_STANDING_MPH) {
            out.add(new SprintMeasure(0, e, MPH));
        }
        for (int[] p : Theme.SPRINT_ROLLING_KMH) {
            out.add(new SprintMeasure(p[0], p[1], KMH));
        }
        for (int[] p : Theme.SPRINT_ROLLING_MPH) {
            out.add(new SprintMeasure(p[0], p[1], MPH));
        }
        return out;
    }

    /** The presets of one unit and one kind (settings-tidy S4, S5): the standing ones (start 0) or the rolling ones, in the order of {@link #presets}. */
    static List<SprintMeasure> kind(int unit, boolean rolling) {
        List<SprintMeasure> out = new ArrayList<>();
        for (SprintMeasure m : presets()) {
            if (m.unit == unit && m.standing() != rolling) {
                out.add(m);
            }
        }
        return out;
    }

    static SprintMeasure defaultMeasure() {
        return new SprintMeasure(0, Theme.SPRINT_DEFAULT_END_KMH, KMH);
    }

    /** The measure stored as a start, an end and a unit: a preset when it is one, else a custom km/h pair, else the default (a stored value never breaks the card). */
    static SprintMeasure of(int start, int end, int unit) {
        for (SprintMeasure m : presets()) {
            if (m.start == start && m.end == end && m.unit == unit) {
                return m;
            }
        }
        return unit == KMH ? custom(start, end) : defaultMeasure();
    }

    /** A custom km/h pair: the start 0 to the start limit, the end 1 to the end limit, the end always above the start (and at least 2 from 0). */
    static SprintMeasure custom(int start, int end) {
        SprintMeasure c = new SprintMeasure(0, Theme.SPRINT_DEFAULT_END_KMH, KMH).withStart(start);
        return c.withEnd(end > c.start ? end : c.end);
    }

    /** The start moved: it is kept in range and pushes the end up when they meet. */
    SprintMeasure withStart(int s) {
        int st = Math.max(0, Math.min(Theme.SPRINT_CUSTOM_START_MAX, s));
        int least = st == 0 ? Theme.SPRINT_END_FROM_ZERO_MIN : st + 1;
        return new SprintMeasure(st, Math.max(end, least), KMH);
    }

    /** The end moved: it is kept in range and pushes the start down when they meet. */
    SprintMeasure withEnd(int e) {
        int en = Math.max(1, Math.min(Theme.SPRINT_CUSTOM_END_MAX, e));
        int st = start;
        if (en <= st) {
            st = en - 1;
        }
        if (st == 0 && en < Theme.SPRINT_END_FROM_ZERO_MIN) {
            en = Theme.SPRINT_END_FROM_ZERO_MIN;
        }
        return new SprintMeasure(st, en, KMH);
    }

    boolean standing() {
        return start == 0;
    }

    double toKmh(double value) {
        return unit == MPH ? value * Theme.KMH_PER_MPH : value;
    }

    double startKmh() {
        return toKmh(start);
    }

    double endKmh() {
        return toKmh(end);
    }

    static boolean isPreset(int start, int end, int unit) {
        for (SprintMeasure m : presets()) {
            if (m.start == start && m.end == end && m.unit == unit) {
                return true;
            }
        }
        return false;
    }

    String label() {
        return start + "-" + end + (unit == MPH ? " mph" : " km/h");
    }

    /** The speed (in this measure's unit) a rolling run is armed below: the start less the arming margin, rounded down. */
    int armBelow() {
        return (int) Math.floor((startKmh() - Theme.SPRINT_ROLL_BELOW_KMH) / (unit == MPH ? Theme.KMH_PER_MPH : 1));
    }

    /** The split speeds in this measure's unit, each above the start and below the end. */
    int[] splits(int mode) {
        int span = end - start;
        int step = 0;
        if (mode == SPLIT_EVERY_A) {
            step = Theme.SPRINT_SPLIT_FIXED_A;
        } else if (mode == SPLIT_EVERY_B) {
            step = Theme.SPRINT_SPLIT_FIXED_B;
        } else if (mode == SPLIT_AUTO) {
            for (int s : Theme.SPRINT_SPLIT_STEPS) {
                if (step == 0 && (span + s - 1) / s <= Theme.SPRINT_SPLIT_ROWS) {
                    step = s;
                }
            }
        }
        if (step == 0) {
            return new int[0];
        }
        List<Integer> rows = new ArrayList<>();
        for (int v = start + step; v < end; v += step) {
            rows.add(v);
        }
        int[] out = new int[rows.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = rows.get(i);
        }
        return out;
    }
}
