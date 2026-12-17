package com.zkerhub.link.app;

/**
 * The Simulated run's car (SP21.2, V24, V25; developer mode only, the caller's rule): a made-up speed that stands, pulls evenly to a top speed, holds and brakes to a
 * stop, as a source of the speed reading. It is read only by {@link SprintSession}, which keeps its own speed and gear for it, so {@link CarSpeed#shared}, the rail,
 * the chime and the power feed never see it. Pure Java.
 */
final class SprintSim implements CarFeed.Source {
    private final Anim.Clock clock;
    private final long startedAt;

    SprintSim(Anim.Clock clock) {
        this.clock = clock;
        this.startedAt = clock.now();
    }

    /** The clock's time when the car was made: its speed is {@link #kmhAt} of the time since. */
    long startedAt() {
        return startedAt;
    }

    /** The made-up speed in km/h {@code ms} after the start: 0 while it stands, then the pull, the hold, the braking, and 0 again for good. */
    static double kmhAt(long ms) {
        double t = (ms - Theme.SPRINT_SIM_REST_MS) / (double) Theme.MS_PER_S;
        if (t <= 0) {
            return 0;
        }
        double pull = Theme.SPRINT_SIM_TOP_KMH / Theme.SPRINT_SIM_ACCEL_KMH_S;
        if (t <= pull) {
            return t * Theme.SPRINT_SIM_ACCEL_KMH_S;
        }
        double hold = pull + Theme.SPRINT_SIM_HOLD_MS / (double) Theme.MS_PER_S;
        if (t <= hold) {
            return Theme.SPRINT_SIM_TOP_KMH;
        }
        return Math.max(0, Theme.SPRINT_SIM_TOP_KMH - (t - hold) * Theme.SPRINT_SIM_BRAKE_KMH_S);
    }

    @Override
    public String read(int id) {
        if (id != CarFeed.speedId()) {
            return null;
        }
        return String.valueOf(kmhAt(clock.now() - startedAt) / Theme.POWER_REGEN_KMH_PER_MPS);
    }
}
