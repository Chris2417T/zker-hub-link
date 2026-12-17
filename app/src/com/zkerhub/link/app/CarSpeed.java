package com.zkerhub.link.app;

/**
 * The car's newest good speed and when it was taken, for the regeneration estimate (power-bar D27b O2). {@link CarFeed} puts every good speed read
 * here with its own time from the clock, so the estimate takes the speed from the feed's read and makes no read of its own and has no timer of its
 * own. A failed read puts nothing: the sample just grows old, and the estimate lets go of it after {@link Theme#POWER_REGEN_HOLD_MS}. Pure Java,
 * main thread only.
 */
final class CarSpeed {
    private static final CarSpeed SHARED = new CarSpeed();

    private boolean has;
    private double kmh;
    private long at;

    /** The one object the drive's car feed and the power feed share. */
    static CarSpeed shared() {
        return SHARED;
    }

    /** Takes a good speed in km/h read at {@code now}; a number that is not finite is not a speed. */
    void set(double kmh, long now) {
        if (Double.isNaN(kmh) || Double.isInfinite(kmh)) {
            return;
        }
        this.kmh = Math.max(0, kmh);
        this.at = now;
        has = true;
    }

    /** Forgets the sample (the feed stopped). */
    void clear() {
        has = false;
    }

    boolean has() {
        return has;
    }

    double kmh() {
        return kmh;
    }

    long at() {
        return at;
    }
}
