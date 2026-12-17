package com.zkerhub.link.app;

import java.lang.reflect.Method;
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
 * Plain-JVM tests for Visibility (power-bar D14, D14a, designer-27 case table V1 to V14). The part classes and the ceilings are written here from the decision and
 * not read from {@link PowerColour} or {@link Theme}: every meter look is planned at Visibility 0 to 100 and each op must come out as the oracle says (lifted by its
 * class, or untouched when it is a live fill, a soft body, a glow or a halo). The bar and the edge looks are run on a recording canvas and sink. What the JVM cannot
 * run (the views, the settings page) is pinned in the source.
 */
public final class PowerVisTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    /** The ceilings of D14a, written out: a mark, an empty part, a dim zone, a glass panel. */
    private static final double[] CEIL = {1.0, 0.65, 0.5, 0.15};
    private static final int MARK = 0;
    private static final int EMPTY = 1;
    private static final int ZONE = 2;
    private static final int PANEL = 3;
    private static final int NONE = -1;
    private static final double[][] SHARES = {{0, 0}, {0.3, 0}, {1, 0}, {0, 0.3}, {0, 1}, {0.5, 0.5}, {0.62, 0}};
    private static final int FIRST_METER = PowerBar.LOOK_SWEEP;
    private static final int LAST_METER = Theme.POWER_LOOK_ORBIT;

    public static void main(String[] args) throws Exception {
        runAll(java.nio.file.Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize());
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("D14a V1: Visibility 0 returns the very colour it was given, in every class, and every drawing of the bar, edge and meters is what it was", PowerVisTests::identity);
        run("D14a V2 V3 V4 V9: every meter look at 0 to 100 in steps of 10: each part lifted by its class to its ceiling, never lowered, live fills, soft bodies and glows untouched", PowerVisTests::meters);
        run("D14a V1 V14: the four looks of R1 to R4 draw at 0 as the stored plans made with the new values; every other look as f52c129", PowerVisTests::raisesBaseline);
        run("D14a V14: R1 to R4 are the four Theme values; the off chevrons draw in the track colour and slot 13 is read by nothing", PowerVisTests::raises);
        run("D14a V2 V5: the bar (solid, cells, smooth) lifts its empty part alone; a track at 0 stays 0", PowerVisTests::bar);
        run("D14a V8: the edge looks lift the track alone; the glow and the fills do not move with Visibility, nor the track with Glow strength", PowerVisTests::edges);
        run("D14a V6 V7: each place draws with its own value; the plate, the outline and the ink of Stand out are not Visibility's", PowerVisTests::places);
        run("D14a V10: a change of Visibility makes the next set draw again, once, and starts no frame loop", PowerVisTests::redraw);
        run("D14a V11 V12: the slider rows, their rules, defaults, old stores and the Resets", PowerVisTests::rows);
        run("D14a one lift: no draw class has a lift of its own; the lift is one function and every faint part goes through it", PowerVisTests::oneLift);
        run("D23 fix 2 SS4: the two Visibility rows hide for the three tapes (21, 26, 27) and show for every other meter look", PowerVisTests::tapesHideRows);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " power visibility cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   power visibility " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL power visibility " + name + ": " + t);
            if (System.getProperty("powtrace") != null) {
                t.printStackTrace(System.out);
            }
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

    private static Map<String, Object> stored(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private static PowerBar.Look look(int id, Object... kv) {
        Map<String, Object> m = stored(SettingsCodec.POWER_HUD_LOOK, id);
        m.putAll(stored(kv));
        return PowerBar.look(m);
    }

    private static String raw(String name) throws Exception {
        return new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/" + name + ".java")), StandardCharsets.UTF_8);
    }

    /** The source without strings and comments. */
    private static String code(String name) throws Exception {
        Matcher m = Pattern.compile("\"(?:\\\\.|[^\"\\\\\n])*\"|'(?:\\\\.|[^'\\\\\n])*'|(?s:/\\*.*?\\*/)|//[^\n]*").matcher(raw(name));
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

    private static int alphaOf(int colour) {
        return colour >>> 24;
    }

    private static int rgb(int colour) {
        return colour & 0xFFFFFF;
    }

    private static List<PowerMeter.Op> plan(PowerBar.Look l, boolean night, double a, double r, double rise) {
        return PowerMeter.plan(l, 480, 336, night, a, r, 0, 1f, rise);
    }

    /* ------------------------------------------------------------------ the oracle */

    /** The alpha (0 to 255) a part of {@code cls} with alpha {@code a} has at {@code pct}, written from the rule: a + (ceiling - a) x pct / 100 only for 0 < a < ceiling. */
    private static int lifted(int a, int cls, int pct) {
        if (cls == NONE || pct == 0 || a == 0) {
            return a;
        }
        double x = a / 255.0;
        if (x >= CEIL[cls]) {
            return a;
        }
        return (int) Math.round((x + (CEIL[cls] - x) * pct / 100.0) * 255);
    }

    /** The class of a meter's op, from the audit (designer-27) by what the part is: a kind, the colour family, the alpha. NONE for a part that is never lifted. */
    private static int classOf(int id, PowerMeter.Op o, boolean night) {
        int a = alphaOf(o.colour);
        // the rail tape has no faint panel left; its ticks and numerals fade by their distance from the pointer, which the lift leaves alone (M10d)
        if (a == 0 || a == 255 || id == Theme.POWER_LOOK_TAPE) {
            return NONE;
        }
        int c = rgb(o.colour);
        int ink = rgb(Theme.POWER_METER_INK[night ? 1 : 0]);
        int muted = rgb(Theme.POWER_METER_MUTED[night ? 1 : 0]);
        int track = rgb(0xFF9AA3B0);
        if (c == track || c == muted) {
            if (c == track && c != muted) {
                return EMPTY;
            }
            if (c == muted && c != track) {
                return MARK;
            }
            // the night: the muted grey is the track grey, so the part decides
            if (o.kind == PowerMeter.RECT && o.stroke > 0) {
                return MARK;
            }
            if (o.kind == PowerMeter.LINE) {
                return id == Theme.POWER_LOOK_CHEVRON ? EMPTY : MARK;
            }
            return EMPTY;
        }
        if (c == ink) {
            return a <= Math.round(0.15 * 255) ? PANEL : MARK;
        }
        if (o.kind == PowerMeter.ARC && id == Theme.POWER_LOOK_ZONED && a == Math.round(0.28 * 255)) {
            return ZONE;
        }
        if (o.kind == PowerMeter.ARC && id == Theme.POWER_LOOK_ECO && a == Math.round(0.16 * 255) && c == rgb(Theme.POWER_M_ECO_GREEN)) {
            return ZONE;
        }
        return NONE;
    }

    /* ------------------------------------------------------------------ V1 */

    private static void identity() throws Exception {
        for (int cls = 0; cls < 4; cls++) {
            for (int c : new int[] {0x00112233, 0x59AABBCC, 0x80FFFFFF, 0xFF336699, 0x0DABCDEF, 0xA6102030}) {
                eq(c, PowerColour.lift(c, cls, 0));
            }
            for (double a : new double[] {0, 0.05, 0.35, 0.65, 1}) {
                eq(a, PowerColour.visible(a, cls, 0));
            }
        }
        // the meters: the very plan, op for op, for a look read as it is and the same look carrying 0
        int plans = 0;
        for (int id = FIRST_METER; id <= LAST_METER; id++) {
            if (Theme.POWER_LOOK_KINDS[id] != PowerBar.KIND_METER) {
                continue;
            }
            for (int night = 0; night < 2; night++) {
                for (double[] s : SHARES) {
                    PowerBar.Look base = look(id);
                    List<PowerMeter.Op> a = plan(base, night == 1, s[0], s[1], 1);
                    List<PowerMeter.Op> b = plan(base.withPlace(0, Theme.ITEM_OPACITY_DEFAULT, base.hudLook), night == 1, s[0], s[1], 1);
                    eq(a.size(), b.size());
                    for (int i = 0; i < a.size(); i++) {
                        eq(a.get(i).colour, b.get(i).colour);
                    }
                    plans++;
                }
            }
        }
        check(plans > 250, "ran " + plans + " plans");
        // the bar and the edge looks
        for (int style : new int[] {PowerBar.SOLID, PowerBar.SEGMENTED}) {
            PowerBar.Look l = look(PowerBar.LOOK_BAR, SettingsCodec.POWER_STYLE, style);
            eq(barCalls(l, false, 400, 40, 0.4, 0.2), barCalls(l.withPlace(0, Theme.ITEM_OPACITY_DEFAULT, l.hudLook), false, 400, 40, 0.4, 0.2));
        }
        eq(PowerBar.trackColour(35), PowerBar.trackColour(35, 0));
    }

    /* ------------------------------------------------------------------ V2 V3 V4 V9 */

    private static void meters() throws Exception {
        int cases = 0;
        int lifts = 0;
        for (int id = FIRST_METER; id <= LAST_METER; id++) {
            if (Theme.POWER_LOOK_KINDS[id] != PowerBar.KIND_METER) {
                continue;
            }
            for (int show = PowerBar.SHOW_BOTH; show <= PowerBar.SHOW_REGEN; show++) {
                for (int night = 0; night < 2; night++) {
                    for (int mode = 0; mode < 2; mode++) {
                        for (int glow = 0; glow < 2; glow++) {
                            for (double[] s : SHARES) {
                                PowerBar.Look base = look(id, SettingsCodec.POWER_SHOW, show, SettingsCodec.POWER_COLOUR_MODE, mode, SettingsCodec.POWER_RISE_GLOW, glow == 1);
                                List<PowerMeter.Op> zero = plan(base, night == 1, s[0], s[1], glow);
                                int[] previous = new int[zero.size()];
                                for (int i = 0; i < previous.length; i++) {
                                    previous[i] = alphaOf(zero.get(i).colour);
                                }
                                for (int pct = 10; pct <= 100; pct += 10) {
                                    List<PowerMeter.Op> now = plan(base.withPlace(pct, Theme.ITEM_OPACITY_DEFAULT, base.hudLook), night == 1, s[0], s[1], glow);
                                    eq(zero.size(), now.size());
                                    for (int i = 0; i < now.size(); i++) {
                                        PowerMeter.Op o = zero.get(i);
                                        PowerMeter.Op p = now.get(i);
                                        String at = "look " + id + " show " + show + " night " + night + " mode " + mode + " glow " + glow + " share " + Arrays.toString(s) + " op " + i + " kind " + o.kind + " at " + pct;
                                        eq(o.kind, p.kind);
                                        eq(o.x, p.x);
                                        eq(o.y, p.y);
                                        eq(rgb(o.colour), rgb(p.colour));
                                        int want = lifted(alphaOf(o.colour), classOf(id, o, night == 1), pct);
                                        check(alphaOf(p.colour) == want, "alpha " + alphaOf(p.colour) + " not " + want + " (was " + alphaOf(o.colour) + ", class " + classOf(id, o, night == 1) + ") " + at);
                                        check(alphaOf(p.colour) >= previous[i], "an alpha dropped: " + at);
                                        previous[i] = alphaOf(p.colour);
                                        if (pct == 100 && classOf(id, o, night == 1) != NONE && alphaOf(o.colour) > 0 && alphaOf(o.colour) < 255 * CEIL[classOf(id, o, night == 1)] - 1) {
                                            lifts++;
                                        }
                                    }
                                }
                                cases++;
                            }
                        }
                    }
                }
            }
        }
        check(cases > 3000, "ran " + cases + " cases");
        check(lifts > 20000, "only " + lifts + " parts were lifted: the oracle finds no faint part");
        zoned();
    }

    /** V9: the zoned sweep's unlit zones end at half, its lit zone stays opaque. */
    private static void zoned() {
        PowerBar.Look base = look(Theme.POWER_LOOK_ZONED);
        List<PowerMeter.Op> zero = plan(base, true, 0.5, 0, 0);
        List<PowerMeter.Op> full = plan(base.withPlace(100, Theme.ITEM_OPACITY_DEFAULT, base.hudLook), true, 0.5, 0, 0);
        int dim = 0;
        int lit = 0;
        for (int i = 0; i < zero.size(); i++) {
            if (zero.get(i).kind == PowerMeter.ARC && alphaOf(zero.get(i).colour) == Math.round(0.28f * 255)) {
                dim++;
                check(alphaOf(full.get(i).colour) <= Math.round(0.5 * 255), "an unlit zone is above half: " + alphaOf(full.get(i).colour));
                check(alphaOf(full.get(i).colour) > alphaOf(zero.get(i).colour), "an unlit zone did not rise");
            } else if (alphaOf(zero.get(i).colour) == 255 && zero.get(i).kind == PowerMeter.ARC) {
                lit++;
                eq(zero.get(i).colour, full.get(i).colour);
            }
        }
        check(dim >= 2 && lit >= 1, "the zoned sweep drew " + dim + " dim and " + lit + " lit zones");
    }

    /* ------------------------------------------------------------------ V1 V14 R1 to R4 */

    private static void raisesBaseline() throws Exception {
        List<String> now = PlanGrid.lines();
        List<String> f52 = Files.readAllLines(probeDir.resolve("test/f52c129-plans.txt"), StandardCharsets.UTF_8);
        List<String> mine = Files.readAllLines(probeDir.resolve("test/power-vis-plans.txt"), StandardCharsets.UTF_8);
        eq(f52.size(), now.size());
        int changed = 0;
        int raised = 0;
        for (int i = 0; i < now.size(); i++) {
            boolean four = now.get(i).matches("id(22|23|24|25) .*");
            if (four) {
                check(mine.contains(now.get(i)), "a raised look drew differently from the stored plans: " + now.get(i));
                check(!f52.get(i).equals(now.get(i)), "R1 to R4 changed nothing in " + now.get(i));
                raised++;
            } else {
                eq(f52.get(i), now.get(i));
                changed++;
            }
        }
        eq(192, raised);
        eq(mine.size(), raised);
        check(changed > 700, "compared " + changed);
    }

    private static void raises() throws Exception {
        // the Theme values
        eq(0.6f, Theme.POWER_M_BLADE[9]);
        eq(0.5f, Theme.POWER_M_CHEVRON[9]);
        eq(0.5f, Theme.POWER_M_CHEVRON[10]);
        eq(0.6f, Theme.POWER_M_ORBIT[18]);
        eq(0.55f, Theme.POWER_M_ORBIT[26]);
        eq(0.35f, Theme.POWER_M_GLOWRING[22]);
        // the slot nothing reads any more stays where it was
        eq(0.8f, Theme.POWER_M_CHEVRON[12]);
        check(!code("PowerMeters").contains("kOffAlpha"), "the off chevrons still read slot 13");
        // the off chevrons are the track: its alpha, and the lift of an empty part; the lit ones are in the chosen colours
        for (int night = 0; night < 2; night++) {
            for (int pct : new int[] {0, 50, 100}) {
                PowerBar.Look l = look(Theme.POWER_LOOK_CHEVRON, SettingsCodec.POWER_TRACK, 35);
                int track = lifted(Math.round(0.35f * 255), EMPTY, pct);
                int off = 0;
                for (PowerMeter.Op o : plan(l.withPlace(pct, Theme.ITEM_OPACITY_DEFAULT, l.hudLook), night == 1, 0.3, 0, 0)) {
                    if (o.kind == PowerMeter.LINE && rgb(o.colour) == rgb(0xFF9AA3B0) && alphaOf(o.colour) < 255 && o.stroke < Theme.POWER_M_CHEVRON[7] * 2) {
                        if (o.stroke == 0) {
                            continue;
                        }
                        off++;
                        eq(track, alphaOf(o.colour));
                    }
                }
                check(off >= 10, "off chevrons found: " + off);
            }
        }
        // with the track at 0 the off chevrons show nothing, not the old 0.8
        for (PowerMeter.Op o : plan(look(Theme.POWER_LOOK_CHEVRON, SettingsCodec.POWER_TRACK, 0), true, 0, 0, 0)) {
            if (o.kind == PowerMeter.LINE && rgb(o.colour) == rgb(0xFF9AA3B0)) {
                check(alphaOf(o.colour) == 0 || alphaOf(o.colour) == 255, "an off chevron shows at track 0: " + alphaOf(o.colour));
            }
        }
    }

    /* ------------------------------------------------------------------ the bar */

    private static final Pattern RRECT = Pattern.compile("^rrect (\\S+) (\\S+) (-?\\d+)/(\\w+)/(\\S+)$");

    private static List<String> barCalls(PowerBar.Look l, boolean vertical, float w, float h, double a, double r) throws Exception {
        PowerTests.Rec rec = new PowerTests.Rec();
        PowerTests.RecPaint paint = PowerTests.shell(PowerTests.RecPaint.class);
        paint.rec = rec;
        PowerTests.RecCanvas canvas = PowerTests.shell(PowerTests.RecCanvas.class);
        canvas.rec = rec;
        PowerBarDraw draw = PowerTests.shell(PowerBarDraw.class);
        PowerTests.put(draw, "paint", paint);
        PowerTests.put(draw, "rect", PowerTests.shell(PowerTests.RecRect.class));
        PowerTests.put(draw, "look", l);
        PowerTests.put(draw, "vertical", vertical);
        PowerTests.put(draw, "width", w);
        PowerTests.put(draw, "height", h);
        PowerTests.put(draw, "accel", a);
        PowerTests.put(draw, "regen", r);
        float thick = vertical ? w : h;
        boolean cells = PowerBar.cells(l.style, thick);
        Method m = cells ? PowerBarDraw.class.getDeclaredMethod("cells", android.graphics.Canvas.class, float.class)
                : PowerBarDraw.class.getDeclaredMethod("solid", android.graphics.Canvas.class, float.class);
        m.setAccessible(true);
        m.invoke(draw, canvas, cells ? thick : PowerBar.radius(thick, l.corner));
        return rec.calls;
    }

    private static List<Integer> colours(List<String> calls) {
        List<Integer> out = new ArrayList<>();
        for (String call : calls) {
            if (call.startsWith("rrect")) {
                Matcher m = RRECT.matcher(call);
                check(m.matches(), call);
                out.add(Integer.parseInt(m.group(3)));
            }
        }
        return out;
    }

    private static void bar() throws Exception {
        int seen = 0;
        for (int style : new int[] {PowerBar.SOLID, PowerBar.SEGMENTED}) {
            for (int fill : new int[] {PowerBar.STEP, PowerBar.SMOOTH}) {
                for (int mode : new int[] {0, 1}) {
                    for (boolean vertical : new boolean[] {false, true}) {
                        for (double[] s : new double[][] {{0, 0}, {0.4, 0}, {1, 0}, {0, 0.6}, {0.5, 0.5}}) {
                            PowerBar.Look base = look(PowerBar.LOOK_BAR, SettingsCodec.POWER_STYLE, style, SettingsCodec.POWER_FILL, fill, SettingsCodec.POWER_COLOUR_MODE, mode);
                            float w = vertical ? 40 : 400;
                            float h = vertical ? 400 : 40;
                            List<Integer> zero = colours(barCalls(base, vertical, w, h, s[0], s[1]));
                            int[] previous = new int[zero.size()];
                            for (int i = 0; i < previous.length; i++) {
                                previous[i] = alphaOf(zero.get(i));
                            }
                            for (int pct = 10; pct <= 100; pct += 10) {
                                List<Integer> now = colours(barCalls(base.withPlace(pct, Theme.ITEM_OPACITY_DEFAULT, base.hudLook), vertical, w, h, s[0], s[1]));
                                eq(zero.size(), now.size());
                                for (int i = 0; i < now.size(); i++) {
                                    boolean empty = rgb(zero.get(i)) == rgb(0xFF9AA3B0) && alphaOf(zero.get(i)) < 255;
                                    int want = lifted(alphaOf(zero.get(i)), empty ? EMPTY : NONE, pct);
                                    String at = "style " + style + " fill " + fill + " vertical " + vertical + " " + Arrays.toString(s) + " call " + i + " at " + pct;
                                    eq(rgb(zero.get(i)), rgb(now.get(i)));
                                    check(alphaOf(now.get(i)) == want, "alpha " + alphaOf(now.get(i)) + " not " + want + " " + at);
                                    check(alphaOf(now.get(i)) >= previous[i], "an alpha dropped " + at);
                                    previous[i] = alphaOf(now.get(i));
                                    if (empty && pct == 100) {
                                        seen++;
                                        eq((int) Math.round(0.65 * 255), alphaOf(now.get(i)));
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        check(seen > 200, "empty parts seen: " + seen);
        // V5: a track at 0 has nothing to lift
        eq(0, alphaOf(PowerBar.trackColour(0, 100)));
        eq(0, alphaOf(PowerBar.trackColour(0, 50)));
        PowerBar.Look none = look(PowerBar.LOOK_BAR, SettingsCodec.POWER_TRACK, 0);
        for (int i : new int[] {0, 100}) {
            for (int c : colours(barCalls(none.withPlace(i, Theme.ITEM_OPACITY_DEFAULT, none.hudLook), false, 400, 40, 0, 0))) {
                eq(0, alphaOf(c));
            }
        }
        // V5 for the meters: no op of the track family is drawn at an alpha above 0 with Track opacity 0, but the absolute parts the audit names
        for (int id = FIRST_METER; id <= LAST_METER; id++) {
            if (Theme.POWER_LOOK_KINDS[id] != PowerBar.KIND_METER) {
                continue;
            }
            // D14a: the three parts that sit on the track grey with an alpha of their own (tape window, glow-ring and orbit inner rings) follow Track opacity: none at 0
            for (boolean night : new boolean[] {false, true}) {
                for (PowerMeter.Op o : plan(look(id, SettingsCodec.POWER_TRACK, 0), night, 0.4, 0, 0)) {
                    boolean part = id == Theme.POWER_LOOK_TAPE || id == Theme.POWER_LOOK_GLOWRING || id == Theme.POWER_LOOK_ORBIT;
                    if (part && alphaOf(o.colour) < 255 && rgb(o.colour) == rgb(0xFF9AA3B0) && o.kind != PowerMeter.LINE && !(o.kind == PowerMeter.RECT && o.stroke > 0)) {
                        eq(0, alphaOf(o.colour));
                    }
                }
            }
            List<PowerMeter.Op> a = plan(look(id, SettingsCodec.POWER_TRACK, 0), true, 0.4, 0, 0);
            List<PowerMeter.Op> b = plan(look(id, SettingsCodec.POWER_TRACK, 0).withPlace(100, Theme.ITEM_OPACITY_DEFAULT, id), true, 0.4, 0, 0);
            for (int i = 0; i < a.size(); i++) {
                if (alphaOf(a.get(i).colour) == 0) {
                    eq(0, alphaOf(b.get(i).colour));
                }
            }
        }
    }

    /* ------------------------------------------------------------------ the edge looks */

    private static List<Integer> edgeColours(PowerBar.Look l, double a, double r) {
        final List<Integer> out = new ArrayList<>();
        PowerEdge.draw(new PowerEdge.Sink() {
            @Override
            public void rect(float left, float top, float right, float bottom, int colour) {
                out.add(colour);
            }

            @Override
            public void glow(float left, float right, float edgeY, float depth, boolean down, int colour, float alpha) {
                out.add(colour);
                out.add(Math.round(alpha * 1000));
            }
        }, l, HudLayout.fullArea(), PowerEdge.obstacles(0), new int[2], a, r);
        return out;
    }

    private static void edges() {
        int lifted = 0;
        for (int id = PowerBar.LOOK_EDGE_FILL; id <= PowerBar.LOOK_EDGE_LED; id++) {
            if (Theme.POWER_LOOK_KINDS[id] != PowerBar.KIND_EDGE) {
                continue;
            }
            for (int str : new int[] {Theme.POWER_EDGE_STR_MIN, Theme.POWER_EDGE_STR_MAX}) {
                for (double[] s : new double[][] {{0, 0}, {0.5, 0}, {1, 0.4}}) {
                    PowerBar.Look base = look(id, SettingsCodec.POWER_EDGE_STR, str);
                    List<Integer> zero = edgeColours(base, s[0], s[1]);
                    for (int pct : new int[] {30, 100}) {
                        List<Integer> now = edgeColours(base.withPlace(pct, Theme.ITEM_OPACITY_DEFAULT, base.hudLook), s[0], s[1]);
                        eq(zero.size(), now.size());
                        for (int i = 0; i < now.size(); i++) {
                            boolean track = rgb(zero.get(i)) == rgb(0xFF9AA3B0) && alphaOf(zero.get(i)) > 0 && alphaOf(zero.get(i)) < 255;
                            if (track) {
                                eq(lifted(alphaOf(zero.get(i)), EMPTY, pct), alphaOf(now.get(i)));
                                lifted++;
                            } else {
                                eq(zero.get(i), now.get(i));
                            }
                        }
                    }
                }
            }
            // Glow strength moves no track, and Visibility moves no glow: the two sliders are apart
            List<Integer> low = edgeColours(look(id, SettingsCodec.POWER_EDGE_STR, Theme.POWER_EDGE_STR_MIN).withPlace(100, Theme.ITEM_OPACITY_DEFAULT, id), 0.5, 0.2);
            List<Integer> high = edgeColours(look(id, SettingsCodec.POWER_EDGE_STR, Theme.POWER_EDGE_STR_MAX).withPlace(100, Theme.ITEM_OPACITY_DEFAULT, id), 0.5, 0.2);
            for (int i = 0; i < low.size() && i < high.size(); i++) {
                if (rgb(low.get(i)) == rgb(0xFF9AA3B0) && alphaOf(low.get(i)) > 0 && alphaOf(low.get(i)) < 255) {
                    eq(low.get(i), high.get(i));
                }
            }
        }
        check(lifted > 20, "edge tracks lifted: " + lifted);
    }

    /* ------------------------------------------------------------------ V6 V7 */

    private static void places() throws Exception {
        // the two values are read apart and neither changes the other
        PowerBar.Look both = PowerBar.look(stored(SettingsCodec.POWER_VIS_HUD, 70, SettingsCodec.POWER_VIS_SCREEN, 20));
        eq(70, both.visHud);
        eq(20, both.visCentre);
        PowerBar.Look hudOnly = PowerBar.look(stored(SettingsCodec.POWER_VIS_HUD, 100));
        eq(100, hudOnly.visHud);
        eq(Theme.POWER_VIS_SCREEN_DEFAULT, hudOnly.visCentre);
        PowerBar.Look screenOnly = PowerBar.look(stored(SettingsCodec.POWER_VIS_SCREEN, 100));
        eq(100, screenOnly.visCentre);
        eq(Theme.POWER_VIS_HUD_DEFAULT, screenOnly.visHud);
        // each view hands its own place's value to the draw, and never the other's
        String hud = flat(code("HudView"));
        String screen = flat(code("PowerView"));
        check(hud.contains("power.place(look==null?0:look.visHud,look==null?Theme.ITEM_OPACITY_DEFAULT:look.opHud,look==null?0:look.hudLook);"), "the HUD does not draw with the HUD's value");
        check(screen.contains("draw.place(next.visCentre,next.opCentre,next.screenLook);"), "the screen does not draw with the screen's value");
        check(!hud.contains("visCentre") && !screen.contains("visHud"), "a view reads the other place's Visibility");
        for (String name : new String[] {"PowerWindow", "PowerHud", "HudWindow", "PowerPreview", "LayoutCanvas", "DriveService"}) {
            String c = code(name);
            check(!c.contains("visCentre") && !c.contains("visHud") && !c.contains(".withPlace("), name + " takes a part in Visibility");
        }
        // Stand out: the plate and the outline do not read Visibility; the text and the ink of the plan stay put
        for (String name : new String[] {"PowerInk"}) {
            String c = code(name);
            check(!c.contains("vis") && !c.contains("Vis") && !c.contains("lift"), name + " takes a part in Visibility");
        }
        for (int id = FIRST_METER; id <= LAST_METER; id++) {
            if (Theme.POWER_LOOK_KINDS[id] != PowerBar.KIND_METER) {
                continue;
            }
            PowerBar.Look base = look(id, SettingsCodec.POWER_STAND, true);
            List<PowerMeter.Op> zero = plan(base, PowerInk.nightTokens(false, true), 0.5, 0.2, 0.5);
            List<PowerMeter.Op> full = plan(base.withPlace(100, Theme.ITEM_OPACITY_DEFAULT, base.hudLook), PowerInk.nightTokens(false, true), 0.5, 0.2, 0.5);
            for (int i = 0; i < zero.size(); i++) {
                if (zero.get(i).kind == PowerMeter.TEXT) {
                    eq(zero.get(i).colour, full.get(i).colour);
                    eq(PowerColour.textTone(zero.get(i).colour), PowerColour.textTone(full.get(i).colour));
                }
                if (zero.get(i).part == PowerMeter.PART_FILL) {
                    eq(zero.get(i).colour, full.get(i).colour);
                    eq(PowerInk.outline(zero.get(i).colour), PowerInk.outline(full.get(i).colour));
                }
            }
        }
        eq(0.18, Theme.POWER_HALO_ALPHA[0][0]);
        eq(0.15, Theme.POWER_HALO_ALPHA[1][0]);
    }

    /* ------------------------------------------------------------------ V10 */

    private static void redraw() throws Exception {
        PowerBar.Look look = look(PowerBar.LOOK_BAR);
        PowerBarDraw draw = PowerTests.shell(PowerBarDraw.class);
        draw.place(0, Theme.ITEM_OPACITY_DEFAULT, PowerBar.LOOK_BAR);
        check(draw.set(look, false, 400, 40, 0.5, 0), "the first set must draw");
        check(!draw.set(look, false, 400, 40, 0.5, 0), "the same again must not draw");
        draw.place(30, Theme.ITEM_OPACITY_DEFAULT, PowerBar.LOOK_BAR);
        check(draw.set(look, false, 400, 40, 0.5, 0), "a new Visibility must draw once");
        check(!draw.set(look, false, 400, 40, 0.5, 0), "and then not again");
        // a fresh look object with the same settings is the same drawing
        check(!draw.set(look(PowerBar.LOOK_BAR), false, 400, 40, 0.5, 0), "an equal look must not draw");
        draw.place(40, Theme.ITEM_OPACITY_DEFAULT, PowerBar.LOOK_BAR);
        check(draw.set(look, false, 400, 40, 0.5, 0), "another Visibility must draw");
        java.lang.reflect.Field drawn = PowerBarDraw.class.getDeclaredField("look");
        drawn.setAccessible(true);
        eq(40, ((PowerBar.Look) drawn.get(draw)).vis);
        draw.place(0, Theme.ITEM_OPACITY_DEFAULT, PowerBar.LOOK_BAR);
        check(draw.set(look, false, 400, 40, 0.5, 0), "back to 0 must draw");
        // the same look object, a new value each time: the cached copy must not be reused for another value
        draw.place(20, Theme.ITEM_OPACITY_DEFAULT, PowerBar.LOOK_BAR);
        check(draw.set(look, false, 400, 40, 0.5, 0), "20 after 0 on the same look must draw");
        draw.place(50, Theme.ITEM_OPACITY_DEFAULT, PowerBar.LOOK_BAR);
        check(draw.set(look, false, 400, 40, 0.5, 0), "50 after 20 on the same look must draw");
        eq(50, ((PowerBar.Look) drawn.get(draw)).vis);
        draw.place(0, Theme.ITEM_OPACITY_DEFAULT, PowerBar.LOOK_BAR);
        draw.set(look, false, 400, 40, 0.5, 0);
        // the copy a place draws with has every setting of the look it was made from (a field the copy forgets fails here)
        for (java.lang.reflect.Field f : PowerBar.Look.class.getDeclaredFields()) {
            f.setAccessible(true);
            PowerBar.Look rich = PowerBar.look(stored(SettingsCodec.POWER_ORIENT, 1, SettingsCodec.POWER_HUD_ORIENT, 1, SettingsCodec.POWER_STYLE, 1, SettingsCodec.POWER_FILL, 1, SettingsCodec.POWER_ACCEL_COLOUR, 3, SettingsCodec.POWER_REGEN_COLOUR, 4,
                    SettingsCodec.POWER_TRACK, 60, SettingsCodec.POWER_FULL, 50, SettingsCodec.POWER_SMOOTH, 2, SettingsCodec.POWER_BRAKE, true, SettingsCodec.POWER_BRAKE_FULL, 30, SettingsCodec.POWER_REGEN_LEN, 55,
                    SettingsCodec.POWER_LEN, 300, SettingsCodec.POWER_THICK, 30, SettingsCodec.POWER_HUD_LEN, 300, SettingsCodec.POWER_HUD_THICK, 30, SettingsCodec.POWER_HUD_LOOK, 5, SettingsCodec.POWER_SCREEN_ANALOG, true,
                    SettingsCodec.POWER_METER_SIZE, 300, SettingsCodec.POWER_METER_HUD_SIZE, 200, SettingsCodec.POWER_METER_LABELS, false, SettingsCodec.POWER_METER_MARKS, false, SettingsCodec.POWER_METER_PEAK, false,
                    SettingsCodec.POWER_MINI, true, SettingsCodec.POWER_FLOAT, false, SettingsCodec.POWER_HUD, false, SettingsCodec.POWER_EDGE, 1, SettingsCodec.POWER_EDGE_THICK, 20, SettingsCodec.POWER_EDGE_LEN, 80,
                    SettingsCodec.POWER_EDGE_POS, 10, SettingsCodec.POWER_EDGE_STR, 120, SettingsCodec.POWER_EDGE_REACH, 60, SettingsCodec.POWER_SEGMENTS, 14, SettingsCodec.POWER_RISE_GLOW, true, SettingsCodec.POWER_RISE_STR, 70,
                    SettingsCodec.POWER_COLOUR_MODE, 1, SettingsCodec.POWER_FULL_COLOUR, 2, SettingsCodec.POWER_FULL_REGEN, 3, SettingsCodec.POWER_STAND, false, SettingsCodec.POWER_SHOW, 2, SettingsCodec.POWER_METER_CUT, 1,
                    SettingsCodec.POWER_VIS_HUD, 70, SettingsCodec.POWER_VIS_SCREEN, 20));
            for (PowerBar.Look from : new PowerBar.Look[] {rich, PowerBar.look(stored())}) {
                PowerBar.Look copy = from.withPlace(40, Theme.ITEM_OPACITY_DEFAULT, from.hudLook);
                if (f.getName().equals("vis")) {
                    eq(40, f.get(copy));
                } else if (f.getType().isArray()) {
                    eq(Arrays.toString((int[]) f.get(from)), Arrays.toString((int[]) f.get(copy)));
                } else {
                    eq(f.get(from), f.get(copy));
                }
            }
        }
        // the drawing carries the place's value, and the look it was given is not touched
        check(!look.sameAs(look.withPlace(30, Theme.ITEM_OPACITY_DEFAULT, look.hudLook)) && look.sameAs(look.withPlace(0, Theme.ITEM_OPACITY_DEFAULT, look.hudLook)), "the drawing's Visibility does not reach sameAs");
        eq(0, look.vis);
        PowerBar.Look carried = look.withPlace(60, Theme.ITEM_OPACITY_DEFAULT, look.hudLook);
        eq(60, carried.vis);
        eq(0, look.vis);
        // the views ask nothing of the frame loop for it
        for (String name : new String[] {"PowerBarDraw"}) {
            String c = code(name);
            int from = c.indexOf("void place(");
            String body = c.substring(from, c.indexOf("}", from));
            check(!body.contains("Frames") && !body.contains("start(") && !body.contains("invalidate"), "the Visibility setter touches frames");
        }
        eq(0, Anim.frameLoops());
        check(!PowerBar.look(stored()).sameAs(PowerBar.look(stored(SettingsCodec.POWER_VIS_HUD, 100))), "Visibility does not reach sameAs");
        check(!PowerBar.look(stored()).sameAs(PowerBar.look(stored(SettingsCodec.POWER_VIS_SCREEN, 100))), "the screen's Visibility does not reach sameAs");
    }

    /* ------------------------------------------------------------------ V11 V12 */

    private static void rows() throws Exception {
        // old store: the keys are missing, so both read their defaults and nothing else changes
        PowerBar.Look old = PowerBar.look(new HashMap<String, Object>());
        eq(30, old.visHud);
        eq(0, old.visCentre);
        eq(Theme.POWER_VIS_HUD_DEFAULT, old.visHud);
        eq(Theme.POWER_VIS_SCREEN_DEFAULT, old.visCentre);
        eq(Arrays.asList(0, 100, 10), Arrays.asList(Theme.POWER_VIS_MIN, Theme.POWER_VIS_MAX, Theme.POWER_VIS_STEP));
        eq(Arrays.asList(1.0, 0.65, 0.5, 0.15), Arrays.asList(Theme.POWER_VIS_CEIL[0], Theme.POWER_VIS_CEIL[1], Theme.POWER_VIS_CEIL[2], Theme.POWER_VIS_CEIL[3]));
        // off the grid or out of range reads the default
        eq(30, PowerBar.look(stored(SettingsCodec.POWER_VIS_HUD, 35)).visHud);
        eq(30, PowerBar.look(stored(SettingsCodec.POWER_VIS_HUD, 110)).visHud);
        eq(0, PowerBar.look(stored(SettingsCodec.POWER_VIS_SCREEN, -10)).visCentre);
        eq(100, PowerBar.look(stored(SettingsCodec.POWER_VIS_SCREEN, 100)).visCentre);
        eq("pw_vishud", SettingsCodec.POWER_VIS_HUD);
        eq("pw_visscr", SettingsCodec.POWER_VIS_SCREEN);
        // the two Resets and the page's section
        for (String key : new String[] {SettingsCodec.POWER_VIS_HUD, SettingsCodec.POWER_VIS_SCREEN}) {
            check(Arrays.asList(SettingsCodec.POWER_KEYS).contains(key), key + " is not in POWER_KEYS");
            check(Arrays.asList(SettingsCodec.RESET_KEYS).contains(key), key + " is not in RESET_KEYS");
        }
        check(flat(raw("SectionKeys")).contains("SettingsCodec.POWER_STAND_OUTLINE,SettingsCodec.POWER_VIS_SCREEN,"), "the screen's value is not in the Screen page's Reset section");
        check(flat(raw("SectionKeys")).contains("SettingsCodec.POWER_EDGE_REACH,SettingsCodec.POWER_VIS_HUD,"), "the HUD's value is not in the HUD page's Reset section");
        // the rows: a place that is off, or a look with no faint part, hides its row
        for (boolean floatOn : new boolean[] {false, true}) {
            for (boolean hudOn : new boolean[] {false, true}) {
                for (int track : new int[] {0, 35}) {
                    for (int id = PowerBar.LOOK_BAR; id <= LAST_METER; id++) {
                        for (boolean analog : new boolean[] {false, true}) {
                            PowerBar.Look l = look(id, SettingsCodec.POWER_FLOAT, floatOn, SettingsCodec.POWER_HUD, hudOn, SettingsCodec.POWER_TRACK, track, SettingsCodec.POWER_SCREEN_ANALOG, analog);
                            boolean tape = id == Theme.POWER_LOOK_TAPE;
                            eq(hudOn && !tape, Applies.powerRow(Applies.Power.VIS_HUD, l));
                            eq(floatOn && !(tape && analog), Applies.powerRow(Applies.Power.VIS_SCREEN, l));
                        }
                    }
                }
            }
        }
        // the page: one slider each, in the place the spec gives, with its hint and unit, and Track opacity's new hint
        String src = raw("SettingsActivity");
        int stand = src.indexOf("\"Stand out\"");
        int screenRow = src.indexOf("\"Visibility on the screen\"");
        int screenSize = src.indexOf("\"Meter size on the screen\"");
        check(stand > 0 && stand < screenRow && screenRow < screenSize, "the screen's row is not after Stand out");
        int hudSize = src.indexOf("\"Meter size on the HUD\"");
        int hudRow = src.indexOf("\"Visibility on the HUD\"");
        int edge = src.indexOf("widgets.choice(\"Edge\"");
        check(hudSize > 0 && hudSize < hudRow && hudRow < edge, "the HUD's row is not after Meter size on the HUD and before the edge rows");
        String hint = "Makes faint parts stronger: track, scale, glass, dim zones. The moving fill and your colours stay the same.";
        check(src.contains("\"Visibility on the screen\", \"" + hint + "\", SettingsCodec.POWER_VIS_SCREEN, Theme.POWER_VIS_MIN, Theme.POWER_VIS_MAX, Theme.POWER_VIS_STEP"), "the screen row");
        check(src.contains("\"Visibility on the HUD\", \"" + hint + "\", SettingsCodec.POWER_VIS_HUD, Theme.POWER_VIS_MIN, Theme.POWER_VIS_MAX, Theme.POWER_VIS_STEP"), "the HUD row");
        check(src.contains("return prefs.powerLook().visCentre;") && src.contains("return prefs.powerLook().visHud;"), "a row reads the wrong value");
        check(src.contains("\"Track opacity\", \"The empty part of the bar, meter or edge\""), "Track opacity's hint");
        check(flat(src).contains("powerRule(Applies.Power.VIS_SCREEN)") && flat(src).contains("powerRule(Applies.Power.VIS_HUD)"), "a row has no rule");
    }

    /* ------------------------------------------------------------------ one lift */

    private static void oneLift() throws Exception {
        // the lift and its ceilings live in PowerColour and Theme; no draw class reads a ceiling or has a rule of its own
        for (String name : new String[] {"PowerBarDraw", "PowerEdge", "PowerMeter", "PowerMeters", "PowerBar", "HudView", "PowerView"}) {
            String c = code(name);
            check(!c.contains("POWER_VIS_CEIL"), name + " reads a ceiling");
            check(!c.contains("PowerColour.visible("), name + " lifts by itself");
        }
        String meters = flat(code("PowerMeters"));
        check(meters.contains("returnPowerColour.lift(colour,cls,look.vis);"), "the meters' lift is not the one function");
        int calls = 0;
        for (int i = meters.indexOf("PowerColour.lift("); i >= 0; i = meters.indexOf("PowerColour.lift(", i + 1)) {
            calls++;
        }
        eq(1, calls);
        check(flat(code("PowerBar")).contains("PowerColour.lift(trackColour(opacityPct),PowerColour.EMPTY,visPct)"), "the track is not lifted as an empty part");
        // the live parts never go through it: no vis( call on a colour from the colour function, a soft body or a halo
        String m = code("PowerMeters");
        Matcher calls2 = Pattern.compile("vis\\((.*?), PowerColour\\.(MARK|EMPTY|ZONE|PANEL)\\)").matcher(m);
        int n = 0;
        while (calls2.find()) {
            String arg = calls2.group(1);
            check(!arg.contains("colAt") && !arg.contains("at(") && !arg.contains("barAlpha") && !arg.contains("accelC") && !arg.contains("regenC") && !arg.contains("tip()"),
                    "a live part goes through the lift: " + arg);
            n++;
        }
        // the tape (look 21) lost its slab, frame, highlight, window and readout (M10): six calls fewer than 24
        check(n >= 18, "lift calls found: " + n);
    }

    private static void tapesHideRows() throws Exception {
        int[] tapes = {Theme.POWER_LOOK_TAPE, Theme.POWER_LOOK_LADDER, Theme.POWER_LOOK_DRUM};
        eq(Arrays.asList(21, 26, 27), Arrays.asList(tapes[0], tapes[1], tapes[2]));
        // at the default track (35) and at 0: the track never brings a tape's row back (D23a)
        eq(35, Theme.POWER_TRACK_DEFAULT);
        for (int track : new int[] {Theme.POWER_TRACK_DEFAULT, 0}) {
            for (int id = PowerBar.LOOK_BAR; id <= Theme.POWER_LOOK_DRUM; id++) {
                if (Theme.POWER_LOOK_KINDS[id] != PowerBar.KIND_METER) {
                    continue;
                }
                boolean tape = id == tapes[0] || id == tapes[1] || id == tapes[2];
                PowerBar.Look l = look(id, SettingsCodec.POWER_FLOAT, true, SettingsCodec.POWER_HUD, true, SettingsCodec.POWER_TRACK, track, SettingsCodec.POWER_SCREEN_ANALOG, true);
                eq(!tape, Applies.powerRow(Applies.Power.VIS_HUD, l));
                eq(!tape, Applies.powerRow(Applies.Power.VIS_SCREEN, l));
            }
        }
    }
}
