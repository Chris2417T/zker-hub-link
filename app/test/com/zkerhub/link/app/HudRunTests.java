package com.zkerhub.link.app;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Plain-JVM tests for the Preview on the real HUD (DECISIONS S144, S144a, S144b, S144c; refuter-186 J rows). {@link HudRun} runs
 * against a fake window side; what needs a window (HudWindow, HudStage, the Settings row) is pinned by reading the source.
 */
public final class HudRunTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    /** The window side, recording what it was asked. */
    private static final class Fake implements HudRun.Stage {
        final List<String> log = new ArrayList<>();
        boolean window = true;
        boolean stillPlaying = true;
        String rest = "80";

        @Override
        public boolean begin(boolean driving, SignState first) {
            log.add("begin " + driving);
            return window;
        }

        @Override
        public boolean playing() {
            return stillPlaying;
        }

        @Override
        public void play(SignState sign) {
            log.add("play " + sign.text);
        }

        @Override
        public void end() {
            log.add("end");
        }

        @Override
        public void restore() {
            log.add("restore");
        }

        @Override
        public void forget() {
            log.add("forget");
        }

        @Override
        public String restText() {
            return rest;
        }

        long count(String what) {
            return log.stream().filter(x -> x.startsWith(what)).count();
        }
    }

    private static SignState sign(String text) {
        return new SignState(text, 0.5f, 0, false, false);
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("S144 rows 20-22, 36, 39, 40: the HUD part plays only with the switch on, a HUD, the sign on, nothing hidden, snoozed or off, no caution", HudRunTests::wanted);
        run("S144 rows 1, 3, 12, 26, 33: it joins once, plays every frame, and ends once", HudRunTests::playsAndEnds);
        run("S144 rows 28, 29: leaving the page ends it at once", HudRunTests::leaving);
        run("S144b O6, rows 42, 43: the switch on mid-preview joins; off mid-preview ends; tiles go on", HudRunTests::switchMid);
        run("S144c row 8: a lingering window that closes mid-run (no drive) is replaced by the Preview's own and play goes on; no window to be had ends the HUD part until the Preview stops (row 71)", HudRunTests::reopensRow8);
        run("S144c rows 9, 10, 17: a drive starting or stopping, or a real warning, ends the Preview on the HUD with no reopen", HudRunTests::endsNoReopen);
        run("S144c rows 6, 7: a page window the Preview replaced comes back in the same call at every end, never at a drive end or a reopen; the drag and the stored changes reach the Preview's window", HudRunTests::pageWindow);
        run("S144f: when the Preview ends only the open page restores its window; the Layout page's linger ends when another page's window or the Preview's takes the HUD", HudRunTests::openPageRestores);
        run("S144f: a drive that ends the Preview clears the replaced flag, at every such end, and never at an end with no drive", HudRunTests::driveClears);
        run("S144 row 8: the Preview never plays on a page's lingering window, only on the drive's or its own", HudRunTests::lingering);
        run("S144c amber: the HUD part steps aside and returns at the current phase when the caution is gone", HudRunTests::amber);
        run("S144b O1, S144e, row 25: the number is the real limit while the car moves, the made-up one otherwise", HudRunTests::text);
        run("S144 no window to play on (driving, none up): nothing plays, nothing ends", HudRunTests::noWindow);
        run("S144a rows 40, 44, 45, 46: stored switch is Off by default, round-trips, Reset all sets it Off, no section owns it", HudRunTests::stored);
        run("S144 rows 4, 5, 13-16, 66: the window side (HudWindow, HudStage) by source pins", HudRunTests::windowPins);
        run("S144 rows 14, 15, 69, 70: the engine and the rail never see the Preview; no loop, timer or flag of its own", HudRunTests::notInEngine);
        run("S144a rows 36, 37, 42, 48, S144c: the switch row, its place, its hiding, and its pin through a page change", HudRunTests::row);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " HUD preview cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   hudrun " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL hudrun " + name + ": " + t);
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

    static void wanted() {
        check(HudRun.wanted(true, true, true, false, false, false), "all clear");
        check(!HudRun.wanted(false, true, true, false, false, false), "switch off: tiles only");
        check(!HudRun.wanted(true, false, true, false, false, false), "no HUD display");
        check(!HudRun.wanted(true, true, false, false, false, false), "HUD sign off, border-only included");
        check(!HudRun.wanted(true, true, true, true, false, false), "Hide everything");
        check(!HudRun.wanted(true, true, true, false, true, false), "snooze or Visual off");
        check(!HudRun.wanted(true, true, true, false, false, true), "a real caution");
    }

    static void playsAndEnds() {
        Fake f = new Fake();
        HudRun r = new HudRun(f);
        r.sync(true, true, false, sign("60"));
        r.sync(true, true, false, sign("60"));
        r.sync(true, true, false, sign("60"));
        eq(1L, f.count("begin"));
        eq(3L, f.count("play"));
        check(r.active(), "active while it runs");
        r.sync(true, false, false, null);
        eq(1L, f.count("end"));
        check(!r.active(), "not active after");
        r.sync(true, false, false, null);
        eq(1L, f.count("end"));
        eq(3L, f.count("play"));
    }

    static void leaving() {
        Fake f = new Fake();
        HudRun r = new HudRun(f);
        r.sync(true, true, false, sign("60"));
        r.sync(false, false, false, null);
        eq(1L, f.count("end"));
        r.sync(false, false, false, null);
        eq(1L, f.count("end"));
    }

    static void switchMid() {
        Fake f = new Fake();
        HudRun r = new HudRun(f);
        r.sync(false, true, false, sign("60"));
        eq(0L, f.count("begin"));
        r.sync(true, true, false, sign("60"));
        eq(1L, f.count("begin"));
        eq(1L, f.count("play"));
        r.sync(false, true, false, sign("60"));
        eq(1L, f.count("end"));
        r.sync(true, true, false, sign("60"));
        eq(2L, f.count("begin"));
    }

    static void reopensRow8() {
        Fake f = new Fake();
        HudRun r = new HudRun(f);
        r.sync(true, true, false, sign("60"));
        f.stillPlaying = false;
        r.sync(true, true, false, sign("60"));
        eq(1L, f.count("end"));
        eq(2L, f.count("begin"));
        eq(2L, f.count("play"));
        check(r.active(), "still active on the new window");
        eq(0L, f.count("restore"));
        f.stillPlaying = true;
        r.sync(true, true, false, sign("60"));
        eq(2L, f.count("begin"));
        eq(3L, f.count("play"));
        // no window can be had: the HUD part gives up, and starts afresh with the next Preview
        f.stillPlaying = false;
        f.window = false;
        r.sync(true, true, false, sign("60"));
        long plays = f.count("play");
        check(!r.active(), "not active once no window can be had");
        r.sync(true, true, false, sign("60"));
        eq(plays, f.count("play"));
        eq(3L, f.count("begin"));
        r.sync(true, false, false, null);
        f.window = true;
        f.stillPlaying = true;
        r.sync(true, true, false, sign("60"));
        eq(4L, f.count("begin"));
    }

    static void endsNoReopen() {
        Fake f = new Fake();
        HudRun r = new HudRun(f);
        r.sync(true, true, true, sign("80"));
        f.stillPlaying = false;
        r.sync(true, true, true, sign("80"));
        eq(1L, f.count("begin"));
        eq(1L, f.count("end"));
        eq(0L, f.count("restore"));
        check(!r.active(), "not active");
        // a real warning or caution makes it not wanted: it ends at once, no reopen
        Fake g = new Fake();
        HudRun s = new HudRun(g);
        s.sync(true, true, false, sign("60"));
        s.sync(false, true, false, sign("60"));
        eq(1L, g.count("end"));
        eq(1L, g.count("begin"));
        // the drive starting ends the Preview with the drive running: no restore of a page window over the drive
        Fake h = new Fake();
        HudRun t = new HudRun(h);
        t.sync(true, true, false, sign("60"));
        t.sync(true, false, true, null);
        eq(1L, h.count("end"));
        eq(0L, h.count("restore"));
    }

    static void pageWindow() throws Exception {
        Fake f = new Fake();
        HudRun r = new HudRun(f);
        r.sync(true, true, false, sign("60"));
        r.sync(true, true, false, sign("60"));
        eq(0L, f.count("restore"));
        // every end with no drive restores the page window once, after the Preview's own window is gone, in the same call
        for (boolean[] end : new boolean[][] {{true, false}, {false, true}, {false, false}}) {
            Fake e = new Fake();
            HudRun x = new HudRun(e);
            x.sync(true, true, false, sign("60"));
            x.sync(end[0], end[1], false, end[1] ? sign("60") : null);
            eq(1L, e.count("end"));
            eq(1L, e.count("restore"));
            check(e.log.indexOf("restore") > e.log.indexOf("end"), "restore follows end");
            x.sync(false, false, false, null);
            eq(1L, e.count("restore"));
        }
        SourcePins p = pins();
        p.same("HudWindow", "static void freedNow()", "{ if (freedLayout != null) { freedLayout.run(); } else if (freed != null) { freed.run(); } }");
        p.same("HudStage", "public void restore()", "{ if (replaced) { replaced = false; HudWindow.freedNow(); } }");
        // a page window never reopens over the Preview's own: from a stored change or a refresh, the HUD page and the Layout page both stand aside
        p.same("HudWindow", "static boolean previewing()", "{ return current != null && current.open && current.run; }");
        check(p.body("HudPage", "private void openPreview()", 1).startsWith("{if(HudWindow.previewing()){return;}"), "the HUD page opens no window over the Preview");
        check(p.flat("LayoutPage").contains("if(!preview.isOpen()&&!HudWindow.previewing()){"), "the Layout page opens no window over the Preview");
        // row 7: the drag reaches whichever window is open that is not a page preview, the Preview's own included
        p.same("HudWindow", "static void layout(int[] area, int[] stored, int x, int y, int size)", """
                {
                    if (current != null && !current.preview) {
                        current.area(area, stored);
                        current.placeAt(x, y, size, HudModes.Move.NONE);
                    }
                }""");
        p.same("HudWindow", "static void adjust(int[] area, int[] stored)", """
                {
                    if (current != null && !current.preview) {
                        current.area(area, stored);
                    }
                }""");
        // the drive builds its window as the drive kind, never the Preview's (rows 12, S117a 11, S129 H3)
        p.times("DriveService", "hud = new HudWindow(this, false);", 1);
        p.times("DriveService", "new HudWindow(", 1);
    }

    static void openPageRestores() throws Exception {
        // the two pages' callbacks as HudWindow holds them: the Preview's end runs one of them, never both
        final List<String> ran = new ArrayList<>();
        Runnable hudPage = () -> ran.add("hud");
        Runnable layoutPage = () -> ran.add("layout");
        try {
            // not driving, Layout page then HUD page, Preview started and ended inside the 4 s linger: the linger ended when the HUD page's
            // window took the HUD, so only the HUD page's callback is left and its window is the one that comes back
            HudWindow.onFreed(hudPage);
            HudWindow.onFreedLayout(null);
            HudWindow.freedNow();
            eq(Arrays.asList("hud"), ran);
            // the Layout page open with the HUD page's border still lingering: the open page restores, and it is the only one
            ran.clear();
            HudWindow.onFreedLayout(layoutPage);
            HudWindow.freedNow();
            eq(Arrays.asList("layout"), ran);
            ran.clear();
            HudWindow.onFreed(null);
            HudWindow.freedNow();
            eq(Arrays.asList("layout"), ran);
            ran.clear();
            HudWindow.onFreedLayout(null);
            HudWindow.freedNow();
            eq(0, ran.size());
        } finally {
            HudWindow.onFreed(null);
            HudWindow.onFreedLayout(null);
        }
        // HF1: the Layout page lets go of the HUD in the same call as it is left, so there is no linger for another window to end (S144f)
        SourcePins p = pins();
        check(p.body("HudWindow", "void openAt(int x, int y, int size)", 1).startsWith(
                "{if(open){placeAt(x,y,size,HudModes.Move.NONE);return;}if(current!=null&&current!=this){current.close();}current=this;"),
                "the window that opens closes the one before it, and never on a move of an open window");
        p.same("LayoutPage", "private void letGo()", """
                {
                    HudWindow.hold(false);
                    HudWindow.onFreedLayout(null);
                    preview.close();
                }""");
        p.same("LayoutPage", "void hide()", """
                {
                    if (!shown) {
                        return;
                    }
                    shown = false;
                    model.close();
                    pad.release();
                    leaveFeed();
                    letGo();
                }""");
        p.same("LayoutPage", "private void takeOver()", "{ if (shown) { syncPreview(); } }");
        p.times("LayoutPage", "letGo();", 2);
        p.times("LayoutPage", "Anim.after(", 0);
    }

    static void driveClears() throws Exception {
        // the drive starts mid-Preview: the Preview ends with the drive running
        Fake f = new Fake();
        HudRun r = new HudRun(f);
        r.sync(true, true, false, sign("60"));
        r.sync(true, false, true, null);
        eq(1L, f.count("end"));
        eq(1L, f.count("forget"));
        eq(0L, f.count("restore"));
        check(f.log.indexOf("forget") > f.log.indexOf("end"), "forget follows end");
        r.sync(true, false, true, null);
        eq(1L, f.count("forget"));
        // a real warning while driving, and the page left while driving
        for (boolean[] end : new boolean[][] {{false, true}, {false, false}}) {
            Fake e = new Fake();
            HudRun x = new HudRun(e);
            x.sync(true, true, false, sign("60"));
            x.sync(end[0], end[1], true, end[1] ? sign("60") : null);
            eq(1L, e.count("forget"));
            eq(0L, e.count("restore"));
        }
        // the drive's window took the HUD from the Preview's own (rows 9, 10): no reopen, and the flag is cleared
        Fake g = new Fake();
        HudRun s = new HudRun(g);
        s.sync(true, true, false, sign("60"));
        g.stillPlaying = false;
        s.sync(true, true, true, sign("80"));
        eq(1L, g.count("begin"));
        eq(1L, g.count("end"));
        eq(1L, g.count("forget"));
        eq(0L, g.count("restore"));
        // no drive: every end restores and none forgets, a row 8 reopen included
        Fake h = new Fake();
        HudRun t = new HudRun(h);
        t.sync(true, true, false, sign("60"));
        h.stillPlaying = false;
        t.sync(true, true, false, sign("60"));
        h.stillPlaying = true;
        t.sync(true, false, false, null);
        eq(0L, h.count("forget"));
        eq(1L, h.count("restore"));
        SourcePins p = pins();
        p.same("HudStage", "public void forget()", "{ replaced = false; }");
        p.times("HudStage", "replaced=false;", 2);
        p.times("HudRun", "stage.forget();", 2);
        // the page left while a drive runs is such an end too: it tells the run that a drive runs
        p.times("VisualPage", "hudRun.sync(false,false,DriveService.running(),null);", 1);
        p.times("VisualPage", "hudRun.sync(", 2);
    }

    static void lingering() throws Exception {
        SourcePins p = pins();
        p.same("HudWindow", "static boolean driveUp()", "{ return current != null && current.open && !current.preview && !current.run; }");
        String begin = p.body("HudStage", "public boolean begin(boolean driving, SignState first)", 1);
        check(begin.startsWith("{if(HudWindow.driveUp()){HudWindow.play(first);returntrue;}"), "it plays on the drive's window only");
        check(!begin.contains("if(HudWindow.up())"), "a page's window is never the one it plays on");
        check(begin.contains("newHudWindow(context,false,true)"), "otherwise it makes its own run window, with no outline and no guides of a page");
    }

    static void amber() {
        Fake f = new Fake();
        HudRun r = new HudRun(f);
        r.sync(true, true, true, sign("80"));
        r.sync(false, true, true, sign("80"));
        eq(1L, f.count("end"));
        r.sync(true, true, true, sign("80"));
        eq(2L, f.count("begin"));
    }

    static void text() {
        Fake f = new Fake();
        HudRun r = new HudRun(f);
        eq("80", r.text(true));
        eq(Theme.HUD_PREVIEW_TEXT, r.text(false));
        f.rest = "-";
        eq("-", r.text(true));
    }

    static void noWindow() {
        Fake f = new Fake();
        f.window = false;
        HudRun r = new HudRun(f);
        r.sync(true, true, true, sign("80"));
        r.sync(true, true, true, sign("80"));
        eq(1L, f.count("begin"));
        eq(0L, f.count("play"));
        r.sync(true, false, true, null);
        eq(0L, f.count("end"));
    }

    static void stored() throws Exception {
        Map<String, Object> m = new HashMap<>();
        check(!SettingsCodec.hudPreview(m), "fresh install is Off");
        m.put(SettingsCodec.HUD_PREVIEW, true);
        check(SettingsCodec.hudPreview(m), "On is kept");
        m.put(SettingsCodec.HUD_PREVIEW, "yes");
        check(!SettingsCodec.hudPreview(m), "a wrong stored type gives Off");
        check(Arrays.asList(SettingsCodec.RESET_KEYS).contains(SettingsCodec.HUD_PREVIEW), "Reset all puts it Off");
        check(!SettingsCodec.isLong(SettingsCodec.HUD_PREVIEW), "a bool key");
        for (int page = 0; page < SettingsPages.NAMES.length; page++) {
            check(!Arrays.asList(SectionKeys.of(page)).contains(SettingsCodec.HUD_PREVIEW), "no section resets it: " + page);
        }
    }

    private static SourcePins pins() {
        return new SourcePins(probeDir);
    }

    static void windowPins() throws Exception {
        SourcePins p = pins();
        p.same("HudWindow", "public void show(RailState state, SignState next)", """
                {
                    rest = state.hudSign();
                    parked = state.signHidden;
                    if (played != null && (state.warn > 0 || state.caution > 0)) {
                        played = null;
                    }
                    if (view != null) {
                        view.signShown(drawn());
                    }
                    take(played != null ? played : rest);
                }""");
        p.same("HudWindow", "static boolean up()", "{ return current != null && current.open; }");
        p.same("HudWindow", "static boolean playing()", "{ return played != null && up(); }");
        p.same("HudWindow", "static String restText()", "{ return current == null ? \"\" : current.rest.text; }");
        p.same("HudWindow", "static void play(SignState next)", """
                {
                    if (current == null) {
                        return;
                    }
                    played = next;
                    if (current.view != null) {
                        current.view.signShown(current.drawn());
                    }
                    current.take(next);
                }""");
        p.same("HudWindow", "static void rest()", """
                {
                    if (played == null) {
                        return;
                    }
                    played = null;
                    if (current != null) {
                        if (current.view != null) {
                            current.view.signShown(current.drawn());
                        }
                        current.take(current.rest);
                    }
                }""");
        p.times("HudWindow", "played=null", 3);
        p.times("HudWindow", "!current.run", 1);
        p.times("HudWindow", "!run&&freed", 2);
        p.same("HudStage", "public boolean begin(boolean driving, SignState first)", """
                {
                    if (HudWindow.driveUp()) {
                        HudWindow.play(first);
                        return true;
                    }
                    if (driving || !android.provider.Settings.canDrawOverlays(context)) {
                        return false;
                    }
                    replaced |= HudWindow.up();
                    HudModeFeed.real().acquire();
                    fed = true;
                    own = new HudWindow(context, false, true);
                    own.preset(first);
                    int[] box = prefs.hudBox(HudModes.shared().shown());
                    own.area(prefs.hudArea(), prefs.hudInsets());
                    own.openAt(box[0], box[1], prefs.hudSize());
                    HudWindow.play(first);
                    return true;
                }""");
        p.same("HudStage", "public void end()", """
                {
                    HudWindow.rest();
                    if (own != null) {
                        own.close();
                        own = null;
                    }
                    if (fed) {
                        HudModeFeed.real().release();
                        fed = false;
                    }
                }""");
        p.times("HudStage", "HudModeFeed.real().acquire()", 1);
        p.times("HudStage", "HudModeFeed.real().release()", 1);
        p.times("HudStage", "new HudWindow(", 1);
        p.same("HudStage", "public boolean playing()", "{ return HudWindow.playing(); }");
        p.same("HudWindow", "void preset(SignState first)", "{ sign = first; }");
        p.times("HudWindow", "this.run = run; displays = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE); sign = preview ? new SignState(Theme.HUD_PREVIEW_TEXT, 0, 0, false, false) : new RailState().sign(); rest = sign; }", 1);
        p.same("AppPrefs", "boolean hudPreview()", "{ return SettingsCodec.hudPreview(all()); }");
    }

    static void notInEngine() throws Exception {
        SourcePins p = pins();
        for (String cls : new String[] {"DriveService", "DriveController", "RailState", "SignFeed", "RailView", "EdgeView"}) {
            String f = p.flat(cls);
            check(!f.contains("HudRun") && !f.contains("HudStage") && !f.contains("HudWindow.play(") && !f.contains("LookPreview"), cls + " never names the Preview");
        }
        p.same("DriveService", "static boolean cautionShown()", "{ return caution; }");
        p.same("DriveService", "static boolean moving()", "{ return moving; }");
        p.times("DriveService", "moving=controller.moving();", 1);
        p.times("DriveService", "moving=false;", 1);
        p.same("HudRun", "String text(boolean moving)", "{ return moving ? stage.restText() : Theme.HUD_PREVIEW_TEXT; }");
        p.times("DriveService", "caution=state.caution>0;", 1);
        p.times("DriveService", "caution=false;", 1);
        for (String cls : new String[] {"HudRun", "HudStage"}) {
            String f = p.flat(cls);
            for (String bad : new String[] {"Anim.Frames", "Anim.after", "Anim.Every", "postDelayed", "Choreographer", "setKeepScreenOn", "WakeLock",
                "android.graphics.Color", "WindowManager.LayoutParams", "Handler"}) {
                check(!f.contains(bad), cls + " has no " + bad);
            }
        }
        check(!p.flat("HudRun").contains("android."), "HudRun is plain Java");
    }

    static void row() throws Exception {
        SourcePins p = pins();
        String act = p.flat("SettingsActivity");
        int slider = act.indexOf("SettingsCodec.PREVIEW_SECONDS}");
        int row = act.indexOf("widgets.toggle(\"AlsoonHUD\"");
        // merge ui-0110: Reset section moved to the top bar (S146), so the column now ends where it is added to the scroll view
        int reset = act.indexOf("column.addView(both);");
        check(slider > 0 && row > slider && reset > row, "the row sits under the length slider and is the last of the column");
        int added = act.indexOf("box.addView(alsoHud,Ui.below(this,-1));");
        check(added > row && added < reset, "the row is added to the column between the slider and the column's end");
        check(act.contains("SettingsCodec.HUD_PREVIEW,newWidgets.Value(){@Overridepubliclongget(){returnprefs.hudPreview()?1:0;}},true);"),
                "it reads the stored switch and is kept through a page change");
        check(act.contains("visual.attach(screenTile,hudTile,preview,alsoHud);"), "the page gets the row to hide");
        p.same("VisualPage", "private void syncHud()", """
                {
                    QuickSession quick = QuickSession.shared();
                    boolean found = hudRun.active() ? hudFound : HudWindow.displayFound(context);
                    hudFound = found;
                    if (hudSwitch != null) {
                        hudSwitch.setVisibility(found ? View.VISIBLE : View.GONE);
                    }
                    boolean driving = DriveService.running();
                    boolean moving = DriveService.moving();
                    boolean wanted = HudRun.wanted(prefs.hudPreview(), found, prefs.hudOn(), quick.hidden(), quick.paused(), DriveService.cautionShown() || DriveService.warningShown());
                    SignState sign = preview.running() ? preview.sign(Looks.hud(stored()), hudRun.text(moving), SettingsCodec.itemOpacity(stored(), SettingsCodec.SIGN_OP_HUD)) : null;
                    hudRun.sync(wanted, preview.running(), driving, sign);
                }""");
        p.times("VisualPage", "syncHud();", 1);
        p.same("VisualPage", "void hide()", """
                {
                    preview.stop();
                    frames.stop();
                    hudRun.sync(false, false, DriveService.running(), null);
                }""");
        check(p.flat("Widgets").contains("if(kept){pinned.add(show);}"), "a kept switch is pinned");
        check(p.flat("VisualPage").contains("elseif(runs&&prefs.hudPreview()&&DriveService.cautionShown()&&saveNote!=null){Ui.say(saveNote,Ui.label(\"Arealcautionisshowing"), "the amber note needs the switch on, a run and a caution");
    }
}
