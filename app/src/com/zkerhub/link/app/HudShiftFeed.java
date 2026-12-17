package com.zkerhub.link.app;

/**
 * Reads the car's gear for the Layout canvas while the page is open (L2), so the letter is live when parked too. One fresh read per
 * {@link Theme.Timing#CAR_GEAR_POLL}, through {@link CarFeed#readGear} and so the same read-only door as the drive, into {@link HudShift}. Each user
 * takes it with {@link #acquire} and gives it back with {@link #release}; the timer runs from the first to the last, so a closed page has no
 * poll. A failed read or an unknown code puts unknown, which shows as the dash. No service, wake lock or thread: the timer is {@link Anim.Every}.
 */
final class HudShiftFeed {
    private static HudShiftFeed real;

    private final CarFeed.Source source;
    private final HudShift shift;
    private final HudModeFeed.Ticker ticker;
    private int users;

    HudShiftFeed(CarFeed.Source source, HudShift shift, HudModeFeed.Ticker ticker) {
        this.source = source;
        this.shift = shift;
        this.ticker = ticker;
    }

    /** The feed of the process: the car's own reader, the shared gear state and a timer on {@link Theme.Timing#CAR_GEAR_POLL}. */
    static HudShiftFeed real() {
        if (real == null) {
            final Anim.Every[] every = new Anim.Every[1];
            real = new HudShiftFeed(CarFeed.sensors(), HudShift.shared(), new HudModeFeed.Ticker() {
                @Override
                public void start(Runnable poll) {
                    every[0] = new Anim.Every(Theme.Timing.CAR_GEAR_POLL, poll);
                    every[0].start();
                }

                @Override
                public void stop() {
                    if (every[0] != null) {
                        every[0].stop();
                        every[0] = null;
                    }
                }
            });
        }
        return real;
    }

    void acquire() {
        users++;
        if (users == 1) {
            ticker.start(new Runnable() {
                @Override
                public void run() {
                    poll();
                }
            });
            poll();
        }
    }

    void release() {
        if (users > 0) {
            users--;
            if (users == 0) {
                ticker.stop();
            }
        }
    }

    int users() {
        return users;
    }

    /** One fresh read of the gear and nothing else. */
    void poll() {
        shift.set(CarFeed.readGear(source));
    }
}
