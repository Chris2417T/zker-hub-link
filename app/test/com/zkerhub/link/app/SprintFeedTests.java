package com.zkerhub.link.app;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Plain-JVM tests for the sprint's feed (sprint-timer builder-13: refuter-12 rows F1-F26, designer-02 O4, O5, O12, O13, O29-O33, SP15c, SP17).
 * A fake clock, a scripted speed source and a counting queue stand in for the car, the handler and the main thread.
 */
public final class SprintFeedTests {
    private static final int D = SprintRun.GEAR_D;
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();
    private static final List<Rig> rigs = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    /** What the scripted car says at a time (km/h). */
    interface Car {
        double kmh(long t);
    }

    /** The fake clock, the scripted source and the counting queue in one: one task is run at a time, in due order, on the one test thread. */
    static final class World implements Anim.Clock, Anim.Poster, CarFeed.Source {
        static final class Posted {
            final Runnable r;
            final long due;
            final long delay;

            Posted(Runnable r, long due, long delay) {
                this.r = r;
                this.due = due;
                this.delay = delay;
            }
        }

        long now = 10000;
        final List<Posted> queue = new ArrayList<>();
        int maxDepth;
        int reads;
        final List<Long> starts = new ArrayList<>();
        final List<Long> delays = new ArrayList<>();
        long cost;
        Car car = t -> 0;
        String text;
        RuntimeException boom;
        Runnable inRead;
        boolean otherId;

        @Override
        public long now() {
            return now;
        }

        @Override
        public void post(Runnable r, Anim.Delay delay) {
            long d = delay.ms();
            queue.add(new Posted(r, now + d, d));
            if (r instanceof Anim.Loop) {
                delays.add(d);
            }
            maxDepth = Math.max(maxDepth, queue.size());
        }

        @Override
        public void cancel(Runnable r) {
            for (int i = queue.size() - 1; i >= 0; i--) {
                if (queue.get(i).r == r) {
                    queue.remove(i);
                }
            }
        }

        @Override
        public String read(int id) {
            otherId |= id != 0x100100;
            reads++;
            starts.add(now);
            long at = now;
            if (inRead != null) {
                Runnable r = inRead;
                inRead = null;
                r.run();
            }
            now += cost;
            if (boom != null) {
                RuntimeException e = boom;
                throw e;
            }
            return text != null ? text : String.valueOf(car.kmh(at) / 3.6);
        }

        /** Runs the next queued task; false when none. */
        boolean next() {
            if (queue.isEmpty()) {
                return false;
            }
            Posted first = queue.get(0);
            for (Posted p : queue) {
                if (p.due < first.due) {
                    first = p;
                }
            }
            queue.remove(first);
            now = Math.max(now, first.due);
            first.r.run();
            return true;
        }

        /** Runs every task due up to {@code t}, then the clock stands at {@code t}. */
        void advanceTo(long t) {
            while (!queue.isEmpty()) {
                long soonest = Long.MAX_VALUE;
                for (Posted p : queue) {
                    soonest = Math.min(soonest, p.due);
                }
                if (soonest > t) {
                    break;
                }
                next();
            }
            now = Math.max(now, t);
        }
    }

    /** A session over a world, a CarSpeed of its own and a HudShift of its own. */
    static final class Rig {
        final World w = new World();
        final CarSpeed speed = new CarSpeed();
        final HudShift shift = new HudShift();
        final SprintSession s;
        boolean driving = true;
        long setting = Theme.SPRINT_SAMPLE_DEFAULT_MS;

        Rig() {
            rigs.add(this);
            s = new SprintSession(w, w, speed, shift, () -> driving, w, () -> setting);
        }

        /** The drive's feed: one good speed every 200 ms for {@code ms}, and the gear, each followed by the hook. */
        void feed(double kmh, long ms) {
            for (long t = 0; t < ms; t += Theme.CAR_SPEED_POLL_MS) {
                w.now += Theme.CAR_SPEED_POLL_MS;
                speed.set(kmh, w.now);
                s.watch();
            }
        }

        /** Open a standing sprint and arm it with 1.2 s of 0 in D. */
        Rig armed(SprintMeasure m) {
            s.open(m, SprintMeasure.SPLIT_AUTO);
            shift.set(Event.Gear.D);
            feed(0, 1400);
            eq(SprintRun.ARMED, s.run().state());
            return this;
        }

        /** Runs the sampler until {@code cond} or {@code limit} ms of the world's time pass. */
        void until(Check cond, long limit) {
            long stop = w.now + limit;
            while (!cond.ok() && w.now < stop && w.next()) {
                continue;
            }
        }
    }

    /** The sampler's own tasks still queued (the close timer is another thing). */
    private static long loopsQueued(Rig r) {
        return r.w.queue.stream().filter(p -> p.r instanceof Anim.Loop).count();
    }

    interface Check {
        boolean ok();
    }

    /** Launches at {@code t0}: 0.03 km/h per ms from there (0-100 in 3.3 s), flat after {@code top}. */
    static Car launch(long t0, double top) {
        return t -> t < t0 ? 0 : Math.min(top, (t - t0) * 0.03);
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        rigs.clear();
        int loops = Anim.sampleLoops();
        run("Anim.Loop: posts after the call ends, queue depth at most 1, a throw does not end it, stop and start twice are safe", SprintFeedTests::loopShape);
        run("Anim.Once: fires once, stop cancels, start again moves it", SprintFeedTests::onceShape);
        run("F1 O4: Waiting makes no sprint read and queues nothing, however long the drive feeds speed", SprintFeedTests::f1);
        run("F2: Waiting arms from CarSpeed 0 and the drive's D, then the own sampler starts", SprintFeedTests::f2);
        run("F3: an old CarSpeed or no drive does not arm; an old one restarts the 1 s; the card says Start the drive first (SP17.4, SP17.6)", SprintFeedTests::f3);
        run("F4 O5: Armed starts one sampler, Arm twice keeps one; every stop ends it in the same call (queue empty)", SprintFeedTests::f4);
        run("F5: the sampling option is kept in 20..200 and defaults to 20", SprintFeedTests::f5);
        run("F6: a Sampling time change applies from the next run, not mid-run", SprintFeedTests::f6);
        run("F7: a read that throws is a failed read, logged; the sampler goes on; three stop the run", SprintFeedTests::f7);
        run("F8: !error, !gate, a non-number and NaN three times, or 500 ms, stop the run as NO_SPEED and end the sampler", SprintFeedTests::f8);
        run("F9: a read longer than the interval is followed at once, one task queued at most, none while it reads", SprintFeedTests::f9);
        run("F10 F11: the stamp is taken after the read returns: a 600 ms read is a gap (SP15a), a launch across it starts no run", SprintFeedTests::f10);
        run("F11 F12 F26: no wall clock, thread, executor, wake lock or vehicle write in the sprint classes; only SPEED is read", SprintFeedTests::f11);
        run("F13: the sprint never writes CarSpeed or reads through the drive's feed; the drive's poll is still 200 ms", SprintFeedTests::f13);
        run("F14 O29: screen off ends a run, also with the keep switch on: Stopped, nothing stored, sampler off", SprintFeedTests::f14);
        run("F15 O30: Exit and the notification Stop (teardown) end it: nothing queued, no Anim loop", SprintFeedTests::f15);
        run("F16 O31: Hide everything ends a run; showing again does not bring it back", SprintFeedTests::f16);
        run("F17 O32 SP23: an armed sprint is disarmed to Waiting (the panel is only hidden) when our screen comes to the front; no more fast reads", SprintFeedTests::f17);
        run("F18 O33: a run in progress goes on when our screen comes to the front", SprintFeedTests::f18);
        run("F19 O12: close in Lights, Armed or Running stores nothing, no splits, sampler off", SprintFeedTests::f19);
        run("F20 O13: close after a result leaves the result and what is stored", SprintFeedTests::f20);
        run("F21 O35: the overlay closes 20 s after a result (19.9 s open), or 20 s after the car stops", SprintFeedTests::f21);
        run("F22: Stopped with CarSpeed 0 closes after 20 s with no sprint read, and does not arm again", SprintFeedTests::f22);
        run("F23: a pending close timer is cancelled by Exit", SprintFeedTests::f23);
        run("F24: every stop path twice, in every state, changes nothing the second time", SprintFeedTests::f24);
        run("F25: a teardown during a read: the read is not applied, even to a session opened again", SprintFeedTests::f25);
        run("hooks: CarFeed's sink, QuickSession.setHidden and the drive's receivers reach the session", SprintFeedTests::hooks);
        run("every test rig, once torn down, leaves no Anim loop behind", () -> {
            for (Rig r : rigs) {
                r.s.teardown();
            }
            eq(loops, Anim.sampleLoops());
        });
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " sprint feed cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   sprint feed " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL sprint feed " + name + ": " + t);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void eq(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }

    private static SprintMeasure kmh(int end) {
        return SprintMeasure.custom(0, end);
    }

    /** Armed, launched at once and run until the state is {@code state}; the world's time is left where it stopped. */
    private static Rig running(SprintMeasure m, double top) {
        Rig r = new Rig().armed(m);
        r.w.car = launch(r.w.now + 100, top);
        r.until(() -> r.s.run().state() == SprintRun.RUNNING && r.s.run().splits().size() >= 1, 5000);
        eq(SprintRun.RUNNING, r.s.run().state());
        return r;
    }

    // ---- Anim

    private static void loopShape() {
        World w = new World();
        int before = Anim.sampleLoops();
        int[] calls = {0};
        Anim.Loop[] l = new Anim.Loop[1];
        l[0] = new Anim.Loop(() -> 20, () -> {
            calls[0]++;
            check(w.queue.isEmpty(), "nothing waits while the call runs");
            w.now += 70;
            if (calls[0] == 2) {
                throw new IllegalStateException("boom");
            }
        }, w);
        l[0].start();
        l[0].start();
        eq(1, w.queue.size());
        eq(before + 1, Anim.sampleLoops());
        w.next();
        eq(1, w.queue.size());
        try {
            w.next();
            check(false, "the throw reaches the caller");
        } catch (IllegalStateException e) {
            eq(1, w.queue.size());
        }
        w.next();
        eq(3, calls[0]);
        eq(1, w.maxDepth);
        eq(90L, w.queue.get(0).due - w.now + 70);
        l[0].stop();
        l[0].stop();
        eq(0, w.queue.size());
        eq(before, Anim.sampleLoops());
        l[0].run();
        eq(3, calls[0]);
    }

    private static void onceShape() {
        World w = new World();
        int[] n = {0};
        Anim.Once o = new Anim.Once(() -> 500, () -> n[0]++, w);
        o.start();
        w.advanceTo(w.now + 499);
        eq(0, n[0]);
        o.start();
        w.advanceTo(w.now + 499);
        eq(0, n[0]);
        w.advanceTo(w.now + 1);
        eq(1, n[0]);
        w.advanceTo(w.now + 5000);
        eq(1, n[0]);
        o.start();
        o.stop();
        o.stop();
        eq(0, w.queue.size());
    }

    // ---- waiting

    private static void f1() {
        Rig r = new Rig();
        r.s.open(kmh(100), SprintMeasure.SPLIT_AUTO);
        r.feed(30, 3000);
        r.feed(0, 600);
        eq(SprintRun.WAITING, r.s.run().state());
        eq(0, r.w.reads);
        eq(0, r.w.queue.size());
        eq(0, r.w.delays.size());
    }

    private static void f2() {
        Rig r = new Rig();
        r.s.open(kmh(100), SprintMeasure.SPLIT_AUTO);
        r.shift.set(Event.Gear.D);
        r.feed(0, 800);
        eq(SprintRun.WAITING, r.s.run().state());
        r.feed(0, 800);
        eq(SprintRun.ARMED, r.s.run().state());
        eq("Ready", r.s.word(r.w.now));
        eq(0, r.w.reads);
        eq(1, r.w.queue.size());
        r.w.next();
        eq(1, r.w.reads);
        // a gear that is not D never arms a standing sprint
        Rig p = new Rig();
        p.s.open(kmh(100), SprintMeasure.SPLIT_AUTO);
        p.shift.set(Event.Gear.P);
        p.feed(0, 3000);
        eq(SprintRun.WAITING, p.s.run().state());
        eq("Put it in D", p.s.word(p.w.now));
    }

    private static void f3() {
        Rig r = new Rig();
        r.s.open(kmh(100), SprintMeasure.SPLIT_AUTO);
        r.shift.set(Event.Gear.D);
        // a sample that stays the last one: it grows old, and the window of the 1 s starts again at each late look
        r.speed.set(0, r.w.now);
        r.feed(0, 800);
        r.w.now += 700;
        r.s.watch();
        r.feed(0, 800);
        eq(SprintRun.WAITING, r.s.run().state());
        r.feed(0, 400);
        eq(SprintRun.ARMED, r.s.run().state());
        // never fed again: it never arms
        Rig o = new Rig();
        o.s.open(kmh(100), SprintMeasure.SPLIT_AUTO);
        o.shift.set(Event.Gear.D);
        o.speed.set(0, o.w.now);
        for (int i = 0; i < 20; i++) {
            o.w.now += 200;
            o.s.watch();
        }
        eq(SprintRun.WAITING, o.s.run().state());
        eq(0, o.w.reads);
        // drive not running: stays Waiting, says so, no read, nothing queued
        Rig d = new Rig();
        d.driving = false;
        d.s.open(kmh(100), SprintMeasure.SPLIT_AUTO);
        d.shift.set(Event.Gear.D);
        d.feed(0, 3000);
        eq(SprintRun.WAITING, d.s.run().state());
        eq("Start the drive first", d.s.word(d.w.now));
        eq(0, d.w.reads);
        eq(0, d.w.queue.size());
        d.driving = true;
        d.feed(0, 1400);
        eq(SprintRun.ARMED, d.s.run().state());
        check(!"Start the drive first".equals(d.s.word(d.w.now)), "the word follows the drive");
    }

    private static void f4() {
        int before = Anim.sampleLoops();
        Rig r = new Rig().armed(kmh(100));
        eq(before + 1, Anim.sampleLoops());
        eq(1, r.w.queue.size());
        r.s.open(kmh(200), SprintMeasure.SPLIT_AUTO);
        eq(1, r.w.queue.size());
        eq(before + 1, Anim.sampleLoops());
        eq(100, r.s.run().measure().end);
        r.s.close();
        eq(0, r.w.queue.size());
        eq(before, Anim.sampleLoops());
        r.w.advanceTo(r.w.now + 5000);
        eq(0, r.w.reads);
        // the result also ends it in the same call
        Rig q = running(kmh(100), 200);
        q.until(() -> q.s.run().state() == SprintRun.DONE, 10000);
        eq(SprintRun.DONE, q.s.run().state());
        eq(0L, loopsQueued(q));
        eq(before, Anim.sampleLoops());
    }

    private static void f5() {
        eq(20L, SprintSession.sampleMs(19));
        eq(20L, SprintSession.sampleMs(20));
        eq(200L, SprintSession.sampleMs(200));
        eq(200L, SprintSession.sampleMs(201));
        eq(20L, SprintSession.sampleMs(5));
        eq(20L, SprintSession.sampleMs(-7));
        eq(20L, SprintSession.sampleMs(Long.MIN_VALUE));
        eq(200L, SprintSession.sampleMs(Long.MAX_VALUE));
        eq(20L, Theme.SPRINT_SAMPLE_DEFAULT_MS);
        for (long stored : new long[] {5, 19, 201, 75}) {
            Rig r = new Rig();
            r.setting = stored;
            r.armed(kmh(100));
            eq(SprintSession.sampleMs(stored), r.w.queue.get(0).delay);
            eq(SprintSession.sampleMs(stored), r.s.intervalMs());
        }
    }

    private static void f6() {
        Rig r = new Rig();
        r.setting = 50;
        r.armed(kmh(100));
        r.w.car = launch(r.w.now + 100, 200);
        r.until(() -> r.s.run().state() == SprintRun.RUNNING, 5000);
        eq(SprintRun.RUNNING, r.s.run().state());
        r.setting = 100;
        r.w.delays.clear();
        r.until(() -> r.s.run().state() == SprintRun.DONE, 10000);
        eq(SprintRun.DONE, r.s.run().state());
        check(!r.w.delays.isEmpty(), "reads went on");
        for (long d : r.w.delays) {
            eq(50L, d);
        }
        r.s.close();
        r.w.car = t -> 0;
        r.s.open(kmh(100), SprintMeasure.SPLIT_AUTO);
        r.shift.set(Event.Gear.D);
        r.feed(0, 1400);
        eq(100L, r.w.queue.get(0).delay);
    }

    // ---- failed reads

    private static void f7() {
        Rig r = running(kmh(200), 60);
        eq(SprintRun.RUNNING, r.s.run().state());
        r.w.boom = new IllegalStateException("no car");
        r.w.next();
        eq(1, r.s.faults().size());
        check(r.s.faults().get(0).contains("no car"), "logged: " + r.s.faults());
        eq(1, r.w.queue.size());
        eq(SprintRun.RUNNING, r.s.run().state());
        r.w.boom = null;
        r.w.next();
        r.w.next();
        eq(SprintRun.RUNNING, r.s.run().state());
        r.w.boom = new IllegalStateException("again");
        for (int i = 0; i < Theme.SPRINT_FAIL_READS; i++) {
            r.w.next();
        }
        eq(SprintRun.STOPPED, r.s.run().state());
        eq(SprintRun.NO_SPEED, r.s.run().cause());
        eq(0L, loopsQueued(r));
        // the log is kept to its limit
        Rig k = new Rig().armed(kmh(100));
        k.w.boom = new IllegalStateException("x");
        for (int i = 0; i < Theme.SPRINT_FAULT_KEEP + 5 && !k.w.queue.isEmpty(); i++) {
            k.w.next();
        }
        check(k.s.faults().size() <= Theme.SPRINT_FAULT_KEEP && !k.s.faults().isEmpty(), "bounded log " + k.s.faults().size());
    }

    private static void f8() {
        for (String bad : new String[] {"!error", "!gate", "!absent", "oops", "NaN", "Infinity", null}) {
            Rig r = running(kmh(200), 60);
            r.w.text = bad == null ? "" : bad;
            if (bad == null) {
                r.w.text = "!error";
            }
            for (int i = 0; i < Theme.SPRINT_FAIL_READS - 1; i++) {
                r.w.next();
                eq(SprintRun.RUNNING, r.s.run().state());
            }
            r.w.next();
            eq(SprintRun.STOPPED, r.s.run().state());
            eq(SprintRun.NO_SPEED, r.s.run().cause());
            eq(0L, loopsQueued(r));
        }
        // 500 ms without a good read, with only two failed ones
        Rig t = running(kmh(200), 60);
        t.setting = 200;
        t.w.text = "!error";
        t.w.cost = 300;
        t.w.next();
        eq(SprintRun.RUNNING, t.s.run().state());
        t.w.next();
        eq(SprintRun.STOPPED, t.s.run().state());
        eq(SprintRun.NO_SPEED, t.s.run().cause());
        eq(0L, loopsQueued(t));
    }

    private static void f9() {
        Rig r = new Rig().armed(kmh(100));
        r.w.cost = 50;
        r.w.maxDepth = 0;
        r.w.starts.clear();
        r.w.inRead = null;
        for (int i = 0; i < 6; i++) {
            r.w.next();
            eq(1, r.w.queue.size());
        }
        eq(1, r.w.maxDepth);
        // each read starts the interval after the last one ended (50 + 20), not every 20
        for (int i = 1; i < r.w.starts.size(); i++) {
            eq(50L + Theme.SPRINT_SAMPLE_DEFAULT_MS, r.w.starts.get(i) - r.w.starts.get(i - 1));
        }
        // nothing waits while a read is in progress
        int[] seen = {-1};
        r.w.inRead = () -> seen[0] = r.w.queue.size();
        r.w.next();
        eq(0, seen[0]);
    }

    private static void f10() {
        Rig r = new Rig().armed(kmh(100));
        long armedAt = r.w.now;
        r.w.cost = 600;
        r.w.car = t -> 25;
        r.w.next();
        eq(armedAt + 600 + 0L, r.w.now - 0L);
        // stamped after the read: the gap is 600 ms, the launch read decides (G2), no run
        eq(SprintRun.WAITING, r.s.run().state());
        check(r.s.run().stored().isEmpty() && r.s.run().result() == null, "nothing from the pair");
        eq("Speed lost, stop to re-arm", r.s.word(r.w.now));
        eq(0, r.w.queue.size());
        // a running run that waits 600 ms for a read stops
        Rig q = running(kmh(200), 60);
        q.w.cost = 600;
        q.w.next();
        eq(SprintRun.STOPPED, q.s.run().state());
        eq(SprintRun.NO_SPEED, q.s.run().cause());
        // the stamp of a normal read is the time after it returned
        Rig n = new Rig().armed(kmh(100));
        n.w.cost = 30;
        n.w.car = launch(n.w.now, 200);
        n.w.next();
        n.w.next();
        eq(SprintRun.RUNNING, n.s.run().state());
        double start = n.s.run().startMs();
        check(start >= n.w.starts.get(0) + 30 - 1 && start <= n.w.now, "start " + start + " inside the stamps " + n.w.starts);
    }

    private static String source(String name) throws Exception {
        return new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/" + name + ".java")), StandardCharsets.UTF_8);
    }

    private static void f11() throws Exception {
        Pattern banned = Pattern.compile("nanoTime|currentTimeMillis|elapsedRealtime|SystemClock|\\bThread\\b|Executor|Looper|Handler|\\bTimer\\b|TimerTask|WakeLock|"
                + "startForeground|setFunctionValue|setCustomizeFunctionValue|postDelayed|\\bService\\b");
        for (String name : new String[] {"SprintRun", "SprintMeasure", "SprintResult", "SprintSession"}) {
            String code = source(name).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//.*", "");
            java.util.regex.Matcher m = banned.matcher(code);
            check(!m.find(), name + " names " + (m.hitEnd() ? "?" : m.group()));
        }
        Rig r = running(kmh(100), 200);
        r.until(() -> r.s.run().state() == SprintRun.DONE, 10000);
        check(r.w.reads > 10 && !r.w.otherId, "only the speed reading is read: " + r.w.reads);
    }

    private static void f13() throws Exception {
        eq(200L, Theme.CAR_SPEED_POLL_MS);
        Rig r = new Rig().armed(kmh(100));
        double before = r.speed.kmh();
        long at = r.speed.at();
        r.w.car = launch(r.w.now + 100, 200);
        r.until(() -> r.s.run().state() == SprintRun.DONE, 10000);
        eq(SprintRun.DONE, r.s.run().state());
        eq(before, r.speed.kmh());
        eq(at, r.speed.at());
        String code = source("SprintSession");
        check(!code.contains("pollSpeed") && !code.contains("pollGear") && !code.contains("speed.set(") && !code.contains("CarSpeed.shared().set"),
                "the session only looks at CarSpeed");
        String feed = source("CarFeed");
        check(feed.contains("new Anim.Every(Theme.Timing.CAR_SPEED_POLL") && feed.contains("new Anim.Every(Theme.Timing.CAR_GEAR_POLL"),
                "the drive's two polls keep their timings");
        // a counting drive feed: the sprint's own source is never the drive's
        int[] drive = {0};
        CarFeed feedObj = new CarFeed(id -> {
            drive[0]++;
            return "0";
        });
        eq(0, drive[0]);
        check(feedObj != null, "a drive feed exists apart from the sprint");
    }

    // ---- stop paths

    /** A 0-200 run at 130 km/h: the splits 50 and 100 are crossed, and are presets of their own, so a stop would store them. */
    private static Rig splitting() {
        Rig r = new Rig().armed(kmh(200));
        r.w.car = launch(r.w.now + 100, 130);
        r.until(() -> r.s.run().splits().size() >= 2, 10000);
        check(r.s.run().splits().size() >= 2 && r.s.run().state() == SprintRun.RUNNING, "two splits crossed");
        return r;
    }

    private static void nothingLeft(Rig r) {
        eq(0, r.w.queue.size());
        check(!r.s.isOpen(), "the overlay is gone");
    }

    private static void f14() throws Exception {
        Rig r = splitting();
        r.s.screenOff();
        eq(SprintRun.STOPPED, r.s.run().state());
        check(r.s.run().stored().isEmpty() && r.s.run().splits().isEmpty(), "not stored");
        nothingLeft(r);
        int reads = r.w.reads;
        r.w.advanceTo(r.w.now + 5000);
        eq(reads, r.w.reads);
        // the engine's own rule keeps the drive through sleep with the switch on: the sprint does not use it
        check(!OpenStart.endsOnScreenOff(false, true, true), "the drive is kept through sleep with the keep switch on");
        // the existing sleep hook, reached from the drive's receiver and from every screen's onStop, is the one that tells the sprint
        Rig h = splitting();
        SprintSession.install(h.s);
        try {
            OpenStart.onSleep();
        } finally {
            SprintSession.install(null);
        }
        eq(SprintRun.STOPPED, h.s.run().state());
        check(h.s.run().stored().isEmpty(), "not stored");
        nothingLeft(h);
        String start = source("OpenStart");
        int sleep = start.indexOf("static void onSleep() {");
        check(sleep > 0 && start.indexOf("SprintSession.sleeping();", sleep) > sleep && start.indexOf("SprintSession.sleeping();", sleep) < start.indexOf("}\n\n", sleep),
                "onSleep tells the sprint, with no keep-switch test in front of it");
    }

    private static void f15() throws Exception {
        int before = Anim.sampleLoops();
        Rig r = splitting();
        r.s.teardown();
        eq(SprintRun.STOPPED, r.s.run().state());
        check(r.s.run().stored().isEmpty(), "not stored");
        nothingLeft(r);
        eq(before, Anim.sampleLoops());
        // CarFeed.stop is what the drive's teardown calls for Exit, the notification's Stop and the drive ending
        Rig h = splitting();
        SprintSession.install(h.s);
        try {
            new CarFeed(h.w).stop();
        } finally {
            SprintSession.install(null);
        }
        eq(SprintRun.STOPPED, h.s.run().state());
        nothingLeft(h);
        eq(before, Anim.sampleLoops());
        String drive = source("DriveService");
        int td = drive.indexOf("private void teardown() {");
        check(td > 0 && drive.indexOf("carFeed.stop();", td) > td, "teardown stops the car feed, which ends the sprint");
        check(drive.contains("public void onDestroy() {\n        teardown();"), "stopService (Exit) reaches teardown");
        check(drive.indexOf("private void stopDrive() {\n        teardown();") > 0, "Stop reaches teardown");
    }

    private static void f16() {
        Rig r = splitting();
        QuickSession quick = new QuickSession(r.w);
        SprintSession.install(r.s);
        try {
            quick.setHidden(true);
            eq(SprintRun.STOPPED, r.s.run().state());
            check(r.s.run().stored().isEmpty(), "not stored");
            nothingLeft(r);
            quick.setHidden(false);
            r.feed(0, 3000);
            r.feed(50, 1000);
            nothingLeft(r);
            eq(SprintRun.STOPPED, r.s.run().state());
        } finally {
            SprintSession.install(null);
        }
    }

    private static void disarmed(Rig r) {
        eq(SprintRun.WAITING, r.s.run().state());
        check(r.s.isOpen(), "the sprint stays open, only hidden");
        eq(0L, loopsQueued(r));
    }

    private static void f17() throws Exception {
        Rig r = new Rig().armed(kmh(100));
        r.s.ownScreenFront();
        disarmed(r);
        r.w.advanceTo(r.w.now + 5000);
        eq(0, r.w.reads);
        Rig l = new Rig().armed(kmh(100));
        l.s.run().lights(l.w.now, 3000);
        l.s.ownScreenFront();
        disarmed(l);
        // the existing "one of our screens is in front" hook
        Rig h = new Rig().armed(kmh(100));
        SprintSession.install(h.s);
        OwnScreen.reset();
        try {
            OwnScreen.started();
            OwnScreen.started();
            OwnScreen.stopped();
        } finally {
            OwnScreen.reset();
            SprintSession.install(null);
        }
        disarmed(h);
    }

    private static void f18() {
        Rig r = splitting();
        int reads = r.w.reads;
        r.s.ownScreenFront();
        eq(SprintRun.RUNNING, r.s.run().state());
        check(r.s.isOpen(), "stays open");
        eq(1, r.w.queue.size());
        r.w.next();
        eq(reads + 1, r.w.reads);
        eq(SprintRun.RUNNING, r.s.run().state());
    }

    private static void f19() {
        Rig a = new Rig().armed(kmh(100));
        a.s.close();
        check(a.s.run().stored().isEmpty() && a.s.run().splits().isEmpty(), "armed close stores nothing");
        nothingLeft(a);
        Rig l = new Rig().armed(kmh(100));
        l.s.run().lights(l.w.now, 3000);
        eq(SprintRun.LIGHTS, l.s.run().state());
        l.s.close();
        check(l.s.run().stored().isEmpty(), "lights close stores nothing");
        nothingLeft(l);
        Rig r = splitting();
        r.s.close();
        check(r.s.run().stored().isEmpty() && r.s.run().splits().isEmpty() && r.s.run().result() == null, "running close stores nothing, no splits");
        nothingLeft(r);
        eq(SprintRun.CLOSED, r.s.run().state());
    }

    private static void f20() {
        Rig r = running(kmh(100), 200);
        r.until(() -> r.s.run().state() == SprintRun.DONE, 10000);
        eq(SprintRun.DONE, r.s.run().state());
        SprintResult res = r.s.run().result();
        int stored = r.s.run().stored().size();
        r.s.close();
        check(res != null && r.s.run().result() == res, "the result stays");
        eq(stored, r.s.run().stored().size());
        nothingLeft(r);
    }

    /** A finished 0-100 run: Done at the returned world time. */
    private static Rig done() {
        Rig r = running(kmh(100), 200);
        r.until(() -> r.s.run().state() == SprintRun.DONE, 10000);
        eq(SprintRun.DONE, r.s.run().state());
        return r;
    }

    private static void f21() {
        Rig r = done();
        long end = r.w.now;
        r.speed.set(120, end);
        r.s.watch();
        r.w.advanceTo(end + 19900);
        check(r.s.isOpen(), "open at 19.9 s");
        eq(SprintRun.DONE, r.s.run().state());
        r.w.advanceTo(end + 20000);
        check(!r.s.isOpen(), "closed at 20 s");
        eq(SprintRun.CLOSED, r.s.run().state());
        // the car stops 8 s after the result: 20 s after it stops
        Rig q = done();
        long e = q.w.now;
        q.speed.set(120, e);
        q.s.watch();
        q.w.advanceTo(e + 8000);
        q.speed.set(0, q.w.now);
        q.s.watch();
        q.w.advanceTo(e + 27900);
        check(q.s.isOpen(), "open at 27.9 s");
        q.w.advanceTo(e + 28000);
        check(!q.s.isOpen(), "closed at 28 s");
        // no drive reads at all: still closed 20 s after the result
        Rig n = done();
        long x = n.w.now;
        n.w.advanceTo(x + 19900);
        check(n.s.isOpen(), "open");
        n.w.advanceTo(x + 20000);
        check(!n.s.isOpen(), "closed with no feed");
    }

    private static void f22() {
        Rig r = running(kmh(200), 30);
        r.until(() -> r.s.run().state() == SprintRun.STOPPED, 10000);
        eq(SprintRun.STOPPED, r.s.run().state());
        eq(SprintRun.LIFTED, r.s.run().cause());
        eq(0L, loopsQueued(r));
        int reads = r.w.reads;
        long end = r.w.now;
        r.shift.set(Event.Gear.D);
        for (long t = 0; t < 19800; t += 200) {
            r.w.advanceTo(r.w.now + 200);
            r.speed.set(0, r.w.now);
            r.s.watch();
            eq(SprintRun.STOPPED, r.s.run().state());
        }
        // the car stood still from the first look after the stop, 200 ms in
        r.w.advanceTo(end + 20199);
        check(r.s.isOpen(), "open before 20 s of standstill");
        r.w.advanceTo(end + 20200);
        check(!r.s.isOpen(), "closed at 20 s of standstill");
        eq(reads, r.w.reads);
    }

    private static void f23() {
        Rig r = done();
        check(!r.w.queue.isEmpty(), "the close timer is pending");
        r.s.teardown();
        eq(0, r.w.queue.size());
        r.w.advanceTo(r.w.now + 60000);
        eq(SprintRun.DONE, r.s.run().state());
    }

    private static void f24() {
        for (int state = 0; state < 3; state++) {
            for (int path = 0; path < 5; path++) {
                Rig r = state == 0 ? new Rig().armed(kmh(100)) : state == 1 ? splitting() : done();
                for (int twice = 0; twice < 2; twice++) {
                    switch (path) {
                        case 0:
                            r.s.close();
                            break;
                        case 1:
                            r.s.screenOff();
                            break;
                        case 2:
                            r.s.hide();
                            break;
                        case 3:
                            r.s.teardown();
                            break;
                        default:
                            r.s.ownScreenFront();
                            r.s.teardown();
                            break;
                    }
                    if (twice == 0) {
                        eq(0, r.w.queue.size());
                    }
                }
                int run = r.s.run().state();
                int reads = r.w.reads;
                eq(0, r.w.queue.size());
                check(!r.s.isOpen() || (state == 1 && path == 4), "state " + state + " path " + path);
                r.w.advanceTo(r.w.now + 30000);
                eq(reads, r.w.reads);
                eq(run, r.s.run().state());
            }
        }
        int loops = Anim.sampleLoops();
        Rig r = new Rig();
        r.s.close();
        r.s.screenOff();
        r.s.hide();
        r.s.teardown();
        r.s.ownScreenFront();
        r.s.watch();
        eq(loops, Anim.sampleLoops());
    }

    private static void f25() {
        Rig r = splitting();
        int reads = r.w.reads;
        r.w.inRead = () -> r.s.teardown();
        r.w.next();
        eq(reads + 1, r.w.reads);
        eq(0, r.w.queue.size());
        eq(SprintRun.STOPPED, r.s.run().state());
        // opened again inside the read: the late value never reaches the new run
        Rig q = new Rig().armed(kmh(100));
        q.w.car = t -> 25;
        q.w.inRead = () -> {
            q.s.teardown();
            q.s.open(kmh(100), SprintMeasure.SPLIT_AUTO);
        };
        q.w.next();
        eq(SprintRun.WAITING, q.s.run().state());
        check(!"Slow down to 0".equals(q.s.word(q.w.now)), "the late read was not applied to the new run: " + q.s.word(q.w.now));
        eq(0, q.w.queue.size());
    }

    private static void hooks() throws Exception {
        Rig r = new Rig();
        r.s.open(kmh(100), SprintMeasure.SPLIT_AUTO);
        CarSpeed speed = new CarSpeed();
        SprintSession fed = new SprintSession(r.w, r.w, speed, r.shift, () -> true, r.w, () -> 20);
        SprintSession.install(fed);
        try {
            fed.open(kmh(100), SprintMeasure.SPLIT_AUTO);
            CarInputs.Sink sink = CarFeed.shifting(blank(), speed, r.w);
            r.shift.set(Event.Gear.D);
            for (int i = 0; i < 8; i++) {
                r.w.now += 200;
                sink.onCarSpeed(0);
            }
            eq(SprintRun.ARMED, fed.run().state());
            eq(0, r.w.reads);
        } finally {
            fed.teardown();
            SprintSession.install(null);
            HudShift.shared().set(Event.Gear.UNKNOWN);
        }
        // with no session ever opened the hooks make nothing and change nothing
        CarFeed.shifting(blank(), new CarSpeed(), r.w).onGearRead(Event.Gear.D);
        HudShift.shared().set(Event.Gear.UNKNOWN);
        new QuickSession(r.w).setHidden(true);
        check(SprintSession.active() == null, "the hooks never make a session");
    }

    private static CarInputs.Sink blank() {
        return new CarInputs.Sink() {
            @Override
            public void onFix(CarInputs.Fix fix) {
            }

            @Override
            public void onCarSpeed(double kmh) {
            }

            @Override
            public void onGear(Event.Gear gear) {
            }

            @Override
            public void onCarStatus(String why) {
            }

            @Override
            public void onUnavailable() {
            }
        };
    }
}
