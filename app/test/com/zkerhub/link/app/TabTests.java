package com.zkerhub.link.app;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Plain-JVM tests for the hidden tab drawn as the sign's flag (rail-hidden-tab H1, H1a; rows H-C1 to H-C14). The geometry, the ring and
 * the glow are plain functions of {@link SignRenderer}, checked over rail densities, both edges and every glow strength; what only a
 * canvas or a window can show is pinned in the source, and the car look (H-C9) is in the builder report.
 */
public final class TabTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    private static final float[] DENSITIES = {1f, 1.5f, 2f, 2.25f, 3f};
    private static final float EPS = 0.001f;

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("H-C1 the flat side is on the docked edge, the round side faces in, the right edge mirrors the left", TabTests::edges);
        run("H-C2 40, 90, 110 and no limit: the number fits its box, no limit is the sign's faded dash", TabTests::limits);
        run("H-C3 the ring thickens with the warning's effect and fades with it; no red dot is left", TabTests::warning);
        run("H-C4 the tab takes the sign's own paints, so day and night are the sign's colours", TabTests::dayNight);
        run("H-C5 H-C6 H-C7 the tab keeps its 76 x 120 window, its tap and drag maths and its own size", TabTests::footprint);
        run("H-C8 H-C13 one Path and one RectF are kept, no clip, no new loop or timer", TabTests::noExtras);
        run("H-C10 the D and its widest glow fit the window at every density, edge and strength", TabTests::inside);
        run("H-C11 a dragged tab keeps the side it was hidden on until the release decides", TabTests::dragSide);
        run("H-C12 the tab follows colour, blink and glow strength; shake, larger sign, marks and badge are left out", TabTests::looks);
        run("H-C14 110 fits the inner box at every density, thick or plain number", TabTests::numberBox);
        run("H-C15 each look: flat on the docked edge, inside the window with its glow, left and right, the Plate red while warning, no chevron", TabTests::looksGeometry);
        run("H-C15 H2a every look is as high as the window leaves, and its number is at least the old tab text for 1 and 2 digits, 75 % for 3 (H2c)", TabTests::sizes);
        run("H2c the number keeps TAB_NUMBER_GAP_DP clear of the ring at its thickest or the stripe, and 2 dp from the flat edge, 40 and 110, rest and warning, all three looks", TabTests::numberGap);
        run("H-C15 the pill and the Plate follow colour, blink and glow; shake, larger sign, marks and badge are left out", TabTests::boxFollows);
        run("H2c the box looks mirror on the right edge: outline points, corner order, number x, and the ink crossfade", TabTests::boxMirror);
        run("T-M1 H3 the right edge's plan is the left's mirrored, op by op: points, arcs (box, start, sweep) and the number's x, every look, number, state and density", TabTests::planMirror);
        run("T-M2 H3 every op is inside the window, the flat side is on the docked edge, the number keeps its edge gap, ring gap and size floors", TabTests::planInside);
        run("T-M3 H3 the ink and the red-face number crossfade with the effect, sum to the tab's opacity and sit on one spot", TabTests::planOpacity);
        run("T-M4 H3 the plan is what 41dd4e9 drew: golden numbers for the Flag, the Plate and the pill", TabTests::planGolden);
        run("RT3 (E4) a tab faded for no limit keeps its ring and face at the dim and its number at TAB_NO_LIMIT_INK_ALPHA", TabTests::noLimitDash);
        run("H4a the Plate's stripe is one filled shape, whole over the middle and narrowing smoothly to 60 % at both ends, on both edges", TabTests::stripeTaper);
        run("H3a the tab's draw log, op by op over the golden matrix, is the one 41dd4e9 drew (test/golden/tab-draw-log.txt)", TabTests::drawGolden);
        run("H4d drawing the tab leaves the sign's paints as they were: draw, tab, draw and tab, draw match, screen and HUD", TabTests::paintLeak);
        run("H3 the tab is drawn by replaying its plan, with no geometry or allocation of its own", TabTests::planReplay);
        run("H-C16 the Hidden tab setting is stored, falls back to Flag, is reset by Reset section and drives the drawing", TabTests::setting);
        run("H-C17 the Overlay page has the Hidden tab row and its tile shows the tab", TabTests::page);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " tab cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   tab " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL tab " + name + ": " + t);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void near(float expected, float actual, String message) {
        if (Math.abs(expected - actual) > EPS) {
            throw new AssertionError(message + ": expected <" + expected + "> but was <" + actual + ">");
        }
    }

    private static SourcePins pins() {
        return new SourcePins(probeDir);
    }

    private static float w(float density) {
        return (int) (Theme.TAB_WIDTH_DP * density);
    }

    private static float h(float density) {
        return (int) (Theme.TAB_HEIGHT_DP * density);
    }

    /** The plan's number measurer: digits of a wide font, 0.62 of the size each, centred as the golden numbers of {@link #planGolden} were captured. */
    private static final TabPlan.Ink INK = new TabPlan.Ink() {
        @Override
        public float width(boolean rail, float size, String text) {
            return text.length() * 0.62f * size;
        }

        @Override
        public float middle(boolean rail, float size) {
            return -0.325f * size;
        }
    };

    /** The plan as the HUD draws it. */
    private static TabPlan plan(int look, boolean right, float d, SignState s, float opacity, int glowPct, boolean thick) {
        return plan(look, right, d, s, opacity, glowPct, thick, true);
    }

    /** The plan for the HUD look or the screen look; the rail draws the screen look (RailView), where blink does not dip the tab. */
    private static TabPlan plan(int look, boolean right, float d, SignState s, float opacity, int glowPct, boolean thick, boolean hud) {
        TabPlan p = new TabPlan();
        TabPlan.build(p, look, right, w(d), h(d), s, opacity, hud, glowPct, thick, INK);
        return p;
    }

    private static SignState state(String text, WarningLook look, float warn, float pulse, float caution) {
        return new SignState(text, warn, pulse, false, false, caution, look);
    }

    /** One case of the plan matrix: a look, a density, a number, a sign state and a glow strength. */
    interface Each {
        void at(int tabLook, float d, boolean thick, SignState s, float opacity, int glowPct, String at) throws Exception;
    }

    /** Every look x density x thick x digits (40, 110, none) x sign look (colour, motion, glow, blink) x state (rest, fading, warning) x opacity. */
    private static void each(Each e) throws Exception {
        for (int tabLook : LOOKS) {
            for (float d : new float[] {1f, 2.25f}) {
                for (boolean thick : new boolean[] {false, true}) {
                    for (String text : new String[] {"40", "110", "—"}) {
                        for (WarningLook.Colour col : WarningLook.Colour.values()) {
                            for (WarningLook.Motion mo : new WarningLook.Motion[] {WarningLook.Motion.PULSE, WarningLook.Motion.NONE}) {
                                for (boolean glow : new boolean[] {true, false}) {
                                    for (boolean blink : new boolean[] {false, true}) {
                                        WarningLook look = WarningLook.builder().colour(col).motion(mo).glow(glow).blink(blink).build();
                                        for (float warn : new float[] {0, 0.5f, 1}) {
                                            for (float pulse : new float[] {0, 0.3f}) {
                                                for (float caution : new float[] {0, 0.7f}) {
                                                    for (float opacity : new float[] {1, 0.4f}) {
                                                        String at = " [look " + tabLook + " d " + d + " thick " + thick + " " + text + " " + col + " " + mo + " glow " + glow + " blink " + blink
                                                                + " warn " + warn + " pulse " + pulse + " caution " + caution + " opacity " + opacity + "]";
                                                        e.at(tabLook, d, thick, state(text, look, warn, pulse, caution), opacity, GLOW_PCT, at);
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static final int GLOW_PCT = 100;

    /**
     * The extent of a path op: x from, x to, y from, y to. A stroke's half width is added to every point except one on the docked edge (a butt end
     * there reaches no further in x); {@code grown} false gives the path's own points. Arcs are sampled along their sweep, ends included.
     */
    private static float[] extent(TabPlan.Op o, boolean right, float w, boolean grown) {
        float hw = grown && o.kind == TabPlan.STROKE ? o.width / 2 : 0;
        float edge = right ? w : 0;
        float[] b = {Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int i = 0; i < o.segs; i++) {
            int at = i * TabPlan.SEG_VALUES;
            int n = o.type[i] == TabPlan.ARC ? 12 : 0;
            for (int t = 0; t <= n; t++) {
                float x;
                float y;
                if (o.type[i] == TabPlan.ARC) {
                    float cx = (o.v[at] + o.v[at + 2]) / 2;
                    float cy = (o.v[at + 1] + o.v[at + 3]) / 2;
                    float r = (o.v[at + 2] - o.v[at]) / 2;
                    double a = Math.toRadians(o.v[at + 4] + o.v[at + 5] * t / n);
                    x = cx + r * (float) Math.cos(a);
                    y = cy + r * (float) Math.sin(a);
                } else {
                    x = o.v[at];
                    y = o.v[at + 1];
                }
                float gx = Math.abs(x - edge) < EPS ? 0 : hw;
                b[0] = Math.min(b[0], x - gx);
                b[1] = Math.max(b[1], x + gx);
                b[2] = Math.min(b[2], y - hw);
                b[3] = Math.max(b[3], y + hw);
            }
        }
        return b;
    }

    private static TabPlan.Op first(TabPlan p, int kind, int paint) {
        for (int i = 0; i < p.count; i++) {
            if (p.ops[i].kind == kind && p.ops[i].paint == paint) {
                return p.ops[i];
            }
        }
        return null;
    }

    private static int count(TabPlan p, int paint) {
        int n = 0;
        for (int i = 0; i < p.count; i++) {
            n += p.ops[i].paint == paint ? 1 : 0;
        }
        return n;
    }

    /** The plan's number: the first text, drawn in the look's own ink. */
    private static TabPlan.Op ink(TabPlan p) {
        for (int i = 0; i < p.count; i++) {
            if (p.ops[i].kind == TabPlan.TEXT) {
                return p.ops[i];
            }
        }
        throw new AssertionError("the plan has no number");
    }

    private static boolean isBox(int tabLook) {
        return tabLook != Theme.TAB_FLAG;
    }

    private static boolean redFace(int tabLook, WarningLook look, float effect) {
        return isBox(tabLook) ? SignRenderer.tabRed(tabLook, look, effect) : look.colour == WarningLook.Colour.INVERTED && effect > 0;
    }

    /** Two plans are the same, op by op and field by field. */
    private static void samePlan(TabPlan a, TabPlan b, String at) {
        eq(a.count, b.count);
        for (int i = 0; i < a.count; i++) {
            TabPlan.Op x = a.ops[i];
            TabPlan.Op y = b.ops[i];
            check(x.kind == y.kind && x.paint == y.paint && x.rail == y.rail && x.close == y.close && x.segs == y.segs && x.alpha == y.alpha && Objects.equals(x.text, y.text), "op " + i + " differs in kind" + at);
            near(x.width, y.width, "op " + i + " width" + at);
            near(x.opacity, y.opacity, "op " + i + " opacity" + at);
            near(x.x, y.x, "op " + i + " x" + at);
            near(x.y, y.y, "op " + i + " y" + at);
            near(x.size, y.size, "op " + i + " size" + at);
            near(x.strokeWidth, y.strokeWidth, "op " + i + " stroke" + at);
            for (int j = 0; j < x.segs; j++) {
                check(x.type[j] == y.type[j], "op " + i + " seg type" + at);
                for (int v = 0; v < TabPlan.SEG_VALUES; v++) {
                    near(x.v[j * TabPlan.SEG_VALUES + v], y.v[j * TabPlan.SEG_VALUES + v], "op " + i + " seg " + j + " value " + v + at);
                }
            }
        }
    }

    static void edges() throws Exception {
        for (float d : DENSITIES) {
            float[] l = SignRenderer.tabOutline(w(d), h(d), 0, false);
            float[] r = SignRenderer.tabOutline(w(d), h(d), 0, true);
            near(0, l[0], "left: the flat side is on x = 0");
            near(w(d), r[0], "right: the flat side is on the window's right side");
            check(l[3] >= 0 && l[3] + l[6] <= w(d) + EPS, "left: the round side faces in, inside the window");
            check(r[3] <= w(d) && r[3] - r[6] >= -EPS, "right: the round side faces in, inside the window");
            // The round side reaches furthest from its own edge: the arc's far point is on the inner side
            check(l[4] + l[6] > l[4] && r[4] - r[6] < r[4], "the arc bulges away from the edge");
            for (int i : new int[] {0, 3, 4}) {
                near(w(d) - l[i], r[i], "the right edge is the left one mirrored, x entry " + i);
            }
            for (int i : new int[] {1, 2, 5, 6}) {
                near(l[i], r[i], "the right edge is the left one mirrored, entry " + i);
            }
            // The D is centred in the window's height
            near(h(d) / 2, (l[1] + l[2]) / 2, "centred in the height");
        }
        // The plan: the Flag's face starts on the docked edge and its number is placed from that edge (mirroring itself is T-M1)
        for (float d : DENSITIES) {
            for (boolean docked : new boolean[] {false, true}) {
                TabPlan tp = plan(Theme.TAB_FLAG, docked, d, state("40", WarningLook.DEFAULT, 0, 0, 0), 1, 0, true);
                near(docked ? w(d) : 0, first(tp, TabPlan.FILL, TabPlan.FACE).v[0], "the Flag's face starts on the docked edge");
                near(SignRenderer.tabNumberX(w(d), SignRenderer.tabNumberBox(w(d), h(d)), docked), ink(tp).x, "the Flag's number is placed through tabNumberX");
            }
        }
        SourcePins p = pins();
        String placer = p.flat("RailPlacer");
        check(placer.contains(SourcePins.squash("view.setHidden(o.hidden, o.side == Options.RIGHT);")), "the placer gives the tab its stored edge");
        check(placer.contains(SourcePins.squash("placed.side == Options.RIGHT ? a[0] - w : 0")), "the window is on that same edge");
        String view = p.flat("RailView");
        check(view.contains(SourcePins.squash("tabRight = right;")) && view.contains(SourcePins.squash("tabRight, state.tabSign()")), "the view keeps and draws its edge");
    }

    /** Digit widths of a wide font, a little over the real ones, for a number of {@code digits} digits at text size {@code size}. */
    private static float measured(int digits, float size) {
        return digits * 0.62f * size;
    }

    static void limits() throws Exception {
        for (float d : DENSITIES) {
            float[] box = SignRenderer.tabNumberBox(w(d), h(d));
            float size = SignRenderer.tabNumberSize(h(d));
            for (boolean thick : new boolean[] {false, true}) {
                for (String text : new String[] {"40", "90", "110", "—"}) {
                    float shown = SignRenderer.numberFit(size, measured(text.length(), size), box[1], thick);
                    check(shown > 0 && shown <= size + EPS, "readable size for " + text);
                    check(measured(text.length(), shown) + (thick ? shown * Theme.NUMBER_STROKE : 0) <= box[1] + EPS, text + " fits its box at density " + d);
                }
            }
        }
        // No limit: the sign is the one the rail has, a dash, drawn faded as the list's signs are
        RailState none = new RailState();
        check(!none.hudHas, "no limit by default");
        check(none.sign().text.equals("—"), "the sign says a dash");
        check(pins().flat("RailView").contains(SourcePins.squash("state.hudHas ? 1 : Theme.RAIL_DIM_ALPHA")), "a source with no limit is faded");
        pins().same("RailView", "private void drawTab(Canvas c)",
                "{ renderer.drawTab(c, getWidth(), getHeight(), tabRight, state.tabSign(), state.hudHas ? 1 : Theme.RAIL_DIM_ALPHA, tabLook); }");
    }

    static void warning() throws Exception {
        for (float d : DENSITIES) {
            float base = SignRenderer.ringStroke(SignRenderer.diameterOf(h(d))) * Theme.TAB_RING_SHARE; // H2c: the sign's ring, narrowed by the tab's share
            near(base, SignRenderer.tabRing(h(d), 0), "no warning, the sign's ring times the tab share");
            near(base * Theme.TAB_WARN_RING_FACTOR, SignRenderer.tabRing(h(d), 1), "full warning, the Theme factor");
            near(base * (1 + (Theme.TAB_WARN_RING_FACTOR - 1) * 0.5f), SignRenderer.tabRing(h(d), 0.5f), "half way");
            float last = 0;
            for (int i = 0; i <= 20; i++) {
                float ring = SignRenderer.tabRing(h(d), i / 20f);
                check(ring >= last, "the ring grows with the effect");
                last = ring;
            }
        }
        near(1.6f, Theme.TAB_WARN_RING_FACTOR, "the designer's factor");
        // The pulse moves the effect, and the ring follows it: the ring at the pulse's low and high points differ
        WarningLook pulse = WarningLook.DEFAULT;
        float low = SignRenderer.tabRing(h(2), SignRenderer.effect(pulse, 1, 0));
        float high = SignRenderer.tabRing(h(2), SignRenderer.effect(pulse, 1, 0.5f));
        check(pulse.motion == WarningLook.Motion.PULSE && high > low, "the ring follows the pulse");
        near(SignRenderer.ringStroke(SignRenderer.diameterOf(h(2))) * Theme.TAB_RING_SHARE, SignRenderer.tabRing(h(2), SignRenderer.effect(pulse, 0, 0.5f)), "no warning, no thick ring");
        // One predicate, the sign's own warning: the ring is made from effect(), nothing reads the ON flag, and there is no dot
        for (float warn : new float[] {0, 0.5f, 1}) {
            for (float phase : new float[] {0, 0.5f}) {
                float effect = SignRenderer.effect(WarningLook.DEFAULT, warn, phase);
                TabPlan tp = plan(Theme.TAB_FLAG, false, 2, state("40", WarningLook.DEFAULT, warn, phase, 0), 1, 0, true);
                near(SignRenderer.tabRing(h(2), effect), first(tp, TabPlan.STROKE, TabPlan.RING_IDLE).width, "the ring follows effect() of the sign's warning " + warn + " " + phase);
            }
        }
        String view = pins().flat("RailView");
        check(!view.contains("state.on") && !view.contains("TAB_DOT"), "the view reads no ON flag and has no dot");
        check(!SourcePins.squash(java.nio.file.Files.readString(probeDir.resolve("src/com/zkerhub/link/app/Theme.java"))).contains("TAB_DOT_DP"), "the dot's size is gone");
        check(!drawTab().contains("drawCircle"), "no dot on the tab");
    }

    private static String drawTab() throws Exception {
        return pins().body("RailView", "private void drawTab(Canvas c)", 1);
    }

    /** The plan's source, comments out: where the tab's drawing decisions are (H3). */
    private static String drawTabBody() throws Exception {
        return pins().flat("TabPlan");
    }

    private static String replayBody() throws Exception {
        return pins().body("SignRenderer", "private void replay(Canvas c, TabPlan.Op op)", 1);
    }

    static void dayNight() throws Exception {
        int[] day;
        int[] night;
        Theme.apply(false);
        day = SignRenderer.palette(false);
        Theme.apply(true);
        night = SignRenderer.palette(false);
        Theme.apply(false);
        boolean differs = false;
        for (int i = 0; i < day.length; i++) {
            differs |= day[i] != night[i];
        }
        check(differs, "the sign's colours change with day and night");
        // The tab paints with the sign's paints only: no colour of its own, and a restyle reaches it
        String draw = drawTabBody();
        check(!draw.contains("setColor") && !java.util.regex.Pattern.compile("Theme[.][a-z]").matcher(draw).find() && !draw.contains("Color."), "the tab sets no colour of its own");
        check(!replayBody().contains("setColor") && !replayBody().contains("Theme.") && !replayBody().contains("Color."), "nor does the replay");
        check(drawTab().indexOf("Theme.RAIL_DIM_ALPHA") > 0 && !drawTab().contains("Theme.rail"), "the tab reads no rail colour");
        check(pins().body("RailView", "void restyle()", 1).contains("renderer.restyle();"), "a restyle restyles the renderer that draws the tab");
    }

    static void footprint() throws Exception {
        eq(76, Theme.TAB_WIDTH_DP);
        eq(120, Theme.TAB_HEIGHT_DP);
        check(Theme.TAB_WIDTH_DP >= Theme.TOUCH_MIN_DP && Theme.TAB_HEIGHT_DP >= Theme.TOUCH_MIN_DP, "still a touch target");
        SourcePins p = pins();
        p.same("RailView", "int tabWidthPx()", "{ return (int) (Theme.TAB_WIDTH_DP * density); }");
        p.same("RailView", "int tabHeightPx()", "{ return (int) (Theme.TAB_HEIGHT_DP * density); }");
        p.same("RailView", "private float dp(float v)", "{ return v * density * (hidden ? 1 : scale); }");
        String placer = p.flat("RailPlacer");
        // The dock maths of the hidden window and its drag are the ones before the tab was redrawn
        check(placer.contains(SourcePins.squash("int x = tabDrag && dragging ? lastX : placed.side == Options.RIGHT ? a[0] - w : 0;")), "dock x");
        check(placer.contains(SourcePins.squash("int y = tabDrag && dragging ? lastY : RailDrag.finePx(prefs.tabFine(placed.yFine), a[1], h);")), "dock y");
        check(placer.contains(SourcePins.squash("lastX = RailDrag.clamp(originX + Math.round(rawX - startRawX), a[0], view.tabWidthPx());")), "drag x");
        check(placer.contains(SourcePins.squash("lastY = RailDrag.clamp(originY + Math.round(rawY - startRawY), a[1], view.tabHeightPx());")), "drag y");
        check(placer.contains(SourcePins.squash("prefs.setTab(side, RailDrag.fine(lastY, a[1], view.tabHeightPx()));")), "release");
        check(placer.contains(SourcePins.squash("public void reveal() { prefs.setHidden(false); apply(prefs.options()); }")), "a tap shows the rail again");
        // The tab draws in its window's own pixels: no rail size step reaches it
        String draw = drawTab();
        check(!draw.contains("dp(") && !draw.contains("scale"), "the tab's size is its window's");
    }

    private static void eq(int expected, int actual) {
        if (expected != actual) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }

    static void noExtras() throws Exception {
        SourcePins p = pins();
        String sign = p.flat("SignRenderer");
        eq(1, SourcePins.count(sign, "newPath("));
        eq(1, SourcePins.count(sign, "newRectF("));
        check(sign.contains(SourcePins.squash("private final Path tabPath = new Path();")) && sign.contains(SourcePins.squash("private final RectF tabOval = new RectF();")),
                "both are fields");
        for (String s : new String[] {p.flat("SignRenderer"), drawTab(), p.flat("TabPlan")}) {
            check(!s.contains("clipPath") && !s.contains("clipOutPath"), "the tab clips no path");
        }
        eq(0, SourcePins.count(p.flat("RailView"), "newPath("));
        // Nothing the tab draws starts a loop, a timer or an animation of its own
        String tab = drawTabBody() + replayBody() + drawTab();
        for (String banned : new String[] {"Anim", "Handler", "postInvalidate", "postDelayed", "postOnAnimation", "ValueAnimator", "Choreographer", "Timer", "currentTimeMillis",
                "nanoTime", "start()"}) {
            check(!tab.contains(banned), "the tab draws with no " + banned);
        }
    }

    static void inside() throws Exception {
        for (float d : DENSITIES) {
            float w = w(d);
            float h = h(d);
            float height = SignRenderer.diameterOf(h);
            check(height < h, "the D is sized down to leave the glow room");
            for (int pct = 0; pct <= 100; pct += 5) {
                for (boolean right : new boolean[] {false, true}) {
                    WarningLook glow = WarningLook.DEFAULT;
                    check(glow.glow, "the default look has the glow");
                    float g = SignRenderer.tabGlow(glow, h, 1, pct);
                    float[] o = SignRenderer.tabOutline(w, h, g, right);
                    String at = " at density " + d + ", strength " + pct + (right ? ", right" : ", left");
                    check(o[1] >= -EPS && o[2] <= h + EPS, "the glow is inside the height" + at);
                    float far = right ? o[4] - o[6] : o[4] + o[6];
                    check(far >= -EPS && far <= w + EPS, "the glow's far point is inside the width" + at);
                    check(o[3] >= -EPS && o[3] <= w + EPS, "the flat part is inside" + at);
                    // The D itself, without the glow, is inside as well
                    float[] body = SignRenderer.tabOutline(w, h, 0, right);
                    check(body[1] >= 0 && body[2] <= h + EPS, "the D is inside" + at);
                }
            }
        }
        // The glow bands go out from the D by their own offset, up to the glow width and no further, and are drawn under the face
        for (float d : DENSITIES) {
            for (int pct = 0; pct <= 100; pct += 35) {
                for (boolean right : new boolean[] {false, true}) {
                    float h = h(d);
                    float glowNow = SignRenderer.tabGlow(WarningLook.DEFAULT, h, 1, pct);
                    TabPlan tp = plan(Theme.TAB_FLAG, right, d, state("40", WarningLook.DEFAULT, 1, 0.5f, 0), 1, pct, true);
                    int n = Theme.GLOW_STEPS;
                    String at = " density " + d + " strength " + pct;
                    eq(glowNow > 0 ? n : 0, count(tp, TabPlan.GLOW));
                    float sum = 0;
                    for (int i = 0; i < count(tp, TabPlan.GLOW); i++) {
                        check(tp.ops[i].paint == TabPlan.GLOW, "the bands come first, under the face" + at);
                        sum += tp.ops[i].width;
                    }
                    near(glowNow, sum, "the bands add up to the glow's width" + at);
                    if (glowNow > 0) {
                        float top = (h - SignRenderer.diameterOf(h)) / 2;
                        near(glowNow, top - tp.ops[n - 1].v[1] + tp.ops[n - 1].width / 2, "the last band's outer edge is the glow's width" + at);
                        check(tp.ops[n].paint == TabPlan.FACE, "the face follows the bands" + at);
                    }
                }
            }
        }
    }

    static void dragSide() throws Exception {
        SourcePins p = pins();
        String apply = p.body("RailPlacer", "void apply(Options o)", 1);
        // While the finger is down apply() returns before it can hand the view a side, so the tab keeps the one it was hidden on
        check(apply.contains("placed=o;if(dragging){return;}"), "no new side during a drag");
        check(apply.indexOf("if(dragging){return;}") < apply.indexOf("view.setHidden(o.hidden,o.side==Options.RIGHT);"), "the side is handed over after that guard");
        // The release stores the decided side, then the place is applied again with it
        String end = p.body("RailPlacer", "public void dragEnd(float rawX, float rawY, float startRawX, boolean cancelled)", 1);
        check(end.contains("if(tabDrag){intside=RailDrag.right(outcome)?Options.RIGHT:Options.LEFT;prefs.setTab(side,RailDrag.fine(lastY,a[1],view.tabHeightPx()));}"),
                "the release decides the side");
        check(end.endsWith("session=null;apply(prefs.options());}"), "and the tab takes it");
        check(end.contains("if(cancelled){session=null;apply(placed);return;}"), "a cancelled drag goes back to the stored side");
        // Nothing in the drag moves the view's own side
        String move = p.body("RailPlacer", "public void dragMove(float rawX, float rawY, float startRawX, float startRawY)", 1);
        check(!move.contains("setHidden"), "dragging the tab does not change its side");
        String view = p.body("RailView", "void setHidden(boolean on, boolean right)", 1);
        check(view.startsWith("{if(tabRight!=right){tabRight=right;invalidate();}"), "a new side redraws the tab even when it stays hidden");
    }

    static void looks() throws Exception {
        WarningLook[] looks = {WarningLook.DEFAULT, WarningLook.builder().glow(false).build(), WarningLook.builder().motion(WarningLook.Motion.SHAKE).build(),
                WarningLook.builder().colour(WarningLook.Colour.INVERTED).build(), WarningLook.builder().colour(WarningLook.Colour.AMBER_RED).build(),
                WarningLook.builder().size(WarningLook.Size.BOTH).build(), WarningLook.builder().blink(true).build()};
        float h = h(2);
        float full = SignRenderer.diameterOf(h) * Theme.GLOW_WIDTH;
        for (WarningLook look : looks) {
            if (look.glow) {
                near(0, SignRenderer.tabGlow(look, h, 0, 100), "no effect, no glow");
                near(0, SignRenderer.tabGlow(look, h, 1, 0), "glow strength 0 is no glow");
                float strong = SignRenderer.tabGlow(look, h, 1, 100);
                check(strong > 0 && strong <= full + EPS, "full strength glows, and never past the room");
                check(SignRenderer.tabGlow(look, h, 1, 50) < strong, "a weaker glow is narrower");
            } else {
                near(0, SignRenderer.tabGlow(look, h, 1, 100), "glow off");
            }
            // Shake and a larger sign change nothing about where the tab is: the outline takes no look
            float[] shaken = SignRenderer.tabOutline(w(2), h, 0, false);
            check(shaken.length == 7 && shaken[0] == 0, "the outline is the window's, whatever the look");
        }
        // Followed: colours (red ring, red face, amber), blink, fade and glow strength reach the plan as the sign has them, and the plan holds nothing else
        int[] cases = {0};
        each((tabLook, d, thick, s, opacity, pct, at) -> {
            for (int strength : new int[] {0, 35, GLOW_PCT}) {
                for (boolean hud : new boolean[] {false, true}) {
                    cases[0]++;
                    float hd = h(d);
                    float warn = s.warn;
                    float effect = SignRenderer.effect(s.look, warn, s.pulse);
                    float k = SignRenderer.blinkOpacity(s.look, hud, warn, s.pulse) * opacity;
                    boolean plate = tabLook == Theme.TAB_PLATE;
                    TabPlan p = plan(tabLook, false, d, s, opacity, strength, thick, hud);
                    String here = " strength " + strength + " hud " + hud + at;
                    int n = Theme.GLOW_STEPS;
                    boolean glows = SignRenderer.tabGlow(s.look, hd, effect, strength) > 0;
                    eq(glows ? n : 0, count(p, TabPlan.GLOW));
                    for (int i = 0; glows && i < n; i++) {
                        eq(SignRenderer.glowAlpha(i, n, effect * k, strength), p.ops[i].alpha);
                    }
                    TabPlan.Op face = first(p, TabPlan.FILL, TabPlan.FACE);
                    near(k, face.opacity, "the face follows blink and fade" + here);
                    TabPlan.Op ring = first(p, plate ? TabPlan.FILL : TabPlan.STROKE, TabPlan.RING_IDLE);
                    near(k, ring.opacity, "the ring follows blink and fade" + here);
                    near(plate ? SignRenderer.tabStripe(hd) : SignRenderer.tabRing(hd, effect), ring.width, "the ring or stripe width" + here);
                    float amber = s.look.colour == WarningLook.Colour.AMBER_RED ? SignRenderer.amberOpacity(s.caution, warn) : 0;
                    eq(amber > 0 ? 1 : 0, count(p, TabPlan.RING_AMBER));
                    if (amber > 0) {
                        near(amber * k, first(p, plate ? TabPlan.FILL : TabPlan.STROKE, TabPlan.RING_AMBER).opacity, "the amber ring fades as the red comes in" + here);
                    }
                    boolean redRing = (s.look.colour == WarningLook.Colour.RED || s.look.colour == WarningLook.Colour.AMBER_RED) && effect > 0 && !plate;
                    eq(redRing ? 1 : 0, count(p, TabPlan.RING_RED));
                    if (redRing) {
                        near(effect * k, first(p, TabPlan.STROKE, TabPlan.RING_RED).opacity, "the red ring follows the effect" + here);
                        near(ring.width, first(p, TabPlan.STROKE, TabPlan.RING_RED).width, "and the ring's width" + here);
                    }
                    boolean red = redFace(tabLook, s.look, effect);
                    // Nothing else is in the plan: the glow bands, the face, a red face, the rings, the number and a red number
                    int expected = (glows ? n : 0) + 1 + (isBox(tabLook) && red ? 1 : 0) + 1 + (amber > 0 ? 1 : 0) + (redRing ? 1 : 0) + (!isBox(tabLook) && red ? 1 : 0) + 1 + (red ? 1 : 0);
                    eq(expected, p.count);
                }
            }
        });
        check(cases[0] > 60000, "the matrix ran: " + cases[0]);
        // Left out, so the tab stays flush and inside its window: shake, larger sign, marks and badge change nothing in the plan
        for (int tabLook : LOOKS) {
            for (float warn : new float[] {0, 0.5f, 1}) {
                WarningLook base = WarningLook.builder().colour(WarningLook.Colour.AMBER_RED).motion(WarningLook.Motion.NONE).build();
                TabPlan plain = plan(tabLook, true, 2, state("110", base, warn, 0.2f, 0.5f), 1, 70, true);
                WarningLook shake = WarningLook.builder().colour(WarningLook.Colour.AMBER_RED).motion(WarningLook.Motion.SHAKE).build();
                samePlan(plain, plan(tabLook, true, 2, state("110", shake, warn, 0.2f, 0.5f), 1, 70, true), " shake, look " + tabLook + " warn " + warn);
                for (WarningLook.Size size : WarningLook.Size.values()) {
                    WarningLook big = WarningLook.builder().colour(WarningLook.Colour.AMBER_RED).motion(WarningLook.Motion.NONE).size(size).build();
                    samePlan(plain, plan(tabLook, true, 2, state("110", big, warn, 0.2f, 0.5f), 1, 70, true), " size " + size + ", look " + tabLook + " warn " + warn);
                }
                SignState marked = new SignState("110", warn, 0.2f, true, true, 0.5f, base, true, 0.3f);
                samePlan(plain, plan(tabLook, true, 2, marked, 1, 70, true), " marks and badge, look " + tabLook + " warn " + warn);
            }
        }
        String draw = drawTabBody();
        for (String left : new String[] {"shakeOffset", "shakeAmp", "scale(", "numberScale", "s.grow", "hasMark", "s.isDefault", "s.edited", "s.mismatch", "badge", "editedMark", "mark."}) {
            check(!draw.contains(left), "the tab leaves out " + left);
        }
    }

    private static final int[] LOOKS = {Theme.TAB_FLAG, Theme.TAB_PILL, Theme.TAB_PLATE};

    /** The outline of a look, whatever its shape: the flag's or the box's, in the order each gives its numbers. */
    private static float[] outline(int look, float w, float h, float off, boolean right) {
        return look == Theme.TAB_FLAG ? SignRenderer.tabOutline(w, h, off, right) : SignRenderer.boxOutline(w, h, off, right, SignRenderer.tabCorner(look));
    }

    /** The x of the outline's far point from its edge: the round side's furthest point for the flag, the inner side for a box. */
    private static float far(int look, float[] o, boolean right) {
        if (look == Theme.TAB_FLAG) {
            return right ? o[4] - o[6] : o[4] + o[6];
        }
        return o[4];
    }

    private static float[] numberBoxOf(int look, float w, float h) {
        return look == Theme.TAB_FLAG ? SignRenderer.tabNumberBox(w, h) : SignRenderer.tabNumberBox(w, h, look);
    }

    static void looksGeometry() throws Exception {
        for (int look : LOOKS) {
            for (float d : DENSITIES) {
                float w = w(d);
                float h = h(d);
                for (boolean right : new boolean[] {false, true}) {
                    for (int pct = 0; pct <= 100; pct += 25) {
                        float g = SignRenderer.tabGlow(WarningLook.DEFAULT, h, 1, pct);
                        float[] o = outline(look, w, h, g, right);
                        String at = " look " + look + " density " + d + " strength " + pct + (right ? " right" : " left");
                        near(right ? w : 0, o[0], "the flat side is on the docked edge" + at);
                        check(o[1] >= -EPS && o[2] <= h + EPS, "glow inside the height" + at);
                        float far = far(look, o, right);
                        check(far >= -EPS && far <= w + EPS, "glow inside the width" + at);
                        check(right ? far < o[0] : far > o[0], "the round side faces in" + at);
                    }
                }
                float[] l = outline(look, w, h, 0, false);
                float[] r = outline(look, w, h, 0, true);
                near(w - l[0], r[0], "mirrored edge, look " + look);
                near(w - l[4], r[4], "mirrored inner side, look " + look);
                near(l[1], r[1], "mirrored top, look " + look);
                float[] box = numberBoxOf(look, w, h);
                check(box[0] > 0 && box[1] > 0 && box[0] + box[1] / 2 <= far(look, l, false) + EPS, "the number box is inside the body, look " + look);
            }
        }
        // The Plate goes red with any colour effect while warning; the pill only as the Inverted sign does; nothing at rest
        for (WarningLook.Colour c : WarningLook.Colour.values()) {
            WarningLook look = WarningLook.builder().colour(c).build();
            check(!SignRenderer.tabRed(Theme.TAB_PLATE, look, 0), "the Plate is not red at rest, " + c);
            check(SignRenderer.tabRed(Theme.TAB_PLATE, look, 1) == (c != WarningLook.Colour.NONE), "the Plate is red while warning, " + c);
            check(SignRenderer.tabRed(Theme.TAB_PILL, look, 1) == (c == WarningLook.Colour.INVERTED), "the pill follows the Inverted look, " + c);
        }
        // The plan: one shape per look (the Flag's D, the pill's outline with its ring all round, the Plate's stripe on its inner side only), the Plate red through tabRed
        for (int look : LOOKS) {
            TabPlan tp = plan(look, false, 2, state("40", WarningLook.DEFAULT, 0, 0, 0), 1, 0, true);
            eq(3, tp.count);
            check(tp.ops[0].paint == TabPlan.FACE && tp.ops[0].rail == isBox(look), "the Flag's face is the sign's, a box's is the rail's, look " + look);
            eq(look == Theme.TAB_FLAG ? 4 : look == Theme.TAB_PILL ? 5 : 6, tp.ops[1].segs);
            check(tp.ops[2].kind == TabPlan.TEXT, "the number is last, no chevron or other mark");
        }
        SourcePins p = pins();
        String sign = p.flat("SignRenderer");
        String plan = p.flat("TabPlan");
        eq(1, SourcePins.count(sign, "moveTo("));
        eq(1, SourcePins.count(sign, "lineTo("));
        eq(0, SourcePins.count(plan, "drawLine(") + SourcePins.count(plan, "moveTo(") + SourcePins.count(plan, "lineTo("));
        check(!plan.toLowerCase().contains("chevron") && !plan.toLowerCase().contains("arrow"), "no chevron or arrow on the pill");
        for (String banned : new String[] {"clipPath", "clipRect", "newPath(", "newRectF(", "Anim", "Handler", "postInvalidate", "postDelayed", "ValueAnimator", "Choreographer", "Timer", "nanoTime"}) {
            check(!plan.contains(banned), "the box tab draws with no " + banned);
        }
    }

    static void sizes() throws Exception {
        for (int look : LOOKS) {
            for (float d : DENSITIES) {
                float w = w(d);
                float h = h(d);
                // Height: the window less the glow's margin, top and bottom, never less
                float full = SignRenderer.tabGlow(WarningLook.DEFAULT, h, 1, 100);
                float[] o = outline(look, w, h, 0, false);
                check(o[2] - o[1] >= h - 2 * full - EPS, "the body is the window's height less its glow, look " + look + " density " + d + ": " + (o[2] - o[1]) + " of " + h);
                float[] box = numberBoxOf(look, w, h);
                float size = SignRenderer.tabNumberSize(h);
                check(size >= Theme.TILE_TEXT_DP * d - EPS, "the number starts at the old tab text, look " + look);
                for (boolean thick : new boolean[] {false, true}) {
                    for (int digits = 1; digits <= 3; digits++) {
                        float shown = SignRenderer.numberFit(size, measured(digits, size), box[1], thick);
                        float least = digits < 3 ? Theme.TILE_TEXT_DP * d : Theme.TILE_TEXT_DP * d * 0.75f;
                        check(shown >= least - EPS, digits + " digits at " + shown + " px are under " + least + ", look " + look + " density " + d + " thick " + thick);
                        check(measured(digits, shown) + (thick ? shown * Theme.NUMBER_STROKE : 0) <= box[1] + EPS, digits + " digits fit the box, look " + look);
                    }
                }
            }
        }
        check(pins().body("SignRenderer", "static float tabNumberSize(float h)", 1).contains("Theme.TILE_TEXT_DP"), "the floor is the old tab text");
    }

    /**
     * H2c: the number, thick or plain, at 40 and 110, keeps Theme TAB_NUMBER_GAP_DP clear of the ring at its thickest (the warning's) on the inner
     * side, above and below and at the Flag's round-side corners, clear of the Plate's stripe, and TAB_NUMBER_EDGE_DP from the flat edge side.
     */
    static void numberGap() throws Exception {
        float digitHeight = 0.72f; // a digit's height as a share of the text size
        for (int look : LOOKS) {
            for (float d : DENSITIES) {
                float w = w(d);
                float h = h(d);
                float gap = Theme.TAB_NUMBER_GAP_DP * h / Theme.TAB_HEIGHT_DP;
                float edge = Theme.TAB_NUMBER_EDGE_DP * h / Theme.TAB_HEIGHT_DP;
                float[] o = outline(look, w, h, 0, false);
                float[] box = numberBoxOf(look, w, h);
                float size = SignRenderer.tabNumberSize(h);
                float band = look == Theme.TAB_PLATE ? SignRenderer.tabStripe(h) : SignRenderer.tabRing(h, 1);
                for (boolean thick : new boolean[] {false, true}) {
                    for (int digits = 2; digits <= 3; digits++) { // 40 and 110
                        float shown = SignRenderer.numberFit(size, measured(digits, size), box[1], thick);
                        float half = (measured(digits, shown) + (thick ? shown * Theme.NUMBER_STROKE : 0)) / 2;
                        float tall = shown * digitHeight / 2 + (thick ? shown * Theme.NUMBER_STROKE / 2 : 0);
                        String at = ", look " + look + " density " + d + " digits " + digits + " thick " + thick;
                        check(box[0] - half >= edge - EPS, "the number is " + (box[0] - half) + " px from the flat edge, under " + edge + at);
                        float clear = far(look, o, false) - band - (box[0] + half);
                        check(clear >= gap - EPS, "the number is " + clear + " px from the ring or stripe, under " + gap + at);
                        if (look == Theme.TAB_FLAG) {
                            float dx = box[0] + half - o[3];
                            check(dx <= 0 || Math.hypot(dx, tall) <= o[6] - band - gap + EPS, "the number's corner is under " + gap + " px clear of the ring" + at);
                        }
                        float room = (o[2] - o[1]) / 2 - band;
                        check(room - tall >= gap - EPS, "the number is " + (room - tall) + " px from the ring above and below, under " + gap + at);
                    }
                }
            }
        }
        check(pins().body("SignRenderer", "static float[] tabNumberBox(float w, float h, int tabLook) {", 2).contains("tabNumberSpan(") && pins().body("SignRenderer", "static float[] tabNumberBox(float w, float h, int tabLook) {", 2).contains("tabRing(h,1)"), "the box tab's number box is made from the gap");
        check(pins().body("SignRenderer", "static float[] tabNumberBox(float w, float h) {", 2).contains("tabNumberSpan(") && pins().body("SignRenderer", "static float[] tabNumberBox(float w, float h) {", 2).contains("tabRing(h,1)"), "the Flag's number box is made from the gap");
    }

    static void boxFollows() throws Exception {
        String plan = pins().flat("TabPlan");
        check(!plan.contains("setColor") && !java.util.regex.Pattern.compile("Theme[.][a-z]").matcher(plan).find(), "the fill is the rail's paint, set when it is styled");
        String restyle = pins().body("SignRenderer", "void restyle()", 1);
        check(restyle.contains("tabFill.setColor(Theme.railBg);tabInk.setColor(Theme.railInk);"), "a restyle gives the tab the rail's colours");
        for (String left : new String[] {"shakeOffset", "shakeAmp", "scale(", "numberScale", "s.grow", "hasMark", "s.isDefault", "s.edited", "s.mismatch", "badge", "editedMark", "mark."}) {
            check(!plan.contains(left), "the box tab leaves out " + left);
        }
    }

    /** The box outline's vertices in drawing order, as the plan draws it: the edge, the top run, the top corner's arc, the bottom corner's arc, the edge. */
    private static float[][] boxPoints(float w, float h, float off, boolean right, float corner) {
        float[] o = SignRenderer.boxOutline(w, h, off, right, corner);
        float sweep = SignRenderer.tabSweep(right);
        List<float[]> pts = new ArrayList<>();
        pts.add(new float[] {o[0], o[1]});
        pts.add(new float[] {o[3], o[1]});
        float[] centreY = {o[5], o[6]};
        for (int arc = 0; arc < 2; arc++) {
            for (int step = 1; step <= 3; step++) {
                double a = Math.toRadians(Theme.TAB_ARC_START_DEG + sweep * arc + sweep * step / 3);
                pts.add(new float[] {(float) (o[3] + o[7] * Math.cos(a)), (float) (centreY[arc] + o[7] * Math.sin(a))});
            }
        }
        pts.add(new float[] {o[0], o[2]});
        return pts.toArray(new float[0][]);
    }

    /** The right edge's box tab is the left's mirrored: every outline point and the number are inside the window and mirror, in the mirrored order (P2, P3). */
    static void boxMirror() throws Exception {
        for (int look : new int[] {Theme.TAB_PILL, Theme.TAB_PLATE}) {
            for (float d : DENSITIES) {
                float w = w(d);
                float h = h(d);
                float corner = SignRenderer.tabCorner(look);
                float g = SignRenderer.tabGlow(WarningLook.DEFAULT, h, 1, 100);
                for (float off : new float[] {0, g, -SignRenderer.tabRing(h, 1) / 2}) {
                    float[][] l = boxPoints(w, h, off, false, corner);
                    float[][] r = boxPoints(w, h, off, true, corner);
                    String at = ", look " + look + " density " + d + " off " + off;
                    eq(l.length, r.length);
                    for (int i = 0; i < l.length; i++) {
                        near(w - l[i][0], r[i][0], "right point " + i + " is the left one mirrored in x" + at);
                        near(l[i][1], r[i][1], "right point " + i + " is on the left one's y, so in the same order" + at);
                        if (off >= 0) {
                            check(r[i][0] >= -EPS && r[i][0] <= w + EPS, "right point " + i + " is inside the window" + at);
                        }
                    }
                }
                float[] box = SignRenderer.tabNumberBox(w, h, look);
                float left = SignRenderer.tabNumberX(w, box, false);
                float right = SignRenderer.tabNumberX(w, box, true);
                near(w - left, right, "the right number is the left one mirrored, look " + look + " density " + d);
                check(right - box[1] / 2 >= -EPS && right + box[1] / 2 <= w + EPS, "the right number's box is inside the window, look " + look + " density " + d);
                check(SignRenderer.boxOutline(w, h, 0, true, corner)[4] <= right - box[1] / 2 + EPS, "the right number is between the inner side and the edge, look " + look);
            }
        }
        check(SignRenderer.tabSweep(true) < 0 && SignRenderer.tabSweep(false) > 0, "the corners turn opposite ways");
        for (float d : DENSITIES) {
            float[] f = SignRenderer.tabNumberBox(w(d), h(d));
            near(w(d) - SignRenderer.tabNumberX(w(d), f, false), SignRenderer.tabNumberX(w(d), f, true), "the Flag's number mirrors");
        }
        // The crossfade: the ink fades as the red face rises, so the number is never lost between them, and is whole without red
        near(0.8f, SignRenderer.tabInkOpacity(false, 0.5f, 0.8f), "no red face: the ink is whole");
        near(0, SignRenderer.tabInkOpacity(true, 1, 1), "red face full: the ink is gone");
        near(0.25f, SignRenderer.tabInkOpacity(true, 0.5f, 0.5f), "half way: half the ink, times blink");
    }

    private static final WarningLook[] FADE_LOOKS = {WarningLook.builder().colour(WarningLook.Colour.INVERTED).motion(WarningLook.Motion.NONE).build(),
            WarningLook.builder().colour(WarningLook.Colour.RED).motion(WarningLook.Motion.NONE).build()};

    private static boolean angle(float sum) {
        float m = ((sum - 180) % 360 + 360) % 360;
        return m < EPS || 360 - m < EPS;
    }

    /**
     * T-M1 (H3): the plan of the right edge is the left edge's plan mirrored about the window's centre, op by op: every point's x, every arc's box,
     * start and sweep (the start turns to 180 - start, the sweep changes sign), and the number's x; everything else is equal. Over all looks,
     * numbers, states and densities (plants P2 number x, P3 first arc sweep, O3 second arc sweep).
     */
    static void planMirror() throws Exception {
        int[] cases = {0};
        each((tabLook, d, thick, s, opacity, pct, at) -> {
            cases[0]++;
            float w = w(d);
            TabPlan l = plan(tabLook, false, d, s, opacity, pct, thick);
            TabPlan r = plan(tabLook, true, d, s, opacity, pct, thick);
            eq(l.count, r.count);
            for (int i = 0; i < l.count; i++) {
                TabPlan.Op a = l.ops[i];
                TabPlan.Op b = r.ops[i];
                String here = " op " + i + at;
                check(a.kind == b.kind && a.paint == b.paint && a.rail == b.rail && a.close == b.close && a.segs == b.segs && a.alpha == b.alpha && Objects.equals(a.text, b.text), "kind" + here);
                near(a.width, b.width, "width" + here);
                near(a.opacity, b.opacity, "opacity" + here);
                near(a.y, b.y, "text y" + here);
                near(a.size, b.size, "text size" + here);
                near(a.strokeWidth, b.strokeWidth, "text stroke" + here);
                if (a.kind == TabPlan.TEXT) {
                    near(w - a.x, b.x, "the number's x mirrors" + here);
                }
                for (int j = 0; j < a.segs; j++) {
                    int v = j * TabPlan.SEG_VALUES;
                    check(a.type[j] == b.type[j], "segment type" + here);
                    if (a.type[j] == TabPlan.ARC) {
                        near(w - a.v[v + 2], b.v[v], "arc box left" + here);
                        near(w - a.v[v], b.v[v + 2], "arc box right" + here);
                        near(a.v[v + 1], b.v[v + 1], "arc box top" + here);
                        near(a.v[v + 3], b.v[v + 3], "arc box bottom" + here);
                        near(-a.v[v + 5], b.v[v + 5], "arc sweep turns the other way" + here);
                        check(angle(a.v[v + 4] + b.v[v + 4]), "arc start mirrors (" + a.v[v + 4] + ", " + b.v[v + 4] + ")" + here);
                    } else {
                        near(w - a.v[v], b.v[v], "point x mirrors" + here);
                        near(a.v[v + 1], b.v[v + 1], "point y" + here);
                    }
                }
            }
        });
        check(cases[0] > 10000, "the matrix ran: " + cases[0]);
    }

    /**
     * T-M2 (H3): every point of every op is inside the window (strokes by their half width), the face's flat side is on the docked edge, and the
     * number keeps the H2c gap and floors: TAB_NUMBER_EDGE_DP from the flat edge, TAB_NUMBER_GAP_DP from the ring or stripe, at least the old tab text
     * for 1 and 2 digits and 75 % of it for 3, fitted by the rules to its look's box.
     */
    static void planInside() throws Exception {
        each((tabLook, d, thick, s, opacity, pct, at) -> {
            for (boolean right : new boolean[] {false, true}) {
                float w = w(d);
                float h = h(d);
                TabPlan p = plan(tabLook, right, d, s, opacity, pct, thick);
                String here = (right ? " right" : " left") + at;
                for (int i = 0; i < p.count; i++) {
                    if (p.ops[i].kind == TabPlan.TEXT) {
                        continue;
                    }
                    float[] e = extent(p.ops[i], right, w, true);
                    check(e[0] >= -EPS && e[1] <= w + EPS && e[2] >= -EPS && e[3] <= h + EPS, "op " + i + " reaches outside the window: " + java.util.Arrays.toString(e) + here);
                }
                TabPlan.Op face = first(p, TabPlan.FILL, TabPlan.FACE);
                float[] f = extent(face, right, w, false);
                near(right ? w : 0, right ? f[1] : f[0], "the flat side is on the docked edge" + here);
                check(right ? f[0] < w - 1 : f[1] > 1, "the round side faces in" + here);
                TabPlan.Op t = ink(p);
                float size = SignRenderer.tabNumberSize(h);
                float[] span = isBox(tabLook) ? SignRenderer.tabNumberBox(w, h, tabLook) : SignRenderer.tabNumberBox(w, h);
                near(SignRenderer.numberFit(size, INK.width(false, size, s.text), span[1], thick), t.size, "the number is fitted to its box" + here);
                near(SignRenderer.tabNumberX(w, span, right), t.x, "the number is placed from the docked edge" + here);
                float half = (INK.width(false, t.size, s.text) + t.strokeWidth) / 2;
                float edge = Theme.TAB_NUMBER_EDGE_DP * h / Theme.TAB_HEIGHT_DP;
                float gap = SignRenderer.tabNumberGap(h);
                check((right ? w - (t.x + half) : t.x - half) >= edge - EPS, "the number is under " + edge + " px from the flat edge" + here);
                TabPlan.Op ring = first(p, isBox(tabLook) && tabLook == Theme.TAB_PLATE ? TabPlan.FILL : TabPlan.STROKE, TabPlan.RING_IDLE);
                float[] rp = extent(ring, right, w, false);
                // The Plate's stripe is a filled shape whose full-width part is its width in from the docked-side outline (H4a); the ring is a stroke about its path
                float inner = ring.kind == TabPlan.FILL ? (right ? rp[0] + ring.width : rp[1] - ring.width) : right ? rp[0] + ring.width / 2 : rp[1] - ring.width / 2;
                float clear = right ? t.x - half - inner : inner - (t.x + half);
                check(clear >= gap - EPS, "the number is " + clear + " px from the ring or stripe, under " + gap + here);
                float floor = Theme.TILE_TEXT_DP * h / Theme.TAB_HEIGHT_DP * (s.text.length() > 2 ? 0.75f : 1);
                check(t.size >= floor - EPS, "the number is " + t.size + " px, under " + floor + here);
            }
        });
    }

    /**
     * E4 (RT3): the tab with no limit is faded as a whole (RAIL_DIM_ALPHA) but its number is drawn at TAB_NO_LIMIT_INK_ALPHA; the ring and the face keep
     * the dim; a full tab and a tab faded further than the dim are unchanged (plant: the whole tab's alpha raised instead of the number's).
     */
    static void noLimitDash() throws Exception {
        near(0.55f, Theme.RAIL_DIM_ALPHA, "the dim is still 0.55");
        near(0.70f, Theme.TAB_NO_LIMIT_INK_ALPHA, "the dash is 0.70 (U5 Q22)");
        WarningLook red = WarningLook.builder().colour(WarningLook.Colour.RED).motion(WarningLook.Motion.PULSE).glow(true).blink(false).build();
        for (int tabLook : LOOKS) {
            for (boolean right : new boolean[] {false, true}) {
                TabPlan dim = plan(tabLook, right, 1, state("--", red, 0, 0, 0), Theme.RAIL_DIM_ALPHA, GLOW_PCT, true, false);
                near(Theme.TAB_NO_LIMIT_INK_ALPHA, ink(dim).opacity, "the no-limit number is at the dash alpha, look " + tabLook);
                boolean ring = false;
                for (int i = 0; i < dim.count; i++) {
                    TabPlan.Op o = dim.ops[i];
                    if (o.kind != TabPlan.TEXT && o.alpha < 0 && o.paint != TabPlan.GLOW) {
                        near(Theme.RAIL_DIM_ALPHA, o.opacity, "the ring and the face keep the dim, look " + tabLook + " op " + i);
                        ring = true;
                    }
                }
                check(ring, "the plan has a ring or a face");
                TabPlan full = plan(tabLook, right, 1, state("40", red, 0, 0, 0), 1, GLOW_PCT, true, false);
                near(1, ink(full).opacity, "a tab with a limit is whole");
                TabPlan far = plan(tabLook, right, 1, state("40", red, 0, 0, 0), 0.4f, GLOW_PCT, true, false);
                near(0.4f, ink(far).opacity, "a tab faded further is as faded");
            }
        }
        near(0.70f, TabPlan.inkOpacity(Theme.RAIL_DIM_ALPHA), "inkOpacity at the dim");
        near(0.80f, TabPlan.inkOpacity(0.8f), "a fade lighter than the dash is kept");
    }

    /**
     * T-M3 (H3): while the face turns red the ink and the red-face number crossfade with the effect: their opacities sum to the tab's own (blink and
     * fade) and the red one is the effect, so the number is never lost and rises as the effect does; the red number is drawn where the ink is
     * (plants P12 ink not crossfaded, O4 red number at box[0], O5 red number not faded).
     */
    static void planOpacity() throws Exception {
        each((tabLook, d, thick, s, opacity, pct, at) -> {
            for (boolean right : new boolean[] {false, true}) {
                TabPlan p = plan(tabLook, right, d, s, opacity, pct, thick);
                String here = (right ? " right" : " left") + at;
                float warn = Math.max(0, Math.min(1, s.warn));
                float effect = SignRenderer.effect(s.look, warn, s.pulse);
                float k = SignRenderer.blinkOpacity(s.look, true, warn, s.pulse) * opacity;
                TabPlan.Op t = ink(p);
                if (redFace(tabLook, s.look, effect)) {
                    TabPlan.Op red = first(p, TabPlan.TEXT, TabPlan.NUMBER_RED);
                    TabPlan.Op disc = first(p, TabPlan.FILL, TabPlan.DISC);
                    check(red != null && disc != null && count(p, TabPlan.NUMBER_RED) == 1 && count(p, TabPlan.DISC) == 1, "one red face and one red number" + here);
                    near(effect * k, red.opacity, "the red number follows the effect" + here);
                    near(effect * k, disc.opacity, "the red face follows the effect" + here);
                    near((1 - effect) * k, t.opacity, "the ink fades out as the red number comes in" + here);
                    near(k, t.opacity + red.opacity, "the two sum to the tab's own opacity" + here);
                    check(effect > 0 && red.opacity > 0, "a warning that shows has its red number" + here);
                    near(t.x, red.x, "the red number is where the ink is" + here);
                    near(t.y, red.y, "and at its height" + here);
                    near(t.size, red.size, "and its size" + here);
                    near(t.strokeWidth, red.strokeWidth, "and its stroke" + here);
                } else {
                    check(count(p, TabPlan.NUMBER_RED) == 0 && count(p, TabPlan.DISC) == 0, "no red number or face without the effect" + here);
                    near(k, t.opacity, "the ink is whole" + here);
                }
            }
        });
        // Fading: as the warning rises the red number rises and the ink falls, every look, both edges, no blink
        for (int tabLook : LOOKS) {
            for (WarningLook look : FADE_LOOKS) {
                for (boolean right : new boolean[] {false, true}) {
                    float lastRed = -1;
                    float lastInk = 2;
                    for (int i = 1; i <= 10; i++) {
                        float warn = i / 10f;
                        TabPlan p = plan(tabLook, right, 2, state("40", look, warn, 0, 0), 1, GLOW_PCT, true);
                        if (!redFace(tabLook, look, SignRenderer.effect(look, warn, 0))) {
                            continue;
                        }
                        TabPlan.Op red = first(p, TabPlan.TEXT, TabPlan.NUMBER_RED);
                        check(red.opacity > lastRed, "the red number rises with the warning, look " + tabLook + " warn " + warn);
                        check(ink(p).opacity < lastInk, "the ink falls with the warning, look " + tabLook + " warn " + warn);
                        lastRed = red.opacity;
                        lastInk = ink(p).opacity;
                    }
                    check(lastRed < 0 || lastRed >= 0.999f && lastInk <= 0.001f, "full warning: red number whole, ink gone, look " + tabLook);
                }
            }
        }
    }

    /**
     * H4a: the Plate's stripe is a closed fill with curves, not a straight stroke. Over the middle it is {@link SignRenderer#tabStripe} wide; at its top
     * and bottom ends it is {@link Theme#TAB_STRIPE_END_SHARE} of that, and along each corner the width only grows from the end to the middle, with no
     * step. Its outer edge is the box's own outline and its inner edge never leaves the box. Both edges, every density, rest and amber.
     */
    static void stripeTaper() throws Exception {
        check(Theme.TAB_STRIPE_END_SHARE == 0f, "the stripe tapers smoothly to zero at both ends");
        for (float d : DENSITIES) {
            for (boolean right : new boolean[] {false, true}) {
                float w = w(d);
                float h = h(d);
                WarningLook amber = WarningLook.builder().colour(WarningLook.Colour.AMBER_RED).motion(WarningLook.Motion.NONE).build();
                for (TabPlan p : new TabPlan[] {plan(Theme.TAB_PLATE, right, d, state("40", WarningLook.DEFAULT, 0, 0, 0), 1, 0, true),
                        plan(Theme.TAB_PLATE, right, d, state("40", amber, 0, 0, 0.5f), 1, 0, true)}) {
                    String at = " right " + right + " density " + d;
                    TabPlan.Op o = first(p, TabPlan.FILL, TabPlan.RING_IDLE);
                    check(o != null && o.close && first(p, TabPlan.STROKE, TabPlan.RING_IDLE) == null, "the stripe is one closed fill, no stroke" + at);
                    eq(6, o.segs);
                    float s = SignRenderer.tabStripe(h);
                    near(s, o.width, "the stripe keeps its full width" + at);
                    float[] b = SignRenderer.boxOutline(w, h, 0, right, SignRenderer.tabCorner(Theme.TAB_PLATE));
                    int v = TabPlan.SEG_VALUES;
                    int[] types = {TabPlan.MOVE, TabPlan.ARC, TabPlan.ARC, TabPlan.LINE, TabPlan.ARC, TabPlan.ARC};
                    for (int i = 0; i < types.length; i++) {
                        eq(types[i], o.type[i]);
                    }
                    // The outer edge is the plate's own outline: both corner arcs, on its radius
                    near(b[7], (o.v[v + 2] - o.v[v]) / 2, "the outer corner radius" + at);
                    near(b[3], (o.v[v] + o.v[v + 2]) / 2, "the outer corner centre x" + at);
                    near(b[5], (o.v[v + 1] + o.v[v + 3]) / 2, "the top corner centre y" + at);
                    near(b[6], (o.v[2 * v + 1] + o.v[2 * v + 3]) / 2, "the bottom corner centre y" + at);
                    // The inner edge: whole at the middle, the end share at the very top and bottom
                    float end = s * Theme.TAB_STRIPE_END_SHARE;
                    for (int a = 0; a < 2; a++) {
                        // a = 0 is the bottom corner from its end to the middle, a = 1 the top corner from the middle to its end
                        int at4 = (4 + a) * v;
                        float cx = (o.v[at4] + o.v[at4 + 2]) / 2;
                        float cy = (o.v[at4 + 1] + o.v[at4 + 3]) / 2;
                        float r = (o.v[at4 + 2] - o.v[at4]) / 2;
                        float outerCy = a == 0 ? b[6] : b[5];
                        float last = a == 0 ? end : s;
                        for (int t = 0; t <= 20; t++) {
                            double ang = Math.toRadians(o.v[at4 + 4] + o.v[at4 + 5] * t / 20);
                            float width = b[7] - (float) Math.hypot(cx + r * (float) Math.cos(ang) - b[3], cy + r * (float) Math.sin(ang) - outerCy);
                            check(width >= -EPS && width <= s + EPS, "the inner edge is inside the plate and within the stripe's width, " + width + at);
                            check(a == 0 ? width >= last - EPS : width <= last + EPS, "the width only grows toward the middle, corner " + a + " step " + t + at);
                            last = width;
                            if (t == 0 && a == 0 || t == 20 && a == 1) {
                                near(end, width, "the end is " + end + " wide" + at);
                            }
                            if (t == 20 && a == 0 || t == 0 && a == 1) {
                                // The arc ends where the inner straight edge takes over at full width s (checked below)
                                check(width > 0.2f * s, "the stripe widens smoothly toward the middle, " + width + " of " + s + at);
                            }
                        }
                    }
                    // The straight run between the corners is as far in as the stripe is wide, from the outer side
                    float far = right ? b[4] + s : b[4] - s;
                    near(far, right ? o.v[5 * v] : o.v[5 * v + 2], "the inner edge of the middle is " + s + " in from the plate's inner side" + at);
                }
            }
        }
    }

    /**
     * T-M4 (H3): the plan is the drawing 41dd4e9 made, so nothing visual changed. The numbers were captured from that commit's own drawTab, run over
     * recording stand-ins for Paint and Canvas, at density 1 and 2.25 (window 76 x 120 and 171 x 270), glow strength 70, the number measured as INK does.
     */
    static void planGolden() throws Exception {
        WarningLook red = WarningLook.builder().colour(WarningLook.Colour.RED).motion(WarningLook.Motion.PULSE).glow(true).blink(false).build();
        TabPlan a = new TabPlan();
        TabPlan.build(a, Theme.TAB_FLAG, false, 76, 120, state("110", red, 1, 0.3f, 0), 1, false, Theme.GLOW_STRENGTH_DEFAULT, true, INK);
        eq(36, a.count);
        TabPlan.Op g = a.ops[0];
        eq(164, g.alpha);
        near(0.34024617f, g.width, "Flag: the outer glow band's width");
        near(12.511266f, g.v[1], "Flag: its first y");
        near(-31.488735f, g.v[TabPlan.SEG_VALUES * 2], "Flag: its arc's box left");
        near(180, g.v[TabPlan.SEG_VALUES * 2 + 5], "Flag: its arc's sweep");
        check(a.ops[32].close && a.ops[32].paint == TabPlan.FACE, "Flag: the face");
        near(12.681389f, a.ops[32].v[1], "Flag: the face's first y");
        near(11.549915f, a.ops[33].width, "Flag: the warning ring");
        near(18.456347f, a.ops[33].v[1], "Flag: the ring's first y");
        check(a.ops[34].paint == TabPlan.RING_RED && (int) (Theme.ALPHA_MAX * a.ops[34].opacity) == 215, "Flag: the red ring at alpha 215");
        TabPlan.Op t = a.ops[35];
        check(t.text.equals("110"), "Flag: the number");
        near(23.69871f, t.x, "Flag: number x");
        near(67.46252f, t.y, "Flag: number y");
        near(22.961597f, t.size, "Flag: number size");
        near(0.6888479f, t.strokeWidth, "Flag: number stroke");

        WarningLook inverted = WarningLook.builder().colour(WarningLook.Colour.INVERTED).motion(WarningLook.Motion.PULSE).glow(true).blink(false).build();
        TabPlan b = new TabPlan();
        TabPlan.build(b, Theme.TAB_PLATE, true, 171, 270, state("110", inverted, 1, 0.3f, 0), 1, false, Theme.GLOW_STRENGTH_DEFAULT, true, INK);
        eq(37, b.count);
        eq(164, b.ops[0].alpha);
        near(0.7655539f, b.ops[0].width, "Plate: the outer glow band's width");
        near(28.15035f, b.ops[0].v[1], "Plate: its first y");
        near(28.533127f, b.ops[32].v[1], "Plate: the face's first y");
        near(171, b.ops[32].v[0], "Plate: the face's flat side on the right edge");
        check(b.ops[33].paint == TabPlan.DISC && (int) (Theme.ALPHA_MAX * b.ops[33].opacity) == 215, "Plate: the red face at alpha 215");
        eq(6, b.ops[34].segs);
        check(b.ops[34].kind == TabPlan.FILL && b.ops[34].close, "Plate: the stripe is a closed fill (H4a)");
        near(24.487381f, b.ops[34].width, "Plate: the stripe");
        near(60.473186f, b.ops[34].v[0], "Plate: the stripe's x");
        near(28.533127f, b.ops[34].v[1], "Plate: the stripe starts at the plate's top edge, not half a stripe in");
        check((int) (Theme.ALPHA_MAX * b.ops[35].opacity) == 39 && b.ops[35].paint == TabPlan.NUMBER && b.ops[35].rail, "Plate: the ink at alpha 39");
        check((int) (Theme.ALPHA_MAX * b.ops[36].opacity) == 215 && b.ops[36].paint == TabPlan.NUMBER_RED, "Plate: the red number at alpha 215");
        near(113.135254f, b.ops[35].x, "Plate: number x");
        near(153.35295f, b.ops[35].y, "Plate: number y");
        near(56.47063f, b.ops[35].size, "Plate: number size");
        near(1.6941189f, b.ops[35].strokeWidth, "Plate: number stroke");
        near(113.135254f, b.ops[36].x, "Plate: the red number is where the ink is");

        WarningLook amber = WarningLook.builder().colour(WarningLook.Colour.AMBER_RED).motion(WarningLook.Motion.PULSE).glow(false).blink(false).build();
        TabPlan c = new TabPlan();
        TabPlan.build(c, Theme.TAB_PILL, true, 76, 120, state("40", amber, 0, 0, 0.7f), 0.4f, false, Theme.GLOW_STRENGTH_DEFAULT, true, INK);
        eq(4, c.count);
        near(12.681389f, c.ops[0].v[1], "Pill: the face's first y");
        eq(102, (int) (Theme.ALPHA_MAX * c.ops[0].opacity));
        near(7.665615f, c.ops[1].width, "Pill: the ring");
        near(16.514196f, c.ops[1].v[1], "Pill: the ring's first y");
        eq(5, c.ops[1].segs);
        check(c.ops[2].paint == TabPlan.RING_AMBER && (int) (Theme.ALPHA_MAX * c.ops[2].opacity) == 71, "Pill: the amber ring at alpha 71");
        near(50.973186f, c.ops[3].x, "Pill: number x");
        near(71.072556f, c.ops[3].y, "Pill: number y");
        near(34.0694f, c.ops[3].size, "Pill: number size");
        near(1.022082f, c.ops[3].strokeWidth, "Pill: number stroke");
        // The storage is reused: a second plan into the same object makes no new ops
        TabPlan.Op first = a.ops[0];
        TabPlan.build(a, Theme.TAB_FLAG, false, 76, 120, state("40", red, 0, 0, 0), 1, false, Theme.GLOW_STRENGTH_DEFAULT, true, INK);
        check(a.ops[0] == first && a.count == 3, "the plan is rebuilt in place");
    }

    /**
     * H3a: the draw log of drawTab over the golden matrix must equal test/golden/tab-draw-log.txt, made once from 41dd4e9's own drawing. The renderer
     * runs on recording stand-ins for Paint, Path, Canvas and the like (test/golden/fake, compiled here and kept out of the other tests), so every op, its
     * order, every coordinate, the paint it uses (named by its renderer field, with colour, alpha, stroke, size, style) and every text are compared.
     * Any change to the drawing fails here; the golden file is only regenerated on an orchestrator ruling.
     */
    static void drawGolden() throws Exception {
        String actual = fakeRun("dump");
        String golden = new String(Files.readAllBytes(probeDir.resolve("test").resolve("golden").resolve("tab-draw-log.txt")), StandardCharsets.UTF_8).replace("\r\n", "\n");
        checkGolden(golden, actual);
    }

    /**
     * H4d: no draw path leaves a changed style or width on a paint another path uses. On the recording stand-ins, draw() and then drawTab (every look,
     * warning and caution) and draw() again must log the sign's own ops as the first draw() did, and the reverse order must match a fresh renderer's draw(),
     * on the screen and the HUD look. GoldenDump.leak() returns the differences, none when there are none.
     */
    static void paintLeak() throws Exception {
        String leaks = fakeRun("leak");
        check(leaks.startsWith("checked "), "the leak run covered its cases: " + leaks);
        check(leaks.equals(leaks.split("\n")[0]), "a draw path leaves a paint changed for another:\n" + leaks);
    }

    /** Compiles the stand-ins in test/golden/fake, runs {@code GoldenDump.<method>()} on them in a loader of their own and returns its text. */
    private static String fakeRun(String method) throws Exception {
        Path fakes = probeDir.resolve("test").resolve("golden").resolve("fake");
        Path work = Files.createTempDirectory("tabgolden");
        String actual;
        try {
            Path src = work.resolve("src");
            List<String> files = new ArrayList<>();
            try (java.util.stream.Stream<Path> walk = Files.walk(fakes)) {
                for (Path from : (Iterable<Path>) walk.filter(f -> f.toString().endsWith(".java.txt"))::iterator) {
                    String rel = fakes.relativize(from).toString();
                    Path to = src.resolve(rel.substring(0, rel.length() - ".txt".length()));
                    Files.createDirectories(to.getParent());
                    Files.copy(from, to);
                    files.add(to.toString());
                }
            }
            check(files.size() == 7, "the seven stand-ins are there");
            JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
            check(javac != null, "a JDK compiler is there to build the stand-ins");
            Path out = Files.createDirectory(work.resolve("out"));
            Path classes = probeDir.resolve("build").resolve("classes");
            List<String> args = new ArrayList<>(java.util.Arrays.asList("-nowarn", "-encoding", "UTF-8", "-classpath", classes.toString(), "-d", out.toString()));
            args.addAll(files);
            check(javac.run(null, null, null, args.toArray(new String[0])) == 0, "the stand-ins compile against the app classes");
            // Own loader with no parent: the stand-ins and the app classes, never the android.jar stubs the other tests see
            try (URLClassLoader loader = new URLClassLoader(new URL[] {out.toUri().toURL(), classes.toUri().toURL()}, null)) {
                try {
                        actual = (String) loader.loadClass("com.zkerhub.link.app.GoldenDump").getMethod(method).invoke(null);
                } catch (java.lang.reflect.InvocationTargetException e) {
                    throw new AssertionError("the golden dump failed: " + e.getCause(), e.getCause());
                }
            }
        } finally {
            deleteAll(work);
        }
        return actual;
    }

    private static void checkGolden(String golden, String actual) {
        String[] want = golden.split("\n");
        String[] got = actual.split("\n");
        String head = "";
        for (int i = 0; i < Math.min(want.length, got.length); i++) {
            if (want[i].startsWith("## ")) {
                head = want[i];
            }
            check(want[i].equals(got[i]), "draw log line " + (i + 1) + " in case [" + head + "]: golden <" + want[i] + "> but drawn <" + got[i] + ">");
        }
        check(want.length == got.length, "the draw log has " + want.length + " lines in the golden file and " + got.length + " drawn");
        int cases = 0;
        for (String line : got) {
            cases += line.startsWith("## ") ? 1 : 0;
        }
        eq(1800, cases);
        // H4c: the Plate's stripe is drawn filled, with its own width, whatever shape was drawn before it (a stroked stripe, or a width left over, fails)
        int stripes = 0;
        head = "";
        for (String line : got) {
            if (line.startsWith("## ")) {
                head = line;
            }
            boolean ring = line.contains("| ringIdle ") || line.contains("| ringAmber ") || line.contains("| ringRed ");
            if (head.contains(" look2 ") && head.endsWith(" x1.0") && line.startsWith("P ") && ring) {
                stripes++;
                check(line.endsWith(" FILL"), "the Plate stripe is drawn filled, in case [" + head + "]: " + line);
                java.util.regex.Matcher m = java.util.regex.Pattern.compile(" w([0-9.]+) s").matcher(line);
                check(m.find() && Math.abs(Float.parseFloat(m.group(1)) - 10.88f) <= 0.1f, "the Plate stripe is painted 10.88 px wide at density 1, in case [" + head + "]: " + line);
            }
        }
        check(stripes > 0, "the Plate stripes were found in the draw log");
    }

    private static void deleteAll(Path dir) throws IOException {
        try (java.util.stream.Stream<Path> walk = Files.walk(dir)) {
            for (Path p : (Iterable<Path>) walk.sorted(java.util.Comparator.reverseOrder())::iterator) {
                Files.delete(p);
            }
        }
    }

    /**
     * H3: the tab's drawing is the plan replayed. drawTab is the plan call and one loop; replay only sets the plan's numbers on a paint and a path;
     * neither does geometry, so a drawing that disagrees with the plan cannot hide behind a plan test (plant: geometry added inside drawTab).
     */
    static void planReplay() throws Exception {
        SourcePins p = pins();
        p.same("SignRenderer", "void drawTab(Canvas c, float w, float h, boolean right, SignState s, float opacity, int tabLook)",
                "{ TabPlan.build(tabPlan, tabLook, right, w, h, s, opacity * s.opacity / Theme.PERCENT, look == Look.HUD, glowPct, thick(), tabInkOf, s.roll == null ? null : rollFace());"
                        + " for (int i = 0; i < tabPlan.count; i++) { replay(c, tabPlan.ops[i]); } }");
        p.same("SignRenderer", "private void replay(Canvas c, TabPlan.Op op)",
                "{ Paint p = tabPaint(op.paint, op.rail);"
                        + " if (op.kind == TabPlan.TEXT) { p.setTextSize(op.size); p.setStrokeWidth(op.strokeWidth); tone(p, op.opacity);"
                        + " if (op.clipped()) { c.save(); c.clipRect(op.x - side(op.size), op.clipTop, op.x + side(op.size), op.clipBottom); c.drawText(op.text, op.x, op.y, p); c.restore(); }"
                        + " else { c.drawText(op.text, op.x, op.y, p); } return; }"
                        + " p.setStyle(op.kind == TabPlan.STROKE ? Paint.Style.STROKE : Paint.Style.FILL); p.setStrokeWidth(op.width);"
                        + " if (op.alpha >= 0) { p.setAlpha(op.alpha); } else { tone(p, op.opacity); }"
                        + " tabPath.rewind();"
                        + " for (int i = 0; i < op.segs; i++) { int at = i * TabPlan.SEG_VALUES;"
                        + " if (op.type[i] == TabPlan.MOVE) { tabPath.moveTo(op.v[at], op.v[at + 1]); }"
                        + " else if (op.type[i] == TabPlan.LINE) { tabPath.lineTo(op.v[at], op.v[at + 1]); }"
                        + " else { tabOval.set(op.v[at], op.v[at + 1], op.v[at + 2], op.v[at + 3]); tabPath.arcTo(tabOval, op.v[at + 4], op.v[at + 5]); } }"
                        + " if (op.close) { tabPath.close(); } c.drawPath(tabPath, p); }");
        // The shape statics are the plan's alone: nothing in the renderer's drawing code calls them any more
        String sign = p.flat("SignRenderer");
        eq(2, SourcePins.count(sign, "tabOutline("));
        eq(2, SourcePins.count(sign, "boxOutline("));
        // No per-frame allocation: the plan is made once, and building it makes only what the shape statics return
        String plan = p.flat("TabPlan");
        eq(1, SourcePins.count(plan, "newOp("));
        for (String banned : new String[] {"newArrayList", "newPath(", "newRectF(", "newString", "StringBuilder", "newfloat[]{", "newint[]{"}) {
            check(!plan.contains(banned), "the plan allocates no " + banned);
        }
    }

    static void setting() throws Exception {
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        eq(Theme.TAB_FLAG, SettingsCodec.tabLook(m));
        for (int v : LOOKS) {
            m.put(SettingsCodec.TAB_LOOK, v);
            eq(v, SettingsCodec.tabLook(m));
        }
        for (int bad : new int[] {-1, 3, 99}) {
            m.put(SettingsCodec.TAB_LOOK, bad);
            eq(Theme.TAB_FLAG, SettingsCodec.tabLook(m));
        }
        eq(0, Theme.TAB_LOOK_DEFAULT);
        eq(3, Theme.TAB_LOOK_NAMES.length);
        check(Theme.TAB_LOOK_NAMES[Theme.TAB_FLAG].equals("Flag") && Theme.TAB_LOOK_NAMES[Theme.TAB_PILL].equals("Ring pill") && Theme.TAB_LOOK_NAMES[Theme.TAB_PLATE].equals("Plate"), "the names");
        check(java.util.Arrays.asList(SettingsCodec.RESET_KEYS).contains(SettingsCodec.TAB_LOOK), "Reset all puts the look back to Flag");
        check(java.util.Arrays.asList(SectionKeys.of(SettingsPages.RAIL)).contains(SettingsCodec.TAB_LOOK), "the Rail page's Reset section puts it back");
        for (int page = 0; page < SettingsPages.NAMES.length; page++) {
            check(page == SettingsPages.RAIL || !java.util.Arrays.asList(SectionKeys.of(page)).contains(SettingsCodec.TAB_LOOK), "no other page owns it");
        }
        SourcePins p = pins();
        check(p.flat("AppPrefs").contains(SourcePins.squash("public int tabLook() { return SettingsCodec.tabLook(all()); }")), "the store reads it");
        eq(2, SourcePins.count(p.flat("DriveService"), "view.setTabLook(prefs.tabLook());"));
        // The view keeps the look it is given and draws with it
        String view = p.body("RailView", "void setTabLook(int look)", 1);
        check(view.contains("if(tabLook!=next){tabLook=next;invalidate();}"), "a new look redraws the tab");
        check(p.flat("RailView").contains(SourcePins.squash("state.hudHas ? 1 : Theme.RAIL_DIM_ALPHA, tabLook)")), "the tab is drawn in the look it was given");
    }

    static void page() throws Exception {
        SourcePins p = pins();
        String overlay = p.body("SettingsActivity", "private void rail()", 1);
        check(overlay.contains("widgets.choice(\"Hiddentab\"") && overlay.contains("SettingsCodec.TAB_LOOK,newlong[]{Theme.TAB_FLAG,Theme.TAB_PILL,Theme.TAB_PLATE},Theme.TAB_LOOK_NAMES"), "the chip row Flag, Ring pill, Plate");
        check(overlay.indexOf("Hiddentab") > overlay.indexOf("Railhidden") && overlay.indexOf("Hiddentab") < overlay.indexOf("Railbackground"), "it sits by the Rail hidden row");
        String sync = p.body("VisualPage", "private void sync()", 1);
        check(sync.contains("booleantabOn=prefs.settingsPage()==SettingsPages.RAIL;screenTile.showTab(tabOn?prefs.tabLook():PreviewTile.SIGN);"), "the Overlay page's tile shows the tab in the stored look");
        String tile = p.flat("PreviewTile");
        check(tile.contains(SourcePins.squash("renderer.drawTab(c, tw, th, true, sign, 1, tab);")), "the tile draws the tab through the same renderer");
        check(tile.contains(SourcePins.squash("float tw = Theme.TAB_WIDTH_DP * density;")) && tile.contains(SourcePins.squash("c.translate(w - tw, (h - th) / 2);")), "in its own 76 x 120 dp window on the tile's edge");
    }

    static void numberBox() throws Exception {
        for (float d : DENSITIES) {
            float w = w(d);
            float h = h(d);
            float[] box = SignRenderer.tabNumberBox(w, h);
            float[] o = SignRenderer.tabOutline(w, h, 0, false);
            float inner = o[3] + o[6] - SignRenderer.tabRing(h, 1);
            check(box[1] > 0 && box[1] <= inner + EPS, "the widest number is inside the inner box at density " + d);
            check(box[0] - box[1] / 2 >= -EPS && box[0] + box[1] / 2 <= inner + EPS, "and so is its whole width");
            float size = SignRenderer.tabNumberSize(h);
            for (boolean thick : new boolean[] {false, true}) {
                float shown = SignRenderer.numberFit(size, measured(3, size), box[1], thick);
                float ink = measured(3, shown) + (thick ? shown * Theme.NUMBER_STROKE : 0);
                check(ink <= box[1] + EPS && ink <= inner + EPS, "110 fits the inner box, thick=" + thick + " density " + d);
                // The corner of the number's box is inside the ring's inner curve, at the thickest ring
                float half = shown * 0.36f;
                float dx = box[0] + ink / 2 - o[4];
                check(Math.sqrt(dx * dx + half * half) <= o[6] - SignRenderer.tabRing(h, 1) + EPS, "the number's corner is inside the ring, thick=" + thick);
            }
        }
        for (float d : DENSITIES) {
            for (boolean thick : new boolean[] {false, true}) {
                float size = SignRenderer.tabNumberSize(h(d));
                TabPlan tp = plan(Theme.TAB_FLAG, false, d, state("110", WarningLook.DEFAULT, 0, 0, 0), 1, 0, thick);
                near(SignRenderer.numberFit(size, INK.width(false, size, "110"), SignRenderer.tabNumberBox(w(d), h(d))[1], thick), ink(tp).size, "the drawn number is fitted to that box, density " + d);
            }
        }
    }
}
