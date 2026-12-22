package com.zkerhub.link.app;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Plain-JVM tests for the charging tracker's readings-side logic: {@link ChargeRules}, {@link ChargeMath} and {@link ChargeLog} (charge-tracker E2;
 * designer-02 rows T2, T4-T6, T8-T15, T17-T20, T21-T33, T43, T47; refuter-03 rows X3, X5-X14, X18). The expected values are written out here from the
 * design's formulas and not read from the classes. A fake clock is the sample times; the reader is a script of samples.
 */
public final class ChargeTests {
    private static int passed;
    private static Path probe;
    private static final List<String> failures = new ArrayList<>();
    private static final List<Path> temps = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    private static final long BASE_WALL = 1_800_000_000_000L;
    private static final ChargeRules.Plug CON = ChargeRules.Plug.CONNECTED;
    private static final ChargeRules.Plug DIS = ChargeRules.Plug.DISCONNECTED;
    private static final ChargeRules.Plug NOPLUG = ChargeRules.Plug.UNKNOWN;
    private static final ChargeRules.Battery CHG = ChargeRules.Battery.CHARGING;
    private static final ChargeRules.Battery OTHER = ChargeRules.Battery.OTHER;
    private static final ChargeRules.Battery NOBATT = ChargeRules.Battery.UNKNOWN;
    private static final ChargeRules.Park PARK = ChargeRules.Park.PARKED;
    private static final ChargeRules.Park MOVING = ChargeRules.Park.MOVING;

    public static void main(String[] args) throws Exception {
        runAll(java.nio.file.Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize());
        System.out.println(passed + " passed, " + failures.size() + " failed");
        System.exit(failures.isEmpty() ? 0 : 1);
    }

    public static void runAll(Path probeDir) throws Exception {
        probe = probeDir;
        passed = 0;
        failures.clear();
        run("T2 T8 X5 X11 X12: plugged without current waits and starts at the first current; one charging predicate; the wait and the plug wait", ChargeTests::plugged);
        run("C14 F3: ChargeService acts only on its start action; null, old stop, foreign or look-alike actions are ignored", ChargeTests::serviceActions);
        run("T4 T5 T6: the wait window is used, unused, off, clamped to 30 min; a plug at 4:59 is PLUGGED and times from the plug-in", ChargeTests::waitWindow);
        run("T9 T11 T18 T19 X18: unplug on two reads, a pause under the limit, a replug is a second session, driven off within 15 s", ChargeTests::endsOne);
        run("T10 X6 C7: the car's own signal ends a session; the A under 0.5 fallback only after 10 min and never while the car reports charging with current", ChargeTests::finished);
        run("T13 T14 T15 X3 X9: Stop and Exit hold the tracker off until unplug, gear out of P or 24 h; a clock gone back; switch off", ChargeTests::holds);
        run("T17 T20 T47 X7 X9: the 24 h cap, lost readings only after the fresh read, every end stops the service, the limits of each state", ChargeTests::limits);
        run("T29 T24-T28 T30 T25: the section 7.4 example ratios, ranges, blanks and reasons, too short, check the charger", ChargeTests::ratios);
        run("T29 T31 T32 X8 X10: energy of a session with a gap, from V x A, bad values, steps on the forward clock, three-phase", ChargeTests::energy);
        run("C9 churn: OTHER + 3 A gives 0 sessions, CHARGING + IDLE none, no overlap, done only while tracking, no restart after FINISHED or the fallback, the hold expiry", ChargeTests::noChurn);
        run("C9 plausible: V 0-1000, A 0-700, kW 0-400 else a bad read, in the rules and in the log", ChargeTests::plausible);
        run("C9 damaged header gets a summary and follows retention; a resumed session restores its age for the 24 h cap", ChargeTests::damagedAndResume);
        run("T43 X14 T24: typed percentages and charger figures", ChargeTests::typed);
        run("T22 T23 T17 T21 X13: files, a failed write, a cut line, the index backup, the 24 h size, retention, the orphan trace", ChargeTests::files);
        run("T12 X9: a killed process resumes within 30 min with the gap, else closes unseen; the clock never changes the offsets", ChargeTests::recovery);
        run("E3b T7 T9 T10 C7 X18: a late start from the one-shot check, the unplug, the car's done signal, the fallback, lost readings, driven off", ChargeTests::trackerEnds);
        run("E3b T4 T5 T6 T2: the hand-over waits for the plug in P, uses or lets the window go, never starts outside P, off or with the wait Off", ChargeTests::trackerHandOver);
        run("E3b T13 T14 T15 C11 X3 X17: Stop and Exit hold the tracker off across a new service until an unplug, a gear read or 24 h; the setting off; the 24 h cap", ChargeTests::trackerHolds);
        run("E3b T12 X9: a service killed mid-session resumes within 30 min and else closes unseen; the stored hold survives", ChargeTests::trackerResume);
        run("E3b T1 X4: the drive's watch asks after two charging reads 10 s apart, once, again after 5 min or a not-charging read", ChargeTests::watch);
        run("C16 A1-A4: held shows nothing and the watch releases the hold; origins decide late; the notification only out of OFF; gear out of P ends the plug wait; the callers' guards", ChargeTests::c16);
        run("E3b X1 X2: the readings map to the rules, bad texts are unknown, and a refused start is worded for About", ChargeTests::readerAndRefusal);
        run("CP8 O4 T20 attacks 7-10 18: the index of 0.20.79 reads unchanged, one bad line loses only itself, the backup is never a damaged file, every field is stored and copied, old lines are filled once", ChargeTests::storageIndex);
        run("CP8 O2 T22-T26 attacks 1-6 14-16 50: archive, restore and delete in order, a kill after any step, a damaged archive, the open session, the one lock, the batch off the calling thread", ChargeTests::storageArchive);
        run("CP5 CP8 O3 T21 attacks 11-13: the kept limit, pinned charges count in neither number, Unlimited, over by 1 and by many, every caller obeys the store", ChargeTests::storageLimit);
        run("CP4 CP12 T12 T18 T19 attacks 17 19-21: provider cleaning, 24 characters, saved names, the open session's name reaches the index", ChargeTests::storageProvider);
        run("CP14 CP19 O15 O16 T11-T13 attacks 29-31: late charges, ratios, the average, the share payload, the tracker's late rule", ChargeTests::storageLate);
        run("O12 T27 T28 T29 attacks 42-47 50: one trace read cached, sizes without reading, recover parses only what lacks a summary, the live trace, months", ChargeTests::storageReads);
        run("refuter 04 MF1-MF4 N1-N8: the fill, figures-only restore, pending merged at every entry, one identity, a trim that goes on, a delete that stays, unreadable files, a cut row, flags, 45.3", ChargeTests::storageFixes);
        run("CP40 Trip 2 distance from the car: 519 is 51.9 km real; missing is the worked-out one; worked-out first, the car's later replaces it, never the reverse", ChargeTests::tripDistance);
        run("CP29 Trip 2 plain: read at a charge's start, what the car gives is saved, a 0 is a figure, retried 30 s, each figure once", ChargeTests::tripPlain);
        run("refuter 14 leftovers: size of a charge closed by recover, no mark on a whole row", ChargeTests::storageLeftovers);
        run("CP25 one reader: the file name's start, a cut row is never a reading, grids of 20 and of every cut character, the survivors of refuter 08", ChargeTests::storageOneReader);
        run("F1 live memory and 30 s flush: 1 h charge <= 125 flushes, 0 periodic store writes, live updates between flushes, dead service reads off", ChargeTests::f1LiveAndFlushRate);
        for (Path t : temps) {
            deleteTree(t.toFile());
        }
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " charge cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   charge " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL charge " + name + ": " + t);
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

    private static Path temp() throws Exception {
        Path p = Files.createTempDirectory("charge-test");
        temps.add(p);
        return p;
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                deleteTree(k);
            }
        }
        f.delete();
    }

    /* ------------------------------------------------------------------ the tracker (E3b) */

    private static final class Car implements ChargeReader.Source {
        String plug = "0x24130209";
        String battery = "0x201502";
        String status = "2";
        String gear = "0x200230";
        String volts = "246.0";
        String amps = "29.0";
        String kw = "7.1";
        int reads;
        /** Trip 2 as the car answers (255: the car has no value); {@link #tripReads} counts the asks for it. */
        String energy = "255";
        String average = "255";
        String speed = "255";
        String time = "255";
        String motion = "255";
        String distance = "255";
        int tripReads;

        @Override
        public String read(int id) {
            reads++;
            if (id == 0x7042 || id == 0x7041 || id == 0x103200 || id == 0x7040) {
                tripReads++;
                return id == 0x7042 ? speed : id == 0x7041 ? time : id == 0x7040 ? distance : motion;
            }
            if (id == 0x24130200) {
                return plug;
            } else if (id == 0x201500) {
                return battery;
            } else if (id == 0x24205000) {
                return status;
            } else if (id == 0x200200) {
                return gear;
            } else if (id == 0x24130100) {
                return "0x24130101";
            }
            return "255";
        }

        @Override
        public String readFloat(int id) {
            reads++;
            if (id == 0x7060 || id == 0xF004) {
                tripReads++;
                return id == 0x7060 ? energy : average;
            }
            return id == 0x24140100 ? volts : id == 0x24140200 ? amps : id == 0x2420C000 ? kw : "255";
        }

        void charging() {
            plug = "0x24130209";
            battery = "0x201502";
            status = "2";
            amps = "29.0";
            kw = "7.1";
        }

        void unplugged() {
            plug = "0x2413020A";
            battery = "-1";
            status = "0";
            amps = "0.0";
            kw = "0.0";
        }

        void plugged() {
            plug = "0x24130209";
            battery = "-1";
            status = "0";
            amps = "0.0";
            kw = "0.0";
        }
    }

    private static final class Store implements ChargeStore {
        boolean on = true;
        long waitMin = 5;
        long plugHours = 12;
        long hold;
        String holdReason;
        String failure;
        int keep = Theme.CHARGE_KEEP_DEFAULT;
        ChargeSessions.Pending pending;
        int writes;

        @Override
        public int keptLimit() {
            return keep;
        }

        @Override
        public ChargeSessions.Pending pending() {
            return pending;
        }

        @Override
        public boolean enabled() {
            return on;
        }

        @Override
        public long waitMinutes() {
            return waitMin;
        }

        @Override
        public long plugHours() {
            return plugHours;
        }

        @Override
        public long holdWall() {
            return hold;
        }

        @Override
        public String holdReason() {
            return holdReason;
        }

        @Override
        public void setHoldWall(long wall) {
            setHold(wall, null);
        }

        @Override
        public void setHold(long wall, String reason) {
            writes++;
            hold = wall;
            holdReason = wall <= 0 ? null : reason;
        }

        @Override
        public void setCarCapacityRaw(double raw) {
            writes++;
        }

        @Override
        public boolean capacityTyped() {
            return false;
        }

        @Override
        public double capacityKwh() {
            return Double.NaN;
        }

        @Override
        public String failure() {
            return failure;
        }

        @Override
        public void setFailure(String why) {
            writes++;
            failure = why;
        }
    }

    private static final class Time implements ChargeTracker.Clock {
        long t = 1000;
        long wall = BASE_WALL;

        @Override
        public long elapsed() {
            return t;
        }

        @Override
        public long wall() {
            return wall;
        }

        /** Moves both clocks on by {@code ms}. */
        void advance(long ms) {
            t += ms;
            wall += ms;
        }
    }

    /** Ticks the tracker every 5 s for {@code seconds} (stopping at the first tick that says it is not alive); true when it is still alive. */
    private static boolean tick(ChargeTracker tr, Time time, long seconds) {
        for (long i = 0; i < seconds; i += 5) {
            time.advance(5000);
            if (!tr.poll()) {
                return false;
            }
        }
        return true;
    }

    private static ChargeTracker tracker(Car car, Time time, Store store, Path dir) {
        return new ChargeTracker(car, time, store, dir.toFile());
    }

    private static List<ChargeLog.Summary> summaries(Path dir) {
        return new ChargeLog(dir.toFile()).summaries();
    }

    private static void trackerEnds() throws Exception {
        // A late start: the screen is on, the car already charges; two reads 5 s apart start it, marked late
        Path dir = temp();
        Car car = new Car();
        Time time = new Time();
        Store store = new Store();
        ChargeTracker tr = tracker(car, time, store, dir);
        check(tr.begin(ChargeTracker.OPEN), "charging at the open: the check runs");
        eq(ChargeRules.State.OFF, tr.state());
        check(tick(tr, time, 5), "second read");
        eq(ChargeRules.State.TRACKING, tr.state());
        check(tick(tr, time, 115), "tracks");
        car.plug = "0x2413020A";
        check(tick(tr, time, 5), "one unplugged read does not end it");
        check(!tick(tr, time, 5), "two do");
        eq(ChargeRules.State.OFF, tr.state());
        List<ChargeLog.Summary> list = summaries(dir);
        eq(1, list.size());
        check(list.get(0).late, "started from the check: late");
        eq("UNPLUGGED", list.get(0).reason);
        near(0.2367, list.get(0).carKwh, 0.01);   // 7.1 kW over the 120 s of readings
        eq(2, tr.note().length);

        // The car's own signal ends it, and the same plug is held (C7, C9)
        dir = temp();
        car = new Car();
        time = new Time();
        store = new Store();
        tr = tracker(car, time, store, dir);
        tr.begin(ChargeTracker.OPEN);
        tick(tr, time, 65);
        eq(ChargeRules.State.TRACKING, tr.state());
        car.battery = "0x201503";
        car.status = "0";
        car.amps = "0.0";
        car.kw = "0.0";
        check(tick(tr, time, 5), "one done read");
        check(!tick(tr, time, 5), "two done reads end it");
        eq("FINISHED", summaries(dir).get(0).reason);
        check(!summaries(dir).get(0).fallback, "the car's signal, not the fallback");
        check(store.hold > 0, "a finish holds the tracker off, stored");

        // The fallback: the car says CHARGING with 0.2 A for 10 min
        dir = temp();
        car = new Car();
        time = new Time();
        store = new Store();
        tr = tracker(car, time, store, dir);
        tr.begin(ChargeTracker.OPEN);
        tick(tr, time, 65);
        car.amps = "0.2";
        car.kw = "0.0";
        check(tick(tr, time, 590), "under 10 min");
        check(!tick(tr, time, 20), "past 10 min");
        ChargeLog.Summary s = summaries(dir).get(0);
        eq("FINISHED_FALLBACK", s.reason);
        check(s.fallback, "the summary says the fallback ended it");

        // Lost readings: every read fails for 30 min
        dir = temp();
        car = new Car();
        time = new Time();
        tr = tracker(car, time, new Store(), dir);
        tr.begin(ChargeTracker.OPEN);
        tick(tr, time, 65);
        car.plug = "!error";
        car.battery = "!error";
        car.status = "!error";
        car.amps = "!error";
        car.volts = "!error";
        car.kw = "!error";
        car.gear = "!error";
        check(tick(tr, time, 1790), "29 min 50 s of failures");
        check(!tick(tr, time, 20), "30 min ends it");
        eq("LOST_READINGS", summaries(dir).get(0).reason);

        // Driven off: gear D on two reads, within 15 s (X18)
        dir = temp();
        car = new Car();
        time = new Time();
        tr = tracker(car, time, new Store(), dir);
        tr.begin(ChargeTracker.OPEN);
        tick(tr, time, 65);
        car.gear = "0x200220";
        check(tick(tr, time, 5), "one D read");
        check(!tick(tr, time, 5), "two end it");
        eq("DRIVEN_OFF", summaries(dir).get(0).reason);
    }

    private static void trackerHandOver() throws Exception {
        // T4: screen off in P, not plugged; plug at 6 min is PLUGGED, current later is a session that is not late
        Path dir = temp();
        Car car = new Car();
        car.unplugged();
        Time time = new Time();
        Store store = new Store();
        store.waitMin = 10;
        ChargeTracker tr = tracker(car, time, store, dir);
        check(tr.begin(ChargeTracker.HANDOVER), "in P: the wait starts");
        eq(ChargeRules.State.WAITING_FOR_PLUG, tr.state());
        check(tick(tr, time, 360), "6 min without a plug");
        car.plugged();
        check(tick(tr, time, 60), "the plug is seen at the next slow read");
        eq(ChargeRules.State.PLUGGED, tr.state());
        car.charging();
        check(tick(tr, time, 130), "two charging reads");
        eq(ChargeRules.State.TRACKING, tr.state());
        car.unplugged();
        tick(tr, time, 130);
        List<ChargeLog.Summary> list = summaries(dir);
        eq(1, list.size());
        check(!list.get(0).late, "the plug-in was seen: not late");

        // T5: no plug by 10 min: the service ends, nothing is saved
        dir = temp();
        car = new Car();
        car.unplugged();
        time = new Time();
        tr = tracker(car, time, store, dir);
        check(tr.begin(ChargeTracker.HANDOVER), "wait");
        check(tick(tr, time, 540), "alive at 9 min");
        check(!tick(tr, time, 120), "gone after the window");
        eq(0, summaries(dir).size());
        eq(0, dir.toFile().listFiles().length);

        // T6: not in P, no wait and no service
        car = new Car();
        car.unplugged();
        car.gear = "0x200220";
        tr = tracker(car, new Time(), store, temp());
        check(!tr.begin(ChargeTracker.HANDOVER), "gear D: nothing to do");
        car.gear = "!error";
        check(!tracker(car, new Time(), store, temp()).begin(ChargeTracker.HANDOVER), "gear unread: nothing to do");

        // The setting off, and the wait Off (the one-shot check only)
        store.on = false;
        car = new Car();
        car.unplugged();
        check(!tracker(car, new Time(), store, temp()).begin(ChargeTracker.HANDOVER), "off in Settings");
        store.on = true;
        store.waitMin = 0;
        time = new Time();
        tr = tracker(car, time, store, temp());
        check(tr.begin(ChargeTracker.HANDOVER), "the check runs");
        eq(ChargeRules.State.OFF, tr.state());
        check(!tick(tr, time, 30), "and ends in 20 s, nothing waiting");

        // T2: plugged with no current at the hand-over is PLUGGED; it waits and starts at the first current
        store.waitMin = 5;
        car = new Car();
        car.plugged();
        time = new Time();
        tr = tracker(car, time, store, temp());
        tr.begin(ChargeTracker.HANDOVER);
        eq(ChargeRules.State.PLUGGED, tr.state());
        tick(tr, time, 3600);
        eq(ChargeRules.State.PLUGGED, tr.state());
        car.charging();
        tick(tr, time, 130);
        eq(ChargeRules.State.TRACKING, tr.state());
    }

    private static void trackerHolds() throws Exception {
        Path dir = temp();
        Car car = new Car();
        Time time = new Time();
        Store store = new Store();
        ChargeTracker tr = tracker(car, time, store, dir);
        tr.begin(ChargeTracker.OPEN);
        tick(tr, time, 65);
        tr.stop(ChargeRules.Reason.STOPPED);
        eq("STOPPED", summaries(dir).get(0).reason);
        check(store.hold > 0, "the hold is stored");
        // A new service for the same plug-in (the app opened again, the watch asked again) does nothing
        time.advance(60_000);
        tr = tracker(car, time, store, dir);
        check(!tr.begin(ChargeTracker.OPEN), "held: begin says nothing to do (C16)");
        check(!tr.visible() && !tr.alive(), "and nothing shows");
        eq(1, summaries(dir).size());
        // An unplug read clears the stored hold; the next plug-in tracks
        car.unplugged();
        tr = tracker(car, time, store, dir);
        tr.begin(ChargeTracker.OPEN);
        eq(0L, store.hold);
        car.charging();
        time.advance(60_000);
        tr = tracker(car, time, store, dir);
        tr.begin(ChargeTracker.OPEN);
        tick(tr, time, 5);
        eq(ChargeRules.State.TRACKING, tr.state());
        tr.stop(ChargeRules.Reason.EXIT);
        eq("EXIT", summaries(dir).get(1).reason);
        check(store.hold > 0, "Exit holds it too");
        // The hold expires after 24 h with no unplug read
        time.advance(25 * 3_600_000L);
        tr = tracker(car, time, store, dir);
        tr.begin(ChargeTracker.OPEN);
        tick(tr, time, 5);
        eq(ChargeRules.State.TRACKING, tr.state());
        // The setting turned off mid-session ends it with its reason
        store.on = false;
        check(!tick(tr, time, 5), "off ends it");
        eq("TURNED_OFF", summaries(dir).get(2).reason);

        // The 24 h cap
        dir = temp();
        car = new Car();
        time = new Time();
        store = new Store();
        tr = tracker(car, time, store, dir);
        tr.begin(ChargeTracker.OPEN);
        tick(tr, time, 5);
        check(tick(tr, time, 24 * 3600 - 60), "alive just under 24 h");
        check(!tick(tr, time, 120), "ended at the cap");
        eq("TIME_CAP", summaries(dir).get(0).reason);
        check(new ChargeLog(dir.toFile()).traceFile(summaries(dir).get(0).start).length() < 700_000, "the trace stays small");
    }

    private static void trackerResume() throws Exception {
        Path dir = temp();
        Car car = new Car();
        Time time = new Time();
        Store store = new Store();
        ChargeTracker tr = tracker(car, time, store, dir);
        tr.begin(ChargeTracker.OPEN);
        tick(tr, time, 305);
        // The process dies: no stop, no end row. A new service 10 min later finds the car still charging
        time.advance(600_000);
        ChargeTracker next = tracker(car, time, store, dir);
        check(next.begin(ChargeTracker.OPEN), "resumes");
        eq(ChargeRules.State.TRACKING, next.state());
        tick(next, time, 60);
        car.unplugged();
        tick(next, time, 20);
        List<ChargeLog.Summary> list = summaries(dir);
        eq(1, list.size());
        eq("UNPLUGGED", list.get(0).reason);
        check(list.get(0).durationMs >= 600_000, "the session carries the gap");

        // 45 minutes later it is closed unseen, and the charge in progress is a new late session
        dir = temp();
        car = new Car();
        time = new Time();
        tr = tracker(car, time, store, dir);
        tr.begin(ChargeTracker.OPEN);
        tick(tr, time, 305);
        time.advance(45 * 60_000L);
        next = tracker(car, time, store, dir);
        next.begin(ChargeTracker.OPEN);
        tick(next, time, 10);
        list = summaries(dir);
        eq(1, list.size());
        eq(ChargeLog.ENDED_UNSEEN, list.get(0).reason);
        eq(ChargeRules.State.TRACKING, next.state());
        next.stop(ChargeRules.Reason.STOPPED);
        eq(2, summaries(dir).size());
        check(summaries(dir).get(1).late, "the new one is late");
    }

    private static void c16() throws Exception {
        // A1: after Stop the tracker is held; begin is false and nothing shows, whatever the origin
        Path dir = temp();
        Car car = new Car();
        Time time = new Time();
        Store store = new Store();
        ChargeTracker tr = tracker(car, time, store, dir);
        tr.begin(ChargeTracker.OPEN);
        tick(tr, time, 10);
        tr.stop(ChargeRules.Reason.STOPPED);
        for (int origin : new int[] {ChargeTracker.OPEN, ChargeTracker.WATCH, ChargeTracker.HANDOVER}) {
            tr = tracker(car, time, store, dir);
            check(!tr.begin(origin) && !tr.visible(), "held, origin " + origin);
        }
        // The watch releases the hold with its own reads, no service: an unplug on two reads
        final int[] asked = {0};
        final long[] now = {0};
        ChargeWatch w = new ChargeWatch(car, new Anim.Clock() {
            @Override
            public long now() {
                return now[0];
            }
        }, new Anim.Clock() {
            @Override
            public long now() {
                return BASE_WALL + now[0];
            }
        }, store, new Runnable() {
            @Override
            public void run() {
                asked[0]++;
            }
        });
        for (int i = 0; i < 4; i++) {
            now[0] += 10_000;
            w.tick();
        }
        eq(0, asked[0]);   // held: the watch asks for nothing while charging
        check(store.hold > 0, "still held while plugged and in P");
        car.unplugged();
        now[0] += 10_000;
        w.tick();
        check(store.hold > 0, "one unplugged read is not enough");
        now[0] += 10_000;
        w.tick();
        eq(0L, store.hold);
        // the gear out of P releases it too, and 24 h of wall time
        store.hold = BASE_WALL;
        car.charging();
        car.gear = "0x200220";
        now[0] += 10_000;
        w.tick();
        now[0] += 10_000;
        w.tick();
        eq(0L, store.hold);
        car.gear = "0x200230";
        store.hold = 1;
        now[0] += 10_000;
        w.tick();   // BASE_WALL + now is far past 24 h from wall 1
        eq(0L, store.hold);
        now[0] += 10_000;
        w.tick();
        now[0] += 10_000;
        w.tick();
        eq(1, asked[0]);   // released and charging: now it asks

        // A2 (CP19): a watch start with charging already under way is late too; an open that only sees a plug is not
        dir = temp();
        car = new Car();
        time = new Time();
        tr = tracker(car, time, new Store(), dir);
        tr.begin(ChargeTracker.WATCH);
        tick(tr, time, 10);
        tr.stop(ChargeRules.Reason.STOPPED);
        check(summaries(dir).get(0).late, "watch: charging at the first reading of the process is late (CP19)");
        dir = temp();
        car = new Car();
        car.plugged();
        time = new Time();
        tr = tracker(car, time, new Store(), dir);
        tr.begin(ChargeTracker.OPEN);
        car.charging();
        tick(tr, time, 15);
        tr.stop(ChargeRules.Reason.STOPPED);
        check(!summaries(dir).get(0).late, "open on a plug that was not charging yet: not late");
        dir = temp();
        car = new Car();
        time = new Time();
        tr = tracker(car, time, new Store(), dir);
        tr.begin(ChargeTracker.OPEN);
        tick(tr, time, 10);
        tr.stop(ChargeRules.Reason.STOPPED);
        check(summaries(dir).get(0).late, "open with charging under way: late");

        // A3: the notification is for the rules out of OFF only
        car = new Car();
        car.plugged();
        time = new Time();
        tr = tracker(car, time, new Store(), temp());
        check(tr.begin(ChargeTracker.OPEN), "the check runs");
        check(!tr.visible(), "and shows nothing in OFF");
        car.charging();
        tick(tr, time, 10);
        check(tr.visible(), "a session shows");
        car = new Car();
        car.unplugged();
        tr = tracker(car, new Time(), new Store(), temp());
        tr.begin(ChargeTracker.HANDOVER);
        check(tr.visible(), "the plug wait shows");

        // A4: the gear out of P ends the plug wait, and the plugged wait
        car = new Car();
        car.unplugged();
        time = new Time();
        Store ws = new Store();
        ws.waitMin = 30;
        tr = tracker(car, time, ws, temp());
        tr.begin(ChargeTracker.HANDOVER);
        car.gear = "0x200220";
        check(tick(tr, time, 60) == false, "the wait ends on D");
        car = new Car();
        car.plugged();
        time = new Time();
        tr = tracker(car, time, ws, temp());
        tr.begin(ChargeTracker.HANDOVER);
        eq(ChargeRules.State.PLUGGED, tr.state());
        car.gear = "0x200220";
        check(tick(tr, time, 240) == false, "and the plugged wait");

        // The callers' own guards, read from the source (the JVM cannot run the services)
        String drive = squash(new String(Files.readAllBytes(probe.resolve("src/com/zkerhub/link/app/DriveService.java")), StandardCharsets.UTF_8));
        check(drive.contains("if(!OpenStart.exited()){ChargeService.start(DriveService.this,ChargeTracker.WATCH);}"), "the watch's request checks Exit");
        check(drive.contains("if(store.enabled()&&(store.waitMinutes()>0||ChargeReader.plugged(CarFeed.sensors()))){ChargeService.start(this,ChargeTracker.HANDOVER);}"),
                "the hand-over starts only with something to do");
        String start = squash(new String(Files.readAllBytes(probe.resolve("src/com/zkerhub/link/app/AppStart.java")), StandardCharsets.UTF_8));
        check(start.contains("if(home!=null&&home.chargeTurn()&&!OpenStart.exited()&&ChargeReader.plugged(CarFeed.sensors())){ChargeService.start(c,ChargeTracker.OPEN);}"),
                "the open asks only when plugged");

        // A5: a hand-over that clears a stale hold by its own read then waits for the plug
        car = new Car();
        car.unplugged();
        time = new Time();
        Store held = new Store();
        held.hold = BASE_WALL - 1000;
        tr = tracker(car, time, held, temp());
        check(tr.begin(ChargeTracker.HANDOVER), "unplugged read clears the hold");
        eq(ChargeRules.State.WAITING_FOR_PLUG, tr.state());
        eq(0L, held.hold);
    }

    private static String squash(String s) {
        return s.replaceAll("\\s+", "");
    }

    private static void watch() {
        final int[] asked = {0};
        final Car car = new Car();
        final long[] now = {0};
        ChargeWatch w = new ChargeWatch(car, new Anim.Clock() {
            @Override
            public long now() {
                return now[0];
            }
        }, new Anim.Clock() {
            @Override
            public long now() {
                return BASE_WALL + now[0];
            }
        }, new Store(), new Runnable() {
            @Override
            public void run() {
                asked[0]++;
            }
        });
        // Driving (out of P, unplugged): 10 s interval
        car.unplugged();
        car.gear = "0x200220";
        w.tick();
        eq(0, asked[0]);
        int reads = car.reads;
        now[0] += 5000;
        w.tick();
        eq(reads, car.reads);   // no read before 10 s while driving
        now[0] += 5000;
        // Parked in P (unplugged): switches to 5 s interval
        car.gear = "0x200230";
        w.tick();
        reads = car.reads;
        now[0] += 2000;
        w.tick();
        eq(reads, car.reads);   // no read before 5 s while parked unplugged
        now[0] += 3000;
        // Plugged in (charging yet to start): switches to 2 s interval
        car.plugged();
        w.tick();
        eq(0, asked[0]);
        reads = car.reads;
        now[0] += 1000;
        w.tick();
        eq(reads, car.reads);   // no read before 2 s while plugged
        now[0] += 1000;
        car.charging();
        w.tick();
        eq(0, asked[0]);        // first charging read
        now[0] += 2000;
        w.tick();
        eq(1, asked[0]);        // second charging read, 2 s later
        for (int i = 0; i < 29; i++) {
            now[0] += 10_000;
            w.tick();
        }
        eq(1, asked[0]);        // not again inside 5 min
        now[0] += 10_000;
        w.tick();
        eq(2, asked[0]);        // 5 min passed: the tracker may have been held, asked again
        car.battery = "-1";
        now[0] += 10_000;
        w.tick();
        car.charging();
        now[0] += 10_000;
        w.tick();
        eq(2, asked[0]);        // one charging read after a gap is not enough
        now[0] += 10_000;
        w.tick();
        eq(3, asked[0]);        // two: a new plug-in asks at once
        // C6.E: the one-shot late check is once per coming to the front, not per resume
        OpenStart open = new OpenStart();
        check(!open.chargeTurn(), "nothing before the screen is in front");
        open.opened();
        check(open.chargeTurn(), "the first resume after a coming to the front checks");
        open.shouldStart(false);
        check(!open.chargeTurn(), "and not at the next resume");
        open.opened();
        check(open.chargeTurn(), "a new coming to the front checks again");
    }

    private static void readerAndRefusal() {
        eq(ChargeRules.Plug.CONNECTED, ChargeReader.plugOf("0x24130209"));
        eq(ChargeRules.Plug.CONNECTED, ChargeReader.plugOf("605225481"));
        eq(ChargeRules.Plug.DISCONNECTED, ChargeReader.plugOf("605225482"));
        eq(ChargeRules.Plug.UNKNOWN, ChargeReader.plugOf("255"));
        eq(ChargeRules.Plug.UNKNOWN, ChargeReader.plugOf("!error"));
        eq(ChargeRules.Plug.UNKNOWN, ChargeReader.plugOf(null));
        eq(ChargeRules.Battery.CHARGING, ChargeReader.batteryOf("0x201502"));
        eq(ChargeRules.Battery.OTHER, ChargeReader.batteryOf("0x201503"));
        eq(ChargeRules.Battery.UNKNOWN, ChargeReader.batteryOf("-1"));
        eq(ChargeRules.Battery.UNKNOWN, ChargeReader.batteryOf("!gate"));
        eq(ChargeRules.Status.ACTIVE, ChargeReader.statusOf("2"));
        eq(ChargeRules.Status.IDLE, ChargeReader.statusOf("0"));
        eq(ChargeRules.Status.UNKNOWN, ChargeReader.statusOf("255"));
        Car car = new Car();
        ChargeReader.Reading r = ChargeReader.read(car, 5, BASE_WALL, true);
        eq(ChargeRules.Park.PARKED, r.sample.park);
        near(29, r.amps, 0.001);
        near(7.1, r.kw, 0.001);
        eq("255/255/255", r.percent);
        eq("0x24130101", r.plugType);
        car.kw = "255";
        check(Double.isNaN(ChargeReader.read(car, 5, BASE_WALL, false).kw), "255 is no reading");
        car.gear = "0x200240";
        eq(ChargeRules.Park.MOVING, ChargeReader.read(car, 5, BASE_WALL, false).sample.park);
        // X1, X2: a refusal is worded for About and kept
        Store store = new Store();
        store.setFailure(ChargeService.refusal("Foreground start", new IllegalStateException()));
        eq("Foreground start refused: IllegalStateException", store.failure());
    }

    /* ------------------------------------------------------------------ rules */

    private static ChargeRules.Sample at(long sec, ChargeRules.Plug plug, ChargeRules.Battery batt, double amps, ChargeRules.Park park) {
        return new ChargeRules.Sample(sec * 1000, BASE_WALL + sec * 1000, plug, batt, amps, park);
    }

    /** Charging, 29 A, in P. */
    private static ChargeRules.Sample on(long sec) {
        return at(sec, CON, CHG, 29, PARK);
    }

    private static ChargeRules.Out step(ChargeRules r, ChargeRules.Sample s) {
        return r.step(s);
    }

    /** Steps every {@code every} seconds from {@code from} to {@code to} (both included), returns the first Out that started, ended or turned the tracker off (after the first step), else the last. */
    private static ChargeRules.Out run(ChargeRules r, long from, long to, long every, ChargeRules.Plug plug, ChargeRules.Battery batt, double amps, ChargeRules.Park park) {
        ChargeRules.Out last = null;
        for (long t = from; t <= to; t += every) {
            last = r.step(at(t, plug, batt, amps, park));
            if (last.started || last.ended != null || last.state == ChargeRules.State.OFF && t > from) {
                return last;
            }
        }
        return last;
    }

    /** A rule set whose plug window is running (PLUGGED is entered only from there, C9). */
    private static ChargeRules waiting(ChargeRules.Config cfg) {
        ChargeRules r = new ChargeRules(cfg);
        r.beginWait(0);
        return r;
    }

    private static void plugged() {
        // T2: in the plug window, plugged, 0 A for 2 h in 60 s polls: PLUGGED, nothing started, nothing ended; then charging with 29 A starts on the second read
        ChargeRules.Config two = new ChargeRules.Config();
        two.waitMinutes(30);
        ChargeRules r = waiting(two);
        // C11, T8: the entry itself. The first plugged read in the plug window is PLUGGED, with the plug-in time kept (the plug wait counts from it)
        ChargeRules.Out o = r.step(at(0, CON, OTHER, 0, PARK));
        eq(ChargeRules.State.PLUGGED, o.state);
        check(!o.started && o.ended == null && r.running(), "the first plugged read enters PLUGGED and nothing starts");
        r = waiting(two);
        r.step(at(0, DIS, NOBATT, 0, PARK));
        eq(ChargeRules.State.WAITING_FOR_PLUG, r.step(at(60, DIS, NOBATT, 0, PARK)).state);
        eq(ChargeRules.State.PLUGGED, r.step(at(120, CON, OTHER, 0, PARK)).state);
        r = waiting(two);
        o = run(r, 0, 7200, 60, CON, OTHER, 0, PARK);
        eq(ChargeRules.State.PLUGGED, o.state);
        check(!o.started && o.ended == null && r.running(), "plugged and waiting");
        check(!r.step(at(7260, CON, CHG, 29, PARK)).started, "one read is not enough");
        check(r.step(at(7320, CON, CHG, 29, PARK)).started, "starts at the second charging read");
        // C9: a plug seen with no plug window running (OFF) never enters PLUGGED and never starts: T8, opened after the charge
        r = new ChargeRules(new ChargeRules.Config());
        o = run(r, 0, 13 * 3600, 60, CON, OTHER, 0, PARK);
        check(!o.started && o.ended == null && o.state == ChargeRules.State.OFF && !r.running(), "OFF plus a plug is nothing");
        // the plug wait: 12 h by default, then the service stops
        r = waiting(two);
        o = run(r, 0, 3 * 3600, 60, CON, OTHER, 0, PARK);
        check(!o.started && o.ended == null && r.running(), "3 h plugged, no session");
        o = run(r, 3 * 3600 + 60, 13 * 3600, 60, CON, OTHER, 0, PARK);
        eq(ChargeRules.State.OFF, o.state);
        check(!r.running(), "the plug wait ends");
        // X5, C9: one predicate. The car reports charging AND the current is above the floor
        check(ChargeRules.charging(at(0, CON, CHG, 3, PARK)), "charging state and 3 A count");
        check(ChargeRules.charging(new ChargeRules.Sample(0, BASE_WALL, CON, NOBATT, 3, PARK, ChargeRules.Status.ACTIVE)), "the active status and 3 A count");
        check(!ChargeRules.charging(at(0, CON, OTHER, 3, PARK)), "3 A of conditioning with the state not charging does not");
        check(!ChargeRules.charging(at(0, CON, CHG, 0, PARK)), "the charging state with 0 A does not");
        check(!ChargeRules.charging(at(0, CON, CHG, 0.4, PARK)), "0.4 A under the floor does not");
        check(!ChargeRules.charging(at(0, DIS, CHG, 30, PARK)), "unplugged never counts");
        check(!ChargeRules.charging(at(0, NOPLUG, CHG, 30, PARK)), "an unread plug never counts");
        r = waiting(two);
        r.step(at(0, CON, OTHER, 0, PARK));
        check(!r.step(at(60, CON, CHG, 3, PARK)).started && r.step(at(120, CON, CHG, 3, PARK)).started, "PLUGGED starts on the same predicate");
        r = waiting(two);
        r.step(at(0, CON, OTHER, 0, PARK));
        check(!run(r, 60, 600, 60, CON, OTHER, 3, PARK).started, "PLUGGED does not start on 3 A with the state not charging");
        // an unplug while PLUGGED (two reads) ends it with nothing saved
        r = waiting(two);
        r.step(at(0, CON, OTHER, 0, PARK));
        eq(ChargeRules.State.PLUGGED, r.step(at(60, DIS, NOBATT, 0, PARK)).state);
        eq(ChargeRules.State.OFF, r.step(at(120, DIS, NOBATT, 0, PARK)).state);
        // X11: O3 Off, plug in, current after 45 s: one session. With none, it stops 2 min after the plug-in and not before
        ChargeRules.Config off = new ChargeRules.Config();
        off.plugHours(0);
        r = waiting(off);
        r.step(at(0, CON, OTHER, 0, PARK));
        eq(ChargeRules.State.PLUGGED, r.step(at(30, CON, OTHER, 0, PARK)).state);
        check(!r.step(at(45, CON, CHG, 29, PARK)).started, "first charging read");
        check(r.step(at(50, CON, CHG, 29, PARK)).started, "current after 45 s starts the one session");
        r = waiting(off);
        r.step(at(0, CON, OTHER, 0, PARK));
        eq(ChargeRules.State.PLUGGED, r.step(at(119, CON, OTHER, 0, PARK)).state);
        eq(ChargeRules.State.OFF, r.step(at(120, CON, OTHER, 0, PARK)).state);
    }

    private static void serviceActions() {
        eq(ChargeService.Ask.START, ChargeService.ask(ChargeService.ACTION_START));
        for (String fake : new String[] {null, "", "com.zkerhub.link.app.CHARGE_STOP", "android.intent.action.BOOT_COMPLETED", "com.zkerhub.link.app.START", DriveService.ACTION_START,
                ChargeService.ACTION_START.toLowerCase(java.util.Locale.ROOT), ChargeService.ACTION_START + " ", "android.intent.action.MAIN"}) {
            eq(ChargeService.Ask.IGNORE, ChargeService.ask(fake));
        }
    }

    private static int count(ChargeRules r, long from, long to, long every, ChargeRules.Sample proto) {
        int starts = 0;
        for (long t = from; t <= to; t += every) {
            if (r.step(new ChargeRules.Sample(t * 1000, BASE_WALL + t * 1000, proto.plug, proto.battery, proto.amps, proto.park, proto.status)).started) {
                starts++;
            }
        }
        return starts;
    }

    /** C9 (refuter-05 must-fix 1): no overlap between start and end, no churn, no restart on the same plug, done only after charging was seen. */
    private static void noChurn() {
        // the refuter's case: battery state OTHER with 3 A for 60 s in 5 s polls: 0 sessions
        ChargeRules r = new ChargeRules(new ChargeRules.Config());
        eq(0, count(r, 0, 60, 5, at(0, CON, OTHER, 3, PARK)));
        check(!r.running(), "nothing running");
        // charging state with the status idle and 29 A: one session, never ended, never restarted
        r = new ChargeRules(new ChargeRules.Config());
        ChargeRules.Sample both = new ChargeRules.Sample(0, BASE_WALL, CON, CHG, 29, PARK, ChargeRules.Status.IDLE);
        check(!ChargeRules.carSaysDone(both) && ChargeRules.charging(both), "the two predicates never overlap");
        int starts = 0;
        for (long t = 0; t <= 60; t += 5) {
            ChargeRules.Out o = r.step(new ChargeRules.Sample(t * 1000, BASE_WALL + t * 1000, CON, CHG, 29, PARK, ChargeRules.Status.IDLE));
            check(o.ended == null, "no end at " + t);
            starts += o.started ? 1 : 0;
        }
        eq(1, starts);
        // no sample is both
        for (ChargeRules.Plug pl : new ChargeRules.Plug[] {CON, DIS, NOPLUG}) {
            for (ChargeRules.Battery b : new ChargeRules.Battery[] {CHG, OTHER, NOBATT}) {
                for (ChargeRules.Status st : ChargeRules.Status.values()) {
                    ChargeRules.Sample x = new ChargeRules.Sample(0, BASE_WALL, pl, b, 3, PARK, st);
                    check(!(ChargeRules.charging(x) && ChargeRules.carSaysDone(x)), "overlap at " + pl + " " + b + " " + st);
                }
            }
        }
        // done only counts while tracking, and a start clears it: done-looking reads before the start never end the new session at once
        r = waiting(new ChargeRules.Config());
        run(r, 0, 20, 5, CON, OTHER, 0, PARK);
        r.step(at(25, CON, CHG, 29, PARK));
        check(r.step(at(30, CON, CHG, 29, PARK)).started, "started");
        eq(null, r.step(at(35, CON, OTHER, 5, PARK)).ended);   // the first done read after the start is one read, not three
        eq(ChargeRules.Reason.FINISHED, r.step(at(40, CON, OTHER, 5, PARK)).ended);
        // no restart on the same plug after FINISHED (and after the fallback) until unplug
        check(r.held(), "held after FINISHED");
        eq(0, count(r, 45, 3600, 5, at(0, CON, CHG, 29, PARK)));
        r.step(at(3605, DIS, NOBATT, 0, PARK));
        check(!r.held(), "unplug clears the hold");
        r.step(on(3700));
        check(r.step(on(3705)).started, "the next plug-in tracks");
        r = tracking();
        eq(ChargeRules.Reason.FINISHED_FALLBACK, run(r, 10, 10 + 600, 5, CON, CHG, 0.3, PARK).ended);
        check(r.held(), "held after the fallback");
        eq(0, count(r, 700, 4000, 5, at(0, CON, CHG, 29, PARK)));
        // the hold expires after 24 h of wall time even with no unplug read
        eq(1, count(r, 700 + 24 * 3600, 700 + 24 * 3600 + 5, 5, at(0, CON, CHG, 29, PARK)));
    }

    /** C9: damaged readings and out-of-range readings are bad reads. */
    private static void plausible() throws Exception {
        near(1000, ChargeMath.volts(1000), 0);
        check(Double.isNaN(ChargeMath.volts(1000.1)) && Double.isNaN(ChargeMath.volts(3.4e38)), "volts");
        near(700, ChargeMath.amps(700), 0);
        check(Double.isNaN(ChargeMath.amps(700.1)) && Double.isNaN(ChargeMath.amps(-1)), "amps");
        near(400, ChargeMath.kw(400), 0);
        check(Double.isNaN(ChargeMath.kw(400.1)) && Double.isNaN(ChargeMath.kw(Double.POSITIVE_INFINITY)), "kw");
        // a sample with an absurd current counts as no current read, so it cannot fake a start or a quiet current
        check(Double.isNaN(at(0, CON, CHG, 9999, PARK).amps), "the rules take it as no read");
        // the log writes it as no reading and the point carries NaN
        File dir = new File(temp().toFile(), "plaus");
        ChargeLog log = new ChargeLog(dir);
        ChargeLog.Session s = log.open(BASE_WALL, "AC", false, 100.0, "typed");
        s.add(0, 5000, 29.2, 7.1);
        s.add(5000, 246, 9999, 3.4e38);
        s.close("FINISHED");
        ChargeLog.Trace t = log.read(log.traceFile(BASE_WALL));
        check(Double.isNaN(t.points.get(0).volts) && !Double.isNaN(t.points.get(0).amps), "volts dropped, amps kept");
        check(Double.isNaN(t.points.get(1).amps) && Double.isNaN(t.points.get(1).kw) && t.points.get(1).volts == 246.0, "amps and kW dropped");
    }

    /** C9: a damaged header gets a summary and follows retention; a resumed session restores its start. */
    private static void damagedAndResume() throws Exception {
        File dir = new File(temp().toFile(), "dam");
        ChargeLog log = new ChargeLog(dir);
        for (int i = 1; i <= 30; i++) {
            ChargeLog.Session x = log.open(BASE_WALL + i * 1000L, "AC", false, 100.0, "typed");
            x.add(0, 240, 20, 4.8);
            x.close("FINISHED");
            check(log.record(summary(BASE_WALL + i * 1000L)), "recorded " + i);
        }
        File bad = log.traceFile(BASE_WALL);
        Files.write(bad.toPath(), "not a trace\n".getBytes(StandardCharsets.UTF_8));
        ChargeLog.Recovery rec = new ChargeLog(dir).recover(BASE_WALL + 10_000_000, false);
        eq(1, rec.added.size());
        eq(ChargeLog.DAMAGED, rec.added.get(0).reason);
        eq(BASE_WALL, rec.added.get(0).start);
        List<ChargeLog.Summary> all = new ChargeLog(dir).summaries();
        eq(31, all.size());
        eq(ChargeLog.DAMAGED, all.get(0).reason);
        check(bad.exists() && !all.get(0).archived, "nothing is deleted or archived under the limit of 90: the damaged trace stays");
        eq(0, new ChargeLog(dir).recover(BASE_WALL + 10_000_000, false).added.size());
        // a file that is no trace name adds nothing
        Files.write(new File(dir, "tjunk.zct").toPath(), "x\n".getBytes(StandardCharsets.UTF_8));
        eq(0, new ChargeLog(dir).recover(BASE_WALL + 10_000_000, false).added.size());
        // resume restores the session's age: a session 23 h 58 min old keeps its 24 h cap from the real start (X9, C9)
        File d2 = new File(temp().toFile(), "res");
        ChargeLog l2 = new ChargeLog(d2);
        ChargeLog.Session s = l2.open(BASE_WALL, "AC", false, 100.0, "typed");
        s.add(0, 246.0, 29.2, 7.1);
        long lastMs = 23 * 3_600_000L + 58 * 60_000L;
        s.add(lastMs, 246.0, 29.2, 7.1);
        s.flush();
        ChargeLog.Recovery r2 = new ChargeLog(d2).recover(BASE_WALL + lastMs + 60_000, true);
        check(r2.resume != null, "resumed");
        eq(lastMs + 60_000, r2.resume.ageMs());
        ChargeRules rules = new ChargeRules(new ChargeRules.Config());
        rules.resumeTracking(0, r2.resume.ageMs());
        check(rules.state() == ChargeRules.State.TRACKING, "tracking again");
        ChargeRules.Out o = null;
        for (long t = 5; t < 60; t += 5) {
            o = rules.step(on(t));
            check(o.ended == null, "not yet at " + t);
        }
        eq(ChargeRules.Reason.TIME_CAP, rules.step(on(60)).ended);
    }

    private static void waitWindow() {
        ChargeRules.Config cfg = new ChargeRules.Config();
        eq(5 * 60_000L, cfg.waitMs);   // C5: 5 minutes by default
        eq(12 * 3_600_000L, cfg.plugWaitMs);
        cfg.waitMinutes(10);
        // T4: plug at 6 min in a 10 min window: WAITING, then PLUGGED, then TRACKING; one session
        ChargeRules r = new ChargeRules(cfg);
        r.beginWait(0);
        eq(ChargeRules.State.WAITING_FOR_PLUG, r.state());
        eq(ChargeRules.State.WAITING_FOR_PLUG, run(r, 0, 355, 5, DIS, NOBATT, 0, PARK).state);
        eq(ChargeRules.State.PLUGGED, r.step(at(360, CON, OTHER, 0, PARK)).state);
        eq(null, r.step(at(420, CON, CHG, 29, PARK)).ended);
        ChargeRules.Out o = r.step(at(425, CON, CHG, 29, PARK));
        check(o.started, "one session");
        // T5: no plug by 10 min: stops at 10 min, nothing saved
        r = new ChargeRules(cfg);
        r.beginWait(0);
        eq(ChargeRules.State.WAITING_FOR_PLUG, run(r, 0, 595, 5, DIS, NOBATT, 0, PARK).state);
        o = r.step(at(600, DIS, NOBATT, 0, PARK));
        check(o.state == ChargeRules.State.OFF && o.ended == null && !o.started && !r.running(), "the window ends with nothing saved");
        // the wait is off (0), or the tracker is off, or held: beginWait does nothing (T6 is the caller's gear test; the rule never waits unasked)
        ChargeRules.Config none = new ChargeRules.Config();
        none.waitMinutes(0);
        r = new ChargeRules(none);
        r.beginWait(0);
        check(!r.running(), "wait Off");
        cfg.waitMinutes(500);
        eq(30 * 60_000L, cfg.waitMs);   // limited to 30 minutes
        cfg.waitMinutes(-3);
        eq(0L, cfg.waitMs);
        cfg.plugHours(99);
        eq(24 * 3_600_000L, cfg.plugWaitMs);
        // X12: plug in at 4:59 of the 5 min window: PLUGGED, and the plug wait runs from the plug-in
        ChargeRules.Config five = new ChargeRules.Config();
        five.plugHours(1);
        r = new ChargeRules(five);
        r.beginWait(0);
        eq(ChargeRules.State.WAITING_FOR_PLUG, r.step(at(298, DIS, NOBATT, 0, PARK)).state);
        eq(ChargeRules.State.PLUGGED, r.step(at(299, CON, OTHER, 0, PARK)).state);
        eq(ChargeRules.State.PLUGGED, run(r, 300, 299 + 3600 - 60, 60, CON, OTHER, 0, PARK).state);
        eq(ChargeRules.State.OFF, r.step(at(299 + 3600, CON, OTHER, 0, PARK)).state);
        // disabled: nothing waits
        ChargeRules.Config dis = new ChargeRules.Config();
        dis.enabled = false;
        r = new ChargeRules(dis);
        r.beginWait(0);
        check(!r.running() && !r.step(on(0)).started && !r.step(on(5)).started, "a tracker that is off never starts");
    }

    /** A running session: two charging reads at 0 and 5 s. */
    private static ChargeRules tracking() {
        ChargeRules r = new ChargeRules(new ChargeRules.Config());
        check(!r.step(on(0)).started, "one read is not enough");
        check(r.step(on(5)).started, "two reads start");
        return r;
    }

    private static void endsOne() {
        // T9: DISCONNECTED on two reads ends it within 10 s; one read does not (a glitch)
        ChargeRules r = tracking();
        eq(null, r.step(at(10, DIS, NOBATT, 0, PARK)).ended);
        eq(null, r.step(on(15)).ended);
        eq(null, r.step(at(20, DIS, NOBATT, 0, PARK)).ended);
        ChargeRules.Out o = r.step(at(25, DIS, NOBATT, 0, PARK));
        eq(ChargeRules.Reason.UNPLUGGED, o.ended);
        check(!r.running(), "the service stops");
        // T18: replug within 1 min: a second session (two reads start it again)
        check(!r.step(on(60)).started, "first read");
        check(r.step(on(65)).started, "a second session");
        // T11: 0 A for 2 min 50 s then 29 A: the same session
        r = tracking();
        o = run(r, 10, 10 + 170, 5, CON, CHG, 0, PARK);
        check(o.ended == null && r.state() == ChargeRules.State.TRACKING, "a pause is not the end");
        o = r.step(on(10 + 175));
        check(o.ended == null && !o.started && r.state() == ChargeRules.State.TRACKING, "the same session");
        // T19, X18: gear out of P on two reads with the plug read failing: ends within 15 s (the polls are 5 s apart)
        r = tracking();
        eq(null, r.step(at(10, NOPLUG, NOBATT, Double.NaN, MOVING)).ended);
        o = r.step(at(15, NOPLUG, NOBATT, Double.NaN, MOVING));
        eq(ChargeRules.Reason.DRIVEN_OFF, o.ended);
        r = tracking();
        eq(null, r.step(at(10, CON, CHG, 29, MOVING)).ended);
        eq(null, r.step(at(15, CON, CHG, 29, PARK)).ended);   // back in P: the count restarts
        eq(null, r.step(at(20, CON, CHG, 29, MOVING)).ended);
        eq(ChargeRules.Reason.DRIVEN_OFF, r.step(at(25, CON, CHG, 29, MOVING)).ended);
    }

    private static void finished() {
        // C7: the car's own signal ends a session. The battery state leaving CHARGING on two reads, with current still flowing: FINISHED, not the fallback
        ChargeRules r = tracking();
        eq(null, r.step(at(10, CON, OTHER, 5, PARK)).ended);
        ChargeRules.Out o = r.step(at(15, CON, OTHER, 5, PARK));
        eq(ChargeRules.Reason.FINISHED, o.ended);
        check(!r.running(), "the tracker turns itself off");
        // one read of it is a glitch: the next charging read clears it
        r = tracking();
        eq(null, r.step(at(10, CON, OTHER, 29, PARK)).ended);
        eq(null, r.step(on(15)).ended);
        eq(null, r.step(at(20, CON, OTHER, 29, PARK)).ended);
        // the charging status going idle (with no charging report) is the other candidate, behind the same predicate
        r = tracking();
        ChargeRules.Sample idle1 = new ChargeRules.Sample(10_000, BASE_WALL + 10_000, CON, NOBATT, 29, PARK, ChargeRules.Status.IDLE);
        ChargeRules.Sample idle2 = new ChargeRules.Sample(15_000, BASE_WALL + 15_000, CON, NOBATT, 29, PARK, ChargeRules.Status.IDLE);
        check(ChargeRules.carSaysDone(idle1) && !ChargeRules.carSaysDone(on(10)), "one predicate for the car's signals");
        eq(null, r.step(idle1).ended);
        eq(ChargeRules.Reason.FINISHED, r.step(idle2).ended);
        // plant row: the fallback never ends a session while the car reports charging with current above 0.5 A (3 h of it)
        r = tracking();
        o = run(r, 10, 3 * 3600, 5, CON, CHG, 29, PARK);
        check(o.ended == null && r.state() == ChargeRules.State.TRACKING, "a charging car with current is never ended by the fallback");
        r = tracking();
        o = run(r, 10, 3 * 3600, 5, CON, CHG, 0.6, PARK);
        check(o.ended == null, "0.6 A is above the floor");
        // X6, C7: no car signal, the state stays CHARGING, 0.3 A: the fallback ends it after 10 min and says so
        r = tracking();
        o = run(r, 10, 10 + 595, 5, CON, CHG, 0.3, PARK);
        check(o.ended == null, "not yet at 9 min 55 s");
        eq(ChargeRules.Reason.FINISHED_FALLBACK, r.step(at(10 + 600, CON, CHG, 0.3, PARK)).ended);
        // nothing read from the car but a low current: the same fallback
        r = tracking();
        o = run(r, 10, 10 + 595, 5, CON, NOBATT, 0.1, PARK);
        check(o.ended == null, "no state read, 9 min 55 s");
        eq(ChargeRules.Reason.FINISHED_FALLBACK, r.step(at(10 + 600, CON, NOBATT, 0.1, PARK)).ended);
        // current coming back resets the quiet clock
        r = tracking();
        run(r, 10, 10 + 500, 5, CON, CHG, 0.3, PARK);
        r.step(on(520));
        o = run(r, 525, 525 + 595, 5, CON, CHG, 0.3, PARK);
        check(o.ended == null, "the clock restarted");
        // an unreadable current is neither low nor high: it does not finish a session
        r = tracking();
        o = run(r, 10, 10 + 1000, 5, CON, CHG, Double.NaN, PARK);
        check(o.ended == null, "no current read is not a quiet current");
    }

    private static void holds() {
        // T13: Stop in a session: STOPPED, held; charging reads while still plugged do not restart it
        ChargeRules r = tracking();
        ChargeRules.Out o = r.end(ChargeRules.Reason.STOPPED, BASE_WALL + 20_000);
        eq(ChargeRules.Reason.STOPPED, o.ended);
        check(r.held() && !r.running(), "held and off");
        check(!run(r, 25, 600, 5, CON, CHG, 29, PARK).started, "no restart while plugged");
        // T14: Exit holds the same way, and the next DISCONNECTED read clears it
        r = tracking();
        eq(ChargeRules.Reason.EXIT, r.end(ChargeRules.Reason.EXIT, BASE_WALL + 20_000).ended);
        check(!run(r, 25, 300, 5, CON, CHG, 29, PARK).started, "no restart after Exit");
        r.step(at(305, DIS, NOBATT, 0, PARK));
        check(!r.held(), "unplug clears the hold");
        r.step(on(400));
        check(r.step(on(405)).started, "the next plug-in tracks");
        // the gear leaving P clears it too
        r = tracking();
        r.end(ChargeRules.Reason.STOPPED, BASE_WALL + 20_000);
        r.step(at(30, CON, CHG, 29, MOVING));
        check(!r.held(), "driving clears the hold");
        // X3: Stop, close the app, unplug while nothing runs, plug in the next day, open the app: it tracks (the hold expired after 24 h)
        r = new ChargeRules(new ChargeRules.Config());
        r.restoreHold(BASE_WALL);
        long day = 25 * 3600;
        r.step(new ChargeRules.Sample(1000, BASE_WALL + day * 1000, CON, CHG, 29, PARK));
        check(!r.held(), "the hold has expired");
        check(r.step(new ChargeRules.Sample(6000, BASE_WALL + day * 1000 + 5000, CON, CHG, 29, PARK)).started, "tracks the next day");
        // X9: the wall clock went back an hour: the age counts as 0, the hold stays; forward 23 h it stays, 24 h it clears
        r = new ChargeRules(new ChargeRules.Config());
        r.restoreHold(BASE_WALL);
        r.step(new ChargeRules.Sample(0, BASE_WALL - 3_600_000, CON, CHG, 29, PARK));
        check(r.held(), "negative age is 0");
        r.step(new ChargeRules.Sample(0, BASE_WALL + 23 * 3_600_000L, CON, CHG, 29, PARK));
        check(r.held(), "23 h");
        r.step(new ChargeRules.Sample(0, BASE_WALL + 24 * 3_600_000L, CON, CHG, 29, PARK));
        check(!r.held(), "24 h");
        // X9: the same script with the wall clock jumping an hour either way gives the same decisions (the rules run on the forward clock)
        for (long jump : new long[] {-3_600_000L, 3_600_000L}) {
            ChargeRules a = new ChargeRules(new ChargeRules.Config());
            ChargeRules b = new ChargeRules(new ChargeRules.Config());
            for (long t = 0; t < 400; t += 5) {
                ChargeRules.Out x = a.step(at(t, CON, CHG, t < 100 ? 29 : 0.2, PARK));
                ChargeRules.Out y = b.step(new ChargeRules.Sample(t * 1000, BASE_WALL + t * 1000 + (t > 200 ? jump : 0), CON, CHG, t < 100 ? 29 : 0.2, PARK));
                eq(x.state, y.state);
                eq(x.ended, y.ended);
            }
        }
        // T15: switched off mid-session: ended TURNED_OFF, not held; idle: nothing starts; on again: starts
        ChargeRules.Config cfg = new ChargeRules.Config();
        r = new ChargeRules(cfg);
        r.step(on(0));
        check(r.step(on(5)).started, "tracking");
        cfg.enabled = false;
        o = r.step(on(10));
        eq(ChargeRules.Reason.TURNED_OFF, o.ended);
        check(!r.held() && !r.running(), "no hold for a switch off");
        check(!r.step(on(15)).started && !r.step(on(20)).started, "nothing starts while off");
        cfg.enabled = true;
        r.step(on(25));
        check(r.step(on(30)).started, "starts when it is on again");
        // a Stop in PLUGGED or WAITING records no session
        r = new ChargeRules(new ChargeRules.Config());
        r.step(at(0, CON, OTHER, 0, PARK));
        o = r.end(ChargeRules.Reason.STOPPED, BASE_WALL);
        check(o.ended == null && !r.running() && r.held(), "a stop before any session saves nothing");
    }

    private static void limits() {
        // T17: 24 h of charging in 5 s polls: ended TIME_CAP at 24 h, not before
        ChargeRules r = new ChargeRules(new ChargeRules.Config());
        ChargeRules.Out o = null;
        for (long t = 0; t <= 24 * 3600; t += 5) {
            o = r.step(on(t));
            check(o.ended == null, "still running at " + t + " s");
        }
        check(r.state() == ChargeRules.State.TRACKING, "running 24 h after the first read");
        o = r.step(on(24 * 3600 + 5));   // the session started at the second read, 5 s in
        eq(ChargeRules.Reason.TIME_CAP, o.ended);
        // T20: every read failing for 5 min then good: the same session; after 30 min of failures: LOST_READINGS
        r = tracking();
        o = run(r, 10, 10 + 300, 5, NOPLUG, NOBATT, Double.NaN, PARK);
        check(o.ended == null, "5 min of failures");
        check(r.step(on(10 + 305)).ended == null && r.state() == ChargeRules.State.TRACKING, "the same session after the gap");
        r = tracking();
        o = run(r, 10, 5 + 1795, 5, NOPLUG, NOBATT, Double.NaN, PARK);
        check(o.ended == null, "29 min 50 s");
        eq(ChargeRules.Reason.LOST_READINGS, r.step(at(5 + 1800, NOPLUG, NOBATT, Double.NaN, PARK)).ended);
        // X7: the CPU slept 45 min: the next poll reads good, so it is a gap and the session lives; a bad read after the sleep ends it
        r = tracking();
        o = r.step(on(5 + 45 * 60));
        check(o.ended == null && r.state() == ChargeRules.State.TRACKING, "a fresh read after 45 min keeps the session");
        r = tracking();
        eq(ChargeRules.Reason.LOST_READINGS, r.step(at(5 + 45 * 60, NOPLUG, NOBATT, Double.NaN, PARK)).ended);
        // T47: every end leaves the service stopped; every state is bounded
        for (ChargeRules.Reason why : ChargeRules.Reason.values()) {
            r = tracking();
            r.end(why, BASE_WALL);
            check(!r.running(), why + " stops the service");
        }
        ChargeRules.Config cfg = new ChargeRules.Config();
        cfg.waitMinutes(30);
        r = new ChargeRules(cfg);
        r.beginWait(0);
        run(r, 0, 3 * 3600, 60, DIS, NOBATT, 0, PARK);
        check(!r.running(), "WAITING is over by 30 min at most");
        cfg.plugHours(24);
        r = waiting(cfg);
        run(r, 0, 25 * 3600, 60, CON, OTHER, 0, PARK);
        check(!r.running(), "PLUGGED is over by 24 h at most");
    }

    /* ------------------------------------------------------------------ maths */

    private static ChargeMath.Pt pt(long sec, double v, double a, double kw) {
        return new ChargeMath.Pt(sec * 1000, v, a, kw);
    }

    private static void ratios() {
        // The section 7.4 example: E_car 59.3 (57.7 to 59.7), 30 % to 83 % of 100 kWh, charger 60.8
        ChargeMath.Energy car = new ChargeMath.Energy(59.3, 57.7, 59.7, 0.98, false, 0.007, 1);
        ChargeMath.Range g = ChargeMath.gain(30, 83, 100);
        near(53.0, g.value, 1e-9);
        near(52.0, g.low, 1e-9);
        near(54.0, g.high, 1e-9);
        // C11: the low bound of a small or negative gain is floored at 0, never below
        g = ChargeMath.gain(30, 30.05, 100);
        near(0.05, g.value, 1e-9);
        near(0.0, g.low, 1e-9);
        g = ChargeMath.gain(30, 30, 100);
        near(0.0, g.low, 1e-9);
        near(1.0, g.high, 1e-9);
        g = ChargeMath.gain(40, 30, 100);
        near(0.0, g.low, 1e-9);
        ChargeMath.Ratios r = ChargeMath.ratios(car, 30, 83, 100, 60.8, false);
        near(89.4, r.intoBatteryOverCar.range.value, 0.05);
        near(87.1, r.intoBatteryOverCar.range.low, 0.05);
        near(93.6, r.intoBatteryOverCar.range.high, 0.05);
        near(87.2, r.intoBatteryOverCharger.range.value, 0.05);
        near(85.5, r.intoBatteryOverCharger.range.low, 0.05);
        near(88.9, r.intoBatteryOverCharger.range.high, 0.05);
        near(97.5, r.carOverCharger.range.value, 0.05);
        near(94.8, r.carOverCharger.range.low, 0.05);
        near(98.3, r.carOverCharger.range.high, 0.05);
        near(6.3, r.lossKwh, 0.05);
        check(r.intoBatteryOverCar.show && r.intoBatteryOverCharger.show && r.carOverCharger.show && !r.checkCharger, "numbers shown, charger fine");
        // T25: 8 % gain on 100 kWh: ranges but no numbers ("Too short for a sure number")
        ChargeMath.Energy small = new ChargeMath.Energy(9.0, 8.5, 9.5, 1, false, 0.007, 1);
        r = ChargeMath.ratios(small, 30, 38, 100, 9.5, false);
        check(r.intoBatteryOverCar.range != null && !r.intoBatteryOverCar.show && !r.intoBatteryOverCharger.show, "range shown, number hidden");
        // C9 (refuter-05 must-fix 2): an input of 0 or a clamped bound is never shown as a number
        ChargeMath.Energy zero = new ChargeMath.Energy(0, 0, 0, 0, false, 0, 1);
        for (ChargeMath.Ratio x : new ChargeMath.Ratio[] {ChargeMath.ratios(zero, 30, 83, 100, 60.8, false).intoBatteryOverCar,
                ChargeMath.ratios(zero, 30, 83, 100, 60.8, false).carOverCharger,
                ChargeMath.ratios(car, 30, 83, 100, 0.0, false).intoBatteryOverCharger, ChargeMath.ratios(car, 30, 83, 100, 0.0, false).carOverCharger,
                ChargeMath.ratios(car, 30, 83, 100, 5.0, false).intoBatteryOverCharger, ChargeMath.ratios(car, 30, 83, 100, 5.0, false).carOverCharger}) {
            check(!x.show && x.range == null && x.blank != null, "not shown: " + x.blank);
        }
        // a car energy that is only just above zero gives a bound past the cap: hidden too
        check(ChargeMath.ratios(new ChargeMath.Energy(0.01, 0, 0.02, 1, false, 0, 1), 30, 83, 100, 60.8, false).intoBatteryOverCar.range == null, "a clamped bound hides the ratio");
        // T26: no capacity; T24: no gain; typed percentages missing
        eq(ChargeMath.NO_CAPACITY, ChargeMath.ratios(car, 30, 83, Double.NaN, 60.8, false).intoBatteryOverCar.blank);
        eq(ChargeMath.NO_GAIN, ChargeMath.ratios(car, 83, 30, 100, 60.8, false).intoBatteryOverCharger.blank);
        eq(ChargeMath.NO_GAIN, ChargeMath.ratios(car, 50, 50, 100, 60.8, false).intoBatteryOverCar.blank);
        eq(ChargeMath.NO_PERCENT, ChargeMath.ratios(car, 30, Double.NaN, 100, 60.8, false).intoBatteryOverCar.blank);
        eq(ChargeMath.NO_PERCENT, ChargeMath.ratios(car, Double.NaN, 83, 100, 60.8, false).intoBatteryOverCharger.blank);
        // T27: no charger figure: ratios 2 and 3 blank, ratio 1 stays
        r = ChargeMath.ratios(car, 30, 83, 100, Double.NaN, false);
        eq(ChargeMath.NO_CHARGER, r.intoBatteryOverCharger.blank);
        eq(ChargeMath.NO_CHARGER, r.carOverCharger.blank);
        check(r.intoBatteryOverCar.range != null && !r.checkCharger, "ratio 1 needs no charger");
        // T28: the charger figure below what the car measured, beyond the last digit
        check(ChargeMath.ratios(car, 30, 83, 100, 50.0, false).checkCharger, "check the charger figure");
        check(!ChargeMath.ratios(car, 30, 83, 100, 57.7, false).checkCharger, "equal to the low bound is fine");
        // T30: a late session with the percentage typed at plug-in: only the charger ratio has a value
        r = ChargeMath.ratios(car, 30, 83, 100, 60.8, true);
        eq(ChargeMath.STARTED_LATE, r.intoBatteryOverCar.blank);
        eq(ChargeMath.STARTED_LATE, r.carOverCharger.blank);
        check(r.intoBatteryOverCharger.range != null, "the charger ratio stays");
    }

    private static void energy() {
        // T29: 8 h 23 min at a steady 7.0 kW (246 V, 28.46 A), 5 s samples, one 10 min gap in the middle
        List<ChargeMath.Pt> pts = new ArrayList<>();
        for (long t = 0; t <= 30180; t += 5) {
            if (t > 14000 && t < 14600) {
                continue;
            }
            pts.add(pt(t, 246.0, 28.46, 7.0));
        }
        ChargeMath.Energy e = ChargeMath.energy(pts);
        double covered = (30180 - 600) * 7.0 / 3600;
        double gapPoint = 600 * 7.0 / 3600;
        double k = 0.05 / 7.0;   // the kW step over the mean power beats V x A's disagreement (0.0002)
        near(covered + gapPoint, e.kwh, 1e-6);
        near(covered * (1 - k), e.low, 1e-6);   // a gap over 2 min: low 0
        near(covered * (1 + k) + 7.0 * 600 / 3600, e.high, 1e-6);
        near(29580.0 / 30180.0, e.coverage, 1e-9);
        check(!e.fromVxA && e.phases == 1, "power as reported, one phase");
        near(k, e.tolerance, 1e-9);
        // a gap of 1 min 50 s: the bounds are min and max of its two ends
        pts = new ArrayList<>();
        pts.add(pt(0, 246, 20, 5.0));
        pts.add(pt(110, 246, 30, 7.0));
        e = ChargeMath.energy(pts);
        near(6.0 * 110 / 3600, e.kwh, 1e-9);
        near(5.0 * 110 / 3600, e.low, 1e-9);
        near(7.0 * 110 / 3600, e.high, 1e-9);
        // T31: kW unreadable, V and A good: power from V x A, labelled
        pts = new ArrayList<>();
        for (long t = 0; t <= 3600; t += 5) {
            pts.add(pt(t, 240, 25, Double.NaN));
        }
        e = ChargeMath.energy(pts);
        near(6.0, e.kwh, 1e-9);
        check(e.fromVxA, "from V x A");
        // T32: bad values in any field are no reading: 255, NaN, -1, infinity and the failure texts are never summed
        for (String bad : new String[] {"255", "255.0", "NaN", "-1", "-0.5", "Infinity", "-Infinity", "!gate", "!error", "!absent", "", "abc", null}) {
            check(Double.isNaN(ChargeMath.clean(bad)), "no reading: " + bad);
        }
        near(7.1, ChargeMath.clean("7.1"), 0);
        near(0, ChargeMath.clean("0"), 0);
        near(246.0, ChargeMath.clean(" 246.0 "), 0);
        pts = new ArrayList<>();
        for (long t = 0; t <= 600; t += 5) {
            double kw = t == 300 ? ChargeMath.clean("255") : ChargeMath.clean("7.2");
            pts.add(pt(t, ChargeMath.clean("!error"), ChargeMath.clean("-1"), kw));
        }
        e = ChargeMath.energy(pts);
        check(!Double.isNaN(e.kwh) && !Double.isNaN(e.low) && !Double.isNaN(e.high) && !e.fromVxA, "nothing NaN in the result");
        check(e.coverage < 1 && e.coverage > 0.95, "the missing sample is a gap, not coverage: " + e.coverage);
        near(7.2 * 600 / 3600 - 0 + 0, e.kwh, 0.01);   // one missing sample bridged by its neighbours' power
        // X8: the step is the difference of the forward clock: a 10 min suspend between two samples is a gap, not 5 s
        pts = new ArrayList<>();
        for (long i = 0; i < 20; i++) {
            pts.add(pt(i * 5, 246, 29, 7.0));
        }
        for (long i = 20; i < 40; i++) {
            pts.add(pt(i * 5 + 600, 246, 29, 7.0));
        }
        e = ChargeMath.energy(pts);
        check(e.coverage < 0.25, "the suspend is a gap: coverage " + e.coverage);
        check(e.low < e.kwh - 1.0, "the bounds widen for the 10 min: low " + e.low + " of " + e.kwh);
        near(7.0 * 795 / 3600, e.kwh, 1e-9);   // 0 s to 795 s on the forward clock
        // X10: three-phase AC: V 230, A 16 per phase, P 11 kW. Power stays the reported 11 kW and k is not inflated by V x A being a third of it
        pts = new ArrayList<>();
        for (long t = 0; t <= 3600; t += 5) {
            pts.add(pt(t, 230, 16, 11.0));
        }
        e = ChargeMath.energy(pts);
        near(11.0, e.kwh, 1e-9);
        eq(3, e.phases);
        check(e.tolerance < 0.01, "k not inflated: " + e.tolerance);
        check(!e.fromVxA, "kW is not taken from V x A");
        // a sample whose kW is missing in a three-phase session uses three times V x A
        pts.add(pt(3605, 230, 16, Double.NaN));
        e = ChargeMath.energy(pts);
        check(e.fromVxA, "flagged");
        near(11.0 * 3600 / 3600 + (11.0 + 11.04) / 2 * 5 / 3600, e.kwh, 1e-6);
        // an empty or one-sample session is zero energy and zero coverage
        check(ChargeMath.energy(new ArrayList<ChargeMath.Pt>()).kwh == 0 && ChargeMath.energy(pts.subList(0, 1)).coverage == 0, "empty");
        // all zero: a flat line at 0
        pts = new ArrayList<>();
        for (long t = 0; t <= 600; t += 5) {
            pts.add(pt(t, 0, 0, 0));
        }
        e = ChargeMath.energy(pts);
        check(e.kwh == 0 && e.low == 0 && e.high == 0 && e.tolerance == 0, "zero stays zero");
    }

    private static void typed() {
        // X14: percentages: 0 to 100, whole number or up to 1 decimal place (matches car's 0.1 % live charging SoC)
        for (String bad : new String[] {"-1", "101", "100.1", "50.55", "abc", "1e1", " - ", "1 0", "0x10", "+5", "1000"}) {
            ChargeMath.Typed t = ChargeMath.parsePercent(bad);
            check(Double.isNaN(t.value) && t.note != null, "refused with a note: " + bad);
        }
        for (String good : new String[] {"0", "100", "50", "51.8", " 7 "}) {
            check(!Double.isNaN(ChargeMath.parsePercent(good).value), "taken: " + good);
        }
        near(50, ChargeMath.parsePercent("50").value, 0);
        near(51.8, ChargeMath.parsePercent("51.8").value, 1e-9);
        // 0.1 % car SoC uses tighter 0.05 % half-step bounds in gain()
        ChargeMath.Range tenthsGain = ChargeMath.gain(51.8, 61.8, 100);
        near(10.0, tenthsGain.value, 1e-6);
        near(9.9, tenthsGain.low, 1e-6);
        near(10.1, tenthsGain.high, 1e-6);
        ChargeMath.Typed empty = ChargeMath.parsePercent("");
        check(Double.isNaN(empty.value) && empty.note == null, "empty clears without a note");
        check(Double.isNaN(ChargeMath.parsePercent(null).value), "null is empty");
        // start only, end only: blank ratios with a reason
        ChargeMath.Energy car = new ChargeMath.Energy(50, 49, 51, 1, false, 0.01, 1);
        eq(ChargeMath.NO_PERCENT, ChargeMath.ratios(car, 20, ChargeMath.parsePercent("").value, 100, Double.NaN, false).intoBatteryOverCar.blank);
        eq(ChargeMath.NO_PERCENT, ChargeMath.ratios(car, ChargeMath.parsePercent("").value, 80, 100, Double.NaN, false).intoBatteryOverCar.blank);
        // T43: the charger figure 0 to 999.999, up to three decimals (e.g. 2.49 kWh)
        near(0.0, ChargeMath.parseKwh("0.0").value, 0);
        near(2.49, ChargeMath.parseKwh("2.49").value, 1e-9);
        near(999.999, ChargeMath.parseKwh("999.999").value, 1e-9);
        near(12.5, ChargeMath.parseKwh("12,5").value, 0);
        near(60, ChargeMath.parseKwh("60").value, 0);
        for (String bad : new String[] {"abc", "1000", "1000.0", "-1", "12.3456", "NaN", "1e2", ".5", "5."}) {
            ChargeMath.Typed t = ChargeMath.parseKwh(bad);
            check(Double.isNaN(t.value) && t.note != null, "refused with a note: " + bad);
        }
        ChargeMath.Typed none = ChargeMath.parseKwh("  ");
        check(Double.isNaN(none.value) && none.note == null, "empty charger figure");
        // a typed 0.0 charger figure gives a ratio that is not a number (never a division by zero shown as a number)
        ChargeMath.Ratios z = ChargeMath.ratios(car, 20, 80, 100, 0.0, false);
        check(z.carOverCharger.range == null && !z.carOverCharger.show, "a zero charger figure gives no ratio");
    }

    /* ------------------------------------------------------------------ files */

    private static ChargeLog.Summary summary(long start) {
        ChargeLog.Summary s = new ChargeLog.Summary();
        s.start = start;
        s.durationMs = 1000;
        s.plug = "AC";
        s.reason = "FINISHED";
        s.carKwh = 10;
        s.carLow = 9;
        s.carHigh = 11;
        return s;
    }

    private static void files() throws Exception {
        File dir = new File(temp().toFile(), "charge");
        ChargeLog log = new ChargeLog(dir);
        long start = BASE_WALL;
        ChargeLog.Session s = log.open(start, "AC", false, 100.0, "typed");
        for (long i = 0; i < 100; i++) {
            check(s.add(i * 5000, 246.0, 29.2, 7.1), "added");
        }
        s.state(0, "1", "2", "2", "-", "-");
        s.state(5000, "1", "2", "2", "-", "-");   // unchanged: no row
        s.state(10000, "1", "2", "2", "45", "-");
        s.close("FINISHED");
        ChargeLog.Trace t = log.read(log.traceFile(start));
        check(!t.damaged && t.damagedRows == 0, "whole");
        eq(start, t.start);
        eq("AC", t.plug);
        near(100.0, t.capacity, 0);
        eq("typed", t.capSource);
        eq(100, t.points.size());
        eq(2, t.states.size());
        eq("FINISHED", t.reason);
        near(29.2, t.points.get(7).amps, 0);
        eq(35000L, t.points.get(7).t);
        // a failed write: the folder is under a plain file. Live values still arrive, no crash, the flag is set (T22)
        File plain = new File(temp().toFile(), "plain");
        try (FileOutputStream out = new FileOutputStream(plain)) {
            out.write(1);
        }
        ChargeLog bad = new ChargeLog(new File(plain, "charge"));
        ChargeLog.Session bs = bad.open(start, "AC", false, 100.0, "typed");
        check(bs.add(0, 240, 20, 4.8) && bs.add(5000, 240, 20, 4.8), "the live samples are kept");
        bs.flush();
        bs.close("FINISHED");
        eq(2, bs.points().size());
        check(bad.saveFailed(), "the flag says not saved");
        check(!bad.record(summary(start)), "the index is not saved either");
        // T23: a trace cut mid-line: the cut row is damaged, the others readable; a garbled row in the middle is damaged and the rest read
        File cut = log.traceFile(start);
        byte[] bytes = Files.readAllBytes(cut.toPath());
        String text = new String(bytes, StandardCharsets.UTF_8);
        Files.write(cut.toPath(), text.substring(0, text.indexOf("E\t")).concat("P\t500\t246.0\t29.").getBytes(StandardCharsets.UTF_8));
        t = log.read(cut);
        eq(1, t.damagedRows);
        eq(100, t.points.size());
        check(t.reason == null && !t.damaged, "cut: still a trace, open");
        Files.write(cut.toPath(), text.replace("P\t10\t", "P\tten\t").getBytes(StandardCharsets.UTF_8));
        t = log.read(cut);
        eq(1, t.damagedRows);
        eq(99, t.points.size());
        Files.write(cut.toPath(), "garbage\nmore\n".getBytes(StandardCharsets.UTF_8));
        check(log.read(cut).damaged, "a file with no header is damaged");
        check(log.read(new File(dir, "nothere.zct")).damaged, "a missing file is damaged");
        Files.write(cut.toPath(), bytes);
        // the index: saved, read back, cut mid-line falls back to the backup (two saves make one)
        ChargeLog.Summary one = summary(start);
        one.startPct = 30;
        one.endPct = 83;
        one.chargerKwh = 60.8;
        one.capacity = 100;
        check(log.record(one), "saved");
        List<ChargeLog.Summary> list = log.summaries();
        eq(1, list.size());
        near(60.8, list.get(0).chargerKwh, 0);
        near(30, list.get(0).startPct, 0);
        check(Double.isNaN(list.get(0).capacity) == false && Double.isNaN(summary(1).startPct), "nan survives");
        check(log.record(summary(start + 1)), "second save");
        File index = new File(dir, "index");
        String idx = new String(Files.readAllBytes(index.toPath()), StandardCharsets.UTF_8);
        Files.write(index.toPath(), idx.substring(0, idx.length() - 30).getBytes(StandardCharsets.UTF_8));
        list = log.summaries();
        eq(1, list.size());   // the backup is the file before the second save
        check(!log.indexDamaged(), "the backup was read");
Files.write(new File(dir, "index.bak").toPath(), "junk".getBytes(StandardCharsets.UTF_8));
        list = log.summaries();
        eq(1, list.size());   // O4: neither file intact, so the good lines of the index are taken
        check(log.indexRepaired() && !log.indexDamaged(), "the good line was read");
        Files.write(index.toPath(), "junk".getBytes(StandardCharsets.UTF_8));
        list = log.summaries();
        check(list.isEmpty() && log.indexDamaged(), "neither readable and no good line: empty and damaged");
        // T17 (recomputed, refuter-03 correction 4): a 24 h charge: 17 280 power rows (30 B at most) and 2 880 state rows (40 B at most)
        // = 518 400 + 115 200 = 633 600 B at worst; every state row is made to differ from the last so none is skipped
        File big = new File(temp().toFile(), "big");
        ChargeLog bigLog = new ChargeLog(big);
        ChargeLog.Session bsn = bigLog.open(BASE_WALL, "AC", false, 100.0, "typed");
        int accepted = 0;
        for (long i = 0; i < 17_280; i++) {
            if (bsn.add(i * 5000, 246.0, 29.2, 7.1)) {
                accepted++;
            }
            if (i % 6 == 0) {
                bsn.state(i * 5000, "1", "2", "2", Long.toString(i % 100), Long.toString(1000 + i));
            }
        }
        eq(17_280, accepted);
        check(!bsn.add(17_280L * 5000 + 1, 246.0, 29.2, 7.1), "a row past 24 h is refused");
        bsn.close("TIME_CAP");
        long size = bigLog.traceFile(BASE_WALL).length();
        check(size <= 633_600 + 200, "24 h file is " + size + " bytes, over 633 600");
        check(size > 400_000, "24 h file is " + size + " bytes, suspiciously small");
        eq(17_280, bigLog.read(bigLog.traceFile(BASE_WALL)).points.size());
        // T21 (CP8): 31 sessions with traces stay under the default limit of 90: nothing is deleted or archived; 1001 summaries are all kept
        File ret = new File(temp().toFile(), "ret");
        ChargeLog rl = new ChargeLog(ret);
        for (int i = 0; i < 31; i++) {
            ChargeLog.Session x = rl.open(BASE_WALL + i * 1000L, "AC", false, 100.0, "typed");
            x.add(0, 240, 20, 4.8);
            x.close("FINISHED");
            check(rl.record(summary(BASE_WALL + i * 1000L)), "recorded " + i);
        }
        check(rl.traceFile(BASE_WALL).exists() && rl.traceFile(BASE_WALL + 30_000).exists(), "all 31 traces are kept");
        List<ChargeLog.Summary> kept = rl.summaries();
        eq(31, kept.size());
        check(kept.get(0).traceKept && !kept.get(0).archived, "the oldest is still in History");
        List<ChargeLog.Summary> many = new ArrayList<>();
        for (int i = 0; i < 1001; i++) {
            ChargeLog.Summary x = summary(BASE_WALL + i);
            x.traceKept = false;
            many.add(x);
        }
        File big2 = new File(temp().toFile(), "many");
        ChargeLog ml = new ChargeLog(big2);
        check(ml.saveAndTrim(many), "saved");
        List<ChargeLog.Summary> got = ml.summaries();
        eq(1001, got.size());
        eq(BASE_WALL, got.get(0).start);
        // retention deletes a trace only after its summary line is saved: with the index unsaveable, every trace stays
        File hold = new File(temp().toFile(), "hold");
        ChargeLog hl = new ChargeLog(hold);
        List<ChargeLog.Summary> all = new ArrayList<>();
        for (int i = 0; i < 31; i++) {
            ChargeLog.Session x = hl.open(BASE_WALL + i * 1000L, "AC", false, 100.0, "typed");
            x.add(0, 240, 20, 4.8);
            x.close("FINISHED");
            all.add(summary(BASE_WALL + i * 1000L));
        }
        check(new File(hold, "index.tmp").mkdir(), "block the index's temp file");
        check(!hl.saveAndTrim(all), "the save fails");
        for (int i = 0; i < 31; i++) {
            check(hl.traceFile(BASE_WALL + i * 1000L).exists(), "trace " + i + " stays when the save failed");
        }
        // C7: every record states its end reason, and a flag when the fallback ended it; a record given no reason says UNKNOWN, never blank
        File rf = new File(temp().toFile(), "reasons");
        ChargeLog rlog = new ChargeLog(rf);
        ChargeLog.Summary byCar = summary(BASE_WALL);
        byCar.reason = ChargeRules.Reason.FINISHED.name();
        ChargeLog.Summary byFallback = summary(BASE_WALL + 1);
        byFallback.reason = ChargeRules.Reason.FINISHED_FALLBACK.name();
        ChargeLog.Summary none = summary(BASE_WALL + 2);
        none.reason = "";
        check(rlog.record(byCar) && rlog.record(byFallback) && rlog.record(none), "recorded");
        List<ChargeLog.Summary> rs = rlog.summaries();
        eq(3, rs.size());
        for (ChargeLog.Summary x : rs) {
            check(x.reason != null && !x.reason.isEmpty() && !"-".equals(x.reason), "a record without an end reason at " + x.start);
        }
        check(!rs.get(0).fallback && rs.get(1).fallback && !rs.get(2).fallback, "the fallback flag marks only the fallback");
        eq(ChargeRules.Reason.FINISHED.name(), rs.get(0).reason);
        eq(ChargeRules.Reason.FINISHED_FALLBACK.name(), rs.get(1).reason);
        eq(ChargeLog.UNKNOWN, rs.get(2).reason);
        ChargeLog.Trace fb = new ChargeLog.Trace();
        fb.start = BASE_WALL + 9;
        check(ChargeLog.summarise(fb, ChargeRules.Reason.FINISHED_FALLBACK.name()).fallback, "a trace summary carries the flag");
        check(!ChargeLog.summarise(fb, ChargeRules.Reason.FINISHED.name()).fallback, "and not for the car's signal");
        eq(ChargeLog.UNKNOWN, ChargeLog.summarise(fb, null).reason);
        // X13: the process died after the end row, before the index line: the next start adds the summary
        File orph = new File(temp().toFile(), "orph");
        ChargeLog ol = new ChargeLog(orph);
        ChargeLog.Session os = ol.open(BASE_WALL, "AC", false, 100.0, "typed");
        for (long i = 0; i < 20; i++) {
            os.add(i * 5000, 246.0, 29.2, 7.1);
        }
        os.close("UNPLUGGED");
        check(ol.summaries().isEmpty(), "no index line yet");
        ChargeLog.Recovery rec = new ChargeLog(orph).recover(BASE_WALL + 3_600_000, false);
        eq(1, rec.added.size());
        eq("UNPLUGGED", rec.added.get(0).reason);
        List<ChargeLog.Summary> after = new ChargeLog(orph).summaries();
        eq(1, after.size());
        eq(BASE_WALL, after.get(0).start);
        check(after.get(0).carKwh > 0, "energy from the trace");
    }

    private static void recovery() throws Exception {
        // T12: a session killed mid-way. Rows are flushed every 30 s (F1): at most 30 s are lost
        File dir = new File(temp().toFile(), "rec");
        ChargeLog log = new ChargeLog(dir);
        ChargeLog.Session s = log.open(BASE_WALL, "AC", false, 100.0, "typed");
        long lastAdded = 0;
        for (long i = 0; i <= 63; i++) {   // 5 min 15 s of 5 s samples
            s.add(i * 5000, 246.0, 29.2, 7.1);
            lastAdded = i * 5000;
        }
        ChargeLog.Trace t = log.read(log.traceFile(BASE_WALL));
        long stored = t.lastMs();
        check(lastAdded - stored <= 30_000, "at most 30 s lost: " + (lastAdded - stored));
        check(stored > 0, "something was flushed");
        // killed here (no close). Reopen at +10 min in wall time with the car still charging: resumed with a 10 min gap
        long lastWall = BASE_WALL + stored;
        ChargeLog.Recovery rec = new ChargeLog(dir).recover(lastWall + 10 * 60_000, true);
        check(rec.resume != null && rec.added.isEmpty(), "resumed");
        ChargeLog.Session again = rec.resume;
        eq(stored / 5000 + 1, (long) again.points().size());
        again.add(777_000, 246.0, 29.2, 7.1);   // the new process's own clock
        again.add(782_000, 246.0, 29.2, 7.1);
        List<ChargeMath.Pt> pts = again.points();
        long first = pts.get(pts.size() - 2).t;
        eq(stored + 10 * 60_000, first);
        eq(first + 5000, pts.get(pts.size() - 1).t);
        ChargeMath.Energy e = ChargeMath.energy(pts);
        check(e.coverage < 1 && e.low < e.kwh, "the gap shows in the energy");
        again.close("UNPLUGGED");
        // X9: the clock gone back an hour before the next start: age 0, offsets never go backwards
        File dir2 = new File(temp().toFile(), "rec2");
        ChargeLog l2 = new ChargeLog(dir2);
        ChargeLog.Session s2 = l2.open(BASE_WALL, "AC", false, 100.0, "typed");
        for (long i = 0; i <= 30; i++) {
            s2.add(i * 5000, 246.0, 29.2, 7.1);
        }
        s2.flush();
        long stored2 = l2.read(l2.traceFile(BASE_WALL)).lastMs();
        rec = new ChargeLog(dir2).recover(BASE_WALL + stored2 - 3_600_000, true);
        check(rec.resume != null, "a clock gone back resumes");
        rec.resume.add(1000, 246.0, 29.2, 7.1);
        rec.resume.add(6000, 246.0, 29.2, 7.1);
        List<ChargeMath.Pt> p2 = rec.resume.points();
        for (int i = 1; i < p2.size(); i++) {
            check(p2.get(i).t >= p2.get(i - 1).t, "offsets never go backwards at " + i);
        }
        eq(stored2, p2.get(p2.size() - 2).t);
        // +45 min: closed ENDED_UNSEEN at its last row, a summary, no resume
        File dir3 = new File(temp().toFile(), "rec3");
        ChargeLog l3 = new ChargeLog(dir3);
        ChargeLog.Session s3 = l3.open(BASE_WALL, "AC", false, 100.0, "typed");
        for (long i = 0; i <= 30; i++) {
            s3.add(i * 5000, 246.0, 29.2, 7.1);
        }
        s3.flush();
        long stored3 = l3.read(l3.traceFile(BASE_WALL)).lastMs();
        rec = new ChargeLog(dir3).recover(BASE_WALL + stored3 + 45 * 60_000, true);
        check(rec.resume == null && rec.added.size() == 1, "closed at +45 min");
        eq(ChargeLog.ENDED_UNSEEN, rec.added.get(0).reason);
        ChargeLog.Trace closed = l3.read(l3.traceFile(BASE_WALL));
        eq(ChargeLog.ENDED_UNSEEN, closed.reason);
        eq(stored3, closed.endMs);
        // after an unplug (not charging) even a young session is closed; an hours-old one after a +1 h clock jump is never resumed
        File dir4 = new File(temp().toFile(), "rec4");
        ChargeLog l4 = new ChargeLog(dir4);
        ChargeLog.Session s4 = l4.open(BASE_WALL, "AC", false, 100.0, "typed");
        for (long i = 0; i <= 30; i++) {
            s4.add(i * 5000, 246.0, 29.2, 7.1);
        }
        s4.flush();
        long stored4 = l4.read(l4.traceFile(BASE_WALL)).lastMs();
        rec = new ChargeLog(dir4).recover(BASE_WALL + stored4 + 10 * 60_000, false);
        check(rec.resume == null && rec.added.size() == 1, "not charging: closed");
        File dir5 = new File(temp().toFile(), "rec5");
        ChargeLog l5 = new ChargeLog(dir5);
        ChargeLog.Session s5 = l5.open(BASE_WALL, "AC", false, 100.0, "typed");
        s5.add(0, 246.0, 29.2, 7.1);
        s5.flush();
        rec = new ChargeLog(dir5).recover(BASE_WALL + 3_600_000, true);
        check(rec.resume == null, "an hour-old session is not resumed");
    }

    /* ------------------------------------------------------------------ charging page 02: storage */

    /** Stands for a kill: thrown from a {@link ChargeLog.Hook} at a step. */
    private static final class Killed extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    private static void killAt(ChargeLog log, final String at) {
        log.hook = new ChargeLog.Hook() {
            @Override
            public void at(String step, long start) {
                if (step.equals(at)) {
                    throw new Killed();
                }
            }
        };
    }

    /** A closed charge: a trace of {@code rows} rows (kW 40 up, battery 20 % up, target 80 %) and its summary, recorded. */
    private static void charge(ChargeLog log, long start, int rows) throws Exception {
        ChargeLog.Session x = log.open(start, "DC", false, 100.0, "typed");
        for (int i = 0; i < rows; i++) {
            check(x.add(i * 5000L, 400, 100, 40 + i, 20 + i * 0.1, 80), "added");
        }
        x.close("FINISHED");
        check(log.record(ChargeLog.summarise(log.read(log.traceFile(start)), "FINISHED")), "recorded " + start);
    }

    private static ChargeLog.Summary byStart(List<ChargeLog.Summary> list, long start) {
        for (ChargeLog.Summary s : list) {
            if (s.start == start) {
                return s;
            }
        }
        return null;
    }

    private static List<String> names(File dir) {
        List<String> out = new ArrayList<>();
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                out.add(f.getName());
            }
        }
        java.util.Collections.sort(out);
        return out;
    }

    private static int archivedCount(List<ChargeLog.Summary> list) {
        int n = 0;
        for (ChargeLog.Summary s : list) {
            n += s.archived ? 1 : 0;
        }
        return n;
    }

    private static List<Long> starts(long first, int count) {
        List<Long> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            out.add(first + i * 1000L);
        }
        return out;
    }

    private static String oldLine(long start, String traceKept) {
        return "S\t" + start + "\t600000\tAC\tFINISHED\t0\t100.0\ttyped\t30.0\t80.0\t40.0\t38.0\t42.0\t60.8\t" + traceKept + "\t0\n";
    }

    /** An index file of the 0.20.79 format: 16 fields a line, the header, the footer with the count and the checksum. */
    private static String oldIndex(String... lines) {
        StringBuilder body = new StringBuilder("ZCI1\n");
        for (String l : lines) {
            body.append(l);
        }
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(body.toString().getBytes(StandardCharsets.UTF_8));
        return body.append("END\t").append(lines.length).append('\t').append(crc.getValue()).append('\n').toString();
    }

    /** Index: the old format reads unchanged, a bad line loses only itself, the backup is never a damaged file, every field is stored and copied. */
    private static void storageIndex() throws Exception {
        // attack 9, T20: a real 0.20.79 index with a line whose trace was dropped
        File dir = new File(temp().toFile(), "old");
        dir.mkdirs();
        String original = oldIndex(oldLine(BASE_WALL, "1"), oldLine(BASE_WALL + 1000, "0"), oldLine(BASE_WALL + 2000, "1"));
        Files.write(new File(dir, "index").toPath(), original.getBytes(StandardCharsets.UTF_8));
        ChargeLog log = new ChargeLog(dir);
        List<ChargeLog.Summary> list = log.summaries();
        eq(3, list.size());
        check(!list.get(1).traceKept && list.get(0).traceKept, "traceKept 0 and 1 read");
        near(60.8, list.get(0).chargerKwh, 0);
        eq("", list.get(0).provider);
        check(!list.get(0).pinned && !list.get(0).archived && !list.get(0).carPct && !list.get(0).tripKmReal, "new flags are off");
        check(Double.isNaN(list.get(0).peakKw) && Double.isNaN(list.get(0).limitPct) && Double.isNaN(list.get(0).unpackedBytes), "peak, limit, size missing, not 0");
        check(Double.isNaN(list.get(0).tripKwh) && Double.isNaN(list.get(0).tripAvg) && Double.isNaN(list.get(0).tripSpeed)
                && Double.isNaN(list.get(0).tripSeconds) && Double.isNaN(list.get(0).tripKm), "Trip 2 missing, not 0");
        // the archive of a line with no trace file (attack 9): marked archived, no file to find
        check(log.archive(BASE_WALL + 1000), "a figures-only line is archived");
        // the first new save upgrades the file and keeps the untouched copy once (O22)
        eq(original, new String(Files.readAllBytes(new File(dir, ChargeLog.OLD_COPY).toPath()), StandardCharsets.UTF_8));
        String upgraded = new String(Files.readAllBytes(new File(dir, "index").toPath()), StandardCharsets.UTF_8);
        eq(Theme.CHARGE_INDEX_FIELDS, upgraded.split("\n")[1].split("\t", -1).length);
        check(log.setPinned(BASE_WALL, true), "second save");
        eq(original, new String(Files.readAllBytes(new File(dir, ChargeLog.OLD_COPY).toPath()), StandardCharsets.UTF_8));
        eq(3, new ChargeLog(dir).summaries().size());

        // attacks 7, 8: one bad line in the index and its backup: the other lines are read, and the damaged file is never copied to the backup
        File d2 = new File(temp().toFile(), "bad");
        ChargeLog l2 = new ChargeLog(d2);
        for (int i = 0; i < 4; i++) {
            ChargeLog.Summary x = summary(BASE_WALL + i * 1000L);
            x.provider = "Ionity";
            x.pinned = i == 1;
            check(l2.record(x), "saved " + i);
        }
        File idx = new File(d2, "index");
        File bak = new File(d2, "index.bak");
        String text = new String(Files.readAllBytes(idx.toPath()), StandardCharsets.UTF_8);
        String garbled = text.replaceFirst("S\t" + (BASE_WALL + 2000) + "\t", "S\tnot-a-number\t");
        Files.write(idx.toPath(), garbled.getBytes(StandardCharsets.UTF_8));
        Files.write(bak.toPath(), garbled.replace("Ionity", "Ionitz").getBytes(StandardCharsets.UTF_8));
        list = new ChargeLog(d2).summaries();
        eq(3, list.size());   // the line that does not parse is lost, alone
        ChargeLog l3 = new ChargeLog(d2);
        l3.summaries();
        check(l3.indexRepaired() && !l3.indexDamaged(), "repaired from the good lines");
        eq("Ionity", list.get(0).provider);
        byte[] bakBefore = Files.readAllBytes(bak.toPath());
        check(l3.record(summary(BASE_WALL + 9000)), "a save after the repair");
        check(Arrays.equals(bakBefore, Files.readAllBytes(bak.toPath())), "a damaged file is never copied over the backup");
        eq(4, new ChargeLog(d2).summaries().size());
        // the good lines of both files are joined: the index lost its first line, the backup lost the last
        File d3 = new File(temp().toFile(), "join");
        ChargeLog l4 = new ChargeLog(d3);
        for (int i = 0; i < 3; i++) {
            check(l4.record(summary(BASE_WALL + i * 1000L)), "saved");
        }
        String full = new String(Files.readAllBytes(new File(d3, "index").toPath()), StandardCharsets.UTF_8);
        String[] ls = full.split("\n", -1);
        Files.write(new File(d3, "index").toPath(), (ls[0] + "\n" + ls[2] + "\n" + ls[3] + "\nEND\t9\t1\n").getBytes(StandardCharsets.UTF_8));
        Files.write(new File(d3, "index.bak").toPath(), (ls[0] + "\n" + ls[1] + "\n" + ls[2] + "\ncut").getBytes(StandardCharsets.UTF_8));
        eq(3, new ChargeLog(d3).summaries().size());

        // attack 10: the trace header keeps its 6 fields, and a 0.20.79 trace reads whole
        File d4 = new File(temp().toFile(), "hdr");
        ChargeLog l5 = new ChargeLog(d4);
        l5.open(BASE_WALL, "AC", false, 100.0, "typed");
        eq(6, new String(Files.readAllBytes(l5.traceFile(BASE_WALL).toPath()), StandardCharsets.UTF_8).split("\n")[0].split("\t", -1).length);
        Files.write(l5.traceFile(BASE_WALL + 1).toPath(), ("ZCT1\t" + (BASE_WALL + 1) + "\tAC\t0\t100.0\ttyped\nP\t5\t240.0\t20.0\t4.8\nE\t5\tFINISHED\n").getBytes(StandardCharsets.UTF_8));
        ChargeLog.Trace old = l5.read(l5.traceFile(BASE_WALL + 1));
        check(!old.damaged && old.points.size() == 1 && "FINISHED".equals(old.reason), "an old trace reads whole");

        // attack 18: every field is copied, kept in the index and merged by withPending (by reflection: a new field cannot be left out)
        ChargeLog.Summary full1 = new ChargeLog.Summary();
        int n = 0;
        for (java.lang.reflect.Field f : ChargeLog.Summary.class.getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                continue;
            }
            n++;
            f.setAccessible(true);
            if (f.getType() == long.class) {
                f.setLong(full1, 100 + n);
            } else if (f.getType() == double.class) {
                f.setDouble(full1, 1.5 + n);
            } else if (f.getType() == boolean.class) {
                f.setBoolean(full1, true);
            } else {
                f.set(full1, "v" + n);
            }
        }
        check(n >= 28, "the summary has its fields: " + n);
        File d5 = new File(temp().toFile(), "refl");
        ChargeLog l6 = new ChargeLog(d5);
        check(l6.save(new ArrayList<>(java.util.Collections.singletonList(full1))), "saved");
        ChargeLog.Summary back = new ChargeLog(d5).summaries().get(0);
        ChargeLog.Summary copy = full1.copy();
        ChargeLog.Summary merged = ChargeSessions.withPending(full1, new ChargeSessions.Pending(new ChargeScreenTests.MemoryPrefs()));
        for (java.lang.reflect.Field f : ChargeLog.Summary.class.getDeclaredFields()) {
            if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                eq(f.get(full1), f.get(copy));
                eq(f.get(full1), f.get(merged));
                eq(f.getName(), f.get(full1), f.get(back));
            }
        }

        // O12: peak, limit, size of old lines are filled once, and the percentages' source (O15) comes from the trace
        File d6 = new File(temp().toFile(), "fill");
        d6.mkdirs();
        ChargeLog l7 = new ChargeLog(d6);
        ChargeLog.Session x = l7.open(BASE_WALL, "DC", true, 100.0, "typed");
        for (int i = 0; i < 6; i++) {
            x.add(i * 5000L, 400, 100, 40 + i * 2, 20 + i, 80);
        }
        x.close("FINISHED");
        Files.write(new File(d6, "index").toPath(), oldIndex(oldLine(BASE_WALL, "1"), oldLine(BASE_WALL + 1000, "0")).getBytes(StandardCharsets.UTF_8));
        eq(1, l7.fillOld());
        eq(0, l7.fillOld());
        ChargeLog.Summary filled = new ChargeLog(d6).summaries().get(0);
        near(50, filled.peakKw, 0);
        near(80, filled.limitPct, 0);
        near((double) l7.traceFile(BASE_WALL).length(), filled.unpackedBytes, 0);
        check(filled.carPct, "the trace has the car's percentages");
        check(Double.isNaN(new ChargeLog(d6).summaries().get(1).unpackedBytes) && !new ChargeLog(d6).summaries().get(1).carPct, "a line with no trace is left");

        // Trip 2 and the provider travel through the index; a missing figure stays missing
        File d7 = new File(temp().toFile(), "trip");
        ChargeLog l8 = new ChargeLog(d7);
        ChargeLog.Summary t2 = summary(BASE_WALL);
        t2.tripKwh = 16.9;
        t2.tripSpeed = 27;
        t2.tripSeconds = 12660;
        t2.tripMotionKwh = 5.3;
        t2.provider = "-";
        check(l8.record(t2), "saved");
        ChargeLog.Summary t2b = new ChargeLog(d7).summaries().get(0);
        near(16.9, t2b.tripKwh, 0);
        near(27, t2b.tripSpeed, 0);
        near(12660, t2b.tripSeconds, 0);
        near(5.3, t2b.tripMotionKwh, 0);
        check(Double.isNaN(new ChargeLog.Summary().tripMotionKwh) && Double.isNaN(oldSummaryMotion()), "motion energy missing is NaN, not 0");
        check(Double.isNaN(t2b.tripAvg) && Double.isNaN(t2b.tripKm), "average and distance missing, not 0");
        eq("-", t2b.provider);
        near(95.0, ChargeTrip.distance(Double.NaN, Double.NaN, 27, 12660).km, 0.5);
        near(33.5, ChargeTrip.distance(5.3, 15.8, 27, 12660).km, 0.1);
        check(ChargeTrip.distance(Double.NaN, 15.8, Double.NaN, 100) == null && ChargeTrip.distance(5.3, Double.NaN, 27, 0) == null, "no distance without its figures");
    }

    private static double oldSummaryMotion() throws Exception {
        File dir = new File(temp().toFile(), "oldmotion");
        dir.mkdirs();
        Files.write(new File(dir, "index").toPath(), oldIndex(oldLine(BASE_WALL, "1")).getBytes(StandardCharsets.UTF_8));
        return new ChargeLog(dir).summaries().get(0).tripMotionKwh;
    }

    private static void eq(String what, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(what + ": expected <" + expected + "> but was <" + actual + ">");
        }
    }

    /** Archive and restore: the order of O2, a kill after any step, a damaged archive, the open session and the lock. */
    private static void storageArchive() throws Exception {
        // the archive: lossless, listed once, plain file gone, readable as a trace, the temporary name never ends in .zct
        File dir = new File(temp().toFile(), "arc");
        ChargeLog log = new ChargeLog(dir);
        charge(log, BASE_WALL, 8);
        byte[] original = Files.readAllBytes(log.traceFile(BASE_WALL).toPath());
        ChargeLog.Trace before = log.read(log.traceFile(BASE_WALL));
        log.hook = new ChargeLog.Hook() {
            @Override
            public void at(String step, long start) {
                if (step.equals("gz-written")) {
                    check(!log.archiveFile(start).exists() && new File(dir, "t" + start + ".zct.gz.part").exists(), "written under a name that is neither .zct nor the final one");
                }
            }
        };
        check(log.archive(BASE_WALL), "archived");
        log.hook = null;
        check(!log.traceFile(BASE_WALL).exists() && log.archiveFile(BASE_WALL).isFile(), "plain gone, gzip there");
        check(log.archiveFile(BASE_WALL).length() < original.length, "compressed");
        List<ChargeLog.Summary> list = log.summaries();
        eq(1, list.size());
        check(list.get(0).archived && !list.get(0).pinned, "flags");
        ChargeLog.Trace after = log.readTrace(BASE_WALL);
        check(!after.damaged && after.points.size() == before.points.size() && after.reason.equals(before.reason), "the curve reads back from the archive");
        near(before.points.get(7).kw, after.points.get(7).kw, 0);
        // the same bytes come back on a restore
        check(log.restore(BASE_WALL), "restored");
        check(Arrays.equals(original, Files.readAllBytes(log.traceFile(BASE_WALL).toPath())) && !log.archiveFile(BASE_WALL).exists(), "lossless");
        check(log.summaries().get(0).pinned && !log.summaries().get(0).archived, "pinned until archived again");
        check(log.archive(BASE_WALL) && !log.summaries().get(0).pinned, "archiving again unpins");

        // attacks 3, 4, T22: a kill after each step of an archive leaves one copy, listed once, and no temporary file
        for (String at : new String[] {"gz-written", "gz-renamed", "gz-verified", "index-saved", "plain-deleted"}) {
            File d = new File(temp().toFile(), "kill-" + at);
            ChargeLog l = new ChargeLog(d);
            charge(l, BASE_WALL, 6);
            killAt(l, at);
            boolean killed = false;
            try {
                l.archive(BASE_WALL);
            } catch (Killed k) {
                killed = true;
            }
            check(killed, "killed at " + at);
            ChargeLog next = new ChargeLog(d);
            ChargeLog.Recovery rec = next.recover(BASE_WALL + 1_000_000, false);
            check(rec.added.isEmpty() && rec.resume == null, at + ": nothing invented");
            List<ChargeLog.Summary> got = next.summaries();
            eq(1, got.size());
            check(next.traceFile(BASE_WALL).exists() != next.archiveFile(BASE_WALL).exists(), at + ": exactly one copy: " + names(d));
            eq(got.get(0).archived, next.archiveFile(BASE_WALL).exists());
            ChargeLog.Trace t = next.readTrace(BASE_WALL);
            check(!t.damaged && t.points.size() == 6 && "FINISHED".equals(t.reason), at + ": the curve is readable");
            for (String n : names(d)) {
                check(!n.endsWith(".part") && !n.endsWith(".del"), at + ": left " + n);
            }
        }

        // attack 4: a gzip cut short is caught by the read-back: the plain file stays, no archive, not archived
        File d2 = new File(temp().toFile(), "cut");
        ChargeLog l2 = new ChargeLog(d2);
        charge(l2, BASE_WALL, 6);
        l2.hook = new ChargeLog.Hook() {
            @Override
            public void at(String step, long start) {
                if (step.equals("gz-renamed")) {
                    try {
                        byte[] gz = Files.readAllBytes(l2.archiveFile(start).toPath());
                        Files.write(l2.archiveFile(start).toPath(), Arrays.copyOf(gz, gz.length / 2));
                    } catch (java.io.IOException e) {
                        throw new AssertionError(e);
                    }
                }
            }
        };
        check(!l2.archive(BASE_WALL), "refused");
        check(l2.traceFile(BASE_WALL).isFile() && !l2.archiveFile(BASE_WALL).exists() && !l2.summaries().get(0).archived, "the curve is not lost: " + names(d2));
        // a write that fails (the temporary name is taken by a folder): the plain file stays
        l2.hook = null;
        check(new File(d2, "t" + BASE_WALL + ".zct.gz.part").mkdir(), "block the temporary name");
        check(!l2.archive(BASE_WALL) && l2.traceFile(BASE_WALL).isFile(), "a failed write keeps the plain file");

        // attack 5, T23: a restore writes under a temporary name and a kill at any step leaves one copy and nothing that looks live
        for (String at : new String[] {"plain-written", "plain-renamed", "plain-verified", "index-saved", "gz-deleted"}) {
            File d = new File(temp().toFile(), "rkill-" + at);
            ChargeLog l = new ChargeLog(d);
            charge(l, BASE_WALL, 6);
            check(l.archive(BASE_WALL), "archived");
            if (at.equals("plain-written")) {
                l.hook = new ChargeLog.Hook() {
                    @Override
                    public void at(String step, long start) {
                        if (step.equals("plain-written")) {
                            check(!l.traceFile(start).exists() && new File(d, "t" + start + ".zct.part").exists(), "the unpacked file is not under its final name yet");
                        }
                    }
                };
                check(l.restore(BASE_WALL), "restore with the check");
                l.hook = null;
                check(l.archive(BASE_WALL), "archived again");
            }
            killAt(l, at);
            boolean killed = false;
            try {
                l.restore(BASE_WALL);
            } catch (Killed k) {
                killed = true;
            }
            check(killed, "killed at " + at);
            ChargeLog next = new ChargeLog(d);
            ChargeLog.Recovery rec = next.recover(BASE_WALL + 1_000_000, false);
            check(rec.added.isEmpty() && rec.resume == null, at + ": nothing closed or invented");
            check(ChargeSessions.live(next, d, BASE_WALL) == null, at + ": nothing live");
            check(next.traceFile(BASE_WALL).exists() != next.archiveFile(BASE_WALL).exists(), at + ": exactly one copy: " + names(d));
            eq(1, next.summaries().size());
            eq(next.summaries().get(0).archived, next.archiveFile(BASE_WALL).exists());
            check(!next.readTrace(BASE_WALL).damaged, at + ": readable");
        }

        // T24: a damaged archive: the figures stay, the curve says it cannot be read, the restore is refused and nothing is deleted
        File d3 = new File(temp().toFile(), "dmg");
        ChargeLog l3 = new ChargeLog(d3);
        charge(l3, BASE_WALL, 6);
        check(l3.archive(BASE_WALL), "archived");
        Files.write(l3.archiveFile(BASE_WALL).toPath(), "not gzip at all".getBytes(StandardCharsets.UTF_8));
        check(!l3.restore(BASE_WALL), "refused");
        check(l3.archiveFile(BASE_WALL).isFile() && l3.summaries().get(0).archived && l3.summaries().get(0).carKwh > 0, "nothing deleted, figures stay");
        check(l3.readTrace(BASE_WALL).damaged, "the curve says it cannot be read");

        // attack 6: index and backup lost, files present: archived and plain charges are listed again
        File d4 = new File(temp().toFile(), "lost");
        ChargeLog l4 = new ChargeLog(d4);
        charge(l4, BASE_WALL, 6);
        charge(l4, BASE_WALL + 1000, 6);
        check(l4.archive(BASE_WALL), "archived");
        check(new File(d4, "index").delete() && new File(d4, "index.bak").delete(), "index lost");
        ChargeLog.Recovery rec = new ChargeLog(d4).recover(BASE_WALL + 1_000_000, false);
        eq(2, rec.added.size());
        List<ChargeLog.Summary> rebuilt = new ChargeLog(d4).summaries();
        eq(2, rebuilt.size());
        check(byStart(rebuilt, BASE_WALL).archived && !byStart(rebuilt, BASE_WALL + 1000).archived, "the archive is listed as archived");
        check(byStart(rebuilt, BASE_WALL).peakKw > 0, "figures come from the trace");

        // attacks 1, 2, T25: a delete leaves a marker; a kill after any step never brings the charge back; the archived file goes too
        for (String at : new String[] {"marker", "index-saved", "files-deleted"}) {
            for (boolean archived : new boolean[] {false, true}) {
                File d = new File(temp().toFile(), "del-" + at + archived);
                ChargeLog l = new ChargeLog(d);
                charge(l, BASE_WALL, 6);
                charge(l, BASE_WALL + 1000, 6);
                if (archived) {
                    check(l.archive(BASE_WALL), "archived");
                }
                killAt(l, at);
                boolean killed = false;
                try {
                    l.delete(BASE_WALL);
                } catch (Killed k) {
                    killed = true;
                }
                check(killed, "killed");
                ChargeLog next = new ChargeLog(d);
                next.recover(BASE_WALL + 1_000_000, false);
                eq(1, next.summaries().size());
                eq(BASE_WALL + 1000, next.summaries().get(0).start);
                check(!next.traceFile(BASE_WALL).exists() && !next.archiveFile(BASE_WALL).exists(), at + archived + ": both files gone: " + names(d));
                // CP22: the marker stays until no index file lists the charge; two more saves take it round the backup
                check(next.record(summary(BASE_WALL + 90_000)) && next.record(summary(BASE_WALL + 91_000)), "two more saves");
                check(!names(d).contains("t" + BASE_WALL + ".del"), "the marker is gone");
            }
        }
        File d5 = new File(temp().toFile(), "del-ok");
        ChargeLog l5 = new ChargeLog(d5);
        charge(l5, BASE_WALL, 6);
        check(l5.archive(BASE_WALL) && l5.delete(BASE_WALL), "deleted");
        check(l5.summaries().isEmpty(), "no line left");
        for (String n : names(d5)) {
            check(!n.endsWith(".zct") && !n.endsWith(".gz") && !n.endsWith(".part"), "no trace file left: " + names(d5));
        }
        check(!l5.delete(BASE_WALL), "a second delete finds nothing");

        // attack 16, T26: the open session is never touched, by one charge, a month or a delete
        File d6 = new File(temp().toFile(), "open");
        ChargeLog l6 = new ChargeLog(d6);
        charge(l6, BASE_WALL, 6);
        ChargeLog.Session live = l6.open(BASE_WALL + 5000, "DC", false, 100.0, "typed");
        live.add(0, 400, 100, 40);
        live.flush();
        byte[] liveBytes = Files.readAllBytes(l6.traceFile(BASE_WALL + 5000).toPath());
        List<Long> month = starts(BASE_WALL, 10);
        month.add(BASE_WALL + 5000);
        ChargeLog.Batch all = l6.batch(ChargeLog.Batch.ARCHIVE, month);
        all.run();
        check(all.finished() && all.done() == 1 && all.failed() == 10, "only the stored charge moved: " + all.done() + "/" + all.failed());
        check(!l6.delete(BASE_WALL + 5000) && !l6.restore(BASE_WALL + 5000) && !l6.archive(BASE_WALL + 5000), "the open session is refused");
        check(Arrays.equals(liveBytes, Files.readAllBytes(l6.traceFile(BASE_WALL + 5000).toPath())), "its trace is as it was");
        check(l6.recover(BASE_WALL + 10_000, true).resume != null, "and it still resumes");

        // attack 15: a batch on another thread and the tracker's saves never lose each other's change
        File d7 = new File(temp().toFile(), "lock");
        ChargeLog a = new ChargeLog(d7);
        final ChargeLog b = new ChargeLog(d7);
        for (int i = 0; i < 40; i++) {
            charge(a, BASE_WALL + i * 1000L, 3);
        }
        final Throwable[] failure = new Throwable[1];
        Thread t1 = new Thread(a.batch(ChargeLog.Batch.ARCHIVE, starts(BASE_WALL, 40)));
        Thread t2 = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    for (int i = 0; i < 40; i++) {
                        if (!b.record(summary(BASE_WALL + 1_000_000 + i))) {
                            throw new AssertionError("not saved " + i);
                        }
                    }
                } catch (Throwable e) {
                    failure[0] = e;
                }
            }
        });
        t1.start();
        t2.start();
        t1.join();
        t2.join();
        check(failure[0] == null, "recorder: " + failure[0]);
        List<ChargeLog.Summary> end = new ChargeLog(d7).summaries();
        eq(80, end.size());
        eq(40, archivedCount(end));

        // attack 14: a batch runs off the calling thread: start() returns while the worker is still inside a step
        File d8 = new File(temp().toFile(), "async");
        ChargeLog l8 = new ChargeLog(d8);
        for (int i = 0; i < 3; i++) {
            charge(l8, BASE_WALL + i * 1000L, 3);
        }
        final java.util.concurrent.CountDownLatch inside = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        l8.hook = new ChargeLog.Hook() {
            @Override
            public void at(String step, long start) {
                if (step.equals("gz-written")) {
                    inside.countDown();
                    try {
                        go.await(3, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        throw new AssertionError(e);
                    }
                }
            }
        };
        ChargeLog.Batch run = l8.batch(ChargeLog.Batch.ARCHIVE, starts(BASE_WALL, 3)).start();
        check(!run.finished() && run.done() == 0, "start() came back with the batch still running");
        check(inside.await(3, java.util.concurrent.TimeUnit.SECONDS), "the worker is inside a step");
        go.countDown();
        for (int i = 0; i < 300 && !run.finished(); i++) {
            Thread.sleep(10);
        }
        check(run.finished() && run.done() == 3, "the batch finished: " + run.done());
    }

    /** The kept limit: pinned charges count in neither the limit nor the question, Unlimited, over by 1 and by many, the tracker obeys it. */
    private static void storageLimit() throws Exception {
        // attack 13: 365 plain, 10 pinned, 25 archived: lowering to 30 would archive 335
        File dir = new File(temp().toFile(), "count");
        ChargeLog log = new ChargeLog(dir);
        List<ChargeLog.Summary> list = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            ChargeLog.Summary s = summary(BASE_WALL + i * 1000L);
            s.pinned = i >= 365 && i < 375;
            s.archived = i >= 375;
            s.traceKept = false;
            list.add(s);
        }
        check(log.save(list), "saved");
        eq(335, log.wouldArchive(30));
        eq(275, log.wouldArchive(90));
        eq(0, log.wouldArchive(365));
        eq(0, log.wouldArchive(Theme.CHARGE_KEEP_UNLIMITED));
        eq(0, log.wouldArchive(1000));

        // attack 11: 90 pinned charges and the limit 90: a charge that ends is not archived at once
        File d2 = new File(temp().toFile(), "pins");
        Store st = new Store();
        ChargeLog l2 = new ChargeLog(d2, st);
        List<ChargeLog.Summary> pins = new ArrayList<>();
        for (int i = 0; i < 90; i++) {
            ChargeLog.Summary s = summary(BASE_WALL + i * 1000L);
            s.pinned = true;
            pins.add(s);
        }
        check(l2.save(pins), "saved");
        charge(l2, BASE_WALL + 500_000, 3);
        eq(0, archivedCount(l2.summaries()));
        check(l2.traceFile(BASE_WALL + 500_000).exists(), "the new charge is in History");

        // T21: over the limit by 1: the oldest moves to the archive and nothing is deleted
        File d3 = new File(temp().toFile(), "over1");
        Store s3 = new Store();
        s3.keep = 5;
        ChargeLog l3 = new ChargeLog(d3, s3);
        for (int i = 0; i < 6; i++) {
            charge(l3, BASE_WALL + i * 1000L, 3);
        }
        List<ChargeLog.Summary> got = l3.summaries();
        eq(1, archivedCount(got));
        check(got.get(0).archived && l3.archiveFile(BASE_WALL).isFile() && !l3.traceFile(BASE_WALL).exists(), "the oldest is archived: " + names(d3));
        for (int i = 1; i < 6; i++) {
            check(l3.traceFile(BASE_WALL + i * 1000L).isFile(), "newer charge " + i + " keeps its plain trace");
        }
        // by many: the limit is lowered: the question's number, a few per save, the rest by the batch; nothing is deleted
        File d4 = new File(temp().toFile(), "many");
        Store s4 = new Store();
        s4.keep = 10;
        ChargeLog l4 = new ChargeLog(d4, s4);
        for (int i = 0; i < 10; i++) {
            charge(l4, BASE_WALL + i * 1000L, 3);
        }
        eq(0, archivedCount(l4.summaries()));
        s4.keep = 2;
        eq(8, l4.wouldArchive(2));
        charge(l4, BASE_WALL + 20_000, 3);
        eq(Theme.CHARGE_ARCHIVE_STEP, archivedCount(l4.summaries()));
        ChargeLog.Batch rest = l4.archiveOverLimit();
        eq(9 - Theme.CHARGE_ARCHIVE_STEP, rest.total());
        rest.run();
        List<ChargeLog.Summary> fin = l4.summaries();
        eq(11, fin.size());
        eq(9, archivedCount(fin));
        for (ChargeLog.Summary s : fin) {
            check(l4.traceFile(s.start).isFile() != s.archived && l4.archiveFile(s.start).isFile() == s.archived, "one file per charge, none deleted at " + s.start);
        }
        // Unlimited: nothing moves, however many
        File d5 = new File(temp().toFile(), "unl");
        Store s5 = new Store();
        s5.keep = Theme.CHARGE_KEEP_UNLIMITED;
        ChargeLog l5 = new ChargeLog(d5, s5);
        for (int i = 0; i < 100; i++) {
            check(l5.record(summary(BASE_WALL + i)), "recorded");
        }
        eq(0, archivedCount(l5.summaries()));
        // T23: a restored charge stays in History when it is over the limit
        File d6 = new File(temp().toFile(), "pinned");
        Store s6 = new Store();
        s6.keep = 3;
        ChargeLog l6 = new ChargeLog(d6, s6);
        for (int i = 0; i < 4; i++) {
            charge(l6, BASE_WALL + i * 1000L, 3);
        }
        check(l6.summaries().get(0).archived && l6.restore(BASE_WALL), "restored");
        for (int i = 4; i < 8; i++) {
            charge(l6, BASE_WALL + i * 1000L, 3);
        }
        ChargeLog.Summary r = byStart(l6.summaries(), BASE_WALL);
        check(r.pinned && !r.archived && l6.traceFile(BASE_WALL).isFile(), "the restored charge stays");
        eq(3, l6.summaries().size() - archivedCount(l6.summaries()) - 1);
        // a month restored together
        check(l6.batch(ChargeLog.Batch.RESTORE, starts(BASE_WALL + 1000, 3)).start() != null, "started");
        for (int i = 0; i < 300 && l6.summaries().get(1).archived; i++) {
            Thread.sleep(10);
        }
        // attack 12: the tracker obeys the stored limit, not the default
        File d7 = temp().toFile();
        Store s7 = new Store();
        s7.keep = 2;
        for (int i = 0; i < 3; i++) {
            Car car = new Car();
            Time time = new Time();
            time.wall = BASE_WALL + i * 100_000_000L;
            ChargeTracker tr = new ChargeTracker(car, time, s7, d7);
            tr.begin(ChargeTracker.WATCH);
            tick(tr, time, 15);
            tr.stop(ChargeRules.Reason.STOPPED);
        }
        List<ChargeLog.Summary> tracked = new ChargeLog(d7).summaries();
        eq(3, tracked.size());
        check(tracked.get(0).archived && !tracked.get(1).archived && !tracked.get(2).archived, "the tracker archived the oldest at limit 2");
        // every place that makes a log gives it the store (the page and the status read the same limit)
        File src = new File(probe.toFile(), "src/com/zkerhub/link/app");
        for (File f : src.listFiles()) {
            if (!f.getName().endsWith(".java") || f.getName().equals("ChargeLog.java")) {
                continue;
            }
            String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            for (int at = text.indexOf("new ChargeLog("); at >= 0; at = text.indexOf("new ChargeLog(", at + 1)) {
                int depth = 0;
                int commas = 0;
                for (int i = at + "new ChargeLog".length(); i < text.length(); i++) {
                    char c = text.charAt(i);
                    depth += c == '(' ? 1 : c == ')' ? -1 : 0;
                    commas += c == ',' && depth == 1 ? 1 : 0;
                    if (depth == 0) {
                        break;
                    }
                }
                check(commas == 1, f.getName() + " makes a ChargeLog without the store (the kept limit would be the default)");
            }
        }
        String all = new String(Files.readAllBytes(new File(src, "Theme.java").toPath()), StandardCharsets.UTF_8);
        check(!all.contains("CHARGE_KEEP_TRACES") && !all.contains("CHARGE_KEEP_SUMMARIES"), "the fixed 30 and 1000 are gone");
        String act = new String(Files.readAllBytes(new File(src, "ChargeActivity.java").toPath()), StandardCharsets.UTF_8);
        check(!act.contains("CHARGE_KEEP_") && !act.contains("keep the newest"), "and so are the texts that name them");
    }

    /** The provider (CP4, CP12): cleaning, the 24-character rule, the saved names, and the open session's name reaching the index. */
    private static void storageProvider() throws Exception {
        eq("a b c", ChargeSessions.cleanProvider("a\tb\nc"));
        eq("Ionity", ChargeSessions.cleanProvider("  Ionity \r\n"));
        eq("", ChargeSessions.cleanProvider(" \t\n "));
        eq("", ChargeSessions.cleanProvider(null));
        eq("a b", ChargeSessions.cleanProvider("a    b"));
        String twentyFour = "abcdefghijklmnopqrstuvwx";
        eq(twentyFour, ChargeSessions.cleanProvider(twentyFour + "yz"));
        // attack 21: an emoji at the cut goes whole or not at all; marks and joiners stay with their letter
        String emoji = new String(Character.toChars(0x1F600));
        eq(twentyFour.substring(0, 23) + emoji, ChargeSessions.cleanProvider(twentyFour.substring(0, 23) + emoji + "zz"));
        eq(twentyFour, ChargeSessions.cleanProvider(twentyFour + emoji));
        String cut = ChargeSessions.cleanProvider(twentyFour.substring(0, 22) + "é́" + "tail");
        check(!cut.endsWith("e") || cut.length() == 22 + 1, "a letter keeps its mark: " + cut);
        for (int i = 0; i < cut.length(); i++) {
            check(!Character.isLowSurrogate(cut.charAt(i)) || i > 0 && Character.isHighSurrogate(cut.charAt(i - 1)), "no half character");
        }
        String zwj = ChargeSessions.cleanProvider(twentyFour.substring(0, 23) + "‍" + emoji);
        check(!zwj.endsWith("‍"), "no dangling joiner");
        // the same name in other capitals, whatever the device language
        java.util.Locale was = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(new java.util.Locale("tr", "TR"));
            check(ChargeSessions.sameProvider("TITAN", "titan"), "TITAN is titan in Turkish too");
            ChargeStore.Prefs prefs = new ChargeStore.Prefs(new ChargeScreenTests.MemoryPrefs());
            eq("Titan", prefs.useProvider("Titan"));
            eq("Titan", prefs.useProvider("TITAN"));
            eq(1, prefs.providers().size());
        } finally {
            java.util.Locale.setDefault(was);
        }
        // the saved names: newest used first, the saved spelling reused (O19), empty clears and saves nothing, × removes from the list only
        ChargeStore.Prefs prefs = new ChargeStore.Prefs(new ChargeScreenTests.MemoryPrefs());
        eq("Shell", prefs.useProvider(" Shell "));
        eq("Ionity", prefs.useProvider("Ionity"));
        eq("Fastned", prefs.useProvider("Fastned"));
        eq("[Fastned, Ionity, Shell]", prefs.providers().toString());
        eq("Shell", prefs.useProvider("SHELL"));
        eq("[Shell, Fastned, Ionity]", prefs.providers().toString());
        eq("", prefs.useProvider("   "));
        eq(3, prefs.providers().size());
        prefs.removeProvider("fastned");
        eq("[Shell, Ionity]", prefs.providers().toString());
        File dir = new File(temp().toFile(), "prov");
        ChargeLog log = new ChargeLog(dir, prefs);
        ChargeLog.Summary s = summary(BASE_WALL);
        s.provider = "Ionity";
        check(log.record(s), "saved");
        prefs.removeProvider("Ionity");
        eq("Ionity", new ChargeLog(dir, prefs).summaries().get(0).provider);   // past charges keep it
        // attack 20: no provider reads back as empty, never "-"
        check(log.record(summary(BASE_WALL + 1)), "saved");
        eq("", byStart(new ChargeLog(dir, prefs).summaries(), BASE_WALL + 1).provider);
        // a text with a tab, a newline or 48 UTF-16 units never breaks the line
        ChargeLog.Summary odd = summary(BASE_WALL + 2);
        odd.provider = "x\ty\nz" + emoji + emoji + emoji + emoji + emoji + emoji + emoji + emoji + emoji + emoji + emoji + emoji + emoji + emoji + emoji + emoji + emoji + emoji + emoji + emoji;
        check(log.record(odd), "saved");
        List<ChargeLog.Summary> back = new ChargeLog(dir, prefs).summaries();
        eq(3, back.size());
        eq("x y z" + emoji.repeat(19), byStart(back, BASE_WALL + 2).provider);

        // attack 17, T12: the open session's provider, typed figures and Trip 2 are kept with it; the process dies; they reach the index
        for (boolean resumed : new boolean[] {true, false}) {
            File d = temp().toFile();
            ChargeScreenTests.MemoryPrefs mem = new ChargeScreenTests.MemoryPrefs();
            Store store = new Store();
            store.pending = new ChargeSessions.Pending(mem);
            Car car = new Car();
            Time time = new Time();
            ChargeTracker tr = new ChargeTracker(car, time, store, d);
            tr.begin(ChargeTracker.WATCH);
            tick(tr, time, 130);
            long start = 0;
            for (String n : names(d)) {
                if (n.endsWith(".zct")) {
                    start = Long.parseLong(n.substring(1, n.length() - 4));
                }
            }
            check(start > 0, "a session is open");
            store.pending.setProvider(start, "  Ionity ");
            store.pending.set(start, "30", "80", "60.8");
            ChargeSessions.Trip trip = new ChargeSessions.Trip();
            trip.kwh = 16.9;
            trip.speed = 30;
            trip.seconds = 7200;
            trip.motionKwh = 5.3;
            store.pending.setTrip(start, trip);
            // the process is killed here: a new tracker and a new clock
            Time later = new Time();
            later.t = 1000;
            later.wall = time.wall + (resumed ? 60_000 : 45 * 60_000);
            Car car2 = new Car();
            if (resumed) {
                ChargeTracker tr2 = new ChargeTracker(car2, later, store, d);
                check(tr2.begin(ChargeTracker.WATCH), "resumed");
                tick(tr2, later, 15);
                car2.unplugged();
                tick(tr2, later, 30);
            } else {
                car2.unplugged();
                new ChargeTracker(car2, later, store, d).begin(ChargeTracker.WATCH);
            }
            List<ChargeLog.Summary> sums = new ChargeLog(d).summaries();
            eq(1, sums.size());
            eq("Ionity", sums.get(0).provider);
            near(60.8, sums.get(0).chargerKwh, 0);
            near(16.9, sums.get(0).tripKwh, 0);
            near(5.3, sums.get(0).tripMotionKwh, 0);
            near(60, sums.get(0).tripKm, 0.01);
            check(!sums.get(0).tripKmReal && Double.isNaN(sums.get(0).tripAvg), "calculated distance, missing average stays missing");
            check(mem.data.isEmpty(), "the kept figures are cleared once they are in the index: " + mem.data.keySet());
        }
        // attack 19: archived charges keep their pending figures through prune
        File d9 = new File(temp().toFile(), "prune");
        ChargeScreenTests.MemoryPrefs mem = new ChargeScreenTests.MemoryPrefs();
        ChargeSessions.Pending pend = new ChargeSessions.Pending(mem);
        ChargeLog l9 = new ChargeLog(d9);
        charge(l9, BASE_WALL, 3);
        check(l9.archive(BASE_WALL), "archived");
        ChargeLog.Summary figuresOnly = summary(BASE_WALL + 9);
        figuresOnly.archived = true;
        figuresOnly.traceKept = false;
        check(l9.record(figuresOnly), "a charge archived with its figures only");
        pend.set(BASE_WALL, "", "", "55");
        pend.set(BASE_WALL + 9, "", "", "44");
        pend.set(BASE_WALL + 77, "", "", "12");
        ChargeSessions.prune(pend, l9);
        eq("55", pend.get(BASE_WALL)[2]);
        eq("44", pend.get(BASE_WALL + 9)[2]);
        eq("", pend.get(BASE_WALL + 77)[2]);
    }

    /** Late sessions (CP14, CP19, O15, O16): ratios, averages, the share payload and the tracker's rule. */
    private static void storageLate() throws Exception {
        // attack 29: a late charge with the car's percentages: only the car ratio, the charger's kWh is never divided by
        ChargeLog.Summary s = summary(BASE_WALL);
        s.late = true;
        s.carPct = true;
        s.startPct = 30.1;
        s.endPct = 50.1;
        s.capacity = 100;
        s.carKwh = 21;
        s.carLow = 20.9;
        s.carHigh = 21.1;
        s.chargerKwh = 60;
        ChargeMath.Ratios r = ChargeSessions.ratios(s, Double.NaN);
        check(r.intoBatteryOverCar.show, "the car ratio shows");
        near(20.0 / 21.0 * 100, r.intoBatteryOverCar.range.value, 0.01);
        eq(ChargeMath.STARTED_LATE, r.intoBatteryOverCharger.blank);
        eq(ChargeMath.STARTED_LATE, r.carOverCharger.blank);
        check(!r.checkCharger, "no warning about a figure that is never used");
        near(20.0 / 21.0 * 100, ChargeText.efficiency(s, Double.NaN), 0.01);
        near(20.0 / 21.0 * 100, ChargeText.historyStats(java.util.Collections.singletonList(s), 0, Double.NaN).avgEfficiencyPct, 0.01);
        // a late charge whose start was typed: only the charger ratio, as before
        s.carPct = false;
        r = ChargeSessions.ratios(s, Double.NaN);
        eq(ChargeMath.STARTED_LATE, r.intoBatteryOverCar.blank);
        check(r.intoBatteryOverCharger.show, "the charger ratio shows");
        near(20.0 / 60.0 * 100, r.intoBatteryOverCharger.range.value, 0.01);
        // a charge that was not late has all three
        s.late = false;
        r = ChargeSessions.ratios(s, Double.NaN);
        check(r.intoBatteryOverCar.show && r.intoBatteryOverCharger.show && r.carOverCharger.show, "all three");
        // T13: the typed figure 0, and a figure under the gain, are checked
        s.chargerKwh = 0;
        eq(ChargeMath.CHECK_FIGURES, ChargeSessions.ratios(s, Double.NaN).intoBatteryOverCharger.blank);
        s.chargerKwh = 15;
        check(ChargeSessions.ratios(s, Double.NaN).checkCharger, "typed less than the car measured: check the figures");
        s.chargerKwh = Double.NaN;
        eq(ChargeMath.NO_CHARGER, ChargeSessions.ratios(s, Double.NaN).intoBatteryOverCharger.blank);
        // typing a different start percentage makes it the user's, not the car's (O15)
        File dir = new File(temp().toFile(), "late");
        ChargeLog log = new ChargeLog(dir);
        ChargeLog.Summary typed = summary(BASE_WALL);
        typed.late = true;
        typed.carPct = true;
        typed.startPct = 30;
        typed.endPct = 50;
        check(ChargeSessions.apply(log, typed, "30", "50", "60").isEmpty() && typed.carPct, "the same percentages stay the car's");
        check(ChargeSessions.apply(log, typed, "25", "50", "60").isEmpty() && !typed.carPct, "a changed one is typed");

        // attack 30: the share payload of a late charge carries no charger kWh; any other charge does
        ChargeLog.Summary share = summary(BASE_WALL);
        share.chargerKwh = 62.4;
        share.startPct = 20;
        share.endPct = 80;
        share.capacity = 100;
        String plain = ChargeShare.encodePayload(share, null, Double.NaN, 0);
        share.late = true;
        String late = ChargeShare.encodePayload(share, null, Double.NaN, 0);
        eq(6240, decodeU16(plain, 11));
        eq(0xFFFF, decodeU16(late, 11));
        check(decodeU16(late, 9) == decodeU16(plain, 9), "the car's kWh is kept");

        // attack 31, T11: the tracker. A cold start whose first plug read fails and a watch that finds the car charging: late
        Car car = new Car();
        car.plug = "255";
        Time time = new Time();
        File d1 = temp().toFile();
        ChargeTracker tr = new ChargeTracker(car, time, new Store(), d1);
        tr.begin(ChargeTracker.WATCH);
        tick(tr, time, 5);
        car.charging();
        tick(tr, time, 15);
        tr.stop(ChargeRules.Reason.STOPPED);
        check(new ChargeLog(d1).summaries().get(0).late, "already charging at the first good reading: late");
        // the car was seen driving or unplugged first: not late (the one method another builder calls)
        car = new Car();
        car.plug = "255";
        time = new Time();
        File d2 = temp().toFile();
        tr = new ChargeTracker(car, time, new Store(), d2);
        tr.begin(ChargeTracker.WATCH);
        tr.seenAway();
        car.charging();
        tick(tr, time, 15);
        tr.stop(ChargeRules.Reason.STOPPED);
        check(!new ChargeLog(d2).summaries().get(0).late, "seen away before: not late");
        // seen unplugged by its own reading
        car = new Car();
        car.unplugged();
        time = new Time();
        File d3 = temp().toFile();
        tr = new ChargeTracker(car, time, new Store(), d3);
        tr.begin(ChargeTracker.WATCH);
        tick(tr, time, 5);
        car.charging();
        tick(tr, time, 15);
        tr.stop(ChargeRules.Reason.STOPPED);
        check(!new ChargeLog(d3).summaries().get(0).late, "first good reading was unplugged: not late");
    }

    private static int decodeU16(String payload, int at) {
        String b64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
        int bits = 0;
        int acc = 0;
        List<Integer> bytes = new ArrayList<>();
        for (char c : payload.toCharArray()) {
            acc = acc << 6 | b64.indexOf(c);
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                bytes.add(acc >> bits & 0xFF);
            }
        }
        return bytes.get(at) << 8 | bytes.get(at + 1);
    }

    /** Reads: one trace read cached, sizes without reading, recover parses only what lacks a summary, the live trace, the newest archived, months. */
    private static void storageReads() throws Exception {
        // attack 42: the live page's trace is parsed again only when the file changed
        File dir = new File(temp().toFile(), "cache");
        ChargeLog log = new ChargeLog(dir);
        ChargeLog.Session x = log.open(BASE_WALL, "AC", false, 100.0, "typed");
        x.add(0, 240, 20, 4.8);
        x.flush();
        ChargeLog.TraceCache cache = new ChargeLog.TraceCache(log);
        long now = System.currentTimeMillis();
        for (int i = 0; i < 10; i++) {
            check(ChargeSessions.live(log, cache, dir, now) != null, "live");
        }
        eq(1, cache.reads());
        x.add(5000, 240, 20, 4.8);
        x.flush();
        eq(2, ChargeSessions.live(log, cache, dir, now).points.size());
        eq(2, cache.reads());
        // attack 43: sizes come from the file system: an unreadable file still counts
        File d2 = new File(temp().toFile(), "size");
        ChargeLog l2 = new ChargeLog(d2);
        charge(l2, BASE_WALL, 20);
        long expected = 0;
        for (File f : d2.listFiles()) {
            expected += f.length();
        }
        check(l2.traceFile(BASE_WALL).setReadable(false), "make it unreadable");
        try {
            eq(expected, l2.diskBytes());
            eq(l2.traceFile(BASE_WALL).length(), l2.traceBytes(BASE_WALL));
        } finally {
            l2.traceFile(BASE_WALL).setReadable(true);
        }
        // attack 44: recover parses only the traces that lack a summary
        File d3 = new File(temp().toFile(), "recover");
        ChargeLog l3 = new ChargeLog(d3);
        for (int i = 0; i < 12; i++) {
            charge(l3, BASE_WALL + i * 1000L, 3);
        }
        ChargeLog fresh = new ChargeLog(d3);
        check(fresh.recover(BASE_WALL + 1_000_000, false).added.isEmpty(), "nothing to add");
        eq(0, fresh.reads());
        Files.copy(l3.traceFile(BASE_WALL).toPath(), new File(d3, "t" + (BASE_WALL + 500) + ".zct").toPath());
        ChargeLog fresh2 = new ChargeLog(d3);
        // the copy has the header of another start: it is read once and listed under the start in its file name, and listed once however often the process starts
        fresh2.recover(BASE_WALL + 1_000_000, false);
        eq(1, fresh2.reads());
        for (int again = 0; again < 3; again++) {
            new ChargeLog(d3).recover(BASE_WALL + 1_000_000, false);
        }
        List<ChargeLog.Summary> listed = new ChargeLog(d3).summaries();
        eq(13, listed.size());
        check(byStart(listed, BASE_WALL + 500) != null, "listed under the name's start");
        // attack 45: the peak and the size of an archived charge are in the index: listing them unpacks nothing
        File d4 = new File(temp().toFile(), "peak");
        ChargeLog l4 = new ChargeLog(d4);
        for (int i = 0; i < 3; i++) {
            charge(l4, BASE_WALL + i * 1000L, 5);
        }
        check(l4.batch(ChargeLog.Batch.ARCHIVE, starts(BASE_WALL, 3)).start() != null, "started");
        for (int i = 0; i < 300 && archivedCount(l4.summaries()) < 3; i++) {
            Thread.sleep(10);
        }
        ChargeLog listing = new ChargeLog(d4);
        List<ChargeLog.Summary> archived = ChargeSessions.archived(listing.summaries());
        eq(3, archived.size());
        near(44, archived.get(0).peakKw, 0);
        near(80, archived.get(0).limitPct, 0);
        check(archived.get(0).unpackedBytes > 100, "the unpacked size is in the index");
        eq(0, listing.reads());
        // attack 50, O18: the newest charge archived: the card's chart still has its curve
        ChargeLog.Trace newest = new ChargeLog.TraceCache(listing).of(BASE_WALL + 2000);
        check(newest != null && !newest.damaged && newest.points.size() == 5, "the curve of the newest, read from the archive");
        String status = new String(Files.readAllBytes(new File(probe.toFile(), "src/com/zkerhub/link/app/ChargeStatus.java").toPath()), StandardCharsets.UTF_8);
        check(status.contains("cache.of(summary.start)"), "the card's trace comes through the cache, plain or archived");
        String page = new String(Files.readAllBytes(new File(probe.toFile(), "src/com/zkerhub/link/app/ChargeActivity.java").toPath()), StandardCharsets.UTF_8);
        check(page.contains("ChargeSessions.live(log, status.cache(),"), "the page's two-second tick reads the live trace through the cache");
        // attack 46: a clock set back: the live charge has the older start and is still found; a charge restored during it does not hide it
        File d5 = new File(temp().toFile(), "back");
        ChargeLog l5 = new ChargeLog(d5);
        charge(l5, BASE_WALL + 100_000, 3);
        ChargeLog.Session open = l5.open(BASE_WALL, "AC", false, 100.0, "typed");
        open.add(0, 240, 20, 4.8);
        open.flush();
        long t = System.currentTimeMillis();
        check(l5.traceFile(BASE_WALL + 100_000).setLastModified(t - 10_000), "older write");
        check(l5.traceFile(BASE_WALL).setLastModified(t - 20_000), "the live one is a little older still");
        ChargeLog.Trace found = ChargeSessions.live(l5, d5, t);
        check(found != null && found.start == BASE_WALL, "the open charge is live whatever its start");
        // attack 47, T28: months by the start in the zone, years apart, the year change, a zone that moves a charge
        java.util.TimeZone utc = java.util.TimeZone.getTimeZone("UTC");
        java.util.TimeZone auckland = java.util.TimeZone.getTimeZone("Pacific/Auckland");
        ChargeLog.Summary dec25 = summary(at(utc, 2025, 12, 15, 12, 0));
        ChargeLog.Summary dec26 = summary(at(utc, 2026, 12, 15, 12, 0));
        ChargeLog.Summary eve = summary(at(utc, 2026, 12, 31, 23, 50));
        dec25.carKwh = 10;
        dec26.carKwh = 20;
        eve.carKwh = 30;
        dec26.durationMs = 3_600_000;
        eve.durationMs = 1_800_000;
        List<ChargeLog.Summary> three = new ArrayList<>(java.util.Arrays.asList(dec25, eve, dec26));
        List<ChargeText.Month> months = ChargeText.months(three, utc, Double.NaN);
        eq(2, months.size());
        eq(2026, months.get(0).year);
        eq(12, months.get(0).month);
        eq(2, months.get(0).count());
        eq(eve.start, months.get(0).charges.get(0).start);
        near(50, months.get(0).carKwh, 0);
        eq(5_400_000L, months.get(0).durationMs);
        eq(2025, months.get(1).year);
        check(Double.isNaN(months.get(1).avgEfficiencyPct), "no efficiency without percentages: missing, not 0");
        months = ChargeText.months(three, auckland, Double.NaN);
        eq(3, months.size());
        eq(2027, months.get(0).year);
        eq(1, months.get(0).month);
        eq(1, months.get(0).count());
        eq(0, ChargeText.months(new ArrayList<ChargeLog.Summary>(), utc, Double.NaN).size());
        // the average efficiency of a month: the charges that have one
        dec26.startPct = 20;
        dec26.endPct = 40;
        dec26.capacity = 100;
        dec26.chargerKwh = 25;
        near(80, ChargeText.months(three, utc, Double.NaN).get(0).avgEfficiencyPct, 0.01);
    }

    private static long at(java.util.TimeZone zone, int year, int month, int day, int hour, int minute) {
        java.util.Calendar c = java.util.Calendar.getInstance(zone);
        c.clear();
        c.set(year, month - 1, day, hour, minute, 0);
        return c.getTimeInMillis();
    }

    private static String lateOldLine(long start) {
        return "S\t" + start + "\t600000\tAC\tFINISHED\t1\t100.0\ttyped\t30.0\t80.0\t40.0\t39.9\t40.1\t-\t1\t0\n";
    }

    /** Refuter 04's four must-fixes and N1 to N8 and the two plants that survived it. */
    private static void storageFixes() throws Exception {
        String emoji = new String(Character.toChars(0x1F600));
        // MF1: an old line is filled when the fill ran on it, not when its size is set: a charger kWh saved first does not block the fill
        File d1 = new File(temp().toFile(), "mf1");
        d1.mkdirs();
        ChargeLog l1 = new ChargeLog(d1);
        ChargeLog.Session x = l1.open(BASE_WALL, "DC", true, 100.0, "typed");
        for (int i = 0; i < 6; i++) {
            x.add(i * 5000L, 400, 100, 40 + i * 7, 30 + i * 10, 80);
        }
        x.close("FINISHED");
        Files.write(new File(d1, "index").toPath(), oldIndex(lateOldLine(BASE_WALL)).getBytes(StandardCharsets.UTF_8));
        ChargeLog.Summary old = l1.summaries().get(0);
        eq("", ChargeSessions.apply(l1, old, "30", "80", "60"));
        check(Double.isNaN(l1.summaries().get(0).peakKw), "not filled yet");
        eq(1, l1.fillOld());
        ChargeLog.Summary done = l1.summaries().get(0);
        near(75, done.peakKw, 0);
        near(80, done.limitPct, 0);
        check(done.carPct, "the car's percentages");
        eq(ChargeMath.STARTED_LATE, ChargeSessions.ratios(done, Double.NaN).intoBatteryOverCharger.blank);
        eq(0, l1.fillOld());
        // MF2: a charge kept as figures only is archived and restored like any other
        File d2 = new File(temp().toFile(), "mf2");
        d2.mkdirs();
        Files.write(new File(d2, "index").toPath(), oldIndex(oldLine(BASE_WALL, "0")).getBytes(StandardCharsets.UTF_8));
        ChargeLog l2 = new ChargeLog(d2);
        check(l2.archive(BASE_WALL) && l2.summaries().get(0).archived, "archived");
        ChargeLog.Batch back = l2.batch(ChargeLog.Batch.RESTORE, starts(BASE_WALL, 1));
        back.run();
        check(back.done() == 1 && back.failed() == 0, "restored: " + back.done() + "/" + back.failed());
        check(!l2.summaries().get(0).archived && l2.summaries().get(0).pinned, "back in History, pinned");
        // MF3: a damaged trace gets its pending figures and provider like any other charge entering the index
        File d3 = new File(temp().toFile(), "mf3");
        d3.mkdirs();
        Files.write(new File(d3, "t" + BASE_WALL + ".zct").toPath(), new byte[64]);
        Store s3 = new Store();
        s3.pending = new ChargeSessions.Pending(new ChargeScreenTests.MemoryPrefs());
        s3.pending.set(BASE_WALL, "", "", "12.3");
        s3.pending.setProvider(BASE_WALL, "Shell");
        new ChargeLog(d3, s3).recover(BASE_WALL + 1_000_000, false);
        ChargeLog.Summary dm = new ChargeLog(d3).summaries().get(0);
        eq(ChargeLog.DAMAGED, dm.reason);
        near(12.3, dm.chargerKwh, 0);
        eq("Shell", dm.provider);
        // MF4: one identity, the file name's start: a header that disagrees makes no second line at any start
        File d4 = new File(temp().toFile(), "mf4");
        ChargeLog l4 = new ChargeLog(d4);
        charge(l4, BASE_WALL, 4);
        Files.move(l4.traceFile(BASE_WALL).toPath(), new File(d4, "t" + (BASE_WALL + 7) + ".zct").toPath());
        check(new File(d4, "index").delete(), "index lost");
        new File(d4, "index.bak").delete();
        for (int i = 0; i < 3; i++) {
            new ChargeLog(d4).recover(BASE_WALL + 1_000_000, false);
            eq(1, new ChargeLog(d4).summaries().size());
        }
        eq(BASE_WALL + 7, new ChargeLog(d4).summaries().get(0).start);
        // N1: a trim that was cut short goes on at the next start of the tracker
        File d5 = temp().toFile();
        ChargeLog l5 = new ChargeLog(d5);
        for (int i = 0; i < 6; i++) {
            charge(l5, BASE_WALL + i * 1000L, 3);
        }
        Store s5 = new Store();
        s5.keep = 2;
        Car car5 = new Car();
        car5.unplugged();
        new ChargeTracker(car5, new Time(), s5, d5).begin(ChargeTracker.WATCH);
        for (int i = 0; i < 300 && archivedCount(l5.summaries()) < 4; i++) {
            Thread.sleep(10);
        }
        eq(4, archivedCount(l5.summaries()));
        // N2: a deleted charge never returns: not from the backup, not from a stale save; its marker goes when no index file lists it
        File d6 = new File(temp().toFile(), "n2");
        ChargeLog l6 = new ChargeLog(d6);
        charge(l6, BASE_WALL, 3);
        charge(l6, BASE_WALL + 1000, 3);
        ChargeLog.Summary stale = l6.summaries().get(0);
        check(l6.delete(BASE_WALL), "deleted");
        Files.write(new File(d6, "index").toPath(), "junk".getBytes(StandardCharsets.UTF_8));
        eq(1, new ChargeLog(d6).summaries().size());
        new ChargeLog(d6).recover(BASE_WALL + 1_000_000, false);
        eq(1, new ChargeLog(d6).summaries().size());
        check(!l6.record(stale), "a stale copy cannot bring it back");
        check(l6.record(summary(BASE_WALL + 5000)) && l6.record(summary(BASE_WALL + 6000)), "two more saves");
        check(!names(d6).contains("t" + BASE_WALL + ".del"), "the marker went once neither file lists the charge: " + names(d6));
        eq(3, l6.summaries().size());
        // N2: a delete killed after its files, then a recover whose save fails
        File d7 = new File(temp().toFile(), "n2b");
        ChargeLog l7 = new ChargeLog(d7);
        charge(l7, BASE_WALL, 3);
        charge(l7, BASE_WALL + 1000, 3);
        killAt(l7, "marker");
        try {
            l7.delete(BASE_WALL);
        } catch (Killed k) {
            // killed
        }
        check(new File(d7, "index.tmp").mkdir(), "block the save");
        new ChargeLog(d7).recover(BASE_WALL + 1_000_000, false);
        eq(1, new ChargeLog(d7).summaries().size());
        // N3: the charge just recorded is never archived by its own trim, whatever its date
        File d8 = new File(temp().toFile(), "n3");
        Store s8 = new Store();
        s8.keep = 2;
        ChargeLog l8 = new ChargeLog(d8, s8);
        charge(l8, BASE_WALL + 10_000, 3);
        charge(l8, BASE_WALL + 11_000, 3);
        charge(l8, BASE_WALL, 3);   // the clock was set back
        check(!byStart(l8.summaries(), BASE_WALL).archived && byStart(l8.summaries(), BASE_WALL + 10_000).archived, "the older of the others went");
        // N4: two reads that failed are not equal: a plain file that cannot be read is never deleted
        File d9 = new File(temp().toFile(), "n4");
        ChargeLog l9 = new ChargeLog(d9);
        charge(l9, BASE_WALL, 4);
        killAt(l9, "index-saved");
        try {
            l9.archive(BASE_WALL);
        } catch (Killed k) {
            // killed with both files and the archived flag
        }
        Files.write(l9.archiveFile(BASE_WALL).toPath(), "damaged".getBytes(StandardCharsets.UTF_8));
        check(l9.traceFile(BASE_WALL).setReadable(false), "unreadable");
        try {
            new ChargeLog(d9).recover(BASE_WALL + 1_000_000, false);
            check(l9.traceFile(BASE_WALL).exists(), "the plain file is still there");
        } finally {
            l9.traceFile(BASE_WALL).setReadable(true);
        }
        // N6: three oldest files that cannot be read do not stop the trim of the others
        File d10 = new File(temp().toFile(), "n6");
        Store s10 = new Store();
        ChargeLog l10 = new ChargeLog(d10, s10);
        for (int i = 0; i < 8; i++) {
            charge(l10, BASE_WALL + i * 1000L, 3);
        }
        for (int i = 0; i < 3; i++) {
            check(l10.traceFile(BASE_WALL + i * 1000L).setReadable(false), "unreadable");
        }
        try {
            s10.keep = 3;
            charge(l10, BASE_WALL + 20_000, 3);
            eq(0, archivedCount(l10.summaries()));   // three tries a save, done or failed (CP25): all three were on unreadable files
            for (int i = 0; i < 3; i++) {
                check(l10.traceFile(BASE_WALL + i * 1000L).setReadable(true), "readable again");
            }
            charge(l10, BASE_WALL + 21_000, 3);   // they are skipped for the rest of the run, so the next three go
            eq(3, archivedCount(l10.summaries()));
            for (int i = 0; i < 3; i++) {
                check(l10.traceFile(BASE_WALL + i * 1000L).exists() && !byStart(l10.summaries(), BASE_WALL + i * 1000L).archived, "unreadable ones are skipped, not deleted");
            }
        } finally {
            for (int i = 0; i < 3; i++) {
                l10.traceFile(BASE_WALL + i * 1000L).setReadable(true);
            }
        }
        // N5: a cut last row is closed off before anything is appended, for a resumed session and for one closed unseen
        for (boolean resume : new boolean[] {true, false}) {
            File d = new File(temp().toFile(), "n5" + resume);
            ChargeLog l = new ChargeLog(d);
            ChargeLog.Session open = l.open(BASE_WALL, "AC", false, 100.0, "typed");
            for (int i = 0; i < 3; i++) {
                open.add(i * 5000L, 246.0, 29.2, 7.1);
            }
            open.flush();
            Files.write(l.traceFile(BASE_WALL).toPath(), "P\t99\t246.0\t29.".getBytes(StandardCharsets.UTF_8), java.nio.file.StandardOpenOption.APPEND);
            ChargeLog.Recovery rec = new ChargeLog(d).recover(BASE_WALL + 20_000, resume);
            if (resume) {
                check(rec.resume != null, "resumed");
                rec.resume.add(100_000, 246.0, 29.2, 7.1);
                rec.resume.add(105_000, 246.0, 29.2, 7.1);
                rec.resume.close("UNPLUGGED");
            }
            ChargeLog.Trace t = l.read(l.traceFile(BASE_WALL));
            eq(resume ? "UNPLUGGED" : ChargeLog.ENDED_UNSEEN, t.reason);
            eq(1, t.damagedRows);
            eq(resume ? 5 : 3, t.points.size());
        }
        // N7: a flag is two letters and is never cut between them
        String flag = new String(Character.toChars(0x1F1E9)) + new String(Character.toChars(0x1F1EA));
        eq("abcdefghijklmnopqrstuvw", ChargeSessions.cleanProvider("abcdefghijklmnopqrstuvw" + flag + "xyz"));
        eq("abcdefghijklmnopqrstuv" + flag, ChargeSessions.cleanProvider("abcdefghijklmnopqrstuv" + flag + "xyz"));
        // N8: a stored 45.300003 and the typed 45.3 are the same percentage: the car's stays the car's
        ChargeLog.Summary pct = summary(BASE_WALL);
        pct.late = true;
        pct.carPct = true;
        pct.startPct = 45.300003;
        pct.endPct = 60.0;
        eq("", ChargeSessions.apply(new ChargeLog(temp().toFile()), pct, "45.3", "60", "30"));
        check(pct.carPct && pct.startPct == 45.300003, "still the car's");
        // survivor 1: the plain file stays until the index is saved: a save that fails loses nothing
        File d11 = new File(temp().toFile(), "sv1");
        ChargeLog l11 = new ChargeLog(d11);
        charge(l11, BASE_WALL, 4);
        byte[] orig = Files.readAllBytes(l11.traceFile(BASE_WALL).toPath());
        l11.hook = new ChargeLog.Hook() {
            @Override
            public void at(String step, long start) {
                if (step.equals("gz-verified")) {
                    check(new File(d11, "index.tmp").mkdir(), "block the index save");
                }
            }
        };
        check(!l11.archive(BASE_WALL), "refused");
        check(Arrays.equals(orig, Files.readAllBytes(l11.traceFile(BASE_WALL).toPath())) && !l11.archiveFile(BASE_WALL).exists(), "the plain file is intact: " + names(d11));
        // and a restore whose save fails keeps its archive
        l11.hook = null;
        new File(d11, "index.tmp").delete();
        check(l11.archive(BASE_WALL), "archived");
        l11.hook = new ChargeLog.Hook() {
            @Override
            public void at(String step, long start) {
                if (step.equals("plain-verified")) {
                    check(new File(d11, "index.tmp").mkdir(), "block the index save");
                }
            }
        };
        check(!l11.restore(BASE_WALL) && l11.archiveFile(BASE_WALL).isFile(), "a failed save keeps the archive");
        // survivor 2: a page's older copy of a line cannot undo an archive
        File d12 = new File(temp().toFile(), "sv2");
        ChargeLog l12 = new ChargeLog(d12);
        charge(l12, BASE_WALL, 4);
        ChargeLog.Summary older = l12.summaries().get(0);
        check(l12.archive(BASE_WALL), "archived");
        check(l12.record(older), "the page saves its copy");
        check(l12.summaries().get(0).archived && l12.archiveFile(BASE_WALL).isFile(), "still archived");
    }

    /** Trip 2 as the car shows it after a drive of 33 km: 6.8 kWh, 15.8 kWh/100 km, 18 km/h, 6780 s, 5.3 kWh in motion. */
    private static void trip(Car car) {
        car.energy = "6.8";
        car.average = "15.8";
        car.speed = "180";
        car.time = "6780";
        car.motion = "5.3";
    }

    private static void noTrip(Car car) {
        car.energy = "255";
        car.average = "255";
        car.speed = "255";
        car.time = "255";
        car.motion = "255";
    }

    /** Ticks 5 s at a time until the session has started, so the next tick is the first one after the start. */
    private static void untilTracking(ChargeTracker tr, Time time) {
        for (int i = 0; i < 40 && tr.state() != ChargeRules.State.TRACKING; i++) {
            tick(tr, time, 5);
        }
        eq("started", ChargeRules.State.TRACKING, tr.state());
    }

    private static Store tripStore() {
        Store st = new Store();
        st.pending = new ChargeSessions.Pending(new ChargeScreenTests.MemoryPrefs());
        return st;
    }

    /** Waits for the plug, then the charge starts and ends. */
    private static ChargeTracker tripCharge(Car car, Time time, Store st, File dir) {
        car.unplugged();
        ChargeTracker tr = new ChargeTracker(car, time, st, dir);
        check(tr.begin(ChargeTracker.HANDOVER), "the plug wait starts");
        car.plugged();
        tick(tr, time, 120);
        car.charging();
        tick(tr, time, 130);
        car.unplugged();
        tick(tr, time, 130);
        return tr;
    }

    private static List<ChargeLog.Summary> lines(File dir, Store st) {
        return new ChargeLog(dir, st).summaries();
    }

    /** CP29: at a charge's start the app reads Trip 2 once and saves what the car gives; nothing is kept, sampled or used up. */
    private static void tripPlain() throws Exception {
        // a normal start: the figures reach the line, the distance is CP21's and marked as calculated
        File dir = new File(temp().toFile(), "p1");
        Car car = new Car();
        Time time = new Time();
        Store st = tripStore();
        trip(car);
        tripCharge(car, time, st, dir);
        List<ChargeLog.Summary> list = lines(dir, st);
        eq("one charge", 1, list.size());
        near(6.8, list.get(0).tripKwh, 0);
        near(15.8, list.get(0).tripAvg, 0);
        near(18, list.get(0).tripSpeed, 0);
        near(6780, list.get(0).tripSeconds, 0);
        near(5.3, list.get(0).tripMotionKwh, 0);
        near(33.5, list.get(0).tripKm, 0.1);
        check(!list.get(0).tripKmReal, "the distance is marked as calculated");
        eq("nothing pending", 0, st.pending.starts().size());

        // two charges without a drive: both carry the car's figures
        time.advance(Theme.CHARGE_HOUR_MS);
        tripCharge(car, time, st, dir);
        list = lines(dir, st);
        eq("two charges", 2, list.size());
        eq("both have the figures", 2, count(list, 6.8));

        // a charge that stops half way and the next starts right after, the car never moved
        dir = new File(temp().toFile(), "p3");
        car = new Car();
        time = new Time();
        st = tripStore();
        trip(car);
        car.unplugged();
        ChargeTracker tr = new ChargeTracker(car, time, st, dir);
        check(tr.begin(ChargeTracker.HANDOVER), "wait");
        car.plugged();
        tick(tr, time, 120);
        car.charging();
        untilTracking(tr, time);
        tick(tr, time, 20);
        car.unplugged();
        tick(tr, time, 130);
        car.charging();
        tr = new ChargeTracker(car, time, st, dir);
        tr.begin(ChargeTracker.WATCH);
        tick(tr, time, 20);
        car.unplugged();
        tick(tr, time, 130);
        list = lines(dir, st);
        check(list.size() >= 2, "two lines: " + list.size());
        eq("each carries the figures", list.size(), count(list, 6.8));

        // nothing at first, then the figures within 30 s
        dir = new File(temp().toFile(), "p4");
        car = new Car();
        time = new Time();
        st = tripStore();
        car.unplugged();
        tr = new ChargeTracker(car, time, st, dir);
        tr.begin(ChargeTracker.HANDOVER);
        car.plugged();
        tick(tr, time, 120);
        car.charging();
        untilTracking(tr, time);
        check(st.pending.starts().isEmpty(), "nothing yet: the car had no figures");
        tick(tr, time, 10);
        trip(car);
        tick(tr, time, 5);
        near(6.8, st.pending.trip(st.pending.starts().get(0)).kwh, 0);
        car.unplugged();
        tick(tr, time, 130);
        near(6.8, lines(dir, st).get(0).tripKwh, 0);

        // nothing for 30 s: the charge has none, and the reading stops
        dir = new File(temp().toFile(), "p5");
        car = new Car();
        time = new Time();
        st = tripStore();
        car.unplugged();
        tr = new ChargeTracker(car, time, st, dir);
        tr.begin(ChargeTracker.HANDOVER);
        car.plugged();
        tick(tr, time, 120);
        car.charging();
        untilTracking(tr, time);
        tick(tr, time, 40);
        int reads = car.tripReads;
        tick(tr, time, 30);
        eq("no reading after the 30 s", reads, car.tripReads);
        trip(car);
        tick(tr, time, 10);
        check(st.pending.starts().isEmpty(), "figures after the 30 s are too late");
        car.unplugged();
        tick(tr, time, 130);
        check(Double.isNaN(lines(dir, st).get(0).tripKwh) && Double.isNaN(lines(dir, st).get(0).tripKm), "no figures on the charge");

        // one figure missing for good: the others are saved, the distance falls back to speed x time
        dir = new File(temp().toFile(), "p6");
        car = new Car();
        time = new Time();
        st = tripStore();
        trip(car);
        car.motion = "255";
        car.unplugged();
        tr = new ChargeTracker(car, time, st, dir);
        tr.begin(ChargeTracker.HANDOVER);
        car.plugged();
        tick(tr, time, 120);
        car.charging();
        untilTracking(tr, time);
        tick(tr, time, 40);
        reads = car.tripReads;
        tick(tr, time, 20);
        eq("it stops asking after 30 s", reads, car.tripReads);
        car.unplugged();
        tick(tr, time, 130);
        ChargeLog.Summary one = lines(dir, st).get(0);
        near(6.8, one.tripKwh, 0);
        check(Double.isNaN(one.tripMotionKwh), "the missing figure stays missing");
        near(33.9, one.tripKm, 0.05);

        // each figure is taken as soon as the car gives it, and kept
        dir = new File(temp().toFile(), "p7");
        car = new Car();
        time = new Time();
        st = tripStore();
        car.energy = "6.8";
        car.unplugged();
        tr = new ChargeTracker(car, time, st, dir);
        tr.begin(ChargeTracker.HANDOVER);
        car.plugged();
        tick(tr, time, 120);
        car.charging();
        untilTracking(tr, time);
        long open = st.pending.starts().get(0);
        near(6.8, st.pending.trip(open).kwh, 0);
        check(Double.isNaN(st.pending.trip(open).seconds), "the time is not there yet");
        car.time = "6780";
        car.speed = "180";
        car.energy = "9.9";
        tick(tr, time, 5);
        near(6780, st.pending.trip(open).seconds, 0);
        near(6.8, st.pending.trip(open).kwh, 0);

        // the app opened mid-charge: read at that moment
        dir = new File(temp().toFile(), "p8");
        car = new Car();
        time = new Time();
        st = tripStore();
        trip(car);
        car.charging();
        tr = new ChargeTracker(car, time, st, dir);
        check(tr.begin(ChargeTracker.WATCH), "watch");
        tick(tr, time, 30);
        car.unplugged();
        tick(tr, time, 130);
        list = lines(dir, st);
        check(list.get(0).late, "late");
        near(6.8, list.get(0).tripKwh, 0);

        // killed and resumed: the figures were kept with the session; the resumed one reads no Trip 2 again
        dir = new File(temp().toFile(), "p9");
        car = new Car();
        time = new Time();
        st = tripStore();
        trip(car);
        car.unplugged();
        tr = new ChargeTracker(car, time, st, dir);
        tr.begin(ChargeTracker.HANDOVER);
        car.plugged();
        tick(tr, time, 120);
        car.charging();
        untilTracking(tr, time);
        tick(tr, time, 10);
        open = st.pending.starts().get(0);
        near(6.8, st.pending.trip(open).kwh, 0);
        ChargeTracker second = new ChargeTracker(car, time, st, dir);
        car.energy = "9.9";
        car.tripReads = 0;
        time.advance(20_000);
        check(second.begin(ChargeTracker.WATCH), "resumed");
        tick(second, time, 15);
        eq("no Trip 2 read after the resume", 0, car.tripReads);
        car.unplugged();
        tick(second, time, 130);
        list = lines(dir, st);
        eq("one line", 1, list.size());
        near(6.8, list.get(0).tripKwh, 0);

        // killed before the figures came, then resumed: it asks again
        dir = new File(temp().toFile(), "p10");
        car = new Car();
        time = new Time();
        st = tripStore();
        car.unplugged();
        tr = new ChargeTracker(car, time, st, dir);
        tr.begin(ChargeTracker.HANDOVER);
        car.plugged();
        tick(tr, time, 120);
        car.charging();
        untilTracking(tr, time);
        tick(tr, time, 5);
        check(st.pending.starts().isEmpty(), "none yet");
        trip(car);
        time.advance(10_000);
        second = new ChargeTracker(car, time, st, dir);
        check(second.begin(ChargeTracker.WATCH), "resumed");
        tick(second, time, 10);
        near(6.8, st.pending.trip(st.pending.starts().get(0)).kwh, 0);

        // the car's 0 is a figure and is saved as 0
        dir = new File(temp().toFile(), "p11");
        car = new Car();
        time = new Time();
        st = tripStore();
        car.energy = "0.0";
        car.average = "0.0";
        car.speed = "0";
        car.time = "0";
        car.motion = "0.0";
        tripCharge(car, time, st, dir);
        one = lines(dir, st).get(0);
        eq(0.0, one.tripKwh);
        eq(0.0, one.tripAvg);
        eq(0.0, one.tripSpeed);
        eq(0.0, one.tripSeconds);
        eq(0.0, one.tripMotionKwh);
        check(Double.isNaN(one.tripKm), "no distance from zeros");
    }

    /** CP40: the car's own Trip 2 distance. */
    private static void tripDistance() throws Exception {
        // the car gives 519: 51.9 km, real, whatever the worked-out one would be
        File dir = new File(temp().toFile(), "d1");
        Car car = new Car();
        Time time = new Time();
        Store st = tripStore();
        trip(car);
        car.distance = "519";
        tripCharge(car, time, st, dir);
        ChargeLog.Summary one = lines(dir, st).get(0);
        near(51.9, one.tripKm, 1e-9);
        check(one.tripKmReal, "the car's distance is marked real");
        // a missing distance: the worked-out one, not real
        dir = new File(temp().toFile(), "d2");
        car = new Car();
        time = new Time();
        st = tripStore();
        trip(car);
        tripCharge(car, time, st, dir);
        one = lines(dir, st).get(0);
        near(33.5, one.tripKm, 0.1);
        check(!one.tripKmReal, "a worked-out distance is not real");
        // worked out first, the car's comes within the time limit and replaces it; a later different one never does
        dir = new File(temp().toFile(), "d3");
        car = new Car();
        time = new Time();
        st = tripStore();
        trip(car);
        car.unplugged();
        ChargeTracker tr = new ChargeTracker(car, time, st, dir);
        tr.begin(ChargeTracker.HANDOVER);
        car.plugged();
        tick(tr, time, 120);
        car.charging();
        untilTracking(tr, time);
        long open = st.pending.starts().get(0);
        check(!st.pending.trip(open).kmReal, "worked out at first");
        car.distance = "519";
        tick(tr, time, 5);
        near(51.9, st.pending.trip(open).km, 1e-9);
        check(st.pending.trip(open).kmReal, "then the car's");
        car.distance = "600";
        tick(tr, time, 5);
        near(51.9, st.pending.trip(open).km, 1e-9);
        // a 0 is a figure
        dir = new File(temp().toFile(), "d4");
        car = new Car();
        time = new Time();
        st = tripStore();
        trip(car);
        car.distance = "0";
        tripCharge(car, time, st, dir);
        one = lines(dir, st).get(0);
        eq(0.0, one.tripKm);
        check(one.tripKmReal, "a 0 is the car's figure");
        // only the distance missing keeps the retry going within its time
        dir = new File(temp().toFile(), "d5");
        car = new Car();
        time = new Time();
        st = tripStore();
        trip(car);
        car.unplugged();
        tr = new ChargeTracker(car, time, st, dir);
        tr.begin(ChargeTracker.HANDOVER);
        car.plugged();
        tick(tr, time, 120);
        car.charging();
        untilTracking(tr, time);
        int reads = car.tripReads;
        tick(tr, time, 10);
        check(car.tripReads > reads, "still asking for the distance");
    }

    private static int count(List<ChargeLog.Summary> list, double kwh) {
        int n = 0;
        for (ChargeLog.Summary x : list) {
            n += x.tripKwh == kwh ? 1 : 0;
        }
        return n;
    }

    /** Leftovers of refuter 14: a charge closed by recover has its size (N1); a whole last row gets no cut mark. */
    private static void storageLeftovers() throws Exception {
        String head = "ZCT1\t" + BASE_WALL + "\tDC\t0\t100.0\ttyped\n";
        String rows = "P\t5\t240.0\t20.0\t4.8\t30.0\t75.0\nP\t10\t240.0\t20.0\t4.8\t31.0\t75.0\n";
        // killed and never resumed: closed unseen, with the size of the trace as it ends up
        File d = new File(temp().toFile(), "n1");
        d.mkdirs();
        ChargeLog log = new ChargeLog(d);
        Files.write(log.traceFile(BASE_WALL).toPath(), (head + rows + "P\t15\t240.0\t20.0\t4.").getBytes(StandardCharsets.UTF_8));
        log.recover(BASE_WALL + 3 * Theme.CHARGE_HOUR_MS, false);
        ChargeLog.Summary closed = new ChargeLog(d).summaries().get(0);
        eq(ChargeLog.ENDED_UNSEEN, closed.reason);
        eq((double) log.traceFile(BASE_WALL).length(), closed.unpackedBytes);
        // a trace that already has its end row, no summary: its size too
        File d2 = new File(temp().toFile(), "n1b");
        d2.mkdirs();
        ChargeLog l2 = new ChargeLog(d2);
        Files.write(l2.traceFile(BASE_WALL).toPath(), (head + rows + "E\t10\tFINISHED\n").getBytes(StandardCharsets.UTF_8));
        l2.recover(BASE_WALL + 3 * Theme.CHARGE_HOUR_MS, false);
        eq((double) l2.traceFile(BASE_WALL).length(), new ChargeLog(d2).summaries().get(0).unpackedBytes);
        // whole last row: the trace is resumed with no mark and no damaged row
        File d3 = new File(temp().toFile(), "n1c");
        d3.mkdirs();
        ChargeLog l3 = new ChargeLog(d3);
        Files.write(l3.traceFile(BASE_WALL).toPath(), (head + rows).getBytes(StandardCharsets.UTF_8));
        ChargeLog.Recovery rec = l3.recover(BASE_WALL + 12_000, true);
        check(rec.resume != null, "resumed");
        rec.resume.add(20_000, 240.0, 20.0, 5.0, 32, 75);
        rec.resume.close("FINISHED");
        ChargeLog.Trace t = l3.read(l3.traceFile(BASE_WALL));
        eq(0, t.damagedRows);
        check(!new String(Files.readAllBytes(l3.traceFile(BASE_WALL).toPath()), StandardCharsets.UTF_8).contains("\u0001"), "no mark on a whole row");
        eq(3, t.points.size());
    }

    /** CP25 grid 1: trace x header start x pending figures, each ending as one line with its curve, typed kWh and provider, after three more starts. */
    private static int grid1() throws Exception {
        int cases = 0;
        for (String kind : new String[] {"closed", "killed", "resumed", "cutResumed", "cutNever"}) {
            for (boolean differ : new boolean[] {false, true}) {
                for (boolean pend : new boolean[] {false, true}) {
                    cases++;
                    String label = kind + (differ ? "/header differs" : "/header same") + (pend ? "/pending" : "/no pending");
                    File d = new File(temp().toFile(), "g" + cases);
                    ChargeScreenTests.MemoryPrefs mem = new ChargeScreenTests.MemoryPrefs();
                    Store st = new Store();
                    st.pending = new ChargeSessions.Pending(mem);
                    long n = BASE_WALL;
                    ChargeLog log = new ChargeLog(d, st);
                    ChargeLog.Session x = log.open(n, "DC", false, 100.0, "typed");
                    for (int i = 0; i < 6; i++) {
                        x.add(i * 5000L, 400, 100, 40 + i, 20 + i * 0.1, 80);
                    }
                    if (kind.equals("closed")) {
                        x.close("FINISHED");
                    } else {
                        x.flush();
                    }
                    File f = log.traceFile(n);
                    String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
                    if (kind.startsWith("cut")) {
                        text += "P\t99\t246.0\t29.";
                    }
                    if (differ) {
                        text = text.replaceFirst("ZCT1\t" + n, "ZCT1\t" + (n + 7000));
                    }
                    Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
                    if (pend) {
                        st.pending.set(n, "", "", "12.3");
                        st.pending.setProvider(n, "Shell");
                    }
                    long lastMs = 25_000;
                    Time time = new Time();
                    time.wall = n + lastMs + (kind.endsWith("esumed") ? 60_000 : 3_600_000);
                    Car car = new Car();
                    if (kind.endsWith("esumed")) {
                        ChargeTracker tr = new ChargeTracker(car, time, st, d);
                        check(tr.begin(ChargeTracker.WATCH), label + ": resumed");
                        tick(tr, time, 15);
                        tr.stop(ChargeRules.Reason.STOPPED);
                    } else {
                        car.unplugged();
                        new ChargeTracker(car, time, st, d).begin(ChargeTracker.WATCH);
                    }
                    for (int again = 0; again < 3; again++) {
                        Car gone = new Car();
                        gone.unplugged();
                        Time later = new Time();
                        later.wall = time.wall + 7_200_000L * (again + 1);
                        new ChargeTracker(gone, later, st, d).begin(ChargeTracker.WATCH);
                    }
                    ChargeLog after = new ChargeLog(d, st);
                    List<ChargeLog.Summary> sums = after.summaries();
                    eq(label, 1, sums.size());
                    eq(label, n, sums.get(0).start);
                    ChargeLog.Trace t = after.readTrace(n);
                    check(!t.damaged && t.points.size() >= 6, label + ": the curve: " + t.points.size());
                    for (ChargeMath.Pt p : t.points) {
                        check(p.t != 99_000, label + ": the cut row is not a reading");
                    }
                    if (pend) {
                        near(12.3, sums.get(0).chargerKwh, 0);
                        eq(label, "Shell", sums.get(0).provider);
                    } else {
                        check(Double.isNaN(sums.get(0).chargerKwh) && sums.get(0).provider.isEmpty(), label + ": nothing typed, nothing invented");
                    }
                    int traces = 0;
                    for (String name : names(d)) {
                        traces += name.startsWith("t") ? 1 : 0;
                    }
                    eq(label, 1, traces);
                }
            }
        }
        return cases;
    }

    /** CP25 grid 2: the last row cut at every character: a shortened number never reaches a summary or a chart. */
    private static int grid2() throws Exception {
        int cases = 0;
        String[] rows = {"P\t20\t246.0\t29.2\t50.25", "P\t20\t246.0\t29.2\t50.25\t45.3\t80.0", "S\t20\t1\t2\t2\t45\t1234", "E\t20\tFINISHED"};
        String base = "ZCT1\t" + BASE_WALL + "\tDC\t0\t100.0\ttyped\n";
        for (int i = 1; i <= 3; i++) {
            base += "P\t" + i * 5 + "\t240.0\t20.0\t4.8\t30.0\t75.0\n";
        }
        for (String row : rows) {
            for (boolean resume : new boolean[] {true, false}) {
                for (int cut = 1; cut <= row.length(); cut++) {
                    cases++;
                    String label = row.substring(0, 1) + row.split("\t").length + " cut at " + cut + (resume ? " resumed" : " unseen");
                    File d = new File(temp().toFile(), "c" + cases);
                    d.mkdirs();
                    ChargeLog log = new ChargeLog(d);
                    Files.write(log.traceFile(BASE_WALL).toPath(), (base + row.substring(0, cut)).getBytes(StandardCharsets.UTF_8));
                    ChargeLog.Recovery rec = log.recover(BASE_WALL + 20_000, resume);
                    if (resume) {
                        check(rec.resume != null, label + ": resumed");
                        rec.resume.add(100_000, 246.0, 29.2, 99.0, 31, 70);
                        rec.resume.close("UNPLUGGED");
                    } else {
                        check(rec.resume == null, label + ": closed");
                    }
                    ChargeLog.Trace t = log.read(log.traceFile(BASE_WALL));
                    check(!t.damaged, label + ": readable");
                    eq(label, resume ? 4 : 3, t.points.size());
                    for (ChargeMath.Pt p : t.points) {
                        check(p.kw == 4.8 || p.kw == 99.0, label + ": a shortened number was read: " + p.kw + " at " + p.t);
                    }
                    for (ChargeLog.State st : t.states) {
                        check(st.t != 20_000, label + ": the cut state row was read");
                    }
                    eq(label, resume ? "UNPLUGGED" : ChargeLog.ENDED_UNSEEN, t.reason);
                    ChargeLog.Summary sum = ChargeLog.summarise(t, t.reason);
                    near(resume ? 99.0 : 4.8, sum.peakKw, 0);
                    near(resume ? 70 : 75, sum.limitPct, 0);
                }
            }
        }
        return cases;
    }

    /** CP25: one reader, and the plants that survived refuter 08. */
    private static void storageOneReader() throws Exception {
        int g1 = grid1();
        int g2 = grid2();
        System.out.println("     grid 1: " + g1 + " cases, grid 2: " + g2 + " cases");
        eq(20, g1);
        // one reader: no other file knows the header; the reader is called with a name and takes the start from it
        File src = new File(probe.toFile(), "src/com/zkerhub/link/app");
        for (File f : src.listFiles()) {
            if (f.getName().endsWith(".java") && !f.getName().equals("ChargeLog.java") && !f.getName().equals("Theme.java")) {
                String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
                check(!text.contains("ZCT1") && !text.contains("TRACE_HEADER"), f.getName() + " knows the trace header");
            }
        }
        String log = new String(Files.readAllBytes(new File(src, "ChargeLog.java").toPath()), StandardCharsets.UTF_8);
        eq(1, log.split("parse\\(bytes, ", -1).length - 1);
        // a charge named t<start> is that charge whatever its header says, through the one reader
        File d = new File(temp().toFile(), "named");
        ChargeLog l = new ChargeLog(d);
        charge(l, BASE_WALL, 3);
        String text = new String(Files.readAllBytes(l.traceFile(BASE_WALL).toPath()), StandardCharsets.UTF_8).replaceFirst("ZCT1\t" + BASE_WALL, "ZCT1\t5");
        Files.write(l.traceFile(BASE_WALL).toPath(), text.getBytes(StandardCharsets.UTF_8));
        eq(BASE_WALL, l.read(l.traceFile(BASE_WALL)).start);
        eq(BASE_WALL, new ChargeLog.TraceCache(l).of(BASE_WALL).start);
        eq(BASE_WALL, l.readTrace(BASE_WALL).start);
        // a trim batch checks the limit and the pin again before each charge
        File d2 = new File(temp().toFile(), "recheck");
        Store s2 = new Store();
        s2.keep = 100;
        ChargeLog l2 = new ChargeLog(d2, s2);
        for (int i = 0; i < 6; i++) {
            charge(l2, BASE_WALL + i * 1000L, 3);
        }
        s2.keep = 2;
        ChargeLog.Batch pinned = l2.archiveOverLimit();
        eq(4, pinned.total());
        check(l2.setPinned(BASE_WALL, true), "pinned");
        pinned.run();
        eq(3, archivedCount(l2.summaries()));
        check(!byStart(l2.summaries(), BASE_WALL).archived, "the pinned charge was left");
        File d3 = new File(temp().toFile(), "raised");
        Store s3 = new Store();
        s3.keep = 100;
        ChargeLog l3 = new ChargeLog(d3, s3);
        for (int i = 0; i < 6; i++) {
            charge(l3, BASE_WALL + i * 1000L, 3);
        }
        s3.keep = 2;
        ChargeLog.Batch raised = l3.archiveOverLimit();
        s3.keep = Theme.CHARGE_KEEP_UNLIMITED;
        raised.run();
        eq(0, archivedCount(l3.summaries()));
        // filled is set only when the trace was read
        File d4 = new File(temp().toFile(), "fillread");
        d4.mkdirs();
        ChargeLog l4 = new ChargeLog(d4);
        charge(l4, BASE_WALL, 3);
        ChargeLog.Summary oldLine = l4.summaries().get(0);
        oldLine.filled = false;
        oldLine.unpackedBytes = Double.NaN;
        check(l4.save(new ArrayList<>(java.util.Collections.singletonList(oldLine))), "saved");
        check(l4.traceFile(BASE_WALL).setReadable(false), "unreadable");
        try {
            eq(0, l4.fillOld());
            check(!l4.summaries().get(0).filled, "not filled: it was not read");
        } finally {
            l4.traceFile(BASE_WALL).setReadable(true);
        }
        eq(1, l4.fillOld());
        check(l4.summaries().get(0).filled, "filled once read");
        // a marker goes only after the files are gone: two index files without the charge are not enough
        File d5 = new File(temp().toFile(), "marker");
        ChargeLog l5 = new ChargeLog(d5);
        charge(l5, BASE_WALL, 3);
        charge(l5, BASE_WALL + 1000, 3);
        killAt(l5, "index-saved");
        try {
            l5.delete(BASE_WALL);
        } catch (Killed k) {
            // killed with the files still there
        }
        check(l5.record(summary(BASE_WALL + 5000)), "a save, so neither index file lists the deleted charge");
        check(names(d5).contains("t" + BASE_WALL + ".del"), "the marker stays while its files do: " + names(d5));
        new ChargeLog(d5).recover(BASE_WALL + 1_000_000, false);
        check(byStart(new ChargeLog(d5).summaries(), BASE_WALL) == null, "the charge did not come back");
        // survivor: a good gzip beside a plain file that cannot be read is kept
        File d6 = new File(temp().toFile(), "goodgz");
        ChargeLog l6 = new ChargeLog(d6);
        charge(l6, BASE_WALL, 4);
        killAt(l6, "index-saved");
        try {
            l6.archive(BASE_WALL);
        } catch (Killed k) {
            // killed with both files and the archived flag
        }
        check(l6.traceFile(BASE_WALL).setReadable(false), "unreadable");
        try {
            new ChargeLog(d6).recover(BASE_WALL + 1_000_000, false);
            check(l6.archiveFile(BASE_WALL).isFile() && l6.traceFile(BASE_WALL).exists(), "both stay: " + names(d6));
            eq(4, new ChargeLog(d6).read(l6.archiveFile(BASE_WALL)).points.size());
        } finally {
            l6.traceFile(BASE_WALL).setReadable(true);
        }
        // survivor: the trim resumes one batch at a time
        File d7 = new File(temp().toFile(), "one");
        Store s7 = new Store();
        s7.keep = 100;
        final ChargeLog l7 = new ChargeLog(d7, s7);
        for (int i = 0; i < 6; i++) {
            charge(l7, BASE_WALL + i * 1000L, 3);
        }
        s7.keep = 2;
        final java.util.concurrent.CountDownLatch inside = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        l7.hook = new ChargeLog.Hook() {
            @Override
            public void at(String step, long start) {
                if (step.equals("gz-written")) {
                    inside.countDown();
                    try {
                        go.await(5, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        throw new AssertionError(e);
                    }
                }
            }
        };
        ChargeLog.Batch first = l7.resumeTrim();
        check(first != null && inside.await(3, java.util.concurrent.TimeUnit.SECONDS), "the first batch runs");
        check(l7.resumeTrim() == null, "a second batch is not started while one runs");
        go.countDown();
        for (int i = 0; i < 500 && !first.finished(); i++) {
            Thread.sleep(10);
        }
        check(first.finished(), "finished");
        eq(4, archivedCount(l7.summaries()));
    }

    /** F1: 30 s trace flush, in-memory live snapshot and status record, zero periodic charge.xml writes while charging or waiting. */
    private static void f1LiveAndFlushRate() throws Exception {
        ChargeLive.clear();
        eq(30_000L, Theme.CHARGE_FLUSH_MS);
        // 1) Simulated 1 h charge: at most 125 trace flushes, 0 periodic store writes, live trace updates every poll between flushes
        Path dir = temp();
        Car car = new Car();
        Time time = new Time();
        Store store = new Store();
        ChargeTracker tr = tracker(car, time, store, dir);
        check(tr.begin(ChargeTracker.OPEN), "open while charging");
        check(tick(tr, time, 5), "second read starts tracking");
        eq(ChargeRules.State.TRACKING, tr.state());
        eq(1, tr.log().flushes());   // immediate flush on first sample
        ChargeLog.Trace snap1 = ChargeSessions.live(tr.log(), dir.toFile(), time.wall);
        check(snap1 != null && snap1.points.size() == 1, "live trace has 1 point immediately");
        check(snap1 == ChargeSessions.live(tr.log(), dir.toFile(), time.wall), "same snapshot object when no new reading arrived");
        // Advance 20 s (4 more 5 s polls): still before the 30 s flush, yet live page sees every point and stays non-stale
        for (int i = 0; i < 4; i++) {
            time.advance(5_000);
            check(tr.poll(), "poll " + i);
            ChargeLog.Trace snap = ChargeSessions.live(tr.log(), dir.toFile(), time.wall);
            check(snap != null && snap.points.size() == i + 2, "live snapshot advances between flushes: " + (snap == null ? -1 : snap.points.size()));
            ChargeShow.Choice ch = ChargeShow.choose(snap, 0, 0, java.util.Collections.emptyList(), start -> null);
            ChargeShow.Page page = ChargeShow.of(ch, ch.summary, null, time.wall, 100.0, java.util.TimeZone.getTimeZone("UTC"));
            check(page.live && !page.stale, "live page stays Charging between 30 s flushes at +" + ((i + 1) * 5) + " s");
        }
        eq(1, tr.log().flushes());   // no extra disk flush during the first 25 s
        // Run the rest of the 1-hour charge (3580 s remaining)
        check(tick(tr, time, 3580), "runs full hour");
        int flushesBeforeClose = tr.log().flushes();
        check(flushesBeforeClose <= 125 && flushesBeforeClose >= 115, "1 h flushes expected ~121, got " + flushesBeforeClose);
        eq(0, store.writes);
        // Unplug to close and verify summary totals match 7.1 kW * 1 h
        car.unplugged();
        check(tick(tr, time, 5), "first unplug read");
        check(!tick(tr, time, 5), "second unplug ends session");
        check(tr.log().flushes() <= 125, "total flushes including close <= 125: " + tr.log().flushes());
        check(ChargeLive.trace(dir.toFile()) == null, "live trace cleared on close");
        List<ChargeLog.Summary> list = summaries(dir);
        eq(1, list.size());
        near(7.1, list.get(0).carKwh, 0.05);

        // 2) Simulated 1 h wait: 29 min waiting for plug + 1 h plugged waiting for current -> 0 flushes, 0 store writes
        Path waitDir = temp();
        Car waitCar = new Car();
        waitCar.unplugged();
        Time waitTime = new Time();
        store.writes = 0;
        store.waitMin = 30;
        store.plugHours = 12;
        ChargeTracker wtr = tracker(waitCar, waitTime, store, waitDir);
        check(wtr.begin(ChargeTracker.HANDOVER), "hand-over starts plug wait");
        eq(ChargeRules.State.WAITING_FOR_PLUG, wtr.state());
        check(tick(wtr, waitTime, 25 * 60), "waits for plug 25 min");
        waitCar.plugged();
        check(tick(wtr, waitTime, 60 * 60), "waits plugged for 1 h");
        eq(ChargeRules.State.PLUGGED, wtr.state());
        eq(0, wtr.log().flushes());
        eq(0, store.writes);
        wtr.stop(ChargeRules.Reason.TURNED_OFF);

        // 3) Live status record in memory: fresh reads live, >15 s or cleared reads off
        String rec = new ChargeRecord("TRACKING", BASE_WALL, 10_000, 1, "Charging tracker \u00b7 7.1 kW \u00b7 5 min", "0.6 kWh in").encode();
        ChargeLive.setRecord(rec);
        check(ChargeRecord.live(ChargeLive.record(), 25_000, 1) != null, "fresh within 15 s");
        check(ChargeRecord.live(ChargeLive.record(), 25_001, 1) == null, "stale after 15 s");
        ChargeLive.clear();
        check(ChargeRecord.live(ChargeLive.record(), 10_000, 1) == null, "cleared reads off immediately");

        // 4) F7: hold reason is stored alongside holdWall and cleared together on unplug
        Path holdDir = temp();
        Car holdCar = new Car();
        Time holdTime = new Time();
        Store holdStore = new Store();
        ChargeTracker htr = tracker(holdCar, holdTime, holdStore, holdDir);
        check(htr.begin(ChargeTracker.OPEN), "open while charging");
        check(tick(htr, holdTime, 5), "starts tracking");
        eq(ChargeRules.State.TRACKING, htr.state());
        // Car reports finished
        holdCar.battery = "0x201501";
        holdCar.status = "0";
        check(tick(htr, holdTime, 5), "first done read");
        check(!tick(htr, holdTime, 5), "second done read finishes session");
        check(holdStore.hold > 0, "holdWall stored after FINISHED");
        eq("FINISHED", holdStore.holdReason);
        // Unplug through ChargeWatch clears both holdWall and holdReason together
        ChargeWatch watch = new ChargeWatch(holdCar, () -> holdTime.t, () -> holdTime.wall, holdStore, () -> {});
        holdCar.unplugged();
        holdTime.advance(10_000);
        watch.tick();
        holdTime.advance(10_000);
        watch.tick();
        eq(0L, holdStore.hold);
        eq(null, holdStore.holdReason);
        // Exit while waiting records EXIT hold reason even with no session
        Car waitExitCar = new Car();
        waitExitCar.unplugged();
        ChargeTracker etr = tracker(waitExitCar, holdTime, holdStore, temp());
        check(etr.begin(ChargeTracker.HANDOVER), "waiting for plug");
        etr.stop(ChargeRules.Reason.EXIT);
        check(holdStore.hold > 0, "holdWall stored after Exit while waiting");
        eq("EXIT", holdStore.holdReason);
    }
}

