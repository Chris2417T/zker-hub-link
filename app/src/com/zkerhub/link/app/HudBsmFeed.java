package com.zkerhub.link.app;

import com.zkerhub.link.readings.CarSensors;

/**
 * Reads the car's left and right side-mirror blind-spot warning lamps and turn indicators for the HUD red edge glow (hud-bsm).
 * Goes through {@link CarFeed.Source} / {@link CarSensors#read}, strictly read-only. One timer ({@link Theme.Timing#HUD_BSM_POLL}),
 * started only while the switch is on and the drive's HUD window is showing; stops cleanly on hide, sleep or drive stop and delivers
 * {@code (OFF, OFF)} when stopped.
 */
final class HudBsmFeed {
    /** Told the left and right blind-spot states ({@link HudBsm#OFF}, {@link HudBsm#LIT}, {@link HudBsm#BLINK}). */
    interface Listener {
        void onBsm(int left, int right);
    }

    private final CarFeed.Source source;
    private final HudModeFeed.Ticker ticker;
    private final Listener listener;
    private boolean running;

    HudBsmFeed(CarFeed.Source source, HudModeFeed.Ticker ticker, Listener listener) {
        this.source = source;
        this.ticker = ticker;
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

    /** The feed that reads the car on {@link Theme.Timing#HUD_BSM_POLL}. */
    static HudBsmFeed real(Listener listener) {
        return with(car(), listener);
    }

    static HudBsmFeed with(CarFeed.Source source, Listener listener) {
        final Anim.Every[] every = new Anim.Every[1];
        return new HudBsmFeed(source, new HudModeFeed.Ticker() {
            @Override
            public void start(Runnable poll) {
                every[0] = new Anim.Every(Theme.Timing.HUD_BSM_POLL, poll);
                every[0].start();
            }

            @Override
            public void stop() {
                if (every[0] != null) {
                    every[0].stop();
                    every[0] = null;
                }
            }
        }, listener);
    }

    boolean running() {
        return running;
    }

    void start() {
        if (running) {
            return;
        }
        running = true;
        ticker.start(new Runnable() {
            @Override
            public void run() {
                poll();
            }
        });
        poll();
    }

    void stop() {
        if (!running) {
            return;
        }
        running = false;
        ticker.stop();
        listener.onBsm(HudBsm.OFF, HudBsm.OFF);
    }

    void poll() {
        if (!running) {
            return;
        }
        String bsmL = read(Theme.CAR_BSM_LEFT);
        String bsmR = read(Theme.CAR_BSM_RIGHT);
        String turnL = read(Theme.CAR_TURN_LEFT);
        String turnR = read(Theme.CAR_TURN_RIGHT);
        int left = HudBsm.state(bsmL, turnL, turnR);
        int right = HudBsm.state(bsmR, turnR, turnL);
        listener.onBsm(left, right);
    }

    private String read(int id) {
        try {
            return source.read(id);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
