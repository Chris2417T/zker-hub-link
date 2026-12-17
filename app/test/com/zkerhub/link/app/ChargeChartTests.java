package com.zkerhub.link.app;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Plain-JVM tests for the charge chart (charging-page brief 33; CP42): the chart opens with Power and Battery %, the peak mark and where its text goes,
 * the Peak chip's stored choice, and the touch rule for the vertical line. Expected values are written out here, not read from the classes.
 */
public final class ChargeChartTests {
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
        passed = 0;
        failures.clear();
        run("CP42 the chart opens with Power and Battery %; a kept choice wins", ChargeChartTests::defaultMask);
        run("CP42 the peak: the first of the highest samples; flat, none, zero, first, last", ChargeChartTests::peakIndex);
        run("CP42 the peak text: above when it fits, else beside, inside the plot, clear of the top edge and the legend", ChargeChartTests::placement);
        run("CP42 the Peak chip is stored and on by default", ChargeChartTests::stored);
        run("CP42 touch: first touch shows and follows; a touch on a showing line hides it unless it moves past the slop; cancel hides nothing", ChargeChartTests::touch);
        run("CP42 the source: no dots at the start and end percentages, nothing allocated for the peak in onDraw, the Peak chip", ChargeChartTests::source);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " chart cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   charge chart " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL charge chart " + name + ": " + t);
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

    private static ChargeMath.Pt pt(long t, double kw) {
        return new ChargeMath.Pt(t, 400, kw * 2.5, kw);
    }

    private static List<ChargeMath.Pt> list(double... kws) {
        List<ChargeMath.Pt> out = new ArrayList<>();
        for (int i = 0; i < kws.length; i++) {
            out.add(pt(i * 60_000L, kws[i]));
        }
        return out;
    }

    private static void defaultMask() {
        eq(9, ChargePlot.MASK_DEFAULT);
        check(ChargePlot.hasSeries(ChargePlot.MASK_DEFAULT, ChargePlot.POWER) && ChargePlot.hasSeries(ChargePlot.MASK_DEFAULT, ChargePlot.PERCENT), "power and percent");
        check(!ChargePlot.hasSeries(ChargePlot.MASK_DEFAULT, ChargePlot.VOLTS) && !ChargePlot.hasSeries(ChargePlot.MASK_DEFAULT, ChargePlot.AMPS), "no volts, no amps");
    }

    private static void peakIndex() {
        eq(2, ChargePlot.peakIndex(list(10, 50, 244.5, 100, 244.5, 30)));
        eq(0, ChargePlot.peakIndex(list(50, 50, 50)));
        eq(-1, ChargePlot.peakIndex(new ArrayList<ChargeMath.Pt>()));
        eq(-1, ChargePlot.peakIndex(list(0, 0, 0)));
        eq(-1, ChargePlot.peakIndex(list(Double.NaN, Double.NaN)));
        eq(0, ChargePlot.peakIndex(list(120, 80, 20)));
        eq(3, ChargePlot.peakIndex(list(20, 80, 100, 120)));
        eq(1, ChargePlot.peakIndex(list(Double.NaN, 5, 3)));
    }

    private static final float L = 50, T = 28, R = 849, B = 300, W = 120, ASC = 14, DESC = 4, PAD = 4, DOT = 5;

    private static ChargePeak place(float x, float y) {
        ChargePeak p = new ChargePeak();
        p.place(x, y, W, ASC, DESC, PAD, DOT, L, T, R, B);
        return p;
    }

    private static void inside(ChargePeak p) {
        check(p.plateL >= L && p.plateR <= R && p.plateT >= T && p.plateB <= B, "plate inside the plot: " + p.plateL + "," + p.plateT + "," + p.plateR + "," + p.plateB);
        check(p.dotY - DOT >= T, "the dot clear of the legend above the top edge");
        check(p.textX >= p.plateL && p.textX + W <= p.plateR, "text inside its plate");
        check(Math.abs((p.plateR - p.plateL) - (W + 2 * PAD)) < 0.01, "plate width");
    }

    private static void placement() {
        ChargePeak mid = place(400, 150);
        inside(mid);
        check(mid.plateB <= mid.dotY - DOT, "above the dot");
        check(Math.abs((mid.plateL + mid.plateR) / 2 - 400) < 0.01, "centred on the dot");
        // peak at the top of the axis: no room above, so beside, to the right, and the dot is not on the legend
        ChargePeak top = place(400, T);
        inside(top);
        check(top.plateL >= 400 + DOT, "beside, right");
        check(top.dotY == T + DOT, "dot kept clear of the legend");
        // at the top and near the right edge: beside on the left
        ChargePeak topRight = place(R - 10, T);
        inside(topRight);
        check(topRight.plateR <= R - 10 - DOT, "beside, left");
        // first sample, left edge, mid height: above, kept inside on the left
        ChargePeak first = place(L, 150);
        inside(first);
        check(first.plateL == L, "kept inside on the left");
        // last sample, right edge: kept inside on the right
        ChargePeak last = place(R, 150);
        inside(last);
        check(last.plateR == R, "kept inside on the right");
        // first sample at the top left: beside to the right
        ChargePeak topLeft = place(L, T);
        inside(topLeft);
        check(topLeft.plateL > L, "beside right of the first sample");
        // near the floor
        inside(place(400, B));
        // exactly as high as it fits above
        float fitsY = T + DOT + PAD + (ASC + DESC + 2 * PAD);
        ChargePeak edge = place(400, fitsY);
        check(edge.plateB <= edge.dotY - DOT && edge.plateT >= T, "above at the limit");
        ChargePeak under = place(400, fitsY - 1);
        check(under.plateL >= 400 + DOT, "beside one pixel under the limit");
        // the baseline sits inside the plate
        check(mid.baseY - ASC >= mid.plateT && mid.baseY + DESC <= mid.plateB, "text inside plate vertically");
    }

    private static void stored() {
        ChargeScreenTests.MemoryPrefs mem = new ChargeScreenTests.MemoryPrefs();
        ChargeStore.Prefs prefs = new ChargeStore.Prefs(mem);
        check(prefs.peakMark(), "on by default");
        prefs.setPeakMark(false);
        check(!new ChargeStore.Prefs(mem).peakMark(), "off is kept");
        prefs.setPeakMark(true);
        check(new ChargeStore.Prefs(mem).peakMark(), "on is kept");
    }

    private static void touch() {
        ChargeTouch t = new ChargeTouch(10);
        check(!t.visible(), "no line at first");
        t.down(100);
        check(t.visible() && t.x() == 100, "touch down shows it");
        t.move(130);
        check(t.visible() && t.x() == 130, "and it follows");
        t.up();
        check(t.visible() && t.x() == 130, "lifting keeps it");
        // line showing: a tap hides it
        t.down(200);
        check(t.visible() && t.x() == 130, "down changes nothing yet");
        t.move(205);
        check(t.visible() && t.x() == 130, "within the slop changes nothing");
        check(t.up(), "a tap reports a change");
        check(!t.visible(), "a tap hides it");
        // a drag from a showing line moves it and keeps it
        t.down(50);
        t.up();
        check(t.visible() && t.x() == 50, "shown again");
        t.down(60);
        t.move(80);
        check(t.visible() && t.x() == 80, "past the slop it moves with the finger");
        t.move(61);
        check(t.x() == 61, "and goes on following");
        t.up();
        check(t.visible() && t.x() == 61, "lifting after a move keeps it");
        // cancel hides nothing
        t.down(70);
        t.cancel();
        check(t.visible() && t.x() == 61, "cancel on a showing line leaves it");
        ChargeTouch fresh = new ChargeTouch(10);
        fresh.down(30);
        fresh.cancel();
        check(fresh.visible() && fresh.x() == 30, "cancel on a new touch hides nothing");
        // after a cancel the next gesture starts clean
        fresh.down(90);
        fresh.up();
        check(!fresh.visible(), "a tap after a cancel hides it");
        // exactly the slop is not past it
        ChargeTouch edge = new ChargeTouch(10);
        edge.down(0);
        edge.up();
        edge.down(100);
        edge.move(110);
        edge.up();
        check(!edge.visible(), "a move of exactly the slop is a tap");
    }

    private static String read(String name) throws Exception {
        Path p = Paths.get("app/src/com/zkerhub/link/app/" + name);
        if (!java.nio.file.Files.exists(p)) {
            p = Paths.get("src/com/zkerhub/link/app/" + name);
        }
        return new String(java.nio.file.Files.readAllBytes(p), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static void source() throws Exception {
        String view = read("ChargePlotView.java");
        check(!view.contains("startPct, Theme.CHARGE_PERCENT") && !view.contains("endPct, Theme.CHARGE_PERCENT"), "the start and end dots are gone");
        int draw = view.indexOf("protected void onDraw");
        int touch = view.indexOf("public boolean onTouchEvent");
        String onDraw = view.substring(draw, touch);
        check(!onDraw.contains("new ") && !onDraw.contains("String.valueOf") && !onDraw.contains(" + \" kW\""), "nothing allocated in onDraw");
        check(onDraw.contains("peakChip") && onDraw.contains("peakText"), "the mark is drawn from the built text");
        String act = read("ChargeActivity.java");
        check(act.contains("\"Peak\"") && act.contains("setPeakMark"), "the Peak chip");
        check(act.indexOf("\"Battery %\"") < act.indexOf("\"Peak\""), "after Battery %");
        check(act.contains("MASK_DEFAULT"), "the default mask");
    }
}
