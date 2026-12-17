package com.zkerhub.link.app;

/**
 * When each side of the turn signals turned on, and whether any frame is needed (hud-edge-glow D4, D9, E11). Pure Java: the view tells it the lit sides with the
 * time; the sweep needs frames only during its run after a side turns on, the chevron march while a side is lit, every other look none.
 */
final class SignalAnim {
    private final long[] since = {Theme.SIGNAL_DARK, Theme.SIGNAL_DARK};

    /** Takes the lit sides at {@code now}: a side that turns on starts its run, a side that goes dark forgets it. */
    void lit(boolean left, boolean right, long now) {
        set(0, left, now);
        set(1, right, now);
    }

    private void set(int side, boolean on, long now) {
        if (!on) {
            since[side] = Theme.SIGNAL_DARK;
        } else if (since[side] < 0) {
            since[side] = now;
        }
    }

    /** The time since the side turned on; -1 while it is dark. */
    long elapsed(int side, long now) {
        return since[side] < 0 ? Theme.SIGNAL_DARK : now - since[side];
    }

    /** Whether a frame loop must run now: false at rest, for dark sides and for looks with nothing that moves. */
    boolean running(int look, long now) {
        for (int side = 0; side < 2; side++) {
            long e = elapsed(side, now);
            if (e < 0) {
                continue;
            }
            if (look == SignalLook.MARCH || (look == SignalLook.SWEEP && SweepMotion.running(e))) {
                return true;
            }
        }
        return false;
    }

    /** Forgets everything: the window went or the feed stopped. */
    void clear() {
        since[0] = Theme.SIGNAL_DARK;
        since[1] = Theme.SIGNAL_DARK;
    }
}
