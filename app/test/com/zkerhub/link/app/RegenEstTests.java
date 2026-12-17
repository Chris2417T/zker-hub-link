package com.zkerhub.link.app;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plain-JVM tests for the regeneration estimate (power-bar D27, D27a, D27b; refuter-39 rows 1 to 37). The expected values are written out here from the
 * decision's formulas and not read from {@link RegenEstimate}: the coast-down line, the four options, the rolling rule and the low-pass. Rows 16, 21, 27
 * and 36 are car or screen checks (C rows) and not run here. Every row id is in the case name.
 */
public final class RegenEstTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    private static final double G = 9.80665;
    private static final String REGEN = Long.toString(0x24010115L);
    private static final int OFF = 0;
    private static final int A = 1;
    private static final int B = 2;
    private static final int C = 3;
    private static final int D = 4;

    public static void main(String[] args) throws Exception {
        runAll(java.nio.file.Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize());
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("R1 R37: Off is today's band at the regen length or the brake share, with the same reads and no gear or speed", RegenEstTests::off);
        run("R2 R25 R26: defaults C 0.15 g, 15, 1.0 s, 2400 kg, 100 kW; the grids; both Resets and the page's section hold the six keys", RegenEstTests::keys);
        run("R3 R4 R9: A is (a - coast) over Full at, 0 on any brake, clamped to 0 and 1", RegenEstTests::optionA);
        run("R5 R14: B is the pedal below the lift point times speed over 30, never negative", RegenEstTests::optionB);
        run("R6 R7 R15: C is half A and half B, the floor 0.1 while the car says regeneration, the early gate on a lifted pedal", RegenEstTests::optionC);
        run("R8 R9: D is mass x (a - coast) x g x v over Regen max, clamped", RegenEstTests::optionD);
        run("R10: rolling (no regeneration, no more slowing than coast plus the margin) is 0 in A, B, C and D", RegenEstTests::rolling);
        run("R11: speed 0 steady is 0 (the C floor only while the car says regeneration) and no frame loop", RegenEstTests::speedZero);
        run("R12: 5 km/h speed steps: a peaks at the derived low-pass bound, the shares stay within their bounds and never below 0", RegenEstTests::speedSteps);
        run("R13: m/s noise, pedal 20, no regeneration: 0 and no frame loop", RegenEstTests::noise);
        run("R17 R18 R19: the slope runs on the sample times, the low-pass reaches 63 % at its time constant, a clock that goes back holds", RegenEstTests::lowPass);
        run("R20: a failed speed read is held 1.0 s then 0 with the history dropped, and the return gives no spike", RegenEstTests::failedSpeed);
        run("R22: gear R, P, N or unknown is 0 for every option", RegenEstTests::gears);
        run("R23 R24: brake-pedal regen wins when on; the share scales to the Regen length and falls under the zero rule", RegenEstTests::brakeAndLength);
        run("R28 R35: a change of option or a stop and restart drops the history, no spike", RegenEstTests::historyDropped);
        run("R29: the readout line, its digits, the listener only while someone listens, developer mode only, no timer", RegenEstTests::readout);
        run("R30 R31 R32 R33 R34: one timer, no new reading id, numbers in Theme, one tell per poll, previews never use the estimate", RegenEstTests::pins);
        run("R2 O7: the tuning rows hide with Off, Car mass and Regen max show with D only", RegenEstTests::rows);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " regen estimate cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   regen estimate " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL regen estimate " + name + ": " + t);
            if (System.getProperty("powtrace") != null) {
                t.printStackTrace(System.out);
            }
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

    private static void near(double expected, double actual, double tol) {
        if (Double.isNaN(actual) || Math.abs(expected - actual) > tol) {
            throw new AssertionError("expected <" + expected + "> within " + tol + " but was <" + actual + ">");
        }
    }

    /** The coast-down line of the decision, written out. */
    private static double coast(double kmh) {
        return 0.010 + 1.6e-6 * kmh * kmh;
    }

    private static Map<String, Object> stored(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        m.put(SettingsCodec.HUD_CAR_BLOCKAGE, false);
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private static String raw(String name) throws Exception {
        return new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/" + name + ".java")), StandardCharsets.UTF_8);
    }

    /** The source without comments and strings, and with no white space. */
    private static String flat(String src) {
        String s = src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "").replaceAll("\"(\\\\.|[^\"\\\\])*\"", "\"\"");
        return s.replaceAll("\\s+", "");
    }

    /* ------------------------------------------------------------------ rigs */

    /** The estimator alone, on a clock of its own: tau 0.2 s so a steady slope has settled in a few seconds. */
    private static final class Rig {
        final RegenEstimate e = new RegenEstimate();
        final CarSpeed sp = new CarSpeed();
        long t = 10000;
        double aFull = 0.15;
        double lift = 15;
        double tau = 0.2;
        double mass = 2400;
        double kw = 100;

        double step(int opt, double pedal, double brake, boolean flow, Event.Gear g) {
            return e.step(opt, aFull, lift, tau, mass, kw, pedal, brake, flow, g, sp, t);
        }

        /** Slows steadily at {@code aG} to end at {@code vEnd}, one poll per 200 ms; returns the last share. */
        double settle(int opt, double aG, double vEnd, double pedal, double brake, boolean flow, Event.Gear g) {
            int n = 60;
            double share = 0;
            for (int i = 0; i < n; i++) {
                t += 200;
                sp.set(vEnd + aG * G * 3.6 * (n - 1 - i) * 0.2, t);
                share = step(opt, pedal, brake, flow, g);
            }
            return share;
        }
    }

    private static final class Car implements CarFeed.Source {
        String accel = "0";
        String brake = "0";
        String flow = "0";
        final Set<Integer> asked = new HashSet<>();
        int reads;

        @Override
        public String read(int id) {
            reads++;
            asked.add(id);
            return id == Theme.CAR_ACCEL_DEPTH ? accel : id == Theme.CAR_BRAKE_DEPTH ? brake : id == Theme.CAR_POWER_FLOW ? flow : "!gate";
        }
    }

    private static final class Clock implements Anim.Clock {
        long t = 5000;

        @Override
        public long now() {
            return t;
        }
    }

    private static final class Ticks implements HudModeFeed.Ticker {
        int starts;

        @Override
        public void start(Runnable poll) {
            starts++;
        }

        @Override
        public void stop() {
        }
    }

    private static final class Seen implements PowerFeed.Listener {
        double accel = -1;
        double regen = -1;
        int calls;

        @Override
        public void onStop() {
        }

        @Override
        public void onPower(double a, double r) {
            accel = a;
            regen = r;
            calls++;
        }
    }

    /** The whole feed with a scripted car, speed and gear. */
    private static final class Fr {
        final Car car = new Car();
        final Clock clock = new Clock();
        final Ticks ticks = new Ticks();
        final Seen seen = new Seen();
        final CarSpeed sp = new CarSpeed();
        Event.Gear gear = Event.Gear.D;
        int gearCalls;
        final PowerFeed feed;

        Fr(Map<String, Object> look) {
            feed = new PowerFeed(car, ticks, clock, seen, sp, new PowerFeed.Gears() {
                @Override
                public Event.Gear now() {
                    gearCalls++;
                    return gear;
                }
            });
            feed.look(PowerBar.look(look));
            feed.start();
        }

        void poll(double kmh, String acc, String flow, String brake) {
            clock.t += 200;
            sp.set(kmh, clock.t);
            car.accel = acc;
            car.flow = flow;
            car.brake = brake;
            feed.poll();
        }

        /** {@code n} polls of a steady slope of {@code aG} ending at {@code vEnd}. */
        void slow(int n, double aG, double vEnd, String acc, String flow, String brake) {
            for (int i = 0; i < n; i++) {
                poll(vEnd + aG * G * 3.6 * (n - 1 - i) * 0.2, acc, flow, brake);
            }
        }
    }

    /* ------------------------------------------------------------------ rows */

    static void off() throws Exception {
        Random rnd = new Random(7);
        String[] flows = {REGEN, Long.toString(0x24010116L), "0", "255", "!gate", "abc", Long.toString(0x24010114L)};
        for (int round = 0; round < 40; round++) {
            boolean brake = rnd.nextBoolean();
            int len = Theme.POWER_REGEN_ON_MIN + Theme.POWER_REGEN_ON_STEP * rnd.nextInt((Theme.POWER_REGEN_ON_MAX - Theme.POWER_REGEN_ON_MIN) / Theme.POWER_REGEN_ON_STEP + 1);
            PowerBar.Look look = PowerBar.look(stored(SettingsCodec.POWER_REGEN_EST, OFF, SettingsCodec.POWER_BRAKE, brake, SettingsCodec.POWER_REGEN_LEN, len));
            Fr f = new Fr(stored(SettingsCodec.POWER_REGEN_EST, OFF, SettingsCodec.POWER_BRAKE, brake, SettingsCodec.POWER_REGEN_LEN, len));
            for (int i = 0; i < 25; i++) {
                String flow = flows[rnd.nextInt(flows.length)];
                String depth = String.valueOf(rnd.nextInt(110));
                f.poll(rnd.nextDouble() * 120, "0", flow, depth);
                double want = PowerBar.zero(PowerBar.regen(flow, brake ? depth : null, brake, look.brakeFull, len));
                eq(want, f.seen.regen);
            }
            eq(0, f.gearCalls);
            Set<Integer> expect = new HashSet<>(Arrays.asList(Theme.CAR_ACCEL_DEPTH, Theme.CAR_POWER_FLOW));
            if (brake) {
                expect.add(Theme.CAR_BRAKE_DEPTH);
            }
            eq(expect, f.car.asked);
        }
        // R37: which options read the brake on the same poll, counted from the start's own poll
        for (int opt : new int[] {A, C, D}) {
            Fr f = new Fr(stored(SettingsCodec.POWER_REGEN_EST, opt));
            eq(3, f.car.reads);
            check(f.car.asked.contains(Theme.CAR_BRAKE_DEPTH), "option " + opt + " reads the brake");
            f.poll(50, "0", "0", "0");
            eq(6, f.car.reads);
        }
        Fr b = new Fr(stored(SettingsCodec.POWER_REGEN_EST, B));
        eq(2, b.car.reads);
        check(!b.car.asked.contains(Theme.CAR_BRAKE_DEPTH), "B has no use for the brake");
        Fr off = new Fr(stored(SettingsCodec.POWER_REGEN_EST, OFF));
        eq(2, off.car.reads);
        Fr sw = new Fr(stored(SettingsCodec.POWER_REGEN_EST, C, SettingsCodec.POWER_BRAKE, true));
        eq(3, sw.car.reads);
    }

    static void keys() throws Exception {
        PowerBar.Look d = PowerBar.look(new HashMap<String, Object>());
        eq(C, d.regenEst);
        eq(15, d.regenAFull);
        eq(15, d.regenLift);
        eq(10, d.regenTau);
        eq(2400, d.regenMass);
        eq(100, d.regenKw);
        Object[][] grids = {
            {SettingsCodec.POWER_REGEN_AFULL, 5, 30, 1, 15}, {SettingsCodec.POWER_REGEN_LIFT, 5, 40, 1, 15}, {SettingsCodec.POWER_REGEN_TAU, 2, 20, 1, 10},
            {SettingsCodec.POWER_REGEN_MASS, 1800, 3000, 50, 2400}, {SettingsCodec.POWER_REGEN_KW, 50, 200, 5, 100}, {SettingsCodec.POWER_REGEN_EST, 0, 4, 1, 3}};
        for (Object[] g : grids) {
            String key = (String) g[0];
            int lo = (Integer) g[1];
            int hi = (Integer) g[2];
            int step = (Integer) g[3];
            int def = (Integer) g[4];
            for (int v = lo; v <= hi; v += step) {
                eq(v, onGrid(key, v));
            }
            // out of range or off the grid is the default, as every other slider of the look
            eq(def, onGrid(key, lo - step));
            eq(def, onGrid(key, hi + step));
            if (step > 1) {
                eq(def, onGrid(key, lo + 1));
            }
            eq(def, onGrid(key, "junk"));
        }
        String[] six = {SettingsCodec.POWER_REGEN_EST, SettingsCodec.POWER_REGEN_AFULL, SettingsCodec.POWER_REGEN_LIFT, SettingsCodec.POWER_REGEN_TAU,
            SettingsCodec.POWER_REGEN_MASS, SettingsCodec.POWER_REGEN_KW};
        Set<String> page = new HashSet<>(Arrays.asList(SettingsCodec.POWER_KEYS));
        Set<String> all = new HashSet<>(Arrays.asList(SettingsCodec.RESET_KEYS));
        Set<String> section = new HashSet<>(Arrays.asList(SectionKeys.of(SettingsPages.POWER_LOOK)));
        for (String k : six) {
            check(page.contains(k), k + " is in the page's Reset");
            check(all.contains(k), k + " is in Reset all");
            check(section.contains(k), k + " is in the Look page's section");
        }
        // The names: Off, then A to D in the decision's words
        eq(Arrays.asList("Off", "A Slowing", "B Pedal lift", "C Blend", "D Power"), Arrays.asList(Theme.POWER_REGEN_EST_NAMES));
    }

    private static int onGrid(String key, Object v) {
        Map<String, Object> m = stored();
        m.put(key, v);
        PowerBar.Look l = PowerBar.look(m);
        return key.equals(SettingsCodec.POWER_REGEN_EST) ? l.regenEst : key.equals(SettingsCodec.POWER_REGEN_AFULL) ? l.regenAFull
                : key.equals(SettingsCodec.POWER_REGEN_LIFT) ? l.regenLift : key.equals(SettingsCodec.POWER_REGEN_TAU) ? l.regenTau
                : key.equals(SettingsCodec.POWER_REGEN_MASS) ? l.regenMass : l.regenKw;
    }

    static void optionA() {
        Rig r = new Rig();
        near((0.10 - coast(60)) / 0.15, r.settle(A, 0.10, 60, 0, 0, false, Event.Gear.D), 1e-6);
        near(0.5616, (0.10 - coast(60)) / 0.15, 1e-4);
        // R4: any brake is 0, whatever the slowing
        Rig b = new Rig();
        eq(0.0, b.settle(A, 0.20, 60, 0, 5, false, Event.Gear.D));
        Rig b2 = new Rig();
        near(Math.min(1, (0.20 - coast(60)) / 0.15), b2.settle(A, 0.20, 60, 0, 0, false, Event.Gear.D), 1e-6);
        // R9: the clamp
        Rig c = new Rig();
        eq(1.0, c.settle(A, 0.5, 60, 0, 0, false, Event.Gear.D));
        // Full at moves the value
        Rig f = new Rig();
        f.aFull = 0.30;
        near((0.10 - coast(60)) / 0.30, f.settle(A, 0.10, 60, 0, 0, false, Event.Gear.D), 1e-6);
    }

    static void optionB() {
        // flow regen so that rolling does not apply: B reads the pedal and the speed
        Rig r = new Rig();
        near(5.0 / 15, r.settle(B, 0, 60, 10, 0, true, Event.Gear.D), 1e-9);
        Rig s = new Rig();
        near(0.5, s.settle(B, 0, 15, 0, 0, true, Event.Gear.D), 1e-9);
        // R14: a pedal past the lift point is 0 from a fresh start, never negative, whatever the jump
        Rig j = new Rig();
        eq(0.0, j.settle(B, 0, 60, 18, 0, true, Event.Gear.D));
        // after a lifted pedal, a press falls by the 500 ms release: inside 0 and 1 and below where it was
        Rig k = new Rig();
        double lifted = k.settle(B, 0, 60, 0, 0, true, Event.Gear.D);
        near(1.0, lifted, 1e-9);
        k.t += 200;
        k.sp.set(60, k.t);
        near(Math.exp(-0.2 / 0.5), k.step(B, 18, 0, true, Event.Gear.D), 1e-9);
        // the attack is 150 ms: a lift from 0 climbs by 1 - e^(-0.2/0.15)
        Rig m = new Rig();
        m.settle(B, 0, 60, 18, 0, true, Event.Gear.D);
        m.t += 200;
        m.sp.set(60, m.t);
        near(1 - Math.exp(-0.2 / 0.15), m.step(B, 0, 0, true, Event.Gear.D), 1e-9);
        // the Lift point moves it
        Rig n = new Rig();
        n.lift = 30;
        near(20.0 / 30, n.settle(B, 0, 60, 10, 0, true, Event.Gear.D), 1e-9);
    }

    static void optionC() {
        Rig r = new Rig();
        near(0.5 * ((0.10 - coast(60)) / 0.15) + 0.5, r.settle(C, 0.10, 60, 0, 0, true, Event.Gear.D), 1e-6);
        near(0.7808, 0.5 * ((0.10 - coast(60)) / 0.15) + 0.5, 1e-4);
        // R7: the floor while the car says regeneration
        Rig f = new Rig();
        near(0.1, f.settle(C, 0, 0, 0, 0, true, Event.Gear.D), 1e-12);
        // R14: with a pressed pedal and regeneration, only the A part; without regeneration, nothing
        Rig p = new Rig();
        near(0.5 * ((0.10 - coast(60)) / 0.15), p.settle(C, 0.10, 60, 18, 0, true, Event.Gear.D), 1e-6);
        Rig q = new Rig();
        eq(0.0, q.settle(C, 0.10, 60, 18, 0, false, Event.Gear.D));
        // R15: the flag lags the pedal by 0.6 s: C is on from the first poll with the pedal under the lift point, with no regeneration flag yet
        Rig lag = new Rig();
        lag.settle(C, 0.10, 60, 30, 0, false, Event.Gear.D);
        lag.t += 200;
        lag.sp.set(60, lag.t);
        double first = lag.step(C, 0, 0, false, Event.Gear.D);
        check(first > 0.1, "C is up on the first poll with the pedal lifted, before the flag: " + first);
        // R16 (the flag stays after the pedal is pressed) is a car check
    }

    static void optionD() {
        Rig r = new Rig();
        double want = 2400 * (0.10 - coast(60)) * G * (60 / 3.6) / (100 * 1000);
        near(want, r.settle(D, 0.10, 60, 0, 0, false, Event.Gear.D), 1e-6);
        near(0.330, want, 1e-3);
        // R9: the clamp at high speed and strong slowing
        Rig c = new Rig();
        eq(1.0, c.settle(D, 0.5, 130, 0, 0, false, Event.Gear.D));
        // mass and Regen max move it
        Rig m = new Rig();
        m.mass = 1800;
        m.kw = 50;
        near(1800 * (0.10 - coast(60)) * G * (60 / 3.6) / (50 * 1000), m.settle(D, 0.10, 60, 0, 0, false, Event.Gear.D), 1e-6);
        // a brake is 0 here too
        Rig b = new Rig();
        eq(0.0, b.settle(D, 0.10, 60, 0, 5, false, Event.Gear.D));
    }

    static void rolling() {
        for (int opt : new int[] {A, B, C, D}) {
            Rig r = new Rig();
            eq(0.0, r.settle(opt, coast(60), 60, 0, 0, false, Event.Gear.D));
            // just inside the margin is still rolling
            Rig edge = new Rig();
            eq(0.0, edge.settle(opt, coast(60) + 0.009, 60, 0, 0, false, Event.Gear.D));
        }
        // beyond the margin the car is slowing: B is its pedal and speed, and C opens on the lifted pedal alone
        Rig b = new Rig();
        near(1.0, b.settle(B, coast(60) + 0.02, 60, 0, 0, false, Event.Gear.D), 1e-9);
        Rig c = new Rig();
        check(c.settle(C, coast(60) + 0.02, 60, 0, 0, false, Event.Gear.D) > 0.5, "C opens on a lifted pedal while slowing");
        // with regeneration reported there is no rolling: B keeps its value
        Rig f = new Rig();
        near(1.0, f.settle(B, 0, 60, 0, 0, true, Event.Gear.D), 1e-9);
    }

    static void speedZero() {
        for (int opt : new int[] {A, B, C, D}) {
            Rig r = new Rig();
            eq(0.0, r.settle(opt, 0, 0, 0, 0, false, Event.Gear.D));
            Rig f = new Rig();
            near(opt == C ? 0.1 : 0.0, f.settle(opt, 0, 0, 0, 0, true, Event.Gear.D), 1e-12);
        }
        Fr fr = new Fr(stored(SettingsCodec.POWER_REGEN_EST, C, SettingsCodec.POWER_REGEN_LEN, 100));
        for (int i = 0; i < 40; i++) {
            fr.poll(0, "0", "0", "0");
        }
        eq(0.0, fr.seen.regen);
        eq(0, Anim.frameLoops());
    }

    static void speedSteps() {
        // The bound, derived: a step of dv over one poll dt through a low-pass of tau gives a peak of (dv / dt / g) x (1 - e^(-dt / tau)), which is under dv / (g x tau)
        double dv = 5 / 3.6;
        double tau = 1.0;
        double bound = dv / (G * tau);
        near(0.14163, bound, 1e-5);
        double peakA = dv / 0.2 / G * (1 - Math.exp(-0.2 / tau));
        near(0.12836, peakA, 1e-5);
        for (int opt : new int[] {A, C, D}) {
            Rig r = new Rig();
            r.tau = tau;
            double maxA = 0;
            double maxShare = 0;
            double minShare = 1;
            double[] speeds = new double[27];
            Arrays.fill(speeds, 0, 5, 60);
            Arrays.fill(speeds, 5, 22, 55);
            Arrays.fill(speeds, 22, 27, 60);
            for (double v : speeds) {
                r.t += 200;
                r.sp.set(v, r.t);
                double s = r.step(opt, 0, 0, false, Event.Gear.D);
                maxA = Math.max(maxA, r.e.last().a);
                maxShare = Math.max(maxShare, s);
                minShare = Math.min(minShare, s);
            }
            near(peakA, maxA, 1e-9);
            check(maxA <= bound, "a stays under the bound " + bound);
            check(minShare >= 0 && maxShare <= 1, "the shares stay in 0 to 1: " + minShare + " " + maxShare);
            double bandA = (bound - coast(55)) / 0.15;
            double bandD = 2400 * (bound - coast(55)) * G * (55 / 3.6) / (100 * 1000);
            check(opt != A || maxShare <= bandA + 1e-9, "A under its bound " + bandA + " was " + maxShare);
            check(opt != D || maxShare <= bandD + 1e-9, "D under its bound " + bandD + " was " + maxShare);
            check(opt != A || maxShare > 0.5, "A does react to the step");
        }
        // the slope of 55 up to 60 is negative: never a negative share
        Rig up = new Rig();
        up.tau = tau;
        up.sp.set(55, up.t);
        up.step(A, 0, 0, false, Event.Gear.D);
        up.t += 200;
        up.sp.set(60, up.t);
        check(up.step(A, 0, 0, false, Event.Gear.D) == 0.0, "a speed gain is no regeneration");
        check(up.e.last().a < 0, "the raw slope is signed");
    }

    static void noise() {
        for (int opt : new int[] {A, C, D, B}) {
            Fr f = new Fr(stored(SettingsCodec.POWER_REGEN_EST, opt, SettingsCodec.POWER_REGEN_LEN, 100));
            for (int i = 0; i < 80; i++) {
                double mps = 16.667 + (i % 2 == 0 ? 0.03 : -0.03);
                f.poll(mps * 3.6, "20", "0", "0");
                eq(0.0, f.seen.regen);
            }
            eq(0, Anim.frameLoops());
        }
    }

    static void lowPass() {
        // R17: irregular polls 190, 250, 210 ms, a steady slope of 0.1 g: the slope is by the clock
        Rig r = new Rig();
        double v0 = 90;
        double secs = 0;
        long[] gaps = {190, 250, 210};
        r.sp.set(v0, r.t);
        r.step(A, 0, 0, false, Event.Gear.D);
        for (int i = 0; i < 60; i++) {
            long gap = gaps[i % 3];
            r.t += gap;
            secs += gap / 1000.0;
            r.sp.set(v0 - 0.1 * G * 3.6 * secs, r.t);
            r.step(A, 0, 0, false, Event.Gear.D);
        }
        near(0.1, r.e.last().a, 1e-6);
        // R18: a step from no slope to 0.1 g reaches 63 % at one time constant, within a poll, for 0.2 s and for 2.0 s
        for (double tau : new double[] {0.2, 2.0}) {
            Rig s = new Rig();
            s.tau = tau;
            s.sp.set(100, s.t);
            s.step(A, 0, 0, false, Event.Gear.D);
            int polls = (int) Math.round(tau / 0.2);
            double secsIn = 0;
            double atTau = 0;
            double before = 0;
            for (int i = 1; i <= polls + 1; i++) {
                s.t += 200;
                secsIn += 0.2;
                s.sp.set(100 - 0.1 * G * 3.6 * secsIn, s.t);
                s.step(A, 0, 0, false, Event.Gear.D);
                if (i == polls - 1) {
                    before = s.e.last().a;
                }
                if (i == polls) {
                    atTau = s.e.last().a;
                }
            }
            near(0.1 * (1 - Math.exp(-1)), atTau, 1e-9);
            check(before <= atTau && atTau <= s.e.last().a, "monotone around the time constant");
        }
        // R19: a sample that is older than the last holds the slope; nothing is NaN or infinite
        Rig b = new Rig();
        b.settle(A, 0.1, 60, 0, 0, false, Event.Gear.D);
        double held = b.e.last().a;
        b.sp.set(40, b.sp.at() - 100);
        double back = b.step(A, 0, 0, false, Event.Gear.D);
        check(!Double.isNaN(back) && !Double.isInfinite(back) && back >= 0 && back <= 1, "a clock that went back is a finite share");
        near(held, b.e.last().a, 1e-12);
        b.t -= 5000;
        double behind = b.step(C, 0, 0, true, Event.Gear.D);
        check(!Double.isNaN(behind) && !Double.isInfinite(behind), "a poll clock behind the sample is finite");
        b.step(B, 0, 0, true, Event.Gear.D);
        double again = b.step(B, 0, 0, true, Event.Gear.D);
        check(!Double.isNaN(again) && again >= 0 && again <= 1, "B holds on a clock that did not move");
    }

    static void failedSpeed() {
        final Rig rig = new Rig();
        final String[] text = {"16.667"};
        CarFeed feed = new CarFeed(new CarFeed.Source() {
            @Override
            public String read(int id) {
                return text[0];
            }
        });
        feed.bind(CarFeed.shifting(new CarInputs.Sink() {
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
        }, rig.sp, new Anim.Clock() {
            @Override
            public long now() {
                return rig.t;
            }
        }));
        double steady = rig.settle(A, 0.10, 60, 0, 0, false, Event.Gear.D);
        check(steady > 0.5, "a slowing before the failure");
        // four failed reads, 0.8 s: held
        for (String bad : new String[] {"!err", null, "abc", "Infinity"}) {
            rig.t += 200;
            text[0] = bad;
            feed.pollSpeed();
            near(steady, rig.step(A, 0, 0, false, Event.Gear.D), 1e-9);
        }
        // past 1.0 s: 0, and the history is gone
        for (int i = 0; i < 2; i++) {
            rig.t += 200;
            text[0] = "!err";
            feed.pollSpeed();
        }
        eq(0.0, rig.step(A, 0, 0, false, Event.Gear.D));
        eq(0.0, rig.e.last().a);
        // the return, at a very different speed: no spike on that sample or the next
        rig.t += 200;
        text[0] = "11.1111";
        feed.pollSpeed();
        eq(0.0, rig.step(A, 0, 0, false, Event.Gear.D));
        rig.t += 200;
        text[0] = "11.1111";
        feed.pollSpeed();
        eq(0.0, rig.step(A, 0, 0, false, Event.Gear.D));
        // a failed read puts no speed in the holder (no NaN to 0 to 60)
        double at = rig.sp.kmh();
        rig.t += 200;
        text[0] = "abc";
        feed.pollSpeed();
        near(at, rig.sp.kmh(), 1e-12);
    }

    static void gears() {
        for (int opt : new int[] {A, B, C, D}) {
            for (Event.Gear g : new Event.Gear[] {Event.Gear.R, Event.Gear.P, Event.Gear.N, Event.Gear.UNKNOWN}) {
                Rig r = new Rig();
                eq(0.0, r.settle(opt, 0.10, 10, 0, 0, true, g));
            }
            Rig d = new Rig();
            check(d.settle(opt, 0.10, 40, 0, 0, true, Event.Gear.D) > 0, "gear D gives a share for option " + opt);
        }
    }

    static void brakeAndLength() {
        // R23: with the brake switch on the band is the brake share, exactly as today, and the estimate is not run
        PowerBar.Look look = PowerBar.look(stored(SettingsCodec.POWER_REGEN_EST, C, SettingsCodec.POWER_BRAKE, true));
        Fr f = new Fr(stored(SettingsCodec.POWER_REGEN_EST, C, SettingsCodec.POWER_BRAKE, true));
        f.poll(60, "0", REGEN, "40");
        eq(PowerBar.zero(PowerBar.regen(REGEN, "40", true, look.brakeFull, look.regenLen)), f.seen.regen);
        eq(0, f.gearCalls);
        // R24: the C floor 0.1 times the Regen length; under the zero rule it is 0
        double[][] lens = {{30, 0.03}, {10, 0.0}, {100, 0.1}};
        for (double[] l : lens) {
            Fr g = new Fr(stored(SettingsCodec.POWER_REGEN_EST, C, SettingsCodec.POWER_REGEN_LEN, (int) l[0]));
            g.poll(0, "0", REGEN, "0");
            near(l[1], g.seen.regen, 1e-12);
        }
        // A scaled the same way: a full A at length 50 is 0.5
        Fr h = new Fr(stored(SettingsCodec.POWER_REGEN_EST, A, SettingsCodec.POWER_REGEN_LEN, 50, SettingsCodec.POWER_REGEN_TAU, 2));
        h.slow(60, 0.5, 60, "0", "0", "0");
        near(0.5, h.seen.regen, 1e-9);
    }

    static void historyDropped() {
        // R28: C slowing, then A chosen: no spike from the old history
        Fr f = new Fr(stored(SettingsCodec.POWER_REGEN_EST, C, SettingsCodec.POWER_REGEN_LEN, 100, SettingsCodec.POWER_REGEN_TAU, 2));
        f.slow(60, 0.10, 60, "0", "0", "0");
        check(f.seen.regen > 0.3, "C is up while slowing: " + f.seen.regen);
        f.feed.look(PowerBar.look(stored(SettingsCodec.POWER_REGEN_EST, A, SettingsCodec.POWER_REGEN_LEN, 100, SettingsCodec.POWER_REGEN_TAU, 2)));
        f.clock.t += 200;
        f.feed.poll();
        eq(0.0, f.seen.regen);
        // the slope builds again from the next samples
        f.slow(60, 0.10, 60, "0", "0", "0");
        near((0.10 - coast(60)) / 0.15, f.seen.regen, 1e-6);
        // R35: stop and restart in the middle of a slowing: the first poll after is 0
        Fr g = new Fr(stored(SettingsCodec.POWER_REGEN_EST, C, SettingsCodec.POWER_REGEN_LEN, 100, SettingsCodec.POWER_REGEN_TAU, 2));
        g.slow(60, 0.10, 60, "0", "0", "0");
        check(g.seen.regen > 0.3, "C is up while slowing");
        g.feed.stop();
        g.clock.t += 200;
        g.feed.start();
        eq(0.0, g.seen.regen);
    }

    static void readout() throws Exception {
        RegenEstimate.Snapshot s = new RegenEstimate.Snapshot();
        s.a = 0.123;
        s.coast = 0.0158;
        s.pedal = 7;
        s.flow = true;
        eq("a 0.12 g, coast 0.02 g, pedal 7 %, flow regen", RegenReadout.text(s));
        s.flow = false;
        check(RegenReadout.text(s).endsWith("flow none"), "flow none");
        eq("0.01", RegenReadout.fixed(0.006, 2));
        eq("0.00", RegenReadout.fixed(-0.001, 2));
        eq("-1.5", RegenReadout.fixed(-1.5, 1));
        eq("2", RegenReadout.fixed(1.5, 0));
        eq("0.05", RegenReadout.fixed(0.05, 2));
        // The feed puts a line only while someone listens, on its own poll
        final String[] seen = {null};
        final int[] told = {0};
        RegenReadout.Listener l = new RegenReadout.Listener() {
            @Override
            public void onReadout(String line) {
                seen[0] = line;
                told[0]++;
            }
        };
        RegenEstimate.Snapshot mark = new RegenEstimate.Snapshot();
        mark.a = 9.99;
        RegenReadout.shared().put(mark);
        String before = RegenReadout.shared().line();
        Fr f = new Fr(stored(SettingsCodec.POWER_REGEN_EST, C));
        f.poll(60, "0", "0", "0");
        eq(before, RegenReadout.shared().line());
        RegenReadout.shared().listen(l);
        try {
            f.poll(60, "12", REGEN, "0");
            eq(1, told[0]);
            check(seen[0].contains("pedal 12 %") && seen[0].endsWith("flow regen"), "the line shows the pedal and the flow: " + seen[0]);
            Fr off = new Fr(stored(SettingsCodec.POWER_REGEN_EST, OFF));
            off.poll(60, "0", REGEN, "0");
            eq(1, told[0]);
        } finally {
            RegenReadout.shared().unlisten(l);
        }
        // the page: developer mode and an estimate chosen, nothing else; no timer of its own
        String act = flat(raw("SettingsActivity"));
        check(act.contains("booleanon=prefs.devMode()&&prefs.powerLook().regenEst!=RegenEstimate.OFF;regenLine.setVisibility(on?View.VISIBLE:View.GONE);"), "the line is developer mode only and only with an estimate");
        check(act.contains("RegenReadout.shared().listen(regenListener)") && act.contains("RegenReadout.shared().unlisten(regenListener)"), "the page listens while the line is shown and lets go when it is not");
        check(act.contains("DriveService.watchFloat(null);RegenReadout.shared().unlisten(regenListener);widgets.stop();"), "Settings lets go of the readout when it pauses");
        check(!flat(raw("RegenReadout")).contains("Anim."), "the readout has no timer or frames");
    }

    private static int count(String s, String what) {
        int n = 0;
        for (int i = s.indexOf(what); i >= 0; i = s.indexOf(what, i + what.length())) {
            n++;
        }
        return n;
    }

    static void pins() throws Exception {
        // R30: one timer
        eq(2, count(flat(raw("CarFeed")), "newAnim.Every("));
        eq(1, count(flat(raw("PowerFeed")), "newAnim.Every("));
        eq(1, count(flat(raw("SettingsActivity")), "newAnim.Every("));
        for (String name : new String[] {"RegenEstimate", "CarSpeed", "RegenReadout"}) {
            check(!flat(raw(name)).contains("Anim."), name + " has no timer");
        }
        for (Object t : Theme.Timing.values()) {
            check(!t.toString().contains("REGEN"), "no timing of its own for the estimate: " + t);
        }
        Fr f = new Fr(stored(SettingsCodec.POWER_REGEN_EST, C));
        for (int i = 0; i < 20; i++) {
            f.poll(60, "0", REGEN, "0");
        }
        eq(1, f.ticks.starts);
        eq(21, f.seen.calls);   // R33: one tell per poll, to the one listener that feeds both places
        // speed comes from the car feed's sink, not a read of its own
        String feed = flat(raw("PowerFeed"));
        check(feed.contains("CarSensors.read(id)") && count(feed, "CarSensors.") == 1, "one door to the car");
        check(flat(raw("CarFeed")).contains("speed.set(kmh,clock.now());"), "the car feed stamps every good speed");
        // R31: no new reading id; the three ids are what they were
        eq(0x00101400, Theme.CAR_ACCEL_DEPTH);
        eq(0x00101300, Theme.CAR_BRAKE_DEPTH);
        eq(0x24010100, Theme.CAR_POWER_FLOW);
        for (String name : new String[] {"RegenEstimate", "CarSpeed", "RegenReadout"}) {
            String src = flat(raw(name));
            check(!src.contains("CarSensors") && !src.contains("0x") && !src.contains("CarFeed.Source"), name + " reads nothing from the car");
        }
        // R32: numbers in Theme: no literal but 0 and 1 in the estimate's maths, the speed holder and the feed
        Pattern number = Pattern.compile("(?<![\\w.])(\\d+\\.?\\d*(?:[eE][+-]?\\d+)?[LfFdD]?)(?![\\w.])");
        for (String name : new String[] {"RegenEstimate", "CarSpeed", "PowerFeed"}) {
            String src = raw(name).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "").replaceAll("\"(\\\\.|[^\"\\\\])*\"", "\"\"");
            Matcher m = number.matcher(src);
            while (m.find()) {
                String lit = m.group(1);
                check(lit.equals("0") || lit.equals("1"), name + " has a number that is not in Theme: " + lit);
            }
        }
        // R33: both places get the one tell
        String drive = flat(raw("DriveService"));
        check(drive.contains("publicvoidonPower(doubleaccel,doubleregen){if(powerWindow!=null){powerWindow.levels(accel,regen);}if(hud!=null){hud.powerLevels(accel,regen);}}"), "the screen and the HUD take the same values");
        // R34: the previews use the stored length, never the estimate
        for (String name : new String[] {"HudWindow", "PowerPreview", "LayoutCanvas", "PowerView", "PowerDemo"}) {
            String src = raw(name);
            check(!src.contains("RegenEstimate") && !src.contains("RegenReadout") && !src.contains("CarSpeed"), name + " does not use the estimate");
        }
        check(flat(raw("HudWindow")).contains("powerLook==null?Theme.POWER_REGEN_ON_PCT:powerLook.regenLen"), "the HUD preview is the Regen length");
    }

    static void rows() throws Exception {
        PowerBar.Look off = PowerBar.look(stored(SettingsCodec.POWER_REGEN_EST, OFF));
        check(!Applies.powerRow(Applies.Power.REGEN_TUNE, off) && !Applies.powerRow(Applies.Power.REGEN_POWER, off), "Off has no tuning rows");
        for (int opt : new int[] {A, B, C, D}) {
            PowerBar.Look l = PowerBar.look(stored(SettingsCodec.POWER_REGEN_EST, opt));
            check(Applies.powerRow(Applies.Power.REGEN_TUNE, l), "tuning rows with option " + opt);
            eq(opt == D, Applies.powerRow(Applies.Power.REGEN_POWER, l));
        }
        String act = flat(raw("SettingsActivity"));
        for (String key : new String[] {"POWER_REGEN_EST", "POWER_REGEN_AFULL", "POWER_REGEN_LIFT", "POWER_REGEN_TAU", "POWER_REGEN_MASS", "POWER_REGEN_KW"}) {
            check(act.contains("SettingsCodec." + key + ","), "the Look page has the row for " + key);
        }
        check(act.contains("SettingsCodec.POWER_REGEN_MASS,Theme.POWER_REGEN_MASS_MIN") && act.contains("powerRule(Applies.Power.REGEN_POWER)"), "Car mass and Regen max follow the D rule");
        check(act.contains("SettingsCodec.POWER_REGEN_AFULL,Theme.POWER_REGEN_AFULL_MIN,Theme.POWER_REGEN_AFULL_MAX,Theme.POWER_REGEN_AFULL_STEP"), "Full at is on its grid");
    }
}
