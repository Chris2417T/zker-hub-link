package com.zkerhub.link.app;

/**
 * The strength of the meters' "Glow while rising" (power-meters M3, M9, M9b). Pure Java on one injected clock, in the pattern of {@link PowerPeak}. It follows the drawn
 * acceleration share: when the share has risen by at least {@link Theme#POWER_RISE_MIN} within the last {@link Theme#POWER_RISE_GLOW_MS} (summed over the frames, not a step of one
 * frame) and is rising now, the strength is that rise's rate over {@link Theme#POWER_RISE_FULL} shares per second (never over 1); when the share holds or falls, the strength fades out
 * linearly over the same time from the last rise. Nothing here waits or sets a timer: the fade is read from the clock, and the frame loop the glide already owns runs only while
 * {@link #showing}.
 */
final class PowerRise {
    private final int keep = Theme.POWER_RISE_KEEP;
    private final Anim.Clock clock;
    private final long[] times = new long[keep];
    private final double[] shares = new double[keep];
    private int count;
    private int first;
    private double level;
    private long risenAt;

    PowerRise(Anim.Clock clock) {
        this.clock = clock;
    }

    /** Takes the drawn acceleration share now. */
    void update(double drawn) {
        long now = clock.now();
        double previous = count == 0 ? drawn : shares[(first + count - 1) % keep];
        if (count > 0 && now <= times[(first + count - 1) % keep]) {
            return;
        }
        // forget what is older than the window
        while (count > 0 && now - times[first] > Theme.POWER_RISE_GLOW_MS) {
            first = (first + 1) % keep;
            count--;
        }
        if (count == keep) {
            first = (first + 1) % keep;
            count--;
        }
        int at = (first + count) % keep;
        times[at] = now;
        shares[at] = drawn;
        count++;
        if (drawn <= previous) {
            return;
        }
        int low = first;
        for (int i = 0; i < count; i++) {
            int k = (first + i) % keep;
            if (shares[k] < shares[low]) {
                low = k;
            }
        }
        double rise = drawn - shares[low];
        long span = Math.max(1, now - times[low]);
        if (rise >= Theme.POWER_RISE_MIN) {
            level = Math.min(1, rise * Theme.MS_PER_S / span / Theme.POWER_RISE_FULL);
            risenAt = now;
        }
    }

    /** The strength now, 0 to 1: the last rise's, faded linearly to 0 over the fade time. */
    double value() {
        if (level <= 0) {
            return 0;
        }
        long gone = clock.now() - risenAt;
        return gone >= Theme.POWER_RISE_GLOW_MS ? 0 : level * (1 - gone / (double) Theme.POWER_RISE_GLOW_MS);
    }

    /** True while the glow is visible: the only time it needs display frames. */
    boolean showing() {
        return value() > 0;
    }

    /** Forgets the rise: a stop, a hide, a sleep, a snap. */
    void clear() {
        count = 0;
        first = 0;
        level = 0;
        risenAt = 0;
    }
}
