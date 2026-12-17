package com.zkerhub.link.app;

/**
 * The HUD sign's double blink (overlimit-blink B1 to B5): while the warning is ON and the switch is on, the sign goes dark, bright, dark and
 * then steady, once per chime interval, on top of the chosen look. Pure Java: the time comes in with each call, and the level is a function of
 * it. It makes nothing at rest, starts no loop and allocates nothing. Not thread-safe: call it from the one thread that runs the drive.
 *
 * <p>A pair starts {@link Theme#DBL_LEAD_MS} after its trigger, so the warning always shows steady first. The triggers are entering ON (or the
 * switch or the visual coming back while ON) and, with the chime repeating, each chime; otherwise the last pair's start plus the chime's own
 * spacing. No pair starts less than {@link Theme#DBL_FLOOR_MS} after the last one. The last pair's start survives every clear (P2).</p>
 */
final class DoubleBlink {
    /** The level of a moment that is not in a pair: the sign is drawn as it would be without one. */
    static final float NO_PAIR = SignState.NO_PAIR;

    private boolean active;
    private boolean started;
    private long lastStart;
    private long lastLength;
    /** The start of the pair that is waiting or running, when there is one. */
    private boolean paired;
    private long pairAt;
    private long length;
    /** The half-length the next pair is given, and the one the pair that is waiting or running was given: a change mid-pair waits for the next (7 Dec list b, W4). */
    private long half = halfMs(Theme.DBL_SPEED_DEFAULT);
    private long pairHalf = half;

    /** The half-length of a pair at a speed step, the step cut into its range. */
    static long halfMs(int speed) {
        return Theme.DBL_HALF_MS[Math.max(Theme.DBL_SPEED_MIN, Math.min(Theme.DBL_SPEED_MAX, speed)) - Theme.DBL_SPEED_MIN];
    }

    /** How long one pair of this half-length lasts: dark, bright, dark. */
    static long pairMs(long half) {
        return half + half + half;
    }

    /** Sets the half-length of the pairs that start from now on. */
    void half(long ms) {
        half = ms;
    }

    private void schedule(long at) {
        paired = true;
        pairAt = at;
        pairHalf = half;
    }

    /**
     * Brings the schedule up to {@code now}. {@code on} is true while the warning shows and the switch is on; {@code locked} is true while the
     * chime repeats and is heard, so its chimes set the pairs; {@code lengthMs} and {@code gapMs} are the chime's own; {@code returning} is true
     * when this ON follows a FADING of the same episode, which brings a pair only after a whole spacing, so a speed hovering at the threshold
     * does not blink at every return (A3).
     */
    void update(long now, boolean on, boolean locked, long lengthMs, long gapMs, boolean returning) {
        length = lengthMs;
        advance(now);
        if (!on) {
            active = false;
            paired = false;
            return;
        }
        if (!active) {
            active = true;
            paired = false;
            long spacing = returning ? Math.max(lastLength + gapMs, Theme.DBL_FLOOR_MS) : Theme.DBL_FLOOR_MS;
            if (!started || now - lastStart >= spacing) {
                schedule(now + Theme.DBL_LEAD_MS);
            }
        }
        if (!locked && !paired && started) {
            // The chime's own spacing: the length it had when the last pair began, plus the gap now (A7); never under the floor (P3)
            long due = lastStart + Math.max(lastLength + gapMs, Theme.DBL_FLOOR_MS);
            if (now >= due) {
                schedule(now - due < half ? due : now);
            }
        }
    }

    /** A warning chime was started now: a pair follows it, unless one began less than the floor ago. */
    void chime(long now) {
        advance(now);
        if (!active) {
            return;
        }
        long start = now + Theme.DBL_LEAD_MS;
        if (started && start - lastStart < Theme.DBL_FLOOR_MS) {
            return;
        }
        schedule(start);
    }

    /** The level of the sign at {@code now}: {@link Theme#DBL_LOW} in a dark half, 1 in the bright half, {@link #NO_PAIR} outside a pair. */
    float level(long now) {
        if (!active || !paired) {
            return NO_PAIR;
        }
        long t = now - pairAt;
        if (t < 0 || t >= pairMs(pairHalf)) {
            return NO_PAIR;
        }
        if (t < pairHalf) {
            return Theme.DBL_LOW;
        }
        return t < pairHalf + pairHalf ? 1 : Theme.DBL_LOW;
    }

    private void advance(long now) {
        if (!paired || now < pairAt) {
            return;
        }
        if (!started || lastStart != pairAt) {
            started = true;
            lastStart = pairAt;
            lastLength = length;
        }
        if (now >= pairAt + pairMs(pairHalf)) {
            paired = false;
        }
    }
}
