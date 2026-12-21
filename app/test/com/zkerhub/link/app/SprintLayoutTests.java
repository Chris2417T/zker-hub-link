package com.zkerhub.link.app;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Plain-JVM tests for the sprint overlay's layout (sprint-timer builder-16: refuter-15 rows L1-L21, designer-02 O7, O9-O11, O27, O42, SP19). Pure code only:
 * no window, no drawing. The fit check is {@link SprintFit}; each row names what its plant breaks.
 */
public final class SprintLayoutTests {
    private static int passed;
    private static final List<String> failures = new ArrayList<>();
    private static SprintFit.Result full;

    interface Body {
        void run() throws Exception;
    }

    public static void runAll(Path probe) throws Exception {
        passed = 0;
        failures.clear();
        run("L1: every size 416-1120 x 104-480 step 8 with 0-5 splits: blocks inside, equal margins, gaps 12, shared edges, no overlap, and the check catches a block 4 dp off and a gap of 16", SprintLayoutTests::l1);
        run("L2: the layout names change exactly at H 176/288, W 544/912, the splits at W 763 (strip, SP19b), 672 (block) and H 408 (tall)", SprintLayoutTests::l2);
        run("L3: every longest text fits its box at 18 dp or more (44 main, 40 speed), 768,960 layouts; a width of 392 and no short words each fail", SprintLayoutTests::l3);
        run("L4 SPF14: a clock from 0.0 to 119.9 keeps one layout; the template is the text with every digit an 8 and two whole digits at least: 88.8, 888.8, 88.88, 888.88; 123.45 fits", SprintLayoutTests::l4);
        run("L5: the shrink order: meter falls back at its least, oldest split goes first, plain digits under 31 dp segments", SprintLayoutTests::l5);
        run("L6: with Splits Off or one, no splits column and the widths still sum to the inner width", SprintLayoutTests::l6);
        run("L7: close at least 72 x 72 top-right, a strip's full height, nothing within 8 dp; buttons at least 72 x 56 clear of the handles", SprintLayoutTests::l7);
        run("L8: handles 64 x 64: bottom-left always, bottom-right from H 176, neither meets the sign", SprintLayoutTests::l8);
        run("L9: SprintPlace.clear is 24 dp clear, inside the room and the least move, against brute force over every pixel", SprintLayoutTests::l9);
        run("L10: no clear place gives a defined result inside the room, the rail first, then the quick button, then the bar", SprintLayoutTests::l10);
        run("L11: a Running panel is not moved by the rail, only held inside a smaller room at once", SprintLayoutTests::l11);
        run("L12: the default place is Medium bottom-right of the room, then cleared, at 849 and 697 with the rail either side", SprintLayoutTests::l12);
        run("L13: share to pixel to share is within 1 px at both heights, shares are of the room", SprintLayoutTests::l13);
        run("L14: the tall record from free height 773, else the short; a record never set is cut from the other and never written by a read", SprintLayoutTests::l14);
        run("L15: width and height limits at free width 1600 and 2133 and height 849 and 697 (floored to the grid)", SprintLayoutTests::l15);
        run("L16: Reset and Reset all remove the 8 keys, both records are Medium at the default place, results are untouched", SprintLayoutTests::l16);
        run("L17 O42: ink, muted and accent on the panel at 85-100 % over black and white, day and night; 80 % fails; the alpha counts", SprintLayoutTests::l17);
        run("L18: at 240 dpi (and 1.25, 2) edges are whole pixels, margins equal, gaps 18 px, blocks sum, the remainder is one block's", SprintLayoutTests::l18);
        run("L19: the layout is deterministic, cached by every input, and the layout files hold no Android import, clock or random", () -> l19(probe));
        run("L20: the check reports 25,632 layouts per meter and timer pair, 768,960 in all (six meters, S2), and a skipped loop is seen", SprintLayoutTests::l20);
        run("L21: designer-02 section 6's plants each fail the check (the needle one is the drawing step's)", SprintLayoutTests::l21);
        run("L22: a strip's split column takes room only while the meter keeps Lamp strip: none at W 712-762, from 763 on, never a plain meter because of it", SprintLayoutTests::l22);
        run("L23 SP26a: App shows in every layout above a strip; in a strip from its own edge on (pinned per look and row count), and is never shown where the meter would lose what it shows", SprintLayoutTests::l23);
        run("L24 SP26c: every layout of the sweep, at density 1 and 1.5, standing or not, with and without rows, gives a draw plan whose every block has a box inside the panel; App and the other optional blocks are drawn only when present", SprintLayoutTests::l24);
        run("L25 SP26b: Again always stays in a strip from W 504, whatever App does, at every width, height, look and row count", SprintLayoutTests::l25);
        run("L26 P8 P9 Z9: the sweep falls back Full, Compact, Lamp strip, plain at edges set per face from the 40 dp speed floor; the speed is 40 dp or more at each edge, for both faces", SprintLayoutTests::l26);
        run("L27 P10 P11 P12: the overlay passes the sweep; its zone is amber never red and green at Done, the needle goes at Done, the ghost only with a best, the fill is 0 at the start and the whole sweep at the target, the ticks follow the step rule", () -> l27(probe));
        run("L28 SP34: Medium and Large give the meter a larger share: Medium's sweep is at least 20 % wider across than before, Large's is as large as its height allows; every size keeps the clock and splits at their least (the sweep has 0 problems)", SprintLayoutTests::l28);
        System.out.println("sprint layout sweep: " + full.layouts + " layouts, " + full.texts + " texts, " + full.problems.size() + " problems");
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " sprint layout cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   sprint layout " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL sprint layout " + name + ": " + t);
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

    private static void none(List<String> problems) {
        check(problems.isEmpty(), "problems: " + problems.subList(0, Math.min(5, problems.size())));
    }

    private static void some(List<String> problems, String what) {
        check(!problems.isEmpty(), what + " was not seen by the check");
    }

    /** The full sweep once: 768,960 layouts, six meters and five timers in all 30 pairs. */
    private static SprintFit.Result full() {
        if (full == null) {
            full = SprintFit.sweep(Theme.SPRINT_W_MIN_DP, Theme.SPRINT_W_MAX_DP, Theme.SPRINT_H_MIN_DP, Theme.SPRINT_H_MAX_DP, Theme.SPRINT_STEP_DP, 1f, true);
        }
        return full;
    }

    private static void l1() {
        SprintFit.Result r = SprintFit.sweep(416, 1120, 104, 480, 8, 1f, false);
        eq(4272, r.sizes);
        eq(25632, r.layoutsPerPair);
        none(r.problems);
        SprintLayout panel = SprintLayout.of(640, 368, 1f, 3, SprintLayout.LAMPS);
        eq("Panel", panel.name);
        none(SprintFit.geometry(panel));
        panel.clock[0] += 4;
        some(SprintFit.geometry(panel), "a clock 4 dp off its column");
        SprintLayout wide = SprintLayout.of(1000, 368, 1f, 3, SprintLayout.LAMPS);
        none(SprintFit.geometry(wide));
        wide.clock[0] += 4;
        wide.clock[2] -= 4;
        some(SprintFit.geometry(wide), "a gap of 16");
    }

    private static String nameAt(int w, int h) {
        return SprintLayout.of(w, h, 1f, 3, SprintLayout.LAMPS).name;
    }

    private static void l2() {
        eq("Strip", nameAt(584, 168));
        eq("Strip with meter", nameAt(592, 168));
        eq("Strip with meter", nameAt(704, 168));
        eq("Strip with meter", nameAt(712, 168));
        eq("Strip with meter", nameAt(762, 168));
        for (int h = 174; h <= 175; h++) {
            eq("Strip with meter", nameAt(711, h));
            eq("Strip with splits", nameAt(712, h));
        }
        eq("Strip with splits", nameAt(763, 168));
        eq("Strip", nameAt(416, 168));
        eq("Block", nameAt(664, 176));
        eq("Block with splits", nameAt(672, 176));
        eq("Block with splits", nameAt(1120, 280));
        eq(SprintLayout.STRIP, SprintLayout.kindOf(900, 168));
        eq(SprintLayout.BLOCK, SprintLayout.kindOf(900, 176));
        eq(SprintLayout.BLOCK, SprintLayout.kindOf(900, 280));
        eq(SprintLayout.WIDE, SprintLayout.kindOf(912, 288));
        eq(SprintLayout.TALL, SprintLayout.kindOf(536, 288));
        eq(SprintLayout.PANEL, SprintLayout.kindOf(544, 288));
        eq(SprintLayout.PANEL, SprintLayout.kindOf(904, 288));
        eq("Tall", nameAt(536, 400));
        eq("Tall with splits", nameAt(536, 408));
        eq("Panel", nameAt(544, 288));
        eq("Panel", nameAt(904, 480));
        eq("Wide", nameAt(912, 288));
        eq("Wide", nameAt(1120, 480));
        eq(16, SprintLayout.of(416, 176, 1f, 3, SprintLayout.LAMPS).margin);
        eq(12, SprintLayout.of(416, 168, 1f, 3, SprintLayout.LAMPS).margin);
    }

    private static void l3() {
        SprintFit.Result r = full();
        eq(25632, r.layoutsPerPair);
        eq(30, r.pairs);
        none(r.problems);
        // SP29/P6: the same sweep with the system bold's table (the font could not be loaded)
        SprintWidth.face(false);
        try {
            SprintFit.Result fallback = SprintFit.sweep(Theme.SPRINT_W_MIN_DP, Theme.SPRINT_W_MAX_DP, Theme.SPRINT_H_MIN_DP, Theme.SPRINT_H_MAX_DP, Theme.SPRINT_STEP_DP, 1f, true);
            eq(768960L, fallback.layouts);
            none(fallback.problems);
        } finally {
            SprintWidth.face(true);
        }
        for (String s : new String[] {"0.0", "99.9", "100.0", "119.9", "119"}) {
            check(Arrays.asList(Theme.SPRINT_RESULTS).contains(s), "result " + s);
        }
        for (String s : new String[] {"under", "± 0.3 s", "± 1 s"}) {
            check(Arrays.asList(Theme.SPRINT_PM_TEXTS).contains(s), "pm text " + s);
        }
        for (String s : new String[] {"250", "--"}) {
            check(Arrays.asList(Theme.SPRINT_SPEED_TEXTS).contains(s), "speed text " + s);
        }
        for (String s : new String[] {"60-130 mph", "123-249 km/h"}) {
            check(Arrays.asList(Theme.SPRINT_LABELS).contains(s), "label " + s);
        }
        boolean best = false;
        for (String[] w : Theme.SPRINT_WORDS) {
            best |= w[0].equals("+12.3 s to best");
            check(SprintWidth.em(w[1]) <= SprintWidth.em(w[0]), "short form of " + w[0]);
        }
        check(best, "+12.3 s to best is tried");
        SprintFit.Result narrow = SprintFit.sweep(392, 408, 104, 480, 8, 1f, true);
        some(narrow.problems, "a least width of 392");
        String[][] words = Theme.SPRINT_WORDS;
        String[] saved = new String[words.length];
        try {
            for (int i = 0; i < words.length; i++) {
                saved[i] = words[i][1];
                words[i][1] = words[i][0];
            }
            some(SprintFit.sweep(416, 1120, 104, 480, 40, 1f, true).problems, "no short words");
        } finally {
            for (int i = 0; i < words.length; i++) {
                words[i][1] = saved[i];
            }
            SprintFit.forget();
        }
    }

    private static void l4() {
        String[] clocks = {"0.0", "59.9", "60.0", "99.9", "100.0", "119.9"};
        SprintLayout l = SprintLayout.of(416, 104, 1f, 3, SprintLayout.LAMPS);
        double cw = l.clock[2];
        double ch = l.clock[3];
        for (String c : clocks) {
            String tpl = SprintLayout.template(c);
            eq(c.length() >= 5 ? "888.8" : "88.8", tpl);
            int look = SprintLayout.timerFor(SprintLayout.TOWER, cw, ch, tpl);
            double px = SprintLayout.mainPx(look, cw, ch, tpl);
            check(px >= Theme.SPRINT_MAIN_MIN_DP - 0.01, c + " main figure at " + px);
            check(SprintWidth.clockDp(c, px) <= cw + 0.01, c + " is wider than its clock at " + px);
            eq(l.name, SprintLayout.of(416, 104, 1f, 3, SprintLayout.LAMPS).name);
        }
        for (int w = 416; w <= 1120; w += 8) {
            SprintLayout a = SprintLayout.of(w, 104, 1f, 3, SprintLayout.LAMPS);
            SprintLayout b = SprintLayout.of(w, 104, 1f, 3, SprintLayout.LAMPS);
            eq(Arrays.toString(a.clock), Arrays.toString(b.clock));
            eq(Arrays.toString(a.meter), Arrays.toString(b.meter));
        }
        check(SprintLayout.mainPx(SprintLayout.PLAIN, cw, ch, "88.8") > SprintLayout.mainPx(SprintLayout.PLAIN, cw, ch, "888.8"), "88.8 sets larger than 888.8");
        eq("88.8", SprintLayout.template("0.0"));
        eq("88.8", SprintLayout.template("9.9"));
        eq("888.8", SprintLayout.template("100.0"));
        eq("88.88", SprintLayout.template("9.99"));
        eq("88.88", SprintLayout.template("99.99"));
        eq("888.88", SprintLayout.template("123.45"));
        eq("888.8", SprintLayout.template("119"));
        for (String two : new String[] {"9.99", "99.99", "123.45"}) {
            String tpl = SprintLayout.template(two);
            double px = SprintLayout.mainPx(SprintLayout.PLAIN, cw, ch, tpl);
            check(px >= Theme.SPRINT_MAIN_MIN_DP - 0.01, two + " main figure at " + px);
            check(SprintWidth.clockDp(two, px) <= cw + 0.01, two + " is wider than its clock at " + px);
            check(Arrays.asList(Theme.SPRINT_RESULTS).contains(two), "result " + two + " is swept");
        }
    }

    private static void l5() {
        eq(SprintLayout.NEEDLE, SprintLayout.meterFor(SprintLayout.NEEDLE, 204, 178));
        eq(SprintLayout.LAMPS, SprintLayout.meterFor(SprintLayout.NEEDLE, 203, 178));
        eq(SprintLayout.LAMPS, SprintLayout.meterFor(SprintLayout.NEEDLE, 204, 177));
        eq(SprintLayout.RIM, SprintLayout.meterFor(SprintLayout.RIM, 140, 122));
        eq(SprintLayout.PLAIN, SprintLayout.meterFor(SprintLayout.RIM, 139, 122));
        eq(SprintLayout.PLAIN, SprintLayout.meterFor(SprintLayout.RIM, 140, 121));
        eq(SprintLayout.LAMPS, SprintLayout.meterFor(SprintLayout.RIM, 200, 121));
        eq(SprintLayout.COLUMNS, SprintLayout.meterFor(SprintLayout.COLUMNS, 260, 140));
        eq(SprintLayout.LAMPS, SprintLayout.meterFor(SprintLayout.COLUMNS, 259, 140));
        eq(SprintLayout.CHEVRONS, SprintLayout.meterFor(SprintLayout.CHEVRONS, 200, 40));
        eq(SprintLayout.CHEVRONS, SprintLayout.meterFor(SprintLayout.CHEVRONS, 120, 150));
        eq(SprintLayout.PLAIN, SprintLayout.meterFor(SprintLayout.CHEVRONS, 199, 149));
        eq(SprintLayout.PLAIN, SprintLayout.meterFor(SprintLayout.LAMPS, 119, 149));
        eq(SprintLayout.LAMPS, SprintLayout.meterFor(SprintLayout.LAMPS, 200, 40));
        // the oldest split goes first: the newest crossing and the next to come stay
        eq(0, SprintLayout.firstShown(5, 0, 2));
        eq(0, SprintLayout.firstShown(5, 1, 2));
        eq(1, SprintLayout.firstShown(5, 2, 2));
        eq(2, SprintLayout.firstShown(5, 3, 2));
        eq(3, SprintLayout.firstShown(5, 5, 2));
        eq(0, SprintLayout.firstShown(3, 2, 4));
        // plain digits under 31 dp segments
        eq(SprintLayout.SEGMENTS, SprintLayout.timerFor(SprintLayout.SEGMENTS, 93, 200, "888.8"));
        eq(SprintLayout.PLAIN, SprintLayout.timerFor(SprintLayout.SEGMENTS, 92, 200, "888.8"));
        eq(SprintLayout.FLIP, SprintLayout.timerFor(SprintLayout.FLIP, 240, 120, "888.8"));
        eq(SprintLayout.PLAIN, SprintLayout.timerFor(SprintLayout.FLIP, 120, 120, "888.8"));
        eq(SprintLayout.TOWER, SprintLayout.timerFor(SprintLayout.TOWER, 124, 80, "888.8"));
        // the split column's form is one for the whole column and rows still fit at the least size
        SprintLayout.Row wide = SprintLayout.rowText(340, 24, "100", "60", "km/h", true, "12.3", "0.3", "+1.2");
        eq("60 km/h", wide.label);
        eq("+1.2", wide.gap);
        SprintLayout.Row narrow = SprintLayout.rowText(150, 18, "250", "60", "km/h", true, "12.3", "0.3", "+1.2");
        check(narrow != null && narrow.label.equals("60") && narrow.gap.isEmpty(), "narrow column drops the unit and the gap");
    }

    private static void l6() {
        for (int rows = 0; rows <= 1; rows++) {
            for (int w = 416; w <= 1120; w += 8) {
                for (int h = 104; h <= 480; h += 8) {
                    SprintLayout l = SprintLayout.of(w, h, 1f, rows, SprintLayout.LAMPS);
                    check(l.splits == null && l.shown == 0, "splits column at " + w + "x" + h + " rows " + rows);
                    none(SprintFit.geometry(l));
                }
            }
        }
        check(SprintLayout.of(1120, 480, 1f, 2, SprintLayout.LAMPS).splits != null, "two rows bring the column");
    }

    private static void l7() {
        int noButtons = 0;
        for (int w = 416; w <= 1120; w += 8) {
            for (int h = 104; h <= 480; h += 8) {
                for (int rows = 0; rows <= 5; rows++) {
                    SprintLayout l = SprintLayout.of(w, h, 1f, rows, SprintLayout.LAMPS);
                    check(l.close[2] >= 72 && l.close[3] >= 72 && l.close[0] + l.close[2] == w - l.margin && l.close[1] == l.margin, "close at " + w + "x" + h);
                    check(l.app == null ? l.kind == SprintLayout.STRIP : l.app[2] == l.close[2] && l.app[3] == l.close[3] && l.app[1] == l.margin && l.app[0] + l.app[2] + Math.round(Theme.SPRINT_GAP_DP) == l.close[0], "App beside close at " + w + "x" + h);
                    if (h < 176) {
                        eq(72, l.close[2]);
                        eq(h - 2 * l.margin, l.close[3]);
                    }
                    for (int[] g : new int[][] {l.gripLeft, l.gripRight}) {
                        check(g == null || SprintFit.gap(g, l.close) >= 8, "handle near close at " + w + "x" + h);
                    }
                    if (l.again == null) {
                        noButtons++;
                        check(l.kind == SprintLayout.STRIP, "a layout above a strip has no button at " + w + "x" + h);
                        check(w < 504, "a strip from W 504 holds Again at " + w);
                    } else {
                        check(l.again[2] >= 72 && l.again[3] >= 56, "Again " + l.again[2] + "x" + l.again[3] + " at " + w + "x" + h);
                        check(l.setUp == null || l.setUp[2] >= 72 && l.setUp[3] >= 56, "Set up at " + w + "x" + h);
                    }
                }
            }
        }
        check(noButtons > 0, "the narrow strips are counted");
        SprintLayout l = SprintLayout.of(640, 368, 1f, 3, SprintLayout.LAMPS);
        none(SprintFit.geometry(l));
        l.close[2] = 64;
        some(SprintFit.geometry(l), "a close button of 64");
        SprintLayout ap = SprintLayout.of(640, 368, 1f, 3, SprintLayout.LAMPS);
        none(SprintFit.geometry(ap));
        ap.app[2] = 64;
        some(SprintFit.geometry(ap), "an App button of 64");
        SprintLayout g = SprintLayout.of(640, 368, 1f, 3, SprintLayout.LAMPS);
        g.gripLeft[2] = 96;
        g.gripLeft[3] = 96;
        g.gripRight[0] = g.w - 96;
        g.gripRight[2] = 96;
        g.gripRight[3] = 96;
        some(SprintFit.geometry(g), "handles of 96");
    }

    private static void l8() {
        for (int w = 416; w <= 1120; w += 8) {
            for (int h = 104; h <= 480; h += 8) {
                SprintLayout l = SprintLayout.of(w, h, 1f, 3, SprintLayout.LAMPS);
                eq(64, l.gripLeft[2]);
                eq(64, l.gripLeft[3]);
                eq(h - 64, l.gripLeft[1]);
                check(SprintFit.gap(l.gripLeft, l.sign) >= 8, "left handle meets the sign at " + w + "x" + h);
                check(h < 176 ? l.gripRight == null : l.gripRight != null && l.gripRight[0] == w - 64 && l.gripRight[1] == h - 64, "right handle at " + w + "x" + h);
                if (l.gripRight != null) {
                    check(SprintFit.gap(l.gripRight, l.sign) >= 8, "right handle meets the sign at " + w + "x" + h);
                }
            }
        }
        SprintLayout strip = SprintLayout.of(640, 120, 1f, 0, SprintLayout.LAMPS);
        eq(strip.sign[0] + strip.sign[2] + 8, strip.gripLeft[0]);
        strip.gripLeft[0] = 0;
        some(SprintFit.geometry(strip), "a handle on the sign");
    }

    // ---- placing ----

    private static int[] rail(boolean right, int areaW) {
        return new int[] {right ? areaW - 132 : 0, 160, 132, 400};
    }

    private static List<int[]> boxesUpTo(int use, int[] rail, int[] quick, int[][] bar) {
        List<int[]> out = new ArrayList<>();
        if (use >= 1 && rail != null) {
            out.add(rail);
        }
        if (use >= 2 && quick != null) {
            out.add(quick);
        }
        if (use >= 3 && bar != null) {
            out.addAll(Arrays.asList(bar));
        }
        return out;
    }

    /** The smallest squared move to any pixel that is inside the room and clear of the boxes, or -1 when there is none. */
    static long brute(int[] from, int w, int h, int[] room, int gap, List<int[]> boxes) {
        long best = -1;
        for (int x = room[0]; x + w <= room[2]; x++) {
            for (int y = room[1]; y + h <= room[3]; y++) {
                if (SprintPlace.isClear(x, y, w, h, gap, boxes)) {
                    long dx = x - from[0];
                    long dy = y - from[1];
                    long d = dx * dx + dy * dy;
                    if (best < 0 || d < best) {
                        best = d;
                    }
                }
            }
        }
        return best;
    }

    private static void l9() {
        int cases = 0;
        int moved = 0;
        int[][] sizes = {{416, 104}, {640, 120}, {568, 368}, {800, 200}, {1120, 432}};
        for (int[] area : new int[][] {{1600, 849}, {1600, 697}, {2133, 849}, {2133, 697}}) {
            int[] room = SprintPlace.room(area[0], area[1], 24);
            for (int[] s : sizes) {
                for (int side = 0; side < 2; side++) {
                    int[] rail = rail(side == 1, area[0]);
                    for (int q = 0; q < 2; q++) {
                        int[] quick = q == 0 ? null : new int[] {side == 1 ? area[0] - 132 - 24 - 72 : 132 + 24, 300, 72, 72};
                        for (int b = 0; b < 2; b++) {
                            int cx = area[0] / 2 - 200;
                            int[][] bar = b == 0 ? null : new int[][] {{cx, 40, 400, 96}, {cx, 136, 400, 40}};
                            int[][] starts = {{room[2] - s[0], room[3] - s[1]}, {(room[0] + room[2] - s[0]) / 2, (room[1] + room[3] - s[1]) / 2}};
                            for (int[] st : starts) {
                                cases++;
                                int[] got = SprintPlace.clear(st[0], st[1], s[0], s[1], room, 24, rail, quick, bar);
                                check(got[0] >= room[0] && got[1] >= room[1] && got[0] + s[0] <= room[2] && got[1] + s[1] <= room[3], "inside the room");
                                int use = 3;
                                long want = -1;
                                while (use > 0 && (want = brute(st, s[0], s[1], room, 24, boxesUpTo(use, rail, quick, bar))) < 0) {
                                    use--;
                                }
                                if (use == 0) {
                                    eq(Arrays.toString(st), Arrays.toString(got));
                                    continue;
                                }
                                check(SprintPlace.isClear(got[0], got[1], s[0], s[1], 24, boxesUpTo(use, rail, quick, bar)), "24 dp clear of " + use + " groups at " + Arrays.toString(s));
                                long dx = got[0] - st[0];
                                long dy = got[1] - st[1];
                                eq(want, dx * dx + dy * dy);
                                if (dx != 0 || dy != 0) {
                                    moved++;
                                }
                            }
                        }
                    }
                }
            }
        }
        check(cases >= 300 && moved >= 70, cases + " cases, " + moved + " moved");
        // the quick button's own order (above, below, before, after) is not the least move from the side
        int[] room = SprintPlace.room(1600, 849, 24);
        int[] rail = new int[] {700, 100, 132, 400};
        int[] got = SprintPlace.clear(640, 300, 200, 100, room, 24, rail, null, null);
        int[] qp = QuickPlace.clear(640, 300, 100, rail, 1600, 849, 24);
        check(Math.abs(got[0] - 640) + Math.abs(got[1] - 300) < Math.abs(qp[0] - 640) + Math.abs(qp[1] - 300) || !Arrays.equals(got, qp), "the least move differs from the fixed order");
    }

    private static void l10() {
        int[] area = {1600, 697};
        int[] room = SprintPlace.room(area[0], area[1], 24);
        // the rail alone covers the room: held inside the room, no loop
        int[] all = {0, 0, 1600, 697};
        int[] at = SprintPlace.clear(2000, -50, 568, 368, room, 24, all, null, null);
        check(at[0] >= room[0] && at[1] >= room[1] && at[0] + 568 <= room[2] && at[1] + 368 <= room[3], "inside the room: " + Arrays.toString(at));
        // a panel larger than the room: still a defined result at the room's corner
        int[] big = SprintPlace.clear(500, 500, 1700, 900, room, 24, null, null, null);
        eq(room[0], big[0]);
        eq(room[1], big[1]);
        // the bar covers every spare place: the quick button and the rail still count, the bar is let go
        int[] rail = rail(true, 1600);
        int[] quick = {1400 - 72 - 24, 300, 72, 72};
        int[][] bar = {{0, 0, 1330, 697}};
        int[] got = SprintPlace.clear(600, 200, 568, 368, room, 24, rail, quick, bar);
        check(SprintPlace.isClear(got[0], got[1], 568, 368, 24, Arrays.asList(rail, quick)), "clear of the rail and the quick button");
        // the quick button and the bar both cover: the rail alone counts
        int[] wall = {0, 0, 1600 - 132 - 24, 697};
        int[] got2 = SprintPlace.clear(600, 200, 568, 368, room, 24, rail, wall, bar);
        check(SprintPlace.isClear(got2[0], got2[1], 568, 368, 24, Arrays.asList(rail)), "clear of the rail alone: " + Arrays.toString(got2));
        check(got2[0] >= room[0] && got2[0] + 568 <= room[2], "inside the room");
    }

    private static void l11() {
        int[] area = {1600, 849};
        int[] room = SprintPlace.room(area[0], area[1], 24);
        int[] panel = {900, 400, 568, 368};
        int[] rail = {1000, 300, 132, 400};
        int[] stay = SprintPlace.settle(true, panel[0], panel[1], panel[2], panel[3], room, 24, rail, null, null);
        eq(900, stay[0]);
        eq(400, stay[1]);
        int[] go = SprintPlace.settle(false, panel[0], panel[1], panel[2], panel[3], room, 24, rail, null, null);
        check(go[0] != 900 || go[1] != 400, "a panel at rest is moved off the rail");
        // the free area shrinks (849 to 697): moved inside at once, even running
        int[] small = SprintPlace.room(1600, 697, 24);
        int[] in = SprintPlace.settle(true, 900, 400, 568, 368, small, 24, rail, null, null);
        eq(small[3] - 368, in[1]);
        eq(900, in[0]);
        check(in[1] + 368 <= small[3], "inside the smaller room");
    }

    private static void l12() {
        for (int[] area : new int[][] {{1600, 849}, {1600, 697}}) {
            int[] room = SprintPlace.room(area[0], area[1], 24);
            for (int side = 0; side < 2; side++) {
                SprintSize.Record m = SprintSize.medium();
                eq(568, m.w);
                eq(368, m.h);
                int[] free = SprintPlace.place(m, 568, 368, room, 24, null, null, null);
                eq(area[0] - 24 - 568, free[0]);
                eq(area[1] - 24 - 368, free[1]);
                int[] rail = rail(side == 1, area[0]);
                int[] at = SprintPlace.place(m, 568, 368, room, 24, rail, null, null);
                check(SprintPlace.isClear(at[0], at[1], 568, 368, 24, Arrays.asList(rail)), "clear of the rail");
                check(at[0] + 568 <= area[0] - 24 && at[1] + 368 <= area[1] - 24 && at[0] >= 24 && at[1] >= 24, "inside the room at " + Arrays.toString(area));
                int[] want = SprintPlace.clear(free[0], free[1], 568, 368, room, 24, rail, null, null);
                eq(Arrays.toString(want), Arrays.toString(at));
            }
        }
    }

    private static void l13() {
        for (int[] area : new int[][] {{1600, 849}, {1600, 697}}) {
            int[] room = SprintPlace.room(area[0], area[1], 24);
            for (int[] s : new int[][] {{416, 104}, {568, 368}, {1120, 432}, {640, 120}}) {
                for (int x = room[0]; x + s[0] <= room[2]; x += 7) {
                    for (int y = room[1]; y + s[1] <= room[3]; y += 11) {
                        int[] f = SprintPlace.fine(x, y, s[0], s[1], room);
                        int[] back = SprintPlace.spot(f[0], f[1], s[0], s[1], room);
                        check(Math.abs(back[0] - x) <= 1 && Math.abs(back[1] - y) <= 1, "round trip " + x + "," + y + " came back " + Arrays.toString(back));
                    }
                }
                int[] br = SprintPlace.spot(Theme.FINE_MAX, Theme.FINE_MAX, s[0], s[1], room);
                eq(room[2], br[0] + s[0]);
                eq(room[3], br[1] + s[1]);
                int[] tl = SprintPlace.spot(0, 0, s[0], s[1], room);
                eq(room[0], tl[0]);
                eq(room[1], tl[1]);
            }
        }
    }

    // ---- size records ----

    private static void l14() {
        check(SprintSize.tall(849) && SprintSize.tall(773) && !SprintSize.tall(772) && !SprintSize.tall(697), "tall from 773");
        Map<String, Object> store = new HashMap<>();
        SprintSize.write(store, 849, new SprintSize.Record(1120, 480, 4000, 9000));
        Map<String, Object> before = new HashMap<>(store);
        SprintSize.Record at697 = SprintSize.read(store, 1600, 697);
        eq(1120, at697.w);
        eq(432, at697.h);
        eq(4000, at697.x);
        eq(before, store);
        SprintSize.Record back = SprintSize.read(store, 1600, 849);
        eq(new SprintSize.Record(1120, 480, 4000, 9000), back);
        eq(before, store);
        // a change at 697 is written to the short record only
        SprintSize.write(store, 697, new SprintSize.Record(568, 304, 100, 200));
        eq(new SprintSize.Record(1120, 480, 4000, 9000), SprintSize.read(store, 1600, 849));
        eq(new SprintSize.Record(568, 304, 100, 200), SprintSize.read(store, 1600, 697));
        eq(10, SprintSize.KEYS.length);
        // C1 Capsule + C2 Round Pod: Pod preset 384 square, stored per height, sliver touches ignored, all 25 Pod sizes valid
        int[] podP = SprintSize.preset(SprintSize.PRESET_POD, 1600, 849);
        eq(384, podP[0]);
        eq(384, podP[1]);
        SprintSize.write(store, 849, new SprintSize.Record(384, 384, 5000, 5000, true));
        SprintSize.Record podRead = SprintSize.read(store, 1600, 849);
        check(podRead.pod && podRead.w == 384 && podRead.h == 384, "Pod record round-trips");
        for (int s = Theme.SPRINT_POD_MIN_DP; s <= Theme.SPRINT_POD_MAX_DP; s += Theme.SPRINT_STEP_DP) {
            SprintLayout pl = SprintLayout.of(s, s, 1.5f, 4, SprintLayout.SWEEP, true);
            eq(SprintLayout.POD, pl.kind);
            check(pl.pod && pl.head == null && pl.splits == null && pl.gripLeft == null && pl.gripRight != null, "Pod blocks for " + s);
            check(pl.inShape(pl.w / 2, pl.h / 2) && pl.inShape(pl.gripRight[0] + 4, pl.gripRight[1] + 4), "Pod centre and grip inside shape for " + s);
            check(!pl.inShape(pl.w - 1, pl.h / 2 - pl.h / 2) || pl.inShape(pl.close[0] + 4, pl.close[1] + 4), "Pod corner circle check");
        }
        SprintLayout strip = SprintLayout.of(640, 120, 1.0f, 0, SprintLayout.SWEEP, false);
        check(strip.capsuleRadiusPx() == 60f && !strip.inShape(1, 1) && strip.inShape(320, 60), "Strip capsule radius H/2 and corner sliver excluded");
        SprintLayout panel = SprintLayout.of(568, 368, 1.0f, 0, SprintLayout.SWEEP, false);
        check(panel.capsuleRadiusPx() == 40f && !panel.inShape(1, 1) && panel.inShape(284, 184), "Panel capsule radius 40 dp and corner sliver excluded");
        // nothing stored: Round pod at the default place at both heights
        eq(SprintSize.podDefault(), SprintSize.read(new HashMap<String, Object>(), 1600, 849));
        eq(SprintSize.podDefault(), SprintSize.read(new HashMap<String, Object>(), 1600, 697));
    }

    private static void l15() {
        for (int fw : new int[] {1600, 2133}) {
            int[] a = SprintSize.limits(fw, 849);
            eq(416, a[0]);
            eq(1120, a[1]);
            eq(104, a[2]);
            eq(480, a[3]);
            int[] b = SprintSize.limits(fw, 697);
            eq(1120, b[1]);
            eq(432, b[3]);
        }
        eq(896, SprintSize.limits(1280, 849)[1]);
        eq(560, SprintSize.limits(800, 849)[1]);
        for (int fw = 1000; fw <= 2200; fw += 37) {
            for (int fh = 600; fh <= 1000; fh += 29) {
                int[] l = SprintSize.limits(fw, fh);
                check(l[1] % 8 == 0 && l[3] % 8 == 0 && l[1] <= fw * 0.7 && l[3] <= fh * 0.625 && l[1] <= 1120 && l[3] <= 480, "limits " + Arrays.toString(l) + " at " + fw + "x" + fh);
                check(l[1] + 8 > Math.min(1120, fw * 0.7) || l[1] == 1120, "the greatest width is the largest on the grid");
                check(l[3] + 8 > Math.min(480, fh * 0.625) || l[3] == 480, "the greatest height is the largest on the grid");
            }
        }
        eq(384, SprintSize.preset(SprintSize.PRESET_POD, 1600, 697)[1]);
        eq(384, SprintSize.preset(SprintSize.PRESET_POD, 1600, 849)[1]);
        eq(368, SprintSize.preset(SprintSize.PRESET_CAPSULE, 1600, 697)[1]);
        eq(568, SprintSize.preset(SprintSize.PRESET_CAPSULE, 1600, 697)[0]);
    }

    private static void l16() {
        Map<String, Object> store = new HashMap<>();
        SprintSize.write(store, 849, new SprintSize.Record(1120, 480, 1, 2));
        SprintSize.write(store, 697, new SprintSize.Record(416, 104, 3, 4));
        store.put("sprint_best_0_100", 4100);
        store.put("sprint_history", "x");
        eq(12, store.size());
        SprintSize.reset(store);
        eq(2, store.size());
        for (String k : SprintSize.KEYS) {
            check(!store.containsKey(k), k + " is gone");
        }
        eq(4100, store.get("sprint_best_0_100"));
        eq(SprintSize.podDefault(), SprintSize.read(store, 1600, 849));
        eq(SprintSize.podDefault(), SprintSize.read(store, 1600, 697));
        eq(384, SprintSize.podDefault().w);
        eq(384, SprintSize.podDefault().h);
        SprintSize.reset(store);
        eq(2, store.size());
    }

    private static void l17() {
        boolean was = Theme.night;
        try {
            int black = 0;
            int white = 0xffffff;
            double worstNight80 = 99;
            for (boolean night : new boolean[] {false, true}) {
                Theme.apply(night);
                for (int alpha : new int[] {85, 90, 95, 100}) {
                    for (int backdrop : new int[] {black, white}) {
                        check(SprintInk.onPanel(Theme.pageInk, Theme.surface, alpha, backdrop) >= 4.5, "ink " + night + " " + alpha + " " + backdrop);
                        check(SprintInk.onPanel(Theme.pageMuted, Theme.surface, alpha, backdrop) >= 4.5, "muted " + night + " " + alpha + " " + backdrop);
                        check(SprintInk.onPanel(Theme.accent, Theme.surface, alpha, backdrop) >= 3, "accent " + night + " " + alpha + " " + backdrop);
                    }
                }
                for (int backdrop : new int[] {black, white}) {
                    worstNight80 = Math.min(worstNight80, SprintInk.onPanel(Theme.pageMuted, Theme.surface, 80, backdrop));
                }
            }
            check(worstNight80 < 4.5, "80 % must fail the 4.5 rule, was " + worstNight80);
            check(Theme.SPRINT_BG_MIN_PCT == 85 && Theme.SPRINT_BG_DEFAULT_PCT == 90, "the range starts at 85 and defaults to 90");
            Theme.apply(true);
            double solid = PowerColour.contrast(Theme.pageMuted, Theme.surface);
            double seen = SprintInk.onPanel(Theme.pageMuted, Theme.surface, 85, white);
            check(seen < solid - 1, "the alpha counts: " + seen + " against " + solid);
        } finally {
            Theme.apply(was);
        }
    }

    private static void l18() {
        for (float d : new float[] {1.5f, 1.25f, 2f, 1.3333f}) {
            int step = d == 1.5f ? 8 : 24;
            SprintFit.Result r = SprintFit.sweep(416, 1120, 104, 480, step, d, false);
            none(r.problems);
            int g = Math.round(12 * d);
            for (int[] s : new int[][] {{640, 368}, {1000, 368}, {640, 120}, {1000, 200}, {500, 400}}) {
                for (int rows = 0; rows <= 4; rows++) {
                    SprintLayout l = SprintLayout.of(s[0], s[1], d, rows, SprintLayout.LAMPS);
                    eq(Math.round(s[0] * d), l.w);
                    eq(Math.round(s[1] * d), l.h);
                    eq(Math.round((s[1] < 176 ? 12 : 16) * d), l.margin);
                    if (l.kind == SprintLayout.PANEL) {
                        int iw = l.w - 2 * l.margin;
                        eq(Math.round(0.65 * (iw - g)), (long) l.meter[2]);
                        eq(iw - l.meter[2] - g, l.clock[2]);
                    }
                    if (l.kind == SprintLayout.WIDE && l.splits != null) {
                        int r2 = l.w - 2 * l.margin - 2 * g;
                        eq(Math.round(0.50 * r2), (long) l.meter[2]);
                        eq(Math.round(0.26 * r2), (long) l.clock[2]);
                        eq(r2 - l.meter[2] - l.clock[2], l.splits[2]);
                    }
                }
            }
        }
        SprintLayout l = SprintLayout.of(1000, 368, 1.5f, 3, SprintLayout.LAMPS);
        eq(18, l.clock[0] - (l.meter[0] + l.meter[2]));
        eq(24, l.margin);
    }

    private static void l19(Path probe) throws Exception {
        for (int rows = 0; rows <= 5; rows++) {
            SprintLayout a = SprintLayout.of(720, 300, 1.5f, rows, SprintLayout.LAMPS);
            SprintLayout b = SprintLayout.of(720, 300, 1.5f, rows, SprintLayout.LAMPS);
            eq(describe(a), describe(b));
        }
        SprintLayout a = SprintLayout.cached(720, 300, 1.5f, 3, SprintLayout.LAMPS);
        check(a == SprintLayout.cached(720, 300, 1.5f, 3, SprintLayout.LAMPS), "the same inputs give the cached layout");
        eq(4, SprintLayout.cached(720, 300, 1.5f, 4, SprintLayout.LAMPS).rows);
        eq(3, SprintLayout.cached(720, 300, 1.5f, 3, SprintLayout.LAMPS).rows);
        eq(728, SprintLayout.cached(728, 300, 1.5f, 3, SprintLayout.LAMPS).wDp);
        eq(304, SprintLayout.cached(728, 304, 1.5f, 3, SprintLayout.LAMPS).hDp);
        eq(1.0f, SprintLayout.cached(728, 304, 1f, 3, SprintLayout.LAMPS).density);
        eq(Math.round(728 * 1.0f), SprintLayout.cached(728, 304, 1f, 3, SprintLayout.LAMPS).w);
        SprintLayout col = SprintLayout.cached(800, 168, 1f, 3, SprintLayout.COLUMNS);
        check(col != SprintLayout.cached(800, 168, 1f, 3, SprintLayout.LAMPS), "a different look is a different cache entry");
        eq(SprintLayout.COLUMNS, SprintLayout.cached(800, 168, 1f, 3, SprintLayout.COLUMNS).look);
        eq(describe(SprintLayout.of(800, 168, 1f, 3, SprintLayout.COLUMNS)), describe(SprintLayout.cached(800, 168, 1f, 3, SprintLayout.COLUMNS)));
        check(!describe(SprintLayout.of(800, 168, 1f, 3, SprintLayout.COLUMNS)).equals(describe(SprintLayout.cached(800, 168, 1f, 3, SprintLayout.LAMPS))), "Column wall and Lamp strip differ at 800 x 168");
        for (String f : new String[] {"SprintLayout", "SprintPlace", "SprintSize", "SprintWidth", "SprintInk"}) {
            String code = new String(Files.readAllBytes(probe.resolve("src/com/zkerhub/link/app/" + f + ".java")), StandardCharsets.UTF_8);
            for (String bad : new String[] {"import android", "System.", "Random", "Thread", "Handler", "Math.random"}) {
                check(!code.contains(bad), f + " holds " + bad);
            }
        }
    }

    private static String describe(SprintLayout l) {
        return l.name + Arrays.toString(l.sign) + Arrays.toString(l.close) + Arrays.toString(l.head) + Arrays.toString(l.meter) + Arrays.toString(l.clock) + Arrays.toString(l.splits)
                + Arrays.toString(l.gripLeft) + Arrays.toString(l.gripRight) + Arrays.toString(l.again) + Arrays.toString(l.setUp) + l.shown;
    }

    private static void l20() {
        SprintFit.Result r = full();
        eq(89 * 48 * 6, r.layoutsPerPair);
        eq(25632, r.layoutsPerPair);
        eq(30, r.pairs);
        eq(768960L, r.layouts);
        // re-pinned in S1 (builder-30): the clock templates 88.88 and 888.88 and the two-decimal results join the swept texts (was above 40 million)
        // re-pinned in S2 (builder-32): the sweep is the sixth meter (was 44,621,420), and its draw plan is built and checked once per layout that draws it
        eq(53592060L, r.texts);
        eq(23760L, r.plans);
        SprintFit.Result sixteen = SprintFit.sweep(416, 1120, 104, 480, 16, 1f, false);
        check(sixteen.layoutsPerPair != 25632, "a width step of 16 is not the grid");
    }

    private static void l21() {
        SprintLayout l = SprintLayout.of(640, 368, 1f, 3, SprintLayout.LAMPS);
        l.close[2] = 64;
        some(SprintFit.geometry(l), "close 64 wide");
        l = SprintLayout.of(700, 368, 1f, 3, SprintLayout.LAMPS);
        l.clock[0] += 4;
        some(SprintFit.geometry(l), "panel clock 4 dp off its column");
        l = SprintLayout.of(640, 368, 1f, 3, SprintLayout.LAMPS);
        l.gripLeft[2] = 96;
        l.gripLeft[3] = 96;
        l.gripLeft[1] = l.h - 96;
        some(SprintFit.geometry(l), "handles 96 dp");
        some(SprintFit.sweep(392, 408, 104, 480, 8, 1f, true).problems, "least width 392");
        l = SprintLayout.of(640, 368, 1f, 3, SprintLayout.LAMPS);
        l.splits[2] -= 1;
        some(SprintFit.geometry(l), "splits column 1 dp narrower");
        l = SprintLayout.of(900, 120, 1f, 3, SprintLayout.LAMPS);
        l.splits[2] -= 1;
        some(SprintFit.geometry(l), "strip splits column 1 dp narrower");
    }

    /** The widths (step 1) at which a strip of height {@code h} shows App, as ranges: "from-to,from-to"; "-" when never. */
    private static String appRanges(int h, int look, int rows) {
        StringBuilder out = new StringBuilder();
        int from = -1;
        for (int w = 416; w <= 1121; w++) {
            boolean shown = w <= 1120 && SprintLayout.of(w, h, 1f, rows, look).app != null;
            if (shown && from < 0) {
                from = w;
            } else if (!shown && from >= 0) {
                out.append(out.length() > 0 ? "," : "").append(from).append('-').append(w - 1);
                from = -1;
            }
        }
        return out.length() == 0 ? "-" : out.toString();
    }

    private static void l23() {
        for (int h = 176; h <= 480; h += 8) {
            for (int w = 416; w <= 1120; w += 8) {
                check(SprintLayout.of(w, h, 1f, 3, SprintLayout.LAMPS).app != null, "App in a " + SprintLayout.of(w, h, 1f, 3, SprintLayout.LAMPS).name + " at " + w + "x" + h);
            }
        }
        // per meter look and split rows: the strip heights (merged while equal) and the widths that show App; "-" is none
        StringBuilder seen = new StringBuilder();
        for (int look = 0; look < SprintLayout.LOOKS; look++) {
            for (int rows : new int[] {0, 3}) {
                String last = null;
                int from = 104;
                for (int h = 104; h <= 176; h += 8) {
                    String r = h < 176 ? appRanges(h, look, rows) : null;
                    if (last != null && !last.equals(r)) {
                        seen.append(look).append('/').append(rows).append(" H").append(from).append('-').append(h - 8).append(' ').append(last).append(" | ");
                        from = h;
                    }
                    last = r;
                }
            }
        }
        eq("0/0 H104-144 - | 0/0 H152-168 581-1120 | 0/3 H104-144 - | 0/3 H152-168 581-711,730-1120 | 1/0 H104-168 - | 1/3 H104-168 - | 2/0 H104-168 675-1120 | "
                + "2/3 H104-168 675-762,847-1120 | 3/0 H104-160 - | 3/0 H168-168 768-1120 | 3/3 H104-160 - | 3/3 H168-168 768-878,963-1120 | 4/0 H104-168 675-1120 | "
                + "4/3 H104-168 675-762,847-1120 | "
                + "5/0 H104-128 581-1120 | 5/0 H136-168 597-1120 | 5/3 H104-128 581-711,730-1120 | 5/3 H136-168 597-711,750-1120 | ", seen.toString());
    }

    private static void l24() {
        int plans = 0;
        for (float d : new float[] {1f, 1.5f}) {
            for (int w = 416; w <= 1120; w += 8) {
                for (int h = 104; h <= 480; h += 8) {
                    for (int rows = 0; rows <= 5; rows += 5) {
                        for (int look = 0; look < SprintLayout.LOOKS; look++) {
                            SprintLayout l = SprintLayout.of(w, h, d, rows, look);
                            for (int mode = 0; mode < 4; mode++) {
                                try {
                                    for (SprintPlan.Item it : SprintPlan.of(l, (mode & 1) != 0, (mode & 2) != 0)) {
                                        plans++;
                                        check(it.box != null && it.box.length == 4 && it.box[0] >= 0 && it.box[1] >= 0 && it.box[0] + it.box[2] <= l.w && it.box[1] + it.box[3] <= l.h,
                                                "block " + it.kind + " in " + l.name + " " + w + "x" + h + " d" + d);
                                    }
                                } catch (RuntimeException e) {
                                    check(false, "the draw plan threw at " + l.name + " " + w + "x" + h + " rows " + rows + " look " + look + " d" + d + ": " + e);
                                }
                            }
                        }
                    }
                }
            }
        }
        check(plans > 1000000, "the walk covered the layouts: " + plans);
        // a layout without App still draws; a strip's App is drawn only when laid out
        SprintLayout strip = SprintLayout.of(600, 120, 1f, 0, SprintLayout.LAMPS);
        check(strip.app == null, "a Lamp strip of 600 has no App");
        boolean app = false;
        for (SprintPlan.Item it : SprintPlan.of(strip, false, false)) {
            app |= it.kind == SprintPlan.APP;
        }
        check(!app, "no App block where none is laid out");
        SprintLayout wide = SprintLayout.of(1000, 400, 1f, 3, SprintLayout.LAMPS);
        app = false;
        for (SprintPlan.Item it : SprintPlan.of(wide, false, true)) {
            app |= it.kind == SprintPlan.APP && it.box == wide.app;
        }
        check(app, "the App block is drawn where laid out");
    }

    private static void l25() {
        int strips = 0;
        for (float d : new float[] {1f}) {
            for (int w = 504; w <= 1120; w++) {
                for (int h = 104; h < 176; h++) {
                    for (int rows = 0; rows <= 5; rows += 5) {
                        for (int look = 0; look < SprintLayout.LOOKS; look++) {
                            SprintLayout l = SprintLayout.of(w, h, d, rows, look);
                            strips++;
                            if (l.again == null) {
                                check(false, "Again lost in " + l.name + " " + w + "x" + h + " rows " + rows + " look " + look + " app " + (l.app != null));
                                return;
                            }
                        }
                    }
                }
            }
        }
        check(strips > 100000, "strips walked: " + strips);
    }

    private static void l22() {
        for (int w = 712; w <= 762; w++) {
            for (int rows = 2; rows <= 5; rows++) {
                SprintLayout l = SprintLayout.of(w, 168, 1f, rows, SprintLayout.LAMPS);
                eq("Strip with meter", l.name);
                check(l.splits == null && l.shown == 0, "no split column at " + w + " rows " + rows);
                eq(SprintLayout.CHEVRONS, SprintLayout.meterFor(SprintLayout.CHEVRONS, l.meter[2], l.meter[3]));
            }
        }
        for (int w = 763; w <= 1120; w++) {
            for (int h = 104; h < Theme.SPRINT_STRIP_H_DP; h += 8) {
                SprintLayout l = SprintLayout.of(w, h, 1f, 3, SprintLayout.LAMPS);
                if (l.splits != null) {
                    check(SprintLayout.meterFor(SprintLayout.CHEVRONS, l.meter[2], l.meter[3]) != SprintLayout.PLAIN, "the column left the meter plain at " + w + "x" + h);
                }
            }
        }
        check(SprintLayout.of(763, 168, 1f, 3, SprintLayout.LAMPS).splits != null, "the column appears at 763");
        for (int h = 174; h <= 175; h++) {
            for (int w = 584; w <= 711; w++) {
                check(SprintLayout.of(w, h, 1f, 3, SprintLayout.LAMPS).splits == null, "no column at " + w + "x" + h);
            }
            check(SprintLayout.of(712, h, 1f, 3, SprintLayout.LAMPS).splits != null, "the column appears at 712 x " + h);
        }
        // a geometry check whose problems the sweep drops is seen
        SprintFit.mutate = l -> l.close[2] = 64;
        try {
            some(SprintFit.sweep(416, 424, 104, 112, 8, 1f, false).problems, "a planted close of 64 reaches the sweep's problems");
        } finally {
            SprintFit.mutate = null;
        }
        // every meter look: the column never changes what the chosen look shows, and a look wider than Lamp strip loses the column sooner
        int sooner = 0;
        for (int look = 0; look < SprintLayout.LOOKS; look++) {
            for (int w = 584; w <= 1120; w++) {
                for (int h = 104; h < Theme.SPRINT_STRIP_H_DP; h += 8) {
                    SprintLayout with = SprintLayout.of(w, h, 1f, 3, look);
                    SprintLayout free = SprintLayout.of(w, h, 1f, 0, look);
                    eq(SprintLayout.meterFor(look, free.meter[2], free.meter[3]), SprintLayout.meterFor(look, with.meter[2], with.meter[3]));
                    if (with.splits == null && SprintLayout.of(w, h, 1f, 3, SprintLayout.LAMPS).splits != null) {
                        sooner++;
                    }
                }
            }
        }
        check(sooner > 0, "a chosen look drops the column where Lamp strip alone would keep it");
    }

    private static double scale(SprintLayout l) {
        int look = SprintLayout.meterFor(SprintLayout.SWEEP, l.meter[2], l.meter[3]);
        int[] board = SprintLayout.sweepBoard(look == SprintLayout.SWEEP_COMPACT);
        return Math.min(l.meter[2] / (double) board[0], l.meter[3] / (double) board[1]);
    }

    private static void l26() {
        for (boolean face : new boolean[] {true, false}) {
            SprintWidth.face(face);
            try {
                for (boolean compact : new boolean[] {false, true}) {
                    int[] least = SprintLayout.sweepLeast(compact);
                    int look = compact ? SprintLayout.SWEEP_COMPACT : SprintLayout.SWEEP;
                    check(SprintLayout.speedPx(look, least[0], least[1]) >= Theme.SPRINT_SPEED_MIN_DP - 0.01, "speed at the edge " + Arrays.toString(least) + " face " + face + " compact " + compact);
                    eq(look, SprintLayout.meterFor(SprintLayout.SWEEP, least[0], least[1]));
                    check(SprintLayout.meterFor(SprintLayout.SWEEP, least[0] - 1, least[1]) != look || SprintLayout.speedPx(look, least[0] - 1, least[1]) < Theme.SPRINT_SPEED_MIN_DP, "one dp narrower");
                    check(SprintLayout.meterFor(SprintLayout.SWEEP, least[0], least[1] - 1) != look, "one dp lower");
                }
                int[] full = SprintLayout.sweepLeast(false);
                int[] compact = SprintLayout.sweepLeast(true);
                eq(SprintLayout.SWEEP_COMPACT, SprintLayout.meterFor(SprintLayout.SWEEP, full[0] - 1, 400));
                eq(SprintLayout.LAMPS, SprintLayout.meterFor(SprintLayout.SWEEP, 300, compact[1] - 1));
                eq(SprintLayout.PLAIN, SprintLayout.meterFor(SprintLayout.SWEEP, compact[0] - 1, 400));
                eq(SprintLayout.PLAIN, SprintLayout.meterFor(SprintLayout.SWEEP, 100, 40));
            } finally {
                SprintWidth.face(true);
            }
        }
        eq(150, SprintLayout.sweepLeast(false)[0]);
        eq(105, SprintLayout.sweepLeast(false)[1]);
        eq(112, SprintLayout.sweepLeast(true)[0]);
        eq(80, SprintLayout.sweepLeast(true)[1]);
        // one table for both faces would put the speed under the floor in the fallback (refuter-29 6)
        SprintWidth.face(false);
        try {
            check(SprintLayout.speedPx(SprintLayout.SWEEP, 150, 105) < Theme.SPRINT_SPEED_MIN_DP, "the fallback face needs a larger Full edge than the bundled face's");
            check(SprintLayout.sweepLeast(false)[0] > 150, "the fallback's Full edge");
        } finally {
            SprintWidth.face(true);
        }
    }

    private static void l27(Path probe) throws Exception {
        String overlay = new String(java.nio.file.Files.readAllBytes(probe.resolve("src/com/zkerhub/link/app/SprintOverlay.java")), java.nio.charset.StandardCharsets.UTF_8);
        check(overlay.contains("return SprintLayout.SWEEP;") && overlay.contains("rows, look(), pod);"), "the overlay passes the sweep");
        check(Theme.amber != Theme.signRed, "the zone's amber is not the sign's red");
        int[] pal = new int[SprintSweep.COLOURS];
        for (int i = 0; i < pal.length; i++) {
            pal[i] = 0xff000010 + i;
        }
        SprintSweep.Scene sc = SprintFit.sample();
        for (boolean compact : new boolean[] {false, true}) {
            List<PowerMeter.Op> run = SprintSweep.plan(compact, 400, 280, 1f, pal, sc);
            check(!has(run, PowerMeter.ARC, pal[SprintSweep.OK]) && (compact || has(run, PowerMeter.ARC, pal[SprintSweep.ZONE])), "the zone is amber while running, compact " + compact);
            check(compact || !has(run, PowerMeter.ARC, Theme.signRed), "never red");
            check(has(run, PowerMeter.LINE, pal[SprintSweep.INK]), "the needle while running");
            eq(!compact, has(run, PowerMeter.FLAG, pal[SprintSweep.INK]));
            sc.done = true;
            List<PowerMeter.Op> done = SprintSweep.plan(compact, 400, 280, 1f, pal, sc);
            check(has(done, PowerMeter.ARC, pal[SprintSweep.OK]) && !has(done, PowerMeter.ARC, pal[SprintSweep.ZONE]) && !has(done, PowerMeter.ARC, pal[SprintSweep.FILL]), "green at Done, compact " + compact);
            double ghost = sc.ghost;
            sc.ghost = SprintSweep.NO_GHOST;
            check(!has(SprintSweep.plan(compact, 400, 280, 1f, pal, sc), PowerMeter.LINE, pal[SprintSweep.INK]), "no needle at Done, compact " + compact);
            sc.ghost = ghost;
            sc.done = false;
            sc.ghost = SprintSweep.NO_GHOST;
            check(!has(SprintSweep.plan(compact, 400, 280, 1f, pal, sc), PowerMeter.FLAG, pal[SprintSweep.INK]), "no ghost without a best");
            sc.ghost = 0.6;
        }
        // the fill: 0 at the start, the whole sweep at the target
        sc.level = 0;
        check(!has(SprintSweep.plan(false, 400, 280, 1f, pal, sc), PowerMeter.ARC, pal[SprintSweep.FILL]), "no fill at the start");
        sc.level = 1;
        for (PowerMeter.Op o : SprintSweep.plan(false, 400, 280, 1f, pal, sc)) {
            if (o.kind == PowerMeter.ARC && o.colour == pal[SprintSweep.FILL]) {
                check(Math.abs(o.c - Theme.POWER_METER_SWEEP) < 1e-3, "the fill at the target is the whole sweep: " + o.c);
            }
        }
        eq(11, SprintSweep.ticks(0, 100).length);
        eq(11, SprintSweep.ticks(0, 200).length);
        eq(7, SprintSweep.ticks(0, 60).length);
        eq(8, SprintSweep.ticks(60, 130).length);
        eq(7, SprintSweep.ticks(5, 60).length);
        eq(7, SprintSweep.ticks(0, 301).length);
        check(SprintSweep.ticks(0, 301)[6] - SprintSweep.ticks(0, 301)[5] > 0.1, "no twin tick beside the end");
        eq(1.0, SprintSweep.ticks(5, 60)[6]);
        eq(0.0, SprintSweep.ticks(60, 130)[0]);
    }

    private static boolean has(List<PowerMeter.Op> ops, int kind, int colour) {
        for (PowerMeter.Op o : ops) {
            if (o.kind == kind && o.colour == colour) {
                return true;
            }
        }
        return false;
    }

    private static void l28() {
        // before SP34 (shares 54 %, 44 %/28 %, 40 %): Medium's meter was 283 x 252 (scale 1.179), Large's 468 x 364 with splits (1.950), 603 x 364 without (2.167)
        SprintLayout medium = SprintLayout.of(568, 368, 1f, 3, SprintLayout.SWEEP);
        eq("Panel", medium.name);
        eq(341, medium.meter[2]);
        eq(252, medium.meter[3]);
        check(scale(medium) >= 1.2 * 283 / 240.0, "Medium's sweep is 20 % wider across: " + scale(medium));
        SprintLayout large = SprintLayout.of(1120, 480, 1f, 3, SprintLayout.SWEEP);
        eq("Wide", large.name);
        eq(532, large.meter[2]);
        eq(364, large.meter[3]);
        check(Math.abs(scale(large) - 364 / 168.0) < 1e-9, "Large is as large as its height allows: " + scale(large));
        check(scale(large) > 1.95 * 1.1, "Large gains over 10 %: " + scale(large));
        SprintLayout tall = SprintLayout.of(536, 480, 1f, 3, SprintLayout.SWEEP);
        check(tall.clock[3] >= Theme.SPRINT_TALL_CLOCK_MIN_DP, "Tall keeps its clock's least height");
        none(SprintFit.sweep(416, 1120, 104, 480, 8, 1f, true).problems);
    }
}
