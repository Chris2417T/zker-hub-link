package com.zkerhub.link.app;

/** One finished measure: the time, its accuracy E and how both are shown (designer-01 T7-T9). Times are in ms. */
final class SprintResult {
    static final int NEW_BEST = 1;
    static final int SAME_AS_BEST = 0;
    static final int NOT_BETTER = -1;

    final SprintMeasure measure;
    final double timeMs;
    final double accuracyMs;
    final boolean jumpStart;

    SprintResult(SprintMeasure measure, double timeMs, double accuracyMs, boolean jumpStart) {
        this.measure = measure;
        this.timeMs = timeMs;
        this.accuracyMs = accuracyMs;
        this.jumpStart = jumpStart;
    }

    /** Two decimals up to Theme.SPRINT_TWO_DEC_MAX_MS, one up to SPRINT_ONE_DEC_MAX_MS, else none; never three (T8). */
    int digits() {
        if (accuracyMs <= Theme.SPRINT_TWO_DEC_MAX_MS) {
            return 2;
        }
        return accuracyMs <= Theme.SPRINT_ONE_DEC_MAX_MS ? 1 : 0;
    }

    private long stepMs() {
        long step = Theme.MS_PER_S;
        for (int i = 0; i < digits(); i++) {
            step /= Theme.SPRINT_DECIMAL_BASE;
        }
        return step;
    }

    /** The time rounded to the shown digits. */
    long shownMs() {
        long step = stepMs();
        return Math.round(timeMs / step) * step;
    }

    /** The ±, rounded up, with the rounding of the shown time inside it: shown ± this always holds time ± accuracy. */
    long plusMinusMs() {
        long step = stepMs();
        double need = accuracyMs + Math.abs(timeMs - shownMs());
        long pm = (long) Math.ceil(need / step) * step;
        while (pm < need) {
            pm += step;
        }
        return pm;
    }

    /** A result shorter than its ± cannot be told from zero. */
    boolean under() {
        return timeMs < accuracyMs;
    }

    /** The upper bound of a result under its ±: the time plus E, rounded up. */
    long upperMs() {
        long step = stepMs();
        double bound = timeMs + accuracyMs;
        long up = (long) Math.ceil(bound / step) * step;
        while (up < bound) {
            up += step;
        }
        return up;
    }

    private String fmt(long ms) {
        int d = digits();
        StringBuilder b = new StringBuilder().append(ms / Theme.MS_PER_S);
        if (d > 0) {
            String frac = String.valueOf(Theme.MS_PER_S + ms % Theme.MS_PER_S).substring(1, 1 + d);
            b.append(".").append(frac);
        }
        return b.toString();
    }

    /** "5.4 s", or "under 0.3 s" (time plus ±, rounded up) when the time is under its ±. */
    String text() {
        return under() ? "under " + fmt(upperMs()) + " s" : fmt(shownMs()) + " s";
    }

    String plusMinusText() {
        return "±" + fmt(plusMinusMs()) + " s";
    }

    /** T9: new best only when it beats the best by more than the larger of the two ±; a closer one is the same. */
    static int compare(SprintResult best, SprintResult now) {
        double gap = best.timeMs - now.timeMs;
        double band = Math.max(best.accuracyMs, now.accuracyMs);
        if (gap > band) {
            return NEW_BEST;
        }
        return gap >= -band ? SAME_AS_BEST : NOT_BETTER;
    }
}
