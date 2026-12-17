package com.zkerhub.link.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Plain-JVM tests for the sprint timing model (sprint-timer builder-04: designer-01 rows 1-20, 25, 27-33, 45; designer-02 O12, O13; refuter-03 A2-A5, A20; SP12.5).
 * The model has no Android types, so every row runs here; the sampler, window and page are later steps.
 */
public final class SprintCoreTests {
    private static final int D = SprintRun.GEAR_D;
    private static final int OTHER = SprintRun.GEAR_OTHER;
    private static final double EPS = 1e-6;
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("row 1: standing arms after 1 s of good 0 reads with a fresh D, and says Ready", SprintCoreTests::arming);
        run("row 2: gear P, R, N or none keeps it waiting and says Put it in D; a stale D does too (SP12.3)", SprintCoreTests::gearToArm);
        run("row 3: opened while moving says Slow down (rolling: below 58); no fast sampling", SprintCoreTests::movingAtOpen);
        run("row 4: a failed read inside the 1 s starts it again", SprintCoreTests::failedRestartsWindow);
        run("rows 5-6, A4, SP15: the first read above 0 starts; a jump from 0 to 3 starts at the last 0 read; U is the floor before edges", SprintCoreTests::startRules);
        run("A4: U is the tenth-percentile edge gap when above the floor, the floor when below", SprintCoreTests::updateU);
        run("rows 7-8: five minutes armed rests; a move while resting makes no run and arms at the next stop", SprintCoreTests::resting);
        run("row 9: 1, 3, 2, 0 under 5 km/h re-arms silently, nothing stored", SprintCoreTests::creep);
        run("row 10, SP12.5: 10 km/h not reached in 3 s re-arms at the next stop, not stored; target 8 is not subject", SprintCoreTests::notALaunch);
        run("rows 11-12, A3: a target between two reads is interpolated between them; exactly reported uses its read (>= not >)", SprintCoreTests::crossings);
        run("row 13: 0-60 mph interpolates at 96.56 km/h between reads 96 and 97", SprintCoreTests::mph);
        run("row 14: a split and the target on the same read are both stored, the finish happens once", SprintCoreTests::sameRead);
        run("rows 15-16: 3 under the peak stops, 2 under does nothing; no new peak for 4 s stops", SprintCoreTests::liftRules);
        run("rows 17-18: two failed reads go on and widen s; three, or 500 ms, stop", SprintCoreTests::failedReads);
        run("rows 19-20: one non-D read does nothing, two stop, D resets, unknown is ignored", SprintCoreTests::gearInRun);
        run("row 25: a run stops at 120 s", SprintCoreTests::tooLong);
        run("SP12.5: a rolling run that falls below its start is Too slow; the rolling start is the crossing", SprintCoreTests::rolling);
        run("row 27: after a result the car stops in D and it arms again; the result stays until the launch", SprintCoreTests::armsAgain);
        run("rows 28, T9: within the larger of the two ranges is the same as best, beyond it a new best", SprintCoreTests::compareBest);
        run("row 29, A5: 2 / 1 / 0 decimals at E 0.05 / 0.12 / 0.6; the shown range holds the computed range (swept, rounded up)", SprintCoreTests::digits);
        run("row 30: a result under its range shows as under", SprintCoreTests::underRange);
        run("row 31: moving before the lights go out is a jump start and the result is kept", SprintCoreTests::jumpStart);
        run("row 32: the random hold is 0.2-3.0 s from a seed, 200 seeds, and not constant", SprintCoreTests::holds);
        run("row 33, A5: sampling every 20 ms on a car that changes every 100 ms gives E from U 100 and no third digit", SprintCoreTests::fastSampling);
        run("A5: E is U plus the largest of s, the start gap and the end gap (each alone, in turn)", SprintCoreTests::accuracy);
        run("SPF6: the car's real pattern, 1 km/h steps 82-500 ms apart, read every 50 ms: the result is within its range of the truth", SprintCoreTests::realPattern);
        run("row 45: custom pairs: start 0 needs end 2, start 249 gives end 250, one pushes the other", SprintCoreTests::custom);
        run("presets, units and split rows (designer-01 section 1)", SprintCoreTests::presets);
        run("O12, A20: close mid-run stores nothing, splits neither; a stop keeps its preset splits; fast sampling ends", SprintCoreTests::closeMidRun);
        run("O13: close after a result leaves the result and what is stored unchanged", SprintCoreTests::closeAfterResult);
        run("SP14.1: a launch read already past a split or the target interpolates from T1, never below 0; also as a second run", SprintCoreTests::launchJump);
        run("SP14.5, P8, SP15: U above the floor never moves a jump start before the last 0 read", SprintCoreTests::startBackShift);
        run("SP14.4, P15, P16: creep at peak 5 is lifted, at 4 is re-armed; stop while armed changes nothing", SprintCoreTests::creepAndArmedStop);
        run("SP14.5: a rolling run stores a split that is itself a rolling preset", SprintCoreTests::rollingSplitStored);
        run("SP15 X1: standing 0,0 then 1,2,3 at 100 ms: T1 between the last 0 and the 1; also as a second run", () -> twice(armed(kmh(3)), 1100, 0, SprintCoreTests::x1));
        run("SP15 X2: 0 then 3 on the launch read, splits 1 and 2, target 5: all inside that 100 ms, none below 0; also as a second run", () -> twice(armed(kmh(5)), 1100, 0, SprintCoreTests::x2));
        run("SP15 X3: rolling 100-200 after 9.9 s at 98, then 99, 100, 101: the start is the 100 read; also as a second run", () -> twice(rollArmed(SprintMeasure.custom(100, 200), 90), 700, 90, SprintCoreTests::x3));
        run("SP15 X4: rolling, 0.6 s at 98 then 101: the start is between the 98 just before and the 101; also as a second run", () -> twice(rollArmed(SprintMeasure.custom(100, 200), 90), 700, 90, SprintCoreTests::x4));
        run("SP15 X5: rolling 60-100 after 30 s at 57, then 58..61: the start is within one read of 60; also as a second run", () -> twice(rollArmed(SprintMeasure.custom(60, 100), 50), 700, 50, SprintCoreTests::x5));
        run("SP15 X6: custom 100-102 crossed in two reads after 10 s at 98: about one read interval, not seconds; also as a second run", () -> twice(rollArmed(SprintMeasure.custom(100, 102), 90), 700, 90, SprintCoreTests::x6));
        run("SP15 X7: a 500 ms gap mid-run stops it and stores nothing; then a second run is clean", SprintCoreTests::x7);
        run("SP15 X8: a 400 ms gap across the start interpolates across it and E covers the gap; also as a second run", () -> twice(armed(kmh(6)), 1100, 0, SprintCoreTests::x8));
        run("SP15 X9: a rolling split 100-150 inside 100-200 equals a separate 100-150 run on the same reads; also as a second run", SprintCoreTests::x9);
        run("SP15 X10: a second run after 20 s parked, or cruising, uses no read of the first", SprintCoreTests::x10);
        run("SP15 X11: re-arm by tap while cruising: the start is found from the reads, not from the re-arm moment; also as a second run", SprintCoreTests::x11);
        run("SP15a: a launch read 500 ms or more after the last good one starts no run; the next good pair does", SprintCoreTests::gapWhileArmed);
        run("SP15 X7: a 500 ms gap with a split crossed stores that split; with none crossed nothing", SprintCoreTests::x7Split);
        run("SP15a: split times are never below 0 under X8's conditions", SprintCoreTests::x8Splits);
        run("SP15b G1: standing, post-gap read 0: stays armed, no lost word", SprintCoreTests::g1);
        run("SP15b G2: standing, post-gap read above 0: waits, 'stop to re-arm', nothing stored", SprintCoreTests::g2);
        run("SP15b G3: rolling, post-gap read below the start: stays armed with the lost word", SprintCoreTests::g3);
        run("SP15b G4: rolling, post-gap read at or above the start: waits, no run", SprintCoreTests::g4);
        run("SP15c: a lost word is cleared when a rested run goes to waiting", SprintCoreTests::restingClearsLost);
        run("SP15b G5: a gap of 499 ms is a normal launch", SprintCoreTests::g5);
        run("SP15b G6: exactly 500 ms is a gap", SprintCoreTests::g6);
        run("SP15b G7: G1-G4 during the lights are the same as armed", SprintCoreTests::g7);
        run("SP15b G8: the lost flag is cleared by arm(), begin() and stop", SprintCoreTests::g8);
        run("SP15b G9: custom 0-2 split and result times are never below 0", SprintCoreTests::g9);
        run("SP15b G10: refuter-07's and refuter-09's cases store nothing", SprintCoreTests::g10);
        run("A2: every time is a stamp handed in; the model reads no clock", SprintCoreTests::noClock);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " sprint core cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   sprint " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL sprint " + name + ": " + t);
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

    private static void near(double expected, double actual) {
        if (Math.abs(expected - actual) > EPS) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }

    private static SprintMeasure kmh(int end) {
        return SprintMeasure.custom(0, end);
    }

    /** A standing run armed at t = 1000 (D at 0, zeros every 100 ms): the next read is at 1100. */
    private static SprintRun armed(SprintMeasure m) {
        SprintRun r = new SprintRun(m, SprintMeasure.SPLIT_AUTO);
        r.gear(0, D);
        for (long t = 0; t <= 1000; t += 100) {
            r.read(t, 0);
        }
        eq(SprintRun.ARMED, r.state());
        return r;
    }

    /** Armed at 1000, a zero at 1100, then the car reports 1 at 1200: running, the start edge at 1150. */
    private static SprintRun started(SprintMeasure m) {
        SprintRun r = armed(m);
        r.read(1100, 0);
        r.read(1200, 1);
        eq(SprintRun.RUNNING, r.state());
        return r;
    }

    private static void arming() {
        SprintRun r = new SprintRun(kmh(100), SprintMeasure.SPLIT_AUTO);
        r.gear(0, D);
        for (long t = 0; t < 1000; t += 100) {
            r.read(t, 0);
            eq(SprintRun.WAITING, r.state());
        }
        r.read(1000, 0);
        eq(SprintRun.ARMED, r.state());
        eq("Ready", r.word(1000));
        check(r.fastSampling(), "armed samples fast");
        r.read(1100, 0);
        eq(SprintRun.ARMED, r.state());
    }

    private static void gearToArm() {
        for (int g : new int[] {OTHER, SprintRun.GEAR_UNKNOWN}) {
            SprintRun r = new SprintRun(kmh(100), SprintMeasure.SPLIT_AUTO);
            r.gear(0, g);
            for (long t = 0; t <= 3000; t += 100) {
                r.read(t, 0);
            }
            eq(SprintRun.WAITING, r.state());
            eq("Put it in D", r.word(3000));
        }
        SprintRun stale = new SprintRun(kmh(100), SprintMeasure.SPLIT_AUTO);
        stale.gear(0, D);
        for (long t = 2000; t <= 3000; t += 100) {
            stale.read(t, 0);
        }
        eq(SprintRun.WAITING, stale.state());
        stale.gear(3000, D);
        stale.read(3100, 0);
        eq(SprintRun.ARMED, stale.state());
    }

    private static void movingAtOpen() {
        SprintRun r = new SprintRun(kmh(100), SprintMeasure.SPLIT_AUTO);
        r.gear(0, D);
        r.read(100, 30);
        eq(SprintRun.WAITING, r.state());
        eq("Slow down to 0", r.word(100));
        check(!r.fastSampling(), "no fast sampling while waiting");
        SprintRun roll = new SprintRun(SprintMeasure.presets().get(11), SprintMeasure.SPLIT_AUTO);
        eq("60-100 km/h", roll.measure().label());
        roll.read(100, 70);
        eq("Slow down below 58", roll.word(100));
        check(!roll.fastSampling(), "no fast sampling");
    }

    private static void failedRestartsWindow() {
        SprintRun r = new SprintRun(kmh(100), SprintMeasure.SPLIT_AUTO);
        r.gear(0, D);
        for (long t = 0; t <= 500; t += 100) {
            r.read(t, 0);
        }
        r.failedRead(550);
        for (long t = 600; t <= 1500; t += 100) {
            r.gear(t, D);
            r.read(t, 0);
            eq(SprintRun.WAITING, r.state());
        }
        r.read(1600, 0);
        eq(SprintRun.ARMED, r.state());
    }

    private static void startRules() {
        SprintRun r = started(kmh(100));
        near(1150, r.startMs());
        SprintRun j = armed(kmh(100));
        j.read(1100, 0);
        j.read(1200, 3);
        eq(SprintRun.RUNNING, j.state());
        // SP15: T1 = the middle 1150 moved back 2/3 * 100 = 1083.3, kept inside the interval 1100..1200: 1100
        near(1100, j.startMs());
        near(Theme.SPRINT_U_FLOOR_MS, j.updateMs());
    }

    private static void updateU() {
        SprintRun slow = started(kmh(200));
        long t = 1200;
        for (int v = 2; v <= 6; v++) {
            t += 300;
            slow.read(t, v);
        }
        near(200, slow.updateMs());
        check(slow.updateMs() > Theme.SPRINT_U_FLOOR_MS, "above the floor");
        SprintRun fast = started(kmh(200));
        t = 1200;
        for (int v = 2; v <= 6; v++) {
            t += 82;
            fast.read(t, v);
        }
        near(Theme.SPRINT_U_FLOOR_MS, fast.updateMs());
    }

    private static void resting() {
        SprintRun r = armed(kmh(100));
        r.read(60000, 0);
        r.tick(1000 + 299999);
        eq(SprintRun.ARMED, r.state());
        r.tick(1000 + 300000);
        eq(SprintRun.RESTING, r.state());
        check(!r.fastSampling(), "resting uses the normal poll");
        r.read(302000, 3);
        eq(SprintRun.WAITING, r.state());
        check(r.stored().isEmpty(), "no run stored");
        r.gear(303000, D);
        for (long t = 303000; t <= 304000; t += 100) {
            r.read(t, 0);
        }
        eq(SprintRun.ARMED, r.state());
        SprintRun tap = armed(kmh(100));
        tap.tick(1000 + 300000);
        tap.gear(301000, D);
        tap.rearm(301100);
        eq(SprintRun.ARMED, tap.state());
        SprintRun stale = armed(kmh(100));
        stale.tick(1000 + 300000);
        stale.rearm(1000 + 300000 + 1600);
        eq(SprintRun.WAITING, stale.state());
        eq("Put it in D", stale.word(1000 + 300000 + 1600));
        SprintRun other = armed(kmh(100));
        other.tick(1000 + 300000);
        other.gear(1000 + 300000, OTHER);
        other.rearm(1000 + 300050);
        eq(SprintRun.WAITING, other.state());
    }

    private static void creep() {
        SprintRun r = started(kmh(100));
        r.read(1300, 3);
        r.read(1400, 2);
        r.read(1500, 0);
        eq(SprintRun.ARMED, r.state());
        check(r.stored().isEmpty() && r.splits().isEmpty(), "nothing stored");
        r.read(1600, 1);
        eq(SprintRun.RUNNING, r.state());
    }

    private static void notALaunch() {
        SprintRun r = started(kmh(100));
        double startRaw = r.startMs();
        long t = 1200;
        for (int v = 2; v <= 9; v++) {
            t += 100;
            r.read(t, v);
        }
        for (t = 2100; t <= 4100; t += 100) {
            r.read(t, 9);
        }
        r.tick((long) startRaw + 2999);
        eq(SprintRun.RUNNING, r.state());
        r.read((long) startRaw + 3000, 9);
        eq(SprintRun.WAITING, r.state());
        eq(SprintRun.NOT_LAUNCH, r.cause());
        check(r.stored().isEmpty(), "not stored");
        check(!r.fastSampling(), "the next stop arms it again");
        SprintRun low = started(kmh(8));
        for (int i = 1; i <= 20; i++) {
            low.read(1200 + 150L * i, 7);
        }
        eq(SprintRun.RUNNING, low.state());
        near(1150, low.startMs());
    }

    private static void crossings() {
        SprintRun r = started(kmh(100));
        r.read(1300, 50);
        r.read(1400, 99);
        r.read(1500, 101);
        eq(SprintRun.DONE, r.state());
        // 99 at 1400, 101 at 1500: 100 is crossed at 1400 + 1/2 * 100 = 1450; T1 1150
        near(1450 - 1150, r.result().timeMs);
        SprintRun e = started(kmh(100));
        e.read(1300, 50);
        e.read(1400, 99);
        e.read(1500, 100);
        eq(SprintRun.DONE, e.state());
        // exactly 100 at 1500 (the read at the target): 1500 - 1150
        near(1500 - 1150, e.result().timeMs);
    }

    private static void mph() {
        SprintMeasure m = null;
        for (SprintMeasure p : SprintMeasure.presets()) {
            if (p.start == 0 && p.end == 60 && p.unit == SprintMeasure.MPH) {
                m = p;
            }
        }
        SprintRun r = started(m);
        r.read(1300, 96);
        r.read(1400, 97);
        eq(SprintRun.DONE, r.state());
        // 96 at 1300, 97 at 1400: the target is crossed at 1300 + (96.56 - 96) * 100; T1 1150
        near(1300 + (60 * Theme.KMH_PER_MPH - 96) * 100 - 1150, r.result().timeMs);
    }

    private static void sameRead() {
        SprintRun r = started(kmh(130));
        r.read(1300, 30);
        r.read(1400, 131);
        eq(SprintRun.DONE, r.state());
        List<String> labels = new ArrayList<>();
        for (SprintResult s : r.stored()) {
            labels.add(s.measure.label());
        }
        eq("[0-50 km/h, 0-100 km/h, 0-130 km/h]", labels.toString());
        SprintResult first = r.result();
        r.read(1500, 140);
        check(first == r.result() && r.stored().size() == 3, "the result is computed once");
    }

    private static void liftRules() {
        SprintRun r = started(kmh(200));
        r.read(1300, 50);
        r.read(1400, 48);
        eq(SprintRun.RUNNING, r.state());
        r.read(1500, 47);
        eq(SprintRun.STOPPED, r.state());
        eq("Stopped: lifted", r.word(1500));
        SprintRun p = started(kmh(200));
        p.read(1300, 50);
        for (long t = 1400; t <= 5200; t += 100) {
            p.read(t, 50);
        }
        eq(SprintRun.RUNNING, p.state());
        p.read(5300, 50);
        eq(SprintRun.STOPPED, p.state());
    }

    private static void failedReads() {
        SprintRun r = started(kmh(200));
        r.read(1300, 50);
        r.failedRead(1400);
        r.failedRead(1450);
        r.read(1500, 51);
        eq(SprintRun.RUNNING, r.state());
        near(200, r.spreadMs());
        SprintRun three = started(kmh(200));
        three.read(1300, 50);
        three.failedRead(1350);
        three.failedRead(1400);
        three.failedRead(1450);
        eq(SprintRun.STOPPED, three.state());
        eq(SprintRun.NO_SPEED, three.cause());
        eq("Stopped: no speed from the car", three.word(1450));
        SprintRun ms = started(kmh(200));
        ms.read(1300, 50);
        ms.tick(1799);
        eq(SprintRun.RUNNING, ms.state());
        ms.tick(1800);
        eq(SprintRun.STOPPED, ms.state());
    }

    private static void gearInRun() {
        SprintRun r = started(kmh(200));
        r.gear(1300, OTHER);
        eq(SprintRun.RUNNING, r.state());
        r.gear(1400, D);
        r.gear(1500, OTHER);
        eq(SprintRun.RUNNING, r.state());
        r.gear(1600, OTHER);
        eq(SprintRun.STOPPED, r.state());
        eq(SprintRun.GEAR, r.cause());
        SprintRun u = started(kmh(200));
        u.gear(1300, OTHER);
        u.gear(1350, SprintRun.GEAR_UNKNOWN);
        eq(SprintRun.RUNNING, u.state());
        u.gear(1400, OTHER);
        eq(SprintRun.STOPPED, u.state());
        SprintRun only = started(kmh(200));
        for (int i = 0; i < 5; i++) {
            only.gear(1300 + i * 10, SprintRun.GEAR_UNKNOWN);
        }
        eq(SprintRun.RUNNING, only.state());
    }

    private static void tooLong() {
        SprintRun r = started(kmh(200));
        r.read(1300, 20);
        long t = 1300;
        int v = 20;
        while (t < 1150 + 119600) {
            t += 400;
            if ((t - 1300) % 3200 == 0) {
                v++;
            }
            r.read(t, v);
        }
        eq(SprintRun.RUNNING, r.state());
        r.read(1150 + 120000, v);
        eq(SprintRun.STOPPED, r.state());
        eq(SprintRun.TOO_LONG, r.cause());
    }

    private static void rolling() {
        SprintRun r = new SprintRun(SprintMeasure.presets().get(11), SprintMeasure.SPLIT_AUTO);
        for (long t = 0; t <= 500; t += 100) {
            r.read(t, 55);
        }
        eq(SprintRun.ARMED, r.state());
        r.read(600, 57);
        r.read(700, 59);
        r.read(800, 61);
        eq(SprintRun.RUNNING, r.state());
        // 59 at 700, 61 at 800: 60 is crossed at 750
        near(750, r.startMs());
        r.read(900, 101);
        eq(SprintRun.DONE, r.state());
        // 61 at 800, 101 at 900: 100 is crossed at 800 + 39/40 * 100
        near(800 + 39.0 / 40 * 100 - 750, r.result().timeMs);
        SprintRun slow = new SprintRun(SprintMeasure.presets().get(11), SprintMeasure.SPLIT_AUTO);
        for (long t = 0; t <= 500; t += 100) {
            slow.read(t, 55);
        }
        slow.read(600, 61);
        eq(SprintRun.RUNNING, slow.state());
        slow.read(700, 59);
        eq(SprintRun.STOPPED, slow.state());
        eq(SprintRun.TOO_SLOW, slow.cause());
        eq("Too slow", slow.word(700));
    }

    private static void armsAgain() {
        SprintRun r = started(kmh(100));
        r.read(1300, 50);
        r.read(1400, 101);
        eq(SprintRun.DONE, r.state());
        SprintResult res = r.result();
        r.read(2000, 60);
        r.read(3000, 0);
        r.gear(3000, D);
        eq(SprintRun.DONE, r.state());
        for (long t = 3100; t <= 4000; t += 100) {
            r.gear(t, D);
            r.read(t, 0);
        }
        eq(SprintRun.ARMED, r.state());
        check(r.result() == res, "the last result stays until the launch");
        r.read(4100, 2);
        eq(SprintRun.RUNNING, r.state());
        check(r.result() == null, "the launch clears it");
    }

    private static SprintResult res(double t, double e) {
        return new SprintResult(SprintMeasure.defaultMeasure(), t, e, false);
    }

    private static void compareBest() {
        SprintResult best = res(5400, 100);
        eq(SprintResult.SAME_AS_BEST, SprintResult.compare(best, res(5350, 100)));
        eq(SprintResult.SAME_AS_BEST, SprintResult.compare(best, res(5500, 100)));
        eq(SprintResult.SAME_AS_BEST, SprintResult.compare(best, res(5300, 100)));
        eq(SprintResult.NEW_BEST, SprintResult.compare(best, res(5299, 100)));
        eq(SprintResult.NEW_BEST, SprintResult.compare(best, res(5200, 50)));
        eq(SprintResult.NOT_BETTER, SprintResult.compare(best, res(5501, 100)));
    }

    private static void digits() {
        eq(2, res(5400, 50).digits());
        eq(1, res(5400, 120).digits());
        eq(1, res(5400, 500).digits());
        eq(0, res(5400, 600).digits());
        eq("5.40 s", res(5400, 50).text());
        eq("5.4 s", res(5400, 120).text());
        eq("5 s", res(5400, 600).text());
        long x = 12345;
        for (int i = 0; i < 20000; i++) {
            x = x * 6364136223846793005L + 1442695040888963407L;
            double e = (x >>> 40) % 2000 + ((x >>> 20) & 7) / 8.0;
            double t = 100 + ((x >>> 8) & 0xFFFFF) % 30000 + ((x >>> 3) & 7) / 8.0;
            SprintResult s = res(t, e);
            check(s.shownMs() - s.plusMinusMs() <= t - e + EPS, "shown low end holds t-E: t=" + t + " E=" + e);
            check(s.shownMs() + s.plusMinusMs() >= t + e - EPS, "shown high end holds t+E: t=" + t + " E=" + e);
            check(s.plusMinusMs() < e + 2.0 * Theme.MS_PER_S, "the range is not padded");
        }
    }

    private static void underRange() {
        SprintResult s = res(100, 120);
        check(s.under(), "under");
        eq("under 0.3 s", s.text());
        eq("under 0.2 s", res(0, 120).text());
        check(!res(5400, 120).under(), "not under");
    }

    private static void jumpStart() {
        SprintRun r = armed(kmh(60));
        r.lights(1000, 2000);
        r.read(1100, 0);
        r.read(1200, 1);
        r.read(1300, 70);
        eq(SprintRun.DONE, r.state());
        check(r.result().jumpStart, "marked Jump start");
        eq(1, r.stored().size());
        SprintRun ok = armed(kmh(60));
        ok.lights(1000, 2000);
        eq("Ready", ok.word(2999));
        eq("Go", ok.word(3000));
        ok.read(3100, 0);
        ok.read(3200, 1);
        ok.read(3300, 70);
        check(!ok.result().jumpStart, "after the lights it is a clean start");
    }

    private static void holds() {
        Set<Long> seen = new HashSet<>();
        for (long seed = 1; seed <= 200; seed++) {
            long h = SprintRun.hold(seed);
            check(h >= Theme.SPRINT_HOLD_MIN_MS && h <= Theme.SPRINT_HOLD_MAX_MS, "hold in range: " + h);
            seen.add(h);
        }
        check(seen.size() > 100, "the hold varies: " + seen.size());
        eq(SprintRun.hold(7), SprintRun.hold(7));
    }

    private static void fastSampling() {
        SprintRun r = new SprintRun(kmh(30), SprintMeasure.SPLIT_AUTO);
        r.gear(0, D);
        long t = 0;
        for (; t <= 1000; t += 20) {
            r.read(t, 0);
        }
        eq(SprintRun.ARMED, r.state());
        long carStart = t + 7;
        for (; r.state() == SprintRun.ARMED || r.state() == SprintRun.RUNNING; t += 20) {
            double v = t < carStart ? 0 : Math.min(31, 1 + (t - carStart) / 100);
            r.read(t, Math.floor(v));
        }
        eq(SprintRun.DONE, r.state());
        double u = r.updateMs();
        check(u >= 100 && u < 125, "U from the car's gap, not the setting: " + u);
        SprintResult s = r.result();
        check(s.accuracyMs >= 118 && s.accuracyMs < 160, "E " + s.accuracyMs);
        eq(1, s.digits());
        check(s.text().matches("\\d+\\.\\d s"), s.text());
    }

    /** A run with reads every {@code period} ms, the car changing value at the times in {@code change}; returns after DONE. */
    private static SprintRun driveCar(SprintMeasure m, long period, long[] change, long carStart) {
        SprintRun r = new SprintRun(m, SprintMeasure.SPLIT_AUTO);
        r.gear(0, D);
        long t = 0;
        for (; t <= 1000; t += period) {
            r.read(t, 0);
        }
        for (; r.state() == SprintRun.ARMED || r.state() == SprintRun.RUNNING; t += period) {
            int v = 0;
            for (int k = 0; k < change.length && change[k] + carStart <= t; k++) {
                v = k + 1;
            }
            r.read(t, v);
        }
        return r;
    }

    private static void accuracy() {
        SprintMeasure m = kmh(20);
        // s alone: every other gap is 200 ms, the start and end reads are 50 ms
        SprintRun a = new SprintRun(m, SprintMeasure.SPLIT_AUTO);
        a.gear(0, D);
        for (long t = 0; t <= 1000; t += 50) {
            a.read(t, 0);
        }
        a.read(1050, 1);
        long t = 1050;
        for (int v = 2; v <= 19; v++) {
            t += 200;
            a.read(t, v);
        }
        a.read(t + 50, 21);
        eq(SprintRun.DONE, a.state());
        near(a.updateMs() + 200, a.result().accuracyMs);
        // the end gap alone
        SprintRun e = new SprintRun(m, SprintMeasure.SPLIT_AUTO);
        e.gear(0, D);
        for (long u = 0; u <= 1000; u += 50) {
            e.read(u, 0);
        }
        e.read(1050, 1);
        long w = 1050;
        for (int v = 2; v <= 19; v++) {
            w += 50;
            e.read(w, v);
        }
        e.read(w + 300, 21);
        near(e.updateMs() + 300, e.result().accuracyMs);
        // the start gap alone
        SprintRun s = new SprintRun(m, SprintMeasure.SPLIT_AUTO);
        s.gear(0, D);
        for (long u = 0; u <= 1000; u += 50) {
            s.read(u, 0);
        }
        s.read(1300, 1);
        long z = 1300;
        for (int v = 2; v <= 21; v++) {
            z += 50;
            s.read(z, v);
        }
        near(s.updateMs() + 300, s.result().accuracyMs);
    }

    private static void realPattern() {
        long x = 99;
        long[] change = new long[100];
        long at = 0;
        for (int i = 0; i < change.length; i++) {
            x = x * 6364136223846793005L + 1442695040888963407L;
            at += 82 + (x >>> 40) % 419;
            change[i] = at;
        }
        int ok = 0;
        for (long carStart = 1031; carStart < 1031 + 50; carStart += 7) {
            SprintRun r = driveCar(kmh(100), 50, change, carStart);
            eq(SprintRun.DONE, r.state());
            double truth = change[99] - change[0];
            double err = Math.abs(r.result().timeMs - truth);
            check(err <= r.result().accuracyMs, "error " + err + " within E " + r.result().accuracyMs);
            check(r.result().accuracyMs < 1000, "a usable E");
            ok++;
        }
        check(ok >= 7, "swept the car phase");
    }

    private static void custom() {
        SprintMeasure c = SprintMeasure.custom(0, 1);
        eq(0, c.start);
        eq(2, c.end);
        c = SprintMeasure.custom(249, 10);
        eq(249, c.start);
        eq(250, c.end);
        c = SprintMeasure.custom(250, 300);
        eq(249, c.start);
        eq(250, c.end);
        c = SprintMeasure.custom(50, 100).withStart(120);
        eq(120, c.start);
        eq(121, c.end);
        c = SprintMeasure.custom(50, 100).withEnd(40);
        eq(39, c.start);
        eq(40, c.end);
        c = SprintMeasure.custom(5, 100).withEnd(1);
        eq(0, c.start);
        eq(2, c.end);
        for (int s = 0; s <= 260; s += 7) {
            for (int e = 0; e <= 260; e += 11) {
                SprintMeasure m = SprintMeasure.custom(s, e);
                check(m.end > m.start && m.end <= 250 && m.start >= 0 && (m.start != 0 || m.end >= 2), "valid " + s + "," + e);
            }
        }
        eq("50-51 km/h", SprintMeasure.custom(50, 51).label());
    }

    private static void presets() {
        List<SprintMeasure> all = SprintMeasure.presets();
        eq(19, all.size());
        eq("0-100 km/h", SprintMeasure.defaultMeasure().label());
        eq("0-60 mph", all.get(9).label());
        near(96.56064, all.get(9).endKmh());
        eq("[20, 40, 60, 80]", java.util.Arrays.toString(SprintMeasure.defaultMeasure().splits(SprintMeasure.SPLIT_AUTO)));
        eq("[10, 20, 30, 40, 50, 60, 70, 80, 90]", java.util.Arrays.toString(SprintMeasure.defaultMeasure().splits(SprintMeasure.SPLIT_EVERY_A)));
        eq("[20, 40, 60, 80]", java.util.Arrays.toString(SprintMeasure.defaultMeasure().splits(SprintMeasure.SPLIT_EVERY_B)));
        eq("[]", java.util.Arrays.toString(SprintMeasure.defaultMeasure().splits(SprintMeasure.SPLIT_OFF)));
        eq("[70, 80, 90]", java.util.Arrays.toString(all.get(11).splits(SprintMeasure.SPLIT_AUTO)));
        eq("[]", java.util.Arrays.toString(SprintMeasure.custom(50, 51).splits(SprintMeasure.SPLIT_AUTO)));
        for (SprintMeasure m : all) {
            check(m.splits(SprintMeasure.SPLIT_AUTO).length <= 4, "at most 5 rows: " + m.label());
        }
    }

    private static void closeMidRun() {
        SprintRun r = started(kmh(130));
        r.read(1300, 60);
        eq(1, r.splits().size());
        r.close();
        eq(SprintRun.CLOSED, r.state());
        check(r.stored().isEmpty(), "nothing stored");
        check(r.splits().isEmpty(), "splits neither");
        check(!r.fastSampling() && !r.reading(), "the sampler is off");
        r.read(1400, 90);
        eq(SprintRun.CLOSED, r.state());
        SprintRun lift = started(kmh(130));
        lift.read(1300, 60);
        lift.read(1400, 50);
        eq(SprintRun.STOPPED, lift.state());
        eq(1, lift.splits().size());
        eq("[0-50 km/h]", lift.stored().stream().map(s -> s.measure.label()).collect(java.util.stream.Collectors.toList()).toString());
        SprintRun left = started(kmh(130));
        left.read(1300, 60);
        left.stop(SprintRun.PAGE_LEFT);
        eq(SprintRun.STOPPED, left.state());
        check(!left.fastSampling(), "fast sampling off in the same call");
    }

    private static void closeAfterResult() {
        SprintRun r = started(kmh(100));
        r.read(1300, 50);
        r.read(1400, 101);
        SprintResult res = r.result();
        int n = r.stored().size();
        r.close();
        eq(SprintRun.CLOSED, r.state());
        check(r.result() == res && r.stored().size() == n && n > 0, "the result stands");
    }

    private static void launchJump() {
        SprintRun s = armed(SprintMeasure.custom(0, 5));
        s.read(1100, 0);
        s.read(1200, 3);
        eq(SprintRun.RUNNING, s.state());
        s.read(1300, 6);
        eq(SprintRun.DONE, s.state());
        for (SprintRun.Split sp : s.splits()) {
            check(s.splitMs(sp) >= 0, "split not below 0: " + s.splitMs(sp));
        }
        check(s.result().timeMs >= 0, "result not below 0: " + s.result().timeMs);
        SprintRun t = armed(SprintMeasure.custom(0, 2));
        t.read(1100, 0);
        t.read(1200, 3);
        eq(SprintRun.DONE, t.state());
        check(t.result().timeMs >= 0, "0-2 not below 0: " + t.result().timeMs);
        // 0 at 1100, 3 at 1200: T1 is 1100, 2 km/h is crossed at 1100 + 2/3 * 100
        near(1100, t.startMs());
        near(200.0 / 3, t.result().timeMs);
        for (SprintRun.Split sp : t.splits()) {
            check(t.splitMs(sp) >= 0, "split >= 0");
        }
        for (SprintResult x : t.stored()) {
            check(x.timeMs >= 0, "stored not below 0: " + x.timeMs);
        }
        t.read(1300, 3);
        for (long at = 1400; at <= 3600; at += 100) {
            t.read(at, 0);
        }
        t.gear(3700, D);
        t.read(3700, 0);
        eq(SprintRun.ARMED, t.state());
        t.read(3800, 0);
        t.read(3900, 3);
        eq(SprintRun.DONE, t.state());
        check(t.result().timeMs >= 0 && t.result().timeMs < 1000, "second run not below 0 or old: " + t.result().timeMs);
    }

    private static void startBackShift() {
        SprintRun j = armed(kmh(100));
        j.read(1100, 0);
        j.read(1200, 3);
        for (long at = 1500; at <= 2100; at += 300) {
            j.read(at, 3 + (int) ((at - 1200) / 300));
        }
        double u = j.updateMs();
        check(u > Theme.SPRINT_U_FLOOR_MS, "U above the floor: " + u);
        // SP15: the move back by (v-1)/v of U is at least half the 100 ms interval, so T1 stays at the last 0 read, never before it
        near(1100, j.startMs());
    }

    private static void creepAndArmedStop() {
        SprintRun five = started(kmh(100));
        five.read(1300, 5);
        five.read(1400, 0);
        eq(SprintRun.STOPPED, five.state());
        eq(SprintRun.LIFTED, five.cause());
        SprintRun four = started(kmh(100));
        four.read(1300, 4);
        four.read(1400, 0);
        eq(SprintRun.ARMED, four.state());
        SprintRun a = armed(kmh(100));
        a.stop(SprintRun.PAGE_LEFT);
        eq(SprintRun.ARMED, a.state());
        eq(SprintRun.CAUSE_NONE, a.cause());
    }

    private static void rollingSplitStored() {
        SprintRun r = new SprintRun(SprintMeasure.presets().get(14), SprintMeasure.SPLIT_EVERY_A);
        eq("100-200 km/h", r.measure().label());
        for (long t = 0; t <= 500; t += 100) {
            r.read(t, 95);
        }
        eq(SprintRun.ARMED, r.state());
        r.read(600, 99);
        r.read(700, 101);
        r.read(800, 130);
        r.read(900, 151);
        r.read(1000, 201);
        eq(SprintRun.DONE, r.state());
        List<String> got = new ArrayList<>();
        for (SprintResult s : r.stored()) {
            got.add(s.measure.label());
        }
        check(got.contains("100-150 km/h") && got.contains("100-200 km/h"), "stored " + got);
    }

    private interface Pass {
        /** Feeds one run's reads starting at {@code b} (ms, a read that is the first of the pass) and returns the time of the last read. */
        long go(SprintRun r, long b);
    }

    /** A rolling run armed by reads of {@code idle} km/h at 0..600 ms: the next read is at 700. */
    private static SprintRun rollArmed(SprintMeasure m, double idle) {
        SprintRun r = new SprintRun(m, SprintMeasure.SPLIT_AUTO);
        for (long t = 0; t <= 600; t += 100) {
            r.read(t, idle);
        }
        eq(SprintRun.ARMED, r.state());
        return r;
    }

    /** D and a read of {@code v} every 100 ms for {@code ms} from {@code from}; the run must be armed after; returns the last read time. */
    private static long settle(SprintRun r, long from, long ms, double v) {
        long t = from;
        for (; t < from + ms; t += 100) {
            r.gear(t, D);
            r.read(t, v);
        }
        eq(SprintRun.ARMED, r.state());
        return t - 100;
    }

    /** The pass as a first run, then the car settles for 1.5 s at {@code idle} and the same pass runs again from a later base. */
    private static void twice(SprintRun r, long b, double idle, Pass pass) {
        long last = pass.go(r, b);
        long again = settle(r, last + 100, 1500, idle) + 100;
        check(again > b, "later base");
        pass.go(r, again);
    }

    private static long x1(SprintRun r, long b) {
        r.read(b, 0);
        r.read(b + 100, 0);
        r.read(b + 200, 1);
        r.read(b + 300, 2);
        r.read(b + 400, 3);
        eq(SprintRun.DONE, r.state());
        // last 0 at b+100, first 1 at b+200: T1 = b+150; 3 km/h is the read at b+400: 250
        near(b + 150, r.startMs());
        near(250, r.result().timeMs);
        return b + 400;
    }

    private static long x2(SprintRun r, long b) {
        r.read(b, 0);
        r.read(b + 100, 3);
        // 0 at b, 3 at b+100: T1 = b (the middle minus 2/3 U is before b); 1, 2, 3 are crossed at b+33.3, b+66.7, b+100
        near(b, r.startMs());
        r.read(b + 200, 6);
        // 3 at b+100, 6 at b+200: 4 at b+133.3, 5 at b+166.7
        eq(SprintRun.DONE, r.state());
        double[] want = {100.0 / 3, 200.0 / 3, 100, 400.0 / 3};
        eq(4, r.splits().size());
        for (int i = 0; i < want.length; i++) {
            near(want[i], r.splitMs(r.splits().get(i)));
        }
        near(500.0 / 3, r.result().timeMs);
        return b + 200;
    }

    private static long x3(SprintRun r, long b) {
        for (int k = 0; k < 99; k++) {
            r.read(b + 100L * k, 98);
        }
        // 9.8 s at 98 (reads b..b+9800), then 99 at b+9900, 100 at b+10000, 101 at b+10100, 201 at b+10200
        r.read(b + 9900, 99);
        r.read(b + 10000, 100);
        eq(SprintRun.RUNNING, r.state());
        near(b + 10000, r.startMs());
        r.read(b + 10100, 101);
        r.read(b + 10200, 201);
        eq(SprintRun.DONE, r.state());
        // 200 km/h between 101 at b+10100 and 201 at b+10200: b+10100+99; start b+10000
        near(199, r.result().timeMs);
        return b + 10200;
    }

    private static long x4(SprintRun r, long b) {
        for (int k = 0; k <= 5; k++) {
            r.read(b + 100L * k, 98);
        }
        r.read(b + 600, 101);
        eq(SprintRun.RUNNING, r.state());
        // 98 at b+500, 101 at b+600: 100 is crossed at b+500 + 2/3 * 100
        near(b + 500 + 200.0 / 3, r.startMs());
        r.read(b + 700, 201);
        eq(SprintRun.DONE, r.state());
        // 101 at b+600, 201 at b+700: 200 at b+699
        near(b + 699 - (b + 500 + 200.0 / 3), r.result().timeMs);
        return b + 700;
    }

    private static long x5(SprintRun r, long b) {
        for (int k = 0; k < 300; k++) {
            r.read(b + 100L * k, 57);
        }
        r.read(b + 30000, 58);
        r.read(b + 30100, 59);
        r.read(b + 30200, 60);
        eq(SprintRun.RUNNING, r.state());
        // 59 at b+30100, 60 at b+30200: the start is the 60 read
        near(b + 30200, r.startMs());
        r.read(b + 30300, 61);
        r.read(b + 30400, 101);
        eq(SprintRun.DONE, r.state());
        // 61 at b+30300, 101 at b+30400: 100 at b+30300 + 39/40 * 100 = b+30397.5; start b+30200
        near(197.5, r.result().timeMs);
        return b + 30400;
    }

    private static long x6(SprintRun r, long b) {
        for (int k = 0; k < 100; k++) {
            r.read(b + 100L * k, 98);
        }
        // 98 at b+9900, 101 at b+10000: 100 is crossed at b+9900 + 2/3 * 100
        r.read(b + 10000, 101);
        eq(SprintRun.RUNNING, r.state());
        near(b + 9900 + 200.0 / 3, r.startMs());
        r.read(b + 10100, 103);
        eq(SprintRun.DONE, r.state());
        // 101 at b+10000, 103 at b+10100: 102 at b+10050; 10050 - 9966.67 = 83.3
        near(b + 10050 - (b + 9900 + 200.0 / 3), r.result().timeMs);
        check(r.result().timeMs < 200, "about one read interval: " + r.result().timeMs);
        return b + 10100;
    }

    private static void x7() {
        SprintRun r = armed(kmh(100));
        long b = 1100;
        r.read(b, 0);
        r.read(b + 100, 0);
        r.read(b + 200, 1);
        r.read(b + 300, 2);
        eq(SprintRun.RUNNING, r.state());
        // four reads missed: the next read is 500 ms after the 2 at b+300
        r.read(b + 800, 60);
        eq(SprintRun.STOPPED, r.state());
        eq(SprintRun.NO_SPEED, r.cause());
        check(r.stored().isEmpty() && r.result() == null && r.splits().isEmpty(), "nothing stored, no crossing over the gap");
        long next = settle(r, b + 900, 1500, 0) + 100;
        r.read(next, 0);
        r.read(next + 100, 0);
        r.read(next + 200, 1);
        eq(SprintRun.RUNNING, r.state());
        // the second run's start is its own 0 -> 1: the middle of next+100 and next+200
        near(next + 150, r.startMs());
        check(r.splits().isEmpty() && r.result() == null, "nothing left over");
    }

    private static void gapWhileArmed() {
        SprintRun r = armed(kmh(100));
        // standing: last 0 at 1000, nothing until 25 km/h at 3000 (SP15b G2: no run, waits for the stop)
        r.read(3000, 25);
        eq(SprintRun.WAITING, r.state());
        check(r.result() == null && r.stored().isEmpty() && r.splits().isEmpty(), "nothing stored from the pair");
        eq("Speed lost, stop to re-arm", r.word(3000));
        long t = settle(r, 3100, 1100, 0);
        r.read(t + 100, 1);
        eq(SprintRun.RUNNING, r.state());
        near(t + 50, r.startMs());
        // rolling: 98 at 700, then 140 at 2700
        SprintRun q = rollArmed(SprintMeasure.custom(100, 200), 90);
        q.read(700, 98);
        q.read(2700, 140);
        eq(SprintRun.WAITING, q.state());
        check(q.result() == null && q.stored().isEmpty() && q.splits().isEmpty(), "nothing stored from the pair");
        for (long u = 2800; u <= 3300; u += 100) {
            q.read(u, 90);
        }
        eq(SprintRun.ARMED, q.state());
        q.read(3400, 98);
        q.read(3500, 101);
        eq(SprintRun.RUNNING, q.state());
        near(3400 + 200.0 / 3, q.startMs());
    }

    private static boolean lostFlag(SprintRun r) {
        try {
            java.lang.reflect.Field f = SprintRun.class.getDeclaredField("lost");
            f.setAccessible(true);
            return f.getBoolean(r);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void nothingStored(SprintRun r) {
        check(r.result() == null && r.stored().isEmpty() && r.splits().isEmpty(), "no run, nothing stored");
    }

    private static void g1() {
        SprintRun r = armed(kmh(100));
        r.read(3000, 0);
        eq(SprintRun.ARMED, r.state());
        eq("Ready", r.word(3000));
        r.read(3100, 1);
        eq(SprintRun.RUNNING, r.state());
        near(3050, r.startMs());
    }

    private static void g2() {
        SprintRun r = armed(kmh(100));
        r.read(3000, 25);
        eq(SprintRun.WAITING, r.state());
        eq("Speed lost, stop to re-arm", r.word(3000));
        nothingStored(r);
    }

    private static void g3() {
        SprintRun r = rollArmed(SprintMeasure.custom(100, 200), 90);
        r.read(2700, 95);
        eq(SprintRun.ARMED, r.state());
        eq("Speed lost, re-armed", r.word(2700));
        nothingStored(r);
        r.read(2800, 101);
        eq(SprintRun.RUNNING, r.state());
        near(2700 + 500.0 / 6, r.startMs());
    }

    private static void g4() {
        for (double v : new double[] {100, 140}) {
            SprintRun r = rollArmed(SprintMeasure.custom(100, 200), 90);
            r.read(2700, v);
            eq(SprintRun.WAITING, r.state());
            eq("Speed lost, slow below 98 to re-arm", r.word(2700));
            nothingStored(r);
        }
    }

    /** SP15c: a lost word that is still set when the run rests is gone once the car moves (RESTING to WAITING), so the next word is the plain one. */
    private static void restingClearsLost() {
        SprintRun r = rollArmed(SprintMeasure.custom(100, 200), 90);
        r.read(2700, 95);
        eq("Speed lost, re-armed", r.word(2700));
        r.tick(600 + Theme.SPRINT_REST_MS);
        eq(SprintRun.RESTING, r.state());
        r.read(600 + Theme.SPRINT_REST_MS + 100, 120);
        eq(SprintRun.WAITING, r.state());
        eq("Slow down below 98", r.word(600 + Theme.SPRINT_REST_MS + 100));
    }

    private static void g5() {
        SprintRun r = armed(kmh(100));
        r.read(1499, 25);
        eq(SprintRun.RUNNING, r.state());
        SprintRun q = rollArmed(SprintMeasure.custom(100, 200), 90);
        q.read(1099, 140);
        eq(SprintRun.RUNNING, q.state());
    }

    private static void g6() {
        SprintRun r = armed(kmh(100));
        r.read(1500, 25);
        eq(SprintRun.WAITING, r.state());
        SprintRun q = rollArmed(SprintMeasure.custom(100, 200), 90);
        q.read(1100, 140);
        eq(SprintRun.WAITING, q.state());
        nothingStored(r);
        nothingStored(q);
    }

    private static void g7() {
        SprintRun r = armed(kmh(100));
        r.lights(1000, 5000);
        r.read(3000, 0);
        eq(SprintRun.LIGHTS, r.state());
        eq("Ready", r.word(3000));
        r.read(5000, 25);
        eq(SprintRun.WAITING, r.state());
        eq("Speed lost, stop to re-arm", r.word(5000));
        nothingStored(r);
        SprintRun q = rollArmed(SprintMeasure.custom(100, 200), 90);
        q.lights(600, 5000);
        q.read(2700, 95);
        eq(SprintRun.LIGHTS, q.state());
        eq("Speed lost, re-armed", q.word(2700));
        SprintRun p = rollArmed(SprintMeasure.custom(100, 200), 90);
        p.lights(600, 5000);
        p.read(2700, 140);
        eq(SprintRun.WAITING, p.state());
        eq("Speed lost, slow below 98 to re-arm", p.word(2700));
        nothingStored(p);
    }

    private static void g8() {
        // arm() clears it
        SprintRun r = armed(kmh(100));
        r.read(3000, 25);
        check(lostFlag(r), "set by the gap");
        settle(r, 3100, 1100, 0);
        check(!lostFlag(r), "cleared by arm()");
        eq("Ready", r.word(4200));
        // begin() clears it
        SprintRun q = rollArmed(SprintMeasure.custom(100, 200), 90);
        q.read(2700, 95);
        check(lostFlag(q), "set by the gap");
        q.read(2800, 101);
        eq(SprintRun.RUNNING, q.state());
        check(!lostFlag(q), "cleared by begin()");
        // Stop clears it
        SprintRun s = rollArmed(SprintMeasure.custom(100, 200), 90);
        s.lights(600, 5000);
        s.read(2700, 95);
        check(lostFlag(s), "set by the gap");
        s.stop(SprintRun.NO_SPEED);
        eq(SprintRun.STOPPED, s.state());
        check(!lostFlag(s), "cleared by stop");
    }

    private static void g9() {
        SprintRun r = armed(kmh(2));
        r.read(1100, 0);
        r.read(1200, 0);
        r.read(1600, 4);
        eq(SprintRun.DONE, r.state());
        check(!r.splits().isEmpty(), "a split is crossed");
        for (SprintRun.Split s : r.splits()) {
            check(r.splitMs(s) >= 0, "split " + s.speed + " at " + r.splitMs(s));
        }
        check(r.result().timeMs >= 0, "result " + r.result().timeMs);
    }

    private static void g10() {
        // refuter-09: 25 at 3000 then 30..100; 140 at 2700 then 145..200
        SprintRun r = armed(kmh(100));
        r.read(3000, 25);
        for (int i = 1; i <= 15; i++) {
            r.read(3000 + 100L * i, 25 + 5 * i);
            check(r.state() != SprintRun.RUNNING && r.state() != SprintRun.DONE, "no run at read " + i);
        }
        nothingStored(r);
        SprintRun q = rollArmed(SprintMeasure.custom(100, 200), 90);
        q.read(2700, 140);
        for (int i = 1; i <= 12; i++) {
            q.read(2700 + 100L * i, 140 + 5 * i);
            check(q.state() != SprintRun.RUNNING && q.state() != SprintRun.DONE, "no run at read " + i);
        }
        nothingStored(q);
        // refuter-07 (gapWhileArmed) also stores nothing
        SprintRun a = armed(kmh(100));
        a.read(3000, 25);
        nothingStored(a);
        SprintRun b = rollArmed(SprintMeasure.custom(100, 200), 90);
        b.read(700, 98);
        b.read(2700, 140);
        nothingStored(b);
    }

    private static void x7Split() {
        SprintRun r = armed(kmh(130));
        r.read(1100, 0);
        r.read(1200, 1);
        r.read(1300, 60);
        check(!r.splits().isEmpty(), "a split is crossed");
        r.read(1800, 70);
        eq(SprintRun.STOPPED, r.state());
        eq(SprintRun.NO_SPEED, r.cause());
        check(!r.stored().isEmpty(), "the crossed split is stored (SP13)");
    }

    private static void x8Splits() {
        SprintRun r = armed(kmh(6));
        r.read(1100, 0);
        r.read(1200, 0);
        r.read(1600, 4);
        r.read(1700, 8);
        eq(SprintRun.DONE, r.state());
        check(!r.splits().isEmpty(), "splits crossed");
        for (SprintRun.Split s : r.splits()) {
            check(r.splitMs(s) >= 0, "split " + s.speed + " at " + r.splitMs(s));
        }
    }

    private static long x8(SprintRun r, long b) {
        r.read(b, 0);
        r.read(b + 100, 0);
        // four reads missed (400 ms gap, under the 500 ms stop): 0 at b+100, 4 at b+500
        r.read(b + 500, 4);
        eq(SprintRun.RUNNING, r.state());
        // U is still the floor 100: T1 = b+300 - 3/4 * 100 = b+225, held at the 1 km/h point b+100 + 400/4 = b+200
        near(b + 200, r.startMs());
        r.read(b + 600, 8);
        eq(SprintRun.DONE, r.state());
        // edges at the middle b+300 and at b+550: U = 250; T1 = b+300 - 3/4 * 250 = b+112.5, inside b+100 .. b+200
        near(b + 112.5, r.startMs());
        // 4 at b+500, 8 at b+600: 6 at b+550; 550 - 112.5 = 437.5 from T1
        near(437.5, r.result().timeMs);
        // E = U 250 + the largest of s (the 90th percentile of 400, 100 is 400), the start gap 400 and the end gap 100
        near(650, r.result().accuracyMs);
        return b + 600;
    }

    private static void x9() {
        Pass pass = (r, b) -> {
            r.read(b, 95);
            r.read(b + 100, 99);
            r.read(b + 200, 101);
            r.read(b + 300, 130);
            r.read(b + 400, 151);
            return b + 400;
        };
        SprintRun alone = rollArmed(SprintMeasure.custom(100, 150), 90);
        SprintRun inside = new SprintRun(SprintMeasure.custom(100, 200), SprintMeasure.SPLIT_EVERY_A);
        for (long t = 0; t <= 600; t += 100) {
            inside.read(t, 90);
        }
        long b = 700;
        for (int round = 0; round < 2; round++) {
            pass.go(alone, b);
            pass.go(inside, b);
            eq(SprintRun.DONE, alone.state());
            eq(SprintRun.RUNNING, inside.state());
            SprintRun.Split s150 = null;
            for (SprintRun.Split sp : inside.splits()) {
                if (sp.speed == 150) {
                    s150 = sp;
                }
            }
            check(s150 != null, "the 150 split");
            // 99 at b+100, 101 at b+200: start b+150; 130 at b+300, 151 at b+400: 150 at b+300 + 20/21 * 100; the same reads give the same time
            near(150 + 2000.0 / 21, alone.result().timeMs);
            near(alone.result().timeMs, inside.splitMs(s150));
            inside.read(b + 500, 201);
            eq(SprintRun.DONE, inside.state());
            settle(alone, b + 500, 1500, 90);
            b = settle(inside, b + 600, 1500, 90) + 100;
        }
    }

    private static void x10() {
        SprintRun p = armed(kmh(3));
        long last = x1(p, 1100);
        long b = settle(p, last + 100, 20000, 0) + 100;
        p.read(b, 0);
        p.read(b + 100, 2);
        p.read(b + 200, 4);
        eq(SprintRun.DONE, p.state());
        // 0 at b, 2 at b+100: T1 = b; 3 km/h between 2 at b+100 and 4 at b+200: b+150
        near(b, p.startMs());
        near(150, p.result().timeMs);
        SprintRun c = rollArmed(SprintMeasure.custom(60, 100), 50);
        long end = x5(c, 700);
        long b2 = settle(c, end + 100, 20000, 50) + 100;
        c.read(b2, 59);
        c.read(b2 + 100, 61);
        eq(SprintRun.RUNNING, c.state());
        // 59 then 61: 60 at b2+50, whatever the first run read
        near(b2 + 50, c.startMs());
        c.read(b2 + 200, 101);
        near(39.0 / 40 * 100 + 50, c.result().timeMs);
    }

    private static long x11pass(SprintRun r, long from) {
        // armed at from, resting after 300 s of 50 km/h
        long t = from;
        r.read(t, 50);
        for (int k = 0; k < 3100 && r.state() != SprintRun.RESTING; k++, t += 100) {
            r.read(t, 50);
        }
        eq(SprintRun.RESTING, r.state());
        long tap = t;
        r.rearm(tap);
        eq(SprintRun.ARMED, r.state());
        r.read(tap + 100, 59);
        r.read(tap + 200, 61);
        eq(SprintRun.RUNNING, r.state());
        // 59 at tap+100, 61 at tap+200: 60 at tap+150, not at the tap
        near(tap + 150, r.startMs());
        r.read(tap + 300, 101);
        eq(SprintRun.DONE, r.state());
        // 61 at tap+200, 101 at tap+300: 100 at tap+297.5; start tap+150
        near(147.5, r.result().timeMs);
        return tap + 300;
    }

    private static void x11() {
        SprintRun r = rollArmed(SprintMeasure.custom(60, 100), 50);
        long last = x11pass(r, 700);
        long again = settle(r, last + 100, 1500, 50) + 100;
        x11pass(r, again);
    }

    private static void noClock() throws Exception {
        for (String f : new String[] {"SprintRun", "SprintMeasure", "SprintResult"}) {
            String code = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/" + f + ".java")), java.nio.charset.StandardCharsets.UTF_8);
            code = code.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "");
            for (String bad : new String[] {"currentTimeMillis", "nanoTime", "SystemClock", "Anim", "android.", "new Date", "Calendar"}) {
                check(!code.contains(bad), f + " must not use " + bad);
            }
        }
    }
}
