package com.zkerhub.link.app;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Plain-JVM tests for the battery size from the car (charging-page briefs 22 to 25; CP32 to CP36): the raw figure to kWh, the size in use, the tracker
 * taking it, every charge worked out with the size in use now and no file changed by it, and the texts that say how the size was reached.
 */
public final class ChargeSizeTests {
    private static int passed;
    private static final List<String> failures = new ArrayList<>();
    private static final long WALL = 1_800_000_000_000L;

    interface Body {
        void run() throws Exception;
    }

    public static void main(String[] args) throws Exception {
        runAll(java.nio.file.Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize());
        System.out.println(passed + " passed, " + failures.size() + " failed");
        System.exit(failures.isEmpty() ? 0 : 1);
    }

    public static void runAll(Path probeDir) throws Exception {
        passed = 0;
        failures.clear();
        run("CP34 raw to kWh: 148.5 gives 101.7, the edges 140 and 155 are in, 139.9 and 155.1 out, 255, the smallest float, NaN and a text are none", ChargeSizeTests::rawToKwh);
        run("CP32 the size in use: typed beats the car's while its switch is on; the car's when the switch is off; none; a failed read never replaces", ChargeSizeTests::sizeInUse);
        run("CP32 a session opened before the value arrives takes it from the retry, and works with today's size", ChargeSizeTests::lateArrival);
        run("CP35 every charge follows the size in use: typed, then another typed, then its own when none; History row, average and month follow; no file changes", ChargeSizeTests::followsSize);
        run("CP36 the pane's note and the Settings lines: the car's reading, the typed size, the recorded one, 1 % and what the charge measured", ChargeSizeTests::texts);
        run("brief 28 the switch on with the car's size known: stored as the slider's half, the card, the Now line and the note agree", ChargeSizeTests::switchOn);
        run("brief 28 a stored raw that gives no size is replaced by one that does, a usable one never", ChargeSizeTests::replaces);
        run("brief 28 the late read: the third ask fills the store, a car that never answers stops after 15", ChargeSizeTests::lateRead);
        run("brief 28 the open pane is built again only when the size in use differs from the one it was built with", ChargeSizeTests::paneRule);
        run("brief 29 CP38 the Charging tab's sides: battery rows always right and in order with the switch and the tracker on or off; one column keeps the order; another page unchanged", ChargeSizeTests::sides);
        run("CP37 source pins: the card above the switch, the late read off the drawing path, the slider moves the card", () -> sourcePins(probeDir));
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " size cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   size " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL size " + name + ": " + t);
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
        if (Double.isNaN(actual) || Math.abs(expected - actual) > 1e-9) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }

    private static void none(double actual) {
        check(Double.isNaN(actual), "expected none but was " + actual);
    }

    /** A car that answers the battery id with {@link #cap} and a plug that charges. */
    private static final class Car implements ChargeReader.Source {
        String cap = "255";
        String plug = "0x24130209";
        String battery = "0x201502";

        @Override
        public String read(int id) {
            return id == 0x24130200 ? plug : id == 0x201500 ? battery : id == 0x24205000 ? "2" : id == 0x200200 ? "0x200230" : id == 0x24130100 ? "0x24130101" : "255";
        }

        @Override
        public String readFloat(int id) {
            return id == 0x9083 ? cap : id == 0x24140100 ? "246.0" : id == 0x24140200 ? "29.0" : id == 0x2420C000 ? "7.1" : "255";
        }
    }

    private static final class Store implements ChargeStore {
        double raw = Double.NaN;
        boolean typedOn;
        double typedKwh = Double.NaN;

        ChargeSessions.Pending pending = new ChargeSessions.Pending(new ChargeScreenTests.MemoryPrefs());

        @Override
        public ChargeSessions.Pending pending() {
            return pending;
        }

        @Override
        public boolean enabled() {
            return true;
        }

        @Override
        public long waitMinutes() {
            return 5;
        }

        @Override
        public long plugHours() {
            return 12;
        }

        @Override
        public long holdWall() {
            return 0;
        }

        @Override
        public void setHoldWall(long wall) {
        }

        @Override
        public boolean capacityTyped() {
            return typedOn;
        }

        @Override
        public double capacityKwh() {
            return typedKwh;
        }

        @Override
        public double carCapacityRaw() {
            return raw;
        }

        @Override
        public void setCarCapacityRaw(double value) {
            raw = value;
        }

        @Override
        public String failure() {
            return null;
        }

        @Override
        public void setFailure(String why) {
        }
    }

    private static void rawToKwh() {
        near(101.7, ChargeTrip.carKwh(148.5));
        near(95.9, ChargeTrip.carKwh(140));
        near(106.2, ChargeTrip.carKwh(155));
        near(100.0, ChargeTrip.carKwh(146));
        none(ChargeTrip.carKwh(139.9));
        none(ChargeTrip.carKwh(155.1));
        none(ChargeTrip.carKwh(255));
        none(ChargeTrip.carKwh(1.4E-45));
        none(ChargeTrip.carKwh(Double.NaN));
        Car car = new Car();
        for (String bad : new String[] {"255", "1.4E-45", "!error", "!absent", "0", "NaN", "text", ""}) {
            car.cap = bad;
            none(ChargeTrip.readCapacityRaw(car));
        }
        car.cap = "148.5";
        near(148.5, ChargeTrip.readCapacityRaw(car));
        ChargeReader.Source throwing = new ChargeReader.Source() {
            @Override
            public String read(int id) {
                return "255";
            }

            @Override
            public String readFloat(int id) {
                throw new IllegalStateException("gate");
            }
        };
        none(ChargeTrip.readCapacityRaw(throwing));
    }

    private static void sizeInUse() {
        Store st = new Store();
        none(ChargeTrip.sizeInUse(st));
        eq("none", ChargeTrip.sourceInUse(st));
        st.raw = 148.5;
        near(101.7, ChargeTrip.sizeInUse(st));
        eq("car", ChargeTrip.sourceInUse(st));
        st.typedKwh = 90;
        near(101.7, ChargeTrip.sizeInUse(st));   // the switch is off: the car's is used
        st.typedOn = true;
        near(90, ChargeTrip.sizeInUse(st));
        eq("typed", ChargeTrip.sourceInUse(st));
        st.raw = 139.9;   // a stored figure outside the pack's range gives no size
        st.typedOn = false;
        none(ChargeTrip.sizeInUse(st));
        // a failed or empty read never replaces what is stored, and a stored value is not read again
        st.raw = 148.5;
        Car car = new Car();
        car.cap = "!error";
        ChargeTrip.takeCapacity(car, st);
        near(148.5, st.raw);
        car.cap = "146";
        ChargeTrip.takeCapacity(car, st);
        near(148.5, st.raw);
        st.raw = Double.NaN;
        car.cap = "255";
        ChargeTrip.takeCapacity(car, st);
        none(st.raw);
        car.cap = "146";
        ChargeTrip.takeCapacity(car, st);
        near(146, st.raw);
    }

    private static void lateArrival() throws Exception {
        Path dir = Files.createTempDirectory("size-test");
        Car car = new Car();
        Store st = new Store();
        final long[] clock = {1000, WALL};
        ChargeTracker.Clock time = new ChargeTracker.Clock() {
            @Override
            public long elapsed() {
                return clock[0];
            }

            @Override
            public long wall() {
                return clock[1];
            }
        };
        ChargeTracker tr = new ChargeTracker(car, time, st, new File(dir.toFile(), "charge"));
        check(tr.begin(ChargeTracker.OPEN), "the check runs");
        for (int i = 0; i < 3 && tr.state() != ChargeRules.State.TRACKING; i++) {
            clock[0] += 5000;
            clock[1] += 5000;
            tr.poll();
        }
        eq(ChargeRules.State.TRACKING, tr.state());
        none(st.raw);   // the car had no size when the charge opened
        car.cap = "148.5";
        clock[0] += 5000;
        clock[1] += 5000;
        tr.poll();
        near(148.5, st.raw);   // the retry took it
        // the charge was opened with none: today's size serves it
        ChargeLog.Summary s = new ChargeLog.Summary();
        none(s.capacity);
        near(101.7, ChargeSessions.capacity(s, ChargeTrip.sizeInUse(st)));
        // a session opened when the car already had it, and the switch on, is recorded with the typed size
        Path dir2 = Files.createTempDirectory("size-test");
        Car car2 = new Car();
        car2.cap = "148.5";
        Store st2 = new Store();
        ChargeTracker tr2 = new ChargeTracker(car2, time, st2, new File(dir2.toFile(), "charge"));
        clock[0] += 10000;
        clock[1] += 10000;
        tr2.begin(ChargeTracker.OPEN);
        for (int i = 0; i < 3 && tr2.state() != ChargeRules.State.TRACKING; i++) {
            clock[0] += 5000;
            clock[1] += 5000;
            tr2.poll();
        }
        near(148.5, st2.raw);
        File[] traces = new File(dir2.toFile(), "charge").listFiles(new java.io.FilenameFilter() {
            @Override
            public boolean accept(File d, String name) {
                return name.endsWith(".zct");
            }
        });
        eq(1, traces.length);
        ChargeLog.Trace t = new ChargeLog(new File(dir2.toFile(), "charge")).read(traces[0]);
        near(101.7, t.capacity);
        eq("car", t.capSource);
    }

    private static ChargeLog.Summary charge() {
        ChargeLog.Summary s = new ChargeLog.Summary();
        s.start = WALL;
        s.carKwh = 59.3;
        s.carLow = 57.7;
        s.carHigh = 59.7;
        s.startPct = 30;
        s.endPct = 83;
        s.chargerKwh = 60.8;
        s.capacity = 100;
        s.capSource = "typed";
        return s;
    }

    private static byte[][] bytesOf(File dir) throws Exception {
        File[] files = dir.listFiles();
        Arrays.sort(files);
        byte[][] out = new byte[files.length][];
        for (int i = 0; i < files.length; i++) {
            out[i] = Files.readAllBytes(files[i].toPath());
        }
        return out;
    }

    private static void followsSize() throws Exception {
        ChargeLog.Summary s = charge();
        near(101.7, ChargeSessions.capacity(s, 101.7));
        near(90, ChargeSessions.capacity(s, 90));
        near(100, ChargeSessions.capacity(s, Double.NaN));   // none in use: its own
        // the efficiency, the History row, the average and the month follow the size in use
        near((83 - 30) / 100.0 * 101.7 / 60.8 * 100, ChargeText.efficiency(s, 101.7) );
        near((83 - 30) / 100.0 * 90 / 60.8 * 100, ChargeText.efficiency(s, 90));
        near((83 - 30) / 100.0 * 100 / 60.8 * 100, ChargeText.efficiency(s, Double.NaN));
        List<ChargeLog.Summary> all = new ArrayList<>();
        all.add(s);
        near(ChargeText.efficiency(s, 101.7), ChargeHistory.overview(all, 101.7).efficiencyPct);
        near(ChargeText.efficiency(s, 90), ChargeHistory.overview(all, 90).efficiencyPct);
        near(ChargeText.efficiency(s, 101.7), ChargeText.months(all, java.util.TimeZone.getTimeZone("UTC"), 101.7).get(0).avgEfficiencyPct);
        near(ChargeText.efficiency(s, 90), ChargeText.months(all, java.util.TimeZone.getTimeZone("UTC"), 90).get(0).avgEfficiencyPct);
        check(!Arrays.equals(ChargeHistory.row(s, 101.7, java.util.TimeZone.getTimeZone("UTC")).efficiency, ChargeHistory.row(s, 90, java.util.TimeZone.getTimeZone("UTC")).efficiency),
                "the History row's efficiency differs between two sizes");
        // a changed size touches no stored file
        Path dir = Files.createTempDirectory("size-test");
        File charge = new File(dir.toFile(), "charge");
        ChargeLog log = new ChargeLog(charge);
        ChargeLog.Session session = log.open(WALL, "AC", false, 100.0, "typed");
        for (long i = 0; i < 20; i++) {
            session.add(i * 5000, 246.0, 29.2, 7.1);
        }
        session.close("FINISHED");
        byte[][] before = bytesOf(charge);
        List<ChargeLog.Summary> stored = new ChargeLog(charge).summaries();
        for (double size : new double[] {101.7, 90, Double.NaN}) {
            for (ChargeLog.Summary one : stored) {
                one.startPct = 30;
                one.endPct = 60;
                ChargeText.efficiency(one, size);
                ChargeHistory.row(one, size, java.util.TimeZone.getTimeZone("UTC"));
            }
            ChargeHistory.overview(stored, size);
        }
        byte[][] after = bytesOf(charge);
        eq(before.length, after.length);
        for (int i = 0; i < before.length; i++) {
            check(Arrays.equals(before[i], after[i]), "file " + i + " is byte-identical after the sizes changed");
        }
    }

    private static void switchOn() {
        ChargeStore.Prefs prefs = new ChargeStore.Prefs(new ChargeScreenTests.MemoryPrefs());
        prefs.setCarCapacityRaw(148.5);
        ChargeSettings.toggleCapacity(prefs);
        check(prefs.capacityTyped(), "the switch is on");
        near(101.5, prefs.capacityKwh());   // 101.7 as the slider's half
        near(101.5, ChargeTrip.sizeInUse(prefs));
        eq("[Read from the car, 148.5 Ah][Size in use, 101.5 kWh \u00b7 yours][1 % of battery, 1.02 kWh]", show(ChargeSettings.sizeRows(prefs.carCapacityRaw(), true, prefs.capacityKwh())));
        check(ChargeSettings.nowLine(true, 5, 12, true, prefs.capacityKwh()).endsWith("capacity 101.5 kWh (yours)"), "the Now line");
        check(ChargeFace.sizeText("typed", 148.5, prefs.capacityKwh(), Double.NaN, Double.NaN).contains("1.02 kWh."), "the note's 1 %");
    }

    private static void replaces() {
        Car car = new Car();
        Store st = new Store();
        st.raw = 100.0;
        car.cap = "148.5";
        ChargeTrip.takeCapacity(car, st);
        near(148.5, st.raw);
        car.cap = "100.0";
        ChargeTrip.takeCapacity(car, st);
        near(148.5, st.raw);
        st.raw = 100.0;
        car.cap = "120";   // unusable over unusable: the stored one stays
        ChargeTrip.takeCapacity(car, st);
        near(100.0, st.raw);
    }

    private static void lateRead() {
        final int[] asked = {0};
        ChargeReader.Source third = new ChargeReader.Source() {
            @Override
            public String read(int id) {
                return "255";
            }

            @Override
            public String readFloat(int id) {
                return id == 0x9083 ? (++asked[0] < 3 ? "255" : "148.5") : "255";
            }
        };
        Store st = new Store();
        ChargeSettings.LateRead late = new ChargeSettings.LateRead();
        check(late.step(third, st), "first ask: more due");
        check(late.step(third, st), "second ask: more due");
        check(!late.step(third, st), "third ask fills it: done");
        near(148.5, st.raw);
        Store never = new Store();
        ChargeSettings.LateRead again = new ChargeSettings.LateRead();
        int steps = 0;
        while (again.step(new Car(), never)) {
            steps++;
            check(steps < 100, "it stops");
        }
        eq(Theme.CHARGE_LATE_ASKS - 1, steps);
        none(never.raw);
    }

    private static void paneRule() {
        check(!ChargeShow.paneStale(false, 100, 90), "no pane open");
        check(!ChargeShow.paneStale(true, 101.7, 101.7), "the same size");
        check(!ChargeShow.paneStale(true, Double.NaN, Double.NaN), "none and none");
        check(ChargeShow.paneStale(true, 101.7, 90), "another size");
        check(ChargeShow.paneStale(true, Double.NaN, 101.7), "a size arrived");
    }

    private static String show(String[][] rows) {
        StringBuilder out = new StringBuilder();
        for (String[] row : rows) {
            out.append('[').append(row[0]).append(", ").append(row[1]).append(']');
        }
        return out.toString();
    }

    private static void texts() {
        String last = "A wrong size makes the efficiency wrong, in every charge.";
        // the car's size in use, a charge of 28.5 kWh for 25.9 %
        eq("The car reports 148.5 Ah. 148.5 Ah × 685 V (published) = 101.7 kWh. So 1 % of battery is about 1.49 Ah, or 1.02 kWh."
                + " In this charge the car measured 1.10 kWh for each 1 % gained; the difference is loss and the battery's higher voltage while charging. " + last,
                ChargeFace.sizeText("car", 148.5, 101.7, 28.5, 25.9));
        // raw 146 is 100.0 kWh
        eq("The car reports 146 Ah. 146 Ah × 685 V (published) = 100.0 kWh. So 1 % of battery is about 1.46 Ah, or 1.00 kWh. " + last,
                ChargeFace.sizeText("car", 146, 100.0, Double.NaN, Double.NaN));
        // a typed size of 90 with the car's reading known
        eq("Set by you in Settings. The car reports 148.5 Ah, which is 101.7 kWh. So 1 % of battery is about 0.90 kWh. " + last,
                ChargeFace.sizeText("typed", 148.5, 90, Double.NaN, Double.NaN));
        // typed, no reading from the car
        eq("Set by you in Settings. So 1 % of battery is about 0.90 kWh. " + last, ChargeFace.sizeText("typed", Double.NaN, 90, Double.NaN, Double.NaN));
        // only the charge's own size
        eq("Recorded with this charge. So 1 % of battery is about 1.00 kWh. " + last, ChargeFace.sizeText("own", 148.5, 100, Double.NaN, Double.NaN));
        // the charge sentence is dropped without a %, without a car kWh, and under 1 %
        for (double[] none : new double[][] {{28.5, Double.NaN}, {Double.NaN, 25.9}, {28.5, 0.9}, {0, 25.9}}) {
            check(!ChargeFace.sizeText("car", 148.5, 101.7, none[0], none[1]).contains("In this charge"), "no charge sentence for " + Arrays.toString(none));
        }
        // measured below the size / 100: the charge sentence ends after "gained."
        String below = ChargeFace.sizeText("car", 148.5, 101.7, 20, 25);
        check(below.contains("measured 0.80 kWh for each 1 % gained. A wrong") && !below.contains("difference"), below);
        // typed 90: 1 % is 0.90 kWh and the 1.10 measured is above it
        check(ChargeFace.sizeText("typed", 148.5, 90, 28.5, 25.9).contains("1.10 kWh for each 1 % gained; the difference"), "typed measured above");
        // the Settings lines
        // the Settings card (CP37): the car's size, a typed size with and without a reading, nothing known
        eq("[Read from the car, 148.5 Ah][Size in use, 101.7 kWh \u00b7 from the car][1 % of battery, 1.49 Ah \u00b7 1.02 kWh]", show(ChargeSettings.sizeRows(148.5, false, Double.NaN)));
        eq("[Read from the car, 148.5 Ah][Size in use, 101.7 kWh \u00b7 from the car][1 % of battery, 1.49 Ah \u00b7 1.02 kWh]", show(ChargeSettings.sizeRows(148.5, false, 90)));
        eq("[Read from the car, 148.5 Ah][Size in use, 90 kWh \u00b7 yours][1 % of battery, 0.90 kWh]", show(ChargeSettings.sizeRows(148.5, true, 90)));
        eq("[Read from the car, Not read yet][Size in use, 90 kWh \u00b7 yours][1 % of battery, 0.90 kWh]", show(ChargeSettings.sizeRows(Double.NaN, true, 90)));
        eq("[Read from the car, Not read yet][Size in use, Not set]", show(ChargeSettings.sizeRows(Double.NaN, false, Double.NaN)));
        eq("[Read from the car, Not read yet][Size in use, Not set]", show(ChargeSettings.sizeRows(Double.NaN, true, Double.NaN)));
        // the switch and a late answer change the card
        check(!show(ChargeSettings.sizeRows(Double.NaN, false, Double.NaN)).equals(show(ChargeSettings.sizeRows(148.5, false, Double.NaN))), "a late answer fills it");
        eq("148.5 Ah \u00d7 685 V (published) = 101.7 kWh. Every charge, old and new, is worked out with the size in use.", ChargeSettings.sizeNote(148.5));
        eq("The app reads it when a charge starts or the charge page is open. Until then you can set your own.", ChargeSettings.sizeNote(Double.NaN));
        eq("Replaces the car's size in all charges.", ChargeSettings.CAP_ON_SUB);
        eq("Used for the energy that went into the battery, in all charges, old and new.", ChargeSettings.CAP_SUB);
        eq("Now: on · plug wait 5 min · scheduled-charge wait 12 h · capacity 101.7 kWh (from the car)", ChargeSettings.nowLine(true, 5, 12, false, Double.NaN, 101.7));
        check(ChargeSettings.nowLine(true, 5, 12, true, 90, 101.7).endsWith("capacity 90 kWh (yours)"), "typed in use");
    }

    /** The shown rows of the tab, by the switch and the tracker; the waits follow the tracker, the slider the switch (rows as {@link ChargeSettings#rows()}). */
    private static boolean[] shownRows(boolean tracker, boolean own) {
        return new boolean[] {true, true, tracker, tracker, true, true, true, own, true};
    }

    private static void sides() {
        eq(9, ChargeSettings.JOINED.length());
        check(ChargeSettings.joined(7) && ChargeSettings.joined(2) && ChargeSettings.joined(3) && !ChargeSettings.joined(6) && !ChargeSettings.joined(5), "the slider joins its switch, the waits the tracker");
        eq(5, ChargeSettings.RIGHT_FROM);
        for (int mask = 0; mask < 4; mask++) {
            boolean[] shown = shownRows((mask & 1) != 0, (mask & 2) != 0);
            // whatever the heights placeShown made of it, the named sides decide
            int[] heights = {0, 300, 40, 40, 900, 100, 100, 100, 50};
            for (int f = 0; f < 2; f++) {
                final int fresh = f;
                int[] placed = PageFrame.placeShown(shown, 2, 400, (row, w) -> heights[row] * (fresh + 1), java.util.Arrays.asList(false, false, true, true, false, false, false, true, false), 8, 500);
                int[] out = PageFrame.sides(placed, ChargeSettings.RIGHT_FROM, 2);
                for (int i = 0; i < out.length; i++) {
                    eq(i >= ChargeSettings.RIGHT_FROM ? 1 : 0, out[i]);
                }
            }
            int[] one = PageFrame.sides(new int[9], ChargeSettings.RIGHT_FROM, 1);
            for (int c : one) {
                eq(0, c);
            }
        }
        int[] other = {0, 0, 1, 1};
        check(java.util.Arrays.equals(other, PageFrame.sides(other, -1, 2)), "a page that names none splits as before");
        check(java.util.Arrays.equals(other, PageFrame.sides(other, -1, 1)), "and in one column");
        eq("Charging settings", ChargeSettings.BUTTON);
    }

    /** What the page's source must keep: the card above the switch, the late read off the drawing path, and the pins the tests can not run (activities). */
    static void sourcePins(Path probeDir) throws Exception {
        String src = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/ChargeSettings.java")), java.nio.charset.StandardCharsets.UTF_8).replaceAll("\\s+", "");
        check(src.indexOf("rows.add(sizeCard());") > 0 && src.indexOf("rows.add(sizeCard());") < src.indexOf("rows.add(switchRow(\"Usemyownbatterycapacity\""), "the card is above the switch");
        String act = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/SettingsActivity.java")), java.nio.charset.StandardCharsets.UTF_8).replaceAll("\\s+", "");
        check(act.contains("ChargeSettings.joined(i)") && act.contains("i==ChargeSettings.RIGHT_FROM") && act.contains("PageFrame.sides(column,rightFrom,two[PageGeometry.COLUMNS])") && !act.contains("i==2||i==3||i==5"), "the page says its own joins and sides");
        String ca = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/ChargeActivity.java")), java.nio.charset.StandardCharsets.UTF_8).replaceAll("\\s+", "");
        check(ca.contains("Ui.button(this,ChargeSettings.BUTTON,false"), "the charging pages' button");
        check(src.contains("newThread(newRunnable(){@Overridepublicvoidrun(){finaldoublebefore=store.carCapacityRaw();finalbooleanagain=late.step(ChargeReader.real(),store);"), "the late read runs on its own thread");
        check(src.contains("if(generation!=lateGeneration){return;}"), "an older or detached tab's asking ends");
        check(src.contains("if(sizeShow!=null){sizeShow.run();}now.setText("), "the Now line's refresher moves the card too (slider)");
    }
}
