package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * The sprint overlay's fit check (designer-02 section 6, ported from proposal-02.html's fitCheck): every width and height on the grid with 0-5 split rows, every
 * meter and timer look. A layout is tested for margins, gaps, shared edges, overlap, the close button and the handles; its texts are tested for the least sizes
 * and for fitting the box they were given, with the table of {@link SprintWidth}. The meters' and timers' own drawing (rings, ticks, needle) is the drawing
 * step's, so it is not here.
 */
final class SprintFit {
    private SprintFit() {
    }

    /** What a sweep found: the sizes it visited, the layouts (one per size and row count) and texts it tested per meter-and-timer pair, and every problem. */
    static final class Result {
        int sizes;
        int layoutsPerPair;
        int pairs;
        /** The sweep meter's draw plans built and checked (one per layout of that look). */
        long plans;
        long layouts;
        long texts;
        final List<String> problems = new ArrayList<>();
    }

    private static void add(List<String> out, String text) {
        if (out.size() < 40) {
            out.add(text);
        }
    }

    /** The gap between two boxes: -1 when they overlap, else the distance between their nearest edges. */
    static double gap(int[] a, int[] b) {
        double dx = Math.max(0, Math.max(a[0] - (b[0] + b[2]), b[0] - (a[0] + a[2])));
        double dy = Math.max(0, Math.max(a[1] - (b[1] + b[3]), b[1] - (a[1] + a[3])));
        boolean overlap = a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
        return overlap ? -1 : Math.sqrt(dx * dx + dy * dy);
    }

    private static List<int[]> blocks(SprintLayout l) {
        List<int[]> out = new ArrayList<>();
        out.add(l.sign);
        out.add(l.close);
        if (l.app != null) {
            out.add(l.app);
        }
        out.add(l.meter);
        out.add(l.clock);
        if (l.head != null) {
            out.add(l.head);
        }
        if (l.splits != null) {
            out.add(l.splits);
        }
        return out;
    }

    private static int dp(SprintLayout l, int v) {
        return Math.round(v * l.density);
    }

    /** A test's plant: changes every layout the sweep builds before it is checked. */
    static java.util.function.Consumer<SprintLayout> mutate;

    /** How many layouts {@link #geometry} has checked; the sweep counts its layouts from this, not from the shape of its loops. */
    private static long checked;

    /** Every geometry problem of one layout, empty when it is right. */
    static List<String> geometry(SprintLayout l) {
        checked++;
        List<String> out = new ArrayList<>();
        String tag = l.name + " " + l.wDp + "x" + l.hDp + " rows " + l.rows + " d" + l.density + ": ";
        int m = l.margin;
        int g = dp(l, Theme.SPRINT_GAP_DP);
        List<int[]> all = blocks(l);
        int left = l.w;
        int top = l.h;
        int right = 0;
        int bottom = 0;
        for (int[] b : all) {
            left = Math.min(left, b[0]);
            top = Math.min(top, b[1]);
            right = Math.max(right, b[0] + b[2]);
            bottom = Math.max(bottom, b[1] + b[3]);
            if (b[2] <= 0 || b[3] <= 0) {
                add(out, tag + "empty block");
            }
        }
        if (left != m || top != m || l.w - right != m || l.h - bottom != m) {
            add(out, tag + "margins " + left + "," + top + "," + (l.w - right) + "," + (l.h - bottom) + " not " + m);
        }
        for (int i = 0; i < all.size(); i++) {
            for (int j = i + 1; j < all.size(); j++) {
                if (gap(all.get(i), all.get(j)) < 0) {
                    add(out, tag + "blocks overlap " + i + " " + j);
                }
            }
        }
        for (int[] a : all) {
            int[] right1 = null;
            int[] below = null;
            for (int[] b : all) {
                if (b == a) {
                    continue;
                }
                boolean yOver = a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
                boolean xOver = a[0] < b[0] + b[2] && b[0] < a[0] + a[2];
                if (yOver && b[0] >= a[0] + a[2] && (right1 == null || b[0] < right1[0])) {
                    right1 = b;
                }
                if (xOver && b[1] >= a[1] + a[3] && (below == null || b[1] < below[1])) {
                    below = b;
                }
            }
            if (right1 != null && right1[0] - (a[0] + a[2]) != g) {
                add(out, tag + "gap " + (right1[0] - (a[0] + a[2])) + " beside, not " + g);
            }
            if (below != null && below[1] - (a[1] + a[3]) != g) {
                add(out, tag + "gap " + (below[1] - (a[1] + a[3])) + " below, not " + g);
            }
        }
        int iw = l.w - 2 * m;
        int sign = l.sign[2];
        int closeW = l.close[2];
        if (l.kind == SprintLayout.STRIP) {
            int sum = sign + g + l.meter[2] + g + l.clock[2] + (l.splits != null ? g + l.splits[2] : 0) + (l.app != null ? g + l.app[2] : 0) + g + closeW;
            if (sum != iw || l.sign[3] != l.h - 2 * m || l.close[3] != l.h - 2 * m || l.app != null && l.app[3] != l.h - 2 * m) {
                add(out, tag + "strip widths sum " + sum + " of " + iw);
            }
            line(out, tag, l);
        } else if (l.kind == SprintLayout.BLOCK || l.kind == SprintLayout.WIDE) {
            int sum = l.meter[2] + g + l.clock[2] + (l.splits != null ? g + l.splits[2] : 0);
            if (sum != iw) {
                add(out, tag + "line widths sum " + sum + " of " + iw);
            }
            line(out, tag, l);
        } else if (l.kind == SprintLayout.PANEL) {
            if (l.meter[2] + g + l.clock[2] != iw) {
                add(out, tag + "panel widths sum");
            }
            if (l.splits != null && (l.splits[0] != l.clock[0] || l.splits[2] != l.clock[2] || l.clock[3] + g + l.splits[3] != l.meter[3])) {
                add(out, tag + "panel column not shared");
            }
        } else {
            int[] stack = l.splits != null ? new int[] {l.clock[2], l.meter[2], l.splits[2]} : new int[] {l.clock[2], l.meter[2]};
            for (int w : stack) {
                if (w != iw) {
                    add(out, tag + "tall column width " + w + " of " + iw);
                }
            }
            int hb = l.h - 2 * m - sign - g;
            if (l.clock[3] + g + l.meter[3] + (l.splits != null ? g + l.splits[3] : 0) != hb) {
                add(out, tag + "tall heights sum");
            }
        }
        int least = dp(l, Theme.SPRINT_CLOSE_DP);
        if (l.close[0] + l.close[2] != l.w - m || l.close[1] != m || l.close[2] < least || l.close[3] < least) {
            add(out, tag + "close " + l.close[2] + "x" + l.close[3] + " at " + l.close[0] + "," + l.close[1]);
        }
        if (l.app == null ? l.kind != SprintLayout.STRIP : (l.app[0] + l.app[2] + g != l.close[0] || l.app[1] != m || l.app[2] != l.close[2] || l.app[3] != l.close[3])) {
            add(out, tag + "app " + java.util.Arrays.toString(l.app) + " not Close's size one gap left of it");
        }
        if (l.sign[2] < dp(l, Theme.SPRINT_SIGN_DP) || l.sign[0] != m || l.sign[1] != m) {
            add(out, tag + "sign");
        }
        List<int[]> grips = new ArrayList<>();
        grips.add(l.gripLeft);
        if ((l.hDp >= Theme.SPRINT_STRIP_H_DP) != (l.gripRight != null)) {
            add(out, tag + "right handle");
        }
        if (l.gripRight != null) {
            grips.add(l.gripRight);
        }
        int clear = dp(l, Theme.SPRINT_GRIP_CLEAR_DP);
        int gripSize = dp(l, Theme.SPRINT_GRIP_DP);
        for (int[] gr : grips) {
            if (gr[2] != gripSize || gr[3] != gripSize || gr[1] + gr[3] != l.h || gr[0] < 0 || gr[0] + gr[2] > l.w) {
                add(out, tag + "handle size or place");
            }
            if (gap(gr, l.close) < clear) {
                add(out, tag + "handle within " + clear + " of close");
            }
            if (l.app != null && gap(gr, l.app) < clear) {
                add(out, tag + "handle within " + clear + " of app");
            }
            if (gap(gr, l.sign) < 0) {
                add(out, tag + "handle meets the sign");
            }
        }
        if (l.again != null) {
            buttons(out, tag, l, grips, clear);
        }
        return out;
    }

    private static void line(List<String> out, String tag, SprintLayout l) {
        int[][] cells = l.splits != null ? new int[][] {l.meter, l.clock, l.splits} : new int[][] {l.meter, l.clock};
        for (int[] c : cells) {
            if (c[1] != l.meter[1] || c[3] != l.meter[3]) {
                add(out, tag + "line blocks differ in top or height");
            }
        }
    }

    private static void buttons(List<String> out, String tag, SprintLayout l, List<int[]> grips, int clear) {
        List<int[]> bt = new ArrayList<>();
        bt.add(l.again);
        if (l.setUp != null) {
            bt.add(l.setUp);
        }
        for (int[] b : bt) {
            if (b[2] < dp(l, Theme.SPRINT_BUTTON_MIN_W_DP) || b[3] < dp(l, Theme.SPRINT_BUTTON_MIN_H_DP)) {
                add(out, tag + "button " + b[2] + "x" + b[3] + " under the least");
            }
            if (b[0] < l.meter[0] || b[1] < l.meter[1] || b[0] + b[2] > l.meter[0] + l.meter[2] || b[1] + b[3] > l.meter[1] + l.meter[3]) {
                add(out, tag + "button outside the meter's place");
            }
            for (int[] gr : grips) {
                if (gap(b, gr) < clear) {
                    add(out, tag + "button within " + clear + " of a handle");
                }
            }
            if (gap(b, l.close) < clear) {
                add(out, tag + "button near close");
            }
            if (l.app != null && gap(b, l.app) < clear) {
                add(out, tag + "button near app");
            }
        }
        if (l.setUp != null && l.setUp[0] - (l.again[0] + l.again[2]) != dp(l, Theme.SPRINT_GAP_DP)) {
            add(out, tag + "buttons not one gap apart");
        }
    }

    private static boolean near(double a, double least) {
        return a >= least - 0.01;
    }

    /** The text problems of one layout for a meter and a timer look; returns through {@code out} and how many texts were tried through the return. */
    static int text(SprintLayout l, int meterLook, int timerLook, List<String> out) {
        double d = l.density;
        String tag = l.name + " " + l.wDp + "x" + l.hDp + " rows " + l.rows + " meter " + meterLook + " timer " + timerLook + ": ";
        int n = 0;
        double mw = l.meter[2] / d;
        double mh = l.meter[3] / d;
        int look = SprintLayout.meterFor(meterLook, mw, mh);
        double sp = SprintLayout.speedPx(look, mw, mh);
        for (String s : Theme.SPRINT_SPEED_TEXTS) {
            n++;
            if (!near(sp, Theme.SPRINT_SPEED_MIN_DP) || SprintWidth.speedEm(s) > SprintWidth.speedEm("888") + 1e-9) {
                add(out, tag + "speed \"" + s + "\" at " + sp + " in " + mw + "x" + mh);
            }
        }
        double cw = l.clock[2] / d;
        double ch = l.clock[3] / d;
        for (String tpl : new String[] {"88.8", "888.8", "88.88", "888.88"}) {
            int t = SprintLayout.timerFor(timerLook, cw, ch, tpl);
            double px = SprintLayout.mainPx(t, cw, ch, tpl);
            n++;
            if (!near(px, Theme.SPRINT_MAIN_MIN_DP)) {
                add(out, tag + "main figure " + tpl + " at " + px + " in " + cw + "x" + ch);
            }
            if (t == SprintLayout.PLAIN || t == SprintLayout.LIGHTS) {
                for (String r : Theme.SPRINT_RESULTS) {
                    if (SprintLayout.template(r).equals(tpl) && SprintWidth.clockDp(r, px) > cw + 0.01) {
                        add(out, tag + "result " + r + " wider than its box");
                    }
                }
            }
        }
        double u0 = SprintLayout.subPx(ch);
        for (String[] list : subLists(l.kind == SprintLayout.STRIP)) {
            n++;
            int at = SprintLayout.firstFit(list, u0, cw, Theme.SPRINT_TEXT_MIN_DP);
            if (!near(SprintWidth.fit(list[at], u0, cw), Theme.SPRINT_TEXT_MIN_DP)) {
                add(out, tag + "line under the clock \"" + list[at] + "\" in " + cw);
            }
        }
        if (l.head != null) {
            double hw = l.head[2] / d;
            for (String s : Theme.SPRINT_LABELS) {
                n++;
                if (!near(SprintWidth.fit(s, Theme.SPRINT_TEXT_MIN_DP, hw), Theme.SPRINT_TEXT_MIN_DP)) {
                    add(out, tag + "measure \"" + s + "\" in head " + hw);
                }
            }
            for (String[] w : Theme.SPRINT_WORDS) {
                n++;
                int at = SprintLayout.firstFit(w, Theme.SPRINT_ROW_MAX_DP, hw, Theme.SPRINT_TEXT_MIN_DP);
                if (!near(SprintWidth.fit(w[at], Theme.SPRINT_ROW_MAX_DP, hw), Theme.SPRINT_TEXT_MIN_DP)) {
                    add(out, tag + "state word \"" + w[at] + "\" in head " + hw);
                }
            }
        }
        if (l.splits != null && l.shown > 0) {
            n += rows(l, timerLook, tag, out);
        }
        for (int i = 0; i < 2; i++) {
            int[] b = i == 0 ? l.again : l.setUp;
            if (b != null) {
                n++;
                String label = i == 0 ? "Again" : "Set up";
                if (!near(SprintWidth.fit(label, Theme.SPRINT_BUTTON_TEXT_DP, b[2] / d - Theme.SPRINT_BUTTON_TEXT_PAD_DP), Theme.SPRINT_TEXT_MIN_DP)) {
                    add(out, tag + "button text " + label);
                }
            }
        }
        return n;
    }

    /** The colours a plan is checked with: one distinct colour per slot. */
    private static final int[] PALETTE = {0xff000001, 0xff000002, 0xff000003, 0xff000004, 0xff000005, 0xff000006, 0xff000007, 0xff000008};

    /** The sweep plan's scene for a check: as much on the board as one scene holds. */
    static SprintSweep.Scene sample() {
        SprintSweep.Scene sc = new SprintSweep.Scene();
        sc.level = 0.5;
        sc.needle = true;
        sc.splits = new double[] {0.25, 0.5, 0.75};
        sc.crossed = 1;
        sc.ghost = 0.6;
        sc.lamps = SprintSweep.LAMPS_ARMED;
        sc.ticks = SprintSweep.ticks(0, 100);
        sc.speed = "888";
        sc.unit = "km/h";
        sc.from = "0";
        sc.to = "100";
        return sc;
    }

    /** The height of the unit's letters ("km/h", no descender) as a share of its size. */
    private static final float LETTER_HEIGHT = 0.72f;

    /** The box a plan op's paint can reach in pixels (a text by the widths of its face in use and its digits' height). */
    static float[] reach(PowerMeter.Op o) {
        if (o.kind == PowerMeter.LINE && !o.round) {
            // a flat-ended line reaches only its end points; the plan's cuts and ticks end on the track's edge
            return new float[] {Math.min(o.x, o.a), Math.min(o.y, o.b), Math.max(o.x, o.a), Math.max(o.y, o.b)};
        }
        if (o.kind != PowerMeter.TEXT) {
            return PowerMeter.bounds(o);
        }
        boolean digits = o.text.matches("[0-9]+");
        float width = (float) (digits ? SprintWidth.set(o.text) : SprintWidth.em(o.text)) * o.a;
        float height = digits ? o.a * Theme.SPRINT_B3_CAP_PCT / Theme.PERCENT : o.a * LETTER_HEIGHT;
        return new float[] {o.x - width / 2, o.y - height / 2, o.x + width / 2, o.y + height / 2};
    }

    /** The sweep meter's plan problems for one layout (none when its box does not draw the sweep); the plan stays inside the meter's box and its speed is at the least size. Returns 1 when a plan was built. */
    static int plan(SprintLayout l, List<String> out) {
        double d = l.density;
        int look = SprintLayout.meterFor(SprintLayout.SWEEP, l.meter[2] / d, l.meter[3] / d);
        if (look != SprintLayout.SWEEP && look != SprintLayout.SWEEP_COMPACT) {
            return 0;
        }
        String tag = l.name + " " + l.wDp + "x" + l.hDp + " rows " + l.rows + " d" + l.density + " sweep " + look + ": ";
        boolean wasSet = false;
        for (PowerMeter.Op o : SprintSweep.plan(look == SprintLayout.SWEEP_COMPACT, l.meter[2], l.meter[3], (float) d, PALETTE, sample())) {
            float[] b = reach(o);
            if (b[0] < -0.51 || b[1] < -0.51 || b[2] > l.meter[2] + 0.51 || b[3] > l.meter[3] + 0.51) {
                add(out, tag + "op " + o.kind + " " + o.text + " outside the box " + java.util.Arrays.toString(b));
            }
            if (o.kind == PowerMeter.TEXT && o.text.equals("888")) {
                wasSet = true;
                if (!near(o.a / d, Theme.SPRINT_SPEED_MIN_DP)) {
                    add(out, tag + "speed at " + o.a / d);
                }
            }
        }
        for (PowerMeter.Op o : SprintSweep.plan(look == SprintLayout.SWEEP_COMPACT, l.meter[2], l.meter[3], (float) d, PALETTE, sample())) {
            if (o.kind == PowerMeter.TEXT && !o.text.equals("888") && !near(o.a / d, Theme.SPRINT_TEXT_MIN_DP)) {
                add(out, tag + "label \"" + o.text + "\" at " + o.a / d + " dp");
            }
        }
        if (!wasSet) {
            add(out, tag + "no speed in the plan");
        }
        return 1;
    }

    private static List<String[]> subs;
    private static List<String[]> subsStrip;

    /** Forgets the lists below, so a changed Theme word list is read again (a plant changes it). */
    static void forget() {
        subs = null;
        subsStrip = null;
    }

    /** The texts that can stand on the line under the clock: in a strip the state word, the measure, and the ± with either; elsewhere the ± or "under". */
    private static List<String[]> subLists(boolean strip) {
        List<String[]> cache = strip ? subsStrip : subs;
        if (cache != null) {
            return cache;
        }
        List<String[]> out = new ArrayList<>();
        if (strip) {
            for (String[] w : Theme.SPRINT_WORDS) {
                out.add(w);
                for (String pm : Theme.SPRINT_PM_TEXTS) {
                    out.add(new String[] {pm + " \u00b7 " + w[0], pm, w[0], w[1]});
                }
            }
            for (String label : Theme.SPRINT_LABELS) {
                out.add(new String[] {label, label.replaceAll(" ?(km/h|mph)$", "")});
            }
            subsStrip = out;
        } else {
            for (String pm : Theme.SPRINT_PM_TEXTS) {
                out.add(new String[] {pm});
            }
            subs = out;
        }
        return out;
    }

    private static int rows(SprintLayout l, int timerLook, String tag, List<String> out) {
        double d = l.density;
        double bw = l.splits[2] / d;
        double bh = l.splits[3] / d;
        double px = SprintLayout.rowPx(bh, l.shown, timerLook == SprintLayout.TOWER);
        int n = 0;
        if (SprintLayout.rowHeight(bh, l.shown) + 0.01 < Theme.SPRINT_ROW_PITCH_DP - Theme.SPRINT_ROW_GAP_DP) {
            add(out, tag + "split row under " + (Theme.SPRINT_ROW_PITCH_DP - Theme.SPRINT_ROW_GAP_DP));
        }
        if (!near(px, Theme.SPRINT_TEXT_MIN_DP)) {
            add(out, tag + "split text at " + px);
        }
        String[][] units = {{"249", "km/h"}, {"130", "mph"}};
        String[][] rowsOf = {{null, null, null}, {"12.3", "0.3", "+1.2"}, {"119.9", "0.3", "+12.3"}, {"5.4", "1", "="}};
        for (String[] u : units) {
            for (boolean ghost : new boolean[] {false, true}) {
                for (String[] r : rowsOf) {
                    for (String value : new String[] {"60", u[0]}) {
                        n++;
                        if (SprintLayout.rowText(bw, px, u[0], value, u[1], ghost, r[0], r[1] == null ? "" : r[1], ghost && r[2] != null ? r[2] : "") == null) {
                            add(out, tag + "split row " + value + " " + u[1] + " " + r[0] + " in " + bw);
                        }
                    }
                }
            }
        }
        return n;
    }

    /**
     * The sweep: every width and height from the given least to greatest on a {@code step} grid, 0-5 rows. Geometry once per layout at {@code density}; the
     * texts for every one of the 25 meter and timer pairs when {@code withText}.
     */
    static Result sweep(int wMin, int wMax, int hMin, int hMax, int step, float density, boolean withText) {
        Result r = new Result();
        forget();
        long before = checked;
        for (int w = wMin; w <= wMax; w += step) {
            for (int h = hMin; h <= hMax; h += step) {
                r.sizes++;
                for (int rows = 0; rows <= 5; rows++) {
                    for (int meter = 0; meter < SprintLayout.LOOKS; meter++) {
                        SprintLayout l = SprintLayout.of(w, h, density, rows, meter);
                        if (mutate != null) {
                            mutate.accept(l);
                        }
                        r.problems.addAll(geometry(l));
                        if (meter == SprintLayout.SWEEP) {
                            r.plans += plan(l, r.problems);
                        }
                        if (withText) {
                            for (int timer = 0; timer < 5; timer++) {
                                r.texts += text(l, meter, timer, r.problems);
                            }
                        }
                    }
                }
            }
        }
        r.layoutsPerPair = (int) ((checked - before) / SprintLayout.LOOKS);
        r.pairs = withText ? SprintLayout.LOOKS * 5 : 0;
        r.layouts = (long) r.layoutsPerPair * (withText ? SprintLayout.LOOKS * 5 : 1);
        if (r.problems.size() > 40) {
            r.problems.subList(40, r.problems.size()).clear();
        }
        return r;
    }
}
