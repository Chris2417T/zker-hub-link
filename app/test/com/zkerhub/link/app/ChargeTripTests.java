package com.zkerhub.link.app;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Plain-JVM tests for the car's Trip 2 figures (charging-page brief 03; refuter 01 attacks 22-24, CP13, CP17, CP21, CP29). Expected values are
 * written out here, not read from the class. What only the car can show (that the ids answer on a real 7X, the units) is named in the report.
 */
public final class ChargeTripTests {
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
        run("A22 a float of 1.4E-45 is missing, not 0.0 kWh", ChargeTripTests::smallestFloat);
        run("A23 a 255 is missing in each figure", ChargeTripTests::value255);
        run("CP17 CP29 the ranges: a 0 is a figure; energy and average from 0.1, speed up to 250 km/h, time under 1000 h; texts that are no number", ChargeTripTests::ranges);
        run("A24 the floats come through the float door and the whole numbers through the other, never the other way round", ChargeTripTests::doors);
        run("CP40 the car's distance: 519 is 51.9 km, a 0 is a figure, 255 and none are missing", ChargeTripTests::carDistance);
        run("CP13 distance is speed times time, marked calculated, absent when either is missing, never 0", ChargeTripTests::distance);
        run("CP21 F13 distance is motion energy over average use, speed times time only when motion is missing, else none; 1.4E-45 and 255 are missing", ChargeTripTests::motionDistance);
        run("CP17 CP29 source pins: read only, the ids and the one door, nothing written, no odometer, no sampler in the drive", ChargeTripTests::pins);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " Trip 2 cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   trip 2 " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL trip 2 " + name + ": " + t);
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


    private static void missing(double v, String what) {
        check(Double.isNaN(v), what + " must be missing but was " + v);
    }

    /** The car as a script: the float ids answer only through readFloat, the others only through read. */
    private static final class Car implements ChargeReader.Source {
        final Map<Integer, String> floats = new HashMap<>();
        final Map<Integer, String> ints = new HashMap<>();
        final List<String> asked = new ArrayList<>();
        boolean down;

        Car(String energy, String average, String speed, String time) {
            floats.put(0x7060, energy);
            floats.put(0xF004, average);
            ints.put(0x7042, speed);
            ints.put(0x7041, time);
            ints.put(0x103200, "5.3");
            ints.put(0x7040, "519");
        }

        @Override
        public String read(int id) {
            asked.add("read " + Integer.toHexString(id));
            return down || !ints.containsKey(id) ? "!error" : ints.get(id);
        }

        @Override
        public String readFloat(int id) {
            asked.add("readFloat " + Integer.toHexString(id));
            return down || !floats.containsKey(id) ? "!error" : floats.get(id);
        }
    }

    private static ChargeTrip.Reading reading(double energy, double average, double speed, double time) {
        return new ChargeTrip.Reading(energy, average, speed, time, NAN);
    }

    private static ChargeTrip.Reading withMotion(double energy, double average, double speed, double time, double motion) {
        return new ChargeTrip.Reading(energy, average, speed, time, motion);
    }

    private static final double NAN = Double.NaN;

    private static void smallestFloat() {
        Car car = new Car("1.4E-45", "1.4E-45", "300", "12660");
        ChargeTrip.Reading r = ChargeTrip.read(car);
        missing(r.energyKwh(), "energy 1.4E-45");
        missing(r.averageKwhPer100(), "average 1.4E-45");
        near(30.0, r.speedKmh(), 1e-9);
        eq(12660.0, r.timeSeconds());
        check(r.hasFigures(), "speed and time still count");
        Car empty = new Car("1.4E-45", "1.4E-45", "255", "255");
        empty.ints.put(0x103200, "1.4E-45");
        check(!ChargeTrip.read(empty).hasFigures(), "a car that gives nothing has no figures");
        missing(reading(Float.MIN_VALUE, NAN, NAN, NAN).energyKwh(), "Float.MIN_VALUE as read from the car");
    }

    private static void value255() {
        Car all255 = new Car("255.0", "255", "255", "255");
        all255.ints.put(0x103200, "255");
        ChargeTrip.Reading r = ChargeTrip.read(all255);
        missing(r.motionKwh(), "motion 255");
        missing(r.energyKwh(), "energy 255.0");
        missing(r.averageKwhPer100(), "average 255");
        missing(r.speedKmh(), "speed 255 (would be 25.5 km/h)");
        missing(r.timeSeconds(), "time 255");
        check(!r.hasFigures(), "all are 255: no figures");
        near(254.9, reading(254.9, 99.9, 254, 254).energyKwh(), 1e-9);
        near(25.4, reading(254.9, 99.9, 254, 254).speedKmh(), 1e-9);
    }

    private static void ranges() {
        near(0.1, reading(0.1, 0.1, 1, 1).energyKwh(), 1e-9);
        near(0.1, reading(0.1, 0.1, 1, 1).averageKwhPer100(), 1e-9);
        near(0.1, reading(0.1, 0.1, 1, 1).speedKmh(), 1e-9);
        eq(1.0, reading(0.1, 0.1, 1, 1).timeSeconds());
        missing(reading(0.09, 0.09, 0, 0).energyKwh(), "energy 0.09");
        missing(reading(0.09, 0.09, 0, 0).averageKwhPer100(), "average 0.09");
        // CP29: a 0 the car gives is a figure
        eq(0.0, reading(0, 0, 0, 0).energyKwh());
        eq(0.0, reading(0, 0, 0, 0).averageKwhPer100());
        eq(0.0, reading(0, 0, 0, 0).speedKmh());
        eq(0.0, reading(0, 0, 0, 0).timeSeconds());
        eq(0.0, withMotion(0, 0, 0, 0, 0).motionKwh());
        check(reading(0, 0, 0, 0).hasFigures(), "zeros are figures");
        near(999.9, reading(999.9, 99.9, 2500, 3_599_999).energyKwh(), 1e-9);
        near(99.9, reading(999.9, 99.9, 2500, 3_599_999).averageKwhPer100(), 1e-9);
        near(250.0, reading(999.9, 99.9, 2500, 3_599_999).speedKmh(), 1e-9);
        eq(3_599_999.0, reading(999.9, 99.9, 2500, 3_599_999).timeSeconds());
        missing(reading(1000, 100, 2501, 3_600_000).energyKwh(), "energy 1000");
        missing(reading(1000, 100, 2501, 3_600_000).averageKwhPer100(), "average 100");
        missing(reading(1000, 100, 2501, 3_600_000).speedKmh(), "speed 250.1 km/h");
        missing(reading(1000, 100, 2501, 3_600_000).timeSeconds(), "time 1000 h");
        missing(reading(-5, -5, -5, -5).energyKwh(), "negative energy");
        missing(reading(-5, -5, -5, -5).timeSeconds(), "negative time");
        for (String bad : new String[] {null, "", "!error", "!gate", "!absent", "abc", "NaN", "Infinity", "-Infinity", "1,5", "0x10"}) {
            missing(ChargeTrip.number(bad), "the text " + bad);
        }
        eq(16.9, ChargeTrip.number("16.9"));
        eq(12660.0, ChargeTrip.number(" 12660 "));
        eq(-3.0, ChargeTrip.number("-3"));
    }

    private static void doors() {
        Car car = new Car("16.9", "15.5", "300", "12660");
        ChargeTrip.Reading r = ChargeTrip.read(car);
        near(16.9, r.energyKwh(), 1e-9);
        near(15.5, r.averageKwhPer100(), 1e-9);
        near(30.0, r.speedKmh(), 1e-9);
        eq(12660.0, r.timeSeconds());
        check(car.asked.contains("readFloat 7060") && car.asked.contains("readFloat f004"), "the floats go through readFloat: " + car.asked);
        check(car.asked.contains("read 7042") && car.asked.contains("read 7041") && car.asked.contains("read 103200"), "the whole numbers go through read: " + car.asked);
        eq(6, car.asked.size());
        near(51.9, r.distanceKm(), 1e-9);
        check(car.asked.contains("read 7040"), "the distance goes through read: " + car.asked);
        // a car that is down: nothing, no crash
        Car down = new Car("16.9", "15.5", "300", "12660");
        down.down = true;
        check(!ChargeTrip.read(down).hasFigures(), "a failed car gives no figures");
    }

    private static void carDistance() {
        near(51.9, new ChargeTrip.Reading(NAN, NAN, NAN, NAN, NAN, 519).distanceKm(), 1e-9);
        eq(0.0, new ChargeTrip.Reading(NAN, NAN, NAN, NAN, NAN, 0).distanceKm());
        missing(new ChargeTrip.Reading(NAN, NAN, NAN, NAN, NAN, 255).distanceKm(), "255 distance");
        missing(new ChargeTrip.Reading(NAN, NAN, NAN, NAN, NAN, NAN).distanceKm(), "no distance");
        missing(reading(1, 1, 1, 1).distanceKm(), "five-figure reading");
    }

    private static void distance() {
        ChargeTrip.Distance d = reading(16.9, 15.5, 300, 12660).distance();
        check(d != null && d.calculated, "a distance is marked calculated");
        near(105.5, d.km, 1e-9);   // 30 km/h for 12660 s = 3.516667 h
        near(137.0, reading(1, 1, 320, 15410).distance().km, 0.5);   // 32 km/h for 4.2806 h
        check(reading(16.9, 15.5, 255, 12660).distance() == null, "no speed, no distance");
        check(reading(16.9, 15.5, 300, 255).distance() == null, "no time, no distance");
        check(reading(16.9, 15.5, 0, 12660).distance() == null, "speed 0 is a figure but no distance, never a distance of 0");
        check(reading(16.9, 15.5, NAN, NAN).distance() == null, "not numbers, no distance");
    }

    private static void motionDistance() {
        near(33.54, withMotion(6.8, 15.8, 180, 6780, 5.3).distance().km, 0.01);   // F13: 5.3 / 15.8 x 100, the car shows 33.3
        near(232.9, withMotion(41.8, 15.8, 320, 27240, 36.8).distance().km, 0.05);
        ChargeTrip.Distance fallback = withMotion(6.8, 15.8, 180, 6780, NAN).distance();
        near(33.9, fallback.km, 0.01);   // 18.0 km/h for 6780 s
        check(fallback.calculated, "marked calculated");
        near(33.9, withMotion(6.8, 15.8, 180, 6780, Float.MIN_VALUE).distance().km, 0.01);   // 1.4E-45 is missing
        near(33.9, withMotion(6.8, 15.8, 180, 6780, 255).distance().km, 0.01);   // 255 is missing
        near(33.9, withMotion(6.8, NAN, 180, 6780, 5.3).distance().km, 0.01);   // no average: motion cannot be used, speed x time
        check(withMotion(6.8, NAN, NAN, NAN, 5.3).distance() == null, "no average and no speed: none");
        check(withMotion(6.8, 15.8, NAN, 6780, NAN).distance() == null, "no motion and no speed: none");
        check(withMotion(6.8, 255, NAN, NAN, 5.3).distance() == null, "average 255 and no speed: none");
        check(withMotion(6.8, NAN, NAN, NAN, NAN).distance() == null, "nothing: none");
        missing(withMotion(6.8, 15.8, 180, 6780, 1000).motionKwh(), "motion 1000");
        near(5.3, ChargeTrip.read(new Car("6.8", "15.8", "180", "6780")).motionKwh(), 1e-9);
        check(withMotion(NAN, NAN, NAN, NAN, 5.3).hasFigures(), "a motion energy alone is a figure");
    }

    private static String src(String cls) throws Exception {
        return new String(Files.readAllBytes(probe.resolve("src/com/zkerhub/link/app/" + cls + ".java")), StandardCharsets.UTF_8);
    }

    private static void pins() throws Exception {
        String trip = src("ChargeTrip");
        check(!trip.contains("intValue"), "a float never goes through intValue");
        check(!trip.contains("WakeLock") && !trip.contains("Listener") && !trip.contains("register") && !trip.contains("Thread"),
                "no wake lock, listener, registration or thread");
        check(!trip.contains("CarSensors") && !trip.contains("android.car") && !trip.contains("Socket") && !trip.contains("URL"),
                "the car is reached only through the Source the caller gives");
        check(!java.util.regex.Pattern.compile("0[xX](?:_*[0-9a-fA-F]){8}").matcher(trip).find(), "no eight-digit hex (the colour rule)");
        check(trip.contains("source.readFloat(ENERGY)") && trip.contains("source.readFloat(AVERAGE)") && trip.contains("source.read(SPEED)")
                && trip.contains("source.read(TIME)") && trip.contains("source.read(MOTION)") && trip.contains("source.read(DISTANCE)"), "the six reads, floats through readFloat");
        check(trip.contains("ENERGY = id(0x00, 0x7060);") && trip.contains("AVERAGE = id(0x00, 0xF004);") && trip.contains("SPEED = id(0x00, 0x7042);")
                && trip.contains("TIME = id(0x00, 0x7041);") && trip.contains("MOTION = id(0x00, 0x103200);") && trip.contains("DISTANCE = id(0x00, 0x7040);"), "the ids");
        check(!trip.contains("ODOMETER") && !trip.contains("SharedPreferences") && !trip.contains("Sampler"), "no odometer, no kept reading, no sampler (CP29)");
        String drive = src("DriveService");
        check(!drive.contains("ChargeTrip") && !drive.contains("tripSampler"), "the drive reads no Trip 2 (CP29)");
    }
}
