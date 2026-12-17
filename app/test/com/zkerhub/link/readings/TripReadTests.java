package com.zkerhub.link.readings;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Plain-JVM tests for the probe side of the Trip 2 read (charging-page brief 03; refuter 01 attacks 24, 25, facts F1, F2, F5-F7; CP17, CP18): the four
 * ids through {@link CarSensors} on a fake car that has no blind-spot constant, the odometer, the doors that stay shut, and the setting_zeekr listing
 * of 790 properties through the caps and the time limit.
 */
public final class TripReadTests {
    private static Path probe;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    public static void main(String[] args) throws Exception {
        runAll(Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize());
        System.out.println(passed + " passed, " + failures.size() + " failed");
        System.exit(failures.isEmpty() ? 0 : 1);
    }

    public static void runAll(Path probeDir) throws Exception {
        probe = probeDir;
        passed = 0;
        failures.clear();
        run("A24 F7 the four Trip 2 values are read by id and area on a car with no blind-spot id; the float keeps its decimals", TripReadTests::fourValues);
        run("A25 the first read connects and says !error, the next one answers; a manager that is not there yet is retried", TripReadTests::twoSteps);
        run("F5 the doors: the ids beside the four and the wrong kind of door stay refused; the odometer is a sensor read", TripReadTests::doors);
        run("F1 F2 CP18 790 properties are all listed once through the section's caps, where the old caps stop at a part", TripReadTests::all790);
        run("F2 CP18 the section's own time: the rest are listed as not read, none twice, and the section is not cut", TripReadTests::ownTime);
        run("F2 a section cut by the hard timeout keeps what was read, in the same JSON shape", TripReadTests::hardTimeout);
        run("N5 after the hard timeout the returned section does not change while the cut worker winds down", TripReadTests::quietAfterTimeout);
        run("N5 a first scan that blocks past the time limit does not start the second scan afterwards", TripReadTests::lateSecondScan);
        run("N6 the setting_zeekr scan gets only the time the first scan left, so the section is not cut", TripReadTests::secondScanBudget);
        run("N6 a failed Trip 2 connect is retried after the backoff, not before, and the delay grows", TripReadTests::retryDelay);
        run("CP32 the car info manager: its four floats with a fake manager, without one, with a getter that throws, with a manager call that throws", TripReadTests::carInfo);
        run("N4 the doors' exact conditions: any other id added to read or readFloat fails here", TripReadTests::doorText);
        run("CP18 the probe still reads getters only: no new method is allowed, the caps for the other scans are as they were, source pins", TripReadTests::pins);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " Trip 2 probe cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   trip 2 probe " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL trip 2 probe " + name + ": " + t);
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

    private static final long[] FAST = {10, 20};

    private static CarSensors.Link link() {
        return new CarSensors.Link("com.ecarx.fake.FakeSensorCar$WithFunction", "android.car.FakeTripCar", new Object(), FAST,
                () -> System.nanoTime() / 1_000_000);
    }

    private static String awaitNot(String pending, CarSensors.Link link, int id, boolean asFloat) throws Exception {
        String v = asFloat ? link.readFloat(id) : link.read(id);
        for (int i = 0; i < 400 && v.equals(pending); i++) {
            Thread.sleep(10);
            v = asFloat ? link.readFloat(id) : link.read(id);
        }
        return v;
    }

    private static void reset() {
        android.car.FakeTripCar.managerMissing = 0;
        android.car.FakeTripCar.asked.clear();
        android.car.FakeTripCar.energy = 16.9f;
        android.car.FakeTripCar.average = 15.5f;
        android.car.FakeTripCar.speed = 300;
        android.car.FakeTripCar.time = 12660;
    }

    private static void refused(String what, Body body) throws Exception {
        try {
            body.run();
        } catch (ReflectGate.Refusal e) {
            return;
        }
        throw new AssertionError(what + " must be refused");
    }

    private static void fourValues() throws Exception {
        reset();
        eq(0x7060, CarSensors.TRIP_ENERGY);
        eq(0xF004, CarSensors.TRIP_AVERAGE);
        eq(0x7042, CarSensors.TRIP_SPEED);
        eq(0x7040, CarSensors.TRIP_DISTANCE);
        eq(0x7041, CarSensors.TRIP_TIME);
        eq(0x80000000, CarSensors.TRIP_AREA);
        CarSensors.Link link = link();
        // the fake car has no ID_SETTING_FUNC_LCMA_INDCN_DATA constant: the blind-spot read cannot connect, the Trip 2 read can
        eq("16.9", awaitNot("!error", link, 0x7060, true));
        eq("15.5", link.readFloat(0xF004));
        eq("300", link.read(0x7042));
        eq("12660", link.read(0x7041));
        // a float is not cut to a whole number (intValue would give 16)
        android.car.FakeTripCar.energy = 41.8f;
        eq("41.8", link.readFloat(0x7060));
        // each value asked in its own area: energy 0, the others 0x80000000
        check(android.car.FakeTripCar.asked.contains("f7060@0"), "energy in area 0: " + android.car.FakeTripCar.asked);
        check(android.car.FakeTripCar.asked.contains("ff004@80000000"), "average in area 0x80000000: " + android.car.FakeTripCar.asked);
        check(android.car.FakeTripCar.asked.contains("i7042@80000000") && android.car.FakeTripCar.asked.contains("i7041@80000000"),
                "speed and time in area 0x80000000: " + android.car.FakeTripCar.asked);
        // what the car gives when it has no value comes through as the car gave it, for the app's checks
        android.car.FakeTripCar.energy = Float.MIN_VALUE;
        eq("1.4E-45", link.readFloat(0x7060));
        // the blind-spot read on the same car is not connected (no id), and stays so
        eq("!error", link.read(CarSensors.BSM_LEFT));
    }

    private static void twoSteps() throws Exception {
        reset();
        android.car.FakeTripCar.managerMissing = 1;   // the first attach finds no manager: the first connect fails
        CarSensors.Link link = link();
        eq("!error", link.readFloat(0x7060));   // the read that starts the connect
        eq("16.9", awaitNot("!error", link, 0x7060, true));
        Thread t = link.lastTripWorker();
        if (t != null) {
            t.join(5000);
        }
        eq("12660", link.read(0x7041));
        // no car class at all: absent, not an endless retry
        CarSensors.Link absent = new CarSensors.Link("com.ecarx.fake.FakeSensorCar$WithFunction", "android.car.NoSuchTripCar", new Object(), FAST,
                () -> System.nanoTime() / 1_000_000);
        eq("!absent", awaitNot("!error", absent, 0x7060, true));
    }

    private static void doors() throws Exception {
        reset();
        CarSensors.Link link = link();
        eq("16.9", awaitNot("!error", link, 0x7060, true));
        for (int id : new int[] {0x7043, 0x7061, 0x705F, 0xF003, 0xF005, 0x7000, 0x8041, 0x7141, 0xF104, 0x17042, 0x80007042, 0}) {
            final int bad = id;
            refused("readFloat " + id, () -> link.readFloat(bad));
            refused("read " + id, () -> link.read(bad));
        }
        // each id only through its own kind of door
        refused("readFloat of the speed", () -> link.readFloat(0x7042));
        refused("readFloat of the time", () -> link.readFloat(0x7041));
        refused("readFloat of the distance", () -> link.readFloat(0x7040));
        refused("read of the energy", () -> link.read(0x7060));
        refused("read of the average", () -> link.read(0xF004));
        // the odometer is a sensor read (the fake sensor answers every sensor id with the speed's value)
        CarSensors.Link sensors = new CarSensors.Link("com.ecarx.fake.FakeSensorCar$WithFunction", new Object(), FAST);
        eq("!error", sensors.read(0x00100700));
        for (int i = 0; i < 400 && !sensors.ready(); i++) {
            sensors.read(0x00100700);
            Thread.sleep(10);
        }
        eq("13.40348", sensors.read(0x00100700));
        eq(0x00100700, CarSensors.ODOMETER);
        refused("the odometer's neighbour", () -> sensors.read(0x00100701));
        refused("the odometer's neighbour", () -> sensors.read(0x00100600));
        eq("13.40348", sensors.read(0x00103200));   // Trip 2's motion energy, a sensor read; Trip 1's id and the neighbours stay shut
        eq(0x00103200, CarSensors.MOTION_ENERGY);
        refused("Trip 1 motion energy", () -> sensors.read(0x00103100));
        refused("the motion energy's neighbour", () -> sensors.read(0x00103201));
        refused("the motion energy through the float door", () -> sensors.readFloat(0x00103200));
        refused("the odometer through the float door", () -> sensors.readFloat(0x00100700));
    }

    /** A backend of {@code n} unique numbered properties, one area each. */
    private static final class Many implements CarPropertiesReader.Backend {
        final List<CarPropertiesReader.Prop> props = new ArrayList<>();
        final List<Integer> reads = new ArrayList<>();
        long now;
        long msPerRead;

        Many(int n) {
            for (int i = 0; i < n; i++) {
                props.add(new CarPropertiesReader.Prop(0x29100000 + i, i % 2 == 0 ? null : "ID_SETTING_ITEM_" + i, Integer.class, new int[] {0x80000000}));
            }
        }

        @Override
        public List<CarPropertiesReader.Prop> list() {
            return props;
        }

        @Override
        public Object read(CarPropertiesReader.Prop p, int area) {
            now += msPerRead;
            reads.add(p.id);
            return 1000 + (p.id & 0xFFFF);
        }
    }

    private static int idRows(CarPropertiesReader.Scan s, Set<String> seen) {
        String json = s.rows.toString();
        int n = 0;
        int from = 0;
        while (true) {
            int at = json.indexOf("{\"id\":\"", from);
            if (at < 0) {
                return n;
            }
            int end = json.indexOf('"', at + 7);
            check(seen.add(json.substring(at + 7, end)), "a property listed twice: " + json.substring(at + 7, end));
            n++;
            from = end;
        }
    }

    private static void all790() {
        Many car = new Many(790);
        // the caps every other scan has: 600 properties at most, and it stops well short
        CarPropertiesReader.Scan old = CarPropertiesReader.scan(car, () -> car.now, CarPropertiesReader.SCAN_BUDGET_MS);
        check(old.truncated && old.rows.toString().length() > 0, "the old caps stop the listing");
        eq(790, old.propertyCount);
        Many car2 = new Many(790);
        CarPropertiesReader.Scan s = CarPropertiesReader.scan(car2, () -> car2.now, CarPropertiesReader.SCAN_BUDGET_MS,
                CarPropertiesReader.MAX_ZEEKR_PROPERTIES, CarPropertiesReader.MAX_ZEEKR_ROW_CHARS, new CarPropertiesReader.Scan());
        eq("ok", s.status);
        check(!s.truncated, "790 properties fit the section's caps");
        eq(790, s.propertyCount);
        Set<String> seen = new HashSet<>();
        eq(790, idRows(s, seen));
        eq(790, seen.size());
        eq(790, car2.reads.size());
        eq(null, s.stoppedBy);
        check(seen.contains("0x29100000") && seen.contains("0x29100315"), "the first and the last are there");
    }

    private static void ownTime() {
        Many car = new Many(790);
        car.msPerRead = 10;
        // 3000 ms: 300 reads, the other 490 listed as not read
        CarPropertiesReader.Scan s = CarPropertiesReader.scan(car, () -> car.now, 3000,
                CarPropertiesReader.MAX_ZEEKR_PROPERTIES, CarPropertiesReader.MAX_ZEEKR_ROW_CHARS, new CarPropertiesReader.Scan());
        eq("time", s.stoppedBy);
        Set<String> seen = new HashSet<>();
        eq(790, idRows(s, seen));
        check(car.reads.size() >= 290 && car.reads.size() <= 320, "about 300 read: " + car.reads.size());
        check(s.rows.toString().contains("\"why\":\"time\""), "the unread ones say why");
    }

    private static CarPropertiesReader.Scan collect(long hardMs) {
        return CarPropertiesReader.collect("android.car.FakeBigCar", new Object(), hardMs);
    }

    private static void reset790() {
        android.car.FakeBigCar.readMs = 0;
        android.car.FakeBigCar.blockId = -1;
        android.car.FakeBigCar.blockMs = 0;
        synchronized (android.car.FakeBigCar.zeekrReads) {
            android.car.FakeBigCar.zeekrReads.clear();
        }
    }

    private static void hardTimeout() throws Exception {
        // the whole section on the fake car: every one of the 790 listed through the real route
        reset790();
        CarPropertiesReader.Scan full = collect(CarPropertiesReader.HARD_TIMEOUT_MS);
        eq("ok", full.status);
        String json = full.settingZeekr.toString();
        eq(790, android.car.FakeBigCar.zeekrReads.size());
        check(json.contains("\"propertyCount\":790") && json.contains("\"truncated\":false") && json.contains("\"read\":790"), "counts: " + json.substring(0, Math.min(400, json.length())));
        Set<String> seen = new HashSet<>();
        int n = 0;
        int from = 0;
        while ((from = json.indexOf("{\"id\":\"", from)) >= 0) {
            int end = json.indexOf('"', from + 7);
            check(seen.add(json.substring(from + 7, end)), "listed twice");
            n++;
            from = end;
        }
        eq(790, n);
        // the main list has only its five
        check(full.rows.toString().contains("0x11400004") && !full.rows.toString().contains("0x29100000"), "the first section is the property manager's");
        // the result is valid JSON text, one object, so the capture lines still parse
        Json.Obj summary = Probes.carPropertiesResult(full).summary;
        validJson(Json.stringify(summary));

        // a read that never returns: the hard timeout cuts the section, and what was read is kept
        reset790();
        android.car.FakeBigCar.blockId = 0x29100000 + 200;
        android.car.FakeBigCar.blockMs = 20_000;
        long t0 = System.nanoTime();
        CarPropertiesReader.Scan cut = collect(1500);
        check((System.nanoTime() - t0) / 1_000_000 < 5000, "the section returned at its time");
        eq("timeout", cut.status);
        check(cut.truncated, "a cut section says so");
        check(cut.rows.toString().contains("0x11400004"), "the first scan's rows are kept");
        check(cut.settingZeekr != null, "the setting_zeekr part is kept");
        String cutJson = cut.settingZeekr.toString();
        check(cutJson.contains("\"cutBy\":\"time\"") && cutJson.contains("\"truncated\":true"), "it says the time ran out: " + cutJson.substring(0, 300));
        check(cutJson.contains("0x29100000") && cutJson.contains("0x291000C7") && !cutJson.contains("0x291000C9"),
                "the 200 read before the blocked one are kept, the ones after are not");
        validJson(Json.stringify(Probes.carPropertiesResult(cut).summary));
        validJson(Json.stringify(Probes.carPropertiesResult(cut).detail));
        reset790();
    }

    /** A strict JSON syntax check: one value, strings with escapes, no trailing text. */
    private static void validJson(String text) {
        int[] at = {0};
        value(text, at);
        check(at[0] == text.length(), "text after the JSON value at " + at[0]);
    }

    private static void value(String s, int[] at) {
        char c = s.charAt(at[0]);
        if (c == '{') {
            at[0]++;
            if (s.charAt(at[0]) == '}') {
                at[0]++;
                return;
            }
            while (true) {
                string(s, at);
                expect(s, at, ':');
                value(s, at);
                if (s.charAt(at[0]) == ',') {
                    at[0]++;
                } else {
                    expect(s, at, '}');
                    return;
                }
            }
        } else if (c == '[') {
            at[0]++;
            if (s.charAt(at[0]) == ']') {
                at[0]++;
                return;
            }
            while (true) {
                value(s, at);
                if (s.charAt(at[0]) == ',') {
                    at[0]++;
                } else {
                    expect(s, at, ']');
                    return;
                }
            }
        } else if (c == '"') {
            string(s, at);
        } else {
            int start = at[0];
            while (at[0] < s.length() && ",}]".indexOf(s.charAt(at[0])) < 0) {
                at[0]++;
            }
            String word = s.substring(start, at[0]);
            check(word.equals("true") || word.equals("false") || word.equals("null") || word.matches("-?\\d+(\\.\\d+)?([eE][-+]?\\d+)?"),
                    "not a JSON value: " + word);
        }
    }

    private static void string(String s, int[] at) {
        expect(s, at, '"');
        while (s.charAt(at[0]) != '"') {
            at[0] += s.charAt(at[0]) == '\\' ? 2 : 1;
        }
        at[0]++;
    }

    private static void expect(String s, int[] at, char c) {
        check(s.charAt(at[0]) == c, "expected " + c + " at " + at[0] + " but found " + s.charAt(at[0]));
        at[0]++;
    }

    private static void quietAfterTimeout() throws Exception {
        reset790();
        android.car.FakeBigCar.blockId = 0x29100000 + 200;
        android.car.FakeBigCar.blockMs = 20_000;
        CarPropertiesReader.Scan cut = collect(1500);
        eq("timeout", cut.status);
        String json = cut.settingZeekr.toString();
        String counts = cut.read + "/" + cut.failed + "/" + cut.denied + "/" + cut.propertyCount;
        Thread.sleep(800);   // the interrupted read ends and the worker winds down
        eq(json, cut.settingZeekr.toString());
        eq(counts, cut.read + "/" + cut.failed + "/" + cut.denied + "/" + cut.propertyCount);
        check(json.contains("\"failed\":0") || json.contains("\"failed\":1"), "the summary carries the counts as they were: " + json.substring(0, 200));
        reset790();
    }

    private static void lateSecondScan() throws Exception {
        reset790();
        android.car.FakeBigCar.propertyBlockMs = 1500;
        CarPropertiesReader.Scan cut = collect(400);
        eq("timeout", cut.status);
        String before = cut.rows.toString() + cut.settingZeekr;
        Thread.sleep(2000);   // the blocked read ends and the worker goes on to the second scan
        int reads;
        synchronized (android.car.FakeBigCar.zeekrReads) {
            reads = android.car.FakeBigCar.zeekrReads.size();
        }
        eq(0, reads);
        eq(before, cut.rows.toString() + cut.settingZeekr);
        reset790();
        android.car.FakeBigCar.propertyBlockMs = 0;
    }

    private static void secondScanBudget() throws Exception {
        reset790();
        android.car.FakeBigCar.propertyReadMs = 100;   // the first scan: 5 properties, about 500 ms
        android.car.FakeBigCar.readMs = 10;
        long t0 = System.nanoTime();
        CarPropertiesReader.Scan s = collect(1500);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        android.car.FakeBigCar.propertyReadMs = 0;
        eq("ok", s.status);
        String json = s.settingZeekr.toString();
        check(json.contains("\"cutBy\":\"time\""), "the second scan stopped at its own time");
        int reads;
        synchronized (android.car.FakeBigCar.zeekrReads) {
            reads = android.car.FakeBigCar.zeekrReads.size();
        }
        check(reads >= 30 && reads <= 130, "about 85 reads in the 850 ms left: " + reads);
        check(ms < 1500, "the section ended before its hard timeout: " + ms);
        int n = 0;
        for (int from = json.indexOf("{\"id\":\""); from >= 0; from = json.indexOf("{\"id\":\"", from + 1)) {
            n++;
        }
        eq(790, n);
        reset790();
    }

    private static void retryDelay() throws Exception {
        reset();
        android.car.FakeTripCar.creates = 0;
        android.car.FakeTripCar.managerMissing = 2;
        final java.util.concurrent.atomic.AtomicLong now = new java.util.concurrent.atomic.AtomicLong();
        CarSensors.Link link = new CarSensors.Link("com.ecarx.fake.FakeSensorCar$WithFunction", "android.car.FakeTripCar", new Object(),
                new long[] {1000, 2000}, () -> now.get());
        now.set(0);
        eq("!error", link.readFloat(0x7060));
        link.lastTripWorker().join(5000);
        eq(1, android.car.FakeTripCar.creates);
        now.set(999);
        link.readFloat(0x7060);
        link.lastTripWorker().join(5000);   // an attempt started now would show in the count
        eq(1, android.car.FakeTripCar.creates);   // not before the first delay (1000 ms)
        now.set(1000);
        link.readFloat(0x7060);
        link.lastTripWorker().join(5000);
        eq(2, android.car.FakeTripCar.creates);
        now.set(2999);
        link.readFloat(0x7060);
        link.lastTripWorker().join(5000);   // an attempt started now would show in the count
        eq(2, android.car.FakeTripCar.creates);   // the second delay is longer (2000 ms from the second failure)
        now.set(3000);
        link.readFloat(0x7060);
        link.lastTripWorker().join(5000);
        eq(3, android.car.FakeTripCar.creates);
        eq("16.9", link.readFloat(0x7060));
        reset();
    }

    private static String carInfoFact(String carClass, String name) {
        EcarxReader reader = new EcarxReader();
        reader.connect(carClass, new Object());
        Json.Obj facts = Probes.carInfoFacts(reader);
        Object entry = facts.get(name);
        check(entry instanceof Json.Obj, "an entry for " + name);
        return String.valueOf(((Json.Obj) entry).get("value"));
    }

    private static void carInfo() {
        String[] names = {"FLT_INFO_EV_BATTERY_CAPACITY", "FLT_INFO_FUEL_CAPACITY", "FLT_INFO_VEHICLE_WEIGHT", "FLT_INFO_MAX_LIMITED_SPEED"};
        eq("148.5", carInfoFact("com.ecarx.fake.FakeInfoCar", names[0]));
        eq("7.5", carInfoFact("com.ecarx.fake.FakeInfoCar", names[1]));
        eq("7.5", carInfoFact("com.ecarx.fake.FakeInfoCar", names[2]));
        eq("7.5", carInfoFact("com.ecarx.fake.FakeInfoCar", names[3]));
        // a car without the manager's getter, a manager without the float getter, a getter that throws, a manager call that throws: stated, never a crash
        check(carInfoFact("com.ecarx.fake.FakeCar", names[0]).startsWith("!car info manager unavailable"), "no manager getter on the car");
        eq("!no such method", carInfoFact("com.ecarx.fake.FakeInfoCar$NoGetter", names[0]));
        check(carInfoFact("com.ecarx.fake.FakeInfoCar$Throwing", names[0]).startsWith("!"), "a getter that throws is an error text");
        check(carInfoFact("com.ecarx.fake.FakeInfoCar$ManagerThrows", names[0]).startsWith("!car info manager unavailable: "), "a manager call that throws is stated");
        // a reader that never connected
        Json.Obj none = Probes.carInfoFacts(new EcarxReader());
        check(String.valueOf(((Json.Obj) none.get(names[0])).get("value")).startsWith("!car info manager unavailable"), "not connected");
        // the gate: the two names are allowed, no write-like name came with them
        check(EcarxReader.isAllowed("getCarInfoManager") && EcarxReader.isAllowed("getCarInfoFloat"), "the two getters are allowed");
        check(!EcarxReader.isAllowed("setCarInfoFloat") && !EcarxReader.isAllowed("getCarInfoString"), "no other name came with them");
    }

    private static void doorText() throws Exception {
        String src = new String(Files.readAllBytes(probe.resolve("src/com/zkerhub/link/readings/CarSensors.java")), StandardCharsets.UTF_8)
                .replaceAll("\\s+", "");
        String readHead = src.substring(src.lastIndexOf("Stringread(intid){"), src.indexOf("if(id!=SPEED&&"));
        eq("Stringread(intid){if(tripInt(id)){returnreadTrip(id,false);}if(id==ODOMETER||id==MOTION_ENERGY){returnreadOdometer(id);}"
                + "if(id==BSM_LEFT||id==BSM_RIGHT){returnreadBsm(id==BSM_LEFT);}if(id==HUD_NAV_ACTIVE){returnreadNavActive();}", readHead);
        String floatHead = src.substring(src.lastIndexOf("StringreadFloat(intid){"), src.indexOf("if(!floatRead(id)){"));
        eq("StringreadFloat(intid){if(tripFloat(id)){returnreadTrip(id,true);}", floatHead);
        check(src.contains("privatestaticbooleantripFloat(intid){returnid==TRIP_ENERGY||id==TRIP_AVERAGE||id==BATTERY_SIZE;}")
                && src.contains("privatestaticbooleantripInt(intid){returnid==TRIP_SPEED||id==TRIP_TIME||id==TRIP_DISTANCE;}"), "the two Trip 2 conditions");
    }

    private static void pins() throws Exception {
        eq(600, CarPropertiesReader.MAX_PROPERTIES);
        eq(50_000, CarPropertiesReader.MAX_ROW_CHARS);
        eq(15_000L, CarPropertiesReader.SCAN_BUDGET_MS);
        eq(20_000L, CarPropertiesReader.HARD_TIMEOUT_MS);
        check(CarPropertiesReader.MAX_ZEEKR_PROPERTIES >= 790 && CarPropertiesReader.MAX_ZEEKR_ROW_CHARS >= 790 * 300, "the section's caps hold 790 rows");
        String reader = new String(Files.readAllBytes(probe.resolve("src/com/zkerhub/link/readings/CarPropertiesReader.java")), StandardCharsets.UTF_8);
        check(reader.contains("}, SCAN_BUDGET_MS, MAX_PROPERTIES, MAX_ROW_CHARS, s);"), "the first scan keeps its caps");
        check(reader.contains("part.zeekrBudgetMs(), MAX_ZEEKR_PROPERTIES, MAX_ZEEKR_ROW_CHARS, zScan);"), "the setting_zeekr scan has its own");
        check(reader.contains("find(mgr.getClass(), \"getFloatProperty\", 2)"), "the float is read with getFloatProperty");
        String sensors = new String(Files.readAllBytes(probe.resolve("src/com/zkerhub/link/readings/CarSensors.java")), StandardCharsets.UTF_8)
                .replaceAll("\\s+", "");
        check(sensors.contains("if(tripFloat(id)){returnreadTrip(id,true);}"), "readFloat routes the two floats before its ready check");
        check(sensors.contains("if(tripInt(id)){returnreadTrip(id,false);}"), "read routes the two whole numbers before its ready check");
        check(sensors.contains("returnid==TRIP_ENERGY||id==TRIP_AVERAGE||id==BATTERY_SIZE;") && sensors.contains("returnid==TRIP_SPEED||id==TRIP_TIME||id==TRIP_DISTANCE;"), "the exact ids");
        check(sensors.contains("trip.readTrip(id,id==TRIP_ENERGY||id==BATTERY_SIZE?0:TRIP_AREA,asFloat)"), "the areas");
        check(!reader.contains("floatValue") && !reader.contains("setFloatProperty"), "no float conversion, no setter");
    }
}
