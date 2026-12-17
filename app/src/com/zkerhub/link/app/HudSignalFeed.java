package com.zkerhub.link.app;

import com.zkerhub.link.readings.CarSensors;

/**
 * Reads the car's two turn indicators for the HUD arrows (hud-signals D1 to D5). Through {@link CarFeed.Source} and so through the one door of
 * the probe package, read only. One timer ({@link Theme.Timing#HUD_SIGNAL_POLL}), started by {@link #start} and stopped by {@link #stop}; the
 * drive starts it only while the switch is on and its HUD window is up, so a hidden HUD, a lost display, the switch off and the end of the drive
 * all have no poll. A reading of exactly 1 is on; 0, 255, an error, a refusal and anything else are off and clear that side's own blink.
 * The arrow mirrors the value (it blinks if the car's value blinks); a value that stays 1 for more than {@link Theme#HUD_SIGNAL_HOLD_MS} makes
 * the app blink the arrow itself, on {@link Theme#HUD_SIGNAL_BLINK_HALF_MS} halves counted from the moment the value became 1. Every time is
 * elapsed real time from the clock, never the wall clock. The listener is told on every poll, and with both off when the feed stops.
 */
final class HudSignalFeed {
    /** Told which arrows are lit now. */
    interface Listener {
        void onSignals(boolean left, boolean right);
    }

    private final CarFeed.Source source;
    private final HudModeFeed.Ticker ticker;
    private final Anim.Clock clock;
    private final Listener listener;
    private boolean running;
    private final boolean[] held = new boolean[2];
    private final long[] since = new long[2];

    HudSignalFeed(CarFeed.Source source, HudModeFeed.Ticker ticker, Anim.Clock clock, Listener listener) {
        this.source = source;
        this.ticker = ticker;
        this.clock = clock;
        this.listener = listener;
    }

    /** The car, read only. */
    static CarFeed.Source car() {
        return new CarFeed.Source() {
            @Override
            public String read(int id) {
                return CarSensors.read(id);
            }
        };
    }

    /** The feed that reads the car, on the one Theme timing, with the real clock. */
    static HudSignalFeed real(Listener listener) {
        return with(car(), listener);
    }

    /** The feed on the one Theme timing and the real clock over any source: the car, or the Turn signals page's scripted demo (D9), so the demo blinks as the real path does. */
    static HudSignalFeed with(CarFeed.Source source, Listener listener) {
        final Anim.Every[] every = new Anim.Every[1];
        return new HudSignalFeed(source, new HudModeFeed.Ticker() {
            @Override
            public void start(Runnable poll) {
                every[0] = new Anim.Every(Theme.Timing.HUD_SIGNAL_POLL, poll);
                every[0].start();
            }

            @Override
            public void stop() {
                if (every[0] != null) {
                    every[0].stop();
                    every[0] = null;
                }
            }
        }, new Anim.Clock() {
            @Override
            public long now() {
                return Anim.now();
            }
        }, listener);
    }

    /** True only for a clean 1. */
    static boolean on(String text) {
        return "1".equals(text);
    }

    boolean running() {
        return running;
    }

    /** Starts the one timer and reads at once; a second start while running does nothing. */
    void start() {
        if (running) {
            return;
        }
        running = true;
        held[0] = false;
        held[1] = false;
        ticker.start(new Runnable() {
            @Override
            public void run() {
                poll();
            }
        });
        poll();
    }

    /** Stops the timer, forgets both values and tells the listener both are off; safe to call twice. */
    void stop() {
        if (!running) {
            return;
        }
        running = false;
        ticker.stop();
        held[0] = false;
        held[1] = false;
        listener.onSignals(false, false);
    }

    /** One read of both indicators; nothing is read while stopped. */
    void poll() {
        if (!running) {
            return;
        }
        long now = clock.now();
        boolean left = lit(0, read(Theme.CAR_TURN_LEFT), now);
        boolean right = lit(1, read(Theme.CAR_TURN_RIGHT), now);
        // Hazard (D12): while both are on, both blink on the one clock, the older one's, so the two sides are always in phase
        if (held[0] && held[1] && since[0] != since[1]) {
            long same = Math.min(since[0], since[1]);
            since[0] = same;
            since[1] = same;
            left = blink(now - same);
            right = left;
        }
        listener.onSignals(left, right);
    }

    private String read(int id) {
        try {
            return source.read(id);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Whether one side's arrow is lit: steady for the hold, then on the even halves of the time since the value became 1. */
    private boolean lit(int side, String text, long now) {
        if (!on(text)) {
            held[side] = false;
            return false;
        }
        if (!held[side]) {
            held[side] = true;
            since[side] = now;
        }
        return blink(now - since[side]);
    }

    private static boolean blink(long elapsed) {
        return elapsed <= Theme.HUD_SIGNAL_HOLD_MS || ((elapsed / Theme.HUD_SIGNAL_BLINK_HALF_MS) & 1) == 0;
    }
}
