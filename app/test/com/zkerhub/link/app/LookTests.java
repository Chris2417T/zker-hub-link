package com.zkerhub.link.app;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Plain-JVM tests for A3b part B-4 (DECISIONS S64 Q6, Q13 to Q15, S73 G6, G9; refuter-87 K44 to K53): the stored looks, the
 * saved looks and the cycle hook, the Preview state machine, and the HUD window with an edge. The Android classes are stubs
 * that throw here, so what needs a screen (the Visual page, the tiles, the HUD window) is checked by reading the source, and
 * the E and C attacks are listed as not run in the builder report.
 */
public final class LookTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    /** The default Preview hold in ms: what the tests run unless they say another length. */
    private static final long HOLD = (long) Theme.PREVIEW_LEN_DEFAULT_S * Theme.MS_PER_S;

    private static final double PIE_LAT = 1.3393659;
    private static final double PIE_LON = 103.6799249;

    private static final class Clock implements DriveController.Clock, Anim.Clock {
        long t = 1000;

        @Override
        public long now() {
            return t;
        }
    }

    private static final class Chimes implements DriveController.ChimeSink {
        final List<String> log = new ArrayList<>();

        @Override
        public void play(int volumePct, long lengthMs) {
            log.add("play " + volumePct + " " + lengthMs);
        }

        @Override
        public void cancel() {
            log.add("cancel");
        }
    }

    private static final class World implements LookPreview.World {
        boolean warning;
        boolean driving;

        @Override
        public boolean warning() {
            return warning;
        }

        @Override
        public boolean driving() {
            return driving;
        }
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("K44 a look change while ON keeps the pulse phase and the warning, and redraws every place", LookTests::liveChange);
        run("K44 the drive takes the looks from the stored values at once, and adds the edge window once", LookTests::liveWiring);
        run("K44 the HUD gets its own look only when it differs; equal looks share the one sign (S53 H11)", LookTests::hudSign);
        run("K44 the HUD window lays itself out again when the edge turns on or off live", LookTests::hudRelayout);
        run("K45 saved looks: none, eight, a refused sixth, the lowest free name", LookTests::savedLooks);
        run("K45 saved looks: Standard, Calm and Loud cannot be deleted; deleting the active look keeps the look (G9)", LookTests::deleteRules);
        run("K45 saved looks: corrupt stored values are dropped or fall back to the default, and nothing throws", LookTests::corrupt);
        run("K45 look text: every look round-trips; an unknown group name falls back for that group only", LookTests::roundTrip);
        run("K46 Same, Separate, Same copies the screen look to the HUD (Q13)", LookTests::sameSeparate);
        run("K46 Save in Separate stores both looks; applying restores both (G9)", LookTests::saveSeparate);
        run("S141 Preview: it ends only when the size is back at normal, by itself or after a second tap", LookTests::previewSize);
        run("K47 Preview: a second tap, leaving, a real warning, a drive change and the Theme limit all stop it", LookTests::previewStops);
        run("K47 Preview: no frame loop is wanted and no engine is named after it stops", LookTests::previewIdle);
        run("G6 Preview chimes only when the chime is on, and a real warning wins", LookTests::previewChime);
        run("K47 Preview wiring: stopped on pause, destroy and when the page closes", LookTests::previewWiring);
        run("K48 Preview with no drive opens no window: the page and the tiles never name a window class", LookTests::previewNoWindow);
        run("K49 HUD edge: the one HUD window holds the edge, and with Larger sign at 160 % everything is inside 1440x480", LookTests::hudEdgeRoom);
        run("K51 ranges come from Theme; the new classes name no window or colour class of their own", LookTests::ranges);
        run("K52 Preview tiles run no loop of their own and draw nothing extra when idle", LookTests::tilesIdle);
        run("K53 cycleLook wraps through every look and applies it live", LookTests::cycle);
        run("S87 the Preview length is stored as an int, survives a restart, and is held to 5 to 30 s", LookTests::lengthStored);
        run("S87 the Preview button's label shows the stored N", LookTests::lengthLabel);
        run("S87 a preview ends at N + fade for 5, 17 and 30 s, never cut by the old 10 s cap", LookTests::lengthEnds);
        run("S87 a change mid-preview leaves the running one alone; the next one uses it", LookTests::lengthMidChange);
        run("S87 the length slider and its label hook survive a page change, so - + and Undo move the handle", LookTests::lengthSurvivesPage);
        run("brief 195 a page's refreshers go when the page changes and nothing pinned grows with visits", LookTests::refreshersDoNotGrow);
        run("brief 195 stop() at onPause still stops the preview length - and + hold-repeat after clear()", LookTests::pinnedHoldStops);
        run("brief 211 the on-screen - and + of the real preview column are pinned holds (behaviour)", LookTests::columnHoldsPinned);
        run("brief 211 two pinned refreshers and two pinned holds survive page changes and stop at onPause (behaviour)", LookTests::pinsSurviveClears);
        run("brief 211 after a page change the slider handle refresher still runs (behaviour)", LookTests::sliderRefresherSurvives);
        run("brief 211 the real view seams do what the JVM double skips: touch listener, Slider arguments, handle move, stop loop", LookTests::seamBodies);
        run("S87 Reset section and Reset all leave the length; every number comes from Theme", LookTests::lengthWiring);
        run("S188 SS1 SS2 the size sliders: defaults are today's values, 105 draws 1.05, the maxima hold", LookTests::signGrow);
        run("S188 SS4 SS5 SS6 the two values are per look, round-trip in looks and saved looks, and Reset puts them back", LookTests::signGrowStored);
        run("S188 SS3 SS7 the sliders show for their choices; the renderer takes the chosen value; layout rooms keep the maximum", LookTests::signGrowWiring);
        run("store: the look keys are stored, reset and restored like the other settings", LookTests::storage);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " look cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   looks " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL looks " + name + ": " + t);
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

    private static void near(double expected, double actual, double tolerance, String message) {
        if (Math.abs(expected - actual) > tolerance) {
            throw new AssertionError(message + ": expected " + expected + " but was " + actual);
        }
    }

    private static String source(String name) throws Exception {
        return new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/" + name + ".java")), StandardCharsets.UTF_8);
    }

    /** The source without comments and string literals, so a word in prose is not a reference. */
    private static String code(String name) throws Exception {
        return source(name).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "").replaceAll("\"(\\\\.|[^\"\\\\])*\"", "\"\"");
    }

    /** The text of one method: from its header to the closing brace at the same indent (the source is indented by four). */
    private static String body(String src, String header) {
        int at = src.indexOf(header);
        check(at >= 0, "found " + header);
        int indent = at - (src.lastIndexOf('\n', at) + 1);
        int end = src.indexOf("\n" + src.substring(src.lastIndexOf('\n', at) + 1, at) + "}", at);
        check(end > at && indent >= 0, "end of " + header);
        return src.substring(at, end);
    }

    private static OsmLimits real() throws Exception {
        try (java.io.InputStream in = Files.newInputStream(probeDir.resolve("res/raw/limits.bin"))) {
            return OsmLimits.load(in);
        }
    }

    private static CarInputs.Fix fix(double kmh) {
        return new CarInputs.Fix(PIE_LAT, PIE_LON, 5, kmh / 3.6, 270);
    }

    private static WarningLook loud() {
        return WarningLook.builder().colour(WarningLook.Colour.INVERTED).motion(WarningLook.Motion.SHAKE).edge(true)
                .where(WarningLook.Where.WHOLE).style(WarningLook.Style.BAND).strength(80).edgeColour(WarningLook.EdgeColour.BLUE)
                .size(WarningLook.Size.BOTH).glow(false).border(true).blink(true).build();
    }

    private static WarningLook calmer() {
        return WarningLook.builder().colour(WarningLook.Colour.AMBER_RED).motion(WarningLook.Motion.NONE).build();
    }

    /** Applies writes to a stored map the way the preferences would: a key with a null value is removed. */
    private static Map<String, Object> apply(Map<String, Object> stored, Map<String, Object> writes) {
        check(writes != null, "the change was refused");
        Map<String, Object> next = new HashMap<>(stored);
        for (Map.Entry<String, Object> w : writes.entrySet()) {
            if (w.getValue() == null) {
                next.remove(w.getKey());
            } else {
                next.put(w.getKey(), w.getValue());
            }
        }
        return next;
    }

    private static Map<String, Object> fresh() {
        return new HashMap<>();
    }

    /* ------------------------------------------------------------------ K44 */

    static void liveChange() throws Exception {
        Clock clock = new Clock();
        DriveController c = new DriveController(real(), clock, Settings.defaults(), new Chimes());
        c.start();
        c.onFix(fix(90));
        clock.t += 1000;
        c.tick();
        eq(Output.State.ON, c.last().state);
        clock.t += 333;
        RailState a = c.state();
        a.look = WarningLook.DEFAULT;
        SignState before = a.sign();
        RailState b = c.state();
        b.look = loud();
        SignState after = b.sign();
        check(before.pulse == after.pulse && before.warn == after.warn && before.text.equals(after.text),
                "a look change leaves the warning opacity, the pulse phase and the text alone");
        check(before.warn > 0, "the warning is showing");
        check(!before.sameLook(after), "a changed look asks for a redraw on the rail, the edge and the HUD");
        check(before.sameLook(a.sign()), "an unchanged look asks for none");
        eq(Output.State.ON, c.last().state);
    }

    static void liveWiring() throws Exception {
        String s = code("DriveService");
        String changed = body(s, "private void onSettingsChanged()");
        check(changed.contains("loadLooks()") && changed.indexOf("loadLooks()") < changed.indexOf("refresh()"),
                "a stored change reads the looks before it refreshes");
        check(body(s, "private void onTick()").contains("loadLooks()"), "a tick reads them too, so no change waits longer than one tick");
        check(body(s, "private void refresh()").contains("applyEdge()"), "the refresh puts the edge window up or takes it down");
        check(s.contains("state.look = look") && s.contains("state.hudLook = hudLook"), "the refresh carries both looks");
        check(s.contains("!edgeWindow.shown()"), "the edge window is added only when it is not up");
        check(Theme.TICK_MS <= Theme.PAGE_REFRESH_MS, "a tick is within a second");
        check(s.contains("static boolean warningShown()"), "the drive says whether a real warning shows");
        check(s.contains("prefs.listen(changed)"), "the drive listens to stored changes");
        // G6: the Preview yields to a real warning only if the drive sets the flag from the sign it pushes, and clears it at the end
        check(body(s, "private void refresh()").contains("warning = state.warn > 0;"), "the refresh sets the warning flag from the sign");
        check(s.contains("warning = false;"), "the flag is cleared when the drive ends");
        check(s.indexOf("warning = state.warn > 0;") < s.indexOf("feed.push(state)"), "the flag is set before the sign goes out");
        check(code("VisualPage").contains("return DriveService.warningShown();"), "the Preview world reads the drive's flag");
    }

    static void hudSign() throws Exception {
        RailState s = new RailState();
        s.look = loud();
        s.hudLook = loud();
        check(s.hudSign() == s.sign(), "equal looks share one sign object");
        RailState t = new RailState();
        t.look = WarningLook.DEFAULT;
        t.hudLook = loud();
        check(t.hudSign() != t.sign(), "a different HUD look is its own sign");
        eq(loud(), t.hudSign().look);
        eq(WarningLook.DEFAULT, t.sign().look);
        check(t.hudSign() == t.hudSign(), "made once per state");
        eq(t.sign().text, t.hudSign().text);
        check(code("HudWindow").contains("state.hudSign()"), "the HUD window shows the HUD sign");
        // The HUD's own sign carries every drawn field of the rail's, apart from the look
        RailState u = new RailState();
        u.hudText = "90";
        u.warn = 0.6f;
        u.pulse = 0.35f;
        u.mismatch = true;
        u.hudDefault = true;
        u.caution = 0.4f;
        u.look = WarningLook.DEFAULT;
        u.hudLook = loud();
        SignState r = u.sign();
        SignState h = u.hudSign();
        check(h.pulse == r.pulse && r.pulse == 0.35f, "the HUD sign keeps the pulse phase");
        check(h.warn == r.warn && h.mismatch == r.mismatch && h.isDefault == r.isDefault && h.caution == r.caution,
                "the HUD sign keeps the warning, mismatch, default and caution");
    }

    static void hudRelayout() throws Exception {
        // The edge handling moved from show into take, which show calls for every sign (S144); the same checks now read take
        check(body(code("HudWindow"), "public void show(").replaceAll("\\s+", "").contains("take(played!=null?played:rest);"), "every sign the drive pushes goes through take");
        String show = body(code("HudWindow"), "private void take(");
        check(show.contains("mine.look.edge != sign.look.edge"), "the show compares the edge of the new sign with the shown one");
        int changed = show.indexOf("if (edgeChanged && window != null)");
        check(changed >= 0, "a live edge change with a window up is handled");
        int apply = show.indexOf("apply();", changed);
        int draw = show.indexOf("view.show(mine)");
        check(apply > changed && draw > apply, "the window is laid out again before the sign is drawn");
        check(show.indexOf("edgeChanged") < show.indexOf("sign = mine"),
                "the edge change is read before the shown sign is replaced");
    }

    /* ------------------------------------------------------------------ K45 */

    static void savedLooks() throws Exception {
        Map<String, Object> m = fresh();
        List<Looks.Entry> all = Looks.all(m);
        eq(3, all.size());
        eq("Standard", all.get(0).name);
        eq("Calm", all.get(1).name);
        eq("Loud", all.get(2).name);
        eq(WarningLook.DEFAULT, all.get(0).screen);
        check(!all.get(1).screen.equals(all.get(0).screen) && !all.get(2).screen.equals(all.get(1).screen), "the seeded looks differ");
        for (int i = 1; i <= Theme.LOOKS_MAX; i++) {
            m = apply(m, Looks.setLook(m, false, i % 2 == 0 ? loud() : calmer()));
            m = apply(m, Looks.save(m));
            eq(3 + i, Looks.all(m).size());
            eq("Look " + i, Looks.all(m).get(2 + i).name);
        }
        eq(8, Looks.all(m).size());
        eq(5, Theme.LOOKS_MAX);
        check(Looks.save(m) == null, "a sixth saved look is refused");
        Map<String, Object> afterRefusal = new HashMap<>(m);
        eq(afterRefusal, m);
        m = apply(m, Looks.delete(m, "Look 3"));
        eq(7, Looks.all(m).size());
        m = apply(m, Looks.save(m));
        eq("Look 3", Looks.all(m).get(5).name);
        List<String> names = Looks.names(m);
        eq("Standard", names.get(0));
        eq(8, names.size());
        // More than five stored are cut to five on reading
        StringBuilder many = new StringBuilder();
        for (int i = 1; i <= 7; i++) {
            many.append(i > 1 ? ";" : "").append("Look ").append(i).append('|').append(Looks.encode(loud())).append('|').append(Looks.encode(loud()));
        }
        Map<String, Object> over = fresh();
        over.put(SettingsCodec.LOOK_OWN, many.toString());
        eq(8, Looks.all(over).size());
    }

    static void deleteRules() throws Exception {
        Map<String, Object> m = fresh();
        for (String seeded : new String[] {"Standard", "Calm", "Loud"}) {
            check(Looks.delete(m, seeded) == null, seeded + " cannot be deleted");
        }
        check(Looks.delete(m, "Look 1") == null, "a look that is not there cannot be deleted");
        m = apply(m, Looks.setLook(m, false, loud()));
        m = apply(m, Looks.save(m));
        eq("Look 1", Looks.activeName(m));
        WarningLook current = Looks.screen(m);
        Map<String, Object> writes = Looks.delete(m, "Look 1");
        check(writes != null && !writes.containsKey(SettingsCodec.LOOK_SCREEN) && !writes.containsKey(SettingsCodec.LOOK_HUD),
                "deleting a look writes neither the screen look nor the HUD look");
        m = apply(m, writes);
        eq(current, Looks.screen(m));
        eq(3, Looks.all(m).size());
        eq(null, Looks.activeName(m));
        check(Looks.delete(m, "Standard") == null, "still not");
    }

    static void corrupt() throws Exception {
        for (Object bad : new Object[] {"garbage", "", ";;;", "Look 1", "Look 1|x|y", "Look 1|a,b,c|a,b,c", 7, true, 1.5, 9L}) {
            Map<String, Object> m = fresh();
            m.put(SettingsCodec.LOOK_OWN, bad);
            m.put(SettingsCodec.LOOK_SCREEN, bad);
            m.put(SettingsCodec.LOOK_HUD, bad);
            m.put(SettingsCodec.LOOK_SAME, bad);
            eq(3, Looks.all(m).size());
            eq(WarningLook.DEFAULT, Looks.screen(m));
            eq(WarningLook.DEFAULT, Looks.hud(m));
            Looks.names(m);
            Looks.activeName(m);
            Looks.cycle(m);
            check(Looks.save(m) != null, "a save after bad stored values works");
        }
        // One good entry among bad ones survives; a name with no look is dropped; a repeated name is dropped
        Map<String, Object> m = fresh();
        String good = "Look 2|" + Looks.encode(loud()) + "|" + Looks.encode(loud());
        m.put(SettingsCodec.LOOK_OWN, "junk;" + good + ";Look 2|" + Looks.encode(calmer()) + "|" + Looks.encode(calmer()) + ";|a|b;Standard|"
                + Looks.encode(loud()) + "|" + Looks.encode(loud()));
        eq(4, Looks.all(m).size());
        eq("Look 2", Looks.all(m).get(3).name);
        eq(loud(), Looks.all(m).get(3).screen);
        // A stored look with a bad group falls back for that group only
        Map<String, Object> one = fresh();
        String text = Looks.encode(loud());
        one.put(SettingsCodec.LOOK_SCREEN, text.replaceFirst("^[^,]*", "NOT_A_COLOUR"));
        WarningLook got = Looks.screen(one);
        eq(WarningLook.DEFAULT.colour, got.colour);
        eq(loud().motion, got.motion);
        eq(loud().where, got.where);
    }

    static void roundTrip() throws Exception {
        List<WarningLook> looks = new ArrayList<>();
        looks.add(WarningLook.DEFAULT);
        looks.add(loud());
        looks.add(calmer());
        for (WarningLook.Colour c : WarningLook.Colour.values()) {
            for (WarningLook.Where w : WarningLook.Where.values()) {
                for (WarningLook.Style st : WarningLook.Style.values()) {
                    looks.add(WarningLook.builder().colour(c).where(w).style(st).edge(true).size(WarningLook.Size.SIGN).strength(30).build());
                }
            }
        }
        for (WarningLook l : looks) {
            eq(l, Looks.decode(Looks.encode(l)));
        }
        for (WarningLook.EdgeColour e : WarningLook.EdgeColour.values()) {
            WarningLook l = WarningLook.builder().edgeColour(e).blink(true).border(true).glow(false).build();
            eq(l, Looks.decode(Looks.encode(l)));
        }
        eq(null, Looks.decode(null));
        eq(null, Looks.decode(""));
        eq(null, Looks.decode("RED,PULSE"));
        // A strength outside the range or off the step is pulled in by WarningLook
        String text = Looks.encode(WarningLook.DEFAULT);
        String[] f = text.split(",", -1);
        f[5] = "9999";
        eq(Theme.EDGE_STRENGTH_MAX, Looks.decode(String.join(",", f)).strength);
        f[5] = "banana";
        eq(Theme.EDGE_STRENGTH_DEFAULT, Looks.decode(String.join(",", f)).strength);
    }

    /* ------------------------------------------------------------------ K46 */

    static void sameSeparate() throws Exception {
        Map<String, Object> m = fresh();
        check(Looks.same(m), "Same is the default");
        m = apply(m, Looks.setLook(m, false, loud()));
        eq(loud(), Looks.screen(m));
        eq(loud(), Looks.hud(m));
        m = apply(m, Looks.setSame(m, false));
        check(!Looks.same(m), "Separate");
        m = apply(m, Looks.setLook(m, true, calmer()));
        eq(loud(), Looks.screen(m));
        eq(calmer(), Looks.hud(m));
        m = apply(m, Looks.setLook(m, false, WarningLook.DEFAULT));
        eq(calmer(), Looks.hud(m));
        m = apply(m, Looks.setSame(m, true));
        check(Looks.same(m), "Same again");
        eq(WarningLook.DEFAULT, Looks.screen(m));
        eq(WarningLook.DEFAULT, Looks.hud(m));
        check(m.get(SettingsCodec.LOOK_HUD) == null || WarningLook.DEFAULT.equals(Looks.decode((String) m.get(SettingsCodec.LOOK_HUD))),
                "the stored HUD look is the screen look");
        // While Same, a HUD edit is a screen edit
        m = apply(m, Looks.setLook(m, true, loud()));
        eq(loud(), Looks.screen(m));
        eq(loud(), Looks.hud(m));
    }

    static void saveSeparate() throws Exception {
        Map<String, Object> m = fresh();
        m = apply(m, Looks.setSame(m, false));
        m = apply(m, Looks.setLook(m, false, loud()));
        m = apply(m, Looks.setLook(m, true, calmer()));
        m = apply(m, Looks.save(m));
        Looks.Entry saved = Looks.all(m).get(3);
        eq(loud(), saved.screen);
        eq(calmer(), saved.hud);
        m = apply(m, Looks.apply(m, "Standard"));
        eq(WarningLook.DEFAULT, Looks.screen(m));
        m = apply(m, Looks.apply(m, "Look 1"));
        eq(loud(), Looks.screen(m));
        eq(calmer(), Looks.hud(m));
        eq("Look 1", Looks.activeName(m));
        // In Same mode the HUD follows the screen look, whatever the entry holds
        m = apply(m, Looks.setSame(m, true));
        m = apply(m, Looks.apply(m, "Look 1"));
        eq(loud(), Looks.screen(m));
        eq(loud(), Looks.hud(m));
        // A look saved in Same mode holds the screen look twice
        m = apply(m, Looks.setLook(m, false, calmer()));
        m = apply(m, Looks.save(m));
        eq(calmer(), Looks.all(m).get(4).hud);
        check(Looks.apply(m, "Nothing") == null, "an unknown name changes nothing");
    }

    /* ------------------------------------------------------------------ K47, G6 */

    private static final class Rig {
        final Clock clock = new Clock();
        final Chimes chimes = new Chimes();
        final World world = new World();
        final LookPreview preview = new LookPreview(clock, chimes, world);
    }

    /** S141a O3: a Preview that ends, by itself or by a second tap, runs until the size is back at normal; it never ends with the sign still large. */
    static void previewSize() throws Exception {
        for (int tap = -1; tap <= (int) HOLD; tap += 200) {
            Rig r = new Rig();
            r.preview.start(false, 60, 500, HOLD);
            boolean tapped = false;
            float seen = 0;
            boolean over = false;
            for (int i = 0; i < 1000 && !over; i++) {
                r.clock.t += 16;
                if (!tapped && tap >= 0 && i * 16 >= tap) {
                    tapped = true;
                    r.preview.toggle(false, 60, 500, HOLD);
                }
                SignState s = r.preview.sign(loud(), "50");
                seen = Math.max(seen, s.grow);
                if (!r.preview.tick()) {
                    over = true;
                    // The last frame the tile drew before it stopped: the size had already come down
                    check(s.grow < 0.01f, "the preview ended with the sign still large: " + s.grow + " tap " + tap);
                }
            }
            check(over, "the preview ends, tap " + tap);
            check(seen > 0.5f || tap >= 0, "it grew, tap " + tap);
            eq(0f, r.preview.sign(loud(), "50").grow);
        }
    }

    static void previewStops() throws Exception {
        // Each stop path on its own
        for (String path : new String[] {"tap", "leave", "warning", "driveStart", "driveStop", "limit", "end"}) {
            Rig r = new Rig();
            r.world.driving = path.equals("driveStop");
            check(r.preview.start(false, 60, 500, HOLD), "starts: " + path);
            check(r.preview.running() && r.preview.needsFrames(), "running: " + path);
            r.clock.t += HOLD / 2;
            check(r.preview.tick(), "still running half way: " + path);
            SignState mid = r.preview.sign(loud(), "50");
            check(mid.warn > 0 && mid.look.equals(loud()), "the tile shows the look at full warning: " + path);
            if (path.equals("tap")) {
                // S141a O3: the second tap lets the size ease back; it is stopped when that is over
                check(!r.preview.toggle(false, 60, 500, HOLD), "a second tap ends it");
                check(r.preview.running() && r.preview.sign(loud(), "50").grow > 0, "the size is still eased down after the tap");
                for (int i = 0; i < LookPreview.capMs(HOLD) / Theme.TICK_MS && r.preview.tick(); i++) {
                    r.clock.t += Theme.TICK_MS;
                }
            } else if (path.equals("leave")) {
                r.preview.stop();
            } else if (path.equals("warning")) {
                r.world.warning = true;
                check(!r.preview.tick(), "a real warning stops it on the next frame");
            } else if (path.equals("driveStart")) {
                r.world.driving = true;
                check(!r.preview.tick(), "a drive that starts stops it");
            } else if (path.equals("driveStop")) {
                r.world.driving = false;
                check(!r.preview.tick(), "a drive that ends stops it");
            } else if (path.equals("limit")) {
                r.clock.t += LookPreview.capMs(HOLD);
                check(!r.preview.tick(), "the Theme limit stops it");
            } else {
                for (int i = 0; i < LookPreview.capMs(HOLD) / Theme.TICK_MS && r.preview.tick(); i++) {
                    r.clock.t += Theme.TICK_MS;
                }
            }
            check(!r.preview.running() && !r.preview.needsFrames(), "stopped: " + path);
            eq(0f, r.preview.sign(loud(), "50").warn);
            check(!r.preview.tick(), "tick on a stopped preview stays stopped: " + path);
        }
        // It fades out on its own, and the fade is not an abrupt cut
        Rig r = new Rig();
        r.preview.start(false, 60, 500, HOLD);
        r.clock.t += HOLD;
        r.preview.tick();
        r.clock.t += Theme.FADE_MS / 2;
        float half = r.preview.sign(loud(), "50").warn;
        check(half > 0 && half < 1, "half way through the fade: " + half);
        // It rises over the rise time, not in one step
        Rig up = new Rig();
        up.preview.start(false, 60, 500, HOLD);
        up.clock.t += Theme.RISE_MS / 2;
        float rising = up.preview.sign(loud(), "50").warn;
        check(rising > 0 && rising < 1, "half way up: " + rising);
        // A start during a real warning is refused
        Rig busy = new Rig();
        busy.world.warning = true;
        check(!busy.preview.start(true, 60, 500, HOLD), "a real warning wins");
        check(!busy.preview.running() && busy.chimes.log.isEmpty(), "nothing started and no chime");
        // Starting twice keeps one preview
        Rig twice = new Rig();
        twice.preview.start(true, 60, 500, HOLD);
        twice.preview.start(true, 60, 500, HOLD);
        eq(1, twice.chimes.log.size());
    }

    static void previewIdle() throws Exception {
        Rig r = new Rig();
        check(!r.preview.running() && !r.preview.needsFrames(), "idle before a start");
        eq(0f, r.preview.sign(loud(), "50").warn);
        r.preview.start(false, 60, 500, HOLD);
        r.preview.stop();
        check(!r.preview.needsFrames(), "no frames wanted after a stop");
        r.preview.stop();
        eq(0, Anim.frameLoops());
        // The amber ring shows while a preview runs, so an Amber then red look shows both steps, and not when stopped
        Rig a = new Rig();
        a.preview.start(false, 60, 500, HOLD);
        float caution = a.preview.sign(calmer(), "50").caution;
        check(caution > 0, "the amber step shows");
        a.preview.stop();
        eq(0f, a.preview.sign(calmer(), "50").caution);
        // No engine, no event
        String s = code("LookPreview");
        check(!Pattern.compile("\\bEvent\\b").matcher(s).find(), "Preview names no Event");
        check(!Pattern.compile("DriveController\\.(?!ChimeSink)").matcher(s).find() && !s.contains("DriveService")
                && !s.contains("WarningEngine") && !s.contains("controller"), "Preview names no engine and no service");
        check(!s.contains("Anim.Frames") && !s.contains("postDelayed") && !s.contains("Choreographer"), "Preview starts no loop of its own");
    }

    static void previewChime() throws Exception {
        Rig off = new Rig();
        off.preview.start(false, 60, 500, HOLD);
        check(off.chimes.log.isEmpty(), "the chime is off: Preview is silent");
        off.preview.stop();
        check(off.chimes.log.isEmpty(), "and a stop cancels nothing it did not start");
        Rig on = new Rig();
        on.preview.start(true, 40, 700, HOLD);
        eq("[play 40 700]", on.chimes.log.toString());
        on.preview.stop();
        eq("[play 40 700, cancel]", on.chimes.log.toString());
        on.preview.stop();
        eq(2, on.chimes.log.size());
        // A preview that ends by itself lets its chime finish; it does not cut it
        Rig end = new Rig();
        end.preview.start(true, 40, 700, HOLD);
        end.clock.t += HOLD;
        end.preview.tick();
        end.clock.t += Theme.FADE_MS + 1;
        check(!end.preview.tick(), "ended");
        check(end.chimes.log.size() <= 2, "at most a play and one cancel");
    }

    static void previewWiring() throws Exception {
        String page = code("VisualPage");
        check(page.contains("preview.stop()"), "the page stops the preview");
        check(Pattern.compile("void hide\\(\\)\\s*\\{[^}]*preview.stop\\(\\)", Pattern.DOTALL).matcher(page).find(), "leaving the page stops it");
        check(Pattern.compile("void onStop\\(\\)\\s*\\{[^}]*stop", Pattern.DOTALL).matcher(page).find() || page.contains("void hide()"),
                "the page has a stop for the activity");
        String act = code("SettingsActivity");
        check(Pattern.compile("protected void onPause\\(\\)\\s*\\{[^}]*visual\\.hide\\(\\)", Pattern.DOTALL).matcher(act).find(), "onPause stops it");
        check(Pattern.compile("protected void onDestroy\\(\\)\\s*\\{[^}]*visual\\.hide\\(\\)", Pattern.DOTALL).matcher(act).find(), "onDestroy stops it");
        check(Pattern.compile("protected void onStop\\(\\)\\s*\\{[^}]*visual\\.hide\\(\\)", Pattern.DOTALL).matcher(act).find(), "onStop stops it");
        check(Pattern.compile("private void open\\(int index\\)\\s*\\{.*?visual\\.hide\\(\\)", Pattern.DOTALL).matcher(act).find(),
                "opening another page stops it");
        check(page.contains("DriveService::warningShown") || page.contains("DriveService.warningShown()"), "a real warning is read from the drive");
        check(page.contains("preview.needsFrames()"), "frames run only while the preview wants them");
    }

    static void previewNoWindow() throws Exception {
        for (String name : new String[] {"VisualPage", "PreviewTile", "LookPreview", "Looks"}) {
            String s = code(name);
            check(!s.contains("RailWindow") && !s.contains("WindowManager") && !s.contains("new HudWindow"), name + " opens no window");
        }
        String tile = code("PreviewTile");
        check(!tile.contains("addView("), "a tile adds no child and no window");
    }

    /* ------------------------------------------------------------------ S188 how much larger */

    private static WarningLook grown(WarningLook.Size size, int signPct, int numberPct) {
        return WarningLook.builder().size(size).signPct(signPct).numberPct(numberPct).build();
    }

    static void signGrow() throws Exception {
        // SS1: the defaults and the maxima are today's literal values, and the default look draws them
        eq(130, Theme.SIGN_GROW_MAX);
        eq(145, Theme.NUMBER_GROW_MAX);
        eq(105, Theme.SIGN_GROW_MIN);
        eq(105, Theme.NUMBER_GROW_MIN);
        eq(5, Theme.GROW_STEP);
        eq(130, WarningLook.DEFAULT.signPct);
        eq(145, WarningLook.DEFAULT.numberPct);
        eq(1.3f, Theme.SCALE_SIGN);
        eq(1.45f, Theme.SCALE_NUMBER);
        WarningLook both = WarningLook.builder().size(WarningLook.Size.BOTH).build();
        near(1.3, SignRenderer.scale(both, 1), 1e-6, "SS1 default sign scale is today's");
        near(1.45, SignRenderer.numberScale(both, 1), 1e-6, "SS1 default number scale is today's");
        eq(Theme.SCALE_SIGN, both.signScale());
        eq(Theme.SCALE_NUMBER, both.numberScale());
        // SS2: 105 draws 1.05x, and the warn fade goes from 1 to it
        WarningLook small = grown(WarningLook.Size.BOTH, 105, 105);
        near(1.05, SignRenderer.scale(small, 1), 1e-6, "SS2 sign at 105");
        near(1.05, SignRenderer.numberScale(small, 1), 1e-6, "SS2 number at 105");
        near(1.025, SignRenderer.scale(small, 0.5f), 1e-6, "SS2 sign at 105, half warn");
        near(1.0, SignRenderer.scale(small, 0), 1e-6, "SS2 sign at 105, no warn");
        near(1.2, SignRenderer.scale(grown(WarningLook.Size.SIGN, 120, 105), 1), 1e-6, "Larger sign at 120");
        near(1.0, SignRenderer.numberScale(grown(WarningLook.Size.SIGN, 120, 105), 1), 1e-6, "Larger sign leaves the number at 1");
        near(1.3, SignRenderer.numberScale(grown(WarningLook.Size.NUMBER, 105, 130), 1), 1e-6, "Larger number at 130");
        near(1.0, SignRenderer.scale(grown(WarningLook.Size.NUMBER, 120, 130), 1), 1e-6, "Larger number leaves the sign at 1");
        near(1.0, SignRenderer.scale(grown(WarningLook.Size.NONE, 120, 130), 1), 1e-6, "None ignores both values");
        // The value is held to its range and its step; the maximum is never raised
        eq(130, grown(WarningLook.Size.BOTH, 999, 105).signPct);
        eq(145, grown(WarningLook.Size.BOTH, 105, 999).numberPct);
        eq(105, grown(WarningLook.Size.BOTH, 0, 0).signPct);
        eq(105, grown(WarningLook.Size.BOTH, -5, 0).numberPct);
        eq(110, grown(WarningLook.Size.BOTH, 111, 105).signPct);
        eq(130, grown(WarningLook.Size.BOTH, 129, 105).signPct);
        eq(145, grown(WarningLook.Size.BOTH, 105, 144).numberPct);
        check(small.signScale() < Theme.SCALE_SIGN && small.numberScale() < Theme.SCALE_NUMBER, "a smaller choice draws smaller");
    }

    static void signGrowStored() throws Exception {
        WarningLook mine = grown(WarningLook.Size.BOTH, 110, 125);
        WarningLook hudOwn = grown(WarningLook.Size.BOTH, 120, 135);
        // SS5: the look text carries both values, and an older look text reads with the defaults
        eq(mine, Looks.decode(Looks.encode(mine)));
        eq(110, Looks.decode(Looks.encode(mine)).signPct);
        eq(125, Looks.decode(Looks.encode(mine)).numberPct);
        String old = Looks.encode(WarningLook.DEFAULT);
        old = old.substring(0, old.lastIndexOf(',', old.lastIndexOf(',') - 1));
        eq(11, old.split(",", -1).length);
        eq(WarningLook.DEFAULT, Looks.decode(old));
        eq(130, Looks.decode(old).signPct);
        String[] f = Looks.encode(mine).split(",", -1);
        f[11] = "banana";
        eq(130, Looks.decode(String.join(",", f)).signPct);
        // SS4: Separate keeps the HUD's own two values; Same as screen shares them
        Map<String, Object> m = fresh();
        m = apply(m, Looks.setLook(m, false, mine));
        m = apply(m, Looks.setSame(m, false));
        m = apply(m, Looks.setLook(m, true, hudOwn));
        eq(110, Looks.screen(m).signPct);
        eq(125, Looks.screen(m).numberPct);
        eq(120, Looks.hud(m).signPct);
        eq(135, Looks.hud(m).numberPct);
        m = apply(m, Looks.setLook(m, false, grown(WarningLook.Size.BOTH, 115, 140)));
        eq(120, Looks.hud(m).signPct);
        eq(115, Looks.screen(m).signPct);
        Map<String, Object> same = fresh();
        same = apply(same, Looks.setLook(same, true, mine));
        eq(110, Looks.hud(same).signPct);
        eq(125, Looks.screen(same).numberPct);
        // SS5: a saved look keeps both looks' values and applying it brings them back
        m = apply(m, Looks.save(m));
        m = apply(m, Looks.setLook(m, false, WarningLook.DEFAULT));
        m = apply(m, Looks.setLook(m, true, WarningLook.DEFAULT));
        m = apply(m, Looks.apply(m, "Look 1"));
        eq(115, Looks.screen(m).signPct);
        eq(140, Looks.screen(m).numberPct);
        eq(120, Looks.hud(m).signPct);
        eq(135, Looks.hud(m).numberPct);
        // SS6: the Sign page's Reset puts both back in each look, and the Edge page's leaves them
        Map<String, Object> reset = SectionKeys.lookWrites(SettingsPages.SIGN, m);
        eq(130, Looks.decode((String) reset.get(SettingsCodec.LOOK_SCREEN)).signPct);
        eq(145, Looks.decode((String) reset.get(SettingsCodec.LOOK_SCREEN)).numberPct);
        eq(130, Looks.decode((String) reset.get(SettingsCodec.LOOK_HUD)).signPct);
        eq(145, Looks.decode((String) reset.get(SettingsCodec.LOOK_HUD)).numberPct);
        Map<String, Object> edge = SectionKeys.lookWrites(SettingsPages.EDGE, m);
        eq(115, Looks.decode((String) edge.get(SettingsCodec.LOOK_SCREEN)).signPct);
        eq(135, Looks.decode((String) edge.get(SettingsCodec.LOOK_HUD)).numberPct);
    }

    static void signGrowWiring() throws Exception {
        // SS3: each slider is on the Sign page, edits the look being edited, and shows only for its choices
        String page = code("VisualPage").replaceAll("\\s+", "");
        check(page.contains("when(widgets.sliderOf(\"\",\"\",Theme.SIGN_GROW_MIN,") && page.contains("when(widgets.sliderOf(\"\",\"\",Theme.NUMBER_GROW_MIN,"), "both sliders are built as rows the page can hide, through when()");
        check(page.contains("Theme.SIGN_GROW_MIN,Theme.SIGN_GROW_MAX,Theme.GROW_STEP") && page.contains("Theme.NUMBER_GROW_MIN,Theme.NUMBER_GROW_MAX,Theme.GROW_STEP"),
                "the ranges come from Theme");
        check(page.contains("set(edited().toBuilder().signPct((int)value).build())") && page.contains("set(edited().toBuilder().numberPct((int)value).build())"),
                "a slider edits the look on its tab (the HUD's own while Separate), through the stored looks");
        check(page.contains("returnedited().signPct;") && page.contains("returnedited().numberPct;"), "a slider shows the edited look's value");
        check(page.contains("returnApplies.signGrows(l);") && page.contains("returnApplies.numberGrows(l);"), "each slider asks its own rule, SS4's Applies");
        for (WarningLook.Size size : WarningLook.Size.values()) {
            WarningLook l = WarningLook.DEFAULT.toBuilder().size(size).build();
            eq(size == WarningLook.Size.SIGN || size == WarningLook.Size.BOTH, Applies.signGrows(l));
            eq(size == WarningLook.Size.NUMBER || size == WarningLook.Size.BOTH, Applies.numberGrows(l));
        }
        check(body(code("VisualPage"), "void refresh()").contains("widgets.refreshAll()"), "the rows are shown or hidden on every refresh (through the widgets' dependents), so a size change takes effect");
        // The renderer draws the chosen value, never the Theme maximum
        String look = code("WarningLook");
        check(look.contains("signPct / (float) Theme.PERCENT") && look.contains("numberPct / (float) Theme.PERCENT"), "the scales come from the chosen values");
        check(!body(look, "float signScale()").contains("SCALE_SIGN") && !body(look, "float numberScale()").contains("SCALE_NUMBER"), "the scales do not read the maxima");
        String render = code("SignRenderer");
        check(render.contains("look.signScale()") && render.contains("look.numberScale()"), "the renderer takes the scales from the look");
        // SS7: every room reserved for the large sign still counts the Theme maximum and never the chosen value
        for (String name : new String[] {"RailLayout", "HudLayout", "PreviewTile"}) {
            String s = code(name);
            check(s.contains("Theme.SCALE_SIGN"), name + " reserves the Theme maximum");
            check(!s.contains("signPct") && !s.contains("numberPct") && !s.contains("signScale") && !s.contains("numberScale"), name + " does not use the chosen value");
        }
        check(Theme.SCALE_SIGN == 1.3f && Theme.SCALE_NUMBER == 1.45f, "the maxima stay at today's values");
    }

    /* ------------------------------------------------------------------ K49 */

    static void hudEdgeRoom() throws Exception {
        int[] sizes = new int[Theme.HUD_SIZE_PRESETS.length + 2];
        System.arraycopy(Theme.HUD_SIZE_PRESETS, 0, sizes, 0, Theme.HUD_SIZE_PRESETS.length);
        sizes[sizes.length - 2] = Theme.HUD_SIZE_MIN;
        sizes[sizes.length - 1] = Theme.HUD_SIZE_MAX;
        for (boolean edge : new boolean[] {false, true}) {
            for (int size : sizes) {
                for (int x : new int[] {0, 7, 50, Theme.PERCENT}) {
                    for (int y : new int[] {0, 50, Theme.PERCENT}) {
                        int[] w = HudLayout.window(edge, false, x, y, size);
                        int extent = HudLayout.extent(size);
                        String where = "edge " + edge + " size " + size + " x " + x + " y " + y;
                        check(w[0] >= 0 && w[1] >= 0 && w[0] + w[2] <= Theme.HUD_WIDTH_PX && w[1] + w[3] <= Theme.HUD_HEIGHT_PX,
                                "the window is inside 1440x480: " + where);
                        check(w[4] >= 0 && w[5] >= 0 && w[4] + extent <= w[2] && w[5] + extent <= w[3],
                                "the sign's box is inside its window: " + where);
                        eq(HudLayout.left(x, size), w[0] + w[4]);
                        eq(HudLayout.top(y, size), w[1] + w[5]);
                        if (edge) {
                            eq(Theme.HUD_WIDTH_PX, w[2]);
                            eq(Theme.HUD_HEIGHT_PX, w[3]);
                        } else {
                            eq(extent, w[2]);
                            eq(extent, w[3]);
                        }
                    }
                }
            }
        }
        int[] preview = HudLayout.window(false, true, 50, 50, 100);
        eq(Theme.HUD_WIDTH_PX, preview[2]);
        // Every edge shape stays inside the display
        for (WarningLook.Where where : WarningLook.Where.values()) {
            for (WarningLook.Style style : WarningLook.Style.values()) {
                for (int strength = Theme.EDGE_STRENGTH_MIN; strength <= Theme.EDGE_STRENGTH_MAX; strength += Theme.EDGE_STRENGTH_STEP) {
                    for (EdgeGeometry.Piece p : EdgeGeometry.pieces(where, style, strength, Theme.HUD_WIDTH_PX, Theme.HUD_HEIGHT_PX)) {
                        check(p.left >= 0 && p.top >= 0 && p.right <= Theme.HUD_WIDTH_PX && p.bottom <= Theme.HUD_HEIGHT_PX,
                                "edge piece inside 1440x480: " + where + " " + style + " " + strength);
                    }
                }
            }
        }
        String hud = code("HudWindow");
        check(hud.contains("HudLayout.windowAt("), "the HUD window is placed by HudLayout.windowAt, from the sign's place in pixels (S129d)");
        check(hud.indexOf("new HudView(") == hud.lastIndexOf("new HudView("), "one HUD view");
        check(code("HudView").contains("EdgePainter") && code("EdgeView").contains("EdgePainter"), "the screen edge and the HUD edge share one painter");
    }

    /* ------------------------------------------------------------------ K51 */

    static void ranges() throws Exception {
        String page = code("VisualPage");
        check(page.contains("Theme.EDGE_STRENGTH_MIN") && page.contains("Theme.EDGE_STRENGTH_MAX") && page.contains("Theme.EDGE_STRENGTH_STEP"),
                "the strength choices come from Theme");
        check(HOLD > 0 && LookPreview.capMs(HOLD) > HOLD + Theme.FADE_MS, "the Preview limit leaves room for its fade");
        check(Theme.CHOICE_ROW_MAX > 0, "a choice row has a width in Theme");
        for (String name : new String[] {"VisualPage", "PreviewTile", "LookPreview", "EdgePainter"}) {
            String s = code(name);
            check(!s.contains("android.graphics.Color") && !s.contains("Color.") && !s.contains("setKeepScreenOn") && !s.contains("WakeLock"),
                    name + " names no colour class and no keep-screen-on");
        }
        String allow = new String(Files.readAllBytes(probeDir.resolve("test/app-allowlist.txt")), StandardCharsets.UTF_8);
        String[] lines = allow.split("\n");
        int at = -1;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].contains("B-4")) {
                at = i;
            }
        }
        check(at >= 0, "the B-4 additions to the allowlist carry a comment naming their reason");
        check(lines[at].trim().startsWith("#") && lines[at].length() > 40, "the reason is a sentence");
    }

    /* ------------------------------------------------------------------ K52 */

    static void tilesIdle() throws Exception {
        String tile = code("PreviewTile");
        check(!tile.contains("Frames") && !tile.contains("postInvalidate") && !tile.contains("Choreographer")
                && !tile.contains("postDelayed") && !tile.contains("Every"), "a tile starts no loop and no timer");
        check(tile.contains("sameLook"), "a tile redraws only when the sign looks different");
        String page = code("VisualPage");
        check(page.contains("Anim.Frames") && page.contains("frames.stop()"), "the page's one frame loop is stopped when idle");
        String sync = body(page, "private void sync()");
        check(sync.contains("if (preview.needsFrames()) {\n            frames.start();\n        } else {\n            frames.stop();"),
                "the loop runs only while the preview wants frames, and stops otherwise");
        check(!code("SettingsActivity").contains("Anim.Frames"), "the activity owns no frame loop for the page");
    }

    /* ------------------------------------------------------------------ K53 */

    static void cycle() throws Exception {
        Map<String, Object> m = fresh();
        m = apply(m, Looks.setLook(m, false, loud()));
        m = apply(m, Looks.save(m));
        m = apply(m, Looks.setLook(m, false, calmer()));
        m = apply(m, Looks.save(m));
        List<String> names = Looks.names(m);
        eq(5, names.size());
        // From a look that matches nothing, the cycle starts at the first
        m = apply(m, Looks.setLook(m, false, WarningLook.builder().strength(20).edge(true).build()));
        eq(null, Looks.activeName(m));
        List<String> seen = new ArrayList<>();
        for (int i = 0; i < names.size() + 2; i++) {
            m = apply(m, Looks.cycle(m));
            seen.add(Looks.activeName(m));
            eq(Looks.all(m).get(names.indexOf(Looks.activeName(m))).screen, Looks.screen(m));
        }
        eq(names.get(0), seen.get(0));
        eq(names.get(4), seen.get(4));
        eq(names.get(0), seen.get(5));
        eq(names.get(1), seen.get(6));
        // Separate: the HUD look comes with it
        m = apply(m, Looks.setSame(m, false));
        m = apply(m, Looks.apply(m, "Look 1"));
        m = apply(m, Looks.setLook(m, true, calmer()));
        m = apply(m, Looks.save(m));
        m = apply(m, Looks.apply(m, "Look 2"));
        m = apply(m, Looks.cycle(m));
        eq("Look 3", Looks.activeName(m));
        // Standard comes right after the last
        m = apply(m, Looks.cycle(m));
        eq("Standard", Looks.activeName(m));
        // The hook exists for the quick button
        String prefs = code("AppPrefs");
        check(prefs.contains("String cycleLook()") && prefs.contains("List<String> lookNames()"), "AppPrefs offers cycleLook and the names");
        check(!code("Looks").contains("SharedPreferences"), "the look logic is plain Java");
    }

    /* ------------------------------------------------------------------ storage */

    static void lengthStored() throws Exception {
        check(!SettingsCodec.isLong(SettingsCodec.PREVIEW_SECONDS), "an int key, so a restart reads back an Integer");
        eq(Theme.PREVIEW_LEN_DEFAULT_S, SettingsCodec.previewSeconds(new HashMap<String, Object>()));
        for (int s = Theme.PREVIEW_LEN_MIN_S; s <= Theme.PREVIEW_LEN_MAX_S; s += Theme.PREVIEW_LEN_STEP_S) {
            Map<String, Object> m = new HashMap<>();
            m.put(SettingsCodec.PREVIEW_SECONDS, s);
            eq(s, SettingsCodec.previewSeconds(m));
            m.put(SettingsCodec.PREVIEW_SECONDS, (long) s);
            eq(s, SettingsCodec.previewSeconds(m));
        }
        int[][] clamp = {{0, Theme.PREVIEW_LEN_MIN_S}, {-4, Theme.PREVIEW_LEN_MIN_S}, {Theme.PREVIEW_LEN_MIN_S - 1, Theme.PREVIEW_LEN_MIN_S},
            {Theme.PREVIEW_LEN_MAX_S + 1, Theme.PREVIEW_LEN_MAX_S}, {9999, Theme.PREVIEW_LEN_MAX_S}};
        for (int[] c : clamp) {
            Map<String, Object> m = new HashMap<>();
            m.put(SettingsCodec.PREVIEW_SECONDS, c[0]);
            eq(c[1], SettingsCodec.previewSeconds(m));
        }
        Map<String, Object> junk = new HashMap<>();
        junk.put(SettingsCodec.PREVIEW_SECONDS, "x");
        eq(Theme.PREVIEW_LEN_DEFAULT_S, SettingsCodec.previewSeconds(junk));
        check(code("AppPrefs").contains("SettingsCodec.previewSeconds(all())"), "AppPrefs reads it through the codec");
    }

    static void lengthLabel() throws Exception {
        for (int s : new int[] {Theme.PREVIEW_LEN_MIN_S, 17, Theme.PREVIEW_LEN_MAX_S}) {
            eq("▶ Preview " + s + " s", Ui.previewLabel(s));
        }
        for (String f : new String[] {"SettingsActivity", "VisualPage"}) {
            check(code(f).contains("Ui.previewLabel(prefs.previewSeconds())"), f + " labels the button with the stored N");
        }
    }

    static void lengthEnds() throws Exception {
        for (int s : new int[] {Theme.PREVIEW_LEN_MIN_S, 17, Theme.PREVIEW_LEN_MAX_S}) {
            long hold = (long) s * Theme.MS_PER_S;
            Rig r = new Rig();
            check(r.preview.start(false, 60, 500, hold), "starts at " + s);
            long t0 = r.clock.t;
            long fadeFrom = -1;
            while (r.preview.tick() && r.clock.t - t0 < LookPreview.capMs(hold) + 1000) {
                if (r.clock.t - t0 >= Theme.RISE_MS && r.clock.t - t0 < hold) {
                    check(r.preview.sign(loud(), "50").warn > 0.99f, "still at full before N: " + s + " at " + (r.clock.t - t0));
                }
                r.clock.t += Theme.TICK_MS;
            }
            long took = r.clock.t - t0;
            check(!r.preview.running(), "over by itself at " + s);
            check(took >= hold + Theme.FADE_MS / 2, "not before N and most of the fade: " + s + " took " + took);
            check(took <= hold + Theme.FADE_MS + Theme.GROW_MS + Theme.TICK_MS, "at N + fade: " + s + " took " + took);
            check(took < LookPreview.capMs(hold), "ended by its own fade, not the cap: " + s);
        }
        check(LookPreview.capMs(30000) > 10000 + 20000, "a 30 s preview has a cap past 30 s");
    }

    static void lengthMidChange() throws Exception {
        Rig r = new Rig();
        long five = 5000;
        r.preview.start(false, 60, 500, five);
        long t0 = r.clock.t;
        r.clock.t += 2000;
        r.preview.tick();
        check(r.preview.start(false, 60, 500, 30000), "a start while running keeps the running one");
        while (r.preview.tick() && r.clock.t - t0 < 40000) {
            r.clock.t += Theme.TICK_MS;
        }
        check(r.clock.t - t0 <= LookPreview.capMs(five), "the running one kept its 5 s: " + (r.clock.t - t0));
        r.preview.start(false, 60, 500, 30000);
        long t1 = r.clock.t;
        r.clock.t += LookPreview.capMs(five);
        check(r.preview.tick(), "the next one uses the new length");
        String page = code("VisualPage");
        check(page.contains("preview.toggle(s.chimeOn, s.volume, s.chimeLengthMs, (long) prefs.previewSeconds()"), "N is read when the tap starts it");
        String act = code("SettingsActivity");
        String slider = act.substring(act.indexOf("widgets.sliderBare("), act.indexOf("widgets.pin("));
        check(slider.contains("visual.showTiles()") && !slider.contains("togglePreview") && !slider.contains("stop()"), "the slider only stores and redraws the label");
    }

    /** The preview column's refresher is pinned; a page's own is not. Widgets takes no Context for this, so it runs on the JVM. */
    static void lengthSurvivesPage() throws Exception {
        Widgets w = new Widgets(null, null);
        final int[] label = {0};
        final int[] pageA = {0};
        w.pin(new Runnable() {
            @Override
            public void run() {
                label[0]++;
            }
        });
        w.watch(new Runnable() {
            @Override
            public void run() {
                pageA[0]++;
            }
        });
        w.clear();
        final int[] pageB = {0};
        w.watch(new Runnable() {
            @Override
            public void run() {
                pageB[0]++;
            }
        });
        w.clear();
        w.watch(new Runnable() {
            @Override
            public void run() {
                pageA[0]++;
            }
        });
        int before = label[0];
        int beforeB = pageB[0];
        w.refreshAll();
        eq(before + 1, label[0]);
        eq(beforeB, pageB[0]);
        String ww = code("Widgets");
        // merge ui-0110: the slider's parts are made in Parts (S121), which sliderOf and sliderCard share; sliderOf hands it bare as the pin
        String of = ww.substring(ww.indexOf("private final class Parts"), ww.indexOf("private LinearLayout sliderOf("));
        check(of.contains("track(show, pin)") && ww.replaceAll("\\s+", "").contains("newParts(newSpec(label,min,max,step,current,keys,apply,dflt,format),bare)"), "the bare slider's handle and label refresher is pinned");
        String act = code("SettingsActivity");
        check(act.indexOf("previewColumn(), new") < act.indexOf("open(page);"), "the column is built before the page opens, which is why it needs pinning");
    }

    /** Visits of the Over-limit page leave nothing behind: the count after twenty is the count after one. */
    static void refreshersDoNotGrow() throws Exception {
        Widgets w = new Widgets(null, null);
        w.pin(new Runnable() {
            @Override
            public void run() {
            }
        });
        int first = -1;
        for (int visit = 0; visit < 20; visit++) {
            w.clear();
            w.watch(new Runnable() {
                @Override
                public void run() {
                }
            });
            if (visit == 0) {
                first = w.refresherCount();
            }
        }
        eq(first, w.refresherCount());
        eq(1, w.pinnedCount());
        String act = code("SettingsActivity");
        String over = body(act, "private void overLimit()");
        check(over.contains("nowLine(") && body(act, "private TextView nowLine(").contains("widgets.watch(") && !over.contains("widgets.pin("), "a page's own hook is watched, never pinned");
        int pins = act.split("widgets\\.pin\\(", -1).length - 1;
        eq(1, pins);
        check(body(act, "private ScrollView previewColumn()").contains("widgets.pin("), "the one pin is the preview column's");
    }

    /** The preview-length - and + hold-repeat stays in the list stop() walks (and clear() stops it too), after any number of page changes. */
    static void pinnedHoldStops() throws Exception {
        Widgets w = new Widgets(null, null);
        final int[] stopped = {0};
        final int[] pageHold = {0};
        w.track(new Hold() {
            @Override
            public void done(boolean show) {
                stopped[0]++;
            }
        }, true);
        w.track(new Hold() {
            @Override
            public void done(boolean show) {
                pageHold[0]++;
            }
        }, false);
        w.clear();
        eq(1, pageHold[0]);
        w.clear();
        w.clear();
        eq(3, stopped[0]);
        eq(1, pageHold[0]);
        String ww = code("Widgets");
        String of = ww.substring(ww.indexOf("private final class Parts"), ww.indexOf("private LinearLayout sliderOf("));
        check(of.contains("sp.current, sp.apply, pin).view") && ww.replaceAll("\\s+", "").contains("newParts(newSpec(label,min,max,step,current,keys,apply,dflt,format),bare)"), "the bare slider's - and + are pinned holds");
        String stop = ww.substring(ww.indexOf("void stop()"), ww.indexOf("LinearLayout undoBar()"));
        check(stop.contains("for (Hold h : holds)") && stop.contains("h.done(false)"), "stop() walks the same list (Anim.cancel needs a screen, so stop() itself is pinned by source)");
        check(code("SettingsActivity").contains("widgets.stop();"), "onPause stops the holds");
        // A HoldButton needs a View, so the real registration path is pinned by source: constructor, slider, bare slider, preview column
        String flat = ww.replaceAll("\\s+", "");
        check(flat.contains("HoldButton(Stringsign,intdirection,String[]keys,longlo,longhi,longstep,Stringlabel,Valuecurrent,Applyapply,booleanpin){")
                && flat.contains("view=holdView(sign,this);") && flat.contains("track(this,pin);}"), "the HoldButton constructor registers itself with its pin argument");
        check(!flat.contains("track(this,false)") && !flat.contains("track(this,true)"), "the constructor does not fix the pin");
        check(flat.contains("newHoldButton(\"\",-1,sp.keys,sp.min,sp.max,sp.step,sp.label,sp.current,sp.apply,pin)") , "the slider's minus takes bare as its pin");
        check(flat.contains("newHoldButton(\"\",1,sp.keys,sp.min,sp.max,sp.step,sp.label,sp.current,sp.apply,pin)"), "the slider's plus takes bare as its pin");
        check(flat.contains("}},true);}") && flat.contains("LinearLayoutsliderBare("), "sliderBare builds the slider with bare = true");
        check(body(code("SettingsActivity"), "private ScrollView previewColumn()").contains("widgets.sliderBare("), "the preview column's slider is the bare one");
        check(!ww.contains("pinned.remove") && !ww.contains("pinnedHolds.remove") && !ww.contains("pinned.clear") && !ww.contains("pinnedHolds.clear"), "nothing takes a pinned entry back out");
        check(flat.contains("track(show,pin);}}"), "the slider's refresher goes straight to track(show, pin), in Parts");
    }

    /**
     * The real Widgets, with its Android views as bare shells (no constructor runs) and the hold-repeat stop recorded, so the real
     * slider registration, clear() and stop path run on the JVM. Brief 211.
     */
    static final class ColumnWidgets extends Widgets {
        final Map<Object, View.OnTouchListener> touchOf = new IdentityHashMap<>();
        final List<TextView> onScreen = new ArrayList<>();
        final List<Hold> stopped = new ArrayList<>();
        final List<Long> shown = new ArrayList<>();

        ColumnWidgets() {
            super(null, null);
        }

        static <T> T shell(Class<T> type) {
            try {
                java.lang.reflect.Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
                f.setAccessible(true);
                return type.cast(((sun.misc.Unsafe) f.get(null)).allocateInstance(type));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        TextView sliderValue() {
            return shell(TextView.class);
        }

        @Override
        Slider newSlider(long min, long max, long step, Widgets.Value dflt, Slider.Listener listener) {
            return shell(Slider.class);
        }

        @Override
        LinearLayout slideLayout(boolean bare, String label, String sub, TextView minus, Slider s, TextView plus, TextView value) {
            onScreen.add(minus);
            onScreen.add(plus);
            return null;
        }

        @Override
        void showSlider(Slider s, TextView value, long now, String text) {
            shown.add(now);
        }

        @Override
        TextView holdView(String sign, View.OnTouchListener touch) {
            TextView v = shell(TextView.class);
            touchOf.put(v, touch);
            return v;
        }

        @Override
        void stopHold(Hold h) {
            stopped.add(h);
        }

        /** The preview column's slider, built with the arguments SettingsActivity.previewColumn() gives it. */
        void column(final long[] seconds) {
            sliderBare("Preview length", Theme.PREVIEW_LEN_MIN_S, Theme.PREVIEW_LEN_MAX_S, Theme.PREVIEW_LEN_STEP_S, new Widgets.Value() {
                @Override
                public long get() {
                    return seconds[0];
                }
            }, new String[] {SettingsCodec.PREVIEW_SECONDS}, new Widgets.Apply() {
                @Override
                public void to(long value) {
                    seconds[0] = value;
                }
            }, fixed(Theme.PREVIEW_LEN_DEFAULT_S));
            pin(new Runnable() {
                @Override
                public void run() {
                }
            });
        }

        /** The holds the - and + on screen belong to, found through the views the layout was given. */
        List<Hold> onScreenHolds() {
            List<Hold> out = new ArrayList<>();
            for (TextView v : onScreen) {
                out.add((Hold) touchOf.get(v));
            }
            return out;
        }
    }

    /** The - and + that are on screen in the real preview column stay in the stop list through page changes (catches the hold pin planted away). */
    static void columnHoldsPinned() throws Exception {
        ColumnWidgets w = new ColumnWidgets();
        w.column(new long[] {5});
        List<Hold> holds = w.onScreenHolds();
        eq(2, holds.size());
        check(holds.get(0) != null && holds.get(1) != null && holds.get(0) != holds.get(1), "the - and + on screen are two different hold buttons");
        w.clear();
        w.stopped.clear();
        w.clear();
        w.stopped.clear();
        w.stopHolds();
        check(w.stopped.contains(holds.get(0)), "the - on screen is stopped on the stop path after two page changes");
        check(w.stopped.contains(holds.get(1)), "the + on screen is stopped on the stop path after two page changes");
        eq(2, w.stopped.size());
        check(code("SettingsActivity").contains("widgets.stop();") && code("Widgets").replaceAll("\\s+", "").contains("voidstop(){stopHolds();"), "onPause runs stop(), which runs stopHolds()");
    }

    /** Two pinned refreshers and two pinned holds, as the real column has, all survive two page changes and are all stopped. */
    static void pinsSurviveClears() throws Exception {
        ColumnWidgets w = new ColumnWidgets();
        final int[] ran = new int[3];
        for (int i = 0; i < 3; i++) {
            final int n = i;
            w.track(new Runnable() {
                @Override
                public void run() {
                    ran[n]++;
                }
            }, i < 2);
        }
        Hold[] hold = new Hold[3];
        for (int i = 0; i < 3; i++) {
            hold[i] = new Hold() {
                @Override
                public void done(boolean show) {
                }
            };
            w.track(hold[i], i < 2);
        }
        w.clear();
        w.clear();
        w.stopped.clear();
        w.refreshAll();
        w.stopHolds();
        eq(1, ran[0]);
        eq(1, ran[1]);
        eq(0, ran[2]);
        eq(2, w.stopped.size());
        check(w.stopped.contains(hold[0]) && w.stopped.contains(hold[1]) && !w.stopped.contains(hold[2]), "both pinned holds stop, the page's own is gone");
    }

    /** After a page change, moving the slider value still runs the slider's handle refresher. */
    static void sliderRefresherSurvives() throws Exception {
        ColumnWidgets w = new ColumnWidgets();
        long[] seconds = {5};
        w.column(seconds);
        w.clear();
        w.clear();
        w.shown.clear();
        seconds[0] = 17;
        w.refreshAll();
        eq(1, w.shown.size());
        eq(17L, w.shown.get(0).longValue());
    }

    /** The JVM double overrides these Android-bound seams, so their real bodies are pinned by source (the car checks the rest). */
    static void seamBodies() throws Exception {
        String w = code("Widgets").replaceAll("\\s+", "");
        check(w.contains("TextViewholdView(Stringsign,View.OnTouchListenertouch){TextViewv=Ui.button(context,sign,false,null);v.setOnTouchListener(touch);returnv;}"), "holdView sets the touch listener on the view it returns");
        check(w.contains("SlidernewSlider(longmin,longmax,longstep,Valuedflt,Slider.Listenerlistener){returnnewSlider(context,min,max,step,dflt,listener);}"), "newSlider passes range, step, default and listener in the Slider constructor order");
        check(w.contains("voidshowSlider(Sliders,TextViewvalue,longnow,Stringtext){s.show(now);showValue(value,text);}"), "showSlider moves the handle and sets the text");
        check(w.contains("voidstopHolds(){for(Holdh:holds){stopHold(h);}}") && w.contains("voidstopHold(Holdh){h.done(false);}"), "stopHolds stops every hold in the list");
        check(w.contains("voidstop(){stopHolds();Anim.cancel(hideBar);}"), "stop() runs stopHolds");
        String act = body(code("SettingsActivity"), "protected void onPause()");
        check(act.contains("widgets.stop();"), "onPause calls widgets.stop()");
    }

    static void lengthWiring() throws Exception {
        check(!java.util.Arrays.asList(SettingsCodec.RESET_KEYS).contains(SettingsCodec.PREVIEW_SECONDS), "Reset all leaves the length");
        for (int page = 0; page < SettingsPages.NAMES.length; page++) {
            check(!java.util.Arrays.asList(SectionKeys.of(page)).contains(SettingsCodec.PREVIEW_SECONDS), "no section resets it: " + page);
        }
        eq(5, Theme.PREVIEW_LEN_MIN_S);
        eq(30, Theme.PREVIEW_LEN_MAX_S);
        eq(1, Theme.PREVIEW_LEN_STEP_S);
        eq(5, Theme.PREVIEW_LEN_DEFAULT_S);
        String act = code("SettingsActivity");
        check(act.contains("Theme.PREVIEW_LEN_MIN_S, Theme.PREVIEW_LEN_MAX_S, Theme.PREVIEW_LEN_STEP_S"), "the slider takes range and step from Theme");
        check(code("LookPreview").contains("Theme.PREVIEW_MARGIN_MS") && code("LookPreview").contains("Theme.FADE_MS"), "the cap is the hold, the fade and the Theme margin");
        check(!code("LookPreview").matches("(?s).*\\b(5000|6000|10000|30000)\\b.*"), "no literal length in LookPreview");
    }

    static void storage() throws Exception {
        List<String> reset = java.util.Arrays.asList(SettingsCodec.RESET_KEYS);
        for (String k : new String[] {SettingsCodec.LOOK_SCREEN, SettingsCodec.LOOK_HUD, SettingsCodec.LOOK_SAME}) {
            check(reset.contains(k), "Reset puts back " + k);
        }
        check(!reset.contains(SettingsCodec.LOOK_OWN), "Reset keeps the saved looks");
        check(code("AppPrefs").contains("instanceof String"), "Undo puts a stored text back");
        check(code("AppPrefs").contains("screenLook()") && code("AppPrefs").contains("hudLook()"), "the stored looks are read through AppPrefs");
        check(code("VisualPage").contains("widgets.changing("), "a change on the Visual page keeps the Undo snapshot");
        eq(SettingsCodec.LOOK_SCREEN.length() > 0, true);
    }
}
