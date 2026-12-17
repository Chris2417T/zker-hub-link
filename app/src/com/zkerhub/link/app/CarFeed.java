package com.zkerhub.link.app;

import com.zkerhub.link.readings.CarSensors;

/**
 * The car's own speed and gear (DECISIONS S46, S51, S57). Asks {@link CarSensors#read}, the one member of the probe the
 * app may name, on two Theme timings while the drive runs. Speed is metres per second from the car, so km/h is that times
 * 3.6, not rounded here (the engine rounds). A failed read sends no event: the engine's staleness rules then let GPS take
 * over (S27), and the sink is told why. Every callback runs on the main thread.
 */
final class CarFeed implements CarInputs {
    /** Where the numbers come from: {@link CarSensors#read} in the app, a script in the tests. */
    interface Source {
        String read(int id);
    }

    // IDs 0x00100100 (speed, m/s) and 0x00200200 (gear), written without the leading zero byte (the source colour check
    // reads eight hex digits as a colour). Gear codes: P 0x00200230, R 0x00200240, N 0x00200210, D 0x00200220 (S46).
    private static final int SPEED = 0x100100;
    private static final int GEAR = 0x200200;
    private static final int GEAR_P = 0x200230;
    private static final int GEAR_R = 0x200240;
    private static final int GEAR_N = 0x200210;
    private static final int GEAR_D = 0x200220;
    private static final double KMH_PER_MPS = 3.6;

    private final Source source;
    private Sink sink;
    /** Why the last gear read failed, or null. Kept apart from the speed status: the rail shows only the speed one (S59). */
    private String gearWhy;
    private Anim.Every speedTimer;
    private Anim.Every gearTimer;

    CarFeed(Source source) {
        this.source = source;
    }

    /** The reading id of the car's speed, for a made-up source that answers it (not a constant, so no other class holds a copy of the number). */
    static int speedId() {
        return SPEED;
    }

    /** The feed that reads the car. */
    static CarFeed real() {
        return new CarFeed(sensors());
    }

    /** The car's own readings, asked each time. */
    static Source sensors() {
        return new Source() {
            @Override
            public String read(int id) {
                return CarSensors.read(id);
            }
        };
    }

    /** P, R, N or D from the gear code as the car gives it (decimal or 0x text); anything else is unknown. */
    static Event.Gear gearOf(String text) {
        if (text == null) {
            return Event.Gear.UNKNOWN;
        }
        long code;
        try {
            code = Long.decode(text.trim());
        } catch (NumberFormatException e) {
            return Event.Gear.UNKNOWN;
        }
        if (code == GEAR_P) {
            return Event.Gear.P;
        } else if (code == GEAR_R) {
            return Event.Gear.R;
        } else if (code == GEAR_N) {
            return Event.Gear.N;
        } else if (code == GEAR_D) {
            return Event.Gear.D;
        }
        return Event.Gear.UNKNOWN;
    }

    /** "gate", "absent" or "error" for a failed read; null for a value. */
    private static String failure(String text) {
        if (text == null) {
            return "error";
        }
        if (text.startsWith("!")) {
            String why = text.substring(1);
            return why.equals("gate") || why.equals("absent") ? why : "error";
        }
        return null;
    }

    /** One fresh gear read, never the feed's last value: UNKNOWN when the read failed or the code is not P, R, N or D (DD3). */
    static Event.Gear readGear(Source source) {
        String text = source.read(GEAR);
        return failure(text) == null ? gearOf(text) : Event.Gear.UNKNOWN;
    }

    /** One fresh speed read in km/h; NaN when the read failed or gave no number (DD3). */
    static double readKmh(Source source) {
        String text = source.read(SPEED);
        if (failure(text) != null) {
            return Double.NaN;
        }
        try {
            double mps = Double.parseDouble(text.trim());
            return Double.isInfinite(mps) ? Double.NaN : mps * KMH_PER_MPS;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** The sink with every gear poll's answer also put in {@link HudShift}, for the Layout canvas's live gear (L1). */
    static Sink shifting(final Sink inner) {
        return shifting(inner, CarSpeed.shared(), new Anim.Clock() {
            @Override
            public long now() {
                return Anim.now();
            }
        });
    }

    /** As above, and every good speed also put in {@code speed} with its time from {@code clock}, for the regeneration estimate (power-bar D27b O2). */
    static Sink shifting(final Sink inner, final CarSpeed speed, final Anim.Clock clock) {
        return new Sink() {
            @Override
            public void onFix(Fix fix) {
                inner.onFix(fix);
            }

            @Override
            public void onCarSpeed(double kmh) {
                speed.set(kmh, clock.now());
                inner.onCarSpeed(kmh);
                SprintSession sprint = SprintSession.active();
                if (sprint != null) {
                    sprint.watch();
                }
            }

            @Override
            public void onGear(Event.Gear gear) {
                inner.onGear(gear);
            }

            @Override
            public void onGearRead(Event.Gear gear) {
                HudShift.shared().set(gear);
                inner.onGearRead(gear);
                SprintSession sprint = SprintSession.active();
                if (sprint != null) {
                    sprint.watch();
                }
            }

            @Override
            public void onCarStatus(String why) {
                inner.onCarStatus(why);
            }

            @Override
            public void onUnavailable() {
                inner.onUnavailable();
            }
        };
    }

    /** Takes the sink without starting the timers; the tests poll by hand. */
    void bind(Sink sink) {
        this.sink = sink;
    }

    void pollSpeed() {
        String text = source.read(SPEED);
        String why = failure(text);
        double mps = Double.NaN;
        if (why == null) {
            try {
                mps = Double.parseDouble(text.trim());
            } catch (NumberFormatException e) {
                mps = Double.NaN;
            }
            if (Double.isNaN(mps) || Double.isInfinite(mps)) {
                why = "error";
            }
        }
        sink.onCarStatus(why);
        if (why == null) {
            sink.onCarSpeed(mps * KMH_PER_MPS);
        }
    }

    String gearStatus() {
        return gearWhy;
    }

    void pollGear() {
        String text = source.read(GEAR);
        String why = failure(text);
        gearWhy = why;
        if (why != null) {
            sink.onGearRead(Event.Gear.UNKNOWN);
            return;
        }
        Event.Gear gear = gearOf(text);
        sink.onGearRead(gear);
        // An unknown code leaves the drive as the user started it (manual)
        if (gear != Event.Gear.UNKNOWN) {
            sink.onGear(gear);
        }
    }

    @Override
    public void start(Sink sink) {
        if (speedTimer != null) {
            return;
        }
        bind(shifting(sink));
        speedTimer = new Anim.Every(Theme.Timing.CAR_SPEED_POLL, new Runnable() {
            @Override
            public void run() {
                pollSpeed();
            }
        });
        gearTimer = new Anim.Every(Theme.Timing.CAR_GEAR_POLL, new Runnable() {
            @Override
            public void run() {
                pollGear();
            }
        });
        speedTimer.start();
        gearTimer.start();
    }

    @Override
    public void stop() {
        // The drive ends (Exit, the notification's Stop, sleep): the sprint ends with it (O30)
        SprintSession sprint = SprintSession.active();
        if (sprint != null) {
            sprint.teardown();
        }
        HudShift.shared().set(Event.Gear.UNKNOWN);
        CarSpeed.shared().clear();
        if (speedTimer != null) {
            speedTimer.stop();
            gearTimer.stop();
            speedTimer = null;
            gearTimer = null;
        }
    }
}
