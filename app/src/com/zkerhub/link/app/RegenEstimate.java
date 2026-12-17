package com.zkerhub.link.app;

/**
 * The regeneration strength as a share, 0 to 1, from readings the app already has (power-bar D27, D27a, D27b; researcher-38): the speed's rate of
 * change, the accelerator pedal, the power-flow state, the brake and the gear. Pure maths with the time given by the caller; one estimator belongs to
 * one {@link PowerFeed}. The deceleration {@code a}, in g, is a low-pass of the speed's slope over the speed's own sample times, so quantised speeds
 * (5 km/h steps in the captures) do not spike it. Four choices: A slowing, B pedal lift, C blend, D power. Whatever the choice, a car that is not
 * regenerating and not slowing more than its coast-down line counts as rolling and gives 0, and so does any gear but D. A speed that stops arriving is
 * held for {@link Theme#POWER_REGEN_HOLD_MS}, then the history is dropped, so its return starts from nothing and gives no spike.
 */
final class RegenEstimate {
    static final int OFF = 0;
    static final int A = OFF + 1;
    static final int B = A + 1;
    static final int C = B + 1;
    static final int D = C + 1;

    /** What one step saw and gave, for the developer readout. */
    static final class Snapshot {
        double a;
        double coast;
        double pedal;
        boolean flow;
        double share;
    }

    private final Snapshot last = new Snapshot();
    private boolean hasPrev;
    private long prevAt;
    private double prevKmh;
    private double a;
    private boolean bSeeded;
    private double b;
    private long bAt;

    /** The coast-down deceleration at a speed, in g: what the car loses with nothing pressed (rolling and air resistance). */
    static double coast(double kmh) {
        return Theme.POWER_REGEN_COAST_BASE_G + Theme.POWER_REGEN_COAST_V2_G * kmh * kmh;
    }

    /** Forgets all history: the next step starts from nothing. */
    void reset() {
        hasPrev = false;
        a = 0;
        bSeeded = false;
        b = 0;
    }

    /** What the last step saw and gave. */
    Snapshot last() {
        return last;
    }

    /**
     * One step for the choice {@code option} (A to D). {@code aFull} is the deceleration over the coast line that gives full (g), {@code lift} the pedal
     * depth below which B and C count the pedal as lifted (percent), {@code tauS} the low-pass time constant of {@code a} (s); {@code mass} (kg) and
     * {@code maxKw} are for D. {@code pedal} and {@code brake} are depths, {@code flow} is whether the power flow says regeneration, {@code gear} is
     * the car's gear, {@code speed} the feed's newest speed and {@code now} the clock.
     */
    double step(int option, double aFull, double lift, double tauS, double mass, double maxKw, double pedal, double brake, boolean flow,
            Event.Gear gear, CarSpeed speed, long now) {
        last.pedal = pedal;
        last.flow = flow;
        if (!speed.has() || now - speed.at() > Theme.POWER_REGEN_HOLD_MS) {
            reset();
            return finish(0, 0);
        }
        double kmh = speed.kmh();
        if (!hasPrev || speed.at() - prevAt > Theme.POWER_REGEN_HOLD_MS) {
            a = 0;
            hasPrev = true;
            prevAt = speed.at();
            prevKmh = kmh;
        } else if (speed.at() > prevAt) {
            double dt = (speed.at() - prevAt) / (double) Theme.MS_PER_S;
            double raw = (prevKmh - kmh) / Theme.POWER_REGEN_KMH_PER_MPS / dt / Theme.POWER_REGEN_GRAVITY;
            a += (raw - a) * (tauS <= 0 ? 1 : 1 - Math.exp(-dt / tauS));
            prevAt = speed.at();
            prevKmh = kmh;
        } else if (speed.at() < prevAt) {
            // a clock that went back: no slope, the history carries on from this sample
            prevAt = speed.at();
            prevKmh = kmh;
        }
        double coast = coast(kmh);
        double pedalLift = Math.min(1, Math.max(0, (lift - pedal) / lift));
        double fromPedal = pedalLift * Math.min(1, kmh / Theme.POWER_REGEN_B_FULL_KMH);
        smoothB(fromPedal, now);
        if (gear != Event.Gear.D) {
            return finish(0, coast);
        }
        // Rolling overrides every choice (D27b O1)
        if (!flow && a <= coast + Theme.POWER_REGEN_MARGIN_G) {
            return finish(0, coast);
        }
        double fromSlowing = brake > 0 ? 0 : clamp((a - coast) / aFull);
        double share;
        if (option == A) {
            share = fromSlowing;
        } else if (option == B) {
            share = b;
        } else if (option == C) {
            if (!flow && pedal >= lift) {
                share = 0;
            } else {
                share = Theme.POWER_REGEN_BLEND * fromSlowing + (1 - Theme.POWER_REGEN_BLEND) * b;
                if (flow) {
                    share = Math.max(share, Theme.POWER_REGEN_FLOOR);
                }
            }
        } else if (option == D) {
            double ms = kmh / Theme.POWER_REGEN_KMH_PER_MPS;
            share = brake > 0 ? 0 : clamp(mass * (a - coast) * Theme.POWER_REGEN_GRAVITY * ms / (maxKw * Theme.POWER_REGEN_W_PER_KW));
        } else {
            share = 0;
        }
        return finish(clamp(share), coast);
    }

    /** B's own 150 ms attack and 500 ms release, on the clock; the first step takes the value as it is, and a clock that did not move holds. */
    private void smoothB(double target, long now) {
        if (!bSeeded) {
            bSeeded = true;
            b = target;
        } else if (now > bAt) {
            long tau = target > b ? Theme.POWER_REGEN_B_ATTACK_MS : Theme.POWER_REGEN_B_RELEASE_MS;
            b += (target - b) * (1 - Math.exp(-(double) (now - bAt) / tau));
        }
        bAt = now;
    }

    private double finish(double share, double coast) {
        last.a = a;
        last.coast = coast;
        last.share = share;
        return share;
    }

    private static double clamp(double v) {
        return Double.isNaN(v) ? 0 : Math.min(1, Math.max(0, v));
    }
}
