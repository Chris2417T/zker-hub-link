package com.zkerhub.link.app;

import com.zkerhub.link.readings.CarSensors;

/**
 * Reads the car's HUD Dynamic switch for {@link HudModes} (DECISIONS S129f). One read per {@link Theme#CAR_MODE_POLL_MS}, through
 * {@link CarFeed.Source} and so through the one door of the probe package, and only while someone needs it: the drive, or the Layout
 * page. Each user takes it with {@link #acquire} and gives it back with {@link #release}; the timer runs from the first to the last,
 * so a parked or sleeping car has no poll. The first acquire after none marks the next known value to snap. No service, wake lock or
 * thread of its own: the timer is {@link Anim.Every} on the main thread.
 */
final class HudModeFeed {
    /** The Dynamic switch, IHUD.SETTING_FUNC_HUD_SR_MODE 0x27100900 (1 = on). The number lives in Theme: eight hex digits are taken for a colour anywhere else (source and class-file checks). */
    static final int SR_MODE = Theme.CAR_HUD_SR_MODE;
    /** The car's HUD navigation-information switch, SETTING_FUNC_HUD_DISPLAY_NAVI 0x27030300 (1 = on), read only while the Layout page holds it (S167a). */
    static final int NAV_INFO = Theme.CAR_HUD_NAV_INFO;
    /** Live HUD navigation projection state via DimInteraction (1 = active, 0 = off), read when Navigation shift is on. */
    static final int NAV_ACTIVE = Theme.CAR_HUD_NAV_ACTIVE;

    /** The repeating call: started by the first user, stopped by the last. */
    interface Ticker {
        void start(Runnable poll);

        void stop();
    }

    private static HudModeFeed real;

    private final CarFeed.Source source;
    private final HudModes modes;
    private final Ticker ticker;
    private final HudStatus status;
    private int users;
    private int navUsers;

    HudModeFeed(CarFeed.Source source, HudModes modes, Ticker ticker) {
        this(source, modes, ticker, new HudStatus());
    }

    HudModeFeed(CarFeed.Source source, HudModes modes, Ticker ticker, HudStatus status) {
        this.source = source;
        this.modes = modes;
        this.ticker = ticker;
        this.status = status;
    }

    /** The feed of the process: the car's own reader, the shared modes and a fast 100 ms timer (with the 1 s CAR_MODE_POLL timing kept for reference). */
    static HudModeFeed real() {
        if (real == null) {
            final Anim.Every[] every = new Anim.Every[1];
            final Anim.Every[] fast = new Anim.Every[1];
            real = new HudModeFeed(new CarFeed.Source() {
                @Override
                public String read(int id) {
                    return CarSensors.read(id);
                }
            }, HudModes.shared(), new Ticker() {
                @Override
                public void start(final Runnable poll) {
                    every[0] = new Anim.Every(Theme.Timing.CAR_MODE_POLL, poll);
                    fast[0] = new Anim.Every(Theme.Timing.CAR_MODE_FAST_POLL, poll);
                    fast[0].start();
                }

                @Override
                public void stop() {
                    if (fast[0] != null) {
                        fast[0].stop();
                        fast[0] = null;
                    }
                    if (every[0] != null) {
                        every[0].stop();
                        every[0] = null;
                    }
                }
            }, HudStatus.shared());
        }
        return real;
    }

    void acquire() {
        users++;
        if (users == 1) {
            modes.reset();
            status.reset();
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

    /** The Layout page wants the navigation-information switch too: read now, then on every poll, until the last holder gives it back. */
    void acquireNav() {
        navUsers++;
        if (navUsers == 1) {
            status.onNav(source.read(NAV_INFO));
        }
    }

    void releaseNav() {
        if (navUsers > 0) {
            navUsers--;
            if (navUsers == 0) {
                status.resetNav();
            }
        }
    }

    int users() {
        return users;
    }

    int navUsers() {
        return navUsers;
    }

    /** One read of live navigation (when Navigation shift is enabled), the Dynamic switch, and the nav-info switch while Layout holds it. */
    void poll() {
        if (modes.navShiftEnabled()) {
            modes.onNavRead(source.read(NAV_ACTIVE));
        }
        String mode = source.read(SR_MODE);
        modes.onRead(mode);
        status.onMode(mode);
        if (navUsers > 0) {
            status.onNav(source.read(NAV_INFO));
        }
    }
}
