package com.zkerhub.link.app;

/**
 * The peak-hold marker of the analog meter (power-meters M8, M8c). Pure Java on one injected clock. It follows the drawn acceleration share
 * (never the regeneration): a higher share is the new peak at once; the peak is then held for {@link Theme#POWER_PEAK_HOLD_MS} by the clock,
 * and after that it falls at {@link Theme#POWER_PEAK_FALL} shares per second down to the drawn share. Nothing here waits or sets a timer: the
 * end of the hold is noticed by the next {@link #update} (the feed's poll), and the fall runs on the frame loop the glide already owns.
 */
final class PowerPeak {
    private final Anim.Clock clock;
    private double peak;
    private long heldAt;
    private long fellAt;

    PowerPeak(Anim.Clock clock) {
        this.clock = clock;
    }

    /** Takes the drawn acceleration share now: a new high is held, a lower one lets the held peak run out and fall. */
    void update(double drawn) {
        long now = clock.now();
        if (drawn >= peak) {
            peak = drawn;
            heldAt = now;
            fellAt = now;
            return;
        }
        long from = Math.max(fellAt, heldAt + Theme.POWER_PEAK_HOLD_MS);
        if (now > from) {
            peak = Math.max(drawn, peak - (now - from) * Theme.POWER_PEAK_FALL / Theme.MS_PER_S);
        }
        fellAt = Math.max(fellAt, now);
    }

    /** The peak share as of the last {@link #update}. */
    double value() {
        return peak;
    }

    /** True while the peak is above the drawn share and its hold has run out: the only time the peak needs display frames. */
    boolean falling(double drawn) {
        return peak > drawn && clock.now() - heldAt >= Theme.POWER_PEAK_HOLD_MS;
    }

    /** Forgets the peak: a stop, a hide, a sleep. */
    void clear() {
        peak = 0;
        heldAt = 0;
        fellAt = 0;
    }
}
