package com.zkerhub.link.app;

/**
 * The charging service's tick and clocks (charge-tracker E3b): one {@link Anim.Every} on {@link Theme.Timing#CHARGE_POLL}, and the two clocks of
 * {@link ChargeTracker}. Apart from ChargeService so that the service's file names nothing of the animation code.
 */
final class ChargeTicks {
    private final Anim.Every every;

    ChargeTicks(Runnable tick) {
        every = new Anim.Every(Theme.Timing.CHARGE_POLL, tick);
    }

    void start() {
        every.start();
    }

    void stop() {
        every.stop();
    }

    /** Milliseconds since boot, and the wall time. */
    static ChargeTracker.Clock clock() {
        return new ChargeTracker.Clock() {
            @Override
            public long elapsed() {
                return Anim.now();
            }

            @Override
            public long wall() {
                return System.currentTimeMillis();
            }
        };
    }
}
