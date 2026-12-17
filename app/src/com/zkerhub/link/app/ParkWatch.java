package com.zkerhub.link.app;

/**
 * Whether the car is in P, for "Show the sign in P" (S187, S187b). The one predicate: true only after {@link Theme#P_READS} good P reads in
 * a row, and false at once on a good read of another gear, a failed read, an unknown code, or when no good read has come for two polls.
 * The speed is the caller's: P with a speed above 0 is not parked. Pure Java; call it from one thread.
 */
final class ParkWatch {
    private int run;
    private boolean seen;
    private long lastGood;

    /** One gear poll's answer: P, R, N or D for a good read, {@link Event.Gear#UNKNOWN} for a failed read or a code nobody knows. */
    void read(Event.Gear gear, long now) {
        if (gear == Event.Gear.P) {
            run++;
            seen = true;
            lastGood = now;
        } else {
            run = 0;
            seen = false;
        }
    }

    /** True while the last {@link Theme#P_READS} good reads were all P and the newest is no older than two polls. */
    boolean inP(long now) {
        return run >= Theme.P_READS && seen && now - lastGood <= Theme.P_STALE_MS;
    }
}
