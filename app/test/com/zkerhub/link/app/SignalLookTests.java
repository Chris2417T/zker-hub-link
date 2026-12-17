package com.zkerhub.link.app;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plain-JVM tests for the turn-signal looks (hud-edge-glow D4, D4a, D7, D9, D10; builder 02, hud-signals-b1). Each test name starts with the E rows it
 * covers. What the views and windows only wire is pinned in the source; the rows only a car or a screen can show (CAR1, CAR2, E14) are in the report.
 */
public final class SignalLookTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();
    /** The largest number of drawing calls one frame made over every look and extreme, for the E12 bound. */
    static int maxCalls;

    interface Body {
        void run() throws Exception;
    }

    public static void main(String[] args) throws Exception {
        runAll(java.nio.file.Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize());
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("E16 E16a E23 D8: no stored key reads as look 0, Car style, Car green, today's arrow boxes; a stored shape survives; W/H store both and ignore the sign size", SignalLookTests::defaults);
        run("E5 E5a: 13 shapes x sizes x sides stay inside their box and the right side is the left one mirrored", SignalLookTests::shapes);
        run("E1 E17: each look x off/left/right/hazard lights the right edge and nothing when off; colours are Theme's", SignalLookTests::looksPerSide);
        run("E4 E19: every slider at its minimum and maximum, band length and position extremes: no empty or negative box, all inside the visible area", SignalLookTests::extremes);
        run("E6 E6a D9: bands are cut around the car's boxes and the route rows with a 12 px gap; short pieces drop; a band too short falls back to the arrow", SignalLookTests::cuts);
        run("E3 E3a: the sweep head runs monotonically from the band's centre to its end in 300 ms, once; a centre inside a cut starts at the nearest piece end", SignalLookTests::sweep);
        run("E2: a steady 1 holds 1000 ms then blinks on 333 ms halves through the demo's source exactly as through the car's", SignalLookTests::blink);
        run("E11 E11a: frames run only while a sweep runs or a march is lit; none at rest, dark, other looks, after clear", SignalLookTests::frames);
        run("E12: draw calls per frame are counted from the scene and bounded; the redraw box is inside the visible area", SignalLookTests::drawCost);
        run("E13 E13a E20: edge bands are touched on the Layout page only for edge looks and move along their edge only; arrows only for looks 0 and 5; the area side wins near its line", SignalLookTests::layoutDrag);
        run("E21 E22 D9: Match height off gives each side its own position, on copies the last moved side; positions are global and survive size and mode", SignalLookTests::positions);
        run("E15 E18: Reset section covers the look keys and no place or match key; every look key makes a new spec", SignalLookTests::keysAndSpec);
        run("D10: the signal band's thickness per edge is one function; the sweep stacks on its edge only", SignalLookTests::thickness);
        run("D6 D9: the demo plays left, right, then both; a real 1 ends it; it stops after 10 s and sends writes nowhere", SignalLookTests::demo);
        run("D12: the hazard blinks in phase in the demo and on a real hazard", SignalLookTests::hazardPhase);
        run("D12: the demo reaches the real HUD only through one gate, for the page window and the drive window", SignalLookTests::hudGate);
        run("D12 E3: after the run no pixel of the head glow or tail is lit inside the clips, for every setting, mode and edge", SignalLookTests::darkSweep);
        run("D12 D9: a band showing less than 24 px falls back (strip and sweep), with its note on both pages", SignalLookTests::minLit);
        run("D12 E12: lit sides are drawn from the state, a sweep and a march move between frames, calls on a recording stand-in equal the scene's count (shape 8 is two)", SignalLookTests::playing);
        run("D4a D9 source pins: gradients built once, no shadow layer, frames stop on drop, page and window wiring", SignalLookTests::wiring);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " signal look cases failed: " + failures);
        }
        System.out.println("signal looks: most draw calls in one frame over every look and extreme: " + maxCalls);
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   signal looks " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL signal looks " + name + ": " + t);
            if (System.getProperty("sigtrace") != null) {
                t.printStackTrace(System.out);
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void eq(Object expected, Object actual, String note) {
        if (!expected.equals(actual)) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + "> " + note);
        }
    }

    private static void eq(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }

    private static String code(String name) throws Exception {
        String src = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/" + name + ".java")), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("\"(?:\\\\.|[^\"\\\\\n])*\"|'(?:\\\\.|[^'\\\\\n])*'|(?s:/\\*.*?\\*/)|//[^\n]*").matcher(src);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            char first = m.group().charAt(0);
            m.appendReplacement(out, Matcher.quoteReplacement(first == '"' || first == '\'' ? m.group() : ""));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String flat(String s) {
        return s.replaceAll("\\s+", "");
    }

    private static Map<String, Object> store(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        // the bands these cases pin keep off the car's boxes without the car blockage (L4); LayoutBoxTests covers it on
        m.put(SettingsCodec.HUD_CAR_BLOCKAGE, false);
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private static int[][] boxes(Map<String, ?> m, HudMode mode) {
        return HudArrows.boxes(m, mode);
    }

    private static SignalScene scene(Map<String, ?> m, HudMode mode) {
        int[][] ar = boxes(m, mode);
        return SignalScene.build(SignalSpec.of(m, mode), ar[0], ar[1]);
    }

    private static boolean inside(int[] r, int[] area) {
        return r[0] >= area[0] && r[1] >= area[1] && r[2] <= area[0] + area[2] && r[3] <= area[1] + area[3];
    }

    /* ------------------------------------------------------------------ settings, shapes */

    /** Whether two boxes (x, y, width, height) share any area; touching edges do not. */
    private static boolean rectsMeet(int[] a, int[] b) {
        return a[0] < b[0] + b[2] && a[0] + a[2] > b[0] && a[1] < b[1] + b[3] && a[1] + a[3] > b[1];
    }

    static void defaults() throws Exception {
        Map<String, Object> none = new HashMap<>();
        eq(SignalLook.ARROW, SignalLook.look(none));
        eq(ArrowShapes.CAR_STYLE, SignalLook.shape(none));
        eq(0, SignalLook.colour(none));
        eq(Theme.SIGNAL_CAR_GREEN, SignalLook.rgb(none));
        eq(Theme.SIGNAL_CAR_GREEN, Theme.SIGNAL_COLOURS[0]);
        eq(100, SignalLook.strength(none));
        eq(100, SignalLook.reach(none));
        eq(14, SignalLook.band(none));
        eq(100, SignalLook.length(none, SignalLook.STRIP));
        eq(50, SignalLook.length(none, SignalLook.SWEEP));
        eq(0, SignalLook.position(none, 0));
        // E16a: with no W/H keys the box is the fixed 35 by 35 px (7 Dec list f), for any sign size
        for (int size : new int[] {Theme.HUD_SIZE_MIN, 45, 100, Theme.HUD_SIZE_MAX}) {
            Map<String, Object> m = store(SettingsCodec.HUD_SIZE, size);
            eq(Arrays.toString(new int[] {35, 35}), Arrays.toString(HudArrows.size(m)));
            for (HudMode mode : HudMode.values()) {
                for (int side = 0; side < 2; side++) {
                    int[] wh = HudArrows.size(m);
                    eq(wh[0], HudArrows.box(m, mode, side)[2]);
                    eq(wh[1], HudArrows.box(m, mode, side)[3]);
                }
            }
        }
        // E23 D8: the default draws Car style (a filled path), green, mirrored to the right; a stored shape is kept
        int[] box = {100, 50, 64, 56};
        ArrowShapes.Built l = ArrowShapes.build(SignalLook.shape(none), box, true);
        ArrowShapes.Built r = ArrowShapes.build(SignalLook.shape(none), box, false);
        eq(ArrowShapes.FILL, l.kind);
        eq(Arrays.toString(HudArrows.shape(box, true)), Arrays.toString(l.pts));
        for (int i = 0; i < l.pts.length; i += 2) {
            eq(2f * box[0] + box[2] - l.pts[i], r.pts[i]);
        }
        eq(3, SignalLook.shape(store(SettingsCodec.HUD_SIG_SHAPE, 3)));
        eq(ArrowShapes.CAR_STYLE, ArrowShapes.ORDER[0]);
        eq(11, ArrowShapes.NAMES.length);
        eq(11, ArrowShapes.ORDER.length);
        // E16a E5a: the first slider move stores both keys; the sign size then leaves the arrow and its stored tops unchanged
        Map<String, Object> w = HudArrows.sizeWrites(none, 90, 40);
        eq(2, w.size());
        Map<String, Object> m = store(SettingsCodec.HUD_SIZE, 100);
        m.putAll(w);
        eq(90, HudArrows.size(m)[0]);
        eq(40, HudArrows.size(m)[1]);
        Map<String, Object> small = new HashMap<>(m);
        small.put(SettingsCodec.HUD_SIZE, 45);
        eq(Arrays.toString(HudArrows.size(m)), Arrays.toString(HudArrows.size(small)));
        check(HudArrows.resize(m, 45).isEmpty(), "a sign size change writes no arrow top once W/H are stored");
        eq(Theme.SIGNAL_ARROW_MIN, HudArrows.sizeWrites(none, 1, 1).get(SettingsCodec.HUD_SIG_AW));
        eq(Theme.SIGNAL_ARROW_MAX, HudArrows.sizeWrites(none, 999, 999).get(SettingsCodec.HUD_SIG_AH));
        for (HudMode mode : HudMode.values()) {
            for (int[] b : boxes(m, mode)) {
                eq(90, b[2]);
                eq(40, b[3]);
            }
        }
    }

    static void shapes() throws Exception {
        int[][] sizes = {{24, 24}, {120, 120}, {24, 120}, {120, 24}, {64, 56}};
        for (int id = 1; id <= ArrowShapes.CAR_STYLE; id++) {
            for (int[] s : sizes) {
                int[] box = {300, 120, s[0], s[1]};
                ArrowShapes.Built l = ArrowShapes.build(id, box, true);
                ArrowShapes.Built r = ArrowShapes.build(id, box, false);
                eq(l.pts.length, r.pts.length);
                check(l.pts.length >= 6, "a shape has points: " + id);
                for (int i = 0; i < l.pts.length; i += 2) {
                    check(l.pts[i] >= box[0] - 0.01f && l.pts[i] <= box[0] + box[2] + 0.01f && l.pts[i + 1] >= box[1] - 0.01f
                            && l.pts[i + 1] <= box[1] + box[3] + 0.01f, "shape " + id + " point " + i / 2 + " inside its box " + Arrays.toString(s));
                    check(Math.abs(2f * box[0] + box[2] - l.pts[i] - r.pts[i]) < 0.01f, "mirrored: shape " + id);
                    check(Math.abs(l.pts[i + 1] - r.pts[i + 1]) < 0.01f, "same height: shape " + id);
                }
                // A line shape's stroke stays inside the box too: its path is inset by half the line width
                if (l.kind != ArrowShapes.FILL) {
                    float half = l.lineW / 2f;
                    for (int i = 0; i < l.pts.length; i += 2) {
                        check(l.pts[i] - half >= box[0] - 0.01f && l.pts[i] + half <= box[0] + box[2] + 0.01f, "stroke inside: " + id);
                        check(l.pts[i + 1] - half >= box[1] - 0.01f && l.pts[i + 1] + half <= box[1] + box[3] + 0.01f, "stroke inside (y): " + id);
                    }
                }
            }
        }
        eq(ArrowShapes.CAR_STYLE, ArrowShapes.valid(0));
        eq(ArrowShapes.CAR_STYLE, ArrowShapes.valid(99));
    }

    /* ------------------------------------------------------------------ looks */

    static void looksPerSide() throws Exception {
        for (HudMode mode : HudMode.values()) {
            for (int look = 0; look < Theme.SIGNAL_LOOK_NAMES.length; look++) {
                Map<String, Object> m = store(SettingsCodec.HUD_SIG_LOOK, look);
                SignalSpec spec = SignalSpec.of(m, mode);
                SignalScene sc = scene(m, mode);
                int[] area = spec.area;
                eq(0, sc.calls(false, false));
                check(sc.bounds(false, false) == null, "nothing lit, no redraw box");
                check(sc.calls(true, false) > 0 && sc.calls(false, true) > 0, "each side draws when lit: look " + look);
                eq(sc.calls(true, true), sc.calls(true, false) + sc.calls(false, true));
                for (int side = 0; side < 2; side++) {
                    if (sc.fellBack(side) || SignalLook.arrowLook(look)) {
                        continue;
                    }
                    int[] b = sc.side[side].bounds;
                    if (look == SignalLook.SWEEP) {
                        check(spec.sweepBottom ? b[3] == area[1] + area[3] : b[1] == area[1], "the sweep is on its edge");
                    } else if (side == SignalLook.LEFT) {
                        eq(area[0], b[0]);
                    } else {
                        eq(area[0] + area[2], b[2]);
                    }
                }
                // E1: the left signal never lights the right edge and the other way round
                int[] left = sc.bounds(true, false);
                int[] right = sc.bounds(false, true);
                if (!SignalLook.arrowLook(look) && look != SignalLook.SWEEP && !sc.fellBack(0) && !sc.fellBack(1)) {
                    check(left[2] <= area[0] + area[2] / 2 && right[0] >= area[0] + area[2] / 2, "left lights the left edge, right the right: look " + look);
                }
            }
        }
        // The sweep on the bottom edge
        SignalSpec bottom = SignalSpec.of(store(SettingsCodec.HUD_SIG_LOOK, SignalLook.SWEEP, SettingsCodec.HUD_SIG_SWEEP_EDGE, 1), HudMode.STANDARD);
        check(bottom.sweepBottom, "the sweep's edge key reads");
        // E17: every colour comes from Theme
        for (int c = 0; c < Theme.SIGNAL_COLOURS.length; c++) {
            eq(Theme.SIGNAL_COLOURS[c], SignalLook.rgb(store(SettingsCodec.HUD_SIG_COLOUR, c)));
        }
        for (String f : new String[] {"SignalLook", "ArrowShapes", "SignalScene", "SignalSpec", "EdgeBands", "SweepMotion", "SignalAnim", "SignalPainter", "SignalDemo",
            "SignalPreview", "TurnSignalsPage"}) {
            check(!Pattern.compile("0[xX](?:_*[0-9a-fA-F]){8}|Color\\.").matcher(code(f)).find(), f + " has a colour literal");
        }
    }

    static void extremes() throws Exception {
        int[][] ranges = {{Theme.SIGNAL_STRENGTH_MIN, Theme.SIGNAL_STRENGTH_MAX}, {Theme.SIGNAL_REACH_MIN, Theme.SIGNAL_REACH_MAX},
            {Theme.SIGNAL_BAND_MIN, Theme.SIGNAL_BAND_MAX}, {Theme.SIGNAL_LEN_MIN, Theme.PERCENT}, {-Theme.SIGNAL_POS_RANGE, Theme.SIGNAL_POS_RANGE}};
        String[] keys = {SettingsCodec.HUD_SIG_STRENGTH, SettingsCodec.HUD_SIG_REACH, SettingsCodec.HUD_SIG_BAND, SettingsCodec.HUD_SIG_LEN, SettingsCodec.HUD_SIG_POS_LEFT};
        for (HudMode mode : HudMode.values()) {
            for (int look = 0; look < Theme.SIGNAL_LOOK_NAMES.length; look++) {
                for (int k = 0; k < keys.length; k++) {
                    for (int v : ranges[k]) {
                        Map<String, Object> m = store(SettingsCodec.HUD_SIG_LOOK, look, keys[k], v, SettingsCodec.HUD_SIG_POS_RIGHT, -v);
                        SignalSpec spec = SignalSpec.of(m, mode);
                        SignalScene sc = scene(m, mode);
                        String what = "look " + look + " " + keys[k] + "=" + v + " " + mode;
                        for (int side = 0; side < 2; side++) {
                            SignalScene.Group g = sc.side[side];
                            maxCalls = Math.max(maxCalls, sc.calls(true, true));
                            if (!sc.fellBack(side) && !SignalLook.arrowLook(look)) {
                                for (int[] c : g.clips) {
                                    check(c[2] > c[0] && c[3] > c[1], "no zero or negative clip: " + what);
                                    check(inside(c, spec.area), "clip inside the visible area: " + what + " " + Arrays.toString(c));
                                }
                            }
                            for (SignalScene.Op o : g.ops) {
                                if (o.kind == SignalScene.RECT || o.kind == SignalScene.LINEAR) {
                                    check(o.g[2] >= o.g[0] && o.g[3] >= o.g[1], "no negative rect: " + what);
                                }
                                if (o.kind == SignalScene.RADIAL) {
                                    check(o.g[2] > 0, "radius above zero: " + what);
                                }
                                if (o.alpha != null) {
                                    for (float a : o.alpha) {
                                        check(a >= 0f && a <= 1f, "alpha in range: " + what);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // E19: the stretch of an edge a band covers stays in the edge at every length and position
        for (int len = Theme.SIGNAL_LEN_MIN; len <= Theme.PERCENT; len += 10) {
            for (int pos = -Theme.SIGNAL_POS_RANGE; pos <= Theme.SIGNAL_POS_RANGE; pos += 50) {
                int[] span = EdgeBands.span(30, 400, len, pos);
                check(span[0] >= 30 && span[1] <= 430 && span[1] >= span[0], "span inside the edge " + len + " " + pos);
                check(Math.abs(span[1] - span[0] - Math.round(400 * len / 100f)) <= 1, "span length " + len);
            }
        }
        int[] centred = EdgeBands.span(0, 1000, 50, 0);
        eq(250, centred[0]);
        eq(750, centred[1]);
    }

    private static int[] inflate(int[] o, int g) {
        return new int[] {o[0] - g, o[1] - g, o[2] + 2 * g, o[3] + 2 * g};
    }

    static void cuts() throws Exception {
        // The cut itself: an obstacle cuts the stretch by its extent plus the gap, and short pieces are dropped
        int[][] obs = {{100, 0, 50, 50}};
        int[][] p = EdgeBands.pieces(0, 400, 0, 20, true, obs, 12, 10);
        eq(2, p.length);
        eq(88, p[0][1]);
        eq(162, p[1][0]);
        eq(1, EdgeBands.pieces(0, 400, 0, 20, true, obs, 12, 100).length);
        eq(2, EdgeBands.pieces(0, 400, 0, 20, true, obs, 12, 100)[0].length);
        check(EdgeBands.pieces(0, 400, 200, 220, true, obs, 12, 10).length == 1, "an obstacle off the band's rows cuts nothing");
        // A box that only the gap reaches still cuts: its edge is 5 px from the band's footprint
        check(EdgeBands.pieces(0, 400, 0, 20, true, new int[][] {{100, 25, 50, 50}}, 12, 10).length == 2, "the gap counts across the band too");
        // Every edge look in every mode keeps its pieces off the boxes (car rows and route rows), gap included
        for (HudMode mode : HudMode.values()) {
            int[][] obstacles = EdgeBands.obstacles(mode);
            for (int look = 1; look < Theme.SIGNAL_LOOK_NAMES.length; look++) {
                if (look == SignalLook.HALO) {
                    continue;
                }
                for (int bandPx : new int[] {Theme.SIGNAL_BAND_MIN, Theme.SIGNAL_BAND_DEF, Theme.SIGNAL_BAND_MAX}) {
                    Map<String, Object> m = store(SettingsCodec.HUD_SIG_LOOK, look, SettingsCodec.HUD_SIG_BAND, bandPx, SettingsCodec.HUD_SIG_LEN, 100);
                    SignalScene sc = scene(m, mode);
                    for (int side = 0; side < 2; side++) {
                        if (sc.fellBack(side)) {
                            check(sc.side[side].ops[sc.side[side].ops.length - 1].kind == SignalScene.PATH, "a fallback side draws the arrow");
                            continue;
                        }
                        int lit = 0;
                        for (int[] c : sc.side[side].clips) {
                            for (int[] o : obstacles) {
                                check(!rectsMeet(new int[] {c[0], c[1], c[2] - c[0], c[3] - c[1]}, inflate(o, Theme.SIGNAL_GAP_PX)), "piece " + Arrays.toString(c)
                                        + " clear of " + Arrays.toString(o) + " look " + look + " " + mode);
                            }
                            lit += look == SignalLook.SWEEP ? c[2] - c[0] : c[3] - c[1];
                        }
                        check(lit >= Theme.SIGNAL_MIN_LIT_PX, "a side that shows less than the least lit length falls back: look " + look + " " + mode + " side " + side);
                    }
                }
            }
        }
        // D9: a band with no room falls back to the arrow, for every look, mode, side and extreme position, and the note says so
        for (HudMode mode : HudMode.values()) {
            for (int look = 1; look < Theme.SIGNAL_LOOK_NAMES.length; look++) {
                for (int pos : new int[] {0, -Theme.SIGNAL_POS_RANGE, Theme.SIGNAL_POS_RANGE}) {
                    Map<String, Object> m = store(SettingsCodec.HUD_SIG_LOOK, look, SettingsCodec.HUD_SIG_POS_LEFT, pos, SettingsCodec.HUD_SIG_POS_RIGHT, pos,
                            SettingsCodec.HUD_SIG_LEN, Theme.SIGNAL_LEN_MIN, SettingsCodec.HUD_SIG_BAND, Theme.SIGNAL_BAND_MAX);
                    SignalScene sc = scene(m, mode);
                    for (int side = 0; side < 2; side++) {
                        boolean arrow = sc.side[side].ops[sc.side[side].ops.length - 1].kind == SignalScene.PATH;
                        check(look == SignalLook.HALO || arrow == sc.fellBack(side), "fellBack says what is drawn: look " + look + " " + mode);
                        check(sc.calls(side == 0, side == 1) > 0, "something is always drawn when lit");
                    }
                }
            }
        }
        // A spec with a box over the whole edge falls back
        SignalSpec spec = new SignalSpec(SignalLook.STRIP, 100, 100, 14, 13, Theme.SIGNAL_CAR_GREEN, false, 100, new int[] {0, 0}, HudLayout.fullArea(),
                new int[][] {{0, 0, Theme.HUD_WIDTH_PX, Theme.HUD_HEIGHT_PX}});
        int[][] ar = boxes(new HashMap<String, Object>(), HudMode.STANDARD);
        SignalScene none = SignalScene.build(spec, ar[0], ar[1]);
        check(none.fellBack(0) && none.fellBack(1), "no room at all: both sides fall back");
    }

    static void sweep() throws Exception {
        // E3: the head and the whole shape never go back and take the run's time
        float half = 200;
        float tail = 90;
        float prev = -1;
        for (long t = 0; t <= 400; t += 5) {
            float tr = SweepMotion.travel(t, half, tail);
            check(tr >= prev, "travel never goes back");
            check(SweepMotion.head(t, half, tail) <= half, "the head stops at the end");
            check(SweepMotion.tailEnd(t, half, tail) <= half, "the tail ends inside the run");
            prev = tr;
        }
        eq(0f, SweepMotion.travel(0, half, tail));
        eq(half + tail, SweepMotion.travel(Theme.SIGNAL_SWEEP_RUN_MS, half, tail));
        eq(half + tail, SweepMotion.travel(5000, half, tail));
        check(SweepMotion.travel(Theme.SIGNAL_SWEEP_RUN_MS - 1, half, tail) < half + tail, "the run takes the whole 300 ms");
        eq(300L, Theme.SIGNAL_SWEEP_RUN_MS);
        check(SweepMotion.running(299) && !SweepMotion.running(300) && !SweepMotion.running(-1), "frames only during the run");
        // The scene: left runs left, right runs right, from the band's centre; top or bottom
        for (int edge = 0; edge < 2; edge++) {
            Map<String, Object> m = store(SettingsCodec.HUD_SIG_LOOK, SignalLook.SWEEP, SettingsCodec.HUD_SIG_SWEEP_EDGE, edge);
            SignalSpec spec = SignalSpec.of(m, HudMode.STANDARD);
            SignalScene sc = scene(m, HudMode.STANDARD);
            int centre = spec.area[0] + spec.area[2] / 2;
            for (int side = 0; side < 2; side++) {
                SignalScene.Group g = sc.side[side];
                eq(SignalScene.SWEEP, g.motion);
                eq(side == 0 ? -1f : 1f, g.dirX);
                float off0 = SignalScene.offset(g, 0);
                float offEnd = SignalScene.offset(g, Theme.SIGNAL_SWEEP_RUN_MS);
                check(off0 == 0f, "the run starts at its start");
                check(side == 0 ? offEnd < 0 : offEnd > 0, "the right signal runs right, the left left");
                float last = 0;
                for (long t = 0; t <= 300; t += 10) {
                    float o = Math.abs(SignalScene.offset(g, t));
                    check(o >= last, "monotonic offset");
                    last = o;
                }
                for (int[] c : g.clips) {
                    check(side == 0 ? c[2] <= centre + 1 : c[0] >= centre - 1, "the run starts at the centre and goes to its own end");
                }
                check(g.run > 0 && Math.abs(g.tail - g.run * Theme.SIGNAL_SWEEP_TAIL_PCT / 100f) < 0.01f, "the tail follows SIGNAL_SWEEP_TAIL_PCT");
                check(g.ops.length == 3 && g.ops[0].kind == SignalScene.LINEAR && g.ops[1].kind == SignalScene.LINEAR && g.ops[2].kind == SignalScene.RADIAL && g.ops[2].white, "sweep draws tail glow, core tail, and white-cored head");
            }
            eq(100f, SweepMotion.tailEnd(Theme.SIGNAL_SWEEP_RUN_MS, 100, 45));
        }
        // Look card order: Arrow with halo sits directly next to Arrow while stored IDs remain unchanged
        eq(Theme.SIGNAL_LOOK_NAMES.length, Theme.SIGNAL_LOOK_ORDER.length);
        eq(SignalLook.ARROW, Theme.SIGNAL_LOOK_ORDER[0]);
        eq(SignalLook.HALO, Theme.SIGNAL_LOOK_ORDER[1]);
        // Chevron march: single row of chevrons and fast sweep period within one blink half
        SignalScene marchSc = scene(store(SettingsCodec.HUD_SIG_LOOK, SignalLook.MARCH), HudMode.STANDARD);
        eq(Theme.SIGNAL_MARCH_COLS, marchSc.side[0].ops.length);
        eq(Theme.SIGNAL_MARCH_COLS, marchSc.side[1].ops.length);
        check(Theme.SIGNAL_MARCH_PERIOD_MS <= Theme.HUD_SIGNAL_BLINK_HALF_MS, "march sweep completes within one blink half");
        // E3a: a centre inside a cut starts the run at the nearest piece end toward the signal's end
        HudMode mode = HudMode.STANDARD;
        int[] area = HudLayout.fullArea();
        int centre = area[0] + area[2] / 2;
        SignalSpec spec = new SignalSpec(SignalLook.SWEEP, 100, 100, 14, 13, Theme.SIGNAL_CAR_GREEN, false, 100, new int[] {0, 0}, area,
                new int[][] {{centre - 50, 0, 100, 480}});
        int[][] ar = boxes(new HashMap<String, Object>(), mode);
        SignalScene sc = SignalScene.build(spec, ar[0], ar[1]);
        check(!sc.fellBack(0) && !sc.fellBack(1), "pieces remain either side of the cut");
        float expect = centre - 50 - Theme.SIGNAL_GAP_PX - area[0];
        check(Math.abs(sc.side[0].run - expect) < 1f, "the left run starts at the cut's left end: " + sc.side[0].run + " vs " + expect);
        float expectR = area[0] + area[2] - (centre + 50 + Theme.SIGNAL_GAP_PX);
        check(Math.abs(sc.side[1].run - expectR) < 1f, "the right run starts at the cut's right end");
        for (int[] c : sc.side[0].clips) {
            check(c[2] <= centre - 50 - Theme.SIGNAL_GAP_PX, "no clip inside the cut");
        }
    }

    /* ------------------------------------------------------------------ timing */

    private static final class Clock implements Anim.Clock {
        long t = 5000;

        @Override
        public long now() {
            return t;
        }
    }

    private static final class Ticks implements HudModeFeed.Ticker {
        @Override
        public void start(Runnable poll) {
        }

        @Override
        public void stop() {
        }
    }

    private static final class Seen implements HudSignalFeed.Listener {
        boolean left;
        boolean right;

        @Override
        public void onSignals(boolean l, boolean r) {
            left = l;
            right = r;
        }
    }

    static void blink() throws Exception {
        // The feed over the demo's source: the same halves as over the car's steady 1
        final Clock clock = new Clock();
        CarFeed.Source steady = new CarFeed.Source() {
            @Override
            public String read(int id) {
                return id == Theme.CAR_TURN_LEFT ? "1" : "0";
            }
        };
        Seen seen = new Seen();
        HudSignalFeed feed = new HudSignalFeed(steady, new Ticks(), clock, seen);
        feed.start();
        long t0 = clock.t;
        for (long dt = 0; dt <= 3000; dt += 10) {
            clock.t = t0 + dt;
            feed.poll();
            boolean expected = dt <= Theme.HUD_SIGNAL_HOLD_MS || ((dt / Theme.HUD_SIGNAL_BLINK_HALF_MS) & 1) == 0;
            eq(expected, seen.left);
            check(!seen.right, "the other side stays dark");
        }
        eq(333L, Theme.HUD_SIGNAL_BLINK_HALF_MS);
        eq(1000L, Theme.HUD_SIGNAL_HOLD_MS);
        // The same through the demo
        final Clock c2 = new Clock();
        SignalDemo demo = new SignalDemo(null, c2);
        demo.start();
        Seen s2 = new Seen();
        HudSignalFeed f2 = new HudSignalFeed(demo, new Ticks(), c2, s2);
        f2.start();
        long start = c2.t;
        for (long dt = 0; dt < 2900; dt += 10) {
            c2.t = start + dt;
            f2.poll();
            boolean expected = dt <= Theme.HUD_SIGNAL_HOLD_MS || ((dt / Theme.HUD_SIGNAL_BLINK_HALF_MS) & 1) == 0;
            eq(expected, s2.left);
        }
    }

    static void frames() throws Exception {
        for (int look = 0; look < Theme.SIGNAL_LOOK_NAMES.length; look++) {
            SignalAnim a = new SignalAnim();
            check(!a.running(look, 1000), "at rest no frames: look " + look);
            a.lit(true, false, 1000);
            boolean moving = look == SignalLook.SWEEP || look == SignalLook.MARCH;
            eq(moving, a.running(look, 1000));
            eq(moving, a.running(look, 1299));
            eq(look == SignalLook.MARCH, a.running(look, 1300));
            eq(look == SignalLook.MARCH, a.running(look, 9000));
            a.lit(false, false, 9500);
            check(!a.running(look, 9500), "dark: no frames");
            a.lit(false, true, 10000);
            a.clear();
            check(!a.running(look, 10000), "cleared: no frames");
        }
        SignalAnim a = new SignalAnim();
        a.lit(true, false, 100);
        a.lit(true, false, 400);
        eq(300L, a.elapsed(0, 400));
        eq(-1L, a.elapsed(1, 400));
        a.lit(false, false, 500);
        a.lit(true, false, 600);
        eq(0L, a.elapsed(0, 600));
        // The view: its own loop, never frozen, stopped on a drop, never started by the arrows
        String view = flat(code("HudView"));
        check(view.contains("longnow=Anim.now();if(sign!=signBase||powerFaded){applyFades(now);}booleansig=!sigFrozen&&draw.frames(now);booleanbsm=!bsmFrozen&&bsmCfg.on&&bsmState.active(now);booleanfade=signFade.active(now)||powerFade.active(now);if(sig||bsm||fade){sigFrames.start();}else{sigFrames.stop();}"), "the loop runs only while a sweep/march moves, BSM is active/fading, or sign/power fade animates");
        check(view.contains("voidsignalStop(){sigFrames.stop();draw.clear();bsmState.clear();}"), "a drop clears the loop");
        check(view.contains("if(draw.lit(left,right,Anim.now())){frames();invalidate();}"), "a lit change reaches the state with the time, so the lit sides are drawn and a sweep starts");
        String window = flat(code("HudWindow"));
        check(window.contains("view.signalStop();view.powerStop();"), "the window's drop stops the signal frames");
        check(!flat(code("HudArrowDraw")).contains("Anim.Frames") && !flat(code("HudArrowDraw")).contains("Anim.Every") && !flat(code("HudArrows")).contains("Anim"), "the arrows' state holds no loop");
        String page = flat(code("HudWindow"));
        check(page.contains("view.signalFrozen(preview&&!sigDemoOn);"), "a preview window shows a fixed frame, the demo is not frozen");
        check(flat(code("LayoutCanvas")).contains("hud.signalFrozen(true);"), "the Layout page draws a fixed frame");
        check(flat(code("SignalPreview")).contains("hud.signalFrozen(true);"), "the page preview draws a fixed frame at rest");
        eq(0, Anim.frameLoops());
    }

    static void drawCost() throws Exception {
        // E12: calls per frame come from the scene (the painter makes one call per entry); the bound is stated and enforced
        final int bound = 120;
        int most = 0;
        for (HudMode mode : HudMode.values()) {
            for (int look = 0; look < Theme.SIGNAL_LOOK_NAMES.length; look++) {
                for (int strength : new int[] {Theme.SIGNAL_STRENGTH_MIN, Theme.SIGNAL_STRENGTH_MAX}) {
                    Map<String, Object> m = store(SettingsCodec.HUD_SIG_LOOK, look, SettingsCodec.HUD_SIG_STRENGTH, strength);
                    SignalScene sc = scene(m, mode);
                    int n = sc.calls(true, true);
                    most = Math.max(most, n);
                    check(n <= bound, "draw calls per frame within " + bound + ": look " + look + " " + mode + " = " + n);
                    int[] box = sc.bounds(true, true);
                    int[] area = HudPlaces.area(m);
                    if (!SignalLook.arrowLook(look) && !sc.fellBack(0) && !sc.fellBack(1)) {
                        check(inside(box, area), "only the band's box is redrawn: look " + look);
                    }
                }
            }
        }
        maxCalls = Math.max(maxCalls, most);
        eq(2, scene(new HashMap<String, Object>(), HudMode.STANDARD).calls(true, true));
        // A glow above 100 % adds a pass; one at or below does not
        SignalScene soft = scene(store(SettingsCodec.HUD_SIG_LOOK, SignalLook.SOFT, SettingsCodec.HUD_SIG_STRENGTH, 150), HudMode.STANDARD);
        eq(2, soft.side[0].passes);
        eq(1, scene(store(SettingsCodec.HUD_SIG_LOOK, SignalLook.SOFT), HudMode.STANDARD).side[0].passes);
    }

    /* ------------------------------------------------------------------ Layout page */

    private static final class Mem implements LayoutModel.Store {
        final Map<String, Object> m = new HashMap<>();

        // the band places these cases pin are those without the car blockage (L4); LayoutBoxTests covers it on
        {
            m.put(SettingsCodec.HUD_CAR_BLOCKAGE, false);
        }

        @Override
        public Map<String, ?> read() {
            return m;
        }

        @Override
        public void write(Map<String, Object> changes) {
            for (Map.Entry<String, Object> e : changes.entrySet()) {
                if (e.getValue() == null) {
                    m.remove(e.getKey());
                } else {
                    m.put(e.getKey(), e.getValue());
                }
            }
        }
    }

    private static LayoutModel model(Mem store) {
        LayoutModel lm = new LayoutModel(store, new HudModes(), new Clock());
        lm.touch(40);
        lm.open();
        return lm;
    }

    static void layoutDrag() throws Exception {
        // E13a: arrow boxes are touched for looks 0 and 5 only; no band for them
        for (int look = 0; look < Theme.SIGNAL_LOOK_NAMES.length; look++) {
            Mem mem = new Mem();
            mem.m.put(SettingsCodec.HUD_SIG_LOOK, look);
            mem.m.put(SettingsCodec.HUD_ON, false);
            LayoutModel lm = model(mem);
            int[][] ar = lm.arrows();
            float ax = ar[0][0] + ar[0][2] / 2f;
            float ay = ar[0][1] + ar[0][3] / 2f;
            LayoutModel.Part at = lm.hit(ax, ay);
            if (SignalLook.arrowLook(look)) {
                eq(LayoutModel.Part.ARROW_LEFT, at);
                check(lm.bandRect(0) == null && lm.bandRect(1) == null, "no band for an arrow look");
            } else {
                check(at != LayoutModel.Part.ARROW_LEFT && at != LayoutModel.Part.ARROW_RIGHT, "an invisible arrow is not touchable: look " + look);
            }
        }
        // E20: a strip band is grabbed one zone inside the area's side, and a drag moves its position and nothing else
        Mem mem = new Mem();
        mem.m.put(SettingsCodec.HUD_SIG_LOOK, SignalLook.STRIP);
        mem.m.put(SettingsCodec.HUD_ON, false);
        mem.m.put(SettingsCodec.HUD_SIG_LEN, 30);
        mem.m.put(SettingsCodec.HUD_MATCH_HEIGHT, false);
        LayoutModel lm = model(mem);
        int[] area = lm.area();
        int[] band = lm.bandRect(0);
        check(band != null, "the strip has a band on the left");
        float y = (band[1] + band[3]) / 2f;
        // within one zone of the area's line the side wins
        eq(LayoutModel.Part.LEFT, lm.hit(area[0] + 10, y));
        float grabX = area[0] + 60;
        eq(LayoutModel.Part.BAND_LEFT, lm.hit(grabX, y));
        Map<String, Object> before = new HashMap<>(mem.m);
        check(lm.down(grabX, y), "the band takes the touch");
        lm.move(grabX + 200, y + 100);
        lm.move(grabX + 200, y + 100);
        for (String k : mem.m.keySet()) {
            check(before.containsKey(k) || Arrays.asList(SettingsCodec.SIGNAL_POS_KEYS).contains(k), "only a position key was written: " + k);
        }
        check(SignalLook.position(mem.m, SignalLook.LEFT) > 0, "dragged down: a positive position");
        eq(0, SignalLook.position(mem.m, SignalLook.RIGHT));
        eq(SignalLook.LEFT, SignalLook.lastMoved(mem.m));
        LayoutModel.Entry e = lm.up();
        check(e != null && e.label.startsWith("Turn signal band"), "one Undo entry for the drag");
        eq(Arrays.asList(SettingsCodec.SIGNAL_POS_KEYS), Arrays.asList(e.keys));
        // a drag that ends where it began is no change
        Mem still = new Mem();
        still.m.put(SettingsCodec.HUD_SIG_LOOK, SignalLook.STRIP);
        still.m.put(SettingsCodec.HUD_ON, false);
        still.m.put(SettingsCodec.HUD_SIG_LEN, 30);
        LayoutModel l2 = model(still);
        int[] b2 = l2.bandRect(0);
        float y2 = (b2[1] + b2[3]) / 2f;
        l2.down(area[0] + 60, y2);
        l2.move(area[0] + 60, y2 + 5);
        l2.move(area[0] + 60, y2);
        check(l2.up() == null, "out and back is no change");
        check(!still.m.containsKey(SettingsCodec.HUD_SIG_POS_LEFT) || SignalLook.position(still.m, 0) == 0, "nothing stored after out and back");
        // The sweep runs along the top: it moves along x only
        Mem sw = new Mem();
        sw.m.put(SettingsCodec.HUD_SIG_LOOK, SignalLook.SWEEP);
        sw.m.put(SettingsCodec.HUD_ON, false);
        sw.m.put(SettingsCodec.HUD_MATCH_HEIGHT, true);
        LayoutModel l3 = model(sw);
        int[] sb = l3.bandRect(1);
        check(sb != null, "the sweep has a band");
        float sx = (sb[0] + sb[2]) / 2f;
        LayoutModel.Part grab = l3.hit(sx, area[1] + 60);
        check(grab == LayoutModel.Part.BAND_RIGHT || grab == LayoutModel.Part.BAND_LEFT, "the sweep band is grabbed inside the zone: " + grab);
        l3.down(sx, area[1] + 60);
        l3.move(sx + 100, area[1] + 200);
        l3.up();
        check(SignalLook.position(sw.m, SignalLook.RIGHT) > 0, "dragged right: a positive position");
        eq(SignalLook.position(sw.m, SignalLook.RIGHT), SignalLook.position(sw.m, SignalLook.LEFT));
        // all four edges: the area side wins within the zone of its line
        Mem four = new Mem();
        four.m.put(SettingsCodec.HUD_SIG_LOOK, SignalLook.SOFT);
        four.m.put(SettingsCodec.HUD_ON, false);
        four.m.put(SettingsCodec.HUD_SIG_REACH, Theme.SIGNAL_REACH_MIN);
        LayoutModel l4 = model(four);
        int[] a4 = l4.area();
        eq(LayoutModel.Part.LEFT, l4.hit(a4[0] + 5, a4[1] + a4[3] / 2f));
        eq(LayoutModel.Part.RIGHT, l4.hit(a4[0] + a4[2] - 5, a4[1] + a4[3] / 2f));
        eq(LayoutModel.Part.TOP, l4.hit(a4[0] + 200, a4[1] + 5));
        eq(LayoutModel.Part.BOTTOM, l4.hit(a4[0] + 200, a4[1] + a4[3] - 5));
        eq(LayoutModel.Part.BAND_LEFT, l4.hit(a4[0] + 60, a4[1] + a4[3] / 2f));
        int[] piece = null;
        for (int[] c : scene(four.m, l4.mode()).side[1].clips) {
            if (piece == null || c[3] - c[1] > piece[3] - piece[1]) {
                piece = c;
            }
        }
        eq(LayoutModel.Part.BAND_RIGHT, l4.hit(a4[0] + a4[2] - 60, (piece[1] + piece[3]) / 2f), Arrays.toString(piece) + " area " + Arrays.toString(a4));
    }

    static void positions() throws Exception {
        Map<String, Object> on = store(SettingsCodec.HUD_MATCH_HEIGHT, true);
        Map<String, Object> w = SignalLook.moveWrites(on, SignalLook.LEFT, 200);
        eq(200, w.get(SettingsCodec.HUD_SIG_POS_LEFT));
        eq(200, w.get(SettingsCodec.HUD_SIG_POS_RIGHT));
        Map<String, Object> off = store(SettingsCodec.HUD_MATCH_HEIGHT, false);
        Map<String, Object> w2 = SignalLook.moveWrites(off, SignalLook.RIGHT, -120);
        eq(-120, w2.get(SettingsCodec.HUD_SIG_POS_RIGHT));
        check(!w2.containsKey(SettingsCodec.HUD_SIG_POS_LEFT), "Match height off: only that side moves");
        eq(SignalLook.RIGHT, w2.get(SettingsCodec.HUD_SIG_POS_LAST));
        eq(500, SignalLook.moveWrites(on, 0, 9999).get(SettingsCodec.HUD_SIG_POS_LEFT));
        // E21: each side's own position draws its own band
        Map<String, Object> m = store(SettingsCodec.HUD_SIG_LOOK, SignalLook.STRIP, SettingsCodec.HUD_SIG_LEN, 30, SettingsCodec.HUD_MATCH_HEIGHT, false);
        m.putAll(w2);
        m.put(SettingsCodec.HUD_SIG_POS_LEFT, 100);
        SignalScene sc = scene(m, HudMode.STANDARD);
        check(!sc.fellBack(0) && !sc.fellBack(1), "both bands show");
        check(sc.side[0].bounds[1] != sc.side[1].bounds[1], "the two sides sit at their own positions");
        // turning Match height on copies the last moved side to the other, with the arrows, in one write set
        Map<String, Object> sw = SignalLook.switchWrites(m, true);
        eq(true, sw.get(SettingsCodec.HUD_MATCH_HEIGHT));
        eq(-120, sw.get(SettingsCodec.HUD_SIG_POS_LEFT));
        check(Arrays.asList(SignalLook.switchKeys()).containsAll(Arrays.asList(SettingsCodec.SIGNAL_POS_KEYS)), "the Undo keys carry the positions");
        check(Arrays.asList(SignalLook.switchKeys()).containsAll(Arrays.asList(HudArrows.allKeys())), "and the arrows' keys");
        Map<String, Object> offW = SignalLook.switchWrites(on, true);
        eq(false, offW.get(SettingsCodec.HUD_MATCH_HEIGHT));
        check(!offW.containsKey(SettingsCodec.HUD_SIG_POS_LEFT), "turning it off copies nothing");
        // E22: the position is a share of the edge, global: the sign size and the mode do not touch it, the area scales it
        for (HudMode mode : HudMode.values()) {
            for (int size : new int[] {Theme.HUD_SIZE_MIN, Theme.HUD_SIZE_MAX}) {
                Map<String, Object> g = store(SettingsCodec.HUD_SIG_POS_LEFT, 240, SettingsCodec.HUD_SIZE, size);
                eq(240, SignalLook.position(g, SignalLook.LEFT));
            }
        }
        Map<String, Object> a = store(SettingsCodec.HUD_SIG_LOOK, SignalLook.STRIP, SettingsCodec.HUD_SIG_POS_LEFT, 300, SettingsCodec.HUD_SIG_LEN, 20);
        Map<String, Object> b = new HashMap<>(a);
        b.put(SettingsCodec.HUD_INSET_TOP, 100);
        float ca = SignalLook.bandCentre(a, HudPlaces.area(a), SignalLook.STRIP, 0);
        float cb = SignalLook.bandCentre(b, HudPlaces.area(b), SignalLook.STRIP, 0);
        check(cb != ca, "a smaller area moves the band with it");
        eq(300, SignalLook.positionOf(HudPlaces.area(a), SignalLook.STRIP, ca));
        eq("0", String.valueOf(SignalLook.positionOf(HudPlaces.area(a), SignalLook.STRIP, HudPlaces.area(a)[1] + HudPlaces.area(a)[3] / 2f)));
        Map<String, Object> reset = SignalLook.resetPosition();
        eq(3, reset.size());
        check(reset.containsValue(null) && !reset.containsValue(0), "Reset position removes the keys");
    }

    static void keysAndSpec() throws Exception {
        List<String> section = Arrays.asList(SectionKeys.of(SettingsPages.TURN));
        check(section.containsAll(Arrays.asList(SettingsCodec.SIGNAL_KEYS)), "the Turn signals section owns the switch and every look key");
        check(section.contains(SettingsCodec.HUD_SIGNALS), "the switch moved with its key");
        for (String k : SettingsCodec.SIGNAL_POS_KEYS) {
            check(!section.contains(k), "a position is a place: Reset section keeps it " + k);
        }
        check(section.contains(SettingsCodec.HUD_MATCH_HEIGHT) && section.contains(SettingsCodec.HUD_MATCH_DISTANCE), "the match keys are in the Turn signals Reset section (SS3: the page that holds the switches resets them)");
        check(!Arrays.asList(SectionKeys.of(SettingsPages.SPEED_HUD)).contains(SettingsCodec.HUD_SIGNALS), "the HUD page no longer owns the switch");
        List<String> all = Arrays.asList(SettingsCodec.RESET_KEYS);
        for (String k : SettingsCodec.SIGNAL_KEYS) {
            check(all.contains(k), "Reset all covers " + k);
        }
        check(SectionKeys.resets(SettingsPages.TURN), "the page has a Reset section");
        eq(SettingsPages.POWER_HUD + 1, SettingsPages.TURN);
        eq("Turn signals", SettingsPages.NAMES[SettingsPages.TURN]);
        eq("Turn signals/Turn signals", SettingsPages.KEYS[SettingsPages.TURN]);
        eq(SettingsPages.FEATURE_TURN, SettingsPages.featureOf(SettingsPages.TURN));
        eq(SettingsPages.TURN, SettingsPages.pageOf("Turn signals"));
        // E18: every key changes the spec, so the open HUD window redraws
        SignalSpec base = SignalSpec.of(new HashMap<String, Object>(), HudMode.STANDARD);
        check(base.sameAs(SignalSpec.of(new HashMap<String, Object>(), HudMode.STANDARD)), "the same settings are the same spec");
        Object[][] changes = {{SettingsCodec.HUD_SIG_LOOK, 3}, {SettingsCodec.HUD_SIG_STRENGTH, 50}, {SettingsCodec.HUD_SIG_REACH, 50}, {SettingsCodec.HUD_SIG_BAND, 30},
            {SettingsCodec.HUD_SIG_SHAPE, 4}, {SettingsCodec.HUD_SIG_COLOUR, 1}, {SettingsCodec.HUD_SIG_SWEEP_EDGE, 1}, {SettingsCodec.HUD_SIG_LEN, 40},
            {SettingsCodec.HUD_SIG_POS_LEFT, 100}, {SettingsCodec.HUD_SIG_POS_RIGHT, 100}, {SettingsCodec.HUD_INSET_LEFT, 40}};
        for (Object[] c : changes) {
            check(!base.sameAs(SignalSpec.of(store((String) c[0], c[1]), HudMode.STANDARD)), "a new " + c[0] + " is a new spec");
        }
        check(base.sameAs(SignalSpec.of(new HashMap<String, Object>(), HudMode.DYNAMIC)), "L11: no mode has boxes to keep off, so another mode gives the same spec");
        // the sources of the page's keys: in the codec's own list
        for (String k : SettingsCodec.SIGNAL_KEYS) {
            check(!k.isEmpty(), "named");
        }
    }

    static void thickness() throws Exception {
        for (int look = 0; look < Theme.SIGNAL_LOOK_NAMES.length; look++) {
            SignalSpec top = SignalSpec.of(store(SettingsCodec.HUD_SIG_LOOK, look, SettingsCodec.HUD_SIG_BAND, 20), HudMode.STANDARD);
            SignalSpec bottom = SignalSpec.of(store(SettingsCodec.HUD_SIG_LOOK, look, SettingsCodec.HUD_SIG_BAND, 20, SettingsCodec.HUD_SIG_SWEEP_EDGE, 1), HudMode.STANDARD);
            if (look == SignalLook.SWEEP) {
                eq(20, top.bandThickness(0));
                eq(0, top.bandThickness(1));
                eq(20, bottom.bandThickness(1));
                eq(0, bottom.bandThickness(0));
                eq(0, top.bandThickness(2) + top.bandThickness(3));
            } else if (SignalLook.arrowLook(look)) {
                for (int e = 0; e < 4; e++) {
                    eq(0, top.bandThickness(e));
                }
            } else {
                eq(20, top.bandThickness(2));
                eq(20, top.bandThickness(3));
                eq(0, top.bandThickness(0) + top.bandThickness(1));
            }
        }
    }

    /* ------------------------------------------------------------------ demo and wiring */

    static void demo() throws Exception {
        boolean[] a = SignalDemo.sides(100);
        check(a[0] && !a[1], "left first");
        boolean[] b = SignalDemo.sides(Theme.SIGNAL_DEMO_AT[1] + 10);
        check(!b[0] && b[1], "then right");
        boolean[] c = SignalDemo.sides(Theme.SIGNAL_DEMO_AT[2] + Theme.SIGNAL_DEMO_GAP_MS + 10);
        check(c[0] && c[1], "then both (hazard)");
        boolean[] d = SignalDemo.sides(Theme.SIGNAL_DEMO_AT[3] + 10);
        check(!d[0] && !d[1], "then dark");
        // D12: the script itself keeps the hazard in step: a dark moment after the right-only part, then both sides lit together to the end
        boolean[] gap = SignalDemo.sides(Theme.SIGNAL_DEMO_AT[2] + 10);
        check(!gap[0] && !gap[1], "both sides are dark between the right-only part and the hazard");
        for (long t = Theme.SIGNAL_DEMO_AT[2] + Theme.SIGNAL_DEMO_GAP_MS; t < Theme.SIGNAL_DEMO_AT[3]; t += 50) {
            boolean[] h = SignalDemo.sides(t);
            check(h[0] && h[1], "hazard: both lit from the same moment at " + t);
        }
        eq(10000L, Theme.SIGNAL_DEMO_MS);
        final Clock clock = new Clock();
        final String[] car = {"0"};
        SignalDemo demo = new SignalDemo(new CarFeed.Source() {
            @Override
            public String read(int id) {
                return car[0];
            }
        }, clock);
        eq("0", demo.read(Theme.CAR_TURN_LEFT));
        check(!demo.active(), "not started: the real value passes through");
        demo.start();
        eq("1", demo.read(Theme.CAR_TURN_LEFT));
        eq("0", demo.read(Theme.CAR_TURN_RIGHT));
        clock.t += Theme.SIGNAL_DEMO_AT[2] + Theme.SIGNAL_DEMO_GAP_MS + 5;
        eq("1", demo.read(Theme.CAR_TURN_RIGHT));
        check(demo.active() && !demo.ended(), "still going");
        // any real 1 ends it at once and the real value shows
        car[0] = "1";
        eq("1", demo.read(Theme.CAR_TURN_RIGHT));
        check(demo.ended() && !demo.active(), "a real 1 ends the demo");
        car[0] = "0";
        demo.start();
        clock.t += Theme.SIGNAL_DEMO_MS + 1;
        eq("0", demo.read(Theme.CAR_TURN_LEFT));
        check(demo.ended(), "it ends after 10 s");
        demo.stop();
        check(!demo.active() && !demo.ended(), "stopped");
        String src = flat(code("SignalDemo"));
        check(!src.contains("write(") && !src.contains(".set("), "the demo only reads");
    }

    static void wiring() throws Exception {
        String painter = code("SignalPainter");
        String draw = painter.substring(painter.indexOf("void play("), painter.indexOf("public void save()")) + painter.substring(painter.indexOf("public void op("));
        check(!draw.contains("new ") && !draw.contains("Gradient") && !draw.contains("setShader"), "draw makes no object and builds no shader");
        String set = painter.substring(painter.indexOf("void set("), painter.indexOf("private static Path path("));
        check(set.contains("new LinearGradient") && set.contains("new RadialGradient"), "the gradients are made in set");
        check(!painter.contains("setShadowLayer") && !painter.contains("MaskFilter") && !painter.contains("LAYER_TYPE_SOFTWARE") && !painter.contains("setLayerType"),
                "no shadow layer, mask filter or software layer");
        String allow = new String(Files.readAllBytes(probeDir.resolve("test/app-allowlist.txt")), StandardCharsets.UTF_8);
        for (String w : new String[] {"android/graphics/LinearGradient", "android/graphics/RadialGradient", "android/graphics/Shader", "android/graphics/Paint#setShader"}) {
            check(allow.contains(w + "\n"), "allowlisted and justified: " + w);
        }
        check(!allow.contains("BlurMaskFilter") && !allow.contains("setShadowLayer") && !allow.contains("setLayerType"), "nothing else was allowed");
        // The view redraws the lit sides' boxes only, and the scene is rebuilt only on a change
        String view = flat(code("HudView"));
        check(view.contains("invalidate(b[0],b[1],b[2],b[3]);"), "a frame invalidates only the band boxes");
        check(view.contains("if(draw.looks(next)){painter.set(draw.scene());"), "the scene is made again only when the spec changed");
        check(!view.contains("newLinearGradient") && !view.contains("newRadialGradient"), "the view builds no shader");
        String paint = view.substring(view.indexOf("voidpaint(Canvasc)"));
        check(paint.contains("painter.play(c,draw,sigFrozen,Anim.now());"), "paint draws through the painter, from the state");
        // The window: every new look key reaches the open window and the demo has its own state
        String window = flat(code("HudWindow"));
        check(window.contains("voidlooks(SignalSpecnext){if(sigSpec.sameAs(next)){return;}"), "the window takes the look and compares it");
        check(window.contains("view.looks(sigSpec);"), "apply gives the view the look");
        check(window.contains("staticvoiddemo(booleanon,booleanleft,booleanright)"), "the demo has its own overlay state");
        String drive = flat(code("DriveService"));
        check(drive.contains("hud.looks(prefs.signalSpec(HudModes.shared().shown()));"), "the drive's window gets the looks");
        String layout = flat(code("LayoutPage"));
        check(layout.contains("HudWindow.looksLayout("), "the Layout page's edits reach the drive's window");
        check(!layout.contains("matchCard(") && !layout.contains("Theme.SIGNAL_LINK_LABEL") && !layout.contains("linkTurn"), "SS6: the Layout page holds no Turn signals button (the menu has the tab one tap away)");
        String hudPage = flat(code("HudPage"));
        check(!hudPage.contains("SettingsCodec.HUD_SIGNALS") && !hudPage.contains("Theme.SIGNAL_LINK_LABEL"), "the HUD page holds no turn-signal switch and no link: Turn signals is a tab (SS2, Q11)");
        // The page: stop paths, own preview, feed through the scripted source, the menu entry
        String act = flat(code("SettingsActivity"));
        check(act.contains("turn.stop();bsm.stop();hud.stop();layout.stop();") && act.contains("protectedvoidonStop(){visual.hide();turn.stop();bsm.stop();") && act.contains("protectedvoidonDestroy(){stopNotifLine();visual.hide();turn.stop();bsm.stop();"),
                "the demo stops on pause, stop and destroy");
        check(act.contains("turn.hide();turnShown=false;") && act.contains("add(turn.build());"), "the demo stops on a page change and the page is built");
        String page = flat(code("TurnSignalsPage"));
        check(page.contains("HudSignalFeed.with(demo,") && page.contains("newSignalPreview(context)"), "the demo runs through HudSignalFeed over the scripted source, in its own preview");
        check(page.contains("SignalDemo.onHud(prefs.hudPreview(),prefs.hudSignals(),prefs.hudOn())") && page.contains("HudWindow.demo(demoOnHud(),left,right);") && page.contains("if(demoOnHud()){openWindow();"), "one gate for the page window and the drive window");
        check(page.contains("HudWindow.demo(false,false,false);"), "the real values take over at once after it");
        check(page.contains("voidhide(){endDemo();}") && page.contains("voidstop(){endDemo();}"), "leaving the page and a stop both end the demo");
        check(!page.contains("Anim.Every") && !page.contains("Choreographer"), "the page runs no timer of its own");
        check(flat(code("NavIcon")).contains("SettingsPages.TURN"), "the menu entry has an icon");
        eq(Theme.SIGNAL_DEMO_MS, 10000L);
        // D12: the page has its own preview column beside the settings, which stays in view while they scroll; the settings rows hold no preview
        eq(PageFrame.PREVIEW, PageFrame.kindOf(SettingsPages.TURN));
        for (int font : new int[] {100, 130}) {
            for (boolean two : new boolean[] {false, true}) {
                int[] geo = PageGeometry.of(1600, font, PageFrame.kindOf(SettingsPages.TURN), false, two);
                check(geo[PageGeometry.PREVIEW] > 0, "a preview column at 1600 dp, font " + font);
            }
        }
        check(flat(code("SettingsActivity")).contains("column.addView(turn.previewColumn());"), "the Settings screen puts the page's column beside the settings");
        String turnSrc = flat(code("TurnSignalsPage"));
        check(!turnSrc.substring(turnSrc.indexOf("LinearLayoutbuild(){")).contains("newSignalPreview"), "the settings rows hold no preview");
        check(turnSrc.contains("LinearLayoutpreviewColumn(){") && turnSrc.contains("newSignalPreview(context)"), "the preview is in the page's own column");
    }

    /* ------------------------------------------------------------------ D12 */

    private static final class Rec implements SignalScene.Sink {
        int ops;
        int[] perSide = new int[2];
        float tx;
        float ty;
        int calls;
        SignalScene scene;

        @Override
        public void save() {
        }

        @Override
        public void clip(int l, int t, int r, int b) {
        }

        @Override
        public void translate(float dx, float dy) {
            tx = dx;
            ty = dy;
        }

        @Override
        public void op(int side, int index) {
            ops++;
            perSide[side]++;
            calls += scene == null ? 1 : SignalScene.drawCount(scene.side[side].ops[index]);
        }

        @Override
        public void restore() {
        }
    }

    static void hazardPhase() throws Exception {
        // The demo's hazard part through the feed: both sides blink together on every poll
        Clock c = new Clock();
        SignalDemo demo = new SignalDemo(null, c);
        demo.start();
        Seen s = new Seen();
        HudSignalFeed f = new HudSignalFeed(demo, new Ticks(), c, s);
        f.start();
        long t0 = c.t;
        int both = 0;
        int neither = 0;
        for (long dt = 0; dt < Theme.SIGNAL_DEMO_MS - 100; dt += 100) {
            c.t = t0 + dt;
            f.poll();
            if (dt >= Theme.SIGNAL_DEMO_AT[2] + Theme.SIGNAL_DEMO_GAP_MS) {
                eq(s.left, s.right);
                both += s.left ? 1 : 0;
                neither += s.left ? 0 : 1;
            }
        }
        check(both > 0 && neither > 0, "the hazard part lit both and went dark both, in step: " + both + "/" + neither);
        // A real hazard: the right indicator turns on later than the left one; from then on the two blink together
        final Clock c2 = new Clock();
        final long start = c2.t;
        CarFeed.Source real = new CarFeed.Source() {
            @Override
            public String read(int id) {
                return id == Theme.CAR_TURN_LEFT || c2.t >= start + 250 ? "1" : "0";
            }
        };
        Seen s2 = new Seen();
        HudSignalFeed f2 = new HudSignalFeed(real, new Ticks(), c2, s2);
        f2.start();
        int lit = 0;
        for (long dt = 0; dt < 4000; dt += 10) {
            c2.t = start + dt;
            f2.poll();
            if (dt >= 260) {
                eq(s2.left, s2.right);
                lit += s2.left ? 1 : 0;
            }
        }
        check(lit > 0, "and it still blinks");
    }

    static void hudGate() throws Exception {
        for (int bits = 0; bits < 8; bits++) {
            boolean a = (bits & 1) != 0;
            boolean b = (bits & 2) != 0;
            boolean cc = (bits & 4) != 0;
            eq(a && b && cc, SignalDemo.onHud(a, b, cc));
        }
        String page = flat(code("TurnSignalsPage"));
        check(page.contains("HudWindow.demo(demoOnHud(),left,right);"), "the drive's window gets the demo through the same gate");
        check(!page.contains("HudWindow.demo(true,"), "no ungated demo on the real HUD");
    }

    /** Whether any of a sweep's drawing is left lit inside its clips after the run: the head glow and the tail, moved by the end offset. */
    private static boolean litAfterRun(SignalScene.Group g) {
        float off = SignalScene.offset(g, Theme.SIGNAL_SWEEP_RUN_MS);
        for (SignalScene.Op o : g.ops) {
            float lo;
            float hi;
            if (o.kind == SignalScene.RADIAL) {
                lo = o.g[0] - o.g[2] + off;
                hi = o.g[0] + o.g[2] + off;
            } else {
                lo = o.g[0] + off;
                hi = o.g[2] + off;
            }
            for (int[] c : g.clips) {
                if (hi > c[0] + 0.5f && lo < c[2] - 0.5f) {
                    return true;
                }
            }
        }
        return false;
    }

    static void darkSweep() throws Exception {
        int[][] settings = {{14, 100, 50}, {30, 250, 20}, {Theme.SIGNAL_BAND_MAX, Theme.SIGNAL_REACH_MAX, Theme.SIGNAL_LEN_MIN}, {Theme.SIGNAL_BAND_MIN, Theme.SIGNAL_REACH_MIN, 100},
            {60, 25, 100}, {2, 250, 100}};
        int checked = 0;
        for (HudMode mode : HudMode.values()) {
            for (int[] st : settings) {
                for (int edge = 0; edge < 2; edge++) {
                    Map<String, Object> m = store(SettingsCodec.HUD_SIG_LOOK, SignalLook.SWEEP, SettingsCodec.HUD_SIG_BAND, st[0], SettingsCodec.HUD_SIG_REACH, st[1],
                            SettingsCodec.HUD_SIG_LEN, st[2], SettingsCodec.HUD_SIG_SWEEP_EDGE, edge);
                    SignalScene sc = scene(m, mode);
                    for (int side = 0; side < 2; side++) {
                        if (sc.fellBack(side)) {
                            continue;
                        }
                        check(!litAfterRun(sc.side[side]), "after the run nothing is lit: " + mode + " " + Arrays.toString(st) + " side " + side + " off " + SignalScene.offset(sc.side[side], Theme.SIGNAL_SWEEP_RUN_MS) + " run " + sc.side[side].run + " exit " + sc.side[side].exit + " clips " + Arrays.deepToString(sc.side[side].clips) + " ops0 " + Arrays.toString(sc.side[side].ops[0].g) + " ops1 " + Arrays.toString(sc.side[side].ops[1].g));
                        checked++;
                    }
                }
            }
        }
        check(checked > 20, "sweeps checked: " + checked);
        SignalScene.Group g = scene(store(SettingsCodec.HUD_SIG_LOOK, SignalLook.SWEEP, SettingsCodec.HUD_SIG_BAND, 30, SettingsCodec.HUD_SIG_REACH, 250), HudMode.STANDARD).side[1];
        check(g.exit >= g.tail && g.exit > 0, "exit covers the glow");
    }

    static void minLit() throws Exception {
        int[] area = HudLayout.fullArea();
        int[][] ar = boxes(new HashMap<String, Object>(), HudMode.STANDARD);
        // A strip with a 10 px piece left by a box: below the least lit length, so both sides fall back (D9)
        int top = area[1] + 10 + Theme.SIGNAL_GAP_PX;
        SignalSpec strip = new SignalSpec(SignalLook.STRIP, 100, 100, Theme.SIGNAL_BAND_MIN, 13, Theme.SIGNAL_CAR_GREEN, false, 100, new int[] {0, 0}, area,
                new int[][] {{area[0], top, area[2], area[3] - 2 * top}});
        SignalScene s1 = SignalScene.build(strip, ar[0], ar[1]);
        check(s1.fellBack(0) && s1.fellBack(1), "a strip that shows 10 px falls back");
        int top2 = area[1] + 30 + Theme.SIGNAL_GAP_PX;
        SignalSpec ok = new SignalSpec(SignalLook.STRIP, 100, 100, Theme.SIGNAL_BAND_MIN, 13, Theme.SIGNAL_CAR_GREEN, false, 100, new int[] {0, 0}, area,
                new int[][] {{area[0], top2, area[2], area[3] - 2 * top2}});
        SignalScene s2 = SignalScene.build(ok, ar[0], ar[1]);
        check(!s2.fellBack(0) && !s2.fellBack(1), "30 px shows");
        // The sweep: 10 px of run left of a box
        SignalSpec sweep = new SignalSpec(SignalLook.SWEEP, 100, 100, Theme.SIGNAL_BAND_MIN, 13, Theme.SIGNAL_CAR_GREEN, false, 100, new int[] {0, 0}, area,
                new int[][] {{area[0] + 10 + Theme.SIGNAL_GAP_PX, area[1], area[2], area[3]}});
        check(SignalScene.build(sweep, ar[0], ar[1]).fellBack(0), "a sweep run that shows 10 px falls back");
        SignalSpec sweepOk = new SignalSpec(SignalLook.SWEEP, 100, 100, Theme.SIGNAL_BAND_MIN, 13, Theme.SIGNAL_CAR_GREEN, false, 100, new int[] {0, 0}, area,
                new int[][] {{area[0] + 30 + Theme.SIGNAL_GAP_PX, area[1], area[2], area[3]}});
        check(!SignalScene.build(sweepOk, ar[0], ar[1]).fellBack(0), "a 30 px sweep run shows");
        check(flat(code("LayoutPage")).contains("fallbackNote.setVisibility(HudArrows.signalsOn(m)&&SignalScene.anyFellBack(m,model.mode())"), "the Layout page shows the fallback note");
        check(flat(code("TurnSignalsPage")).contains("SignalScene.anyFellBack(m,mode)"), "and so does the Turn signals page");
    }

    static void playing() throws Exception {
        // P8: lit sides are drawn, from the state itself; dark ones are not
        HudArrowDraw d = new HudArrowDraw();
        int[][] ar = boxes(new HashMap<String, Object>(), HudMode.STANDARD);
        d.set(true, ar[0], ar[1]);
        Rec none = new Rec();
        none.scene = d.scene();
        d.play(none, false, 100);
        eq(0, none.ops);
        d.lit(true, false, 100);
        Rec left = new Rec();
        left.scene = d.scene();
        d.play(left, false, 150);
        check(left.perSide[0] > 0 && left.perSide[1] == 0, "the lit left side is drawn, the right is not");
        d.lit(true, true, 200);
        Rec both = new Rec();
        both.scene = d.scene();
        d.play(both, false, 250);
        check(both.perSide[0] > 0 && both.perSide[1] > 0, "both when both are lit");
        d.lit(false, false, 300);
        Rec off = new Rec();
        off.scene = d.scene();
        d.play(off, false, 350);
        eq(0, off.ops);
        d.set(false, ar[0], ar[1]);
        d.lit(true, true, 400);
        Rec hidden = new Rec();
        d.play(hidden, false, 450);
        eq(0, hidden.ops);
        // P6: a sweep moves between frames and a march steps; frozen shows one fixed frame
        HudArrowDraw sw = new HudArrowDraw();
        sw.set(true, ar[0], ar[1]);
        sw.looks(SignalSpec.of(store(SettingsCodec.HUD_SIG_LOOK, SignalLook.SWEEP), HudMode.STANDARD));
        sw.lit(false, true, 1000);
        float last = -1;
        for (long t = 1010; t <= 1300; t += 30) {
            Rec r = new Rec();
            sw.play(r, false, t);
            check(r.tx > last, "the sweep moved between frames at " + t + ": " + r.tx + " after " + last);
            last = r.tx;
        }
        Rec a = new Rec();
        Rec b = new Rec();
        sw.play(a, true, 1010);
        sw.play(b, true, 1200);
        eq(a.tx, b.tx);
        check(a.tx > 0, "the frozen frame is part way along the run");
        HudArrowDraw mr = new HudArrowDraw();
        mr.set(true, ar[0], ar[1]);
        mr.looks(SignalSpec.of(store(SettingsCodec.HUD_SIG_LOOK, SignalLook.MARCH), HudMode.STANDARD));
        mr.lit(true, false, 0);
        Rec m1 = new Rec();
        Rec m2 = new Rec();
        mr.play(m1, false, 100);
        mr.play(m2, false, 400);
        eq(0f, m1.ty, "the march never moves up or down");
        eq(0f, m2.ty, "not at the next frame either");
        // the painter and the scene make the translate
        check(flat(code("SignalPainter")).contains("publicvoidtranslate(floatdx,floatdy){canvas.translate(dx,dy);}"), "the painter translates the canvas");
        check(flat(code("SignalScene")).contains("s.translate(off,0);") && !flat(code("SignalScene")).contains("s.translate(0,off);"), "the scene moves a sweep along x and a march not at all (7 Dec list g)");
        check(flat(code("SignalPainter")).contains("state.play(this,frozen,now)"), "the painter plays the state's scene");
        // E12 on the recording stand-in: calls counted from what play does, every look, mode and extreme, equal to the scene's own count; shape 8 is two
        int most = 0;
        for (HudMode mode : HudMode.values()) {
            for (int look = 0; look < Theme.SIGNAL_LOOK_NAMES.length; look++) {
                for (int strength : new int[] {Theme.SIGNAL_STRENGTH_MIN, Theme.SIGNAL_STRENGTH_MAX}) {
                    Map<String, Object> m = store(SettingsCodec.HUD_SIG_LOOK, look, SettingsCodec.HUD_SIG_STRENGTH, strength, SettingsCodec.HUD_SIG_SHAPE, 8);
                    HudArrowDraw h = new HudArrowDraw();
                    int[][] bx = boxes(m, mode);
                    h.set(true, bx[0], bx[1]);
                    h.looks(SignalSpec.of(m, mode));
                    h.lit(true, true, 0);
                    Rec r = new Rec();
                    r.scene = h.scene();
                    h.play(r, false, 10);
                    eq(h.scene().calls(true, true), r.calls);
                    most = Math.max(most, r.calls);
                    check(r.calls <= 120, "calls per frame within the bound 120: look " + look + " " + mode);
                }
            }
        }
        check(most > 0, "counted");
        eq(2, scene(store(SettingsCodec.HUD_SIG_SHAPE, 8), HudMode.STANDARD).calls(true, false));
        maxCalls = Math.max(maxCalls, most);
    }
}
