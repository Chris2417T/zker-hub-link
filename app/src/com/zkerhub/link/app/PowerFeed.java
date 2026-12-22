package com.zkerhub.link.app;

import com.zkerhub.link.readings.CarSensors;

/**
 * Reads the car's accelerator depth, power flow and (only while the brake-strength switch is on) brake depth for the power bar (power-bar D3,
 * D4). Through {@link CarFeed.Source} and so through the one door of the probe package, read only: the pedal depths take the sensor path and the
 * power flow the function path inside it. One timer ({@link Theme.Timing#POWER_POLL}), started by {@link #start} and stopped by {@link #stop};
 * the drive starts it only while the screen is on and at least one place is on, so a sleeping screen, both places off and the end of the drive
 * all have no poll. Each poll tells the listener the two bands as shares, 0 to 1, after the smoothing, which runs on the elapsed real time
 * from the clock and never goes past the value; the first reading after a start is taken as it is. A share below {@link Theme#POWER_ZERO_SHARE}
 * is 0 before the smoothing (power-bar D6a). Stopping forgets the smoothing and tells the listener {@link Listener#onStop}, which is not a
 * reading of 0: the bars it drives show 0 at once and ask for no more frames.
 */
final class PowerFeed {
    /** Told the acceleration and the regeneration now, each 0 to 1. */
    interface Listener {
        void onPower(double accel, double regen);

        /** The feed stopped: the bars show 0 at once, with no glide. */
        void onStop();
    }

    private final CarFeed.Source source;
    private final HudModeFeed.Ticker ticker;
    private final Anim.Clock clock;
    /** Where the estimate gets the gear and the speed (power-bar D27b O2, O3): the car feed's own, never a read of its own. */
    interface Gears {
        Event.Gear now();
    }

    private final Listener listener;
    private final CarSpeed speed;
    private final Gears gears;
    private final RegenEstimate estimate = new RegenEstimate();
    private int estimating = -1;
    private PowerBar.Look look = PowerBar.look(new java.util.HashMap<String, Object>());
    private boolean running;
    private boolean seeded;
    private long last;
    private double accel;
    private double regen;

    PowerFeed(CarFeed.Source source, HudModeFeed.Ticker ticker, Anim.Clock clock, Listener listener) {
        this(source, ticker, clock, listener, new CarSpeed(), new Gears() {
            @Override
            public Event.Gear now() {
                return HudShift.shared().gear();
            }
        });
    }

    PowerFeed(CarFeed.Source source, HudModeFeed.Ticker ticker, Anim.Clock clock, Listener listener, CarSpeed speed, Gears gears) {
        this.speed = speed;
        this.gears = gears;
        this.source = source;
        this.ticker = ticker;
        this.clock = clock;
        this.listener = listener;
    }

    /** The feed that reads the car, on the one Theme timing, with the real clock. */
    static PowerFeed real(Listener listener) {
        final Anim.Every[] every = new Anim.Every[1];
        return new PowerFeed(new CarFeed.Source() {
            @Override
            public String read(int id) {
                return CarSensors.read(id);
            }
        }, new HudModeFeed.Ticker() {
            @Override
            public void start(Runnable poll) {
                every[0] = new Anim.Every(Theme.Timing.POWER_POLL, poll);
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
        }, listener, CarSpeed.shared(), new Gears() {
            @Override
            public Event.Gear now() {
                return HudShift.shared().gear();
            }
        });
    }

    boolean running() {
        return running;
    }

    /** The look the next poll reads its scales, smoothing and brake switch from; a change lands on the next poll. */
    void look(PowerBar.Look next) {
        look = next;
    }

    /** Starts the one timer and reads at once; a second start while running does nothing. */
    void start() {
        if (running) {
            return;
        }
        running = true;
        seeded = false;
        estimating = -1;
        estimate.reset();
        ticker.start(new Runnable() {
            @Override
            public void run() {
                poll();
            }
        });
        poll();
    }

    /** Stops the timer, forgets the smoothing and tells the listener it stopped (not as a reading of 0); safe to call twice. */
    void stop() {
        if (!running) {
            return;
        }
        running = false;
        ticker.stop();
        estimating = -1;
        estimate.reset();
        seeded = false;
        accel = 0;
        regen = 0;
        listener.onStop();
    }

    /** One read of the readings that are needed; nothing is read while stopped. The brake is not read while its switch is off. */
    void poll() {
        if (!running) {
            return;
        }
        PowerBar.Look l = look;
        long now = clock.now();
        String pedal = read(Theme.CAR_ACCEL_DEPTH);
        double wantAccel = PowerBar.zero(PowerBar.accel(pedal, l.full));
        String flow = read(Theme.CAR_POWER_FLOW);
        double wantRegen = PowerBar.zero(regen(l, flow, pedal, now));
        long tau = Theme.POWER_SMOOTH_MS[l.smooth];
        if (!seeded) {
            seeded = true;
            accel = wantAccel;
            regen = wantRegen;
        } else {
            long dt = now - last;
            accel = PowerBar.ease(accel, wantAccel, dt, tau);
            regen = PowerBar.ease(regen, wantRegen, dt, tau);
            if (wantAccel == 0 && accel < Theme.POWER_ZERO_SHARE) {
                accel = 0;
            }
            if (wantRegen == 0 && regen < Theme.POWER_ZERO_SHARE) {
                regen = 0;
            }
        }
        last = now;
        listener.onPower(accel, regen);
    }

    /**
     * The regeneration share before the zero rule and the smoothing. Brake-pedal strength (D7) wins when its switch is on, and Off is today's band at the
     * regen length; both read as before. With an estimate chosen the brake is read on this poll for A, C and D (D27b O5), the speed and the gear are not
     * read here (O2, O3), and a change of choice forgets the history (D27b, refuter-39 row 28).
     */
    private double regen(PowerBar.Look l, String flow, String pedal, long now) {
        boolean estimated = !l.brake && l.regenEst != RegenEstimate.OFF;
        int choice = estimated ? l.regenEst : RegenEstimate.OFF;
        if (choice != estimating) {
            estimating = choice;
            estimate.reset();
        }
        boolean needBrake = l.brake || choice == RegenEstimate.A || choice == RegenEstimate.C || choice == RegenEstimate.D;
        String brake = needBrake ? read(Theme.CAR_BRAKE_DEPTH) : null;
        if (!estimated) {
            return PowerBar.regen(flow, brake, l.brake, l.brakeFull, l.regenLen);
        }
        double share = estimate.step(choice, l.regenAFull * Theme.POWER_REGEN_G_STEP, l.regenLift, l.regenTau * Theme.POWER_REGEN_TAU_UNIT_S, l.regenMass,
                l.regenKw, PowerBar.depth(pedal), PowerBar.depth(brake), PowerBar.regenCode(flow), gears.now(), speed, now);
        RegenReadout out = RegenReadout.shared();
        if (out.listening()) {
            out.put(estimate.last());
        }
        return share * l.regenLen / Theme.PERCENT;
    }

    private String read(int id) {
        try {
            return source.read(id);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
