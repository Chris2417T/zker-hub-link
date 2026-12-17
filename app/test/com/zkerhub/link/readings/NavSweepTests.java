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
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Navigation sweep step (N-PROBE-1, N-PROBE-2): the diff and volatile-key logic as pure functions, the marks against a
 * fake car and fake Settings, the P-only rule, the step's text, and the source rules for the one file that reads Settings.
 */
final class NavSweepTests {
    /** The Navigation sweep's place in GuidedSession.STEPS (the Regen sweep follows it); stepDefinition checks the id. */
    private static final int NAV = 8;

    private NavSweepTests() {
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
        keys();
        planAndClean();
        takeAndBudget();
        diffAndVolatile();
        passes();
        oneInFlight();
        passBudget();
        volatileCap();
        runCap();
        labels();
        fastAfterGuidance();
        routeEndedPass();
        volatileWithMarks();
        volatileChangeCaps();
        routeEndedWindow();
        startOutsideP();
        failedPass();
        failedLaterPass();
        takeStopsMidPass();
        leavingP();
        endsMidPass();
        limitMidPass();
        closeOnEveryEnd();
        stopStepAndLock();
        oneReaderAtATime();
        settingValues();
        snapshotSize();
        stepDefinition();
        backgroundSteps();
        sources(probeDir);
    }

    /* ---- fakes */

    private static VehicleSignals.Signal fn(String name, int id) {
        return new VehicleSignals.Signal(name, VehicleSignals.Kind.FUNCTION, id, 0, name);
    }

    private static UnnamedScan.Named named(int... functions) {
        UnnamedScan.Named n = new UnnamedScan.Named();
        for (int id : functions) {
            n.functions.add(id);
            n.all.add(id);
        }
        return n;
    }

    private static final class FakeScheduler implements NavSweep.Scheduler {
        final List<Long> delays = new ArrayList<>();
        final List<Runnable> queue = new ArrayList<>();
        boolean stopped;

        @Override
        public void run(long delayMs, Runnable r) {
            delays.add(delayMs);
            queue.add(r);
        }

        @Override
        public void stop() {
            stopped = true;
        }

        void runAll() {
            // Only what is queued now: a task queued by one of these (the control read) waits for the next call
            List<Runnable> now = new ArrayList<>(queue);
            queue.clear();
            for (Runnable r : now) {
                r.run();
            }
        }
    }

    private static class Fake implements NavSweep.Source {
        final Map<String, String> ecarx = new HashMap<>();
        final Map<String, String> settings = new TreeMap<>();
        String gear = "2097712";
        boolean gearFails;
        int reads;
        int settingsReads;
        long now;
        Runnable onRead;
        long msPerRead;

        @Override
        public EcarxReader.Reading read(VehicleSignals.Signal s) {
            reads++;
            now += msPerRead;
            if (onRead != null) {
                onRead.run();
            }
            String v = ecarx.get(NavSweep.keyOf(s));
            return v == null ? new EcarxReader.Reading(null, "no such value", 0) : new EcarxReader.Reading(v, null, 0);
        }

        @Override
        public EcarxReader.Reading gear() {
            return gearFails ? new EcarxReader.Reading(null, "interface unavailable", 0) : new EcarxReader.Reading(gear, null, 0);
        }

        @Override
        public Map<String, String> settings(List<String> notes) {
            settingsReads++;
            return new TreeMap<>(settings);
        }
    }

    private static final int BCM_TURN = 0x21051100;
    private static final String BCM_TURN_KEY = "ecarx:fn:0x21051100";
    private static final String UNNAMED_KEY = "ecarx:fn:0x21051300";

    /** One named reading, one private-looking named reading, and a group where 32 items are unnamed. */
    private static List<VehicleSignals.Signal> plan() {
        List<VehicleSignals.Signal> readable = new ArrayList<>();
        readable.add(fn("IBCM.FUNC_LIGHT_TURN", BCM_TURN));
        readable.add(fn("IBCM.FUNC_USER_ACCOUNT", 0x21051200));
        return NavSweep.plan(readable, named(BCM_TURN, 0x21051200));
    }

    private static Fake car() {
        Fake f = new Fake();
        f.ecarx.put(BCM_TURN_KEY, "0");
        f.ecarx.put(UNNAMED_KEY, "5");
        f.settings.put("settings:global:airplane_mode_on", "0");
        f.settings.put("settings:system:screen_brightness", "120");
        f.settings.put("settings:secure:clock_tick", "t0");
        return f;
    }

    private static List<String> lines(Capture c, String endpoint) {
        List<String> out = new ArrayList<>();
        // The values are JSON text inside the line's own JSON: unescape the quotes so the keys read plainly
        for (String line : c.toJsonLines(Capture.Profile.FULL, 0).replace("\\\"", "\"").split("\n")) {
            if (line.contains("\"endpoint\":\"" + endpoint)) {
                out.add(line);
            }
        }
        return out;
    }

    /* ---- pure functions */

    static void keys() {
        eq("ecarx:fn:0x21051100", NavSweep.keyOf(fn("A.FUNC_X", 0x21051100)));
        eq("ecarx:fn:0x21020100:0x00000004", NavSweep.keyOf(new VehicleSignals.Signal("A.FUNC_Y", VehicleSignals.Kind.FUNCTION_ZONE, 0x21020100, 4, "")));
        eq("ecarx:fn:0x24140200:0x80000000:f", NavSweep.keyOf(new VehicleSignals.Signal("A.FUNC_Z", VehicleSignals.Kind.CUSTOMIZE, 0x24140200, 0x80000000, "")));
        eq("ecarx:sensor:0x00200200", NavSweep.keyOf(new VehicleSignals.Signal("A.SENSOR_TYPE_G", VehicleSignals.Kind.SENSOR_EVENT, 0x00200200, 0, "")));
        eq("ecarx:sensor:0x00100100:v", NavSweep.keyOf(new VehicleSignals.Signal("A.SENSOR_TYPE_S", VehicleSignals.Kind.SENSOR_VALUE, 0x00100100, 0, "")));
        eq(Arrays.asList("Guidance was on", "Route ended"), NavSweep.MARKS);
        eq("1 No route", NavSweep.START_LABEL);
        eq(10_000L, NavSweep.PERIOD_MS);
        eq(3_000L, NavSweep.FAST_PERIOD_MS);
        eq(90_000L, NavSweep.FAST_WINDOW_MS);
        eq(3, NavSweep.VOLATILE_PASSES);
        eq(2, NavSweep.LEAVE_READS);
        eq(4000, NavSweep.MAX_RUN_CHANGES);
        eq(20_000L, NavSweep.PASS_BUDGET_MS);
        check(NavSweep.inPark(new EcarxReader.Reading("2097712", null, 0)), "P is 2097712");
        for (String other : new String[] {"2097728", "2097680", "2097696", "", "null", "0"}) {
            check(!NavSweep.inPark(new EcarxReader.Reading(other, null, 0)), "not P: " + other);
        }
        check(!NavSweep.inPark(new EcarxReader.Reading(null, "boom", 0)), "an unreadable gear is not P");
        check(!NavSweep.inPark(null), "no reading is not P");
    }

    static void planAndClean() {
        List<VehicleSignals.Signal> p = plan();
        // The private-looking name is left out; the unnamed items 0x01..0x22 minus the named 0x11 and 0x12 stay
        int unnamed = 0;
        Set<String> seen = new TreeSet<>();
        for (VehicleSignals.Signal s : p) {
            check(seen.add(NavSweep.keyOf(s)), "one read per key: " + NavSweep.keyOf(s));
            check(!s.key.contains("ACCOUNT"), "private name skipped");
            if (s.key.equals(NavSweep.UNNAMED_KEY)) {
                unnamed++;
                check((s.id & 0xFF) == 0 && (s.id >>> 16) == 0x2105, "unnamed ids are item slots of a known group");
                check(((s.id >>> 8) & 0xFF) != 0x11 && ((s.id >>> 8) & 0xFF) != 0x12, "no named item is asked as unnamed");
            }
        }
        eq(1 + 32, p.size());   // the named one, plus items 1..0x22 minus 0x11 and 0x12 (the private name still counts as named)
        eq(32, unnamed);
        // Sensors are read as an event and as a value
        UnnamedScan.Named s = new UnnamedScan.Named();
        s.sensors.add(0x00200200);
        s.all.add(0x00200200);
        int ev = 0;
        int val = 0;
        for (VehicleSignals.Signal x : NavSweep.plan(Collections.<VehicleSignals.Signal>emptyList(), s)) {
            ev += x.kind == VehicleSignals.Kind.SENSOR_EVENT ? 1 : 0;
            val += x.kind == VehicleSignals.Kind.SENSOR_VALUE ? 1 : 0;
        }
        check(ev > 0 && ev == val, "each unnamed sensor slot is read twice: " + ev + "/" + val);
        // Controls: the eight impossible ids
        eq(UnnamedScan.CONTROLS, NavSweep.controls(named(BCM_TURN)).size());
        // Settings names that could hold an identifier or a credential are never read
        for (String bad : new String[] {"android_id", "bluetooth_name", "wifi_on", "device_name", "user_setup_complete", "lock_screen_owner_info_email", "location_mode"}) {
            check(NavSettings.skip(bad), "skipped: " + bad);
        }
        for (String ok : new String[] {"airplane_mode_on", "screen_brightness", "navi_guidance"}) {
            check(!NavSettings.skip(ok), "read: " + ok);
        }
        check(NavSettings.skip(null), "no name, no read");

        // Cleaning: unnamed ids keep numbers and flags, never text; named values are clipped; arrays by size only
        eq("5", NavSweep.clean(true, "5"));
        eq("-1", NavSweep.clean(true, "-1"));
        eq("2.5", NavSweep.clean(true, "2.5"));
        eq("true", NavSweep.clean(true, "true"));
        eq("text skipped (10)", NavSweep.clean(true, "VIN1234ABC"));
        eq("VIN1234ABC", NavSweep.clean(false, "VIN1234ABC"));
        eq("bytes", NavSweep.clean(false, "[B@1f2e3d"));
        eq("bytes", NavSweep.clean(true, "[B@1f2e3d"));
        eq(121, NavSweep.clean(false, new String(new char[500]).replace('\0', 'x')).length());
        eq("!no such value", NavSweep.clean(true, "!no such value"));
    }

    static void takeAndBudget() {
        Fake f = car();
        NavSweep.Snap snap = NavSweep.take(f, plan(), NavSweep.controls(named(BCM_TURN)), () -> f.now, NavSweep.PASS_BUDGET_MS);
        check(snap.complete && snap.stoppedBy == null, "a fast pass completes");
        eq("0", snap.values.get(BCM_TURN_KEY));
        eq("5", snap.values.get(UNNAMED_KEY));
        eq("120", snap.values.get("settings:system:screen_brightness"));
        eq(3, snap.settings);
        eq(33, snap.ecarx);
        check(snap.values.get("ecarx:fn:0x21051200") == null, "the private-looking name was never read");
        // 8 impossible ids, none with a value here
        eq(0, snap.controlsWithValue);
        eq(8, snap.controlsRead);
        f.ecarx.clear();
        for (VehicleSignals.Signal c : NavSweep.controls(named(BCM_TURN))) {
            f.ecarx.put(NavSweep.keyOf(c), "7");
        }
        eq(8, NavSweep.take(f, plan(), NavSweep.controls(named(BCM_TURN)), () -> f.now, NavSweep.PASS_BUDGET_MS).controlsWithValue);
        // The 20 s budget stops it, says so, and the settings are in before any slow read
        Fake slow = car();
        slow.msPerRead = 1000;
        NavSweep.Snap cut = NavSweep.take(slow, plan(), NavSweep.controls(named(BCM_TURN)), () -> slow.now, NavSweep.PASS_BUDGET_MS);
        check(!cut.complete && "time".equals(cut.stoppedBy), "stopped by time");
        check(slow.reads <= 8 + 21, "reads stay near the budget: " + slow.reads);
        eq(3, cut.settings);
        // A key cap
        Fake wide = new Fake();
        for (int i = 0; i < NavSweep.MAX_KEYS + 50; i++) {
            wide.settings.put("settings:global:k" + i, "v");
        }
        NavSweep.Snap capped = NavSweep.take(wide, Collections.<VehicleSignals.Signal>emptyList(), Collections.<VehicleSignals.Signal>emptyList(), () -> 0, 1000);
        eq(NavSweep.MAX_KEYS, capped.values.size());
        check(!capped.complete && "keys".equals(capped.stoppedBy), "stopped by the key cap");
    }

    private static NavSweep.Snap snap(boolean complete, String... kv) {
        NavSweep.Snap s = new NavSweep.Snap();
        s.complete = complete;
        for (int i = 0; i < kv.length; i += 2) {
            s.values.put(kv[i], kv[i + 1]);
        }
        return s;
    }

    static void diffAndVolatile() {
        NavSweep.Snap a = snap(true, "a", "1", "b", "2", "gone", "x", "tick", "t0");
        NavSweep.Snap b = snap(true, "a", "1", "b", "3", "new", "y", "tick", "t1");
        TreeMap<String, String[]> d = NavSweep.diff(a, b);
        eq(Arrays.asList("b", "gone", "new", "tick"), new ArrayList<>(d.keySet()));
        eq("2", d.get("b")[0]);
        eq("3", d.get("b")[1]);
        eq(null, d.get("new")[0]);
        eq(null, d.get("gone")[1]);
        // A pass that stopped early did not read everything: a key missing from it is not a change, a new key is
        TreeMap<String, String[]> partialAfter = NavSweep.diff(a, snap(false, "a", "1", "b", "3"));
        eq(Arrays.asList("b"), new ArrayList<>(partialAfter.keySet()));
        TreeMap<String, String[]> partialBefore = NavSweep.diff(snap(false, "a", "1"), b);
        check(!partialBefore.containsKey("new") && !partialBefore.containsKey("gone"), "keys the cut pass never reached are unknown, not new");
        check(partialBefore.containsKey("b") == false, "b was not in the cut pass");
        // Volatile keys are those that change between the first three passes, in either direction (passes() runs it end to end)
        eq(new TreeSet<>(Arrays.asList("tick", "only1", "only2")), NavSweep.diff(snap(true, "a", "1", "tick", "t0", "only1", "x"),
                snap(true, "a", "1", "tick", "t1", "only2", "y")).keySet());
        // Dropping them keeps the stable changes
        TreeMap<String, String[]> kept = NavSweep.dropKeys(d, Collections.singleton("tick"));
        eq(Arrays.asList("b", "gone", "new"), new ArrayList<>(kept.keySet()));
        eq(4, d.size());   // the input is not changed
    }

    /* ---- the passes (N-PROBE-5, N-PROBE-6) */

    /** The running step as the sweep sees it: ends when asked, runs bodies only while it has not ended. */
    private static final class Host implements NavSweep.Host {
        boolean over;
        final List<String> ended = new ArrayList<>();
        NavSweep sweep;

        @Override
        public boolean over() {
            return over;
        }

        @Override
        public boolean whileRunning(Runnable body) {
            if (over) {
                return false;
            }
            body.run();
            return true;
        }

        @Override
        public void end(String reason) {
            ended.add(reason);
            over = true;
            if (sweep != null) {
                sweep.close();   // the finish chain does this when a step ends
            }
        }
    }

    private static NavSweep sweep(Capture c, Fake f, FakeScheduler s, Host h) {
        NavSweep n = new NavSweep(c, () -> f.now, "navSweep", f, plan(), NavSweep.controls(named(BCM_TURN, 0x21051200)), s, () -> { }, h);
        h.sweep = n;
        return n;
    }

    private static NavSweep sweep(Capture c, Fake f, FakeScheduler s) {
        return sweep(c, f, s, new Host());
    }

    private static final String TICK = "settings:secure:clock_tick";

    /** Rows 3, 7, 8: a pass at start, one 10 s after each ends, volatile keys of the first three dropped, every change line timed. */
    static void passes() {
        Fake f = car();
        FakeScheduler sch = new FakeScheduler();
        Capture c = new Capture(0, "t");
        NavSweep n = sweep(c, f, sch);
        f.settings.put("settings:global:between_two_and_three", "a");
        f.now = 1000;
        eq("Not recorded: not a label.", n.tap("1 No route"));
        eq("Not recorded: wait for the start pass.", n.tap("Guidance was on"));
        eq(0, f.reads);
        n.begin();
        check(n.message().startsWith("Reading"), n.message());
        eq(Arrays.asList(0L), sch.delays);
        sch.runAll();   // the start pass
        eq(1, n.passes());
        check(n.message().startsWith("Read 1 at 0:00"), n.message());
        List<String> mark = lines(c, "probe:navMark");
        eq(1, mark.size());
        check(mark.get(0).contains(NavSweep.START_LABEL), mark.get(0));
        List<String> snapLines = lines(c, "probe:navSnapshot");
        String joined = String.join("\n", snapLines);
        check(joined.contains("\"" + BCM_TURN_KEY + "\":\"0\"") && joined.contains("\"" + UNNAMED_KEY + "\":\"5\"") && joined.contains("\"" + TICK + "\":\"t0\""), joined);
        eq(1, lines(c, "probe:navPass:1").size());
        check(lines(c, "probe:navPass:1").get(0).contains("controls=0/8"), "controls read once per pass");
        // The next pass is scheduled when this one has ended, 10 s later: never before, never two at once
        eq(Arrays.asList(0L, NavSweep.PERIOD_MS), sch.delays);
        eq(1, sch.queue.size());
        // Passes 2 and 3: the clock tick moves by itself; they write no changes, then the volatile list is written once
        f.settings.put(TICK, "t1");
        f.now = 11_000;
        sch.runAll();
        eq(2, n.passes());
        eq(0, lines(c, "probe:navChanges").size());
        eq(0, lines(c, "probe:navVolatile").size());
        f.settings.put(TICK, "t2");
        f.settings.put("settings:global:between_two_and_three", "b");   // changes only between passes 2 and 3: volatile all the same
        f.now = 21_000;
        sch.runAll();
        eq(3, n.passes());
        eq(0, lines(c, "probe:navChanges").size());
        List<String> vol = lines(c, "probe:navVolatile");
        eq(1, vol.size());
        check(vol.get(0).contains(TICK) && vol.get(0).contains("settings:global:between_two_and_three") && !vol.get(0).contains(BCM_TURN_KEY), vol.get(0));
        // Pass 4: a real change is written with before and after and its pass's time; the volatile tick never is
        f.ecarx.put(UNNAMED_KEY, "6");
        f.ecarx.put(BCM_TURN_KEY, "1");
        f.settings.put(TICK, "t3");
        f.settings.put("settings:global:nav_guidance", "on");
        f.settings.put("settings:global:between_two_and_three", "c");
        f.now = 61_000;
        sch.runAll();
        eq(4, n.passes());
        List<String> ch = lines(c, "probe:navChanges:4");
        eq(1, ch.size());
        check(ch.get(0).contains("\"" + UNNAMED_KEY + "\":\"5\"") && ch.get(0).contains("\"" + UNNAMED_KEY + "\":\"6\"")
                && ch.get(0).contains("settings:global:nav_guidance"), "before and after: " + ch.get(0));
        check(!ch.get(0).contains("between_two_and_three") && !ch.get(0).contains("clock_tick") && !ch.get(0).contains("airplane_mode_on"), "volatile and unchanged keys are not written: " + ch.get(0));
        check(ch.get(0).contains("\"at\":61000") && ch.get(0).contains("\"sinceMarkerMs\":60000"), "the change line has its pass's time: " + ch.get(0));
        check(n.message().contains("3 changed"), n.message());
        // Pass 5 sees the same values: no line. A key that changes for the first time after pass 3 is kept; the tick still is not
        f.now = 71_000;
        sch.runAll();
        eq(1, lines(c, "probe:navChanges").size());
        f.ecarx.put(BCM_TURN_KEY, "0");
        f.settings.put(TICK, "t4");
        f.now = 81_000;
        sch.runAll();
        List<String> later = lines(c, "probe:navChanges:6");
        eq(1, later.size());
        check(later.get(0).contains("\"" + BCM_TURN_KEY + "\":\"1\"") && later.get(0).contains("\"" + BCM_TURN_KEY + "\":\"0\"")
                && !later.get(0).contains(TICK) && later.get(0).contains("\"at\":81000"), later.get(0));
        eq(snapLines.size(), lines(c, "probe:navSnapshot").size());   // the full snapshot is written once, at the start
        for (int i = 1; i < sch.delays.size(); i++) {
            eq(NavSweep.PERIOD_MS, sch.delays.get(i));
        }
    }

    /** Row 3: a pass started while one is reading does nothing, so there is never more than one in flight. */
    static void oneInFlight() {
        Fake f = car();
        FakeScheduler sch = new FakeScheduler();
        Capture c = new Capture(0, "t");
        NavSweep n = sweep(c, f, sch);
        final int[] inside = {0};
        final Runnable[] task = {null};
        f.onRead = () -> {
            if (f.reads == 5) {
                // a second pass task arriving while this one reads (a stray timer): it must not read
                int before = f.reads;
                task[0].run();
                inside[0] = f.reads - before;
            }
        };
        n.begin();
        task[0] = sch.queue.get(0);
        sch.runAll();
        eq(0, inside[0]);
        eq(1, n.passes());
        eq(1, sch.queue.size());
    }

    /** Row 4: the 20 s budget ends a pass early, the pass is written as such, and the next pass runs. */
    static void passBudget() {
        Fake slow = car();
        slow.msPerRead = 1000;
        FakeScheduler sch = new FakeScheduler();
        Capture c = new Capture(0, "t");
        NavSweep n = sweep(c, slow, sch);
        n.begin();
        sch.runAll();
        eq(1, n.passes());
        check(lines(c, "probe:navPass:1").get(0).contains("stoppedBy=time"), lines(c, "probe:navPass:1").toString());
        check(n.message().contains("stopped by time"), n.message());
        eq(1, sch.queue.size());
        sch.runAll();
        eq(2, n.passes());
    }

    /** Row 7: more volatile keys than the list keeps are counted. */
    static void volatileCap() {
        Fake f = car();
        for (int i = 0; i < NavSweep.MAX_VOLATILE + 100; i++) {
            f.settings.put(String.format("settings:global:v%05d", i), "0");
        }
        FakeScheduler sch = new FakeScheduler();
        Capture c = new Capture(0, "t");
        NavSweep n = sweep(c, f, sch);
        n.begin();
        for (int pass = 1; pass <= 3; pass++) {
            for (String k : new ArrayList<>(f.settings.keySet())) {
                if (k.startsWith("settings:global:v")) {
                    f.settings.put(k, "p" + pass);
                }
            }
            sch.runAll();
        }
        eq(3, n.passes());
        eq(NavSweep.MAX_VOLATILE / 200, lines(c, "probe:navVolatile").size());
        List<String> dropped = lines(c, "probe:navDropped");
        eq(1, dropped.size());
        check(dropped.get(0).contains("volatile 100"), dropped.get(0));
    }

    /** Row 6: the whole run writes at most MAX_RUN_CHANGES changed keys; the rest are counted, with the run cap named. */
    static void runCap() {
        Fake f = car();
        for (int i = 0; i < 600; i++) {
            f.settings.put(String.format("settings:global:w%04d", i), "0");
        }
        FakeScheduler sch = new FakeScheduler();
        Capture c = new Capture(0, "t");
        NavSweep n = sweep(c, f, sch);
        n.begin();
        for (int pass = 1; pass <= 20; pass++) {
            if (pass >= 4) {
                for (int i = 0; i < 600; i++) {
                    f.settings.put(String.format("settings:global:w%04d", i), "p" + pass);
                }
            }
            f.now += 10_000;
            sch.runAll();
        }
        eq(20, n.passes());
        int keys = 0;
        for (String line : lines(c, "probe:navChanges")) {
            int at = 0;
            int in = 0;
            while ((at = line.indexOf("settings:global:w", at)) >= 0) {
                in++;
                at++;
            }
            keys += in / 2;   // each key is in the before and in the after
        }
        eq(NavSweep.MAX_RUN_CHANGES, keys);
        String dropped = String.join("\n", lines(c, "probe:navDropped"));
        check(dropped.contains("(run cap)") && dropped.contains("changes 200"), dropped);
        check(dropped.contains("changes 600 (run cap)"), "a pass after the cap writes nothing and counts all: " + dropped);
    }

    /** Row 16: the optional labels: one line each with the time, once, any order; one tapped during a pass waits for its end. */
    static void labels() {
        Fake f = car();
        FakeScheduler sch = new FakeScheduler();
        Capture c = new Capture(0, "t");
        Host h = new Host();
        NavSweep n = sweep(c, f, sch, h);
        f.now = 1000;
        n.begin();
        sch.runAll();
        int reads = f.reads;
        f.now = 8000;
        eq("Recorded: Route ended at 0:07", n.tap("Route ended"));   // any order
        eq(reads, f.reads);   // a label starts no pass
        eq("Not recorded: Route ended is already recorded.", n.tap("Route ended"));
        eq(2, lines(c, "probe:navMark").size());
        check(lines(c, "probe:navMark").get(1).contains("Route ended") && lines(c, "probe:navMark").get(1).contains("\"at\":8000"), lines(c, "probe:navMark").toString());
        // A tap while a pass is reading: queued, then written right after that pass with the moment of the tap
        final String[] said = {null};
        f.onRead = () -> {
            if (f.reads == reads + 5) {
                f.now = 12_345;
                said[0] = n.tap("Guidance was on");
                f.now = 20_000;
            }
        };
        sch.runAll();
        check(said[0] != null && said[0].startsWith("Queued"), said[0]);
        eq(2, n.passes());
        List<String> marks = lines(c, "probe:navMark");
        eq(3, marks.size());
        check(marks.get(2).contains("Guidance was on") && marks.get(2).contains("\"at\":12345"), marks.get(2));
        check(n.message().contains("Guidance was on recorded at"), n.message());
        eq("Not recorded: Guidance was on is already recorded.", n.tap("Guidance was on"));
        // After the end nothing is written
        h.over = true;
        n.close();
        eq("Not recorded: the step has ended.", n.tap("Route ended"));
        eq(3, lines(c, "probe:navMark").size());
        // The step's lock keeps a label out once the step has ended, even if the sweep was not told yet
        Fake g = car();
        FakeScheduler s2 = new FakeScheduler();
        Capture c2 = new Capture(0, "t");
        Host h2 = new Host();
        NavSweep m = sweep(c2, g, s2, h2);
        m.begin();
        s2.runAll();
        h2.over = true;
        eq("Not recorded: the step has ended.", m.tap("Route ended"));
        eq(1, lines(c2, "probe:navMark").size());
        h2.over = false;
        eq("Recorded: Route ended at 0:00", m.tap("Route ended"));   // the failed tap did not use the label up
    }

    /** N-PROBE-11: after "Guidance was on" a pass every 3 s for 90 s, then every 10 s again. */
    static void fastAfterGuidance() {
        Fake f = car();
        FakeScheduler sch = new FakeScheduler();
        Capture c = new Capture(0, "t");
        NavSweep n = sweep(c, f, sch);
        f.now = 1000;
        n.begin();
        sch.runAll();
        eq(Arrays.asList(0L, NavSweep.PERIOD_MS), sch.delays);
        f.now = 5000;
        n.tap("Guidance was on");
        eq(NavSweep.FAST_PERIOD_MS, sch.delays.get(sch.delays.size() - 1));   // the pending 10 s pass is replaced
        sch.runAll();   // only the newest task runs: one pass
        eq(2, n.passes());
        eq(NavSweep.FAST_PERIOD_MS, sch.delays.get(sch.delays.size() - 1));
        f.now = 5000 + NavSweep.FAST_WINDOW_MS - 1000;
        sch.runAll();
        eq(NavSweep.FAST_PERIOD_MS, sch.delays.get(sch.delays.size() - 1));   // still inside the 90 s
        f.now = 5000 + NavSweep.FAST_WINDOW_MS + 1000;
        sch.runAll();
        eq(NavSweep.PERIOD_MS, sch.delays.get(sch.delays.size() - 1));   // past it: the old rhythm
        eq(4, n.passes());
    }

    /** N-PROBE-11: "Route ended" takes a pass at once, and the next one is 10 s later (also inside the fast window). */
    static void routeEndedPass() {
        Fake f = car();
        FakeScheduler sch = new FakeScheduler();
        Capture c = new Capture(0, "t");
        NavSweep n = sweep(c, f, sch);
        f.now = 1000;
        n.begin();
        sch.runAll();
        n.tap("Guidance was on");
        sch.runAll();
        f.now = 20_000;
        n.tap("Route ended");
        eq(0L, sch.delays.get(sch.delays.size() - 1));
        sch.runAll();
        eq(3, n.passes());
        eq(NavSweep.PERIOD_MS, sch.delays.get(sch.delays.size() - 1));   // one 10 s later, not 3 s
        // A tap while a pass is reading: the pass that follows it starts at once
        Fake g = car();
        FakeScheduler s2 = new FakeScheduler();
        NavSweep m = sweep(new Capture(0, "t"), g, s2);
        g.now = 1000;
        m.begin();
        s2.runAll();
        final int base = g.reads;
        g.onRead = () -> {
            if (g.reads == base + 5) {
                m.tap("Route ended");
            }
        };
        s2.runAll();
        eq(0L, s2.delays.get(s2.delays.size() - 1));
    }

    /** N-PROBE-11: keys volatile at rest are dropped as before, but their changes inside a mark window are written apart. */
    static void volatileWithMarks() {
        Fake f = car();
        FakeScheduler sch = new FakeScheduler();
        Capture c = new Capture(0, "t");
        NavSweep n = sweep(c, f, sch);
        f.now = 1000;
        n.begin();
        sch.runAll();
        for (int i = 1; i <= 2; i++) {
            f.settings.put(TICK, "t" + i);
            f.now += 10_000;
            sch.runAll();
        }
        eq(3, n.passes());
        check(lines(c, "probe:navVolatile").get(0).contains(TICK), "the tick is volatile at rest");
        f.settings.put(TICK, "t3");
        f.now += 10_000;
        sch.runAll();
        eq(0, lines(c, "probe:navVolatileChanges").size());   // no mark: dropped, as before
        n.tap("Guidance was on");
        f.settings.put(TICK, "t4");
        f.ecarx.put(BCM_TURN_KEY, "1");
        f.now += 3_000;
        sch.runAll();
        List<String> vc = lines(c, "probe:navVolatileChanges");
        eq(1, vc.size());
        check(vc.get(0).contains(TICK) && vc.get(0).contains("t3") && vc.get(0).contains("t4") && !vc.get(0).contains(BCM_TURN_KEY), vc.get(0));
        check(lines(c, "probe:navChanges").get(0).contains(BCM_TURN_KEY) && !lines(c, "probe:navChanges").get(0).contains(TICK), "kept keys stay in navChanges");
        f.settings.put(TICK, "t5");
        f.now += NavSweep.FAST_WINDOW_MS + 5_000;   // the window is over
        sch.runAll();
        eq(1, lines(c, "probe:navVolatileChanges").size());
    }

    /** Counts the settings keys with this prefix in the before/after lines of a capture endpoint (each key is in both). */
    private static int keysIn(Capture c, String endpoint, String prefix) {
        int keys = 0;
        for (String line : lines(c, endpoint)) {
            int at = 0;
            while ((at = line.indexOf(prefix, at)) >= 0) {
                keys++;
                at++;
            }
        }
        return keys / 2;
    }

    /** D24e (plants P3, P14): volatile changes inside a mark window are capped per pass and per run, each with its own counter. */
    static void volatileChangeCaps() {
        Fake f = car();
        for (int i = 0; i < 600; i++) {
            f.settings.put(String.format("settings:global:v%04d", i), "0");
        }
        FakeScheduler sch = new FakeScheduler();
        Capture c = new Capture(0, "t");
        NavSweep n = sweep(c, f, sch);
        f.now = 1000;
        n.begin();
        for (int pass = 1; pass <= 3; pass++) {
            for (int i = 0; i < 600; i++) {
                f.settings.put(String.format("settings:global:v%04d", i), "p" + pass);
            }
            if (pass > 1) {
                f.now += 10_000;
            }
            sch.runAll();
        }
        eq(3, n.passes());
        n.tap("Guidance was on");
        // Pass 4: all 600 volatile keys change; one pass keeps MAX_VOLATILE_CHANGES and counts the rest
        for (int i = 0; i < 600; i++) {
            f.settings.put(String.format("settings:global:v%04d", i), "p4");
        }
        f.now += 3_000;
        sch.runAll();
        eq(4, n.passes());
        eq(NavSweep.MAX_VOLATILE_CHANGES, keysIn(c, "probe:navVolatileChanges", "settings:global:v"));
        String dropped = String.join("\n", lines(c, "probe:navDropped"));
        check(dropped.contains("volatile changes 200") && !dropped.contains("(run cap)"), "per-pass count, no run cap yet: " + dropped);
        // More passes inside the 90 s window: the run keeps MAX_RUN_VOLATILE_CHANGES in all, then counts every key
        int pass = 5;
        for (; pass <= 9; pass++) {
            for (int i = 0; i < 600; i++) {
                f.settings.put(String.format("settings:global:v%04d", i), "p" + pass);
            }
            f.now += 3_000;
            sch.runAll();
        }
        eq(9, n.passes());
        eq(NavSweep.MAX_RUN_VOLATILE_CHANGES, keysIn(c, "probe:navVolatileChanges", "settings:global:v"));
        dropped = String.join("\n", lines(c, "probe:navDropped"));
        check(dropped.contains("volatile changes 600 (run cap)"), "a pass after the run cap counts all: " + dropped);
        // The ordinary changes have their own counters: none of these passes wrote one
        eq(0, keysIn(c, "probe:navChanges", "settings:global:v"));
    }

    /** D24e (plant P8): "Route ended" opens the volatile window for one period plus one pass budget, not longer, not none. */
    static void routeEndedWindow() {
        Fake f = car();
        FakeScheduler sch = new FakeScheduler();
        Capture c = new Capture(0, "t");
        NavSweep n = sweep(c, f, sch);
        f.now = 1000;
        n.begin();
        sch.runAll();
        for (int i = 1; i <= 2; i++) {
            f.settings.put(TICK, "t" + i);
            f.now += 10_000;
            sch.runAll();
        }
        eq(3, n.passes());
        long tap = f.now + 5_000;
        f.now = tap;
        f.settings.put(TICK, "t3");
        n.tap("Route ended");
        sch.runAll();   // the pass the tap asks for, at the moment of the tap
        eq(4, n.passes());
        eq(1, lines(c, "probe:navVolatileChanges").size());
        f.settings.put(TICK, "t4");
        f.now = tap + NavSweep.PERIOD_MS;
        sch.runAll();
        eq(2, lines(c, "probe:navVolatileChanges").size());   // inside the window: written
        f.settings.put(TICK, "t5");
        f.now = tap + NavSweep.PERIOD_MS + NavSweep.PASS_BUDGET_MS;
        sch.runAll();
        eq(3, lines(c, "probe:navVolatileChanges").size());   // the last moment of it
        f.settings.put(TICK, "t6");
        f.now += 1;
        sch.runAll();
        eq(3, lines(c, "probe:navVolatileChanges").size());   // past it: dropped again
    }

    /** Row 11: the sweep starts only in P (a non-P gear, or two unreadable reads in a row, refuse and end the step). */
    static void startOutsideP() {
        for (String gear : new String[] {"2097696", "2097728", "2097680", "garbage"}) {
            Fake f = car();
            f.gear = gear;
            FakeScheduler sch = new FakeScheduler();
            Capture c = new Capture(0, "t");
            Host h = new Host();
            NavSweep n = sweep(c, f, sch, h);
            n.begin();
            sch.runAll();
            eq(Arrays.asList("not in P"), h.ended);
            check(n.message().startsWith("Not started: the car is not in P"), n.message());
            eq(0, f.reads);
            eq(0, f.settingsReads);
            eq(0, n.passes());
            eq(0, lines(c, "probe:navSnapshot").size());
            eq(0, lines(c, "probe:navMark").size());
            eq(0, sch.queue.size());
        }
        // O3: one failed gear read does not refuse the start; it is read again. Two in a row refuse.
        final int[] calls = {0};
        FakeScheduler sch = new FakeScheduler();
        Host h = new Host();
        Capture oc = new Capture(0, "t");
        NavSweep n = sweep(oc, new Fake() {
            @Override
            public EcarxReader.Reading gear() {
                return calls[0]++ == 0 ? new EcarxReader.Reading(null, "interface unavailable", 0) : super.gear();
            }
        }, sch, h);
        n.begin();
        sch.runAll();
        eq(0, h.ended.size());
        eq(0, n.passes());
        check(n.message().startsWith("Could not read the gear"), n.message());
        eq(1, sch.queue.size());
        sch.runAll();
        eq(0, h.ended.size());
        eq(1, n.passes());
        eq(1, lines(oc, "probe:navMark").size());
        FakeScheduler sch2 = new FakeScheduler();
        Host h2 = new Host();
        NavSweep n2 = sweep(new Capture(0, "t"), new Fake() {
            @Override
            public EcarxReader.Reading gear() {
                return new EcarxReader.Reading(null, "interface unavailable", 0);
            }
        }, sch2, h2);
        n2.begin();
        sch2.runAll();
        eq(0, h2.ended.size());
        sch2.runAll();
        eq(Arrays.asList("not in P"), h2.ended);
    }

    /** A pass that throws writes a capture line saying so, and the next pass is still scheduled. */
    static void failedPass() {
        final int[] calls = {0};
        FakeScheduler sch = new FakeScheduler();
        Capture c = new Capture(0, "t");
        NavSweep n = sweep(c, new Fake() {
            @Override
            public EcarxReader.Reading gear() {
                if (calls[0]++ == 0) {
                    throw new IllegalStateException("boom");
                }
                return super.gear();
            }
        }, sch);
        n.begin();
        sch.runAll();
        List<String> failed = lines(c, "probe:navPass:1");
        eq(1, failed.size());
        check(failed.get(0).contains("failed") && failed.get(0).contains("boom"), failed.get(0));
        eq(1, sch.queue.size());
        eq(Arrays.asList(0L, NavSweep.PERIOD_MS), sch.delays);
    }

    /** D24e (plant P15): a later pass that throws is followed by the same wait a pass that ended well would get. */
    static void failedLaterPass() {
        final boolean[] boom = {false};
        Fake f = new Fake() {
            @Override
            public Map<String, String> settings(List<String> notes) {
                if (boom[0]) {
                    throw new IllegalStateException("boom");
                }
                return super.settings(notes);
            }
        };
        f.ecarx.putAll(car().ecarx);
        f.settings.putAll(car().settings);
        FakeScheduler sch = new FakeScheduler();
        Capture c = new Capture(0, "t");
        NavSweep n = sweep(c, f, sch);
        f.now = 1000;
        n.begin();
        for (int i = 1; i <= 3; i++) {
            f.now += 10_000;
            sch.runAll();
        }
        eq(3, n.passes());
        boom[0] = true;
        f.now += 10_000;
        sch.runAll();
        eq(1, lines(c, "probe:navPass:4").size());
        check(lines(c, "probe:navPass:4").get(0).contains("boom"), lines(c, "probe:navPass:4").get(0));
        eq(NavSweep.PERIOD_MS, sch.delays.get(sch.delays.size() - 1));   // at rest: the period
        boom[0] = false;
        f.now += 10_000;
        sch.runAll();
        eq(4, n.passes());
        n.tap("Guidance was on");
        boom[0] = true;
        f.now += 3_000;
        sch.runAll();
        eq(4, n.passes());
        eq(NavSweep.FAST_PERIOD_MS, sch.delays.get(sch.delays.size() - 1));   // inside the fast window: the short wait
        eq(1, sch.queue.size());
    }

    /** n distinct plain function reads, none of them in the fakes' maps. */
    private static List<VehicleSignals.Signal> bigPlan(int n) {
        List<VehicleSignals.Signal> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(fn("IX.FUNC_N" + i, 0x30000000 + (i << 8)));
        }
        return out;
    }

    private static NavSweep bigSweep(Capture c, Fake f, FakeScheduler s, int n, Host h) {
        NavSweep sw = new NavSweep(c, () -> f.now, "navSweep", f, bigPlan(n), NavSweep.controls(named(BCM_TURN)), s, () -> { }, h);
        h.sweep = sw;
        return sw;
    }

    /** Row 11, O3: two readable non-P gear reads in a row end the sweep and discard the pass; one, or a failed read, does not. */
    static void leavingP() {
        // Leaves P for good mid-pass: the pass is thrown away and the step ends
        Fake f = car();
        FakeScheduler sch = new FakeScheduler();
        Capture c = new Capture(0, "t");
        Host h = new Host();
        NavSweep n = bigSweep(c, f, sch, 450, h);
        f.onRead = () -> {
            if (f.reads == 150) {
                f.gear = "2097696";
            }
        };
        n.begin();
        sch.runAll();
        eq(Arrays.asList("left P"), h.ended);
        check(n.message().startsWith("Ended: the car left P"), n.message());
        check(f.reads <= 350, "no reading after the second check: " + f.reads);
        eq(0, n.passes());
        eq(0, lines(c, "probe:navMark").size());
        eq(0, lines(c, "probe:navSnapshot").size());
        eq(0, lines(c, "probe:navPass").size());
        eq(0, sch.queue.size());

        // One non-P read between two P reads does not end it
        Fake g = car();
        FakeScheduler s2 = new FakeScheduler();
        Capture c2 = new Capture(0, "t");
        Host h2 = new Host();
        NavSweep m = bigSweep(c2, g, s2, 450, h2);
        g.onRead = () -> {
            if (g.reads == 150) {
                g.gear = "2097696";
            } else if (g.reads == 201) {
                g.gear = "2097712";
            }
        };
        m.begin();
        s2.runAll();
        eq(Collections.<String>emptyList(), h2.ended);
        eq(1, m.passes());

        // A gear that cannot be read is not "left P": the pass and the step go on
        Fake k = car();
        FakeScheduler s3 = new FakeScheduler();
        Capture c3 = new Capture(0, "t");
        Host h3 = new Host();
        NavSweep o = bigSweep(c3, k, s3, 450, h3);
        k.onRead = () -> {
            k.gearFails = k.reads >= 150 && k.reads < 340;
        };
        k.gear = "2097712";
        o.begin();
        s3.runAll();
        eq(Collections.<String>emptyList(), h3.ended);
        eq(1, o.passes());
        // ... and a failed read between two non-P reads does not count as one of them
        Fake p = car();
        FakeScheduler s4 = new FakeScheduler();
        Host h4 = new Host();
        NavSweep q = bigSweep(new Capture(0, "t"), p, s4, 450, h4);
        p.onRead = () -> {
            if (p.reads == 150) {
                p.gear = "2097696";
            }
            p.gearFails = p.reads >= 250 && p.reads < 350;
        };
        q.begin();
        s4.runAll();
        eq(Arrays.asList("left P"), h4.ended);
        check(p.reads >= 400 && p.reads <= 450, "the failed check at 300 was not a second non-P read: " + p.reads);
    }

    /** Row 10: the step ending (Exit, the off switch, leaving the screen) mid-pass stops the pass at the next check and writes nothing. */
    static void endsMidPass() {
        for (String reason : new String[] {"watch off", "app left", "stopped"}) {
            Capture c = new Capture(0, "t");
            Fake f = car();
            FakeScheduler sch = new FakeScheduler();
            final GuidedSession g = new GuidedSession(c, () -> 1000L);
            final NavSweep[] box = new NavSweep[1];
            NavSweep.Host host = new NavSweep.Host() {
                @Override
                public boolean over() {
                    return !g.running() || g.enforceDeadline();
                }

                @Override
                public boolean whileRunning(Runnable body) {
                    return g.whileRunning(body);
                }

                @Override
                public void end(String why) {
                    g.stopStep("navSweep", why);
                }
            };
            box[0] = new NavSweep(c, () -> f.now, "navSweep", f, bigPlan(450), NavSweep.controls(named(BCM_TURN)), sch, () -> { }, host);
            g.startUnchecked(NAV, Collections.<GuidedSession.Watch>emptyList(), null, new Runnable() {
                @Override
                public void run() {
                    box[0].close();
                }
            }, 80, 800);
            f.onRead = () -> {
                if (f.reads == 150) {
                    g.stop(reason);
                }
            };
            box[0].begin();
            sch.runAll();
            check(sch.stopped, "closed when the step ended by " + reason);
            check(f.reads <= 200, "no reading after the step ended by " + reason + ": " + f.reads);
            eq(0, lines(c, "probe:navMark").size());
            eq(0, lines(c, "probe:navSnapshot").size());
            eq(0, lines(c, "probe:navPass").size());
            check(box[0].tap("Route ended").startsWith("Not recorded"), "no label after " + reason);
            eq(0, sch.queue.size());
        }
    }

    /** Row 9: the time limit passing mid-pass stops the pass at once, and nothing is written after the step's end marker. */
    static void limitMidPass() {
        Capture c = new Capture(0, "t");
        Fake f = car();
        FakeScheduler sch = new FakeScheduler();
        final long[] el = {0};
        final GuidedSession g = new GuidedSession(c, () -> 1000L, () -> el[0]);
        final NavSweep[] box = new NavSweep[1];
        NavSweep.Host host = hostOf(g, true);
        box[0] = new NavSweep(c, () -> f.now, "navSweep", f, bigPlan(450), NavSweep.controls(named(BCM_TURN)), sch, () -> { }, host);
        g.startUnchecked(NAV, Collections.<GuidedSession.Watch>emptyList(), null, new Runnable() {
            @Override
            public void run() {
                box[0].close();
            }
        }, 80, 600_000);
        f.onRead = () -> {
            if (f.reads == 150) {
                el[0] = 700_000;   // the limit passes while the pass reads
            }
        };
        box[0].begin();
        sch.runAll();
        check(f.reads <= 200, "the pass stops at the next check once the limit has passed: " + f.reads);
        check(!g.running() && "timeout".equals(g.lastEnd()), "the step ended by its limit");
        eq(0, lines(c, "probe:navSnapshot").size());
        eq(0, lines(c, "probe:navPass").size());
        eq(0, sch.queue.size());
        g.stop("done");

        // Even if the pass finishes after the limit (a host that never asks), the step's lock keeps its lines out after the end marker
        Capture c2 = new Capture(0, "t");
        Fake f2 = car();
        FakeScheduler s2 = new FakeScheduler();
        final long[] el2 = {0};
        final GuidedSession g2 = new GuidedSession(c2, () -> 1000L, () -> el2[0]);
        final NavSweep[] box2 = new NavSweep[1];
        box2[0] = new NavSweep(c2, () -> f2.now, "navSweep", f2, plan(), NavSweep.controls(named(BCM_TURN)), s2, () -> { }, hostOf(g2, false));
        g2.startUnchecked(NAV, Collections.<GuidedSession.Watch>emptyList(), null, new Runnable() {
            @Override
            public void run() {
                box2[0].close();
            }
        }, 80, 600_000);
        f2.onRead = () -> el2[0] = 700_000;
        box2[0].begin();
        s2.runAll();
        g2.enforceDeadline();
        String all = c2.toJsonLines(Capture.Profile.FULL, 0);
        int endAt = all.indexOf("\"answer\":\"timeout\"");
        check(endAt < 0 || !all.substring(endAt).contains("probe:nav"), "nothing after the timeout marker: " + all.substring(Math.max(0, endAt)));
        eq(0, lines(c2, "probe:navPass").size());
        g2.stop("done");
    }

    /** A host over a real session; {@code asksLimit} says whether over() checks the time limit (the screen's does). */
    private static NavSweep.Host hostOf(final GuidedSession g, final boolean asksLimit) {
        return new NavSweep.Host() {
            @Override
            public boolean over() {
                return !g.running() || asksLimit && g.enforceDeadline();
            }

            @Override
            public boolean whileRunning(Runnable body) {
                return g.whileRunning(body);
            }

            @Override
            public void end(String why) {
                g.stopStep("navSweep", why);
            }
        };
    }

    /** The finish chain runs on leave ("app left"), Exit and the time limit; it must close the sweep. */
    static void closeOnEveryEnd() {
        for (String reason : new String[] {"app left", "sent to phone", "stopped"}) {
            Capture c = new Capture(0, "t");
            Fake f = car();
            FakeScheduler sch = new FakeScheduler();
            final NavSweep n = sweep(c, f, sch);
            GuidedSession g = new GuidedSession(c, () -> 1000L);
            g.startUnchecked(NAV, Collections.<GuidedSession.Watch>emptyList(), null, new Runnable() {
                @Override
                public void run() {
                    n.close();
                }
            }, 80, 800);
            g.stop(reason);
            check(sch.stopped, "closed when the step ended by " + reason);
            check(n.tap("Route ended").startsWith("Not recorded: the step has ended"), "no label after " + reason);
            sch.runAll();
            eq(0, f.reads);
        }
    }

    /** Row 3: GuidedSession's stopStep ends only the step it was asked about. */
    static void stopStepAndLock() {
        Capture c = new Capture(0, "t");
        GuidedSession g = new GuidedSession(c, () -> 1000L);
        g.startUnchecked(NAV, Collections.<GuidedSession.Watch>emptyList(), null, null, 80, 800);
        g.stopStep("drive", "x");
        check(g.running(), "a late call for another step ends nothing");
        final boolean[] ran = {false};
        check(g.whileRunning(() -> ran[0] = true) && ran[0], "the body runs while the step runs");
        g.stopStep("navSweep", "left P");
        eq("left P", g.lastEnd());
        ran[0] = false;
        check(!g.whileRunning(() -> ran[0] = true) && !ran[0], "and not after it ended");
    }

    /** take() alone: the gate stops it within 100 ids and a pass cut short is marked aborted. */
    static void takeStopsMidPass() {
        List<VehicleSignals.Signal> controls = NavSweep.controls(named(BCM_TURN));
        Fake f = car();
        f.onRead = () -> {
            if (f.reads == 150) {
                f.gear = "2097696";
            }
        };
        NavSweep.Snap s = NavSweep.take(f, bigPlan(450), controls, () -> f.now, NavSweep.PASS_BUDGET_MS, () -> NavSweep.inPark(f.gear()));
        check(s.aborted && !s.complete && "left".equals(s.stoppedBy), "the pass says it was cut short");
        check(f.reads >= 150 && f.reads <= 200, "stopped within 100 ids of the gear leaving P: " + f.reads);
        // Leaving P among the last reads (the controls) is seen too
        Fake g = car();
        g.onRead = () -> {
            if (g.reads == 454) {
                g.gear = "2097696";
            }
        };
        check(NavSweep.take(g, bigPlan(450), controls, () -> g.now, NavSweep.PASS_BUDGET_MS, () -> NavSweep.inPark(g.gear())).aborted, "left P during the controls");
        // Not in P at the start: nothing is read at all
        Fake h = car();
        h.gear = "2097696";
        check(NavSweep.take(h, bigPlan(450), controls, () -> h.now, NavSweep.PASS_BUDGET_MS, () -> NavSweep.inPark(h.gear())).aborted, "not in P at the start");
        eq(0, h.reads);
    }

    static void oneReaderAtATime() throws Exception {
        final EcarxReader r = new EcarxReader();
        eq("connected", r.connect("com.ecarx.fake.FakeCar$Slow", new Object()));
        com.zeekrlife.fake.SlowFunction.MOST.set(0);
        final String[] wrong = {null};
        Thread[] t = new Thread[3];
        for (int k = 0; k < t.length; k++) {
            final int base = k * 1000;
            t[k] = new Thread(() -> {
                for (int i = 0; i < 25; i++) {
                    EcarxReader.Reading x = r.function(base + i);
                    if (!("slow" + (base + i)).equals(x.value)) {
                        wrong[0] = "read " + (base + i) + " gave " + x.text();
                    }
                }
            });
            t[k].start();
        }
        for (Thread x : t) {
            x.join();
        }
        eq(null, wrong[0]);
        eq(1, com.zeekrlife.fake.SlowFunction.MOST.get());
    }

    static void settingValues() {
        for (String bad : new String[] {"lock_pass_hint", "wifi_pwd", "api_key", "my_token", "secret_thing", "home_ssid", "sync_account", "user_x", "phone_book", "email_q"}) {
            check(NavSettings.skip(bad), "skipped: " + bad);
        }
        check(!NavSettings.skip("screen_brightness") && !NavSettings.skip("navi_guidance"), "ordinary names still read");
        eq("<17 chars>", NavSweep.cleanSetting("owner@example.com"));
        eq("<65 chars>", NavSweep.cleanSetting(new String(new char[65]).replace('\0', 'x')));
        eq(64, NavSweep.cleanSetting(new String(new char[64]).replace('\0', 'x')).length());
        eq("120", NavSweep.cleanSetting("120"));
        Fake f = car();
        f.settings.put("settings:secure:contact", "owner@example.com");
        f.settings.put("settings:global:long_one", new String(new char[100]).replace('\0', 'y'));
        FakeScheduler sch = new FakeScheduler();
        Capture c = new Capture(0, "t");
        NavSweep n = sweep(c, f, sch);
        n.begin();
        sch.runAll();
        eq(1, n.passes());
        String all = c.toJsonLines(Capture.Profile.FULL, 0);
        check(!all.contains("owner@example.com") && !all.contains("yyyyyyyyyy"), "neither value is in the capture");
        check(all.contains("<17 chars>") && all.contains("<100 chars>"), "their lengths are");
    }

    /** One full snapshot per run, then only changes: the worst snapshot (every key at its cap) stays under 2 MB. */
    static void snapshotSize() {
        Fake f = car();
        f.settings.clear();
        for (int i = 0; i < 3000; i++) {
            f.settings.put("settings:" + (i % 3 == 0 ? "global" : i % 3 == 1 ? "system" : "secure") + ":" + String.format("name_of_a_setting_%05d", i),
                    new String(new char[64]).replace('\0', 'z'));
        }
        List<VehicleSignals.Signal> plan = new ArrayList<>();
        for (int i = 0; i < NavSweep.MAX_KEYS; i++) {
            VehicleSignals.Signal s = new VehicleSignals.Signal("IX.FUNC_N" + i, VehicleSignals.Kind.CUSTOMIZE, 0x30000000 + (i << 8), 0x80000000, "x");
            plan.add(s);
            f.ecarx.put(NavSweep.keyOf(s), new String(new char[400]).replace('\0', 'v'));
        }
        FakeScheduler sch = new FakeScheduler();
        Capture c = new Capture(0, "t");
        Host h = new Host();
        NavSweep n = new NavSweep(c, () -> f.now, "navSweep", f, plan, NavSweep.controls(named(BCM_TURN)), sch, () -> { }, h);
        n.begin();
        sch.runAll();
        eq(1, n.passes());
        List<String> snap = lines(c, "probe:navSnapshot");
        eq(NavSweep.MAX_KEYS / NavSweep.SNAPSHOT_CHUNK, snap.size());
        long bytes = 0;
        for (String line : snap) {
            bytes += line.getBytes(StandardCharsets.UTF_8).length + 1;
        }
        check(bytes <= 2 * 1024 * 1024, "the snapshot is " + bytes + " bytes, over 2 MB");
        check(GuidedSession.STEPS.get(NAV).instruction.contains("at most 2 MB"), "the step text says so");
    }

    /* ---- the step */

    static void stepDefinition() {
        GuidedSession.Step step = GuidedSession.STEPS.get(NAV);
        eq("navSweep", step.id);
        eq("Navigation sweep", step.title);
        check(step.sweep && !step.drive && !step.driving && !step.explore && !step.chargeWatch, "sweep flags");
        check(GuidedSession.allowsBackgroundWatch(step), "the sweep runs in the background (N-PROBE-5)");
        check(GuidedSession.watchDefaultOn(step), "its switch starts On (O4)");
        eq(500L, GuidedSession.pollMsFor(step));
        for (GuidedSession.Step s : GuidedSession.STEPS) {
            check(s.sweep == "navSweep".equals(s.id), "only the sweep step is a sweep: " + s.id);
        }
        String t = step.instruction;
        check(t.contains("Parked in P"), "parked in P");
        check(t.contains("Run all checks"), "needs the support check first");
        check(t.contains("Background watch on"), "the owner waits for the background watch");
        check(t.contains("\"1 No route\"") && t.contains("\"Guidance was on\"") && t.contains("\"Route ended\""), "the start pass and the two labels by their names");
        check(t.contains("no route"), "the start pass is taken with no route");
        check(t.contains("again and again") && !t.contains("about every 10 seconds"), "the text promises no period (D24e)");
        check(t.contains("Both taps are optional; they make the probe read faster for a while."), "the taps' effect is told (D24e)");
        check(t.contains("first 3 reads"), "the volatile reads are told: no route before pass 3");
        check(t.contains("minimap") && t.contains("arrows"), "the guidance label only when the HUD shows the minimap or arrows");
        check(t.contains("End the route"), "end the route, then the label");
        check(t.contains("optional"), "the labels are optional");
        check(t.contains("when the car leaves P"), "leaving P ends it");
        check(t.contains("at most 2 MB"), "the snapshot size is told");
        check(t.indexOf("\"Guidance was on\"") < t.indexOf("\"Route ended\""), "in order");
        check(t.contains("{limit}") && !t.contains("10 minutes"), "the limit is the picked one, written in");
        for (long ms : GuidedSession.WATCH_LENGTHS_MS) {
            check(step.instructionFor(ms).contains("after " + (ms / 60_000) + " minutes"), "the text names the picked length " + ms);
        }
        eq(600_000L, GuidedSession.defaultWatchMs(step));   // O5: default 10 minutes
        eq(600_000L, GuidedSession.limitFor(step, 12345));
        eq(300_000L, GuidedSession.defaultWatchMs(GuidedSession.STEPS.get(7)));
        check(!NavSweep.MARKS.contains(NavSweep.START_LABEL), "the start pass is not a button");
    }

    /** Rows 1, 12, 13, N-PROBE-6 O1: exactly the eight background steps, each with its text, default and notification. */
    static void backgroundSteps() {
        Set<String> ids = new TreeSet<>();
        for (GuidedSession.Step s : GuidedSession.STEPS) {
            if (GuidedSession.allowsBackgroundWatch(s)) {
                ids.add(s.id);
                check(GuidedSession.watchDefaultOn(s), s.id + " starts On");
                check(s.instruction.contains("{limit}"), s.id + " text names the length");
                if (!s.driving) {
                    check(s.instruction.contains("Background watch on"), s.id + " text tells the owner to wait for the countdown");
                }
                String n = BackgroundWatch.contentText(s.title, GuidedSession.defaultWatchMs(s));
                check(n.contains(s.title) && n.contains("after " + (GuidedSession.defaultWatchMs(s) / 60_000) + " minutes"), s.id + " notification: " + n);
                eq(GuidedSession.defaultWatchMs(s), GuidedSession.limitFor(s, 0));
                for (long ms : GuidedSession.WATCH_LENGTHS_MS) {
                    eq(ms, GuidedSession.limitFor(s, ms));
                }
            } else {
                check(!GuidedSession.watchDefaultOn(s), s.id + " starts Off");
                eq(s.maxMs, GuidedSession.limitFor(s, 1_800_000));
            }
        }
        eq(new TreeSet<>(Arrays.asList("acLimit", "drive", "everyValue", "explore", "factory360", "navSweep", "rawCapture", "regenSweep", "sentry", "signSpeed", "turnSignal")), ids);
        // The doors and gear steps stay in front, so hiding the screen ends them whatever the switch says
        for (String front : new String[] {"gear", "doors"}) {
            for (GuidedSession.Step s : GuidedSession.STEPS) {
                if (s.id.equals(front)) {
                    check(!GuidedSession.allowsBackgroundWatch(s), front);
                }
            }
        }
        for (HidePolicy.Phase none : new HidePolicy.Phase[] {HidePolicy.Phase.NONE}) {
            eq(HidePolicy.Action.STOP_STEP, HidePolicy.onHide(true, none, false));
            eq(HidePolicy.Action.STOP_STEP, HidePolicy.onHide(false, none, false));
        }
        eq(HidePolicy.Action.KEEP, HidePolicy.onHide(true, HidePolicy.Phase.ON, false));
        eq(HidePolicy.Action.START_SERVICE, HidePolicy.onHide(true, HidePolicy.Phase.COUNTDOWN, false));
        eq(HidePolicy.Action.STOP_STEP, HidePolicy.onHide(true, HidePolicy.Phase.COUNTDOWN, true));
        eq(HidePolicy.Action.STOP_STEP, HidePolicy.onHide(false, HidePolicy.Phase.ON, false));
        // A step with no events (the two in front) has no phase but NONE, so the screen stops it when hidden
        eq(HidePolicy.Phase.NONE, HidePolicy.phase(false, false, false));
    }

    /* ---- sources */

    static final String[] FORBIDDEN = ProbeTests.FORBIDDEN_CODE;

    /** What breaks "the sweep reads and never writes" in NavSweep.java. */
    static List<String> sweepIssues(String code) {
        List<String> issues = new ArrayList<>();
        for (String w : FORBIDDEN) {
            if (code.contains(w)) {
                issues.add("NavSweep names forbidden " + w);
            }
        }
        Matcher m = Pattern.compile("Settings\\b|ContentResolver|\\.(write|insert|update|delete|call|execute|send|request|register)\\w*\\(|\\.put[A-Z]\\w*\\(|\\.set(Function|Customize|Sensor|Car|Value|Property)\\w*\\(|"
                + "getFunctionValue|getCustomizeFunctionValue|getSensorEvent|getSensorLatestValue|isFunctionSupported|isSensorSupported|\\.invoke\\(").matcher(code);
        while (m.find()) {
            issues.add("NavSweep touches " + m.group());
        }
        return issues;
    }

    /** What breaks "the Settings reader reads and never writes" in NavSettings.java. */
    static List<String> settingsIssues(String code) {
        List<String> issues = new ArrayList<>();
        Matcher m = Pattern.compile("\\.(insert|update|delete|call|bulkInsert|applyBatch|registerContentObserver|notifyChange|openFile|"
                + "openInputStream|openOutputStream|openAssetFile|takePersistableUriPermission)\\w*\\(|ContentValues|"
                + "Settings\\.(Global|System|Secure)\\.(put|set)\\w*|WRITE_SETTINGS|WRITE_SECURE_SETTINGS").matcher(code);
        while (m.find()) {
            issues.add("the Settings reader writes: " + m.group());
        }
        Matcher q = Pattern.compile("\\.query\\(([^,)]*)").matcher(code);
        int queries = 0;
        while (q.find()) {
            queries++;
            if (!q.group(1).trim().matches("uri|table|u")) {
                issues.add("a query on something that is not the Settings table: " + q.group(1));
            }
        }
        if (queries != 1) {
            issues.add("exactly one query call expected, found " + queries);
        }
        if (!Pattern.compile("Settings\\.Global\\.CONTENT_URI").matcher(code).find()
                || !Pattern.compile("Settings\\.System\\.CONTENT_URI").matcher(code).find()
                || !Pattern.compile("Settings\\.Secure\\.CONTENT_URI").matcher(code).find()) {
            issues.add("the three Settings tables are the only ones read");
        }
        return issues;
    }

    private static String code(Path p) throws IOException {
        String s = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
        s = s.replaceAll("(?s)/\\*.*?\\*/", " ");
        return s.replaceAll("(?m)//.*$", " ");
    }

    static void sources(Path probeDir) throws IOException {
        Path dir = probeDir.resolve("src/com/zkerhub/link/readings");
        String sweep = code(dir.resolve("NavSweep.java"));
        String settings = code(dir.resolve("NavSettings.java"));
        eq(Collections.<String>emptyList(), sweepIssues(sweep));
        eq(Collections.<String>emptyList(), settingsIssues(settings));
        // Plants: each one must be seen
        for (String plant : new String[] {
                "Settings.Global.putString(r, \"k\", \"v\");", "x.setFunctionValue(1, 2);", "x.setCustomizeFunctionValue(1, 2, 3);",
                "r.insert(u, v);", "car.getFunctionValue(1);", "ContentResolver r;", "m.invoke(a);", "reader.setValue(1);"}) {
            check(!sweepIssues(sweep + " " + plant).isEmpty(), "planted in NavSweep: " + plant);
        }
        for (String plant : new String[] {
                "Settings.Global.putString(r, \"k\", \"v\");", "Settings.Secure.putInt(r, \"k\", 1);", "r.insert(u, v);", "r.update(u, v, null, null);",
                "r.delete(u, null, null);", "r.call(u, \"m\", null, null);", "r.query(other, null, null, null, null);", "new ContentValues();",
                "r.registerContentObserver(u, true, o);", "WRITE_SETTINGS", "Settings.System.putString(r, a, b);"}) {
            check(!settingsIssues(settings + " " + plant).isEmpty(), "planted in NavSettings: " + plant);
        }
        // No other probe file names the Settings class or a content resolver
        try (java.util.stream.Stream<Path> files = Files.walk(dir)) {
            for (Path p : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".java"))::iterator) {
                String name = p.getFileName().toString();
                if (name.equals("NavSettings.java")) {
                    continue;
                }
                String c = code(p);
                check(!c.contains("ContentResolver") && !c.contains("getContentResolver") && !Pattern.compile("android\\.provider\\.Settings|\\bSettings\\.(Global|System|Secure)\\b").matcher(c).find(),
                        name + " touches Settings or a content resolver");
            }
        }
        // The reader is reached only through the one Source in the screen, and the screen starts it on the sweep step
        String main = code(dir.resolve("MainActivity.java")).replaceAll("\\s+", "");
        String session = code(dir.resolve("ReadingsSession.java")).replaceAll("\\s+", "");
        check(session.contains("voidnavChanged(){main.post(") && session.contains("s.navChanged();"), "the session passes the sweep's message to the sink open now");
        // Row 14: the sweep knows no screen, so hiding the app does not touch it
        for (String banned : new String[] {"Activity", "Handler", "Looper", "android.view", "android.widget"}) {
            check(!sweep.contains(banned), "the sweep names " + banned);
        }
        check(main.contains("NavSettings.read("), "the screen reads Settings through NavSettings");
        check(main.contains("step.sweep"), "the screen branches on the sweep step");
        check(main.contains("NavSweep.MARKS") && main.contains("NavSweep.MARK_HEADING"), "labels row from the sweep's own labels");
        // N-PROBE-6 O4, row 15: forced On at Start; the sweep's message goes through the session to the screen open now
        check(main.contains("if(step.sweep||step.regen){session.watchSwitchOn=true;") && main.contains("sweepRun.begin();"), "Start forces the switch On and starts the passes");
        check(main.contains("session.navChanged();") && !main.contains("screenStep==index"), "the sweep reports through the session, not through a screen it captured");
        check(main.contains("publicvoidnavChanged(){NavSweepnow=session.nav;if(markLine!=null&&now!=null&&screen==SCREEN_STEP){markLine.setText(now.message());}}"),
                "the open screen shows the sweep's message");
        check(main.contains("markLine=step.sweep?text(resumed&&session.nav!=null?session.nav.message():\"\""), "a screen drawn again shows the running sweep's message");
        check(main.contains("guided.stopStep(running.id,GuidedSession.WATCH_OFF);showWatch(\"Backgroundwatchoff.\");if(guided.lateOpen(session.stepIndex)){"
                + "if(liveView!=null){liveView.setText(\"Watchingstopped.Answerwhenyou'reparked.\");}showQuestion();}else{endStep(session.stepIndex);}"),
                "the off switch ends the sweep, shows both lines and the question (D24e)");
        // N-PROBE-3: the finish chain closes the sweep (it runs on leave, Exit, pause and timeout), and the screen holds the one lock-free path to the reader
        check(main.contains("if(sweepRun!=null){sweepRun.close();}"), "the step's finish chain closes the sweep");
        check(main.indexOf("guided.start(index,watches") < main.indexOf("sweepRun.close()"), "the close sits inside the finish chain");
    }
}
