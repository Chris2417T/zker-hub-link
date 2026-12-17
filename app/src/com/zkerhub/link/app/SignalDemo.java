package com.zkerhub.link.app;

/**
 * The scripted source of the Turn signals page's demo (hud-edge-glow D6, D9): left, then right, then both (hazard), each as a steady 1 that
 * {@link HudSignalFeed} turns into the real hold and blink, so the demo blinks exactly as the real path does. It reads the real source too: any real
 * "1" from the car ends the demo at once and the real value is returned. Pure Java over a clock; it never writes to the car.
 */
final class SignalDemo implements CarFeed.Source {
    private final CarFeed.Source real;
    private final Anim.Clock clock;
    private long start = Theme.SIGNAL_DARK;
    private boolean ended;

    SignalDemo(CarFeed.Source real, Anim.Clock clock) {
        this.real = real;
        this.clock = clock;
    }

    /** Starts the script from now. */
    void start() {
        start = clock.now();
        ended = false;
    }

    boolean active() {
        return start >= 0 && !ended;
    }

    /** Whether the script ran out or a real value ended it. */
    boolean ended() {
        return ended;
    }

    void stop() {
        start = Theme.SIGNAL_DARK;
        ended = false;
    }

    /** The one gate for the demo on the real HUD (D12), for the page's window and the drive's alike: Also on HUD, Turn signals and the HUD sign must all be on. */
    static boolean onHud(boolean alsoOnHud, boolean signals, boolean hudSign) {
        return alsoOnHud && signals && hudSign;
    }

    /** Which sides the script lights at a time in milliseconds from its start: left, right. */
    static boolean[] sides(long t) {
        long[] at = Theme.SIGNAL_DEMO_AT;
        long hazard = at[2] + Theme.SIGNAL_DEMO_GAP_MS;
        boolean left = t < at[1] || (t >= hazard && t < at[3]);
        boolean right = (t >= at[1] && t < at[2]) || (t >= hazard && t < at[3]);
        return new boolean[] {left, right};
    }

    @Override
    public String read(int id) {
        String car = real == null ? null : real.read(id);
        if (!active()) {
            return car;
        }
        if (HudSignalFeed.on(car)) {
            ended = true;
            return car;
        }
        long t = clock.now() - start;
        if (t >= Theme.SIGNAL_DEMO_MS) {
            ended = true;
            return "0";
        }
        boolean[] s = sides(t);
        return (id == Theme.CAR_TURN_LEFT ? s[0] : s[1]) ? "1" : "0";
    }
}
