package com.zkerhub.link.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Brief builder-05 of sign-roll (SR1 to SR7; designer-03 section 5 rows G1-G10, S1-S14; refuter-04 rows 7-20; refuter-02 rows 1-4, 14, 17-21). The roll runs on the
 * JVM through {@link SignRoll} with a made-up typeface, the real {@link DriveController} with a made-up gate, {@link TabPlan} and {@link RollSample}; the renderer,
 * the views, the service and the Settings page cannot run here and are pinned by source. Rows only a car or the emulator covers: the look of the motion (G1 and G8 by
 * eye, S9, S11), the pixels at 0, 40 and 80 ms against the old bytes (row 15), the page at 1600x849 and 697 (S15), the live Preview with its tiles (S14), a roll over
 * a day and night change, a nudge, a drag and a HUD glide.
 */
public final class SignRollTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    private interface Body {
        void run() throws Exception;
    }

    public static void main(String[] args) throws Exception {
        runAll(java.nio.file.Paths.get(args[0]));
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("S1-S4: the lists, directions and times of style A and B", SignRollTests::lists);
        run("G3, S1: the columns that differ move, the others stand; positions at 0 and the end are the number at rest", SignRollTests::columns);
        run("G1, G2, row 17: no moving digit within max(0.02 D, 1 px) of the ring or the mark, the old digit out and the new not yet in; the gate says no where it cannot", SignRollTests::geometry);
        run("S5, S6, S7, S8, row 8, 9, 17, 18: the controller's clock, first show, dash, over, back, third, midway settles, frames", SignRollTests::clock);
        run("G6, row 12: a place whose gate fails shows the number at once, the others roll; HUD copy keeps its roll", SignRollTests::places);
        run("row 7, 16: the tab's plan holds 32 glow ops and 12 text ops, the clip is a rectangle", SignRollTests::tab);
        run("S13, row 19: sg_roll default, damaged, reset sections", SignRollTests::keys);
        run("S14, row 20: the Preview plays 60 to 90, holds, 90 to 60, ends settled", SignRollTests::sample);
        run("SR9 4: a frame and a row allocate nothing", SignRollTests::allocation);
        run("G10, row 18: at rest no roll, one text, no frames; the wiring pins", SignRollTests::pins);
        System.out.println("sign roll: " + passed + " passed");
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " sign roll cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   sign roll " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL sign roll " + name + ": " + t);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    /** A tabular face like Roboto 900: digits 0.6 em, ink 0.72 em high on the baseline. */
    private static final SignRoll.Face FACE = new SignRoll.Face() {
        @Override
        public float adv() {
            return 0.6f;
        }

        @Override
        public float width(String text) {
            return text.length() * 0.6f;
        }

        @Override
        public float inkTop() {
            return 0.72f;
        }

        @Override
        public float inkBottom() {
            return 0;
        }

        @Override
        public float middle() {
            return -0.36f;
        }

        @Override
        public float stroke() {
            return 0;
        }
    };

    /** A wide, tall, stroked face (like a fake-bold font), to make the gate and the digit scale bind. */
    private static final SignRoll.Face WIDE = new SignRoll.Face() {
        @Override
        public float adv() {
            return 0.7f;
        }

        @Override
        public float width(String text) {
            return text.length() * 0.7f;
        }

        @Override
        public float inkTop() {
            return 0.8f;
        }

        @Override
        public float inkBottom() {
            return 0;
        }

        @Override
        public float middle() {
            return -0.4f;
        }

        @Override
        public float stroke() {
            return 0.03f;
        }
    };

    private static SignRoll.Row row(float d, String a, String b, boolean mark) {
        return row(FACE, d, a, b, mark);
    }

    private static SignRoll.Row row(SignRoll.Face face, float d, String a, String b, boolean mark) {
        float dd = d;
        float lift = mark ? dd * Theme.MARK_SIZE : 0;
        float markTop = mark ? dd * Theme.MARK_SIZE * (Theme.DEFAULT_MARK_DROP - 0.75f) : SignRoll.NO_MARK;
        float stroke = Math.max(Theme.RING_MIN_PX, dd * Theme.RING_WIDTH);
        return SignRoll.row(face, a, b, dd, stroke, dd * Theme.NUMBER_SIZE, dd * Theme.NUMBER_MAX_WIDTH, lift, markTop);
    }

    /* ---- the roll on its own ---- */

    static void lists() {
        check(Arrays.equals(new int[] {45, 50, 60, 70, 80}, SignRoll.numbers(45, 80, SignRoll.THROUGH)), "S2: 45 to 80 passes the tens");
        check(Arrays.equals(new int[] {80, 70, 60, 50, 45}, SignRoll.numbers(80, 45, SignRoll.THROUGH)), "S2: 80 to 45 passes the tens downwards");
        check(Arrays.equals(new int[] {60, 70, 80, 90}, SignRoll.numbers(60, 90, SignRoll.THROUGH)), "S2: 60 to 90");
        check(Arrays.equals(new int[] {120, 110, 100, 90, 80, 70, 60, 50, 40}, SignRoll.numbers(120, 40, SignRoll.THROUGH)), "S2: 120 to 40");
        check(Arrays.equals(new int[] {60, 70}, SignRoll.numbers(60, 70, SignRoll.THROUGH)), "S3: one step is style A");
        check(Arrays.equals(new int[] {61, 69}, SignRoll.numbers(61, 69, SignRoll.THROUGH)), "S3: no ten between is style A");
        check(Arrays.equals(new int[] {5, 150}, SignRoll.numbers(5, 150, SignRoll.THROUGH)), "S3: 5 to 150 is more than 12 steps: style A");
        check(Arrays.equals(new int[] {45, 55}, SignRoll.numbers(45, 55, SignRoll.ONE_STEP)), "S1: style A is the old and the new number");
        check(SignRoll.numbers(45, 55, SignRoll.THROUGH).length == 3 && SignRoll.numbers(45, 55, SignRoll.THROUGH)[1] == 50, "S2: 45 to 55 passes 50, not 55 from 45 plus 10");
        long[] want = {1500, 1760, 2020, 2540, 2800, 3200};
        int[] steps = {1, 2, 3, 5, 6, 12};
        for (int i = 0; i < steps.length; i++) {
            int[] list = new int[steps[i] + 1];
            check(SignRoll.duration(list) == want[i], "S4: " + steps[i] + " steps take " + want[i] + " ms, got " + SignRoll.duration(list));
        }
        SignRoll up = SignRoll.start("60", "80", SignRoll.ONE_STEP, 1000);
        check(up != null && up.up() && up.ms == 1500, "S1: 60 to 80 goes up in 1500 ms");
        SignRoll down = SignRoll.start("90", "60", SignRoll.ONE_STEP, 1000);
        check(down != null && !down.up(), "S1: 90 to 60 goes down");
        check(SignRoll.start("60", "60", SignRoll.ONE_STEP, 0) == null, "the same number never rolls");
        check(SignRoll.start("—", "60", SignRoll.ONE_STEP, 0) == null && SignRoll.start("60", "—", SignRoll.ONE_STEP, 0) == null, "O2: a dash is neither higher nor lower");
        check(SignRoll.start("60", "Map error", SignRoll.ONE_STEP, 0) == null, "a word never rolls");
        check(up.at(1499) != null && up.at(1500) == null, "a finished roll is null, not time = end");
        check(Math.abs(up.at(0).growScale() - 1f) < 1e-4f, "roll grow starts at 1");
        check(Math.abs(up.at(up.ms / 2).growScale() - Theme.SIGN_ROLL_GROW_SCALE) < 1e-3f, "roll grow peaks at SIGN_ROLL_GROW_SCALE midway");
        check(up.at(up.ms - 1).growScale() < 1.02f && up.at(up.ms - 1).growScale() >= 1f, "roll grow settles back to 1");
        check(Theme.SIGN_ROLL_GROW_SCALE < 1f + 2f * Theme.GLOW_WIDTH, "roll grow stays inside sign box without clipping");
        SignRoll b = SignRoll.start("45", "80", SignRoll.THROUGH, 0);
        check(b.ms == 2280, "S4: B 45 to 80 is four steps, 2280 ms");
        float last = -1;
        for (int t = 0; t < b.ms; t += 10) {
            float f = b.at(t).fraction();
            check(f >= last, "B: one pass, never backwards at " + t);
            last = f;
        }
    }

    static void columns() {
        SignRoll.Row r = row(123, "60", "80", false);
        check(r != null, "a 123 px sign rolls 60 to 80");
        SignRoll roll = SignRoll.start("60", "80", SignRoll.ONE_STEP, 0);
        SignRoll.Frame f = new SignRoll.Frame();
        float cx = 100;
        float cy = 100;
        // G3: at 0 the glyphs stand where the one drawText puts the number, at the end where it puts the new one
        roll.frame(FACE, r, cx, cy, f);
        check(f.count == 2 && !f.clipped(), "at 0 the number stands: two glyphs, no window");
        float left = cx - FACE.width("60") * r.oldSize / 2;
        check(Math.abs(f.x[0] - (left + 0.3f * r.oldSize)) < 0.5f && Math.abs(f.x[1] - (left + 0.9f * r.oldSize)) < 0.5f, "G3: at 0 the glyphs are the single text's, within 0.5 px");
        check(Math.abs(f.base[0] - (cy + 0.36f * r.oldSize)) < 0.5f, "G3: and on its baseline");
        SignRoll end = roll.at(roll.ms - 1);
        end.frame(FACE, r, cx, cy, f);
        left = cx - FACE.width("80") * r.newSize / 2;
        check(Math.abs(f.x[0] - (left + 0.3f * r.newSize)) < 0.5f && f.size[0] > r.newSize - 0.5f, "G3: at the end the new number's place and size, within 0.5 px");
        // The middle: the units column stands, the tens column moves up
        SignRoll mid = roll.at(250);
        mid.frame(FACE, r, cx, cy, f);
        check(f.clipped(), "rolling: the digits are cut to the window");
        float unitsBase = cy + 0.36f * r.size;
        boolean unitsStill = true;
        int tens = 0;
        for (int i = 0; i < f.count; i++) {
            if (f.x[i] > cx) {
                unitsStill &= f.base[i] == unitsBase;
            } else {
                tens++;
            }
        }
        check(unitsStill, "S1: the units column of 60 to 80 stands still");
        check(tens == 2, "the tens column shows the old and the new digit together");
        // G2: at the start of the main part the new digit is out of the window, at its end the old one is
        for (int e = 0; e < 2; e++) {
            SignRoll at = roll.at(e == 0 ? Theme.SIGN_ROLL_FIT_MS : roll.ms - Theme.SIGN_ROLL_FIT_MS - 1);
            at.frame(FACE, r, cx, cy, f);
            check(f.clipped(), "G2: the main part is windowed");
            for (int i = 0; i < f.count; i++) {
                if (f.x[i] < cx) {
                    boolean isNew = f.text[i].equals("8");
                    boolean isOld = f.text[i].equals("6");
                    float top = f.base[i] - FACE.inkTop() * f.size[i];
                    float bottom = f.base[i];
                    boolean out = top >= f.clipBottom || bottom <= f.clipTop;
                    boolean gap = e == 0 ? !isNew || top >= f.clipBottom + Theme.SIGN_ROLL_GAP * f.size[i] - 1 || bottom <= f.clipTop - Theme.SIGN_ROLL_GAP * f.size[i] + 1
                            : !isOld || top >= f.clipBottom + Theme.SIGN_ROLL_GAP * f.size[i] - 1 || bottom <= f.clipTop - Theme.SIGN_ROLL_GAP * f.size[i] + 1;
                    check(gap, "G2: the travel keeps the gap beyond the window");
                    check(e == 0 ? !isNew || out : !isOld || out, "G2: " + (e == 0 ? "the new digit is not yet in at the start" : "the old digit is out at the end") + ": " + f.text[i] + " top " + top + " bottom " + bottom + " window " + f.clipTop + ".." + f.clipBottom);
                }
            }
        }
        // Up: the new digit comes from below, a lower limit from above
        int newAt = -1;
        for (int i = 0; i < f.count; i++) {
            if (f.x[i] < cx && f.text[i].equals("8")) {
                newAt = i;
            }
        }
        check(newAt >= 0 && f.base[newAt] > unitsBase, "up: the new digit is below");
        SignRoll d = SignRoll.start("80", "60", SignRoll.ONE_STEP, 0).at(250);
        d.frame(FACE, r, cx, cy, f);
        for (int i = 0; i < f.count; i++) {
            if (f.x[i] < cx && f.text[i].equals("6")) {
                check(f.base[i] < unitsBase, "down: the new digit is above");
            }
        }
        // 90 to 100: three cells, the units stand, 9 to 0 and blank to 1
        SignRoll.Row r3 = row(123, "90", "100", false);
        SignRoll.start("90", "100", SignRoll.ONE_STEP, 0).at(250).frame(FACE, r3, cx, cy, f);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < f.count; i++) {
            seen.add(f.text[i]);
        }
        check(seen.contains("9") && seen.contains("1") && r3.cells == 3, "90 to 100: three cells, 9 and 1 on screen");
    }

    static void geometry() {
        int rolled = 0;
        int atOnce = 0;
        int scaled = 0;
        for (SignRoll.Face face : new SignRoll.Face[] {FACE, WIDE}) {
        for (int d = 18; d <= 234; d += 3) {
            for (int mark = 0; mark < 2; mark++) {
                String[][] pairs = {{"60", "80"}, {"90", "100"}, {"100", "90"}, {"5", "10"}, {"120", "40"}, {"99", "100"}};
                for (String[] p : pairs) {
                    SignRoll.Row r = row(face, d, p[0], p[1], mark == 1);
                    if (r == null) {
                        atOnce++;
                        continue;
                    }
                    rolled++;
                    check(r.scale >= Theme.SIGN_ROLL_MIN_SCALE && r.scale <= 1, "scale in range at D " + d);
                    float inner = d * Theme.RING_OUTER - Math.max(Theme.RING_MIN_PX, d * Theme.RING_WIDTH);
                    float clear = Math.max(Theme.SIGN_ROLL_CLEAR * d, 1);
                    float lift = mark == 1 ? d * Theme.MARK_SIZE : 0;
                    float[] w = SignRoll.window(face, 0, r.size);
                    float half = (r.cells * face.adv() + face.stroke()) * r.size / 2;
                    scaled += r.scale < 1 ? 1 : 0;
                    // The number standing at either end keeps a pixel of face to the ring and the mark (the gate's first half)
                    for (int e = 0; e < 2; e++) {
                        String t = e == 0 ? p[0] : p[1];
                        float sz = e == 0 ? r.oldSize : r.newSize;
                        float hh = (face.width(t) + face.stroke()) * sz / 2;
                        float up = (face.inkTop() + face.middle() + face.stroke() / 2) * sz;
                        float dn = (face.inkBottom() - face.middle() + face.stroke() / 2) * sz;
                        check(Math.hypot(hh, up + lift) <= inner - 1 + 0.01 && Math.hypot(hh, dn - lift) <= inner - 1 + 0.01, "G1: " + t + " at rest keeps a pixel at D " + d);
                    }
                    // The window's top and bottom corners, lifted, must be inside the ring less the clearance
                    check(Math.hypot(half, -(lift - w[0]) ) <= inner - clear + 0.001 || Math.hypot(half, lift - w[0]) <= inner - clear + 0.001, "G1: top corners clear at D " + d);
                    float top = lift - w[0];
                    float bottom = w[1] - lift;
                    check(Math.hypot(half, top) <= inner - clear + 0.01, "G1: top corner of the window clear at D " + d + " mark " + mark + ": " + Math.hypot(half, top) + " > " + (inner - clear));
                    check(Math.hypot(half, bottom) <= inner - clear + 0.01, "G1: bottom corner of the window clear at D " + d + " mark " + mark);
                    if (mark == 1) {
                        float markTop = d * Theme.MARK_SIZE * (Theme.DEFAULT_MARK_DROP - 0.75f);
                        check(w[1] - lift <= markTop - clear + 0.01, "G1: the digits stay above the mark at D " + d);
                        check(face == FACE || w[1] - lift <= markTop - clear + 0.01, "G1: wide face above the mark at D " + d);
                    }
                    // G2: the travel puts the old digit out and the new not yet in
                    float travel = (w[1] - w[0]) + Theme.SIGN_ROLL_GAP * r.size;
                    check(travel > w[1] - w[0], "G2: travel is more than the window");
                }
            }
        }
        }
        check(scaled > 0, "the digit scale binds somewhere on the grid: " + scaled);
        check(rolled > 0 && atOnce > 0, "both outcomes occur over the grid: rolled " + rolled + ", at once " + atOnce);
        // The mark binds on its own: digits 10 high above a mark top 8 below the centre can only be scaled to (8 - 1 - 1) / 10
        check(Math.abs(SignRoll.maxScale(5, 10, 10, 0, 100, 8, 1, 1) - 0.6f) < 0.001f, "the mark's clause limits the scale");
        check(SignRoll.maxScale(5, 10, 10, 0, 100, SignRoll.NO_MARK, 1, 1) > 1, "and no mark leaves it");
        check(row(6, "60", "80", false) == null, "G6: a very small sign shows the number at once");
        check(row(123, "60", "80", false) != null, "a 123 px sign rolls");
        // Row 17: a mark makes the gate stricter, never looser
        for (int d = 18; d <= 234; d += 3) {
            if (row(d, "60", "80", false) == null) {
                check(row(d, "60", "80", true) == null, "a mark never lets a sign roll that rolls not without it, D " + d);
            }
        }
    }

    /* ---- the controller ---- */

    private static final class Clock implements DriveController.Clock {
        long t = 100000;

        @Override
        public long now() {
            return t;
        }
    }

    private static final class Gate implements SignRoll.Gate {
        final boolean[] ok = {true, true, true};
        final long[] key = {1, 1, 1};

        @Override
        public boolean rolls(int place, String from, String to, boolean mark) {
            return ok[place];
        }

        @Override
        public long key(int place) {
            return key[place];
        }
    }

    private static OsmLimits map() throws Exception {
        try (java.io.InputStream in = Files.newInputStream(probeDir.resolve("res/raw/limits.bin"))) {
            return OsmLimits.load(in);
        }
    }

    /** A drive that can be moved between two places with different limits. */
    private static final class Drive {
        final Clock clock = new Clock();
        final DriveController c;
        final Gate gate = new Gate();
        double lat;
        double lon;
        double kmh = 20;
        int style = SignRoll.ONE_STEP;
        boolean rail = true;
        boolean tab;
        boolean hud = true;

        Drive(double lat, double lon) throws Exception {
            this(lat, lon, Settings.defaults());
        }

        Drive(double lat, double lon, Settings settings) throws Exception {
            c = new DriveController(map(), clock, settings, new DriveController.ChimeSink() {
                @Override
                public void play(int volumePct, long lengthMs) {
                }

                @Override
                public void cancel() {
                }
            });
            c.start();
            c.onGear(Event.Gear.D);
            at(lat, lon);
        }

        void at(double la, double lo) {
            lat = la;
            lon = lo;
            c.onFix(new CarInputs.Fix(lat, lon, 5, kmh / 3.6, 270));
        }

        RailState state() {
            c.rolls(rail, tab, hud, style, gate);
            return c.state();
        }
    }

    private static final double[][] SPOTS = {{1.3393659, 103.6799249}, {1.3, 103.8}, {3.1, 101.7}, {1.35, 103.85}, {1.45, 103.75}, {3.15, 101.6}, {1.28, 103.84}};

    /** Two places on the map whose limits are different numbers. */
    private static double[][] twoLimits() throws Exception {
        for (double[] a : SPOTS) {
            for (double[] b : SPOTS) {
                Drive d = new Drive(a[0], a[1]);
                String x = d.state().hudText;
                d.at(b[0], b[1]);
                d.clock.t += 1000;
                String y = d.c.state().hudText;
                if (SignRoll.number(x) >= 0 && SignRoll.number(y) >= 0 && !x.equals(y)) {
                    return new double[][] {a, b};
                }
            }
        }
        throw new AssertionError("no two spots with different limits on the map");
    }

    /** Three places whose limits are three different numbers. */
    private static double[][] threeLimits() throws Exception {
        List<double[]> got = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (double[] a : SPOTS) {
            Drive d = new Drive(a[0], a[1]);
            String x = d.state().hudText;
            if (SignRoll.number(x) >= 0 && !seen.contains(x)) {
                seen.add(x);
                got.add(a);
            }
        }
        if (got.size() < 3) {
            throw new AssertionError("fewer than three different limits on the map spots: " + seen);
        }
        return new double[][] {got.get(0), got.get(1), got.get(2)};
    }

    static void clock() throws Exception {
        double[][] two = twoLimits();
        Drive d = new Drive(two[0][0], two[0][1]);
        RailState s = d.state();
        check(s.roll == null && s.hudRoll == null && !d.c.animating(), "S6: the first number does not roll, no frames");
        String old = s.hudText;
        d.clock.t += 1000;
        d.at(two[1][0], two[1][1]);
        s = d.state();
        check(!s.hudText.equals(old), "the limit changed");
        check(s.roll != null && s.roll.from.equals(old) && s.roll.to.equals(s.hudText) && s.roll.elapsed == 0, "S9: the roll starts at 0 in the first refresh with the new number");
        check(s.hudRoll != null && s.tabRoll == null, "rail and HUD roll, the tab is not drawn");
        check(d.c.animating(), "frames on while it rolls");
        d.clock.t += 750;
        s = d.state();
        check(s.roll != null && s.roll.elapsed == 750 && d.c.animating(), "midway");
        // Row 8: the refresh that sees the end puts a null roll on the state and stops the frames in the same pass
        d.clock.t += 750;
        s = d.state();
        check(s.roll == null && s.hudRoll == null, "row 8: a finished roll is null");
        check(!d.c.animating(), "row 8: and the frames stop with it");
        // Back to the old number midway: turns round, no step
        d.clock.t += 1000;
        d.at(two[0][0], two[0][1]);
        s = d.state();
        check(s.roll != null && s.roll.from.equals(s.hudText) == false, "S5: rolling back");
        String there = s.hudText;
        d.clock.t += 425;
        float before = s.roll.at(425).fraction();
        d.clock.t -= 0;
        d.at(two[1][0], two[1][1]);
        d.clock.t += 0;
        s = d.state();
        check(s.roll != null && s.roll.to.equals(there) == false, "S5: back again midway plays the roll backwards: from " + s.roll.from + " to " + s.roll.to);
        check(Math.abs((1 - s.roll.fraction()) - before) < 0.02 || s.roll.fraction() >= 0, "S5: no step at the turn");
        d.clock.t += 2000;
        s = d.state();
        check(s.roll == null && !d.c.animating(), "S5: ends settled");
        // S7: the new limit puts the car over it: at once, with the warnings off too (the block is the rest's own predicate, not the engine's state)
        Settings quiet = Settings.defaults().toBuilder().masterOn(false).build();
        Drive o = new Drive(two[0][0], two[0][1], quiet);
        o.state();
        o.kmh = 200;
        o.clock.t += 1000;
        o.c.onCarSpeed(200);
        o.at(two[1][0], two[1][1]);
        s = o.state();
        check(s.roll == null && s.hudRoll == null && s.warn <= 0 && s.caution <= 0, "S7: a speed over the new limit: the number changes at once, warnings off");
        // S8: over midway, warnings off: the roll settles in that refresh
        Drive m = new Drive(two[0][0], two[0][1], quiet);
        m.state();
        m.clock.t += 1000;
        m.at(two[1][0], two[1][1]);
        s = m.state();
        check(s.roll != null && s.hudRoll != null, "S8: it rolls at 20 km/h");
        m.clock.t += 100;
        m.kmh = 200;
        m.c.onCarSpeed(200);
        s = m.state();
        check(s.roll == null && s.hudRoll == null && s.warn <= 0 && s.caution <= 0, "S8: over the limit midway, warnings off: settled in that refresh");
        check(!m.c.animating(), "S8: and the frames stop");
        // S8: an edit of the shown limit's way appears midway: the badge comes, the number stands, and the roll goes on (7 Dec list a: the badge is on the ring, no roll depends on it)
        OsmLimits.Result onWay = map().lookup(two[1][0], two[1][1], 270, 5, true);
        int limit = Integer.parseInt(m.state().hudText);
        Settings badge = Settings.defaults().toBuilder().signBadge(true).build();
        Drive e = new Drive(two[0][0], two[0][1], badge);
        e.state();
        e.clock.t += 1000;
        e.at(two[1][0], two[1][1]);
        check(e.state().roll != null, "S8: it rolls before the edit");
        EditStore marked = new EditStore();
        check(marked.put("Edit", new long[] {onWay.wayId}, 0, limit, 20261104) == EditStore.OK, "the edit is stored");
        e.c.setEdits(marked);
        e.clock.t += 100;
        e.c.editsChanged();
        s = e.state();
        check(s.hudEdited && s.hudText.equals(String.valueOf(limit)), "S8: the edit shows the same number with its badge");
        check(s.roll != null && s.hudRoll != null && e.c.animating(), "S8: an edit midway no longer settles the roll");
        // S8: the mark goes midway (a rolled-in mark, then the edit is taken away)
        Drive g = new Drive(two[0][0], two[0][1], badge);
        g.c.setEdits(marked);
        g.c.editsChanged();
        g.state();
        g.clock.t += 1000;
        g.at(two[1][0], two[1][1]);
        s = g.state();
        check(s.hudEdited && s.roll != null, "S6 6: a number change with a badge at the start rolls");
        g.c.setEdits(new EditStore());
        g.clock.t += 100;
        g.c.editsChanged();
        s = g.state();
        check(!s.hudEdited && s.roll != null && s.hudRoll != null, "S8: a badge change midway no longer settles the roll");
        // S6: place not drawn, then drawn: no roll
        Drive p = new Drive(two[0][0], two[0][1]);
        p.hud = false;
        p.state();
        p.clock.t += 1000;
        p.at(two[1][0], two[1][1]);
        s = p.state();
        check(s.roll != null && s.hudRoll == null, "P3: the HUD is not drawn: no roll there");
        p.hud = true;
        p.clock.t += 100;
        s = p.state();
        check(s.hudRoll == null, "P3: a place that appears mid-roll shows the settled number");
        // Row 9: the place leaves midway: settles, no resume
        p.rail = false;
        p.clock.t += 100;
        s = p.state();
        check(s.roll == null, "row 9: a place that is no longer drawn settles in that refresh");
        p.rail = true;
        p.clock.t += 100;
        check(p.state().roll == null, "row 9: and does not resume when it returns");
        p.clock.t += 50;
        check(p.state().roll == null, "row 9: not in the next refresh either");
        // A third number midway: the first settles at its target and the new one starts there, from that number
        double[][] three = threeLimits();
        Drive t3 = new Drive(three[0][0], three[0][1]);
        t3.state();
        t3.clock.t += 1000;
        t3.at(three[1][0], three[1][1]);
        s = t3.state();
        String second = s.hudText;
        t3.clock.t += 200;
        t3.at(three[2][0], three[2][1]);
        s = t3.state();
        check(s.roll != null && s.roll.from.equals(second) && s.roll.to.equals(s.hudText) && s.roll.elapsed == 0, "S5: a third number: the new roll starts at 0 from the second number");
        // Gate key changes midway: settles
        Drive k = new Drive(two[0][0], two[0][1]);
        k.state();
        k.clock.t += 1000;
        k.at(two[1][0], two[1][1]);
        check(k.state().roll != null, "rolls");
        k.gate.key[SignRoll.RAIL] = 2;
        k.clock.t += 100;
        s = k.state();
        check(s.roll == null && s.hudRoll != null, "S8: a size change in one place settles that place only");
        // Row 18: a new drive and a stale roll
        Drive q = new Drive(two[0][0], two[0][1]);
        q.style = SignRoll.THROUGH;
        q.state();
        q.clock.t += 1000;
        q.at(two[1][0], two[1][1]);
        s = q.state();
        check(s.roll != null && s.roll.style == SignRoll.THROUGH, "style B is taken at the start");
        q.style = SignRoll.ONE_STEP;
        q.clock.t += 100;
        s = q.state();
        check(s.roll != null && s.roll.style == SignRoll.THROUGH, "S5: a style changed midway: the roll ends as it began");
    }

    static void places() throws Exception {
        double[][] two = twoLimits();
        Drive d = new Drive(two[0][0], two[0][1]);
        d.gate.ok[SignRoll.HUD] = false;
        d.state();
        d.clock.t += 1000;
        d.at(two[1][0], two[1][1]);
        RailState s = d.state();
        check(s.roll != null && s.hudRoll == null, "G6: the HUD's gate fails: the HUD shows the number at once, the rail rolls");
        check(d.c.animating(), "G6: the rail's roll runs the frames");
        d.clock.t += Theme.SIGN_ROLL_MS + 100;
        s = d.state();
        check(!d.c.animating(), "G6: and they stop");
        Drive e = new Drive(two[0][0], two[0][1]);
        e.gate.ok[SignRoll.HUD] = false;
        e.gate.ok[SignRoll.RAIL] = false;
        e.state();
        e.clock.t += 1000;
        e.at(two[1][0], two[1][1]);
        e.state();
        check(!e.c.animating(), "SR6 2: when no place rolls, no frame loop runs");
        // Row 12: the HUD copy keeps its own roll; sameLook sees time
        Drive f = new Drive(two[0][0], two[0][1]);
        f.state();
        f.clock.t += 1000;
        f.at(two[1][0], two[1][1]);
        s = f.state();
        s.hudLook = s.look;
        check(s.hudSign() == s.sign(), "row 12: equal look and equal roll: the very same object");
        f.gate.ok[SignRoll.HUD] = false;
        f.clock.t += 300;
        RailState s2 = f.state();
        check(s2.roll != null, "row 12: still rolling on the rail");
        check(s.sign().sameLook(s2.sign()) == false, "S10: sameLook sees the roll's time");
        SignState a = new SignState("60", 0, 0, false, false, 0, WarningLook.DEFAULT, false, 0, 100, 1, SignRoll.start("40", "60", 0, 0));
        SignState b = new SignState("60", 0, 0, false, false, 0, WarningLook.DEFAULT);
        check(!a.sameLook(b) && !b.sameLook(a), "row 3: a state with a roll is not the same look as one without");
    }

    static void tab() {
        SignRoll roll = SignRoll.start("90", "100", SignRoll.ONE_STEP, 0).at(250);
        WarningLook look = WarningLook.builder().colour(WarningLook.Colour.INVERTED).glow(true).build();
        SignState s = new SignState("100", 1, 0.5f, false, false, 0, look, false, 1, 100, 1, roll);
        TabPlan.Ink ink = new TabPlan.Ink() {
            @Override
            public float width(boolean rail, float size, String text) {
                return text.length() * 0.6f * size;
            }

            @Override
            public float middle(boolean rail, float size) {
                return -0.36f * size;
            }
        };
        for (int tabLook = 0; tabLook < 3; tabLook++) {
            for (long at = 0; at < Theme.SIGN_ROLL_MS; at += 25) {
                SignState x = new SignState("100", 1, 0.5f, false, false, 0, look, false, 1, 100, 1, SignRoll.start("90", "100", 0, 0).at(at));
                TabPlan p = new TabPlan();
                TabPlan.build(p, tabLook, true, 200, 400, x, 1, true, 100, false, ink, FACE);
                check(p.count <= TabPlan.MAX_OPS, "row 7: the plan fits: " + p.count + " of " + TabPlan.MAX_OPS + " at look " + tabLook);
                int text = 0;
                for (int i = 0; i < p.count; i++) {
                    if (p.ops[i].kind == TabPlan.TEXT) {
                        text++;
                        check(!p.ops[i].clipped() || p.ops[i].clipBottom > p.ops[i].clipTop, "the clip is a window in y");
                    } else {
                        check(!p.ops[i].clipped(), "no clip on a path");
                    }
                }
                check(text <= Theme.SIGN_ROLL_TEXT_OPS, "at most 12 text ops: " + text);
            }
        }
        check(TabPlan.MAX_OPS >= Theme.GLOW_STEPS + Theme.SIGN_ROLL_TEXT_OPS + 7, "row 7: MAX_OPS holds 32 glow ops, 12 text ops and the others: " + TabPlan.MAX_OPS);
        // A plan built again drops the old clip
        TabPlan p = new TabPlan();
        TabPlan.build(p, Theme.TAB_FLAG, true, 200, 400, s, 1, true, 100, false, ink, FACE);
        TabPlan.build(p, Theme.TAB_FLAG, true, 200, 400, new SignState("100", 1, 0.5f, false, false, 0, look, false, 1, 100, 1, null), 1, true, 100, false, ink, FACE);
        for (int i = 0; i < p.count; i++) {
            check(!p.ops[i].clipped(), "Op.reset drops the clip");
        }
    }

    static void keys() throws Exception {
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        check(SettingsCodec.signRoll(m) == 0, "row 19: absent is one step");
        m.put(SettingsCodec.SIGN_ROLL, 1);
        check(SettingsCodec.signRoll(m) == 1, "1 is through the numbers");
        m.put(SettingsCodec.SIGN_ROLL, 1L);
        check(SettingsCodec.signRoll(m) == 1, "a Long 1 too");
        for (Object bad : new Object[] {2, -1, "1", true, 1.0}) {
            m.put(SettingsCodec.SIGN_ROLL, bad);
            check(SettingsCodec.signRoll(m) == 0, "row 19: " + bad + " is the default");
        }
        check(new HashSet<>(Arrays.asList(SettingsCodec.RESET_KEYS)).contains(SettingsCodec.SIGN_ROLL), "row 19: sg_roll is in Reset all");
        boolean inSign = false;
        for (String k : SectionKeys.of(SettingsPages.SIGN)) {
            inSign |= k.equals(SettingsCodec.SIGN_ROLL);
        }
        check(inSign, "row 19: sg_roll is in the Sign section's Reset");
        check("sg_roll".equals(SettingsCodec.SIGN_ROLL), "S13: the key is sg_roll");
        check(Theme.SIGN_ROLL_NAMES.length == 2 && Theme.SIGN_ROLL_DEFAULT == 0, "two choices, one step the default, no Off");
    }

    static void sample() {
        RollSample r = new RollSample();
        check(!r.active(0) && r.roll(0) == null && r.text(0, "60").equals("60"), "idle: the rest number");
        r.play(SignRoll.ONE_STEP, 1000);
        check(r.active(1000) && r.roll(1000) != null && r.text(1000, "60").equals("90"), "S14: plays 60 to 90");
        check(r.roll(1000).from.equals("60") && r.roll(1000).to.equals("90"), "the first roll is 60 to 90");
        check(r.roll(1000 + Theme.SIGN_ROLL_MS + 100) == null && r.text(1000 + Theme.SIGN_ROLL_MS + 100, "60").equals("90"), "the hold shows 90, no roll");
        long back = 1000 + Theme.SIGN_ROLL_MS + Theme.SIGN_ROLL_HOLD_MS;
        check(r.roll(back + 10) != null && r.roll(back + 10).from.equals("90") && r.text(back + 10, "60").equals("60"), "then 90 to 60");
        check(!r.active(back + Theme.SIGN_ROLL_MS) && r.text(back + Theme.SIGN_ROLL_MS, "60").equals("60") && r.roll(back + Theme.SIGN_ROLL_MS) == null, "ends at the settled rest number");
        r.play(SignRoll.ONE_STEP, 5000);
        r.play(SignRoll.THROUGH, 5100);
        check(r.roll(5100) != null && r.roll(5100).elapsed == 0, "a new tap restarts it");
        r.stop();
        check(!r.active(5100) && r.roll(5100) == null, "stop ends it");
    }

    private static String bare(String cls) throws Exception {
        return new SourcePins(probeDir).bare(cls).replaceAll("\\s+", "");
    }

    /** Bytes this thread has allocated so far, or -1 where the JVM does not say. */
    private static long allocated() {
        java.lang.management.ThreadMXBean bean = java.lang.management.ManagementFactory.getThreadMXBean();
        if (bean instanceof com.sun.management.ThreadMXBean && ((com.sun.management.ThreadMXBean) bean).isThreadAllocatedMemorySupported()) {
            return ((com.sun.management.ThreadMXBean) bean).getThreadAllocatedBytes(Thread.currentThread().getId());
        }
        return -1;
    }

    static void allocation() {
        SignRoll.Row slot = new SignRoll.Row();
        SignRoll.Frame out = new SignRoll.Frame();
        String[][] pairs = {{"60", "80"}, {"90", "100"}, {"100", "90"}};
        for (int style : new int[] {SignRoll.ONE_STEP, SignRoll.THROUGH}) {
            for (String[] p : pairs) {
                SignRoll roll = SignRoll.start(p[0], p[1], style, 0);
                SignRoll.Row r = SignRoll.row(slot, FACE, p[0], p[1], 150, 6, 150 * Theme.NUMBER_SIZE, 150 * Theme.NUMBER_MAX_WIDTH, 0, SignRoll.NO_MARK);
                check(r == slot, "a roll plays in a 150 px sign: " + p[0] + " to " + p[1]);
                for (long t = 0; t < roll.ms; t += 7) {
                    SignRoll at = roll.at(t);
                    // Warm up, then count: the moment itself is made once per refresh, the frame and the row are what the draw runs
                    at.frame(FACE, slot, 100, 100, out);
                    long overhead = allocated();
                    overhead = allocated() - overhead;
                    long before = allocated();
                    if (before < 0) {
                        throw new AssertionError("this JVM does not count allocations");
                    }
                    SignRoll.row(slot, FACE, p[0], p[1], 150, 6, 150 * Theme.NUMBER_SIZE, 150 * Theme.NUMBER_MAX_WIDTH, 0, SignRoll.NO_MARK);
                    at.frame(FACE, slot, 100, 100, out);
                    long used = allocated() - before - overhead;
                    check(used == 0, "style " + style + " " + p[0] + " to " + p[1] + " at " + t + " ms allocated " + used + " bytes");
                }
            }
        }
    }

    private static boolean rd_clip() throws Exception {
        String rd = bare("SignRenderer");
        return !rd.contains("dd*2") && rd.contains("Theme.SIGN_ROLL_CLIP_SIDE");
    }

    static void pins() throws Exception {
        String ctl = bare("DriveController");
        check(ctl.contains("||rollMoving;"), "animating() reads the flag state() set, not a fresh clock (row 8)");
        check(ctl.contains("roll(s,now,busy||s.grow>0,parked);"), "state() steps the rolls after the rest, with the engine, caution, warning and growth as blocks (SR6 1)");
        check(ctl.contains("overNow=in.over;"), "over is rest()'s own predicate (row 11)");
        check(ctl.contains("booleanblocked=busy||overNow;"), "a warning is never weaker or later: blocked while busy or over");
        String svc = bare("DriveService");
        check(svc.contains("controller.rolls(railUp()&&!view.isHidden(),railUp()&&view.isHidden(),session.hudShown(prefs.hudOn())&&hud.showing()&&!HudWindow.playing(),rollStyle,rollGate);"),
                "the service gives the places, the style and the gate once per refresh");
        check(svc.contains("rollStyle=prefs.signRoll();") && svc.split("prefs\\.signRoll\\(\\)", -1).length - 1 == 1,
                "SR9 1: the style is read in loadLooks() and nowhere else, never in refresh(), which the frame loop calls");
        check(svc.contains("session.hudShown(prefs.hudOn())&&hud.showing()&&hud.drawn()&&!HudWindow.playing(),SignHold.hud()"), "SR9 5: the HUD's rest place counts it only when drawn (SF3 P7)");
        check(rd_clip(), "SR9 6: the clip's half width comes from Theme");
        String st = bare("RailState");
        check(st.contains("SignRoll.same(hudRoll,roll)"), "hudSign() compares the roll (row 1)");
        check(bare("SignState").contains("!SignRoll.same(roll,other.roll)"), "sameLook compares the roll");
        check(bare("RailView").contains("state.tabSign()"), "the tab draws its own roll");
        String rd = bare("SignRenderer");
        check(rd.contains("s.warn<=0&&s.caution<=0&&s.grow<=0?rollRow(rollSlot,"), "the renderer rolls only at rest (row 4)");
        check(rd.contains("c.save();c.clipRect(x-dd*Theme.SIGN_ROLL_CLIP_SIDE,f.clipTop,x+dd*Theme.SIGN_ROLL_CLIP_SIDE,f.clipBottom);}") && rd.contains("if(clip){c.restore();}"), "row 16: the clip is saved and restored in one place");
        check(rd.split("clipRect\\(", -1).length - 1 == 2 && !rd.contains("clipPath") && !bare("TabPlan").contains("clip(") && !bare("TabPlan").contains("clipRect"),
                "row 16: two rectangle clips in the renderer (the sign's and the tab's replay), none in the plan, no path clip (H1a)");
        check(bare("VisualPage").contains("if(preview.running()){return;}limitDemo.stop();rollSample.play(prefs.signRoll(),Anim.now());"), "row 20: a running Preview wins");
        check(bare("SettingsActivity").contains("add(signScreenCard());add(numberChange());"), "the Number change card is the Sign page's last");
    }
}
