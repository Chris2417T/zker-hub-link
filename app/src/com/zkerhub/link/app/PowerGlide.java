package com.zkerhub.link.app;

/**
 * The glide of the power bar's drawn shares to the newest reading (power-bar D6, D6a). Pure Java on one injected clock, in the pattern of
 * {@link Anim.Glide}: from the shares drawn now to the newest ones, linearly over {@link Theme#POWER_GLIDE_MS}, ending by the clock and then
 * exactly on the target. A new target mid-glide starts again from the shares drawn, so nothing jumps back; the same target changes nothing. A
 * negative elapsed time counts as none. The frame loop is asked for only while a glide runs ({@link Loop#start}), and is stopped when it
 * ends, on {@link #snap} and on {@link #stop}; a glide is not the poll timer.
 */
final class PowerGlide {
    /** The display-frame loop the glide asks for while it moves. */
    interface Loop {
        void start();

        void stop();
    }

    private final Anim.Clock clock;
    private final Loop loop;
    private double fromAccel;
    private double fromRegen;
    private double toAccel;
    private double toRegen;
    private long start;
    private boolean moving;
    /** True before the first target and after a {@link #stop}: the next target is taken as it is, so a bar that comes back shows the current value. */
    private boolean fresh = true;
    /** The peak-hold marker's state; it is kept only while {@link #peakOn} says the meter shows one. */
    private final PowerPeak peak;
    private boolean peakOn;
    /** The growth glow's strength (M9); kept only while {@link #riseOn} says the meter shows it. */
    private final PowerRise rise;
    private boolean riseOn;
    /** True for a look that draws one side at a time (a meter): a switch of side starts the new side from 0 (power-bar D31). */
    private boolean oneSide;
    /** Which side the look shows ({@link PowerBar#SHOW_BOTH} unless it hides one): a hidden side is no side for the switch above. */
    private int show = PowerBar.SHOW_BOTH;

    PowerGlide(Anim.Clock clock, Loop loop) {
        this.clock = clock;
        this.loop = loop;
        this.peak = new PowerPeak(clock);
        this.rise = new PowerRise(clock);
    }

    private long elapsed() {
        return Math.max(0, clock.now() - start);
    }

    private double at(double from, double to) {
        long e = elapsed();
        if (!moving || e >= Theme.POWER_GLIDE_MS) {
            return to;
        }
        return from + (to - from) * e / Theme.POWER_GLIDE_MS;
    }

    private boolean signedMode() {
        return oneSide && show == PowerBar.SHOW_BOTH;
    }

    private double signed() {
        return at(fromAccel - fromRegen, toAccel - toRegen);
    }

    /** The acceleration share drawn now. */
    double accel() {
        return signedMode() ? Math.max(0, signed()) : at(fromAccel, toAccel);
    }

    /** The regeneration share drawn now. */
    double regen() {
        return signedMode() ? Math.max(0, -signed()) : at(fromRegen, toRegen);
    }

    /** Whether the look draws one side at a time; then a new side glides from 0, and the side left goes to 0 at once, never a jump to the new level. */
    void oneSide(boolean on) {
        oneSide = on;
    }

    /** The look's Show choice, so a one-side look glides seamlessly across 0 when both sides are shown. */
    void show(int show) {
        this.show = show;
    }

    /** Whether the view draws a peak marker; off forgets it. */
    void peakOn(boolean on) {
        if (!on) {
            peak.clear();
        }
        peakOn = on;
    }

    /** Whether the view draws the growth glow; off forgets it. */
    void riseOn(boolean on) {
        if (!on) {
            rise.clear();
        }
        riseOn = on;
    }

    /** The growth glow's strength to draw now, 0 to 1: 0 unless the glow is wanted and the share has just risen. */
    double rise() {
        return riseOn ? rise.value() : 0;
    }

    /** The peak share to draw: 0 unless a marker is wanted. */
    double peak() {
        return peakOn ? peak.value() : 0;
    }

    /** Takes the drawn acceleration into the growth glow, and into the peak when one is wanted, and asks for frames while the peak falls or the glow shows; one clock, no timer (M8c, M9). */
    private void notePeak() {
        if (riseOn) {
            rise.update(accel());
            if (rise.showing()) {
                loop.start();
            }
        }
        if (!peakOn) {
            return;
        }
        double drawn = accel();
        peak.update(drawn);
        if (peak.falling(drawn)) {
            loop.start();
        }
    }

    /** True from a new target until the glide time has run, by the clock and never by the value. */
    boolean active() {
        return moving && elapsed() < Theme.POWER_GLIDE_MS;
    }

    /** To these shares at once, with no motion and no frame loop: a preview, a segmented bar, a window that is not up. A stopped glide stays fresh: only {@link #to} takes the first target. */
    void snap(double accel, double regen) {
        fromAccel = accel;
        fromRegen = regen;
        toAccel = accel;
        toRegen = regen;
        moving = false;
        loop.stop();
        if (peakOn) {
            peak.clear();
            peak.update(accel);
        }
        if (riseOn) {
            rise.clear();
            rise.update(accel);
        }
    }

    /** The feed or the window ended: 0 at once, no frame loop, and the next target is taken as it is. Not a reading of 0, which glides. */
    void stop() {
        snap(0, 0);
        peak.clear();
        rise.clear();
        fresh = true;
    }

    /** Glides to the newest shares; the same ones again change nothing, and the first after a stop is taken as it is. */
    void to(double accel, double regen) {
        if (fresh) {
            snap(accel, regen);
            fresh = false;
            return;
        }
        double curAccel = accel();
        double curRegen = regen();
        if (signedMode()) {
            double target = accel - regen;
            double nextAccel = Math.max(0, target);
            double nextRegen = Math.max(0, -target);
            if (nextAccel == toAccel && nextRegen == toRegen) {
                notePeak();
                return;
            }
            fromAccel = curAccel;
            fromRegen = curRegen;
            toAccel = nextAccel;
            toRegen = nextRegen;
        } else {
            if (accel == toAccel && regen == toRegen) {
                notePeak();
                return;
            }
            fromAccel = curAccel;
            fromRegen = curRegen;
            toAccel = accel;
            toRegen = regen;
        }
        start = clock.now();
        moving = true;
        loop.start();
        notePeak();
    }

    /** One display frame: when the glide time has run the shares are the target and the loop stops. */
    void frame() {
        notePeak();
        if (!active() && !(peakOn && peak.falling(accel())) && !(riseOn && rise.showing())) {
            moving = false;
            loop.stop();
        }
    }
}
