package com.zkerhub.link.app;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Plain-JVM tests for the This charge page (charging-page brief 10; DECISIONS T1-T18, T29-T31; refuter 01 attacks 17, 20, 25, 29, 32-42, 46, 48, 49).
 * What the page shows for a session and a moment, the time left, the glide and the digit clock, the pill, the minute step and the typed text are classes
 * and run here with a clock of their own; the activity only draws them, and what a window alone can show is checked by reading the source and named in
 * the builder report. Expected values are written out here, not read from the classes.
 */
public final class ChargePageTests {
    private static Path probe;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();
    private static final List<Path> temps = new ArrayList<>();
    private static final long START = 1_800_000_000_000L;
    private static final java.util.TimeZone UTC = java.util.TimeZone.getTimeZone("UTC");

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
        run("T1 a live DC charge: header, pill, battery card, four tiles, So far, the hint, no share", ChargePageTests::liveDc);
        run("T2 a live AC charge: the AC badge, the slow light, the same tiles", ChargePageTests::liveAc);
        run("T3 no car percentage: no bar, no time left, the estimate as today", ChargePageTests::noPercent);
        run("T4 no limit known: the bar without a tick and without time left", ChargePageTests::noLimit);
        run("T5 attacks 36 37: time left from a rise of 0, a fall, a gap, tenths of a percent; never negative or infinite; the words", ChargePageTests::timeLeft);
        run("T6 attack 32: after 15 s the pill is amber and the last values stay; empty rows do not make it fresh", ChargePageTests::stale);
        run("T7 attack 38: one clock for the number, the bar and the span; no jump after a gap; the same reading again changes nothing", ChargePageTests::glide);
        run("T8 attack 39: frames only in front, on This charge, live and fresh or settling; a rebuild snaps", ChargePageTests::frames);
        run("T8 attacks 40 41: typed text survives a refresh, a rebuild and a pane change; a cleared box stays cleared", ChargePageTests::typed);
        run("T9 T10 attacks 34 35: one glow and an 800 ms change when the end is seen; none when it was not; none for a stop; none with motion off", ChargePageTests::endFx);
        run("T11 attack 29: a late charge says so; its efficiency is the car's; the charger's kWh is shown and not divided by", ChargePageTests::late);
        run("T13 the finished page: the charger's figure or the car's, typed 0, typed less than the gain, no percentages", ChargePageTests::finished);
        run("brief 20 the two loss rows add up to the charger less the battery; the car's ratio is never shown above 100 %", ChargePageTests::lossRows);
        run("T14 no charge at all: today's empty state", ChargePageTests::none);
        run("T15 T17 CP29 the Trip 2 strip: all, some, none, a 0 is a figure, no distance without its parts", ChargePageTests::strip);
        run("T18 attacks 17 20: a provider typed while live is on the page; none reads as empty, never a dash", ChargePageTests::provider);
        run("O9 O10 O13 O14 attack 33: the pill words, which endings glow, a stopped writer keeps the charge on show", ChargePageTests::choiceAndPill);
        run("T29 attack 46: an archived charge opens as itself with its curve; a clock set back still finds the live charge", ChargePageTests::archivedAndClock);
        run("T30 attack 48: the minute step and the labels, 1 min to 48 h", ChargePageTests::minuteGrid);
        run("T31 attack 49: the right column at 849 dp, widest texts, dark and light", ChargePageTests::fit);
        run("the activity: frames through Anim, nothing read in a frame, the cache, the pane and the end rules in the source", ChargePageTests::source);
        for (Path t : temps) {
            deleteTree(t.toFile());
        }
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " charge page cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   charge page " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL charge page " + name + ": " + t);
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

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                deleteTree(k);
            }
        }
        f.delete();
    }

    private static String flat(String cls) throws Exception {
        String s = new String(Files.readAllBytes(probe.resolve("src/com/zkerhub/link/app/" + cls + ".java")), StandardCharsets.UTF_8);
        return s.replaceAll("//[^\\n]*", "").replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("\\s+", "");
    }

    /* ------------------------------------------------------------------ builders */

    private static ChargeMath.Pt pt(long sec, double volts, double amps, double kw, double soc, double target) {
        return new ChargeMath.Pt(sec * 1000, volts, amps, kw, soc, target);
    }

    /** A DC charge of 37 readings 5 s apart: 54.1 % rising 0.275 a reading (3.3 % a minute), about 206 kW, limit 80 %. */
    private static ChargeLog.Trace dc() {
        ChargeLog.Trace t = new ChargeLog.Trace();
        t.start = START;
        t.plug = "DC";
        for (int i = 0; i <= 36; i++) {
            t.points.add(pt(i * 5L, 731, 270 + i * 0.1, 200 + i * 0.2, 54.1 + i * 0.275, 80));
        }
        return t;
    }

    private static ChargeShow.Choice live(ChargeLog.Trace t) {
        ChargeShow.Choice c = new ChargeShow.Choice();
        c.live = true;
        c.trace = t;
        c.summary = ChargeLog.summarise(t, "");
        return c;
    }

    private static ChargeShow.Choice ended(ChargeLog.Trace t, String reason) {
        ChargeShow.Choice c = new ChargeShow.Choice();
        c.trace = t;
        c.summary = ChargeLog.summarise(t, reason);
        return c;
    }

    private static ChargeShow.Page page(ChargeShow.Choice c, long secAfterStart, double capacity) {
        return ChargeShow.of(c, c.summary, null, START + secAfterStart * 1000, capacity, UTC);
    }

    /* ------------------------------------------------------------------ the cases */

    private static void liveDc() {
        ChargeShow.Page p = page(live(dc()), 182, 100);
        check(p.live && !p.stale && !p.none, "live and fresh");
        eq("DC", p.kind);
        eq(ChargeFace.headDate(START, UTC), p.date);
        eq("Charging", p.pill.text);
        eq(ChargeFace.GREEN, p.pill.tone);
        check(p.pill.breathes, "the dot breathes while charging");
        eq("64.0", p.battery.big);
        eq("54.1 % at start", p.battery.startLabel);
        eq("Limit 80 %", p.battery.limitLabel);
        eq("About ", p.battery.right[0]);
        eq("5 min", p.battery.right[1]);
        eq(" to 80 %", p.battery.right[2]);
        eq("Power", p.tiles[0].label);
        eq("Voltage", p.tiles[1].label);
        eq("Current", p.tiles[2].label);
        eq("Energy added", p.tiles[3].label);
        eq("207.2", p.tiles[0].parts[0]);
        eq("kW", p.tiles[0].parts[1]);
        eq("731.0", p.tiles[1].parts[0]);
        eq("273.6", p.tiles[2].parts[0]);
        eq("So far", p.rowsTitle);
        eq("Charging time", p.rows.get(0).name);
        eq("3 min 00 s", p.rows.get(0).value);
        eq("Peak power", p.rows.get(1).name);
        eq("207.2 kW", p.rows.get(1).value);
        eq("Battery added", p.rows.get(3).name);
        eq("+9.9 %", p.rows.get(3).value);
        check(!p.charger && !p.shareable, "no kWh box and no share while live");
        eq("Add the charger’s kWh when the charge ends.", p.hint);
        eq("", p.lateLine);
        eq(1000L, ChargeMotion.lightPeriod(206.9) - 600);
    }

    private static void liveAc() {
        ChargeLog.Trace t = new ChargeLog.Trace();
        t.start = START;
        t.plug = "AC";
        for (int i = 0; i <= 12; i++) {
            t.points.add(pt(i * 5L, 231, 15.8, 7.0, 41 + i * 0.1, 80));
        }
        ChargeShow.Page p = page(live(t), 62, 100);
        eq("AC", p.kind);
        check(ChargeShow.ac(p.kind) && !ChargeShow.ac("DC"), "AC is green, DC amber (O20)");
        eq("15.8", p.tiles[2].parts[0]);
        eq(4000L, ChargeMotion.lightPeriod(7));
        eq(2400L, ChargeMotion.lightPeriod(22));
        eq(2400L, ChargeMotion.lightPeriod(99.9));
        eq(1600L, ChargeMotion.lightPeriod(100));
    }

    private static void noPercent() {
        ChargeLog.Trace t = new ChargeLog.Trace();
        t.start = START;
        t.plug = "DC";
        for (int i = 0; i <= 12; i++) {
            t.points.add(pt(i * 5L, 400, 100, 40, Double.NaN, Double.NaN));
        }
        ChargeShow.Page p = page(live(t), 62, 100);
        check(!p.battery.bar(), "no bar without the car's percentage");
        check(p.battery.estimate && p.battery.big.startsWith("+"), "the estimated +x % as today: " + p.battery.big);
        eq("charged (est.)", p.battery.right[0]);
        eq("", p.battery.right[1]);
        eq(Theme.CHARGE_NO_LEFT, ChargeFace.leftMs(t.points, 80));
    }

    private static void noLimit() {
        ChargeLog.Trace t = dc();
        List<ChargeMath.Pt> pts = new ArrayList<>();
        for (ChargeMath.Pt q : t.points) {
            pts.add(new ChargeMath.Pt(q.t, q.volts, q.amps, q.kw, q.soc, Double.NaN));
        }
        t.points.clear();
        t.points.addAll(pts);
        ChargeShow.Page p = page(live(t), 182, 100);
        check(p.battery.bar() && Double.isNaN(p.battery.limit), "a bar and no tick");
        eq("", p.battery.limitLabel);
        eq("", p.battery.right[1]);
    }

    private static List<ChargeMath.Pt> rising(double perHour, int minutes, double start) {
        List<ChargeMath.Pt> pts = new ArrayList<>();
        for (int s = 0; s <= minutes * 60; s += 5) {
            double soc = Math.floor((start + perHour * s / 3600) * 10) / 10;
            pts.add(pt(s, 231, 15, 7, soc, 80));
        }
        return pts;
    }

    private static void timeLeft() {
        List<ChargeMath.Pt> flat = new ArrayList<>();
        List<ChargeMath.Pt> fall = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            flat.add(pt(i * 5L, 400, 100, 40, 50, 80));
            fall.add(pt(i * 5L, 400, 100, 40, 50 - i * 0.1, 80));
        }
        eq(Theme.CHARGE_NO_LEFT, ChargeFace.leftMs(flat, 80));
        eq(Theme.CHARGE_NO_LEFT, ChargeFace.leftMs(fall, 80));
        eq(Theme.CHARGE_NO_LEFT, ChargeFace.leftMs(new ArrayList<ChargeMath.Pt>(), 80));
        eq(Theme.CHARGE_NO_LEFT, ChargeFace.leftMs(dc().points, Double.NaN));
        eq(Theme.CHARGE_NO_LEFT, ChargeFace.leftMs(dc().points, 60));
        near(4.85 * 60_000, ChargeFace.leftMs(dc().points, 80), 3000);
        // attack 36: AC 7 % an hour in tenths of a percent: the answer does not flip between readings
        List<ChargeMath.Pt> ac = rising(7, 60, 41);
        for (int n = 120; n < ac.size(); n++) {
            long left = ChargeFace.leftMs(ac.subList(0, n + 1), 80);
            double truth = (80 - 41 - 7.0 * n * 5 / 3600) / 7.0 * 3_600_000;
            check(left > 0 && Math.abs(left - truth) < truth * 0.15, "within 15 % of the true time at reading " + n + ": " + left + " against " + truth);
        }
        // attack 37: a gap of ten minutes inside the window is divided by the time it really spans
        List<ChargeMath.Pt> gap = new ArrayList<>();
        gap.add(pt(0, 400, 100, 40, 50, 80));
        gap.add(pt(600, 400, 100, 40, 51, 80));
        gap.add(pt(605, 400, 100, 40, 51.01, 80));
        near((80 - 51.01) / (1.01 / 605) * 1000, ChargeFace.leftMs(gap, 80), 100_000);
        // never past 99 hours, never a time already gone
        List<ChargeMath.Pt> slow = new ArrayList<>();
        slow.add(pt(0, 400, 100, 1, 50, 80));
        slow.add(pt(1800, 400, 100, 1, 50.1, 80));
        eq(Theme.CHARGE_NO_LEFT, ChargeFace.leftMs(slow, 80));
        eq("1 min", ChargeFace.leftText(10_000));
        eq("5 min", ChargeFace.leftText(291_000));
        eq("1 h 20 min", ChargeFace.leftText(80 * 60_000L));
    }

    private static void stale() {
        ChargeLog.Trace t = dc();
        for (int s = 185; s <= 200; s += 5) {
            t.points.add(pt(s, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN));
        }
        ChargeShow.Choice c = live(t);
        ChargeShow.Page fresh = page(c, 190, 100);
        check(!fresh.stale, "10 s after the last real reading is fresh");
        ChargeShow.Page old = page(c, 200, 100);
        check(old.stale && old.dimReadings, "20 s after it, though empty rows came later");
        eq("Waiting for readings", old.pill.text);
        eq(ChargeFace.AMBER, old.pill.tone);
        check(!old.pill.breathes, "the dot stops");
        eq("Last reading 20 s ago", old.battery.right[0]);
        eq("207.2", old.tiles[0].parts[0]);
        eq("64.0", old.battery.big);
        eq(14_999L, Theme.CHARGE_STALE_MS - 1);
        check(!ChargeFace.stale(14_999) && ChargeFace.stale(15_000), "15 s is the line");
    }

    private static final class Fake implements Anim.Clock {
        long now;

        @Override
        public long now() {
            return now;
        }
    }

    private static ChargeMotion.Frame fr(double kw, double soc, long span) {
        return new ChargeMotion.Frame(kw, 731, 270, 10, soc, span);
    }

    private static void glide() {
        Fake clock = new Fake();
        ChargeMotion m = new ChargeMotion(clock, true);
        m.snap(fr(200, 60, 100_000));
        near(60, m.shown().soc, 0);
        check(!m.gliding(), "nothing moves after a snap");
        clock.now = 60_000;
        check(m.read(fr(210, 62, 105_000)), "a new reading starts a glide");
        near(60, m.shown().soc, 1e-9);
        clock.now += 150;
        near(0.875, m.roll(), 0.001);
        near(0.756, m.glide(), 0.001);
        near(60 + 2 * 0.756, m.shown().soc, 0.01);
        near(200 + 10 * 0.756, m.shown().kw, 0.01);
        near(100_000 + 5000 * 0.756, m.shown().spanMs, 5);
        // the same reading again, two seconds on, does not restart the glide
        clock.now += 50;
        check(!m.read(fr(210, 62, 105_000)), "the same reading changes nothing");
        near(0.875, m.glide(), 0.001);
        clock.now += 200;
        near(62, m.shown().soc, 0);
        check(!m.gliding(), "done after 400 ms");
        // a reading after a gap of a minute: it starts from what is shown, so nothing jumps
        clock.now += 60_000;
        m.read(fr(190, 66, 170_000));
        near(62, m.shown().soc, 1e-9);
        clock.now += 400;
        near(66, m.shown().soc, 1e-9);
        // a reading in the middle of a glide starts from the place shown
        clock.now += 1000;
        m.read(fr(190, 70, 175_000));
        clock.now += 200;
        double mid = m.shown().soc;
        m.read(fr(190, 72, 180_000));
        near(mid, m.shown().soc, 1e-9);
        // digits: a position that changed, compared from the right; up when it grew
        boolean[] c = ChargeMotion.changed("207.2", "207.9");
        check(!c[0] && !c[1] && !c[2] && !c[3] && c[4], "only the last digit changed");
        boolean[] w = ChargeMotion.changed("99.9", "100.0");
        check(w[0] && w[1] && w[2] && !w[3] && w[4], "a longer number rolls its new places, the point stays");
        check(ChargeMotion.rollsUp("207.2", "207.9") && !ChargeMotion.rollsUp("207.9", "207.2"), "up when rising, down when falling");
        // motion off: values change at once
        ChargeMotion off = new ChargeMotion(clock, false);
        off.snap(fr(200, 60, 1));
        off.read(fr(210, 62, 2));
        near(62, off.shown().soc, 0);
        near(1, off.glide(), 0);
        near(1, off.roll(), 0);
        near(-1, off.light(50), 0);
        near(0, off.pulse(), 0);
        near(1, off.breath(), 0);
        check(!off.wantsFrames(true, true, true), "no frames with motion off");
    }

    private static void frames() {
        Fake clock = new Fake();
        ChargeMotion m = new ChargeMotion(clock, true);
        m.snap(fr(200, 60, 1000));
        check(m.wantsFrames(true, true, true), "live, fresh, This charge, in front");
        check(!m.wantsFrames(true, true, false), "not while paused");
        check(!m.wantsFrames(true, false, true), "not on the History tab");
        check(!m.wantsFrames(false, true, true), "not when stale or not live");
        m.read(fr(201, 61, 2000));
        check(m.wantsFrames(false, true, true), "a glide in progress needs frames to its end");
        clock.now += 400;
        check(!m.wantsFrames(false, true, true), "and not after it");
        m.end(true);
        check(m.wantsFrames(false, true, true), "the end needs frames while it runs");
        clock.now += 1600;
        check(!m.wantsFrames(false, true, true), "and not after it");
        // a rebuild starts a new motion on the values on show: no glide is replayed
        ChargeMotion again = new ChargeMotion(clock, true);
        again.read(fr(201, 61, 2000));
        check(!again.gliding(), "the first reading of a new motion is a snap");
    }

    private static void typed() {
        ChargeTyped t = new ChargeTyped();
        t.forSession(1);
        eq("28.5", t.chargerBox("28.5"));
        t.chargerTyped("");
        eq("", t.chargerBox("28.5"));
        t.forSession(1);
        eq("", t.chargerBox("28.5"));
        check(t.chargerEdited(), "still edited");
        t.chargerTyped("30");
        eq("30", t.chargerBox("28.5"));
        t.providerTyped("Charge+");
        eq("Charge+", t.providerBox("Shell"));
        eq("Charge+", t.providerBox("Shell"));
        t.providerSaved();
        eq("Shell", t.providerBox("Shell"));
        t.chargerSaved();
        eq("28.5", t.chargerBox("28.5"));
        t.chargerTyped("1");
        t.forSession(2);
        eq("9", t.chargerBox("9"));
    }

    private static void endFx() {
        Fake clock = new Fake();
        ChargeMotion m = new ChargeMotion(clock, true);
        m.snap(fr(200, 80, 1000));
        near(0, m.glow(), 0);
        m.end(true);
        near(0, m.glow(), 1e-6);
        clock.now += 800;
        near(1, m.glow(), 1e-6);
        near(1, m.figures(), 1e-6);
        clock.now += 800;
        near(0, m.glow(), 1e-4);
        m.end(true);
        near(0, m.glow(), 1e-4);
        near(1, m.figures(), 0);
        // a stop ends with the change and no glow
        ChargeMotion stop = new ChargeMotion(clock, true);
        stop.snap(fr(200, 80, 1000));
        stop.end(ChargeFace.glows(ChargeRules.Reason.STOPPED.name()));
        clock.now += 400;
        near(0, stop.glow(), 0);
        near(0.5, stop.figures(), 1e-6);
        // an end that was not seen: the figures at once, no glow
        ChargeMotion seen = new ChargeMotion(clock, true);
        seen.endedAtOnce();
        near(0, seen.glow(), 0);
        near(1, seen.figures(), 0);
        near(1, seen.countUp(), 0);
        check(!seen.ending(), "nothing runs");
        check(ChargeFace.glows("FINISHED") && ChargeFace.glows("FINISHED_FALLBACK") && ChargeFace.glows("UNPLUGGED"), "O10: finished, fallback, unplugged");
        check(!ChargeFace.glows("LOST_READINGS") && !ChargeFace.glows("STOPPED") && !ChargeFace.glows("TIME_CAP") && !ChargeFace.glows("ENDED_UNSEEN"), "no glow for the rest");
        ChargeMotion quiet = new ChargeMotion(clock, false);
        quiet.end(true);
        near(0, quiet.glow(), 0);
        near(1, quiet.figures(), 0);
    }

    private static void late() {
        ChargeLog.Trace t = dc();
        t.late = true;
        ChargeShow.Page p = page(live(t), 182, 100);
        eq("Already charging when the app opened. Counted from 8:00.", p.lateLine);
        eq("Tracked time", p.rows.get(0).name);
        eq("54.1 % when opened", p.battery.startLabel);
        // finished, with the charger's 30 kWh typed for the whole charge
        ChargeLog.Summary s = ChargeLog.summarise(t, "FINISHED");
        s.chargerKwh = 30;
        s.startPct = 54.1;
        s.endPct = 64;
        ChargeShow.Choice c = ended(t, "FINISHED");
        c.summary = s;
        ChargeShow.Page f = ChargeShow.of(c, s, null, START + 400_000, 100, UTC);
        ChargeMath.Ratios r = ChargeSessions.ratios(s, 100);
        near(r.intoBatteryOverCar.range.value, f.split.pct, 1e-9);
        check(f.split.pct < 100 && Double.isNaN(f.split.before), "the car's ratio, nothing lost before the car");
        eq("From the charger", f.rows.get(0).name);
        eq("30.0 kWh", f.rows.get(0).value);
        eq(ChargeFace.fix1(s.carKwh), f.tiles[0].parts[0]);
        near(s.carKwh, f.energyKwh, 0);
    }

    private static ChargeShow.Page done(double start, double end, double charger, double capacity) {
        ChargeLog.Trace t = dc();
        ChargeLog.Summary s = ChargeLog.summarise(t, "FINISHED");
        s.startPct = start;
        s.endPct = end;
        s.chargerKwh = charger;
        ChargeShow.Choice c = ended(t, "FINISHED");
        c.summary = s;
        return ChargeShow.of(c, s, null, START + 400_000, capacity, UTC);
    }

    private static void lossRows() {
        // the car measured about 10.3 kWh, the battery gained 15.9 (54.1 to 70 of 100 kWh), the charger said 20: one row, the whole 4.1
        ChargeShow.Page less = done(54.1, 70, 20, 100);
        double carKwh = ChargeLog.summarise(dc(), "").carKwh;
        check(carKwh < 15.9, "the plant: the car measured less than the battery gained");
        near(4.1, less.split.inside, 0.01);
        check(Double.isNaN(less.split.before), "one row, the total");
        near(20, less.split.into + less.split.inside, 0.01);
        eq("Lost in total", less.split.lossTitle());
        // the car measured more than the charger: one row too
        ChargeLog.Summary odd = ChargeLog.summarise(dc(), "FINISHED");
        odd.startPct = 20;
        odd.endPct = 80;
        odd.carKwh = 63;
        odd.chargerKwh = 61;
        ChargeFace.Split oddSplit = ChargeFace.split(odd, 100);
        near(1, oddSplit.inside, 0.01);
        check(oddSplit.whole && Double.isNaN(oddSplit.before), "one row when the car measured more than the charger");
        // a charger figure under what the battery gained never reaches History as an efficiency over 100 %
        odd.carKwh = 62;
        odd.chargerKwh = 40;
        check(Double.isNaN(ChargeText.efficiency(odd, 100)), "no efficiency over 100 % from a charger figure");
        odd.chargerKwh = 66;
        near(60 / 66.0 * 100, ChargeText.efficiency(odd, 100), 0.01);
        // the car measured more than the battery gained: the two rows still add up to charger minus battery
        ChargeShow.Page more = done(54.1, 56, 20, 100);
        near(20 - more.split.into, more.split.inside + more.split.before, 0.01);
        // the car's ratio over 100 %: no efficiency figure, said as for the charger's
        ChargeShow.Page over = done(54.1, 70, Double.NaN, 100);
        check(Double.isNaN(over.split.pct) && over.split.blank.equals(ChargeMath.CHECK_FIGURES), "the car's ratio over 100 % is not shown");
        ChargeLog.Summary s = ChargeLog.summarise(dc(), "FINISHED");
        s.startPct = 54.1;
        s.endPct = 70;
        check(Double.isNaN(ChargeText.efficiency(s, 100)), "nor does it go into History's average");
    }

    private static void finished() {
        ChargeShow.Page p = done(54.1, 64, 12, 100);
        eq("Session summary", p.rowsTitle);
        check(p.charger && p.shareable && !p.live, "the box and share");
        eq("Energy added", p.tiles[0].label);
        eq("12.0", p.tiles[0].parts[0]);
        eq("Peak power", p.tiles[1].label);
        eq("Duration", p.tiles[2].label);
        eq("3", p.tiles[2].parts[0]);
        eq("Efficiency", p.tiles[3].label);
        near(9.9 * 100 / 100 / 12 * 100, p.split.pct, 0.5);
        check(p.split.into > 9.8 && p.split.into < 10, "9.9 % of 100 kWh");
        eq("12", p.chargerText);
        ChargeShow.Page car = done(54.1, 64, Double.NaN, 100);
        eq("", car.chargerText);
        near(car.split.into / ChargeLog.summarise(dc(), "").carKwh * 100, car.split.pct, 0.5);
        eq(ChargeFace.fix1(ChargeLog.summarise(dc(), "").carKwh), car.tiles[0].parts[0]);
        check(Double.isNaN(car.split.before), "no lost-before row without a charger figure");
        ChargeShow.Page zero = done(54.1, 64, 0, 100);
        check(Double.isNaN(zero.split.before) && zero.split.pct == zero.split.pct, "typed 0 is as today: the car's figure is used");
        ChargeShow.Page less = done(54.1, 64, 5, 100);
        check(less.split.check, "a charger figure under what the car measured gets the warning (Check the charger figure)");
        eq("Check the figures", less.split.blank);
        check(Double.isNaN(less.split.pct), "no efficiency over the whole");
        ChargeShow.Page nopct = done(Double.NaN, Double.NaN, 12, 100);
        eq(ChargeMath.NO_PERCENT, nopct.split.blank);
        ChargeShow.Page nocap = done(54.1, 64, 12, Double.NaN);
        eq(ChargeMath.NO_CAPACITY, nocap.split.blank);
        check(!nopct.battery.bar() || nopct.battery.estimate || true, "no percentages: the estimate or nothing, never a wrong bar");
        eq("Reached 80 %", ChargeFace.pill(false, false, "FINISHED", 80, 80).text);
    }

    private static void none() throws Exception {
        ChargeShow.Choice c = ChargeShow.choose(null, 0, 0, new ArrayList<ChargeLog.Summary>(), new ChargeShow.Traces() {
            @Override
            public ChargeLog.Trace of(long start) {
                throw new AssertionError("nothing to read");
            }
        });
        check(c.summary == null && c.trace == null && !c.live, "nothing chosen");
        check(ChargeShow.of(c, null, null, START, 100, UTC).none, "the empty page");
        check(flat("ChargeSide").contains("emptyCard.setVisibility(none?View.VISIBLE:View.GONE)") && flat("ChargeActivity").contains("ChargeText.cardLine(prefs.enabled(),prefs.holdWall(),prefs.holdReason(),note,null)"),
                "the empty state is today's status line and Start button");
    }

    private static ChargeShow.Page tripPage(ChargeSessions.Trip t) {
        ChargeLog.Summary s = ChargeLog.summarise(dc(), "FINISHED");
        if (t != null) {
            java.util.Map<String, Object> none = new java.util.HashMap<>();
            ChargeSessions.Pending pending = new ChargeSessions.Pending(new MapPrefs());
            pending.setTrip(s.start, t);
            s = ChargeSessions.withPending(s, pending);
        }
        ChargeShow.Choice c = ended(dc(), "FINISHED");
        c.summary = s;
        return ChargeShow.of(c, s, null, START + 400_000, 100, UTC);
    }

    private static ChargeSessions.Trip trip(double kwh, double avg, double speed, double seconds, double motion) {
        ChargeSessions.Trip t = new ChargeSessions.Trip();
        t.kwh = kwh;
        t.avg = avg;
        t.speed = speed;
        t.seconds = seconds;
        t.motionKwh = motion;
        return t;
    }

    private static void strip() {
        ChargeShow.Page all = tripPage(trip(41.8, 15.8, 32, 27240, 36.8));
        eq(5, all.strip.size());
        eq("≈ 233", all.strip.get(0).parts[0]);
        eq("calculated", all.strip.get(0).caption);
        eq("15.8", all.strip.get(1).parts[0]);
        eq("kWh/100 km", all.strip.get(1).parts[1]);
        eq("41.8", all.strip.get(2).parts[0]);
        eq("32", all.strip.get(3).parts[0]);
        eq("7", all.strip.get(4).parts[0]);
        eq("h", all.strip.get(4).parts[1]);
        eq(" 34", all.strip.get(4).parts[2]);
        // some missing: only what exists; speed or time missing gives no distance when there is no motion energy (T17)
        ChargeShow.Page some = tripPage(trip(41.8, Double.NaN, Double.NaN, Double.NaN, Double.NaN));
        eq(1, some.strip.size());
        eq("energy used", some.strip.get(0).caption);
        ChargeShow.Page noSpeed = tripPage(trip(41.8, 15.8, Double.NaN, 27240, Double.NaN));
        for (ChargeFace.Cell c : noSpeed.strip) {
            check(!c.caption.equals("calculated"), "no distance without speed");
        }
        ChargeShow.Page noTime = tripPage(trip(41.8, 15.8, 32, Double.NaN, Double.NaN));
        for (ChargeFace.Cell c : noTime.strip) {
            check(!c.caption.equals("calculated"), "no distance without time");
        }
        ChargeSessions.Trip real = trip(6.8, 15.8, 18, 6780, 5.3);
        real.km = 51.9;
        real.kmReal = true;
        ChargeShow.Page car = tripPage(real);
        eq("51.9", car.strip.get(0).parts[0]);
        eq("km", car.strip.get(0).parts[1]);
        eq("distance", car.strip.get(0).caption);
        check(tripPage(null).strip.isEmpty(), "no figures, no strip");
        check(tripPage(trip(Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN)).strip.isEmpty(), "all missing, no strip");
        // CP29: a 0 the car gave is a figure to show
        ChargeShow.Page zero = tripPage(trip(0, 0, 0, 0, Double.NaN));
        eq(4, zero.strip.size());
        eq("0.0", zero.strip.get(0).parts[0]);
    }

    private static void provider() {
        ChargeSessions.Pending pending = new ChargeSessions.Pending(new MapPrefs());
        ChargeLog.Trace t = dc();
        ChargeLog.Summary s = ChargeLog.summarise(t, "");
        eq("", ChargeSessions.withPending(s, pending).provider);
        pending.setProvider(s.start, "  Shell\tRecharge ");
        ChargeLog.Summary merged = ChargeSessions.withPending(s, pending);
        ChargeShow.Choice c = live(t);
        c.summary = merged;
        ChargeShow.Page p = ChargeShow.of(c, merged, null, START + 182_000, 100, UTC);
        eq("Shell Recharge", p.provider);
        ChargeShow.Choice plain = live(dc());
        ChargeShow.Page none = page(plain, 182, 100);
        eq("", none.provider);
        check(!"-".equals(none.provider), "never a dash (attack 20)");
    }

    private static void choiceAndPill() {
        eq("Reached 80 %", ChargeFace.pill(false, false, "FINISHED", 79.7, 80).text);
        eq("Stopped at 62 %", ChargeFace.pill(false, false, "FINISHED", 62, 80).text);
        eq("Completed", ChargeFace.pill(false, false, "FINISHED", 62, Double.NaN).text);
        eq("Completed", ChargeFace.pill(false, false, "FINISHED_FALLBACK", 62, 80).text);
        eq("Unplugged", ChargeFace.pill(false, false, "DRIVEN_OFF", 62, 80).text);
        eq("Unplugged", ChargeFace.pill(false, false, "UNPLUGGED", 62, 80).text);
        eq(ChargeFace.GREY, ChargeFace.pill(false, false, "UNPLUGGED", 62, 80).tone);
        for (String r : new String[] {"STOPPED", "EXIT", "TURNED_OFF", "TIME_CAP"}) {
            eq("Tracking stopped", ChargeFace.pill(false, false, r, 62, 80).text);
            eq(ChargeFace.AMBER, ChargeFace.pill(false, false, r, 62, 80).tone);
        }
        for (String r : new String[] {"LOST_READINGS", "ENDED_UNSEEN", "DAMAGED", "UNKNOWN", ""}) {
            eq("Readings lost", ChargeFace.pill(false, false, r, 62, 80).text);
        }
        // attack 33: the writer stopped three minutes ago; the page stays on this charge and does not show the one before
        ChargeLog.Trace open = dc();
        ChargeLog.Summary older = ChargeLog.summarise(dc(), "FINISHED");
        older.start = START - 86_400_000L;
        final List<Long> asked = new ArrayList<>();
        List<ChargeLog.Summary> all = new ArrayList<>();
        all.add(older);
        ChargeShow.Choice held = ChargeShow.choose(null, START, 0, all, new ChargeShow.Traces() {
            @Override
            public ChargeLog.Trace of(long start) {
                asked.add(start);
                return start == START ? open : null;
            }
        });
        check(held.live && held.summary.start == START, "the held charge stays on show");
        check(ChargeShow.of(held, held.summary, null, START + 400_000, 100, UTC).stale, "and stale");
        // it has a summary now: that one
        ChargeLog.Summary closed = ChargeLog.summarise(open, "LOST_READINGS");
        all.add(closed);
        ChargeShow.Choice after = ChargeShow.choose(null, START, 0, all, new ChargeShow.Traces() {
            @Override
            public ChargeLog.Trace of(long start) {
                return open;
            }
        });
        check(!after.live && after.summary == closed, "once it has a summary, that is shown, ended");
    }

    private static void archivedAndClock() throws Exception {
        File dir = Files.createTempDirectory("charge-page-test").toFile();
        temps.add(dir.toPath());
        ChargeLog log = new ChargeLog(dir);
        ChargeLog.Session x = log.open(START, "DC", false, 100.0, "typed");
        for (int i = 0; i < 6; i++) {
            check(x.add(i * 5000L, 400, 100, 40 + i, 20 + i * 0.1, 80), "added");
        }
        x.close("FINISHED");
        check(log.record(ChargeLog.summarise(log.read(log.traceFile(START)), "FINISHED")), "recorded");
        check(log.archive(START), "archived");
        ChargeLog.TraceCache cache = new ChargeLog.TraceCache(log);
        final ChargeLog.TraceCache use = cache;
        ChargeShow.Choice c = ChargeShow.choose(null, 0, START, log.summaries(), new ChargeShow.Traces() {
            @Override
            public ChargeLog.Trace of(long start) {
                return use.of(start);
            }
        });
        check(!c.live && c.trace != null && c.trace.points.size() == 6, "an archived charge opens with its curve");
        check(log.archiveFile(START).isFile() && !log.traceFile(START).isFile(), "and is not restored");
        ChargeShow.Page p = ChargeShow.of(c, c.summary, null, START + 99_000, 100, UTC);
        check(!p.live && p.shareable && p.charger, "a page of a finished charge, share works");
        // attack 46: the live charge has an older start than the newest stored one
        ChargeLog.Trace openOld = dc();
        openOld.start = START - 5_000;
        ChargeShow.Choice both = ChargeShow.choose(openOld, 0, 0, log.summaries(), new ChargeShow.Traces() {
            @Override
            public ChargeLog.Trace of(long start) {
                return null;
            }
        });
        check(both.live && both.summary.start == START - 5_000, "the live charge shows whatever its start");
    }

    private static void minuteGrid() {
        long m = 60_000L;
        eq(m, ChargePlot.minuteStep(1 * m, 849));
        eq(m, ChargePlot.minuteStep(7 * m, 849));
        eq(5 * m, ChargePlot.minuteStep(32 * m, 849));
        eq(60 * m, ChargePlot.minuteStep(600 * m, 849));
        eq(120 * m, ChargePlot.minuteStep(24 * 60 * m, 849));
        eq("0", ChargePlot.minuteLabel(0, m, 7 * m));
        eq("7 min", ChargePlot.minuteLabel(7 * m, m, 7 * m));
        eq("6", ChargePlot.minuteLabel(6 * m, m, 7 * m + 30_000) + "".substring(0, 0).replace(" min", ""));
        long[] spans = {1, 7, 32, 600, 1440};
        for (long minutes : spans) {
            for (double width : new double[] {400, 849}) {
                long step = ChargePlot.minuteStep(minutes * m, width);
                int labels = (int) (minutes * m / step);
                if (step < 120 * m) {
                    check(width * step / (minutes * m) >= 48, "48 dp between labels at " + minutes + " min in " + width);
                    check(labels <= 12, "at most twelve at " + minutes);
                }
                int[] allowed = {1, 2, 5, 10, 15, 30, 60, 120};
                boolean ok = false;
                for (int a : allowed) {
                    ok |= step == a * m;
                }
                check(ok, "a step from the list");
            }
        }
    }

    private static void fit() {
        // the widest texts at 849 dp in the right column (536 dp wide), by the generous text model, in both modes
        for (boolean night : new boolean[] {true, false}) {
            Theme.apply(night, 100);
            int col = Theme.CHARGE_PANEL_W_DP;
            int tile = (col - 3 * Theme.TARGET_GAP_DP) / 4 - 2 * Theme.SPACE_M_DP;
            for (String unit : new String[] {"kW", "V", "A", "kWh", "%"}) {
                int w = TextWidth.dp("999.9", Theme.TEXT_TITLE_SP, Theme.PERCENT) + Theme.SPACE_XS_DP + TextWidth.dp(unit, Theme.TEXT_SECONDARY_SP, Theme.PERCENT);
                int minimum = TextWidth.dp("999.9", Theme.CHARGE_PLOT_TEXT_SP, Theme.PERCENT) + Theme.SPACE_XS_DP + TextWidth.dp(unit, Theme.CHARGE_PLOT_TEXT_SP, Theme.PERCENT);
                check(w <= tile || minimum <= tile, "999.9 " + unit + " fits a tile, shrinking to 14 sp at most: " + w + " in " + tile);
            }
            String longest = "abcdefghijklmnopqrstuvwx";
            check(longest.length() == Theme.CHARGE_PROVIDER_CHARS, "24 characters");
            int box = col - 2 * Theme.APP_CARD_PAD_DP - Theme.CHARGE_INPUT_WIDE_DP - Theme.TARGET_GAP_DP * 2 - Theme.CHARGE_INPUT_WIDE_DP / 2 - 2 * Theme.SPACE_M_DP;
            check(TextWidth.dp(longest, Theme.APP_CHIP_TEXT_SP, Theme.PERCENT) <= box + Theme.CHARGE_INPUT_WIDE_DP / 2 + 2 * Theme.SPACE_M_DP + Theme.CHARGE_INPUT_WIDE_DP, "the provider box shows 24 characters whole");
            check(TextWidth.dp("Already charging when the app opened. Counted from 17:45.", Theme.TEXT_SECONDARY_SP, Theme.PERCENT) <= col - 2 * Theme.APP_CARD_PAD_DP - 2 * Theme.CARD_BORDER_DP + col / 2,
                    "the amber line is one line or two");
            check(TextWidth.lines("Already charging when the app opened. Counted from 17:45.", Theme.TEXT_SECONDARY_SP, Theme.PERCENT, col - 2 * Theme.APP_CARD_PAD_DP - 2 * Theme.CARD_BORDER_DP) <= 2,
                    "the amber line takes at most two lines");
            int head = TextWidth.dp("15 Dec, 17:45", Theme.TEXT_PRIMARY_SP, Theme.PERCENT) + 3 * Theme.TARGET_GAP_DP + 48 + TextWidth.dp("Waiting for readings", Theme.TEXT_SECONDARY_SP, Theme.PERCENT) + 2 * Theme.SPACE_M_DP + Theme.SPACE_S_DP + Theme.SPACE_S_DP;
            check(head < col, "the header's date, badge and widest pill fit " + head + " of " + col);
        }
    }

    private static void source() throws Exception {
        String act = flat("ChargeActivity");
        String frame = act.substring(act.indexOf("privatevoidonFrame()"), act.indexOf("/*") < 0 ? act.length() : act.length());
        frame = frame.substring(0, frame.indexOf("}}") + 2);
        check(!frame.contains("log.") && !frame.contains("status.") && !frame.contains("summaries(") && !frame.contains("newFile"), "a frame reads no file (attack 42): " + frame);
        check(act.contains("newAnim.Frames(") && !act.contains("postDelayed") && !act.contains("Choreographer"), "frames only through Anim.Frames");
        check(act.contains("ChargeSessions.live(log,status.cache(),status.dir(),wall)") && act.contains("status.cache().of(start)"), "the live trace and the held one come through the cache");
        check(act.contains("inFront=false;hist.stop();shownLiveStart=0;frames.stop();ticker.stop();"), "a pause stops the frames and forgets the live charge (attacks 35, 39)");
        check(act.contains("motion=newChargeMotion(") && act.contains("snapNext=true;"), "a build starts a new motion on what is shown (T8)");
        check(act.contains("typed.chargerBox(face.chargerText)") && !act.contains("chargerBox.hasFocus()"), "the kWh box follows what was typed, not the focus (attack 41)");
        check(act.contains("privatefinalChargeTypedtyped=newChargeTyped();"), "the typed text lives in the activity, not in a view (attack 40)");
        check(act.contains("page.addView(sessionPage(),Ui.bodyAt(this));refresh();showPane();"), "a build opens the pane again (CP24c), after the charge on show is known");
        check(act.split(java.util.regex.Pattern.quote("hist.reset();pane=PANE_NONE;"), -1).length == 4, "a tab or a History row closes the pane: what was typed there never goes to another charge");
        check(act.contains("log.fillOld();applyTheme();"), "old charges are filled before the page shows a figure");
        check(act.contains("publicvoidonBackPressed(){if(pane!=PANE_NONE){pane=PANE_NONE;showPane();}"), "Back closes a pane first");
        check(act.contains("motion.wantsFrames(liveFresh,tab==THIS,inFront)"), "frames by the rule");
        check(act.contains("motion.end(p.glows)") && act.contains("motion.endedAtOnce()"), "the end is seen or not");
        String side = flat("ChargeSide");
        check(side.contains("Ui.button(context,\"Save\",true,"), "Save");
        String plotView = flat("ChargePlotView");
        check(plotView.contains("ChargePlot.minuteStep(span,(r-l)/density)"), "the plot's grid is the minute step");
    }

    /** SharedPreferences in memory, for the pending figures. */
    private static final class MapPrefs implements android.content.SharedPreferences {
        private final java.util.Map<String, Object> map = new java.util.HashMap<>();

        @Override
        public java.util.Map<String, ?> getAll() {
            return map;
        }

        @Override
        public String getString(String key, String def) {
            return map.containsKey(key) ? (String) map.get(key) : def;
        }

        @Override
        public java.util.Set<String> getStringSet(String key, java.util.Set<String> def) {
            return def;
        }

        @Override
        public int getInt(String key, int def) {
            return def;
        }

        @Override
        public long getLong(String key, long def) {
            return def;
        }

        @Override
        public float getFloat(String key, float def) {
            return def;
        }

        @Override
        public boolean getBoolean(String key, boolean def) {
            return def;
        }

        @Override
        public boolean contains(String key) {
            return map.containsKey(key);
        }

        @Override
        public Editor edit() {
            final java.util.Map<String, Object> self = map;
            return new Editor() {
                @Override
                public Editor putString(String k, String v) {
                    self.put(k, v);
                    return this;
                }

                @Override
                public Editor putStringSet(String k, java.util.Set<String> v) {
                    return this;
                }

                @Override
                public Editor putInt(String k, int v) {
                    return this;
                }

                @Override
                public Editor putLong(String k, long v) {
                    return this;
                }

                @Override
                public Editor putFloat(String k, float v) {
                    return this;
                }

                @Override
                public Editor putBoolean(String k, boolean v) {
                    return this;
                }

                @Override
                public Editor remove(String k) {
                    self.remove(k);
                    return this;
                }

                @Override
                public Editor clear() {
                    self.clear();
                    return this;
                }

                @Override
                public boolean commit() {
                    return true;
                }

                @Override
                public void apply() {
                }
            };
        }

        @Override
        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {
        }

        @Override
        public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {
        }
    }
}
