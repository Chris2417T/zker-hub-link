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
 * Plain-JVM tests for the Opacity sliders, the centre screen's own Look and the Screen page's preview (power-bar D28a, D28b, D30, release-0100 D26 fault 2;
 * refuter-30 section D28a rows 1 to 13 and D30 rows S1 to S4). Expected colours are worked out here from the rule (alpha times the share, rounded), never read back
 * from the code under test. What the JVM cannot run (the views, the pages, the previews) is pinned in the source.
 */
public final class PowerOpacityTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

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
        run("D28a R2 R3 R7 R12: the Opacity numbers are Theme's (30 to 100, step 10, default 100); a value reads into the range and onto the grid, a missing or damaged one is 100", PowerOpacityTests::numbers);
        run("D28a R3 R9: six keys of their own, none the rail's o_opacity; each is in its page's Reset section and in Reset all", PowerOpacityTests::keys);
        run("D28a R4: the bar (solid, cells, smooth) and every meter draw every colour at its alpha times Opacity; 100 is the colour itself", PowerOpacityTests::drawn);
        run("D28a R6: Visibility's lift is unchanged and Opacity is applied once after it", PowerOpacityTests::afterLift);
        run("D28a R5: the two places hold their own Opacity; each view hands the draw its own", PowerOpacityTests::places);
        run("D28a R4: the sign's parts, border, tab and edge, and the turn signals' paints, take the place's Opacity", PowerOpacityTests::signAndSignals);
        run("D28a R4 draw level: the sign glow and every bar glow ring at Opacity 50 are half of what they are at 100", PowerOpacityTests::signAndGlowDrawn);
        run("D28a R1 R2 R10: the Visibility rows for every meter but the tapes, and the six Opacity rows on their pages", PowerOpacityTests::rows);
        run("D30 S1: an older store's Analog switch becomes the HUD's meter, a bar stays a bar, a stored screen Look wins", PowerOpacityTests::migration);
        run("D30 S2 S3: each place draws and sizes by its own Look, and each place's rows follow it", PowerOpacityTests::ownLooks);
        run("D26 fault 2, D30 S4: the Power bar > Screen preview draws the screen form only, the other two pages the HUD", PowerOpacityTests::preview);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " power opacity cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   power opacity " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL power opacity " + name + ": " + t);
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

    /** The source without comments (strings kept). */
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

    /** The colour with its alpha times {@code pct} percent, rounded half up: the rule, written here. */
    private static int faded(int colour, int pct) {
        int a = colour >>> 24;
        int out = (int) Math.floor(a * pct / 100.0 + 0.5);
        return (out << 24) | (colour & 0xFFFFFF);
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            n++;
        }
        return n;
    }

    /* ------------------------------------------------------------------ R2 R3 R7 R12 */

    private static void numbers() throws Exception {
        eq(Arrays.asList(30, 100, 10, 100), Arrays.asList(Theme.ITEM_OPACITY_MIN, Theme.ITEM_OPACITY_MAX, Theme.ITEM_OPACITY_STEP, Theme.ITEM_OPACITY_DEFAULT));
        String key = SettingsCodec.POWER_OP_SCREEN;
        eq(30, SettingsCodec.itemOpacity(stored(key, 10), key));
        eq(30, SettingsCodec.itemOpacity(stored(key, 0), key));
        eq(30, SettingsCodec.itemOpacity(stored(key, -40), key));
        eq(100, SettingsCodec.itemOpacity(stored(key, 120), key));
        eq(100, SettingsCodec.itemOpacity(stored(key, Integer.MAX_VALUE), key));
        eq(100, SettingsCodec.itemOpacity(stored(), key));
        eq(100, SettingsCodec.itemOpacity(stored(key, "junk"), key));
        eq(100, SettingsCodec.itemOpacity(stored(key, true), key));
        eq(100, SettingsCodec.itemOpacity(stored(key, 1.5), key));
        eq(40, SettingsCodec.itemOpacity(stored(key, 40), key));
        eq(40, SettingsCodec.itemOpacity(stored(key, 40L), key));
        eq(50, SettingsCodec.itemOpacity(stored(key, 45), key));
        eq(40, SettingsCodec.itemOpacity(stored(key, 44), key));
        for (int v = 30; v <= 100; v += 10) {
            eq(v, SettingsCodec.itemOpacity(stored(key, v), key));
        }
        PowerBar.Look old = PowerBar.look(new HashMap<String, Object>());
        eq(Arrays.asList(100, 100, 100), Arrays.asList(old.opHud, old.opCentre, old.op));
        PowerBar.Look both = PowerBar.look(stored(SettingsCodec.POWER_OP_HUD, 120, SettingsCodec.POWER_OP_SCREEN, 10));
        eq(100, both.opHud);
        eq(30, both.opCentre);
        // Theme only: the code names no literal alpha; the share is Theme.PERCENT and the full colour is returned as it is
        String draw = flat(code("PowerBarDraw"));
        String fade = draw.substring(draw.indexOf("staticintfade("), draw.indexOf("}", draw.indexOf("staticintfade(") + 80));
        check(!fade.matches(".*[0-9]+\\.[0-9]+.*") && !fade.contains("0.3") && fade.contains("Theme.PERCENT"), "fade() reads its share from Theme: " + fade);
        check(!flat(code("SettingsCodec")).contains("itemOpacity(Map<String,?>m,Stringkey){Objectv=m.get(key);if(!(vinstanceofInteger)&&!(vinstanceofLong)){return30"), "no literal in the reader");
    }

    /* ------------------------------------------------------------------ R3 R9 */

    private static void keys() throws Exception {
        List<String> six = Arrays.asList(SettingsCodec.POWER_OP_SCREEN, SettingsCodec.POWER_OP_HUD, SettingsCodec.SIGN_OP_SCREEN, SettingsCodec.SIGN_OP_HUD, SettingsCodec.SIGNAL_OP_HUD,
                SettingsCodec.POWER_SCREEN_LOOK);
        check(new java.util.HashSet<>(six).size() == six.size(), "each key is its own");
        check(!six.contains(SettingsCodec.OPACITY), "none is the rail's opacity key");
        List<String> reset = Arrays.asList(SettingsCodec.RESET_KEYS);
        for (String k : six) {
            check(reset.contains(k), k + " is in Reset all");
        }
        check(reset.contains(SettingsCodec.POWER_SCREEN_ANALOG), "the older Analog key is still removed by Reset all, so it cannot bring the migration back");
        check(Arrays.asList(SettingsCodec.POWER_KEYS).contains(SettingsCodec.POWER_OP_SCREEN) && Arrays.asList(SettingsCodec.POWER_KEYS).contains(SettingsCodec.POWER_OP_HUD)
                && Arrays.asList(SettingsCodec.POWER_KEYS).contains(SettingsCodec.POWER_SCREEN_LOOK), "the Power bar Reset has them");
        eq(true, Arrays.asList(SectionKeys.of(SettingsPages.POWER_SCREEN)).containsAll(Arrays.asList(SettingsCodec.POWER_OP_SCREEN, SettingsCodec.POWER_SCREEN_LOOK, SettingsCodec.POWER_SCREEN_ANALOG)));
        eq(true, Arrays.asList(SectionKeys.of(SettingsPages.POWER_HUD)).contains(SettingsCodec.POWER_OP_HUD));
        eq(true, Arrays.asList(SectionKeys.of(SettingsPages.SIGN)).contains(SettingsCodec.SIGN_OP_SCREEN));
        eq(true, Arrays.asList(SectionKeys.of(SettingsPages.SPEED_HUD)).contains(SettingsCodec.SIGN_OP_HUD));
        eq(true, Arrays.asList(SectionKeys.of(SettingsPages.TURN)).contains(SettingsCodec.SIGNAL_OP_HUD));
        // the sections hold no key twice, and each key is in exactly one of them
        for (String k : six) {
            int in = 0;
            for (int p = 0; p < SettingsPages.KEYS.length; p++) {
                in += Arrays.asList(SectionKeys.of(p)).contains(k) ? 1 : 0;
            }
            eq(1, in);
        }
        // after Reset the two places read 100 and the screen's Look is the bar (a removed key is the default)
        Map<String, Object> m = stored(SettingsCodec.POWER_OP_SCREEN, 40, SettingsCodec.POWER_OP_HUD, 50, SettingsCodec.POWER_SCREEN_LOOK, 9, SettingsCodec.SIGN_OP_SCREEN, 40);
        for (String k : SettingsCodec.RESET_KEYS) {
            m.remove(k);
        }
        PowerBar.Look r = PowerBar.look(m);
        eq(Arrays.asList(100, 100, PowerBar.LOOK_BAR), Arrays.asList(r.opHud, r.opCentre, r.screenLook));
        eq(100, SettingsCodec.itemOpacity(m, SettingsCodec.SIGN_OP_SCREEN));
    }

    /* ------------------------------------------------------------------ R4 */

    private static List<Integer> barColours(PowerBar.Look l, boolean vertical, float w, float h, double a, double r) throws Exception {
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
        java.lang.reflect.Method m = cells ? PowerBarDraw.class.getDeclaredMethod("cells", android.graphics.Canvas.class, float.class)
                : PowerBarDraw.class.getDeclaredMethod("solid", android.graphics.Canvas.class, float.class);
        m.setAccessible(true);
        m.invoke(draw, canvas, cells ? thick : PowerBar.radius(thick, l.corner));
        List<Integer> out = new ArrayList<>();
        Pattern colour = Pattern.compile("(-?\\d+)/");
        for (String call : rec.calls) {
            if (call.startsWith("rrect")) {
                Matcher mm = colour.matcher(call.substring(call.lastIndexOf(' ') + 1));
                check(mm.find(), call);
                out.add(Integer.parseInt(mm.group(1)));
            }
        }
        return out;
    }

    private static List<Integer> meterColours(PowerBar.Look l, boolean night, double a, double r) throws Exception {
        List<PowerMeter.Op> plan = PowerMeter.plan(l, 480, 336, night, a, r, 0.5, 1f, 0.4);
        PowerTests.Rec rec = new PowerTests.Rec();
        PowerTests.RecPaint paint = PowerTests.shell(PowerTests.RecPaint.class);
        paint.rec = rec;
        PowerTests.RecPath path = PowerTests.shell(PowerTests.RecPath.class);
        path.rec = rec;
        PowerTests.RecCanvas canvas = PowerTests.shell(PowerTests.RecCanvas.class);
        canvas.rec = rec;
        PowerBarDraw draw = PowerTests.shell(PowerBarDraw.class);
        PowerTests.put(draw, "paint", paint);
        PowerTests.put(draw, "rect", PowerTests.shell(PowerTests.RecRect.class));
        PowerTests.put(draw, "path", path);
        PowerTests.put(draw, "plan", plan);
        PowerTests.put(draw, "look", l);
        draw.replay(canvas);
        // every call's colour, in order: the first number of the call's paint text
        List<Integer> out = new ArrayList<>();
        for (String call : rec.calls) {
            Matcher m = Pattern.compile("(-?\\d+)/(STROKE|FILL)").matcher(call);
            if (m.find()) {
                out.add(Integer.parseInt(m.group(1)));
            }
        }
        return out;
    }

    private static void drawn() throws Exception {
        eq(0x80123456, PowerBarDraw.fade(0xFF123456, 50));
        eq(faded(0xFF123456, 50), PowerBarDraw.fade(0xFF123456, 50));
        eq(0xFF123456, PowerBarDraw.fade(0xFF123456, 100));
        eq(0xFF123456, PowerBarDraw.fade(0xFF123456, 120));
        eq(faded(0x59ABCDEF, 30), PowerBarDraw.fade(0x59ABCDEF, 30));
        eq(0x00ABCDEF, PowerBarDraw.fade(0x00ABCDEF, 60));
        for (int pct = 30; pct <= 100; pct += 10) {
            for (int a = 0; a <= 255; a += 17) {
                eq(faded((a << 24) | 0x336699, pct), PowerBarDraw.fade((a << 24) | 0x336699, pct));
            }
        }
        // the bar: solid, cells, smooth cells, each side shown; every colour it sets is the 100 % colour at its alpha times Opacity, in the same order
        int calls = 0;
        for (int style = 0; style <= 1; style++) {
            for (int fill = 0; fill <= 1; fill++) {
                for (int show = 0; show <= 2; show++) {
                    for (int pct = 30; pct <= 90; pct += 20) {
                        PowerBar.Look base = PowerBar.look(stored(SettingsCodec.POWER_STYLE, style, SettingsCodec.POWER_FILL, fill, SettingsCodec.POWER_SHOW, show));
                        List<Integer> full = barColours(base, false, 400, 40, 0.5, 0.3);
                        List<Integer> half = barColours(base.withPlace(base.vis, pct, base.hudLook), false, 400, 40, 0.5, 0.3);
                        check(full.size() > 0, "the bar sets colours");
                        eq(full.size(), half.size());
                        for (int i = 0; i < full.size(); i++) {
                            eq(faded(full.get(i), pct), half.get(i));
                            calls++;
                        }
                    }
                }
            }
        }
        check(calls > 100, "the bar: " + calls + " colours checked");
        // every meter, both sides, at 40 %: every replayed colour is the 100 % colour at 0.4 x alpha (the glow, the marks, the text and the outline are ops of the plan)
        int meterCalls = 0;
        for (int id = PowerBar.LOOK_SWEEP; id < Theme.POWER_LOOK_NAMES.length; id++) {
            if (Theme.POWER_LOOK_KINDS[id] != PowerBar.KIND_METER) {
                continue;
            }
            for (boolean night : new boolean[] {false, true}) {
                PowerBar.Look base = look(id, SettingsCodec.POWER_RISE_GLOW, true);
                List<Integer> full = meterColours(base, night, 0.6, 0.2);
                List<Integer> part = meterColours(base.withPlace(base.vis, 40, id), night, 0.6, 0.2);
                eq(full.size(), part.size());
                for (int i = 0; i < full.size(); i++) {
                    eq(faded(full.get(i), 40), part.get(i));
                    meterCalls++;
                }
            }
        }
        check(meterCalls > 1000, "the meters: " + meterCalls + " colours checked");
    }

    /* ------------------------------------------------------------------ R6 */

    private static void afterLift() throws Exception {
        for (int style = 0; style <= 1; style++) {
            PowerBar.Look base = PowerBar.look(stored(SettingsCodec.POWER_STYLE, style));
            for (int vis = 0; vis <= 100; vis += 50) {
                List<Integer> lifted = barColours(base.withPlace(vis, 100, base.hudLook), false, 400, 40, 0.4, 0.2);
                List<Integer> both = barColours(base.withPlace(vis, 50, base.hudLook), false, 400, 40, 0.4, 0.2);
                eq(lifted.size(), both.size());
                for (int i = 0; i < lifted.size(); i++) {
                    eq(faded(lifted.get(i), 50), both.get(i));
                }
            }
        }
        // the lift itself is not changed by Opacity: the track colour the lift gives is a function of the Visibility alone
        check(!flat(code("PowerColour")).contains("opacity") && !flat(code("PowerColour")).contains(".op"), "PowerColour knows nothing of Opacity");
        String draw = flat(code("PowerBarDraw"));
        eq(1, count(draw, "paint.setColor("));
    }

    /* ------------------------------------------------------------------ R5 */

    private static void places() throws Exception {
        PowerBar.Look l = PowerBar.look(stored(SettingsCodec.POWER_OP_SCREEN, 40, SettingsCodec.POWER_OP_HUD, 100));
        eq(Arrays.asList(40, 100), Arrays.asList(l.opCentre, l.opHud));
        PowerBar.Look s = l.forScreen();
        eq(40, s.op);
        PowerBar.Look swapped = PowerBar.look(stored(SettingsCodec.POWER_OP_SCREEN, 100, SettingsCodec.POWER_OP_HUD, 60));
        eq(Arrays.asList(100, 60), Arrays.asList(swapped.opCentre, swapped.opHud));
        check(!l.sameAs(l.withPlace(l.vis, 50, l.hudLook)), "the drawing's Opacity reaches sameAs, so a change redraws");
        check(!l.sameAs(PowerBar.look(stored(SettingsCodec.POWER_OP_SCREEN, 50))) && !l.sameAs(PowerBar.look(stored(SettingsCodec.POWER_OP_HUD, 50))), "each stored value reaches sameAs");
        // each view hands its own place's value to the draw, never the other's
        String hud = flat(code("HudView"));
        String screen = flat(code("PowerView"));
        check(hud.contains("power.place(look==null?0:look.visHud,look==null?Theme.ITEM_OPACITY_DEFAULT:look.opHud,"), "the HUD draws with the HUD's Opacity");
        check(screen.contains("draw.place(next.visCentre,next.opCentre,next.screenLook);"), "the screen draws with the screen's Opacity and Look");
        check(!hud.contains("opCentre") && !screen.contains("opHud"), "a view reads the other place's Opacity");
        for (String name : new String[] {"PowerWindow", "PowerHud", "HudWindow", "LayoutCanvas", "DriveService"}) {
            check(!flat(code(name)).contains("opCentre") && !flat(code(name)).contains("opHud"), name + " takes a part in Opacity");
        }
        // the place's copy is made again for another value and not reused for it (no per-frame Paint or Look made by a set that did not change)
        String d = flat(code("PowerBarDraw"));
        check(d.contains("if(next.vis==pendingVis&&next.op==pendingOp&&next.hudLook==pendingLookId){returnnext;}"), "the same place value makes no copy");
        check(d.contains("liftedTo.op!=pendingOp"), "another Opacity makes the copy again");
        check(!d.contains("newPaint(") || count(d, "newPaint(") == 1, "no Paint is made while drawing");
    }

    /* ------------------------------------------------------------------ R4 sign and signals */

    private static void signAndSignals() throws Exception {
        WarningLook look = WarningLook.builder().border(true).blink(true).build();
        SignState full = new SignState("60", 1, 0.3f, false, false, 1, look, false, 1, 100);
        SignState half = new SignState("60", 1, 0.3f, false, false, 1, look, false, 1, 50);
        check(!full.sameLook(half), "a different Opacity is a different drawing");
        check(full.sameLook(new SignState("60", 1, 0.3f, false, false, 1, look, false, 1, 100)), "an equal one is the same");
        eq(100, new SignState("60", 0, 0, false, false).opacity);
        int a100 = SignRenderer.borderAlpha(full, true);
        int a50 = SignRenderer.borderAlpha(half, true);
        check(a100 > 0 && Math.abs(a50 - a100 / 2) <= 1, "the border takes the Opacity: " + a100 + " and " + a50);
        // the warning's edge on the screen and on the HUD
        String edge = flat(code("EdgePainter"));
        check(edge.contains("EdgeGeometry.opacity(look,sign.warn,sign.pulse)*sign.opacity/Theme.PERCENT"), "the edge takes the sign's Opacity");
        String r = flat(code("SignRenderer"));
        check(r.contains("blinkOpacity(look,this.look==Look.HUD,warn,s.pulse,s.pair)*opacity*s.opacity/Theme.PERCENT"), "every part of the sign (ring, number, marks, glow, badge) is drawn with k, which has the Opacity");
        check(r.contains("effect(s.look,s.warn,s.pulse)*blinkOpacity(s.look,hud,s.warn,s.pulse,s.pair)*s.opacity/Theme.PERCENT"), "the border has it");
        check(r.contains("opacity*s.opacity/Theme.PERCENT,look==Look.HUD,glowPct"), "the hidden tab has it");
        // the signs of the rail and the HUD carry their own place's value, and are one object only while both are equal
        RailState state = new RailState();
        state.look = look;
        state.hudLook = look;
        state.signOpacity = 40;
        state.hudSignOpacity = 40;
        check(state.hudSign() == state.sign(), "equal looks and equal Opacity: one sign");
        eq(40, state.sign().opacity);
        RailState apart = new RailState();
        apart.look = look;
        apart.hudLook = look;
        apart.signOpacity = 100;
        apart.hudSignOpacity = 60;
        check(apart.hudSign() != apart.sign(), "a different HUD Opacity is its own sign");
        eq(100, apart.sign().opacity);
        eq(60, apart.hudSign().opacity);
        eq(100, apart.osmSign().opacity);
        eq(100, apart.carSign().opacity);
        check(flat(code("DriveService")).contains("state.signOpacity=prefs.signOpacity(false);state.hudSignOpacity=prefs.signOpacity(true);"), "the drive hands each place its value");
        // the previews: the Sign page's tiles and the HUD page's sample sign
        check(flat(code("VisualPage")).contains("SettingsCodec.itemOpacity(m,SettingsCodec.SIGN_OP_SCREEN)") && flat(code("VisualPage")).contains("SettingsCodec.itemOpacity(m,SettingsCodec.SIGN_OP_HUD)"), "the tiles show each place's");
        check(flat(code("HudPage")).contains("preview.sampleOpacity(prefs.signOpacity(true));") && flat(code("HudWindow")).contains("voidsampleOpacity(intpct)"), "the HUD page's sample sign shows it");
        // the turn signals: read into the spec, part of sameAs (so the scene's paints are made again), applied to every paint's alpha
        SignalSpec spec = SignalSpec.of(stored(SettingsCodec.SIGNAL_OP_HUD, 50), HudMode.STANDARD);
        eq(50, spec.opacity);
        eq(100, SignalSpec.of(stored(), HudMode.STANDARD).opacity);
        check(!spec.sameAs(SignalSpec.of(stored(), HudMode.STANDARD)), "a different Opacity is a different spec");
        String p = flat(code("SignalPainter"));
        check(count(p, "*k)") >= 5 && p.contains("floatk=next.opacity/(float)Theme.PERCENT;"), "every colour of every op takes it");
        eq(0, count(p, "colour(next.rgb,o.alpha[0]))") + count(p, "o.alpha[c])"));
    }

    /* ------------------------------------------------------------------ R1 R2 R10 */

    private static void rows() throws Exception {
        int tapes = 0;
        for (int id = PowerBar.LOOK_BAR; id < Theme.POWER_LOOK_NAMES.length; id++) {
            if (Theme.POWER_LOOK_KINDS[id] == PowerBar.KIND_EDGE) {
                continue;
            }
            boolean tape = id == Theme.POWER_LOOK_TAPE || id == Theme.POWER_LOOK_LADDER || id == Theme.POWER_LOOK_DRUM;
            tapes += tape ? 1 : 0;
            // the screen and the HUD each draw this look
            PowerBar.Look l = look(id, SettingsCodec.POWER_SCREEN_LOOK, id, SettingsCodec.POWER_FLOAT, true, SettingsCodec.POWER_HUD, true);
            eq(!tape, Applies.powerRow(Applies.Power.VIS_HUD, l));
            eq(!tape, Applies.powerRow(Applies.Power.VIS_SCREEN, l));
            // a place that is off hides its row
            eq(false, Applies.powerRow(Applies.Power.VIS_HUD, look(id, SettingsCodec.POWER_HUD, false)));
            eq(false, Applies.powerRow(Applies.Power.VIS_SCREEN, look(id, SettingsCodec.POWER_SCREEN_LOOK, id, SettingsCodec.POWER_FLOAT, false)));
        }
        eq(3, tapes);
        // the six Opacity rows: Theme's range, default mark and unit, one key each, on their own pages
        String act = flat(code("SettingsActivity"));
        for (String key : new String[] {"POWER_OP_SCREEN", "POWER_OP_HUD"}) {
            eq(1, count(act, "SettingsCodec." + key + ",Theme.ITEM_OPACITY_MIN,Theme.ITEM_OPACITY_MAX,Theme.ITEM_OPACITY_STEP"));
        }
        eq(2, count(act, "Widgets.fixed(Theme.ITEM_OPACITY_DEFAULT),Widgets.withUnit(\"%\")"));
        check(act.contains("powerRule(Applies.Power.SCREEN_ROWS)") && act.contains("\"Opacityonthescreen\"") && act.contains("\"OpacityontheHUD\""), "the Power bar rows and their rules");
        eq(1, count(flat(code("VisualPage")), "prefs.putNumber(opacityKey(),value)"));
        check(flat(code("VisualPage")).contains("Theme.ITEM_OPACITY_MIN,Theme.ITEM_OPACITY_MAX,Theme.ITEM_OPACITY_STEP") && flat(code("VisualPage")).contains("Widgets.fixed(Theme.ITEM_OPACITY_DEFAULT),Widgets.withUnit(\"%\")"), "the sign's Opacity row");
        eq(1, count(flat(code("HudPage")), "SettingsCodec.SIGN_OP_HUD,Theme.ITEM_OPACITY_MIN,Theme.ITEM_OPACITY_MAX,Theme.ITEM_OPACITY_STEP"));
        eq(1, count(flat(code("TurnSignalsPage")), "SettingsCodec.SIGNAL_OP_HUD,Theme.ITEM_OPACITY_MIN,Theme.ITEM_OPACITY_MAX,Theme.ITEM_OPACITY_STEP"));
        // none of the six rows uses the rail's opacity key or Theme's rail steps
        for (String name : new String[] {"HudPage", "TurnSignalsPage"}) {
            check(!flat(code(name)).contains("SettingsCodec.OPACITY") && !flat(code(name)).contains("Theme.OPACITY_"), name + " does not use the rail's opacity");
        }
        // the Undo of a row is the widget's own (keys given to the slider), and Reset puts it back through the section keys (keys test)
        check(flat(code("VisualPage")).contains("newString[]{SettingsCodec.SIGN_OP_SCREEN,SettingsCodec.SIGN_OP_HUD}"), "the sign's Opacity row names both keys for Undo");
        // D30a: the Sign page's HUD tab (Separate looks) reads and writes the HUD sign's key, the screen tab the screen's
        String vp = flat(code("VisualPage"));
        check(vp.contains("privateStringopacityKey(){returnonHud&&!Looks.same(stored())?SettingsCodec.SIGN_OP_HUD:SettingsCodec.SIGN_OP_SCREEN;}"), "the key follows the tab");
        check(vp.contains("SettingsCodec.itemOpacity(stored(),opacityKey())"), "the row shows the tab's value");
    }

    /* ------------------------------------------------------------------ S1 */

    private static void migration() throws Exception {
        int meter = Theme.POWER_LOOK_ORBIT;
        eq(Theme.POWER_LOOK_KINDS[meter], PowerBar.KIND_METER);
        // Analog (same as HUD) on, the HUD a meter: the screen takes that meter
        PowerBar.Look a = PowerBar.look(stored(SettingsCodec.POWER_HUD_LOOK, meter, SettingsCodec.POWER_SCREEN_ANALOG, true));
        eq(meter, a.screenLook);
        eq(meter, a.hudLook);
        check(a.screenMeter(), "S1: the screen is the HUD's meter");
        // a store with no screen Look and no Analog switch: Bar
        eq(PowerBar.LOOK_BAR, PowerBar.look(stored(SettingsCodec.POWER_HUD_LOOK, meter)).screenLook);
        eq(PowerBar.LOOK_BAR, PowerBar.look(stored(SettingsCodec.POWER_HUD_LOOK, meter, SettingsCodec.POWER_SCREEN_ANALOG, false)).screenLook);
        // Analog stored on but the HUD is the bar or an edge look: the screen drew the bar, so it is the bar
        eq(PowerBar.LOOK_BAR, PowerBar.look(stored(SettingsCodec.POWER_HUD_LOOK, PowerBar.LOOK_BAR, SettingsCodec.POWER_SCREEN_ANALOG, true)).screenLook);
        eq(PowerBar.LOOK_BAR, PowerBar.look(stored(SettingsCodec.POWER_HUD_LOOK, PowerBar.LOOK_EDGE_FILL, SettingsCodec.POWER_SCREEN_ANALOG, true)).screenLook);
        // no write: reading changes nothing (the map is as it was), and the HUD's look is untouched
        Map<String, Object> m = stored(SettingsCodec.POWER_HUD_LOOK, meter, SettingsCodec.POWER_SCREEN_ANALOG, true);
        Map<String, Object> copy = new HashMap<>(m);
        PowerBar.look(m);
        eq(copy, m);
        // a stored screen Look wins over the older switch, in both directions, and the HUD keeps its own
        PowerBar.Look own = PowerBar.look(stored(SettingsCodec.POWER_HUD_LOOK, meter, SettingsCodec.POWER_SCREEN_ANALOG, true, SettingsCodec.POWER_SCREEN_LOOK, PowerBar.LOOK_BAR));
        eq(PowerBar.LOOK_BAR, own.screenLook);
        eq(meter, own.hudLook);
        PowerBar.Look other = PowerBar.look(stored(SettingsCodec.POWER_HUD_LOOK, PowerBar.LOOK_BAR, SettingsCodec.POWER_SCREEN_LOOK, meter));
        eq(meter, other.screenLook);
        eq(PowerBar.LOOK_BAR, other.hudLook);
        check(other.screenMeter() && !other.hudMeter(), "the screen draws a meter while the HUD draws the bar");
        // the centre screen offers the bar and the meters only: an edge look, an id this build does not know and damage are the bar
        for (int id = 0; id < Theme.POWER_LOOK_NAMES.length; id++) {
            eq(Theme.POWER_LOOK_KINDS[id] != PowerBar.KIND_EDGE, PowerBar.screenLookOk(id));
            eq(Theme.POWER_LOOK_KINDS[id] == PowerBar.KIND_EDGE ? PowerBar.LOOK_BAR : id, PowerBar.look(stored(SettingsCodec.POWER_SCREEN_LOOK, id)).screenLook);
        }
        for (Object bad : new Object[] {-1, 99, Integer.MAX_VALUE, "x", true, 2.5}) {
            eq(PowerBar.LOOK_BAR, PowerBar.look(stored(SettingsCodec.POWER_SCREEN_LOOK, bad)).screenLook);
        }
        // D30a: written once on the first read, from the HUD's Look of that moment; a later HUD change never moves the screen
        Map<String, Object> up = stored(SettingsCodec.POWER_HUD_LOOK, meter, SettingsCodec.POWER_SCREEN_ANALOG, true);
        up.put(SettingsCodec.POWER_SCREEN_LOOK, PowerBar.migratedScreenLook(up));
        eq(meter, PowerBar.look(up).screenLook);
        up.put(SettingsCodec.POWER_HUD_LOOK, PowerBar.LOOK_SWEEP);
        eq(meter, PowerBar.look(up).screenLook);
        up.put(SettingsCodec.POWER_HUD_LOOK, PowerBar.LOOK_BAR);
        eq(meter, PowerBar.look(up).screenLook);
        Map<String, Object> barUp = stored(SettingsCodec.POWER_HUD_LOOK, PowerBar.LOOK_BAR, SettingsCodec.POWER_SCREEN_ANALOG, true);
        barUp.put(SettingsCodec.POWER_SCREEN_LOOK, PowerBar.migratedScreenLook(barUp));
        barUp.put(SettingsCodec.POWER_HUD_LOOK, meter);
        eq(PowerBar.LOOK_BAR, PowerBar.look(barUp).screenLook);
        eq(PowerBar.LOOK_BAR, PowerBar.migratedScreenLook(stored(SettingsCodec.POWER_HUD_LOOK, 99, SettingsCodec.POWER_SCREEN_ANALOG, true)));
        String prefs = flat(code("AppPrefs"));
        check(prefs.contains("if(!m.containsKey(SettingsCodec.POWER_SCREEN_LOOK)){") && prefs.contains("prefs.edit().putInt(SettingsCodec.POWER_SCREEN_LOOK,PowerBar.migratedScreenLook(m)).apply();"), "the app writes the key once, on the first read, only when it is missing");
        // the page offers exactly those, by name, in the HUD's order
        String act = flat(code("SettingsActivity"));
        check(act.contains("PowerBar.screenLookOk(i)"), "the choice is built from the same rule");
    }

    /* ------------------------------------------------------------------ S2 S3 */

    private static void ownLooks() throws Exception {
        int hud = PowerBar.LOOK_SWEEP;
        int screen = Theme.POWER_LOOK_ORBIT;
        PowerBar.Look l = look(hud, SettingsCodec.POWER_SCREEN_LOOK, screen);
        PowerBar.Look s = l.forScreen();
        eq(screen, s.hudLook);
        eq(hud, l.hudLook);
        eq(screen, s.screenLook);
        // what the screen draws is what a look with that meter draws: the plans are the same, and differ from the HUD's
        PowerBar.Look plain = look(screen);
        List<String> forScreen = planText(s);
        eq(planText(plain), forScreen);
        check(!forScreen.equals(planText(l)), "S2: the HUD's plan is its own meter's");
        // the window's size follows the screen's Look (the meter's own board), not the HUD's
        int[] size = PowerBar.floatSize(l, 1f, new int[] {1600, 849, 0, 0});
        int[] box = PowerBar.meterBox(screen, l.meterSize, 1600, 849);
        eq(Arrays.asList(box[0], box[1]), Arrays.asList(size[2], size[3]));
        int[] barSize = PowerBar.floatSize(look(hud, SettingsCodec.POWER_SCREEN_LOOK, PowerBar.LOOK_BAR), 1f, new int[] {1600, 849, 0, 0});
        eq(Arrays.asList(Theme.POWER_LEN_DP_DEFAULT, Theme.POWER_THICK_DP_DEFAULT), Arrays.asList(barSize[2], barSize[3]));
        check(l.meterShown() && !look(hud, SettingsCodec.POWER_SCREEN_LOOK, PowerBar.LOOK_BAR).meterShown(), "S2: the HUD a meter and the screen the bar draw differently");
        // S3: each place's rows follow its own look
        int tape = Theme.POWER_LOOK_TAPE;
        PowerBar.Look screenBarHudTape = look(tape, SettingsCodec.POWER_SCREEN_LOOK, PowerBar.LOOK_BAR);
        eq(false, Applies.powerRow(Applies.Power.VIS_HUD, screenBarHudTape));
        eq(true, Applies.powerRow(Applies.Power.VIS_SCREEN, screenBarHudTape));
        PowerBar.Look screenTapeHudBar = look(PowerBar.LOOK_BAR, SettingsCodec.POWER_SCREEN_LOOK, tape);
        eq(true, Applies.powerRow(Applies.Power.VIS_HUD, screenTapeHudBar));
        eq(false, Applies.powerRow(Applies.Power.VIS_SCREEN, screenTapeHudBar));
        eq(true, Applies.powerRow(Applies.Power.SCREEN_METER, screenTapeHudBar));
        eq(false, Applies.powerRow(Applies.Power.HUD_METER, screenTapeHudBar));
        eq(false, Applies.powerRow(Applies.Power.SCREEN_METER, screenBarHudTape));
        eq(true, Applies.powerRow(Applies.Power.HUD_METER, screenBarHudTape));
        // the Look row shows with the bar's switch, whatever the HUD draws
        eq(true, Applies.powerRow(Applies.Power.SCREEN_LOOK, look(PowerBar.LOOK_BAR)));
        eq(false, Applies.powerRow(Applies.Power.SCREEN_LOOK, look(PowerBar.LOOK_BAR, SettingsCodec.POWER_FLOAT, false)));
        // the colour rows: a zone meter on one place only leaves the other free; zone meters on both hide them
        PowerBar.Look zoneBoth = look(Theme.POWER_LOOK_ZONED, SettingsCodec.POWER_SCREEN_LOOK, Theme.POWER_LOOK_ZONED);
        PowerBar.Look zoneHud = look(Theme.POWER_LOOK_ZONED, SettingsCodec.POWER_SCREEN_LOOK, PowerBar.LOOK_BAR);
        eq(false, Applies.powerRow(Applies.Power.COLOUR_MODE, zoneBoth));
        eq(true, Applies.powerRow(Applies.Power.COLOUR_ZONED_NOTE, zoneBoth));
        eq(true, Applies.powerRow(Applies.Power.COLOUR_MODE, zoneHud));
        // the meter-only rows show when either place draws a meter
        eq(true, Applies.powerRow(Applies.Power.RISE_GLOW, look(PowerBar.LOOK_BAR, SettingsCodec.POWER_SCREEN_LOOK, screen)));
        eq(true, Applies.powerRow(Applies.Power.RISE_GLOW, look(hud, SettingsCodec.POWER_SCREEN_LOOK, PowerBar.LOOK_BAR)));
        eq(false, Applies.powerRow(Applies.Power.RISE_GLOW, look(PowerBar.LOOK_BAR, SettingsCodec.POWER_SCREEN_LOOK, PowerBar.LOOK_BAR)));
        eq(true, Applies.powerRow(Applies.Power.METER_GROUP, look(PowerBar.LOOK_BAR, SettingsCodec.POWER_SCREEN_LOOK, screen)));
        // each view asks its own look
        check(flat(code("PowerView")).contains("meter=next.meterShown();") && flat(code("HudView")).contains("booleanmeter=look!=null&&look.hudMeter();"), "each place asks its own look");
    }

    private static List<String> planText(PowerBar.Look look) {
        List<String> out = new ArrayList<>();
        for (PowerMeter.Op o : PowerMeter.plan(look, 240, 168, true, 0.4, 0.1, 0.6, 1)) {
            out.add(o.kind + ":" + Integer.toHexString(o.colour) + ":" + o.x + ":" + o.y + ":" + o.a + ":" + o.b + ":" + o.c + ":" + o.text);
        }
        return out;
    }

    /* ------------------------------------------------------------------ D26 fault 2, S4 */

    private static void preview() throws Exception {
        String src = flat(code("PowerPreview"));
        // the screen form returns before anything of the HUD is set or drawn
        int screenForm = src.indexOf("if(screenForm){showScreen(look);return;}");
        check(screenForm > 0 && screenForm < src.indexOf("hud.setArea("), "show() leaves for the screen form before it touches the HUD view");
        String body = src.substring(src.indexOf("privatevoidshowScreen("), src.indexOf("voidplay("));
        check(!body.contains("hud.") && !body.contains("HudPlaces") && !body.contains("PowerHud.box") && !body.contains("carLayer"), "the screen form draws no HUD layout, box or car layer");
        check(body.contains("look.forScreen()") && body.contains("PowerBar.floatSize(look,density,") && body.contains("screenDraw.place(screenLook.vis,screenLook.op,screenLook.hudLook)"), "it draws the screen's Look, size, Visibility and Opacity");
        check(!src.contains("plate") && !src.contains(".stand("), "the glow and the outline stay the floating window's alone (D13)");
        String draw = src.substring(src.indexOf("protectedvoidonDraw("));
        check(draw.startsWith("protectedvoidonDraw(Canvasc){if(screenForm){drawScreen(c);return;}c.save();"), "onDraw draws the HUD form unless the screen form is on");
        check(!src.substring(src.indexOf("privatevoiddrawScreen("), src.length()).contains("hud.paint"), "drawScreen never paints the HUD view");
        // the page asks for the screen form on the Screen page only, on build and on every refresh
        String act = flat(code("SettingsActivity"));
        eq(2, count(act, "powerPreview.form(page==SettingsPages.POWER_SCREEN);"));
        // the other two pages keep the HUD form: the form call is false there
        check(src.contains("voidform(booleanscreen){if(screenForm!=screen){screenForm=screen;if(stored!=null){show(stored);}}}"), "form() redraws when it changes");
        // the demo still plays in the screen form, with the same glide
        check(src.contains("glide.riseOn(PowerBar.riseWanted(meter,look));") && src.contains("screenDraw.rise(playing?glide.rise():look.riseGlow?Theme.POWER_RISE_DEMO:0);"), "the demo and the rise glow reach the screen form");
        check(Theme.POWER_PREVIEW_FIT > 0 && Theme.POWER_PREVIEW_FIT <= 1, "the fit is a Theme share");
    }

    /* ------------------------------------------------------------------ draw level: sign glow and plate pieces */

    /** A paint that remembers its alpha: setAlpha sets it, setColor sets it from the colour, and nothing else needs the platform. */
    static final class AlphaPaint extends android.graphics.Paint {
        String name = "";
        int alpha = 255;

        @Override
        public void setAlpha(int a) {
            alpha = a;
        }

        @Override
        public void setColor(int c) {
            alpha = c >>> 24;
        }

        @Override
        public void setStyle(Style s) {
        }

        @Override
        public void setStrokeWidth(float w) {
        }

        @Override
        public void setStrokeCap(Cap c) {
        }

        @Override
        public void setStrokeJoin(Join j) {
        }

        @Override
        public void setTextSize(float s) {
        }

        @Override
        public void setTextAlign(Align a) {
        }

        @Override
        public android.graphics.Typeface setTypeface(android.graphics.Typeface t) {
            return t;
        }

        @Override
        public android.graphics.Shader setShader(android.graphics.Shader s) {
            return s;
        }

        @Override
        public float measureText(String t) {
            return 0;
        }

        @Override
        public float ascent() {
            return 0;
        }

        @Override
        public float descent() {
            return 0;
        }
    }

    /** A canvas that notes the alpha of the paint of each circle and rectangle drawn. */
    static final class AlphaCanvas extends android.graphics.Canvas {
        List<String> circles;
        List<Integer> rects;

        @Override
        public void drawCircle(float x, float y, float r, android.graphics.Paint p) {
            circles.add(((AlphaPaint) p).name + ":" + ((AlphaPaint) p).alpha);
        }

        @Override
        public void drawRect(float l, float t, float r, float b, android.graphics.Paint p) {
            rects.add(((AlphaPaint) p).alpha);
        }

        @Override
        public void drawText(String t, float x, float y, android.graphics.Paint p) {
        }

        @Override
        public int save() {
            return 0;
        }

        @Override
        public void restore() {
        }

        @Override
        public void translate(float dx, float dy) {
        }

        @Override
        public void scale(float sx, float sy) {
        }
    }

    private static AlphaCanvas alphaCanvas() throws Exception {
        AlphaCanvas c = PowerTests.shell(AlphaCanvas.class);
        c.circles = new ArrayList<String>();
        c.rects = new ArrayList<Integer>();
        return c;
    }

    /** The glow ring alphas of one sign draw at {@code pct} Opacity, in order. */
    private static List<Integer> glowAlphas(int pct) throws Exception {
        WarningLook look = WarningLook.builder().glow(true).build();
        SignState s = new SignState("60", 1, 0.3f, false, false, 1, look, false, 1, pct);
        SignRenderer r = PowerTests.shell(SignRenderer.class);
        for (java.lang.reflect.Field f : SignRenderer.class.getDeclaredFields()) {
            if (f.getType() == android.graphics.Paint.class) {
                AlphaPaint p = PowerTests.shell(AlphaPaint.class);
                p.name = f.getName();
                PowerTests.put(r, f.getName(), p);
            }
        }
        PowerTests.put(r, "look", SignRenderer.Look.HUD);
        PowerTests.put(r, "ringWidth", 0.1f);
        PowerTests.put(r, "ringOuter", 0.5f);
        PowerTests.put(r, "glowWidth", 0.4f);
        PowerTests.put(r, "numberSize", 0.5f);
        PowerTests.put(r, "numberMaxWidth", 0.8f);
        PowerTests.put(r, "markSize", 0.2f);
        PowerTests.put(r, "glowPct", Theme.GLOW_STRENGTH_DEFAULT);
        AlphaCanvas c = alphaCanvas();
        try {
            r.draw(c, 100, 100, 100, 100, s);
        } catch (RuntimeException e) {
            // the number's text measuring is the platform's; the glow, which is drawn first, is what is read
        }
        List<Integer> out = new ArrayList<>();
        for (String call : c.circles) {
            if (call.startsWith("glow:")) {
                out.add(Integer.parseInt(call.substring(5)));
            }
        }
        return out;
    }

    /** The alpha of every colour a sweep meter's glow pass sets, at {@code pct} Opacity. */
    private static List<Integer> barGlowAlphas(int pct) throws Exception {
        PowerColourTests.opTest = pct;
        try {
            List<PowerMeter.Op> plan = PowerColourTests.planOf(PowerBar.LOOK_SWEEP, false, false, new double[] {0.6, 0}, true);
            List<Integer> out = new ArrayList<>();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(" (-?\\d+)/(?:FILL|STROKE)").matcher("");
            for (String call : PowerColourTests.replayAt(plan, true, false, 2f)) {
                if (m.reset(call).find()) {
                    out.add(Integer.parseInt(m.group(1)) >>> Theme.POWER_ALPHA_SHIFT);
                }
            }
            return out;
        } finally {
            PowerColourTests.opTest = Theme.ITEM_OPACITY_DEFAULT;
        }
    }

    private static void signAndGlowDrawn() throws Exception {
        List<Integer> full = glowAlphas(100);
        List<Integer> half = glowAlphas(50);
        check(full.size() == Theme.GLOW_STEPS && half.size() == full.size(), "the glow draws its rings: " + full.size());
        int lit = 0;
        for (int i = 0; i < full.size(); i++) {
            check(Math.abs(half.get(i) - full.get(i) / 2.0) <= 1, "glow ring " + i + ": " + full.get(i) + " at 100, " + half.get(i) + " at 50");
            lit += full.get(i) > 8 ? 1 : 0;
        }
        check(lit >= 3, "the glow has lit rings to compare: " + lit);
        // the bar's and the meter's glow at Opacity 50 are half of it at 100, ring by ring (D28b)
        List<Integer> glow100 = barGlowAlphas(100);
        List<Integer> glow50 = barGlowAlphas(50);
        check(glow100.size() >= Theme.POWER_HALO_GROW_DP.length && glow50.size() == glow100.size(), "the glow draws its rings: " + glow100.size());
        for (int i = 0; i < glow100.size(); i++) {
            check(Math.abs(glow50.get(i) - glow100.get(i) / 2.0) <= 1, "bar glow " + i + ": " + glow100.get(i) + " at 100, " + glow50.get(i) + " at 50");
        }
    }
}
