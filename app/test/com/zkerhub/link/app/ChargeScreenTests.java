package com.zkerhub.link.app;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plain-JVM tests for the charging screens (charge-tracker E4; designer-02 rows T34-T43, T40, T42, T43, T46, T47; refuter-03 rows X14, X15; C4, C5, C7,
 * C9). The pure parts run: the plot's scaling, the ratio and reason texts, the settings bounds, the typed figures saved into a summary, the About and
 * home lines, the registry and the hub's places. What needs a window is checked by reading the source; the fit rows only an emulator can show are named
 * in the builder report. Expected values are written out here, not read from the classes.
 */
public final class ChargeScreenTests {
    private static Path probe;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();
    private static final List<Path> temps = new ArrayList<>();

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
        run("E4 T38: the plot's axis tops, one column per pixel with min and max, a gap, one sample, zero, 17 280 samples", ChargeScreenTests::plot);
        run("E4 T39 T35: the plot's time ticks stay at most twelve whatever the length; a crosshair index stays inside the panel", ChargeScreenTests::ticksAndCrosshair);
        run("E4 T24-T28 T25 C9: a ratio's text is its number only when shown, the range alone when too short, the reason when blank", ChargeScreenTests::ratioText);
        run("E4 C7: every end reason has its words, the fallback is told apart, the figures are worded", ChargeScreenTests::reasonText);
        run("E4 C5 T42: the settings bounds: plug wait 0-30 min, plugged wait Off or 1-24 h, capacity 20-150 kWh in halves, the labels", ChargeScreenTests::bounds);
        run("E4 T43 X14: typed percentages and charger kWh are saved into the summary, refused with a note, kept pending for a live session", ChargeScreenTests::typed);
        run("E4 T29 T30: the ratios of a stored summary, today's capacity when the session has none, a late session with a typed start", ChargeScreenTests::summaryRatios);
        run("E4 T7 T40: the live trace is the newest open file that was written lately; the About and home lines come from the status record", ChargeScreenTests::liveAndLines);
        run("E4 C4 X15: the Charging card, one column for Gear tones, the places at four columns and below, the Charging tab", ChargeScreenTests::registry);
        run("E4 T46 X16 C13 C14: the manifest, the notification's Open and Stop, ChargeActivity calls the service only through start and stop", ChargeScreenTests::wiring);
        run("E4 T40 T41 C5: the Settings page, the About rows, the card and the page read their stores; no number or colour written in a screen", ChargeScreenTests::screens);
        run("settings-tidy B Z8 C1 C3: the Now line, the waits and the capacity slider show only while they apply, and hiding or switching stores nothing", ChargeScreenTests::tidySettings);
        run("settings-tidy B Z14 C7: the capacity slider is in halves, a stored value outside 20-150 shows clamped and is not written until moved", ChargeScreenTests::tidyCapacity);
        run("settings-tidy B Z13 C9 C10: This charge always shows the live charge, History still opens its session, the figures wait for a charge", ChargeScreenTests::tidyScreen);
        for (Path t : temps) {
            deleteTree(t.toFile());
        }
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " charge screen cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   charge screens " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL charge screens " + name + ": " + t);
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
        Path p = Files.createTempDirectory("charge-screen-test");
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

    private static String src(String cls) throws Exception {
        return new String(Files.readAllBytes(probe.resolve("src/com/zkerhub/link/app/" + cls + ".java")), StandardCharsets.UTF_8);
    }

    /** The source with comments and white space out, string literals kept. */
    private static String flat(String cls) throws Exception {
        Matcher m = Pattern.compile("\"(?:\\\\.|[^\"\\\\\n])*\"|'(?:\\\\.|[^'\\\\\n])*'|(?s:/\\*.*?\\*/)|//[^\n]*").matcher(src(cls));
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            char first = m.group().charAt(0);
            m.appendReplacement(out, Matcher.quoteReplacement(first == '"' || first == '\'' ? m.group() : ""));
        }
        m.appendTail(out);
        return out.toString().replaceAll("\\s+", "");
    }

    private static ChargeMath.Pt pt(long seconds, double v, double a, double kw) {
        return new ChargeMath.Pt(seconds * 1000, v, a, kw);
    }

    /* ------------------------------------------------------------------ the plot */

    private static void plot() {
        // axis tops: the next of 1, 2, 5 times a power of ten; nothing or zero is 1 so a flat line sits at 0
        near(10, ChargePlot.axisMax(7.1), 1e-9);
        near(20, ChargePlot.axisMax(10.5), 1e-9);
        near(50, ChargePlot.axisMax(33), 1e-9);
        near(5, ChargePlot.axisMax(5), 1e-9);
        near(500, ChargePlot.axisMax(246), 1e-9);
        near(1, ChargePlot.axisMax(0), 1e-9);
        near(1, ChargePlot.axisMax(Double.NaN), 1e-9);
        near(0.2, ChargePlot.axisMax(0.15), 1e-9);
        // columns: x = t * (width - 1) / span; each column keeps its min and max, so a spike is never lost
        List<ChargeMath.Pt> pts = new ArrayList<>();
        pts.add(pt(0, 246, 29, 7.0));
        pts.add(pt(5, 246, 29, 9.0));
        pts.add(pt(10, 246, 29, 1.0));
        pts.add(pt(100, 246, 29, 5.0));
        double[][] c = ChargePlot.columns(pts, ChargePlot.POWER, 100_000, 101);
        eq(2, c.length);
        eq(101, c[0].length);
        near(9.0, c[0][5], 1e-9);
        near(9.0, c[1][5], 1e-9);
        near(1.0, c[0][10], 1e-9);
        near(5.0, c[0][100], 1e-9);
        check(Double.isNaN(c[0][50]), "no data in a column is NaN, not 0");
        // two samples in one column: both bounds
        double[][] narrow = ChargePlot.columns(pts, ChargePlot.POWER, 100_000, 11);
        near(7.0, narrow[0][0], 1e-9);
        near(9.0, narrow[1][0], 1e-9);
        near(1.0, narrow[0][1], 1e-9);
        // volts and amps pick their own series; a missing value is skipped
        pts.add(pt(50, Double.NaN, Double.NaN, Double.NaN));
        double[][] volts = ChargePlot.columns(pts, ChargePlot.VOLTS, 100_000, 101);
        near(246, volts[1][10], 1e-9);
        check(Double.isNaN(volts[1][50]), "a NaN sample draws nothing");
        // one sample: its own column; a zero span puts it at the left edge
        List<ChargeMath.Pt> one = new ArrayList<>();
        one.add(pt(0, 246, 29, 7.1));
        double[][] single = ChargePlot.columns(one, ChargePlot.POWER, 0, 50);
        near(7.1, single[1][0], 1e-9);
        check(Double.isNaN(single[1][1]), "one sample fills one column");
        // all zero: the top is 1 and the line is flat at 0
        List<ChargeMath.Pt> zero = new ArrayList<>();
        zero.add(pt(0, 0, 0, 0));
        zero.add(pt(60, 0, 0, 0));
        double[][] flat = ChargePlot.columns(zero, ChargePlot.POWER, 60_000, 30);
        near(0, flat[1][0], 1e-9);
        near(0, flat[1][29], 1e-9);
        near(1, ChargePlot.axisMax(ChargePlot.top(zero, ChargePlot.POWER)), 1e-9);
        // a gap is a step longer than the energy's 15 s; its bounds are the two samples
        List<ChargeMath.Pt> gapped = new ArrayList<>();
        gapped.add(pt(0, 246, 29, 7));
        gapped.add(pt(5, 246, 29, 7));
        gapped.add(pt(605, 246, 29, 7));
        gapped.add(pt(610, 246, 29, 7));
        long[][] gaps = ChargePlot.gaps(gapped);
        eq(1, gaps.length);
        eq(5_000L, gaps[0][0]);
        eq(605_000L, gaps[0][1]);
        eq(0, ChargePlot.gaps(one).length);
        // 17 280 samples (24 h at 5 s) draw as one pair per pixel column of a 1000 px panel and keep the extremes
        List<ChargeMath.Pt> day = new ArrayList<>();
        for (int i = 0; i < 17_280; i++) {
            day.add(pt(i * 5L, 246, 29, i == 8_000 ? 11.0 : 7.0));
        }
        double[][] big = ChargePlot.columns(day, ChargePlot.POWER, 17_279L * 5_000, 1000);
        eq(1000, big[0].length);
        double most = 0;
        for (double v : big[1]) {
            most = Double.isNaN(v) ? most : Math.max(most, v);
        }
        near(11.0, most, 1e-9);
        near(7.0, big[0][0], 1e-9);
        // C20: the gridline labels are steps that divide the top exactly: tops 0.4, 1, 15, 7.4 and 0
        String[][] labelled = {{"0.4", "0,0.1,0.2,0.3,0.4,0.5"}, {"1", "0,0.2,0.4,0.6,0.8,1"}, {"15", "0,5,10,15,20"}, {"7.4", "0,2,4,6,8,10"}, {"0", "0,0.2,0.4,0.6,0.8,1"}};
        for (String[] l : labelled) {
            double top = ChargePlot.axisMax(Double.parseDouble(l[0]));
            int n = ChargePlot.divisions(top);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i <= n; i++) {
                out.append(i > 0 ? "," : "").append(ChargePlot.label(top * i / n));
            }
            eq(l[1], out.toString());
        }
        eq("0.05", ChargePlot.label(0.05));
        eq("12", ChargePlot.label(12.0));
        near(11.0, ChargePlot.top(day, ChargePlot.POWER), 1e-9);
        near(246.0, ChargePlot.top(day, ChargePlot.VOLTS), 1e-9);
    }

    private static void ticksAndCrosshair() throws Exception {
        // the minute grid (CP24b, attack 48): the smallest of 1, 2, 5, 10, 15, 30, 60, 120 minutes with at most twelve steps across and 48 dp between labels
        long min = 60_000L;
        eq(min, ChargePlot.minuteStep(min, 849));
        eq(min, ChargePlot.minuteStep(7 * min, 849));
        eq(5 * min, ChargePlot.minuteStep(60 * min, 849));
        eq(10 * min, ChargePlot.minuteStep(32 * min, 300));
        eq(60 * min, ChargePlot.minuteStep(10 * 60 * min, 849));
        eq(120 * min, ChargePlot.minuteStep(24 * 60 * min, 849));
        eq(120 * min, ChargePlot.minuteStep(48 * 60 * min, 849));
        eq(min, ChargePlot.minuteStep(0, 849));
        for (long minutes = 0; minutes <= 48 * 60; minutes++) {
            long step = ChargePlot.minuteStep(minutes * min, 849);
            check(step > 0 && minutes * min / step <= 12 || step == 120 * min, "at most twelve steps at " + minutes + " min");
        }
        // the crosshair: the nearest column to a touch, clamped to the panel
        eq(0, ChargePlot.column(-30, 400, 100));
        eq(99, ChargePlot.column(9999, 400, 100));
        eq(50, ChargePlot.column(200, 400, 100));
        eq(0, ChargePlot.column(5, 0, 100));
        // the offset a column stands for, so the readout names a time
        eq(0L, ChargePlot.offsetAt(0, 100, 99_000));
        eq(99_000L, ChargePlot.offsetAt(99, 100, 99_000));
        // the sample nearest an offset: the readout shows the line of that sample, and none inside a gap
        List<ChargeMath.Pt> pts = new ArrayList<>();
        pts.add(pt(0, 246, 29, 7));
        pts.add(pt(5, 246, 29, 8));
        pts.add(pt(605, 246, 29, 9));
        eq(0, ChargePlot.nearest(pts, 1_000));
        eq(1, ChargePlot.nearest(pts, 4_000));
        // multi-series toggle bitmask: any subset of Power, Voltage, Current and Battery % can be shown simultaneously
        int m = ChargePlot.MASK_POWER;
        check(ChargePlot.hasSeries(m, ChargePlot.POWER) && !ChargePlot.hasSeries(m, ChargePlot.VOLTS), "starts with power only");
        eq(ChargePlot.POWER, ChargePlot.primarySeries(m));
        eq(1, ChargePlot.seriesCount(m));
        m = ChargePlot.toggleMask(m, ChargePlot.VOLTS);
        m = ChargePlot.toggleMask(m, ChargePlot.AMPS);
        m = ChargePlot.toggleMask(m, ChargePlot.POWER);
        check(!ChargePlot.hasSeries(m, ChargePlot.POWER) && ChargePlot.hasSeries(m, ChargePlot.VOLTS) && ChargePlot.hasSeries(m, ChargePlot.AMPS), "voltage + current active together");
        eq(ChargePlot.VOLTS, ChargePlot.primarySeries(m));
        eq(2, ChargePlot.seriesCount(m));
        m = ChargePlot.toggleMask(m, ChargePlot.VOLTS);
        eq(ChargePlot.AMPS, ChargePlot.primarySeries(m));
        m = ChargePlot.toggleMask(m, ChargePlot.AMPS);
        m = ChargePlot.toggleMask(m, ChargePlot.PERCENT);
        eq(-1, ChargePlot.primarySeries(m));
        eq(1, ChargePlot.seriesCount(m));
        // battery % curve: energy-weighted from startPct to endPct, NaN when either end is missing
        double[] missingPct = ChargePlot.percentCurve(pts, 605_000, 11, 20, Double.NaN);
        check(Double.isNaN(missingPct[0]) && Double.isNaN(missingPct[10]), "missing end % yields NaN curve");
        List<ChargeMath.Pt> taper = new ArrayList<>();
        taper.add(pt(0, 400, 100, 40));
        taper.add(pt(10, 400, 100, 40));
        taper.add(pt(20, 400, 25, 10));
        double[] pct = ChargePlot.percentCurve(taper, 20_000, 11, 20, 80);
        near(20.0, pct[0], 1e-6);
        near(80.0, pct[10], 1e-6);
        check(pct[5] > 50.0, "higher kW in first half puts midpoint battery % above linear 50 %");
        // estimated battery charged % when Start/End % are not typed yet
        near(15.0, ChargePlot.chargedPct(15.0, 100.0), 1e-6);
        near(20.0, ChargePlot.chargedPct(15.0, 75.0), 1e-6);
        check(Double.isNaN(ChargePlot.chargedPct(0, 100.0)), "zero kWh yields NaN chargedPct");
        List<ChargeMath.Pt> hour10kw = new ArrayList<>();
        hour10kw.add(pt(0, 400, 25, 10));
        hour10kw.add(pt(5, 400, 25, 10));
        double[] est = ChargePlot.chargedPercentCurve(hour10kw, 5_000, 6, Double.NaN, Double.NaN, 100.0);
        near(0.0, est[0], 1e-6);
        check(est[5] > est[0], "cumulative charged % rises over time even without typed Start/End %");
        double[] estFrom30 = ChargePlot.chargedPercentCurve(hour10kw, 5_000, 6, 30.0, Double.NaN, 100.0);
        near(30.0, estFrom30[0], 1e-6);
        check(estFrom30[5] > 30.0, "with typed Start % only, curve starts from Start % and rises");
        // real car-reported 0.1 % SoC samples and target limit take priority over estimated curve
        List<ChargeMath.Pt> liveSocPts = new ArrayList<>();
        liveSocPts.add(new ChargeMath.Pt(0, 709.7, 166.8, 118.3, 51.8, 88.0));
        liveSocPts.add(new ChargeMath.Pt(5_000, 710.0, 167.0, 118.6, 51.9, 88.0));
        check(ChargePlot.hasRecordedSoc(liveSocPts), "detects recorded car SoC");
        near(51.9, ChargePlot.latestSoc(liveSocPts), 1e-6);
        near(88.0, ChargePlot.latestTargetSoc(liveSocPts), 1e-6);
        double[] realCurve = ChargePlot.chargedPercentCurve(liveSocPts, 5_000, 6, Double.NaN, Double.NaN, 100.0);
        near(51.8, realCurve[0], 1e-6);
        near(51.9, realCurve[5], 1e-6);
        // shareable single-QR charging infographic payload & pure-Java ISO 18004 QR matrix
        ChargeLog.Summary shareSum = new ChargeLog.Summary();
        shareSum.start = 1_796_963_069_000L;
        shareSum.durationMs = 25 * 60_000L;
        shareSum.plug = "DC";
        shareSum.carKwh = 58.6;
        shareSum.chargerKwh = 62.4;
        shareSum.startPct = 22.4;
        shareSum.endPct = 80.0;
        List<ChargeMath.Pt> sharePts = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            sharePts.add(new ChargeMath.Pt(i * 25_000L, 700 + i, 180 - i, 120 - i * 0.8, 22.4 + i * 0.96, 80.0));
        }
        String shareBase = "https://zkerhub.github.io/zker-hub-link/charge-card/";
        String shareUrl = ChargeShare.url(shareBase, shareSum, sharePts, 100.0, Theme.CHARGE_SHARE_POINTS);
        check(shareUrl.startsWith(shareBase + "#v1="), "share URL uses hash fragment");
        // The committed address is the GitHub Pages card, so every build has Share; an empty value still turns it off
        String committed = new String(Files.readAllBytes(probe.resolve("res/raw/charge_share_url.txt")), StandardCharsets.UTF_8).trim();
        eq("https://tcmean.github.io/zker-hub-link/charge-card/", committed);
        check(ChargeShare.available(committed), "committed Share address turns Share on");
        check(ChargeShare.available(shareBase) && !ChargeShare.available("") && !ChargeShare.available("  \n") && !ChargeShare.available(null),
                "Share needs a base URL");
        check(shareUrl.length() < 400, "compact single-QR URL length: " + shareUrl.length());
        QrMatrix qr = QrMatrix.encode(shareUrl);
        check(qr.size >= 21 && qr.size <= 77, "fits in a fast-scanning QR version (size " + qr.size + ")");
        check(qr.get(0, 0) && qr.get(6, 0) && qr.get(0, 6) && qr.get(3, 3), "top-left finder pattern intact");
        check(qr.get(qr.size - 1, 0) && qr.get(0, qr.size - 1), "top-right and bottom-left finder patterns intact");
        eq(-1, ChargePlot.nearest(pts, 300_000));
        eq(2, ChargePlot.nearest(pts, 604_000));
        eq(-1, ChargePlot.nearest(new ArrayList<ChargeMath.Pt>(), 0));
    }

    /* ------------------------------------------------------------------ the texts */

    private static void ratioText() {
        ChargeMath.Energy car = new ChargeMath.Energy(59.3, 57.7, 59.7, 0.98, false, 0.007, 1);
        ChargeMath.Ratios r = ChargeMath.ratios(car, 30, 83, 100, 60.8, false);
        eq("89.4 % (87.1 - 93.6)", ChargeText.ratio(r.intoBatteryOverCar));
        eq("87.2 % (85.5 - 88.9)", ChargeText.ratio(r.intoBatteryOverCharger));
        eq("97.5 % (94.8 - 98.3)", ChargeText.ratio(r.carOverCharger));
        // T25: a wide range shows no number, only the range and the reason
        ChargeMath.Energy small = new ChargeMath.Energy(9.0, 8.5, 9.5, 1, false, 0.007, 1);
        ChargeMath.Ratios shortRun = ChargeMath.ratios(small, 30, 38, 100, 9.5, false);
        String text = ChargeText.ratio(shortRun.intoBatteryOverCar);
        check(text.contains("Too short for a sure number") && !text.startsWith("8"), "range alone: " + text);
        check(text.contains(" - "), "the range is there: " + text);
        // blanks give their own reason, never a number (T24, T26, T27, T30)
        eq(ChargeMath.NO_CAPACITY, ChargeText.ratio(ChargeMath.ratios(car, 30, 83, Double.NaN, 60.8, false).intoBatteryOverCar));
        eq(ChargeMath.NO_GAIN, ChargeText.ratio(ChargeMath.ratios(car, 83, 30, 100, 60.8, false).intoBatteryOverCar));
        eq(ChargeMath.NO_CHARGER, ChargeText.ratio(ChargeMath.ratios(car, 30, 83, 100, Double.NaN, false).intoBatteryOverCharger));
        eq(ChargeMath.STARTED_LATE, ChargeText.ratio(ChargeMath.ratios(car, 30, 83, 100, 60.8, true).intoBatteryOverCar));
        check(ChargeText.ratio(null).equals("-"), "no ratio at all is a dash");
        // the loss and the charger warning
        eq("6.3 kWh", ChargeText.kwh(r.lossKwh));
        eq("Check the charger figure", ChargeText.CHECK_CHARGER);
    }

    private static void reasonText() {
        eq("Unplugged", ChargeText.reason("UNPLUGGED"));
        eq("Stopped by you", ChargeText.reason("STOPPED"));
        eq("Stopped by Exit", ChargeText.reason("EXIT"));
        eq("Turned off", ChargeText.reason("TURNED_OFF"));
        eq("Time cap", ChargeText.reason("TIME_CAP"));
        eq("Driven off", ChargeText.reason("DRIVEN_OFF"));
        eq("Lost readings", ChargeText.reason("LOST_READINGS"));
        eq("Ended unseen", ChargeText.reason(ChargeLog.ENDED_UNSEEN));
        eq("Damaged", ChargeText.reason(ChargeLog.DAMAGED));
        eq("Unknown", ChargeText.reason(ChargeLog.UNKNOWN));
        eq("Unknown", ChargeText.reason(null));
        // C7: the car's own signal and the fallback are told apart, and the fallback is flagged
        eq("Finished", ChargeText.reason("FINISHED"));
        check(ChargeText.reason("FINISHED").startsWith("Finished") && !ChargeText.reason("FINISHED").contains("fallback") && !ChargeText.reason("FINISHED").contains("car said so"), ChargeText.reason("FINISHED"));
        check(ChargeText.reason("FINISHED_FALLBACK").startsWith("Finished") && ChargeText.reason("FINISHED_FALLBACK").contains("fallback"), ChargeText.reason("FINISHED_FALLBACK"));
        check(ChargeText.fallback("FINISHED_FALLBACK") && !ChargeText.fallback("FINISHED") && !ChargeText.fallback(null), "only the fallback end is flagged");
        // every reason the rules can give has words of its own
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (ChargeRules.Reason r : ChargeRules.Reason.values()) {
            String words = ChargeText.reason(r.name());
            check(!words.equals("Unknown") && seen.add(words), r.name() + " has its own words: " + words);
        }
        // the time and the plot's readout (T39): a gap says "no readings", a missing value is a dash
        java.util.TimeZone utc = java.util.TimeZone.getTimeZone("UTC");
        eq("15 Jan 8:00", ChargeText.when(WALL, utc));
        eq("15 Jan 8:05", ChargeText.when(WALL + 300_000, utc));
        eq("1 h 30 min \u00b7 7.1 kW \u00b7 245 V \u00b7 29.1 A", ChargeText.sampleLine(90 * 60_000L, pt(5400, 245, 29.1, 7.1)));
        eq("0 min \u00b7 - kW \u00b7 - V \u00b7 29 A", ChargeText.sampleLine(0, pt(0, Double.NaN, 29, Double.NaN)));
        eq("2 h 0 min \u00b7 no readings", ChargeText.sampleLine(2 * 3_600_000L, null));
        eq("8 h 23 min", ChargeText.duration(8 * 3_600_000L + 23 * 60_000L + 40_000L));
        eq("0 min", ChargeText.duration(10_000));
        eq("59 min", ChargeText.duration(59 * 60_000L));
        eq("59.3 kWh", ChargeText.kwh(59.3));
        eq("-", ChargeText.kwh(Double.NaN));
        eq("83 %", ChargeText.pct(83));
        eq("-", ChargeText.pct(Double.NaN));
    }

    /* ------------------------------------------------------------------ the settings */

    private static void bounds() {
        // C5: the plug wait is Off (0) or 1 to 30 minutes
        eq(5L, ChargeText.stepWait(4, 1));
        eq(30L, ChargeText.stepWait(30, 1));
        eq(0L, ChargeText.stepWait(0, -1));
        eq(0L, ChargeText.stepWait(1, -1));
        eq(1L, ChargeText.stepWait(0, 1));
        eq(30L, ChargeText.stepWait(99, 1));
        eq("Off", ChargeText.waitLabel(0));
        eq("5 min", ChargeText.waitLabel(5));
        eq("30 min", ChargeText.waitLabel(30));
        // the wait while plugged is Off (0) or 1 to 24 hours
        eq(13L, ChargeText.stepPlug(12, 1));
        eq(24L, ChargeText.stepPlug(24, 1));
        eq(0L, ChargeText.stepPlug(1, -1));
        eq(0L, ChargeText.stepPlug(0, -1));
        eq(1L, ChargeText.stepPlug(0, 1));
        eq("Off", ChargeText.plugLabel(0));
        eq("12 h", ChargeText.plugLabel(12));
        // the capacity: 20.0 to 150.0 kWh in halves; the first tap starts at 100 (the owner's pack, not prefilled); NaN is "not set"
        near(100.5, ChargeText.stepCapacity(100, 1), 1e-9);
        near(150, ChargeText.stepCapacity(150, 1), 1e-9);
        near(20, ChargeText.stepCapacity(20, -1), 1e-9);
        near(20.0, ChargeText.stepCapacity(20.5, -1), 1e-9);
        near(100, ChargeText.stepCapacity(Double.NaN, 1), 1e-9);
        near(100, ChargeText.stepCapacity(Double.NaN, -1), 1e-9);
        near(150, ChargeText.stepCapacity(400, 1), 1e-9);
        eq("100.0 kWh", ChargeText.capacityLabel(100));
        eq("Not set", ChargeText.capacityLabel(Double.NaN));
        eq("20.5 kWh", ChargeText.capacityLabel(20.5));
        // the defaults of the stored settings are the ruled ones: on, 5 min, 12 h, no typed capacity
        ChargeStore.Prefs prefs = new ChargeStore.Prefs(new MemoryPrefs());
        check(prefs.enabled() && !prefs.capacityTyped(), "on by default, no typed capacity");
        eq(5L, prefs.waitMinutes());
        eq(12L, prefs.plugHours());
        prefs.setEnabled(false);
        prefs.setWaitMinutes(0);
        prefs.setPlugHours(24);
        prefs.setCapacity(100.5);
        prefs.setCapacityTyped(true);
        check(!prefs.enabled() && prefs.capacityTyped(), "stored");
        eq(0L, prefs.waitMinutes());
        eq(24L, prefs.plugHours());
        near(100.5, prefs.capacityKwh(), 1e-9);
        // a stored value outside the range is brought inside it when read, so a damaged file never starts a 99 h wait
        MemoryPrefs raw = new MemoryPrefs();
        raw.data.put(ChargeStore.Prefs.WAIT_MIN, 99);
        raw.data.put(ChargeStore.Prefs.PLUG_HOURS, 99);
        ChargeStore.Prefs wide = new ChargeStore.Prefs(raw);
        eq(30L, wide.waitMinutes());
        eq(24L, wide.plugHours());
    }

    /** A SharedPreferences in memory, so the stored settings run on the JVM. */
    static final class MemoryPrefs implements android.content.SharedPreferences {
        final Map<String, Object> data = new HashMap<>();

        @Override
        public Map<String, ?> getAll() {
            return data;
        }

        @Override
        public String getString(String key, String def) {
            return data.containsKey(key) ? (String) data.get(key) : def;
        }

        @Override
        public java.util.Set<String> getStringSet(String key, java.util.Set<String> def) {
            return def;
        }

        @Override
        public int getInt(String key, int def) {
            return data.containsKey(key) ? (Integer) data.get(key) : def;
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
            return data.containsKey(key) ? (Boolean) data.get(key) : def;
        }

        @Override
        public boolean contains(String key) {
            return data.containsKey(key);
        }

        @Override
        public Editor edit() {
            return new Editor() {
                @Override
                public Editor putString(String k, String v) {
                    data.put(k, v);
                    return this;
                }

                @Override
                public Editor putStringSet(String k, java.util.Set<String> v) {
                    return this;
                }

                @Override
                public Editor putInt(String k, int v) {
                    data.put(k, v);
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
                    data.put(k, v);
                    return this;
                }

                @Override
                public Editor remove(String k) {
                    data.remove(k);
                    return this;
                }

                @Override
                public Editor clear() {
                    data.clear();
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

    /* ------------------------------------------------------------------ typed figures and stored sessions */

    private static final long WALL = 1_800_000_000_000L;

    /** A closed session of the 8 h 23 min example, in a folder of its own. */
    private static ChargeLog logWith(Path dir, boolean late) {
        ChargeLog log = new ChargeLog(dir.toFile());
        ChargeLog.Session s = log.open(WALL, "AC", late, Double.NaN, "none");
        for (long t = 0; t <= 3600; t += 5) {
            s.add(t * 1000, 246.0, 29.0, 7.1);
        }
        s.close("FINISHED");
        ChargeLog.Trace t = log.read(log.traceFile(WALL));
        t.endMs = s.ageMs();
        log.record(ChargeLog.summarise(t, "FINISHED"));
        return log;
    }

    private static void typed() throws Exception {
        Path dir = temp();
        ChargeLog log = logWith(dir, false);
        ChargeLog.Summary s = log.summaries().get(0);
        check(Double.isNaN(s.startPct) && Double.isNaN(s.chargerKwh), "nothing typed yet");
        // saved: the three figures land in the stored summary and the index is written again
        eq("", ChargeSessions.apply(log, s, "30", "83", "60.8"));
        ChargeLog.Summary back = new ChargeLog(dir.toFile()).summaries().get(0);
        near(30, back.startPct, 1e-9);
        near(83, back.endPct, 1e-9);
        near(60.8, back.chargerKwh, 1e-9);
        eq(WALL, back.start);
        // the typed figures are cleared again by empty text
        eq("", ChargeSessions.apply(log, back, "", "", ""));
        check(Double.isNaN(new ChargeLog(dir.toFile()).summaries().get(0).chargerKwh), "cleared");
        // X14 / T43: bad text is refused with a note and nothing is saved
        String[][] bad = {{"-1", "50", "10"}, {"101", "50", "10"}, {"50.55", "60", "10"}, {"abc", "60", "10"}, {"30", "83", "1000"}, {"30", "83", "abc"},
            {"30", "83", "-1"}, {"30", "83", "1.2345"}};
        for (String[] b : bad) {
            ChargeLog.Summary one = new ChargeLog(dir.toFile()).summaries().get(0);
            String note = ChargeSessions.apply(log, one, b[0], b[1], b[2]);
            check(!note.isEmpty(), "refused with a note: " + String.join("|", b));
            ChargeLog.Summary kept = new ChargeLog(dir.toFile()).summaries().get(0);
            check(Double.isNaN(kept.startPct) && Double.isNaN(kept.endPct) && Double.isNaN(kept.chargerKwh), "nothing saved for " + String.join("|", b));
        }
        // 2- and 3-decimal charger kWh figures (e.g. 2.49, 2.495) are accepted and preserved verbatim
        eq("", ChargeSessions.apply(log, log.summaries().get(0), "30", "83", "2.49"));
        near(2.49, log.summaries().get(0).chargerKwh, 1e-9);
        eq("2.49", ChargeText.kwhInput(2.49));
        eq("2.495", ChargeText.kwhInput(2.495));
        // the extremes that are fine: 0 %, 100 %, 0.0 and 999.9 kWh
        eq("", ChargeSessions.apply(log, log.summaries().get(0), "0", "100", "999.9"));
        near(999.9, log.summaries().get(0).chargerKwh, 1e-9);
        eq("", ChargeSessions.apply(log, log.summaries().get(0), "0", "100", "0.0"));
        // start only, end only: saved, and the ratios are blank with the reason until both are there
        eq("", ChargeSessions.apply(log, log.summaries().get(0), "30", "", "60.8"));
        ChargeLog.Summary half = log.summaries().get(0);
        near(30, half.startPct, 1e-9);
        check(Double.isNaN(half.endPct), "end not typed");
        eq(ChargeMath.NO_PERCENT, ChargeText.ratio(ChargeSessions.ratios(half, 100).intoBatteryOverCar));
        // a live session has no summary: its figures wait in the pending store, by the session's start
        ChargeSessions.Pending pending = new ChargeSessions.Pending(new MemoryPrefs());
        check(pending.get(WALL)[0].isEmpty() && pending.get(WALL)[1].isEmpty() && pending.get(WALL)[2].isEmpty(), "none pending");
        eq("", ChargeSessions.keep(pending, WALL, "30", "83", "60.8"));
        eq("30", pending.get(WALL)[0]);
        eq("83", pending.get(WALL)[1]);
        eq("60.8", pending.get(WALL)[2]);
        check(!ChargeSessions.keep(pending, WALL, "x", "83", "60.8").isEmpty() && pending.get(WALL)[0].equals("30"), "bad pending text is refused, the old figures stay");
        // a summary that has none shows the pending ones; its own typed figures win
        ChargeLog.Summary empty = new ChargeLog.Summary();
        empty.start = WALL;
        ChargeLog.Summary shown = ChargeSessions.withPending(empty, pending);
        near(30, shown.startPct, 1e-9);
        near(83, shown.endPct, 1e-9);
        near(60.8, shown.chargerKwh, 1e-9);
        ChargeLog.Summary own = new ChargeLog.Summary();
        own.start = WALL;
        own.startPct = 40;
        near(40, ChargeSessions.withPending(own, pending).startPct, 1e-9);
        near(83, ChargeSessions.withPending(own, pending).endPct, 1e-9);
        // C20: pending figures go with their session: kept while a summary or a trace file exists, dropped when both are gone
        ChargeLog keepLog = new ChargeLog(temp().toFile());
        ChargeSessions.Pending many = new ChargeSessions.Pending(new MemoryPrefs());
        ChargeSessions.keep(many, WALL, "30", "83", "60.8");
        ChargeSessions.keep(many, WALL + 1, "30", "83", "60.8");
        ChargeSessions.keep(many, WALL + 2, "30", "83", "60.8");
        ChargeLog.Session open = keepLog.open(WALL + 2, "AC", false, Double.NaN, "none");
        open.flush();
        ChargeLog.Summary stored = new ChargeLog.Summary();
        stored.start = WALL + 1;
        ChargeSessions.prune(many, keepLog, java.util.Collections.singletonList(stored));
        check(many.get(WALL)[0].isEmpty(), "a session with no summary and no trace loses its figures");
        eq("30", many.get(WALL + 1)[0]);
        eq("30", many.get(WALL + 2)[0]);
        eq(2, many.starts().size());
        // once saved into the summary the pending figures are dropped
        pending.clear(WALL);
        check(pending.get(WALL)[0].isEmpty(), "cleared");
    }

    private static void summaryRatios() throws Exception {
        ChargeLog.Summary s = new ChargeLog.Summary();
        s.start = WALL;
        s.carKwh = 59.3;
        s.carLow = 57.7;
        s.carHigh = 59.7;
        s.startPct = 30;
        s.endPct = 83;
        s.chargerKwh = 60.8;
        s.capacity = 100;
        ChargeMath.Ratios r = ChargeSessions.ratios(s, Double.NaN);
        near(89.4, r.intoBatteryOverCar.range.value, 0.05);
        near(87.2, r.intoBatteryOverCharger.range.value, 0.05);
        near(97.5, r.carOverCharger.range.value, 0.05);
        // CP35 (replaces designer-02 section 8): the size in use now works every charge out, the session's own is used only when there is none now
        near(80, ChargeSessions.capacity(s, 80), 1e-9);
        near(100, ChargeSessions.capacity(s, Double.NaN), 1e-9);
        // a session with none takes today's size, and none at all is blank with the reason
        s.capacity = Double.NaN;
        near(80, ChargeSessions.capacity(s, 80), 1e-9);
        eq(ChargeMath.NO_CAPACITY, ChargeText.ratio(ChargeSessions.ratios(s, Double.NaN).intoBatteryOverCar));
        near(87.2, ChargeSessions.ratios(s, 100).intoBatteryOverCharger.range.value, 0.05);
        // T30: a late session with the start typed at plug-in has only the charger ratio
        s.capacity = 100;
        s.late = true;
        r = ChargeSessions.ratios(s, Double.NaN);
        eq(ChargeMath.STARTED_LATE, ChargeText.ratio(r.intoBatteryOverCar));
        eq(ChargeMath.STARTED_LATE, ChargeText.ratio(r.carOverCharger));
        near(87.2, r.intoBatteryOverCharger.range.value, 0.05);
        // T28: a charger figure below what the car measured is told
        s.late = false;
        s.chargerKwh = 40;
        check(ChargeSessions.ratios(s, Double.NaN).checkCharger, "check the charger figure");
    }

    /* ------------------------------------------------------------------ the live trace and the status lines */

    private static void liveAndLines() throws Exception {
        Path dir = temp();
        File folder = new File(dir.toFile(), "charge");
        ChargeLog log = new ChargeLog(folder);
        check(ChargeSessions.live(log, folder, WALL) == null, "no folder, no live session");
        ChargeLog.Session s = log.open(WALL, "AC", false, Double.NaN, "none");
        s.add(0, 246.0, 29.0, 7.1);
        s.add(5000, 246.0, 29.0, 7.2);
        s.flush();
        File trace = log.traceFile(WALL);
        trace.setLastModified(WALL + 60_000);
        ChargeLog.Trace live = ChargeSessions.live(log, folder, WALL + 90_000);
        check(live != null && live.start == WALL && live.points.size() == 2 && live.reason == null, "the open, fresh trace is live");
        // not written for more than three minutes: a dead session, not live
        check(ChargeSessions.live(log, folder, WALL + 60_000 + 181_000) == null, "an old open trace is not live");
        // a clock gone back never makes it live for ever: a negative age counts as nothing, and the freshness is by the file's own time
        check(ChargeSessions.live(log, folder, WALL - 3_600_000) != null, "a clock behind the file is read as fresh, never as an error");
        // a closed trace is never live
        s.close("UNPLUGGED");
        check(ChargeSessions.live(log, folder, WALL + 90_000) == null, "a closed trace is not live");
        // the newest trace is the one asked about
        ChargeLog.Session later = log.open(WALL + 10_000_000, "AC", false, Double.NaN, "none");
        later.add(0, 240.0, 16.0, 3.8);
        later.flush();
        log.traceFile(WALL + 10_000_000).setLastModified(WALL + 10_000_000);
        eq(WALL + 10_000_000, ChargeSessions.live(log, folder, WALL + 10_060_000).start);

        // About: the tracker's line comes from the stores and the service's status record (title, text), or null when none or stale
        String[] tracking = {"Charging tracker \u00b7 7.1 kW \u00b7 1 h 32 min", "10.9 kWh in"};
        eq("Tracking \u00b7 7.1 kW \u00b7 1 h 32 min", ChargeText.trackerLine(true, 0, null, tracking));
        eq("Waiting for the plug \u00b7 4 min left", ChargeText.trackerLine(true, 0, null, new String[] {"Charging tracker", "Waiting for the plug \u00b7 4 min left"}));
        eq("Plugged, waiting for charge", ChargeText.trackerLine(true, 0, null, new String[] {"Charging tracker", "Plugged, waiting for charge"}));
        eq("Checking the car", ChargeText.trackerLine(true, 0, null, new String[] {"Charging tracker", "Checking the car"}));
        eq("Off \u00b7 not charging", ChargeText.trackerLine(true, 0, null, null));
        eq("Off \u00b7 until you unplug", ChargeText.trackerLine(true, 5, null, null));
        eq("Off \u00b7 until you unplug", ChargeText.trackerLine(true, 5, "EXIT", null, null));
        eq("Off \u00b7 until you unplug", ChargeText.trackerLine(true, 5, "STOPPED", null, null));
        eq("Off \u00b7 charge finished", ChargeText.trackerLine(true, 5, "FINISHED", null, null));
        eq("Off \u00b7 charge finished", ChargeText.trackerLine(true, 5, "FINISHED_FALLBACK", null, null));
        eq("Off \u00b7 turned off in Settings", ChargeText.trackerLine(false, 0, null, null));
        eq("Off \u00b7 turned off in Settings", ChargeText.trackerLine(false, 5, null, null));
        eq("Off \u00b7 Start refused: IllegalStateException", ChargeText.trackerLine(true, 0, "Start refused: IllegalStateException", null));
        // a live record wins over a stale hold or failure; the setting off wins over everything
        eq("Tracking \u00b7 7.1 kW \u00b7 1 h 32 min", ChargeText.trackerLine(true, 5, "x", tracking));
        eq("Off \u00b7 turned off in Settings", ChargeText.trackerLine(false, 0, "x", tracking));
        // the drive and the probe's watch
        eq("Running \u00b7 stops when the screen sleeps", ChargeText.driveLine(true, false));
        eq("Running \u00b7 kept through sleep (developer switch)", ChargeText.driveLine(true, true));
        eq("Stopped", ChargeText.driveLine(false, false));
        eq("Stopped", ChargeText.driveLine(false, true));
        eq("Running \u00b7 drive step", ChargeText.watchLine(true));
        eq("Off", ChargeText.watchLine(false));
        // the home card: the line and whether Start is offered
        ChargeLog.Summary last = new ChargeLog.Summary();
        last.start = WALL;
        last.durationMs = 8 * 3_600_000L + 23 * 60_000L;
        last.carKwh = 59.3;
        eq("Tracking \u00b7 7.1 kW \u00b7 1 h 32 min", ChargeText.cardLine(true, 0, tracking, last));
        eq("Not charging \u00b7 last: 59.3 kWh \u00b7 8 h 23 min", ChargeText.cardLine(true, 0, null, last));
        last.startPct = 30;
        last.endPct = 83;
        eq("Not charging \u00b7 last: +53 % \u00b7 59.3 kWh \u00b7 8 h 23 min", ChargeText.cardLine(true, 0, null, last));
        eq("No charges yet", ChargeText.cardLine(true, 0, null, null));
        eq("Off until you unplug", ChargeText.cardLine(true, 5, null, last));
        eq("Off until you unplug", ChargeText.cardLine(true, 5, "EXIT", null, last));
        eq("Off until you unplug", ChargeText.cardLine(true, 5, "STOPPED", null, last));
        eq("Charge finished", ChargeText.cardLine(true, 5, "FINISHED", null, last));
        eq("Charge finished", ChargeText.cardLine(true, 5, "FINISHED_FALLBACK", null, last));
        eq("Off in Settings", ChargeText.cardLine(false, 0, null, last));
        // home card last-session detail line
        java.util.TimeZone utc = java.util.TimeZone.getTimeZone("UTC");
        eq("", ChargeText.cardDetail(null, null, utc));
        last.plug = "AC";
        last.chargerKwh = 64.5;
        ChargeLog.Trace miniTrace = new ChargeLog.Trace();
        miniTrace.points.add(new ChargeMath.Pt(0, 230, 31, 7.2));
        miniTrace.points.add(new ChargeMath.Pt(60_000, 230, 48, 11.1));
        String detail = ChargeText.cardDetail(last, miniTrace, utc);
        check(detail.contains(ChargeText.when(WALL, utc)) && detail.contains("AC") && detail.contains("Peak 11.1 kW")
                && detail.contains("30 % \u2192 83 %") && detail.contains("Charger 64.5 kWh"), "cardDetail includes date, plug, peak kW, SoC range and charger kWh: " + detail);
        check(ChargeText.canStart(true, 5, null) && !ChargeText.canStart(true, 0, null) && !ChargeText.canStart(true, 5, tracking) && !ChargeText.canStart(false, 5, null),
                "Start is offered only for a held tracker that is on and not running");
        // F3 Option A: live auto-start on the Charging page runs ONLY when no hold is set, enabled, not exited, and nothing is already live/running
        ChargeLog.Trace dummyTrace = new ChargeLog.Trace();
        check(ChargeText.canAutoStart(true, 0, null, null, false), "auto-start allowed when enabled, no hold, not running, not exited");
        check(!ChargeText.canAutoStart(true, 5, null, null, false), "auto-start refuses when a hold is set (finished or Exit)");
        check(!ChargeText.canAutoStart(true, 0, null, null, true), "auto-start refuses after Exit");
        check(!ChargeText.canAutoStart(false, 0, null, null, false), "auto-start refuses when disabled");
        check(!ChargeText.canAutoStart(true, 0, tracking, null, false), "auto-start refuses when service already runs");
        check(!ChargeText.canAutoStart(true, 0, null, dummyTrace, false), "auto-start refuses when live trace already exists");
        // ChargeReader.chargingNow: true only when plugged AND battery reports CHARGING
        check(ChargeReader.chargingNow(id -> id == ChargeReader.PLUG_STATE_ID ? "0x24130209" : id == ChargeReader.BATTERY_STATE_ID ? "0x201502" : "-1"), "chargingNow true when plugged and CHARGING");
        check(!ChargeReader.chargingNow(id -> id == ChargeReader.PLUG_STATE_ID ? "0x24130209" : id == ChargeReader.BATTERY_STATE_ID ? "0x201501" : "-1"), "chargingNow false when plugged but not CHARGING");
        check(!ChargeReader.chargingNow(id -> id == ChargeReader.PLUG_STATE_ID ? "0x2413020A" : id == ChargeReader.BATTERY_STATE_ID ? "0x201502" : "-1"), "chargingNow false when unplugged");
        // C19, C20: the record the service writes is what About and the card read; stale (another boot, from the clock's future, over 15 s old) reads as Off
        long boot = 7;
        String stored = new ChargeRecord("TRACKING", WALL, 100_000, boot, tracking[0], tracking[1]).encode();
        eq("TRACKING", ChargeRecord.decode(stored).state);
        String[] now = ChargeRecord.live(stored, 100_000 + 15_000, boot);
        eq(tracking[0], now[0]);
        eq(tracking[1], now[1]);
        check(ChargeRecord.live(stored, 100_000 + 15_001, boot) == null, "a record not rewritten in three ticks reads as Off");
        check(ChargeRecord.live(stored, 100_000 + 1_000, boot + 1) == null, "a record of another boot reads as Off, even a fresh-looking one");
        check(ChargeRecord.live(stored, 99_000, boot) == null, "a record written after now on the forward clock cannot be from this boot's service");
        check(ChargeRecord.live(null, 0, 0) == null && ChargeRecord.live("junk", 0, 0) == null && ChargeRecord.live("A\tx\ty\tz\tw\tv", 0, 0) == null, "none or damaged is none");
        check(!flat("ChargeStatus").contains("currentTimeMillis") && flat("ChargeStatus").contains("SystemClock.elapsedRealtime(),ChargeRecord.boot(context)"), "the stale rule reads the forward clock and the boot, never the wall clock");
        // F1: the service keeps the status record in memory on every tick and state change, and clears it on every end path (0 periodic charge.xml writes)
        String svc = flat("ChargeService");
        check(svc.contains("ChargeLive.setRecord(newChargeRecord(state.name(),recordSince,SystemClock.elapsedRealtime(),ChargeRecord.boot(this),note[0],note[1]).encode());"), "the in-memory record carries the state, since, the words and the write time");
        check(!svc.contains("store.setRecord("), "ChargeService never writes charge_record to charge.xml");
        check(svc.contains("if(state!=recordState){recordState=state;recordSince=now;}"), "since moves with a state change");
        check(svc.contains("record();if(!foreground){showIfNeeded();}") && svc.contains("showIfNeeded();record();}"), "updated on every tick and at the start");
        check(count(svc, "ChargeLive.clear();") == 4, "cleared on refused begin, refused foreground start, finish and destroy");
        check(flat("ChargeStatus").contains("ChargeRecord.live(ChargeLive.record(),SystemClock.elapsedRealtime(),ChargeRecord.boot(context))")
                && flat("ChargeStatus").contains("prefs.clearLegacyRecord();")
                && !flat("ChargeStatus").contains("getActiveNotifications"),
                "the screens read the in-memory record, clean up legacy charge_record once, and never read notifications");
        // history analytics, disk usage formatting, average kW and per-session delete
        eq("0 B", ChargeText.bytes(0));
        eq("512 B", ChargeText.bytes(512));
        eq("2.5 KB", ChargeText.bytes(2560));
        eq("1.5 MB", ChargeText.bytes(1572864));
        near(10.0, ChargeText.avgKw(20.0, 2 * 3_600_000L), 1e-6);
        check(Double.isNaN(ChargeText.avgKw(Double.NaN, 3_600_000L)) && Double.isNaN(ChargeText.avgKw(10.0, 0)), "avgKw NaN on missing energy or duration");
        Path delDir = Files.createTempDirectory("charge-del");
        try {
            ChargeLog dlog = new ChargeLog(delDir.toFile());
            ChargeLog.Session s1 = dlog.open(WALL, "AC", false, 100, "typed");
            s1.add(0, 230, 32, 7.3);
            s1.add(3_600_000L, 230, 32, 7.3);
            s1.close("FINISHED");
            ChargeLog.Summary sum1 = ChargeLog.summarise(dlog.read(dlog.traceFile(WALL)), "FINISHED");
            sum1.startPct = 20;
            sum1.endPct = 30;
            sum1.chargerKwh = 8.0;
            dlog.record(sum1);
            ChargeLog.Session s2 = dlog.open(WALL + 7_200_000L, "DC", false, 100, "typed");
            s2.add(0, 400, 100, 40.0);
            s2.add(1_800_000L, 400, 100, 40.0);
            s2.close("UNPLUGGED");
            dlog.record(ChargeLog.summarise(dlog.read(dlog.traceFile(WALL + 7_200_000L)), "UNPLUGGED"));
            long beforeBytes = dlog.diskBytes();
            check(beforeBytes > 0 && dlog.traceBytes(WALL) > 0, "diskBytes and traceBytes report positive storage");
            ChargeText.HistoryStats hs = ChargeText.historyStats(dlog.summaries(), beforeBytes, 100);
            eq(2, hs.count);
            eq(2, hs.traces);
            eq(1, hs.acCount);
            eq(1, hs.dcCount);
            near(10.0, hs.avgGainPct, 1e-6);
            check(dlog.delete(WALL), "delete removes existing session");
            check(!dlog.delete(WALL), "deleting missing session returns false");
            eq(1, dlog.summaries().size());
            check(!dlog.traceFile(WALL).exists() && dlog.traceBytes(WALL) == 0, "trace file deleted with session");
            check(dlog.diskBytes() < beforeBytes, "diskBytes decreases after deletion");
        } finally {
            File[] fs = delDir.toFile().listFiles();
            if (fs != null) {
                for (File f : fs) {
                    f.delete();
                }
            }
            delDir.toFile().delete();
        }
    }

    /* ------------------------------------------------------------------ the registry and the hub */

    private static String cell(int[] p) {
        return p[0] + "," + p[1] + "," + p[2] + "," + p[3];
    }

    private static String places(boolean dev, int columns) {
        StringBuilder out = new StringBuilder();
        for (int[] p : PageFrame.hubPlaces(SettingsPages.cards(dev), columns, false)) {
            out.append(out.length() > 0 ? " | " : "").append(cell(p));
        }
        return out.toString();
    }

    private static void registry() throws Exception {
        // C4: Gear tones is one column, the Charging card is the same size as the others, both beside Speed limit
        SettingsPages.Card gear = SettingsPages.card(SettingsPages.CARD_GEAR);
        SettingsPages.Card charge = SettingsPages.card(SettingsPages.CARD_CHARGE);
        check(charge != null && charge.name.equals("Charging") && charge.page == SettingsPages.CHARGING && !charge.dev && !charge.soon && !charge.tall, "the Charging card");
        check(gear.pair && SettingsPages.card(SettingsPages.CARD_BSM).pair, "Gear tones and Blind spot are one-column cards beside the tall one");
        check(!charge.pair && !charge.wide && !charge.tall, "Charging is placed by its own rule (one column, two when big), not as a pair or a wide card (HC7)");
        eq("0,1,0,2 | 1,1,0,1 | 2,1,0,1 | 3,1,0,1 | 1,1,1,1 | 2,1,1,1 | 3,1,1,1 | 0,1,2,1", places(false, 4));
        eq("0,1,0,2 | 1,1,0,1 | 2,1,0,1 | 3,1,0,1 | 1,1,1,1 | 2,1,1,1 | 3,1,1,1 | 0,1,2,1 | 1,1,2,1", places(true, 4));
        // no hub row is added in the car window and nothing overlaps; below four columns every card is one column or the full width
        for (boolean dev : new boolean[] {false, true}) {
            for (int columns = 1; columns <= 4; columns++) {
                boolean[][] used = new boolean[12][columns];
                for (int[] p : PageFrame.hubPlaces(SettingsPages.cards(dev), columns, false)) {
                    for (int r = p[2]; r < p[2] + p[3]; r++) {
                        for (int c = p[0]; c < p[0] + p[1]; c++) {
                            check(!used[r][c], "two cards in cell " + r + "," + c);
                            used[r][c] = true;
                        }
                    }
                    check(columns == 4 || p[1] == 1 || p[1] == columns, "one column or the full width: " + cell(p));
                }
            }
        }
        eq("0,3,0,1 | 0,1,1,1 | 1,1,1,1 | 2,1,1,1 | 0,3,2,1 | 0,3,3,1 | 0,3,4,1 | 0,1,5,1", places(false, 3));
        // the card's settings icon and Open: the Charging card is a card with a settings icon on its own page
        String settingsOf = flat("SpeedLimitActivity");
        settingsOf = settingsOf.substring(settingsOf.indexOf("privateRunnablesettingsOf("));
        settingsOf = settingsOf.substring(0, settingsOf.indexOf("returnnull;}"));
        check(settingsOf.contains("c.id==SettingsPages.CARD_CHARGE") && settingsOf.contains("returnopenPage(c.page);"), "the Charging card's own settings icon opens its page");
        check(!flat("SpeedLimitActivity").contains("CARD_CHARGE){returnnull"), "and it has one");
        // its own plug icon, on the card and the tab, not the Power bar's or the HUD's
        eq(Icons.FEATURE_PLUG, charge.icon);
        eq(Icons.FEATURE_PLUG, SettingsPages.FEATURES[SettingsPages.FEATURE_CHARGE].icon);
        check(Icons.FEATURE_PLUG != Icons.FEATURE_POWER && Icons.FEATURE_PLUG != Icons.FEATURE_HUD && gear.icon != charge.icon, "an icon of its own");
        eq(Icons.FEATURE_BSM + 1, Theme.ICON_FEATURE_LINES.length);
        eq(Theme.ICON_FEATURE_LINES.length, Theme.ICON_FEATURE_CIRCLE.length);
        eq(Theme.ICON_FEATURE_LINES.length, Theme.ICON_FEATURE_BOX.length);
        check(Theme.ICON_FEATURE_LINES[Icons.FEATURE_PLUG].length == 3 && Theme.ICON_FEATURE_BOX[Icons.FEATURE_PLUG].length == 5, "two prongs and a cable over a body");
        // the grid gives row 2 the height of the tallest of the three cards beside Speed limit
        int[] plan = HubGrid.plan(PageFrame.hubPlaces(SettingsPages.cards(false), 4, false), 4, 1000, 10, new int[] {400, 100, 120, 110, 90, 101, 95, 95});
        eq(101, plan[4 * 4 + 3]);
        eq(101, plan[4 * 5 + 3]);
        eq(101, plan[4 * 6 + 3]);
        eq(plan[1] + plan[3], plan[4 * 4 + 1] + plan[4 * 4 + 3]);
        // the Charging tab: its own feature with one page and no side menu, stored as "Charging/Charging", before Display and App
        eq(9, SettingsPages.FEATURES.length);
        eq("Charging", SettingsPages.FEATURES[SettingsPages.FEATURE_CHARGE].name);
        eq(1, SettingsPages.FEATURES[SettingsPages.FEATURE_CHARGE].pages.length);
        eq(SettingsPages.CHARGING, SettingsPages.FEATURES[SettingsPages.FEATURE_CHARGE].pages[0]);
        check(SettingsPages.hasMenu(SettingsPages.FEATURE_CHARGE), "every feature tab keeps the side menu");
        eq(SettingsPages.FEATURE_CHARGE, SettingsPages.featureOf(SettingsPages.CHARGING));
        eq("Charging", SettingsPages.NAMES[SettingsPages.CHARGING]);
        eq("Charging/Charging", SettingsPages.KEYS[SettingsPages.CHARGING]);
        eq(SettingsPages.CHARGING, SettingsPages.pageOf("Charging/Charging"));
        eq(SettingsPages.NAMES.length, SettingsPages.KEYS.length);
        eq("Display", SettingsPages.FEATURES[SettingsPages.FEATURE_DISPLAY].name);
        eq("App", SettingsPages.FEATURES[SettingsPages.FEATURE_APP].name);
        eq(SettingsPages.FEATURES.length - 1, SettingsPages.FEATURE_APP);
        eq(SettingsPages.FEATURES.length, 9);
    }

    /* ------------------------------------------------------------------ source pins */

    private static void wiring() throws Exception {
        String manifest = new String(Files.readAllBytes(probe.resolve("AndroidManifest.xml")), StandardCharsets.UTF_8);
        check(Pattern.compile("<activity android:name=\"com\\.zkerhub\\.link\\.app\\.ChargeActivity\" android:exported=\"false\"[^>]*uiMode[^>]*/>").matcher(manifest).find(),
                "ChargeActivity is declared private, handling day and night itself");
        eq(1, count(manifest, "com.zkerhub.link.app.ChargeActivity"));
        // the notification: Open only (Stop removed in F3), immutable, Open opens the page
        String service = flat("ChargeService");
        check(service.contains("PendingIntent.getActivity(this,") && service.contains("newIntent().setClassName(this,SettingsPages.CHARGE_SCREEN)") && service.contains("Theme.PENDING_IMMUTABLE"),
                "Open is an immutable activity intent for ChargeActivity");
        check(!service.contains("ACTION_STOP") && !service.contains("\"Stop\"") && service.contains("addAction(newNotification.Action.Builder(0,\"Open\",open).build())"),
                "the notification has Open only and no Stop action (F3)");
        check(service.contains("setContentIntent(open)"), "a tap on the notification opens the page");
        eq(0, count(service, "READ_") + count(service, "getRunningServices"));
        // the page is named by a string, so the service names no screen class (the reach rule of ProbeTests); the string is the manifest's activity
        eq("com.zkerhub.link.app.ChargeActivity", SettingsPages.CHARGE_SCREEN);
        check(!service.contains("ChargeActivity"), "ChargeService names no screen class");
        check(manifest.contains("android:name=\"" + SettingsPages.CHARGE_SCREEN + "\""), "the string is the declared activity");
        // C13, C14: the page and the screens call the service only as ChargeService.start( and ChargeService.stop(
        for (String cls : new String[] {"ChargeActivity", "ChargePlotView", "ChargeSettings", "ChargeAbout", "ChargeStatus", "SettingsActivity", "SpeedLimitActivity"}) {
            String code = flat(cls);
            Matcher any = Pattern.compile("ChargeService").matcher(code);
            int all = 0;
            while (any.find()) {
                all++;
            }
            Matcher ok = Pattern.compile("ChargeService\\.(?:start|stop)\\(").matcher(code);
            int fine = 0;
            while (ok.find()) {
                fine++;
            }
            eq(fine, all);
        }
        // F3: manual Start reads the plug, clears the hold, then asks for the service; refresh auto-starts only with no hold (Option A) and never clears a hold
        String act = flat("ChargeActivity");
        check(act.contains("if(ChargeReader.plugged(CarFeed.sensors())){prefs.setHoldWall(0);ChargeService.start(ChargeActivity.this,ChargeTracker.OPEN);side.say(\"\");}"),
                "Start reads the plug, clears the hold, then asks for the service as an open");
        check(act.contains("ChargeText.canAutoStart(prefs.enabled(),prefs.holdWall(),note,fresh,OpenStart.exited())")
                && act.contains("ChargeReader.chargingNow(CarFeed.sensors())"),
                "refresh auto-starts only when no hold is set and the car reports charging");
        eq(1, count(act, "setHoldWall(0)"));
        eq(2, count(act, "ChargeService.start("));
        eq(0, count(act, "ChargeService.stop("));
        // the page's car reads stay strictly read-only through ChargeReader (plugged for Start, chargingNow for Option A): no sensor door, no ChargeReader.read
        check(!act.contains("CarSensors") && !act.contains("ChargeReader.read(") && count(act, "CarFeed.sensors()") == 2 && count(act, "ChargeReader.") == 2,
                "only read-only plug/charging checks on the car");
        // only the readings-side classes in the page may name the log: the status class reads the stored record, not the service
        String status = flat("ChargeStatus");
        check(status.contains("ChargeRecord.live(") && !status.contains("getActiveNotifications"), "the status reads the stored record");
        check(!status.contains("startService") && !status.contains("stopService") && !status.contains("cancel("), "it starts, stops and cancels nothing");
    }

    private static int count(String s, String what) {
        int n = 0;
        for (int at = s.indexOf(what); at >= 0; at = s.indexOf(what, at + 1)) {
            n++;
        }
        return n;
    }

    private static void screens() throws Exception {
        // Settings: the Charging page is built from its own store (the settings codec never sees it) and the page is in the dispatch
        String settings = flat("SettingsActivity");
        check(settings.contains("elseif(page==SettingsPages.CHARGING){charging();}"), "the Charging page is opened by its page number");
        String page = flat("ChargeSettings");
        for (String want : new String[] {"setEnabled(", "setWaitMinutes(", "setPlugHours(", "setCapacityTyped(", "setCapacity(", "ChargeText.stepWait(", "ChargeText.stepPlug(",
                "ChargeText.stepCapacity(", "ChargeText.waitLabel(", "ChargeText.plugLabel(", "halvesText("}) {
            check(page.contains(want), "the Charging page uses " + want);
        }
        check(!page.contains("SettingsCodec") && !page.contains("AppPrefs") && !page.contains("putBool(") && !page.contains("putNumber("), "the page never writes the settings codec");
        // About: the three rows and their one-second tick, under the same rule as the readout (page, focus), decided by the page and run by ChargeAbout
        String about = flat("ChargeAbout");
        check(about.contains("ChargeText.trackerLine(") && about.contains("ChargeText.driveLine(") && about.contains("ChargeText.watchLine("), "About shows the three rows");
        check(about.contains("Theme.Timing.CHARGE_ABOUT") && about.contains("if(wanted.now()){update();}else{stop();}"), "the tick ends itself when the rule says no");
        check(settings.contains("newChargeAbout(this,prefs,") && settings.contains("SettingsPages.chargeRowsWanted(page,wizardOn,whatsNewShown,windowFocused)"), "the page gives its own state to the rule");
        check(settings.contains("chargeAbout.start();") && settings.contains("chargeAbout.stop();"), "the page starts and stops it with the readout's tick");
        check(SettingsPages.chargeRowsWanted(SettingsPages.ABOUT, false, false, true) && !SettingsPages.chargeRowsWanted(SettingsPages.GEAR, false, false, true)
                && !SettingsPages.chargeRowsWanted(SettingsPages.ABOUT, true, false, true) && !SettingsPages.chargeRowsWanted(SettingsPages.ABOUT, false, true, true)
                && !SettingsPages.chargeRowsWanted(SettingsPages.ABOUT, false, false, false), "About open, no setup, no What's new, the window focused");
        // C20: the charger hint keeps its unit whole in its box, and every sub-line of the Charging tab wraps whole
        int pad = 2 * Theme.SPACE_L_DP;
        check(TextWidth.dp(ChargeSide.HINT_CHARGER, Theme.TEXT_PRIMARY_SP, Theme.PERCENT) + pad <= Theme.CHARGE_INPUT_WIDE_DP, "Charger kWh is whole in the wide box");
        check(Theme.CHARGE_INPUT_WIDE_DP <= Theme.CHARGE_PANEL_W_DP, "the box fits the panel");
        // the sub-lines: one line of the label rule (not cut), and at most three lines in the narrowest column the page gives a stacked row
        for (String sub : new String[] {ChargeSettings.ON_SUB, ChargeSettings.WAIT_SUB, ChargeSettings.PLUG_SUB, ChargeSettings.CAP_ON_SUB, ChargeSettings.CAP_SUB}) {
            check(sub.length() <= Theme.LABEL_MAX_CHARS && Ui.lines(sub).size() == 1, "not cut: " + sub);
            check(TextWidth.lines(sub, Theme.TEXT_SECONDARY_SP, Theme.PERCENT, Theme.HUB_CARD_MIN_DP - 2 * Theme.APP_CARD_PAD_DP) <= 3, "wraps whole in the card's own width at 376 dp: " + sub);
        }
        check(page.contains("widgets.custom(label,sub,r)") && !page.contains("widgets.stacked(label,sub,r)"), "the steppers have the label left and the control right (C4)");
        // C21: multi-series toggles sit above the plot, right panel uses themed metric tiles and section cards, and keeps capacity on batteryLine & loss on carName
        String fit = flat("ChargeActivity");
        check(fit.contains("seriesChip(\"PowerkW\",ChargePlot.POWER)") && fit.contains("seriesChip(\"Battery%\",ChargePlot.PERCENT)"), "four multi-series toggle chips above the chart");
        String face = flat("ChargeFace");
        check(face.contains("\"Power\"") && face.contains("\"Voltage\"") && face.contains("\"Current\"") && flat("ChargeSide").contains("tiles"), "three themed live metric tiles, now the page's four tiles");
        check(!fit.contains("capacityLine") && !fit.contains("lossLine"), "no capacity or loss line in the screen");
        // the allowlist keeps nothing the screens no longer use
        String allow = new String(Files.readAllBytes(probe.resolve("test/app-allowlist.txt")), StandardCharsets.UTF_8);
        check(!allow.contains("\nandroid/content/ContentResolver\n") && allow.contains("android/content/ContentResolver#SCHEME_CONTENT") && !allow.contains("Bundle#getCharSequence") && allow.contains("android/provider/Settings$Global#getInt"), "no unused Bundle#getCharSequence entry");
        // no screen file calls the status record the notification
        for (String cls : new String[] {"ChargeAbout", "ChargeActivity", "ChargeStatus", "ChargeRecord", "ChargeText"}) {
            check(!src(cls).contains("from the notification") && !src(cls).contains("notification the service posts") && !src(cls).contains("service's notification,"), cls + " names the notification as its source");
        }
        // the hub card reads the status, never the service
        String hub = flat("SpeedLimitActivity");
        check(hub.contains("ChargeText.cardLine(") && hub.contains("newChargeStatus("), "the card shows the status line");
        // the page redraws every five seconds while shown and rebuilds in the new colours on day and night
        String activity = flat("ChargeActivity");
        check(activity.contains("Theme.Timing.CHARGE_PAGE") && activity.contains("onConfigurationChanged(") && activity.contains("AppStart.started();") && activity.contains("AppStart.stopped(this);"),
                "ChargeActivity ticks, follows day and night and counts its start and stop");
        // no number above 8 and no colour written in the new screens (the class gate checks the compiled classes; this names the files)
        for (String cls : new String[] {"ChargeActivity", "ChargePlotView", "ChargeSettings", "ChargeAbout", "ChargeStatus", "ChargePlot", "ChargeText", "ChargeSessions"}) {
            String code = flat(cls).replaceAll("\"[^\"]*\"", "\"\"");
            check(!Pattern.compile("0x[0-9a-fA-F]{6,8}").matcher(code).find() && !code.contains("Color.rgb") && !code.contains("Color.parseColor"), cls + " writes no colour");
        }
    }

    /* ------------------------------------------------------------------ settings-tidy stage B */

    private static void tidySettings() throws Exception {
        // C1: the Now line
        eq("Now: off", ChargeSettings.nowLine(false, 5, 12, true, 100));
        eq("Now: on \u00b7 plug wait 5 min \u00b7 scheduled-charge wait 12 h \u00b7 capacity 100 kWh (yours)", ChargeSettings.nowLine(true, 5, 12, true, 100));
        eq("Now: on \u00b7 plug wait Off \u00b7 scheduled-charge wait Off", ChargeSettings.nowLine(true, 0, 0, false, 87.5));
        check(ChargeSettings.nowLine(true, 5, 12, true, 87.5).endsWith("capacity 87.5 kWh (yours)"), "a half shows its tenth");
        check(!ChargeSettings.nowLine(true, 5, 12, true, Double.NaN).contains("capacity"), "no capacity named when none is stored");
        // C3, C7: what shows when; the rules read, they never write
        check(ChargeSettings.waitsShown(true) && !ChargeSettings.waitsShown(false), "the waits show while the tracker is on");
        check(ChargeSettings.capacityShown(true) && !ChargeSettings.capacityShown(false), "the capacity slider shows while the own capacity is on");
        // Z8: switching a parent off and on keeps every child value, and writes no default
        MemoryPrefs raw = new MemoryPrefs();
        ChargeStore.Prefs store = new ChargeStore.Prefs(raw);
        store.setWaitMinutes(7);
        store.setPlugHours(9);
        store.setCapacity(87.5);
        store.setCapacityTyped(true);
        ChargeSettings.toggleTracker(store);
        check(!store.enabled(), "the tracker is off");
        eq(7L, store.waitMinutes());
        eq(9L, store.plugHours());
        ChargeSettings.toggleTracker(store);
        check(store.enabled(), "the tracker is on again");
        eq(7L, store.waitMinutes());
        eq(9L, store.plugHours());
        ChargeSettings.toggleCapacity(store);
        check(!store.capacityTyped(), "own capacity off");
        near(87.5, store.capacityKwh(), 1e-9);
        ChargeSettings.toggleCapacity(store);
        check(store.capacityTyped(), "own capacity on again");
        near(87.5, store.capacityKwh(), 1e-9);
        // switching on with none stored stores the start value, as it did
        ChargeStore.Prefs fresh = new ChargeStore.Prefs(new MemoryPrefs());
        ChargeSettings.toggleCapacity(fresh);
        near(100, fresh.capacityKwh(), 1e-9);
        // the rules as the rows are wired: they read, and a hidden row's values stay as they were (Z8)
        MemoryPrefs ruled = new MemoryPrefs();
        ChargeStore.Prefs rs = new ChargeStore.Prefs(ruled);
        rs.setEnabled(false);
        rs.setWaitMinutes(7);
        rs.setPlugHours(9);
        Map<String, Object> kept = new HashMap<>(ruled.data);
        check(!ChargeSettings.waitsRule(rs).applies() && !ChargeSettings.capacityRule(rs).applies(), "both dependants hidden");
        eq(kept, ruled.data);
        rs.setEnabled(true);
        rs.setCapacityTyped(true);
        kept = new HashMap<>(ruled.data);
        check(ChargeSettings.waitsRule(rs).applies() && ChargeSettings.capacityRule(rs).applies(), "both dependants shown");
        eq(kept, ruled.data);
        String wiredPage = flat("ChargeSettings");
        check(wiredPage.contains("Dependents.Rulewaits=waitsRule(store);") && wiredPage.contains("capacityRule(store)"), "the rows are added with those rules");
        // the page: dependants are hidden by rule (never greyed), the closing note and the new words
        String page = flat("ChargeSettings");
        check(page.contains("widgets.dependent(") && page.contains("waitsShown(") && page.contains("capacityShown("), "the dependants are hidden by rule");
        check(page.contains("\"Read-onlyonthecar.\"") && !page.contains("Recordsthechargingvoltage,currentandpower,andstopsbyitselfwhenchargingends."), "the old lead note is split");
        check(ChargeSettings.PLUG_LABEL.equals("Wait for a scheduled charge") && ChargeSettings.WAIT_LABEL.equals("Wait for the plug after parking"), "the C5 labels");
        eq("Plugged in with no current yet: keep waiting this long. Off: stop after 2 minutes.", ChargeSettings.PLUG_SUB);
        eq("Replaces the car's size in all charges.", ChargeSettings.CAP_ON_SUB);
    }

    private static void tidyCapacity() throws Exception {
        // Z14: halves, 20 to 150 kWh is 40 to 300, the default 100 kWh is 200
        eq(40L, ChargeSettings.capacityHalves(20));
        eq(300L, ChargeSettings.capacityHalves(150));
        eq(175L, ChargeSettings.capacityHalves(87.5));
        eq(200L, ChargeSettings.capacityHalves(Double.NaN));
        // a stored value outside the range shows clamped
        eq(40L, ChargeSettings.capacityHalves(10));
        eq(300L, ChargeSettings.capacityHalves(400));
        eq("100 kWh", ChargeSettings.halvesText(200));
        eq("87.5 kWh", ChargeSettings.halvesText(175));
        eq("20 kWh", ChargeSettings.halvesText(40));
        eq("150 kWh", ChargeSettings.halvesText(300));
        // reading it writes nothing; moving it stores the half
        MemoryPrefs raw = new MemoryPrefs();
        ChargeStore.Prefs store = new ChargeStore.Prefs(raw);
        store.setCapacity(10);
        ChargeSettings.capacityHalves(store.capacityKwh());
        near(10, store.capacityKwh(), 1e-9);
        ChargeSettings.setHalves(store, 41);
        near(20.5, store.capacityKwh(), 1e-9);
        // the draw never stores: setCapacity( is the switch-on and the slider's apply, nothing else
        eq(2, count(flat("ChargeSettings"), "setCapacity("));
        String cs = flat("ChargeSettings");
        check(cs.contains("widgets.slideLayout(") && !cs.contains("widgets.stepper("), "the capacity is a slider");
        // ST6: no Saved pill with an Undo that restores nothing, so the slider is not made by Widgets.sliderOf (whose drag and buttons raise the pill)
        check(!cs.contains("widgets.sliderOf(") && !cs.contains("widgets.slider(") && !cs.contains("widgets.changing(") && !cs.contains("showBar("), "the capacity slider raises no Undo pill");
        // ST7 c: no Widgets member that can raise or restore the pill, read from Widgets.java itself, is named by ChargeSettings
        java.util.Set<String> raisers = pillMembers();
        for (String must : new String[] {"changing", "dragLift", "resetFor", "undo", "sliderOf", "slider", "toggle", "choice"}) {
            check(raisers.contains(must), "the list read from Widgets has " + must);
        }
        String own = strip("ChargeSettings");
        for (String name : raisers) {
            check(!Pattern.compile("\\b[Ww]idgets\\s*\\.\\s*" + name + "\\s*\\(").matcher(own).find(), "ChargeSettings does not call Widgets." + name);
        }
        // ST7 a: the drag shows the value bubble, in the row's own words
        eq("80 kWh", ChargeSettings.capacityFormat().of(160));
        eq("87.5 kWh", ChargeSettings.capacityFormat().of(175));
        check(cs.contains("track.marks(null,spec.format);") && cs.contains("capacityFormat());"), "the slider has its bubble text");
        // the wired value read: an out-of-range stored value shows clamped and the draw stores nothing (Z14)
        MemoryPrefs wired = new MemoryPrefs();
        ChargeStore.Prefs bad = new ChargeStore.Prefs(wired);
        bad.setCapacity(10);
        Map<String, Object> before = new HashMap<>(wired.data);
        eq(40L, ChargeSettings.capacityValue(bad).get());
        eq(before, wired.data);
        check(cs.contains("finalWidgets.Valuecurrent=capacityValue(store);") && cs.contains("longnow=current.get();"), "the slider reads through capacityValue");
        // - and + start from the shown value; at the end nothing is stored
        check(ChargeSettings.stepHalves(bad, 1), "+ steps from the clamped value");
        near(20.5, bad.capacityKwh(), 1e-9);
        ChargeStore.Prefs low = new ChargeStore.Prefs(new MemoryPrefs());
        low.setCapacity(20);
        check(!ChargeSettings.stepHalves(low, -1), "- at 20 kWh does nothing");
        near(20, low.capacityKwh(), 1e-9);
        // a drag stores the half and redraws the Now line (the drag does not refresh the page itself)
        final int[] shown = {0};
        ChargeSettings.dragTo(low, 175, new Runnable() {
            @Override
            public void run() {
                shown[0]++;
            }
        });
        eq(1, shown[0]);
        near(87.5, low.capacityKwh(), 1e-9);
        check(cs.contains("dragTo(store,halves,showNow);"), "the slider's listener drags through dragTo");
        // the Now line names the capacity the slider shows
        check(ChargeSettings.nowLine(true, 5, 12, true, 10).endsWith("capacity 20 kWh (yours)"), "the Now line is clamped like the slider");
    }

    private static void tidyScreen() throws Exception {
        // Z13: This charge clears the picked session; the History row sets it, and the page build never clears it
        eq(0L, ChargeActivity.selectedAfterThisCharge(1_800_000_000_000L));
        String act = flat("ChargeActivity");
        check(act.contains("selected=ChargeActivity.selectedAfterThisCharge(selected);tab=THIS;build();") || act.contains("selected=selectedAfterThisCharge(selected);tab=THIS;build();"),
                "the This charge tab clears the picked session");
        check(act.contains("selected=start;tab=THIS;build();"), "a History row still opens its session");
        String build = act.substring(act.indexOf("privatevoidbuild()"), act.indexOf("privateViewheader()"));
        check(!build.contains("selected="), "build() never clears the session");
        // C9: Back first, the title, the two folder tabs, Settings at the right edge
        String head = act.substring(act.indexOf("privateViewheader()"), act.indexOf("privateViewsessionPage("));
        check(head.indexOf("\"\u2039Back\"") >= 0 && head.indexOf("\"\u2039Back\"") < head.indexOf("Ui.title(") && head.indexOf("Ui.title(") < head.indexOf("\"Thischarge\"")
                && head.indexOf("\"Thischarge\"") < head.indexOf("\"History\"") && head.indexOf("\"History\"") < head.indexOf("ChargeSettings.BUTTON"), "the bar order is Back, title, tabs, Settings");
        check(head.contains("Ui.featureTab(this,") && head.contains("Ui.markFeatureTab(") && head.contains("newTabLine(") && !head.contains("\"Back\",false"), "the pages use the Settings feature tabs with TabLine");
        // C10: the boxes, Save and the ratios sit in one group that shows only when a charge exists
        check(flat("ChargeSide").contains("emptyCard.setVisibility(none?View.VISIBLE:View.GONE)") && flat("ChargeSide").contains("chargerBox"),
                "the figures group shows with a charge only");
    }

    /** A class's source with comments and string literals taken out, spacing kept. */
    private static String strip(String cls) throws Exception {
        return src(cls).replaceAll("\"(?:\\\\.|[^\"\\\\\n])*\"|'(?:\\\\.|[^'\\\\\n])*'|(?s:/\\*.*?\\*/)|//[^\n]*", "");
    }

    /**
     * Every member of Widgets that can raise or restore the Saved/Undo pill: those whose text calls showBar or an unqualified changing, or restores the
     * stored values, and then every member that calls one of them, until nothing is added.
     */
    private static java.util.Set<String> pillMembers() throws Exception {
        String w = strip("Widgets");
        int open = w.indexOf('{', w.indexOf("class Widgets"));
        java.util.Map<String, String> members = new java.util.LinkedHashMap<>();
        int depth = 1;
        int from = open + 1;
        for (int i = open + 1; i < w.length() && depth > 0; i++) {
            char c = w.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 1) {
                    addMember(members, w.substring(from, i + 1));
                    from = i + 1;
                }
            } else if (c == ';' && depth == 1) {
                from = i + 1;
            }
        }
        java.util.Set<String> raise = new java.util.TreeSet<>();
        Pattern seed = Pattern.compile("(?<![\\w.])(?:showBar|changing)\\(|\\.restore\\(");
        for (Map.Entry<String, String> e : members.entrySet()) {
            if (seed.matcher(e.getValue()).find()) {
                raise.add(e.getKey());
            }
        }
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Map.Entry<String, String> e : members.entrySet()) {
                if (raise.contains(e.getKey())) {
                    continue;
                }
                for (String r : raise) {
                    if (Pattern.compile("(?<![\\w.])(?:new\\s+)?" + r + "\\(").matcher(e.getValue()).find()) {
                        raise.add(e.getKey());
                        grew = true;
                        break;
                    }
                }
                if (grew) {
                    break;
                }
            }
        }
        return raise;
    }

    private static void addMember(java.util.Map<String, String> members, String text) {
        int brace = text.indexOf('{');
        String head = brace < 0 ? text : text.substring(0, brace);
        Matcher cls = Pattern.compile("\\bclass\\s+(\\w+)").matcher(head);
        Matcher call = Pattern.compile("(\\w+)\\s*\\(").matcher(head);
        String name = cls.find() ? cls.group(1) : call.find() ? call.group(1) : null;
        if (name != null) {
            String old = members.get(name);
            members.put(name, old == null ? text : old + text);
        }
    }
}
