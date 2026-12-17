package com.zkerhub.link.readings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * The Regen sweep step (power-bar D24, D24a, D24b; refuter-31 rows 1 to 26): name selection, rounds, change-only records, the
 * round-robin fallback, the caps, the time stamps, the hidden answers on every background step, and the source rules.
 */
final class RegenSweepTests {
    private RegenSweepTests() {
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

    static void runAll(Path probeDir) throws Exception {
        names();
        selection();
        stepDefinition();
        roundsAndHeader();
        roundRobin();
        changeOnly();
        caps();
        endsWithTheStep();
        stamps();
        answersHidden();
        finishedAndLate();
        pedalsAndMatched();
        offSwitchQuestion();
        errorLine();
        calibrationError();
        textAndNoMatched();
        sources(probeDir);
    }

    /* ---- fakes */

    private static final class FakeScheduler implements NavSweep.Scheduler {
        final List<Long> delays = new ArrayList<>();
        final List<Runnable> queue = new ArrayList<>();
        boolean stopped;
        final Fake clock;

        FakeScheduler(Fake clock) {
            this.clock = clock;
        }

        @Override
        public void run(long delayMs, Runnable r) {
            if (stopped) {
                return;
            }
            delays.add(delayMs);
            delayList.add(delayMs);
            queue.add(r);
        }

        final List<Long> delayList = new ArrayList<>();

        @Override
        public void stop() {
            stopped = true;
            queue.clear();
        }

        /** Runs the next task after its delay in virtual time; false when nothing is queued. */
        boolean next() {
            if (queue.isEmpty()) {
                return false;
            }
            long d = delays.remove(0);
            Runnable r = queue.remove(0);
            clock.now += d;
            r.run();
            return true;
        }
    }

    private static class Fake implements RegenSweep.Source {
        long now;
        long msPerRead;
        final Map<Integer, String> values = new HashMap<>();
        final Map<Integer, Integer> reads = new HashMap<>();
        int total;
        /** Every value changes on every read of it (the cap tests). */
        boolean churn;
        int churnLength;

        @Override
        public EcarxReader.Reading read(VehicleSignals.Signal s) {
            total++;
            now += msPerRead;
            int n = reads.merge(s.id, 1, Integer::sum);
            String v = values.get(s.id);
            if (churn) {
                StringBuilder sb = new StringBuilder().append(n);
                while (sb.length() < churnLength) {
                    sb.append('x');
                }
                v = sb.toString();
            }
            return v == null ? new EcarxReader.Reading("0", null, 0) : new EcarxReader.Reading(v, null, 0);
        }

        GuidedSession.Clock clock() {
            return new GuidedSession.Clock() {
                @Override
                public long now() {
                    return now;
                }
            };
        }
    }

    private static VehicleSignals.Signal sig(String name, int id) {
        return new VehicleSignals.Signal(name, VehicleSignals.Kind.FUNCTION, id, 0, name);
    }

    private static List<VehicleSignals.Signal> pool(int n, String name) {
        List<VehicleSignals.Signal> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(sig("ICharging." + name + "_" + i, 0x30000000 + (i << 8)));
        }
        return out;
    }

    private static int indexOf(String id) {
        for (int i = 0; i < GuidedSession.STEPS.size(); i++) {
            if (GuidedSession.STEPS.get(i).id.equals(id)) {
                return i;
            }
        }
        throw new AssertionError("no step " + id);
    }

    private static List<String> lines(Capture c, String endpoint) {
        List<String> out = new ArrayList<>();
        for (String line : c.toJsonLines(Capture.Profile.FULL, 0).replace("\\\"", "\"").split("\n")) {
            if (line.contains("\"endpoint\":\"" + endpoint)) {
                out.add(line);
            }
        }
        return out;
    }

    /** A real session on the Regen step with a sweep wired to it the way the screen wires it. */
    private static final class Rig {
        final Fake f = new Fake();
        final Capture c = new Capture(0, "t");
        final GuidedSession g = new GuidedSession(c, f.clock(), f.clock());
        final FakeScheduler sch = new FakeScheduler(f);
        RegenSweep sweep;

        Rig(List<VehicleSignals.Signal> fixed, List<VehicleSignals.Signal> matched) {
            this(fixed, matched, 1_800_000L);
        }

        Rig(List<VehicleSignals.Signal> fixed, List<VehicleSignals.Signal> matched, long limit) {
            this(fixed, matched, limit, RegenSweep.MAX_RECORDS, RegenSweep.MAX_BYTES);
        }

        Rig(List<VehicleSignals.Signal> fixed, List<VehicleSignals.Signal> matched, long limit, int maxRecords, long maxBytes) {
            g.startUnchecked(indexOf("regenSweep"), Collections.<GuidedSession.Watch>emptyList(), null, null, 3_600_000L, limit);
            sweep = new RegenSweep(c, f.clock(), f.clock(), "regenSweep", f, fixed, matched, limit, sch, new NavSweep.Host() {
                @Override
                public boolean over() {
                    return !g.running() || g.enforceDeadline();
                }

                @Override
                public boolean whileRunning(Runnable body) {
                    return g.whileRunning(body);
                }

                @Override
                public void end(String reason) {
                    g.stopStep("regenSweep", reason);
                }
            }, maxRecords, maxBytes);
            g.beforeEnd(new Runnable() {
                @Override
                public void run() {
                    sweep.writeEnd();
                }
            });
        }

        void rounds(int n) {
            sweep.begin();
            sch.next();   // the calibration and the header
            for (int i = 0; i < n && sch.next(); i++) {
                // one round each
            }
        }
    }

    /* ---- rows */

    /** Row 2: the token rule, not a substring. */
    static void names() {
        for (String yes : new String[] {"CURRENT", "BATT_CURRENT_X", "TORQUE_REQ", "MOTOR_POWER", "ENERGY_FLOW", "KW_X", "X_KW", "REGEN", "REGEN_LEVEL",
                "REGENERATION_MODE", "regen_level", "Max_Power_Set", "CURRENT_GEAR"}) {
            check(RegenSweep.nameMatches(yes), yes);
        }
        for (String no : new String[] {"BACKWARD", "POWERFUL", "EMPOWER", "CURRENTLY", "TORQUES", "KWH", "ENERGYX", "GEAR", "SPEED", "XREGEN", "ENERGIE"}) {
            check(!RegenSweep.nameMatches(no), no);
        }
    }

    /** Rows 1, 3, 15: what is selected, once; the fixed ids always; names listed in the header. */
    static void selection() {
        List<VehicleSignals.Signal> readable = new ArrayList<>();
        readable.add(sig("ICharging.FUNC_BACKWARD_X", 0x30000100));
        readable.add(sig("ICharging.FUNC_CURRENT_LEVEL", 0x30000200));
        readable.add(sig("IHybrid.FUNC_POWER_SET_MODE", 0x30000300));
        readable.add(sig("IHybrid.FUNC_POWER_SET_MODE", 0x30000300));   // the same id twice: once
        readable.add(sig("ISensor.SENSOR_REGEN_LEVEL", 0x30000400));
        readable.add(sig("ISensor.SENSOR_PRIVATE_VIN_KW", 0x30000500));   // a private-looking name stays out
        List<VehicleSignals.Signal> fixed = RegenSweep.fixedSignals(readable);
        List<VehicleSignals.Signal> matched = RegenSweep.matchedSignals(readable, fixed);
        Set<String> names = new TreeSet<>();
        for (VehicleSignals.Signal s : matched) {
            names.add(s.key);
        }
        eq(new TreeSet<>(Arrays.asList("ICharging.FUNC_CURRENT_LEVEL", "IHybrid.FUNC_POWER_SET_MODE", "ISensor.SENSOR_REGEN_LEVEL")), names);
        // D24: speed, the pedals, the power flow and its siblings are fixed, every round (row 15: never in the round-robin pool)
        Set<Integer> ids = new TreeSet<>();
        for (VehicleSignals.Signal s : fixed) {
            ids.add(s.id);
        }
        for (int id : new int[] {0x00100100, 0x00101400, 0x00101300, 0x24010100, 0x24010102, 0x24010103, 0x2401010E, 0x2401010F, 0x24010110,
                0xA0008005, 0x24140200, 0x24150200, 0x24215C00, 0x20020500, 0x22050300}) {
            check(ids.contains(id), "fixed id " + Integer.toHexString(id));
        }
        eq(15, fixed.size());
        // A fixed id that the support check also listed is not read twice
        List<VehicleSignals.Signal> again = new ArrayList<>(readable);
        again.add(sig("ISensor.SENSOR_POWER_FLOW", 0x24010100));
        eq(matched.size(), RegenSweep.matchedSignals(again, fixed).size());
        // The set is fixed at the start: a later change of the support list does not reach a built sweep
        Fake f = new Fake();
        RegenSweep s = new RegenSweep(new Capture(0, "t"), f.clock(), f.clock(), "regenSweep", f, fixed, matched, 1, new FakeScheduler(f), null);
        readable.add(sig("ICharging.FUNC_TORQUE_MORE", 0x30000600));
        eq(3, s.matched().size());
    }

    /** Rows 4, 6: the one new background id, the 30 minute default, the text. */
    static void stepDefinition() {
        GuidedSession.Step step = GuidedSession.STEPS.get(indexOf("regenSweep"));
        eq("Regen sweep (driving)", step.title);
        check(step.regen && step.driving && !step.drive && !step.sweep && !step.explore && !step.chargeWatch, "flags");
        check(GuidedSession.allowsBackgroundWatch(step) && GuidedSession.watchDefaultOn(step), "background, starts On");
        eq(1_800_000L, GuidedSession.defaultWatchMs(step));
        eq(1_800_000L, GuidedSession.limitFor(step, 12345));
        eq(1_800_000L, GuidedSession.limitFor(step, 0));
        for (long ms : GuidedSession.WATCH_LENGTHS_MS) {
            eq(ms, GuidedSession.limitFor(step, ms));
            check(step.instructionFor(ms).contains("after " + (ms / 60_000) + " minutes"), "text names " + ms);
        }
        eq(Arrays.asList(300_000L, 600_000L, 900_000L, 1_800_000L), GuidedSession.WATCH_LENGTHS_MS);
        String t = step.instruction;
        for (String must : new String[] {"Parked in P", "choose the length", "Start watching", "Background watch on", "just drive", "steady cruise",
                "hard accelerate", "gentle lift-off", "strong lift-off", "light brake", "hard brake", "downhill coast", "about 10 seconds",
                "Never tap this screen while driving", "optional", "passenger", "photograph", "regen bar", "Finished driving"}) {
            check(t.toLowerCase().contains(must.toLowerCase()), "text says: " + must);
        }
        eq(Arrays.asList("Cruise", "Hard accelerate", "Gentle lift-off", "Strong lift-off", "Light brake", "Hard brake", "Coast downhill",
                "Regen setting changed"), GuidedSession.REGEN_TAPS);
        eq(300_000L, GuidedSession.defaultWatchMs(GuidedSession.STEPS.get(indexOf("drive"))));
        eq(600_000L, GuidedSession.defaultWatchMs(GuidedSession.STEPS.get(indexOf("navSweep"))));
        for (GuidedSession.Step s : GuidedSession.STEPS) {
            check(s.regen == "regenSweep".equals(s.id), s.id);
        }
    }

    /** Rows 12, 17: the round time is measured, and the header carries the selection. */
    static void roundsAndHeader() {
        List<VehicleSignals.Signal> fixed = RegenSweep.fixedSignals(Collections.<VehicleSignals.Signal>emptyList());
        List<VehicleSignals.Signal> matched = pool(4, "CURRENT");
        Rig r = new Rig(fixed, matched);
        r.f.msPerRead = 5;
        r.rounds(10);
        check(!r.sweep.roundRobin() && r.sweep.perRound() == 4, "19 ids at 5 ms = 95 ms fits the 100 ms target: every id every round");
        eq(10, r.sweep.rounds());
        List<String> header = lines(r.c, RegenSweep.HEADER);
        eq(1, header.size());
        String h = header.get(0);
        check(h.contains("\"mode\":\"all\"") && h.contains("\"targetMs\":100") && h.contains("\"limitMs\":1800000") && h.contains("\"calibrationMs\":95"), h);
        check(h.contains("0x00101400 accelerator") || h.contains("0x00101400"), h);
        check(h.contains("0x00100100 speed") && h.contains("ICharging.CURRENT_0") && h.contains("ICharging.CURRENT_3"), "ids and names: " + h);
        check(h.contains("CURRENT") && h.contains("TORQUE") && h.contains("POWER") && h.contains("ENERGY") && h.contains("KW") && h.contains("REGEN*"), "tokens: " + h);
        r.g.stop("done");
        List<String> end = lines(r.c, RegenSweep.END);
        eq(1, end.size());
        check(end.get(0).contains("\"rounds\":10") && end.get(0).contains("\"meanMs\":95") && end.get(0).contains("\"maxMs\":95"), "mean and max are the injected round time: " + end.get(0));
        // Rounds start 100 ms after the last started (95 ms of reading, 5 ms wait): no gap over a second
        check(end.get(0).contains("\"maxGapMs\":100") && end.get(0).contains("\"gapsOver1s\":0"), end.get(0));
        // The summary comes before the end marker, so nothing follows it
        String all = r.c.toJsonLines(Capture.Profile.FULL, 0);
        check(all.indexOf("probe:regenEnd") < all.indexOf("\"answer\":\"done\""), "the end line comes before the end marker");
        // A stall (the screen sleeping) shows as a long gap
        Rig slow = new Rig(fixed, matched);
        slow.f.msPerRead = 1;
        slow.rounds(3);
        slow.f.now += 5_000;
        slow.sch.next();
        slow.g.stop("done");
        check(lines(slow.c, RegenSweep.END).get(0).contains("\"gapsOver1s\":1") && lines(slow.c, RegenSweep.END).get(0).contains("\"maxGapMs\":5100"), lines(slow.c, RegenSweep.END).get(0));
    }

    /** Rows 13, 15: slow rounds keep the fixed ids every round and spread the name-matched ones. */
    static void roundRobin() {
        List<VehicleSignals.Signal> fixed = RegenSweep.fixedSignals(Collections.<VehicleSignals.Signal>emptyList());
        List<VehicleSignals.Signal> matched = pool(60, "TORQUE");
        Rig r = new Rig(fixed, matched);
        r.f.msPerRead = 5;
        r.rounds(24);
        check(r.sweep.roundRobin(), "15 + 60 ids at 5 ms are over 100 ms");
        eq(5, r.sweep.perRound());   // (100 - 75) / 5
        eq(24, r.sweep.rounds());
        for (VehicleSignals.Signal s : fixed) {
            eq(24 + 1, (int) r.f.reads.get(s.id));   // every round, plus the calibration read
        }
        for (VehicleSignals.Signal s : matched) {
            eq(2 + 1, (int) r.f.reads.get(s.id));   // 24 rounds x 5 = 120 reads over 60 ids: twice each, plus the calibration read
        }
        String h = lines(r.c, RegenSweep.HEADER).get(0);
        check(h.contains("\"mode\":\"round-robin\"") && h.contains("\"fixedEveryRound\":true") && h.contains("\"matchedPerRound\":5")
                && h.contains("\"roundsPerSweep\":12"), h);
        // Each round took about the target: the next one follows at once
        check(r.sch.delayList.get(r.sch.delayList.size() - 1) == 0, "a round of 100 ms is followed at once");
    }

    /** Row 14: only changes are written; the first round writes everything it read. */
    static void changeOnly() {
        List<VehicleSignals.Signal> fixed = RegenSweep.fixedSignals(Collections.<VehicleSignals.Signal>emptyList());
        Rig r = new Rig(fixed, Collections.<VehicleSignals.Signal>emptyList());
        r.f.values.put(0x00101400, "0");
        r.sweep.begin();
        r.sch.next();   // calibration
        r.sch.next();   // round 1
        eq(15, r.sweep.records());   // every fixed id once
        r.sch.next();   // round 2: nothing changed
        eq(15, r.sweep.records());
        r.f.values.put(0x00101400, "37");
        r.sch.next();
        eq(16, r.sweep.records());
        List<String> accel = lines(r.c, "ecarx:sensorValue:0x00101400");
        eq(2, accel.size());
        check(accel.get(1).contains("\"before\":\"0\"") && accel.get(1).contains("\"after\":\"37\"") && accel.get(1).contains("\"sinceMarkerMs\":200"),
                "a change carries before, after and its time: " + accel.get(1));
        check(accel.get(0).contains("\"before\":null") && accel.get(0).contains("\"sinceMarkerMs\":0"), accel.get(0));
        r.g.stop("done");
    }

    /** Row 16: 30 minutes at 10 Hz; the run's own caps, "dropped N", the step goes on. */
    static void caps() {
        List<VehicleSignals.Signal> fixed = RegenSweep.fixedSignals(Collections.<VehicleSignals.Signal>emptyList());
        List<VehicleSignals.Signal> none = Collections.<VehicleSignals.Signal>emptyList();
        // The real caps, every value changing every round: whichever of 60,000 records and 8 MB comes first, and the written text stays under 8 MB
        Rig r = new Rig(fixed, none);
        r.f.churn = true;
        r.sweep.begin();
        while (r.g.running() && r.sch.next()) {
            // until the limit ends the step
        }
        check(!r.g.running() && "timeout".equals(r.g.lastEnd()), "the 30 minute limit ended it, not the cap");
        eq(18_000, r.sweep.rounds());
        check(r.sweep.records() <= RegenSweep.MAX_RECORDS && r.sweep.dropped() > 0, "capped: " + r.sweep.records());
        eq(18_000 * 15, r.sweep.records() + r.sweep.dropped());   // every change is either written or counted
        String end = lines(r.c, RegenSweep.END).get(0);
        check(end.contains("\"dropped\":" + r.sweep.dropped()) && end.contains("\"records\":" + r.sweep.records()) && end.contains("\"rounds\":18000"), end);
        eq(1, lines(r.c, RegenSweep.HEADER).size());
        String text = r.c.toJsonLines(Capture.Profile.FULL, 0);
        check(text.contains("\"answer\":\"timeout\""), "the end marker is still written");
        check(text.length() <= RegenSweep.MAX_BYTES, "the capture stays under 8 MB: " + text.length());
        // The record cap alone: 1000 records, then only counting; the step goes on to its limit
        Rig n = new Rig(fixed, none, 1_800_000L, 1000, RegenSweep.MAX_BYTES);
        n.f.churn = true;
        n.sweep.begin();
        while (n.g.running() && n.sch.next()) {
            // until the limit ends the step
        }
        eq(1000, n.sweep.records());
        eq(18_000 * 15 - 1000, n.sweep.dropped());
        eq(18_000, n.sweep.rounds());
        check(lines(n.c, RegenSweep.END).get(0).contains("\"dropped\":" + (18_000 * 15 - 1000)), "dropped is told");
        // The byte cap alone, with long values: fewer records, never over
        Rig b = new Rig(fixed, none);
        b.f.churn = true;
        b.f.churnLength = 120;
        b.sweep.begin();
        while (b.g.running() && b.sch.next()) {
            // until the limit ends the step
        }
        check(b.sweep.records() < RegenSweep.MAX_RECORDS && b.sweep.dropped() > 0, "bytes ran out before records: " + b.sweep.records());
        check(b.c.toJsonLines(Capture.Profile.FULL, 0).length() <= RegenSweep.MAX_BYTES, "long values stay under 8 MB");
        eq(18_000, b.sweep.rounds());   // the step went on to its limit
    }

    /** Rows 5, 7, 8: what ends the sweep, and that it stops reading when it does. */
    static void endsWithTheStep() {
        List<VehicleSignals.Signal> fixed = RegenSweep.fixedSignals(Collections.<VehicleSignals.Signal>emptyList());
        // The off switch, Exit, "Finished driving" or a new run: the step stops, and no read follows
        Rig r = new Rig(fixed, Collections.<VehicleSignals.Signal>emptyList());
        r.rounds(3);
        int before = r.f.total;
        r.g.stop("watch off");
        r.sweep.close();
        check(!r.sch.next(), "nothing is queued after the step ended");
        eq(before, r.f.total);
        // Without close(), a round that finds the step over reads nothing and writes nothing
        Rig o = new Rig(fixed, Collections.<VehicleSignals.Signal>emptyList());
        o.rounds(3);
        o.g.stop("app left");
        int reads = o.f.total;
        int records = o.sweep.records();
        o.sweep.round();
        eq(reads, o.f.total);
        eq(records, o.sweep.records());
        // The limit by the monotonic clock: the sweep itself asks, so a late timer still ends it
        Rig t = new Rig(fixed, Collections.<VehicleSignals.Signal>emptyList(), 300_000L);
        t.sweep.begin();
        t.sch.next();
        t.f.now += 400_000;
        t.sch.next();
        check(!t.g.running() && "timeout".equals(t.g.lastEnd()), "ended by the limit");
        eq(0, t.sweep.rounds());
        check(t.g.lateOpen(indexOf("regenSweep")), "the question can be answered late");
    }

    /** Rows 18, 19: time stamps in any order, repeatable, never ending the step, capped. */
    static void stamps() {
        List<VehicleSignals.Signal> fixed = RegenSweep.fixedSignals(Collections.<VehicleSignals.Signal>emptyList());
        Rig r = new Rig(fixed, Collections.<VehicleSignals.Signal>emptyList());
        r.rounds(2);
        r.f.now += 10_000;
        check(r.g.tap("Cruise").startsWith("Recorded: Cruise at "), "recorded");
        r.g.tap("Cruise");
        r.g.tap("Cruise");
        r.g.tap("Hard brake");
        List<String> taps = lines(r.c, GuidedSession.REGEN_TAP);
        eq(4, taps.size());
        check(taps.get(0).contains("\"after\":\"Cruise\"") && taps.get(3).contains("\"after\":\"Hard brake\"") && taps.get(0).contains("\"sinceMarkerMs\":"), taps.get(0));
        check(r.g.running(), "a stamp never ends the step");
        eq(0, lines(r.c, GuidedSession.DRIVE_TAP).size());
        // Only the Regen labels; the drive step's labels are not accepted here, and the Regen labels not in the drive step
        eq(GuidedSession.TAP_ENDED, r.g.tap("Navigation started"));
        eq(GuidedSession.TAP_ENDED, r.g.tap("Something else"));
        for (int i = 0; i < GuidedSession.MAX_DRIVE_TAPS; i++) {
            r.g.tap("Light brake");
        }
        eq(GuidedSession.TAP_FULL, r.g.tap("Light brake"));
        check(r.g.running(), "a full list never ends the step");
        eq(GuidedSession.MAX_DRIVE_TAPS, r.g.driveTaps());
        r.g.stop("done");
        eq(GuidedSession.TAP_ENDED, r.g.tap("Cruise"));   // the step is over and has no open question
        Capture c = new Capture(0, "t");
        GuidedSession g = new GuidedSession(c, () -> 0L, () -> 0L);
        g.startUnchecked(indexOf("drive"), Collections.<GuidedSession.Watch>emptyList(), null, null, 3_600_000L, 1_800_000L);
        eq(GuidedSession.TAP_ENDED, g.tap("Cruise"));
        check(g.tap("Navigation started").startsWith("Recorded"), "the drive step keeps its own labels");
        g.stop("done");
    }

    /** Rows 20 to 22: every background step hides its question while it runs and refuses an answer. */
    static void answersHidden() {
        for (int i = 0; i < GuidedSession.STEPS.size(); i++) {
            GuidedSession.Step s = GuidedSession.STEPS.get(i);
            Capture c = new Capture(0, "t");
            GuidedSession g = new GuidedSession(c, () -> 0L, () -> 0L);
            g.startUnchecked(i, Collections.<GuidedSession.Watch>emptyList(), null, null, 3_600_000L, 1_800_000L);
            GuidedSession.Answered a = g.answer(s.answers.get(0));
            if (GuidedSession.allowsBackgroundWatch(s)) {
                eq(GuidedSession.Answered.REFUSED, a);
                check(g.running(), s.id + " goes on after a refused answer");
                check(!c.toJsonLines(Capture.Profile.FULL, 0).contains("\"answer\":\"" + s.answers.get(0) + "\""), s.id + " recorded nothing");
                g.stop("done");
            } else {
                eq(GuidedSession.Answered.RECORDED, a);
                check(!g.running(), s.id + " (in front) still ends on its answer");
            }
        }
    }

    /** Rows 23, 24: "Finished" stops the step and then the question takes a normal answer; the time limit still takes a late one. */
    static void finishedAndLate() {
        for (int i = 0; i < GuidedSession.STEPS.size(); i++) {
            GuidedSession.Step s = GuidedSession.STEPS.get(i);
            if (!GuidedSession.allowsBackgroundWatch(s)) {
                continue;
            }
            Capture c = new Capture(0, "t");
            long[] now = {0};
            GuidedSession g = new GuidedSession(c, () -> now[0], () -> now[0]);
            g.startUnchecked(i, Collections.<GuidedSession.Watch>emptyList(), null, null, 3_600_000L, 1_800_000L);
            g.stopStep(s.id, GuidedSession.FINISHED);
            check(!g.running() && "finished".equals(g.lastEnd()) && g.lateOpen(i), s.id + " finished, question open");
            eq(GuidedSession.Answered.RECORDED, g.answer(s.answers.get(0)));
            String out = c.toJsonLines(Capture.Profile.FULL, 0);
            check(out.contains("\"answer\":\"finished\"") && out.contains("\"answer\":\"" + s.answers.get(0) + "\"") && !out.contains("\"late\":true"),
                    s.id + ": the answer is a normal one, not late: " + out);
            if (s.question2 != null) {
                eq(GuidedSession.Answered.RECORDED, g.answer(s.answers.get(0)));   // the second after-question has its own answer
            }
            eq(GuidedSession.Answered.REFUSED, g.answer(s.answers.get(0)));   // once
            // The time limit: a late answer, as before
            g.startUnchecked(i, Collections.<GuidedSession.Watch>emptyList(), null, null, 3_600_000L, 1_800_000L);
            now[0] += 1_800_001;
            g.enforceDeadline();
            check(!g.running() && "timeout".equals(g.lastEnd()), s.id + " timeout");
            eq(GuidedSession.Answered.LATE, g.answer(s.answers.get(0)));
            check(c.toJsonLines(Capture.Profile.FULL, 0).contains("\"late\":true"), s.id + " late marker");
        }
        // A step in front is not affected: "finished" is not its reason
        GuidedSession g = new GuidedSession(new Capture(0, "t"), () -> 0L, () -> 0L);
        g.startUnchecked(indexOf("gear"), Collections.<GuidedSession.Watch>emptyList(), null, null, 3_600_000L, 120_000L);
        g.stopStep("gear", GuidedSession.FINISHED);
        check(!g.lateOpen(indexOf("gear")), "no open question for a step in front");
    }

    /** D24d: the pedals (and speed) are read by value, the way the app reads them, even when the support list holds them as events. */
    static void pedalsAndMatched() {
        List<VehicleSignals.Signal> readable = new ArrayList<>();
        readable.add(new VehicleSignals.Signal("ISensor.SENSOR_TYPE_ACCELERATOR_PEDAL", VehicleSignals.Kind.SENSOR_EVENT, 0x00101400, 0, ""));
        readable.add(new VehicleSignals.Signal("ISensor.SENSOR_TYPE_BRAKE_PEDAL", VehicleSignals.Kind.SENSOR_EVENT, 0x00101300, 0, ""));
        for (List<VehicleSignals.Signal> from : Arrays.asList(readable, Collections.<VehicleSignals.Signal>emptyList())) {
            for (VehicleSignals.Signal s : RegenSweep.fixedSignals(from)) {
                if (s.id == 0x00101400 || s.id == 0x00101300 || s.id == 0x00100100) {
                    eq(VehicleSignals.Kind.SENSOR_VALUE, s.kind);
                    eq("ecarx:sensorValue:" + VehicleSignals.hex(s.id), s.endpoint());
                }
            }
        }
    }

    /** D24c: the off switch leaves the question open like Finished, and the answer is a normal one. */
    static void offSwitchQuestion() {
        int i = indexOf("regenSweep");
        Capture c = new Capture(0, "t");
        GuidedSession g = new GuidedSession(c, () -> 0L, () -> 0L);
        g.startUnchecked(i, Collections.<GuidedSession.Watch>emptyList(), null, null, 3_600_000L, 1_800_000L);
        g.stopStep("regenSweep", GuidedSession.WATCH_OFF);
        check(!g.running() && g.lateOpen(i), "the off switch leaves the question open");
        eq(GuidedSession.Answered.RECORDED, g.answer(GuidedSession.STEPS.get(i).answers.get(0)));
        check(!c.toJsonLines(Capture.Profile.FULL, 0).contains("\"late\":true"), "a normal answer, not late");
        // Exit still closes it
        g.startUnchecked(i, Collections.<GuidedSession.Watch>emptyList(), null, null, 3_600_000L, 1_800_000L);
        g.stop("app left");
        check(!g.lateOpen(i), "leaving the app leaves nothing open");
    }

    /** D24c: a round that throws writes an error line before the sweep closes. */
    static void errorLine() {
        Fake f = new Fake();
        Capture c = new Capture(0, "t");
        final int[] asks = {0};
        FakeScheduler sch = new FakeScheduler(f);
        RegenSweep s = new RegenSweep(c, f.clock(), f.clock(), "regenSweep", f, RegenSweep.fixedSignals(Collections.<VehicleSignals.Signal>emptyList()),
                Collections.<VehicleSignals.Signal>emptyList(), 1_800_000L, sch, new NavSweep.Host() {
                    @Override
                    public boolean over() {
                        if (++asks[0] == 3) {
                            throw new IllegalStateException("boom");
                        }
                        return false;
                    }

                    @Override
                    public boolean whileRunning(Runnable body) {
                        body.run();
                        return true;
                    }

                    @Override
                    public void end(String reason) {
                    }
                });
        s.begin();
        while (sch.next()) {
            // the calibration, the header, two rounds, then the one that throws
        }
        eq(1, lines(c, RegenSweep.ERROR).size());
        check(lines(c, RegenSweep.ERROR).get(0).contains("boom"), lines(c, RegenSweep.ERROR).toString());
        check(sch.stopped, "the sweep closed after the error");
    }

    /** D24e (plant P12): a calibration that throws writes an error line and closes the sweep. */
    static void calibrationError() {
        Fake f = new Fake();
        Capture c = new Capture(0, "t");
        FakeScheduler sch = new FakeScheduler(f);
        RegenSweep s = new RegenSweep(c, f.clock(), f.clock(), "regenSweep", f, RegenSweep.fixedSignals(Collections.<VehicleSignals.Signal>emptyList()),
                Collections.<VehicleSignals.Signal>emptyList(), 1_800_000L, sch, new NavSweep.Host() {
                    @Override
                    public boolean over() {
                        throw new IllegalStateException("calibration boom");
                    }

                    @Override
                    public boolean whileRunning(Runnable body) {
                        body.run();
                        return true;
                    }

                    @Override
                    public void end(String reason) {
                    }
                });
        s.begin();
        while (sch.next()) {
            // only the calibration is queued
        }
        eq(1, lines(c, RegenSweep.ERROR).size());
        check(lines(c, RegenSweep.ERROR).get(0).contains("calibration boom"), lines(c, RegenSweep.ERROR).toString());
        check(sch.stopped, "closed after the calibration error");
        eq(0, s.rounds());
    }

    /** D24d, D24e (plant P1): with no name-matched ids only the fixed ids are read, and the step text promises nothing else. */
    static void textAndNoMatched() {
        List<VehicleSignals.Signal> fixed = RegenSweep.fixedSignals(Collections.<VehicleSignals.Signal>emptyList());
        Rig r = new Rig(fixed, Collections.<VehicleSignals.Signal>emptyList());
        r.rounds(3);
        check(r.f.total > 0 && r.f.total % fixed.size() == 0, "only the fixed ids are read: " + r.f.total + " reads of " + fixed.size());
        for (Integer id : r.f.reads.keySet()) {
            boolean known = false;
            for (VehicleSignals.Signal s : fixed) {
                known |= s.id == id;
            }
            check(known, "an id outside the fixed set was read: " + id);
        }
        String t = GuidedSession.STEPS.get(indexOf("regenSweep")).instruction;
        check(t.contains("Run all checks first. Try each of these"), "the text asks only for the checks first");
        for (String gone : new String[] {"every supported", "current, torque", "power and regen reading"}) {
            check(!t.contains(gone), "the text no longer promises: " + gone);
        }
    }

    /* ---- sources */

    private static String code(Path p) throws IOException {
        String s = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
        s = s.replaceAll("(?s)/\\*.*?\\*/", " ");
        return s.replaceAll("(?m)//.*$", " ");
    }

    /** Rows 1, 25, 26: the sweep reads through its one Source and names nothing that writes, asks for attention or opens a network. */
    static List<String> sweepIssues(String code) {
        List<String> out = new ArrayList<>();
        for (String banned : new String[] {"Activity", "Handler", "Looper", "android.", "Toast", "Dialog", "MediaPlayer", "ToneGenerator", "Vibrator",
                "Notification", "WindowManager", "java.net", "Socket", "URL", "invoke(", "getMethod", "getDeclaredMethod", "Class.forName", "setFunctionValue",
                "setCustomize", "setSensor", "WakeLock", "reader.", "EcarxReader.function", "CarSensors.read"}) {
            if (code.contains(banned)) {
                out.add("names " + banned);
            }
        }
        if (Pattern.compile("\\.set[A-Z]\\w*\\(").matcher(code.replace("scheduler.", "")).find()) {
            out.add("calls a setter");
        }
        return out;
    }

    private static String flat(String s) {
        return s.replaceAll("\\s+", "");
    }

    /** Rows 5, 8, 20, 21, 25: the screen's wiring, pinned in the source the way the other screens are. */
    static List<String> screenIssues(String mainCode) {
        String m = flat(mainCode);
        List<String> out = new ArrayList<>();
        String[] pins = {
            // 20/21: the question and the answers wait for the stop; Start never shows them on a background step
            "finalbooleanbackground=GuidedSession.allowsBackgroundWatch(step);finalbooleanquestionShown=!background||late;",
            "answers.setVisibility(resumed&&questionShown?View.VISIBLE:View.GONE);",
            "if(!background){answers.setVisibility(View.VISIBLE);}",
            "question.setVisibility(questionShown?View.VISIBLE:View.GONE);",
            // the stop shows them: the time limit, and the Finished button
            "liveView.setText(\"Watchingstoppedatthetimelimit.Answerwhenyou'reparked.\");showQuestion();",
            "guided.stopStep(step.id,GuidedSession.FINISHED);if(guided.lateOpen(index)){",
            // the whole off-switch branch (D24e): both lines, then the question or the steps
            "guided.stopStep(running.id,GuidedSession.WATCH_OFF);showWatch(\"Backgroundwatchoff.\");if(guided.lateOpen(session.stepIndex)){"
                    + "if(liveView!=null){liveView.setText(\"Watchingstopped.Answerwhenyou'reparked.\");}showQuestion();}else{endStep(session.stepIndex);}",
            // no name-matched id is read by the screen's wiring (D24d)
            "fixed,Collections.<VehicleSignals.Signal>emptyList(),GuidedSession.limitFor(step,chosenLimitMs)",
            "finishView=button(step.regen?\"Finisheddriving\":\"Finished\"",
            "finishView.setVisibility(resumed&&!late?View.VISIBLE:View.GONE);",
            // 5, 8: the off switch ends it, Start forces it On, the finish chain closes it, the summary comes before the end marker
            "if(step.sweep||step.regen){session.watchSwitchOn=true;",
            "running!=null&&(running.sweep||running.regen)",
            "if(regenRun!=null){regenRun.close();}",
            "guided.beforeEnd(newRunnable(){@Overridepublicvoidrun(){regenRun.writeEnd();",
            "regenRun.begin();",
            "finalRegenSweepregenRun=step.regen?startRegen(step,chosenMs[0]):null;",
            "step.regen?newArrayList<GuidedSession.Watch>()",
            "finalList<String>tapLabels=step.regen?GuidedSession.REGEN_TAPS:GuidedSession.DRIVE_TAPS;",
            "step.regen?GuidedSession.REGEN_TAP_HEADING:GuidedSession.TAP_HEADING",
            // the reader is reached only through the one Source
            "newRegenSweep.Source(){@OverridepublicEcarxReader.Readingread(VehicleSignals.Signals){returns.read(car);}}"};
        for (String pin : pins) {
            if (!m.contains(pin)) {
                out.add("missing: " + pin);
            }
        }
        // 25: nothing in the regen wiring asks for attention
        int from = m.indexOf("privateRegenSweepstartRegen(");
        int to = m.indexOf("privateSwitchaddWatchSwitch(");
        if (from < 0 || to < from) {
            out.add("startRegen not found");
        } else if (m.substring(from, to).contains("matchedSignals")) {
            out.add("startRegen reads name-matched ids");
        } else if (m.substring(from, to).contains("Toast") || m.substring(from, to).contains("Dialog")) {
            out.add("startRegen asks for attention");
        }
        return out;
    }

    static void sources(Path probeDir) throws IOException {
        Path dir = probeDir.resolve("src/com/zkerhub/link/readings");
        String sweep = code(dir.resolve("RegenSweep.java"));
        eq(Collections.<String>emptyList(), sweepIssues(sweep));
        for (String plant : new String[] {"x.setFunctionValue(1, 2);", "car.setCustomizeFunctionValue(1, 2, 3);", "m.invoke(a);", "Toast.makeText(a, b, c);",
                "new AlertDialog.Builder(a);", "new ToneGenerator(1, 2);", "reader.function(1);", "url = new URL(a);", "r.setValue(1);"}) {
            check(!sweepIssues(sweep + " " + plant).isEmpty(), "planted in RegenSweep: " + plant);
        }
        String main = code(dir.resolve("MainActivity.java"));
        eq(Collections.<String>emptyList(), screenIssues(main));
        // Plants: each pin fails when its line is changed
        String[][] plants = {
            {"final boolean questionShown = !background || late;", "final boolean questionShown = true;"},
            {"if (!background) {\n                    answers.setVisibility(View.VISIBLE);\n                }", "answers.setVisibility(View.VISIBLE);"},
            {"if (regenRun != null) {\n                            regenRun.close();\n                        }", ""},
            {"(running.sweep || running.regen)", "(running.sweep)"},
            {"guided.stopStep(running.id, GuidedSession.WATCH_OFF);", "guided.stop(\"watch off\");"},
            {"if (step.sweep || step.regen) {", "if (step.sweep) {"},
            {"showWatch(\"Background watch off.\");\n", ""},
            {"if (liveView != null) {\n                        liveView.setText(\"Watching stopped. Answer when you're parked.\");\n                    }\n", ""},
            {"guided.lateOpen(session.stepIndex)) {\n                    if (liveView", "guided.lateOpen(session.stepIndex) || true) {\n                    if (liveView"},
            {"Collections.<VehicleSignals.Signal>emptyList(), GuidedSession.limitFor(step, chosenLimitMs)", "RegenSweep.matchedSignals(readable, fixed), GuidedSession.limitFor(step, chosenLimitMs)"}};
        for (String[] p : plants) {
            check(main.contains(p[0]), "plant target present: " + p[0]);
            check(!screenIssues(main.replace(p[0], p[1])).isEmpty(), "planted in MainActivity: " + p[0]);
        }
        // Row 4: the allow list is exactly eight ids; a ninth is seen (the list itself is ProbeTests.backgroundWatchIds)
        String guided = code(dir.resolve("GuidedSession.java"));
        Set<String> ids = ProbeTests.backgroundWatchIds(guided);
        eq(new TreeSet<>(Arrays.asList("acLimit", "drive", "everyValue", "explore", "factory360", "navSweep", "rawCapture", "regenSweep", "sentry", "signSpeed", "turnSignal")), ids);
        check(!ids.equals(ProbeTests.backgroundWatchIds(guided.replace("\"regenSweep\".equals(step.id);", "\"regenSweep\".equals(step.id) || \"gear\".equals(step.id);")))
                , "a ninth id is seen");
        // The summary hook is run before the end marker, in the session itself
        check(flat(guided).contains("Runnablesummary=ending;ending=null;if(summary!=null){try{summary.run();"), "the session runs the summary first");
        check(flat(guided).indexOf("summary.run();") < flat(guided).indexOf("capture.marker(clock.now(),current.id,currentIndex,current.instructionFor(limitMs),current.question,answer"),
                "before the end marker");
    }
}
