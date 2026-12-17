package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * The sprint timer's life in this process (designer-02 section 7, SP12, SP17): the model {@link SprintRun}, its own sampler and every way it ends. Waiting
 * and the end states read nothing of their own: they watch {@link CarSpeed} and the drive's gear, which the drive's feed already reads, and no timer runs.
 * Only Armed, Lights and Running read the car, on one {@link Anim.Loop} at the sampling time chosen when it started. Every stop path ends that loop in the
 * same call. No Android types, no thread and no clock of its own: the clock, the speed source and the queue are handed in. Main thread only.
 */
final class SprintSession {
    interface Drive {
        boolean running();
    }

    /** The overlay's two ears (SP21.4): the session ended, and something it shows may have changed. Both run on the main thread, from inside the call that caused them. */
    interface Listener {
        void closed();

        void changed();
    }

    /** The stored sampling time as it is, whatever it holds; {@link #sampleMs} keeps it in range. */
    interface Setting {
        long sampling();
    }

    private static SprintSession shared;

    private final CarFeed.Source source;
    private final Anim.Clock clock;
    private final CarSpeed speed;
    private final HudShift shift;
    private final Drive drive;
    private final Anim.Poster poster;
    private final Setting setting;
    private final List<String> faults = new ArrayList<>();

    private SprintRun run;
    private boolean open;
    private int splitMode;
    private Anim.Loop loop;
    private long intervalMs;
    private Anim.Once closer;
    private boolean fed;
    private long fedAt;
    private boolean haveGear;
    private long gearAt;
    private boolean ended;
    private long endedMs;
    private boolean still;
    private long stillMs;
    private Listener listener;
    /** True while the panel is hidden for one of our screens: Waiting reads nothing and does not arm. */
    private boolean held;
    /** The Simulated run (V24, V25): its own source, speed and gear, never CarSpeed.shared(); null for a real run. */
    private SprintSim sim;
    private CarSpeed simSpeed;
    private HudShift simShift;
    private Anim.Loop simLoop;
    /** When the reads began to fail while armed (SP18), and whether they are failing now. */
    private long failSince;
    private boolean failing;

    SprintSession(CarFeed.Source source, Anim.Clock clock, CarSpeed speed, HudShift shift, Drive drive, Anim.Poster poster, Setting setting) {
        this.source = source;
        this.clock = clock;
        this.speed = speed;
        this.shift = shift;
        this.drive = drive;
        this.poster = poster;
        this.setting = setting;
    }

    /** The one session of this process, made when the sprint is first opened. */
    static synchronized SprintSession shared() {
        if (shared == null) {
            shared = new SprintSession(CarFeed.sensors(), Anim::now, CarSpeed.shared(), HudShift.shared(), DriveService::running, Anim.poster(), new Setting() {
                @Override
                public long sampling() {
                    return Theme.SPRINT_SAMPLE_DEFAULT_MS;
                }
            });
        }
        return shared;
    }

    /** The session if the sprint was ever opened, else null: the hooks of the drive and the quick button use this, so they make nothing. */
    static synchronized SprintSession active() {
        return shared;
    }

    /** The screen went off: the sprint, if it was ever opened, ends (the hook of {@link OpenStart#onSleep}). */
    static void sleeping() {
        SprintSession s = active();
        if (s != null) {
            s.screenOff();
        }
    }

    /** For a test: the session the hooks reach (null for none). */
    static synchronized void install(SprintSession s) {
        shared = s;
    }

    /** The stored sampling time kept inside its range (SP16, F5). */
    static long sampleMs(long stored) {
        return Math.max(Theme.SPRINT_SAMPLE_MIN_MS, Math.min(Theme.SPRINT_SAMPLE_MAX_MS, stored));
    }

    SprintRun run() {
        return run;
    }

    /** The panel is hidden (true) or shown again (false) for our own screens (SP23a). */
    void hold(boolean on) {
        held = on;
        if (run != null) {
            run.hold(on);
            if (on) {
                // a hidden panel is never armed (SP23a, S14)
                run.disarm();
            }
        }
        if (!on) {
            watch();
        }
    }

    /** The one listener (null for none): the overlay. */
    void listen(Listener l) {
        listener = l;
    }

    /** True from {@link #open} until the overlay goes. */
    boolean isOpen() {
        return open;
    }

    /** The sampling time of the sampler now running, or the last one. */
    long intervalMs() {
        return intervalMs;
    }

    /** Read faults, newest last: a read that threw counts as a failed read and is kept here. */
    List<String> faults() {
        return faults;
    }

    /** The word for the card: the state's own, or that the drive must run first (SP17.6). */
    String word(long now) {
        if (run == null) {
            return "";
        }
        if (run.state() == SprintRun.WAITING && !drive.running()) {
            return "Start the drive first";
        }
        return run.word(now);
    }

    /** Arm: opens the sprint in Waiting. A second call while open changes nothing: one window, one sampler (SP12.5). */
    void open(SprintMeasure measure, int splitMode) {
        open(measure, splitMode, false);
    }

    /** As above; {@code simulated} (developer mode only, the caller's rule) runs it on a made-up speed curve that only this session sees (SP21.2). */
    void open(SprintMeasure measure, int splitMode, boolean simulated) {
        if (open) {
            return;
        }
        run = new SprintRun(measure, splitMode);
        this.splitMode = splitMode;
        held = false;
        run.hold(false);
        sim = simulated ? new SprintSim(clock) : null;
        simSpeed = simulated ? new CarSpeed() : null;
        simShift = simulated ? new HudShift() : null;
        open = true;
        fed = false;
        haveGear = false;
        ended = false;
        failing = false;
        startSim();
        watch();
    }

    /** False for a Simulated run: step 6 never stores what it measured. */
    boolean storable() {
        return sim == null;
    }

    /** True for a Simulated run: the panel says so and step 6 never stores it. */
    boolean simulated() {
        return sim != null;
    }

    private CarSpeed speedNow() {
        return sim != null ? simSpeed : speed;
    }

    private HudShift shiftNow() {
        return sim != null ? simShift : shift;
    }

    private CarFeed.Source sourceNow() {
        return sim != null ? sim : source;
    }

    /** The made-up car's own feed: one speed and the gear D every drive poll, only while the run is open, standing in for the drive's feed. */
    private void startSim() {
        if (sim == null) {
            return;
        }
        simLoop = new Anim.Loop(new Anim.Delay() {
            @Override
            public long ms() {
                return Theme.CAR_SPEED_POLL_MS;
            }
        }, new Runnable() {
            @Override
            public void run() {
                long now = clock.now();
                simSpeed.set(SprintSim.kmhAt(now - sim.startedAt()), now);
                simShift.set(Event.Gear.D);
                watch();
            }
        }, poster);
        simLoop.start();
    }

    /** What the drive's feed tells after each speed and gear read (the hook in {@link CarFeed}): Waiting and the end states look at CarSpeed; nothing is read. */
    void watch() {
        look();
        changed();
    }

    private void look() {
        if (!open || run == null) {
            return;
        }
        int state = run.state();
        if (state == SprintRun.DONE || state == SprintRun.STOPPED) {
            endWatch();
            return;
        }
        if (run.fastSampling() || !drive.running()) {
            return;
        }
        if (held && state == SprintRun.WAITING) {
            // a hidden panel never arms (SP23a): no read of Waiting, so no standstill is counted until it shows again
            return;
        }
        long now = clock.now();
        CarSpeed speed = speedNow();
        if (!speed.has() || now - speed.at() >= Theme.SPRINT_FAIL_MS) {
            run.failedRead(now);
            return;
        }
        long at = speed.at();
        run.gear(at, gearOf(shiftNow().gear()));
        haveGear = true;
        gearAt = at;
        if (!fed || at != fedAt) {
            fed = true;
            fedAt = at;
            run.read(at, speed.kmh());
        }
        sync(now);
    }

    /** Again (O36): a finished or stopped run is replaced by a new one for the same measure, and the close timer is off; Waiting arms it as at the start. */
    void again() {
        if (!open || run == null || run.state() != SprintRun.DONE && run.state() != SprintRun.STOPPED) {
            return;
        }
        run = new SprintRun(run.measure(), splitMode);
        run.hold(held);
        ended = false;
        still = false;
        fed = false;
        if (closer != null) {
            closer.stop();
            closer = null;
        }
        watch();
    }

    /** The close button (O12, O13): nothing is stored, a finished result stays. */
    void close() {
        if (run != null) {
            run.close();
        }
        finish();
    }

    /** The screen went off (O29, F14), also with the developer keep switch on. */
    void screenOff() {
        end(SprintRun.PAGE_LEFT);
    }

    /** Hide everything (O31): the run stops and showing again does not bring the overlay back. */
    void hide() {
        end(SprintRun.PAGE_LEFT);
    }

    /** Exit, the notification's Stop and the drive ending (O30, F15). */
    void teardown() {
        end(SprintRun.DRIVE_ENDED);
    }

    /** One of our own screens came to the front (O32, O33): an armed sprint is disarmed (SP23), a run in progress goes on. */
    void ownScreenFront() {
        if (!open || run == null) {
            return;
        }
        int state = run.state();
        if (state == SprintRun.ARMED || state == SprintRun.LIGHTS || state == SprintRun.RESTING) {
            // disarmed, not closed: the panel is only hidden while our screen is in front (SP23)
            run.disarm();
            sync(clock.now());
            changed();
        }
    }

    // ---- inside

    private void end(int why) {
        if (run != null) {
            int state = run.state();
            if (state == SprintRun.RUNNING || state == SprintRun.LIGHTS) {
                run.discard(why);
            } else if (state != SprintRun.DONE && state != SprintRun.STOPPED) {
                run.close();
            }
        }
        finish();
    }

    /** The overlay is gone: no sampler, no close timer, in the same call. */
    private void finish() {
        boolean was = open;
        open = false;
        stopSampler();
        if (simLoop != null) {
            simLoop.stop();
            simLoop = null;
        }
        if (closer != null) {
            closer.stop();
        }
        if (was && listener != null) {
            listener.closed();
        }
    }

    private void changed() {
        if (open && listener != null) {
            listener.changed();
        }
    }

    private static int gearOf(Event.Gear g) {
        if (g == Event.Gear.D) {
            return SprintRun.GEAR_D;
        }
        return g == Event.Gear.UNKNOWN ? SprintRun.GEAR_UNKNOWN : SprintRun.GEAR_OTHER;
    }

    /** The sampler follows the state; an end state starts the close rule. Called after every input. */
    private void sync(long now) {
        if (!open) {
            return;
        }
        if (run.fastSampling()) {
            startSampler();
        } else {
            stopSampler();
        }
        int state = run.state();
        if ((state == SprintRun.DONE || state == SprintRun.STOPPED) && !ended) {
            ended = true;
            endedMs = now;
            still = false;
            if (closer != null) {
                closer.stop();
                closer = null;
            }
            endWatch();
        }
    }

    private void startSampler() {
        if (loop != null) {
            return;
        }
        intervalMs = sampleMs(setting.sampling());
        failing = false;
        loop = new Anim.Loop(new Anim.Delay() {
            @Override
            public long ms() {
                return intervalMs;
            }
        }, new Runnable() {
            @Override
            public void run() {
                sample();
            }
        }, poster);
        loop.start();
    }

    private void stopSampler() {
        if (loop != null) {
            loop.stop();
            loop = null;
        }
    }

    /** One sprint read: stamped after it returns (SP17.7); a read that threw is a failed read. */
    private void sample() {
        Anim.Loop mine = loop;
        if (mine == null) {
            return;
        }
        double kmh;
        try {
            kmh = CarFeed.readKmh(sourceNow());
        } catch (RuntimeException e) {
            faults.add(String.valueOf(e));
            if (faults.size() > Theme.SPRINT_FAULT_KEEP) {
                faults.remove(0);
            }
            kmh = Double.NaN;
        }
        long now = clock.now();
        if (loop != mine) {
            return;
        }
        if (!haveGear || now - gearAt >= Theme.CAR_GEAR_POLL_MS) {
            haveGear = true;
            gearAt = now;
            run.gear(now, gearOf(shiftNow().gear()));
        }
        if (Double.isNaN(kmh)) {
            run.failedRead(now);
            if (!failing) {
                failing = true;
                failSince = now;
            }
            // SP18: half a second of failed reads while armed is Waiting with "Speed lost"; the sampler stops with the state, not after five minutes
            if (now - failSince >= Theme.SPRINT_FAIL_MS) {
                run.speedLost(now);
            }
        } else {
            failing = false;
            run.read(now, Math.max(0, kmh));
        }
        sync(now);
        changed();
    }

    /** Close by itself (SP10): this long after the result or the stop, or after the car stands still if that is later. */
    private void endWatch() {
        long now = clock.now();
        if (!ended) {
            sync(now);
            return;
        }
        CarSpeed speed = speedNow();
        boolean fresh = speed.has() && now - speed.at() < Theme.SPRINT_FAIL_MS;
        boolean standing = fresh && speed.kmh() == 0;
        boolean changed = false;
        if (standing && !still) {
            still = true;
            stillMs = Math.max(endedMs, speed.at());
            changed = true;
        } else if (fresh && !standing && still) {
            still = false;
            changed = true;
        }
        if (closer == null) {
            closer = new Anim.Once(new Anim.Delay() {
                @Override
                public long ms() {
                    return Math.max(0, deadline() - clock.now());
                }
            }, new Runnable() {
                @Override
                public void run() {
                    close();
                }
            }, poster);
            changed = true;
        }
        if (changed) {
            closer.start();
        }
    }

    private long deadline() {
        return (still ? stillMs : endedMs) + Theme.SPRINT_CLOSE_MS;
    }
}
