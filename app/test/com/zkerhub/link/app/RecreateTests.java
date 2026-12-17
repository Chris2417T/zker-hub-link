package com.zkerhub.link.app;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plain-JVM tests for S89a (brief 171): the three activities recreate themselves once on a change of day or night, and the
 * open page and view come back from the saved state. The Android classes are stubs that throw here, so what needs a screen is
 * checked by reading the source and is listed as not run on a screen in the builder report.
 */
public final class RecreateTests {
    private static final String PKG = "com.zkerhub.link.app.";
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("S89a a recreate is asked for once per change of day or night and never on another change", RecreateTests::onceOnly);
        run("S89a a recreated instance starts with a fresh guard, so there is no loop", RecreateTests::noLoop);
        run("S89a the Settings state (page, scroll) round-trips; a missing or damaged state gives page 0 and the top", RecreateTests::settingsState);
        run("S89a the Corrections state (tab, view, selected record) round-trips; a missing or damaged state gives none", RecreateTests::mapState);
        run("S89a each activity recreates on the change, saves its state and reads it back", RecreateTests::activitiesWired);
        run("S89a the saved state carries the real view and selection, is put back after the load, and only a day or night change recreates", RecreateTests::stateWiring);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " recreate cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   recreate " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL recreate " + name + ": " + t);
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

    private static Object invoke(Object target, Class<?> cls, String name, Object... args) throws Exception {
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getName().equals(name) && m.getParameterTypes().length == args.length) {
                m.setAccessible(true);
                return m.invoke(target, args);
            }
        }
        throw new AssertionError("no method " + name + " with " + args.length + " arguments");
    }

    private static Object statics(String name, Object... args) throws Exception {
        return invoke(null, Class.forName(PKG + "Recreate"), name, args);
    }

    private static Object guard() throws Exception {
        java.lang.reflect.Constructor<?> c = Class.forName(PKG + "Recreate").getDeclaredConstructor();
        c.setAccessible(true);
        return c.newInstance();
    }

    private static boolean once(Object guard, boolean nightNow, boolean nightBefore) throws Exception {
        return (Boolean) invoke(guard, guard.getClass(), "once", nightNow, nightBefore);
    }

    private static String bare(String name) throws Exception {
        String s = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/" + name + ".java")), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("\"(?:\\\\.|[^\"\\\\\n])*\"|'(?:\\\\.|[^'\\\\\n])*'|(?s:/\\*.*?\\*/)|//[^\n]*").matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            char first = m.group().charAt(0);
            m.appendReplacement(out, Matcher.quoteReplacement(first == '"' || first == '\'' ? "\"\"" : ""));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static int count(String s, String what) {
        int n = 0;
        for (int at = s.indexOf(what); at >= 0; at = s.indexOf(what, at + 1)) {
            n++;
        }
        return n;
    }

    private static String method(String src, String head) {
        int at = src.indexOf(head);
        check(at >= 0, "no " + head);
        int end = src.indexOf("\n    }\n", at);
        return src.substring(at, end < 0 ? src.length() : end);
    }

    static void onceOnly() throws Exception {
        Object g = guard();
        // Other changes: the day or night is the same, so nothing is asked, however often it is checked
        for (int i = 0; i < 20; i++) {
            check(!once(g, false, false), "day to day asks for a recreate");
            check(!once(g, true, true), "night to night asks for a recreate");
        }
        // The change asks once, and the many calls that follow it before the old screen is gone ask for nothing
        check(once(g, true, false), "day to night asks");
        for (int i = 0; i < 20; i++) {
            check(!once(g, true, false), "a second ask for the same change");
            check(!once(g, false, true), "an ask after the first is spent");
        }
        Object h = guard();
        check(once(h, false, true), "night to day asks");
        check(!once(h, false, true), "night to day asks twice");
    }

    static void noLoop() throws Exception {
        // The recreated instance reads the car's day or night in onCreate, so its first check sees no change
        Object old = guard();
        check(once(old, true, false), "the change is asked for");
        Object fresh = guard();
        check(!once(fresh, true, true), "the new instance asks for another recreate");
        check(!once(fresh, true, true), "the new instance asks for another recreate on a later check");
    }

    static void settingsState() throws Exception {
        double[] saved = (double[]) statics("settings", 3, 480);
        eq(3, statics("page", saved, 9));
        eq(480, statics("scrollY", saved));
        double[] top = (double[]) statics("settings", 0, 0);
        eq(0, statics("page", top, 9));
        eq(0, statics("scrollY", top));
        // No state, a state of the wrong size, a page that no longer exists, a scroll that is negative
        for (double[] bad : new double[][] {null, new double[0], new double[] {5}, new double[] {1, 2, 3}}) {
            eq(0, statics("page", bad, 9));
            eq(0, statics("scrollY", bad));
        }
        eq(0, statics("page", new double[] {9, 100}, 9));
        eq(0, statics("page", new double[] {-1, 100}, 9));
        eq(8, statics("page", new double[] {8, 100}, 9));
        eq(0, statics("scrollY", new double[] {1, -50}));
        eq(0, statics("page", new double[] {Double.NaN, 100}, 9));
    }

    static void mapState() throws Exception {
        double[] saved = (double[]) statics("map", 2, 1234.5, -987.25, 0.75, 42);
        eq(2, statics("tab", saved, 3));
        eq(Boolean.TRUE, statics("hasView", saved));
        eq(1234.5, statics("centreX", saved));
        eq(-987.25, statics("centreY", saved));
        eq(0.75, statics("scale", saved));
        eq(42, statics("selected", saved));
        // No selection is stored as -1 and comes back as -1
        double[] none = (double[]) statics("map", 0, 10.0, 20.0, 1.5, -1);
        eq(-1, statics("selected", none));
        eq(0, statics("tab", none, 3));
        for (double[] bad : new double[][] {null, new double[0], new double[] {1, 2}, new double[] {0, 1, 2, 3, 4, 5}}) {
            eq(Boolean.FALSE, statics("hasView", bad));
            eq(0, statics("tab", bad, 3));
            eq(-1, statics("selected", bad));
        }
        // A scale that is zero, negative or not a number is no view: the map fits the whole map as before
        eq(Boolean.FALSE, statics("hasView", statics("map", 1, 1.0, 2.0, 0.0, -1)));
        eq(Boolean.FALSE, statics("hasView", statics("map", 1, 1.0, 2.0, -3.0, -1)));
        eq(Boolean.FALSE, statics("hasView", statics("map", 1, 1.0, 2.0, Double.NaN, -1)));
        eq(0, statics("tab", statics("map", 7, 1.0, 2.0, 1.0, -1), 3));
    }

    private static String flat(String s) {
        return s.replaceAll("\s+", " ");
    }

    /** Brief 171a: what the activities save, where they put it back, and which change recreates (refuter 173 plants P2, P3, P4, P8). */
    static void stateWiring() throws Exception {
        String corr = bare("CorrectionsActivity");
        String main = bare("SpeedLimitActivity");
        // P2: the saved scale is the map view's own scale, and the centre and the selected record are saved with it (not constants)
        String saveMap = flat(method(corr, "protected void onSaveInstanceState(Bundle"));
        check(saveMap.contains("MapViewport v = mapView.viewport();"), "Corrections reads the view from the map");
        check(saveMap.contains("Recreate.map(tab, v.centreX(), v.centreY(), v.scale(), selectedRecord)"),
                "Corrections saves the tab, the view's centre and scale, and the selected record");
        check(saveMap.contains("putDoubleArray(STATE,"), "Corrections puts the state in the bundle");
        // P8: the selected record is kept up to date when a stretch is selected or cleared
        String sel = flat(method(corr, "public void selected(Corrections.Stretch s)"));
        check(sel.contains("selectedRecord = s == null ? -1 : s.records[0];"), "selected() records the selected stretch, or -1 for none");
        // P3: after the map has loaded and the screen is assembled, the kept view and selection are put back
        String loaded = flat(method(corr, "private void loaded(OsmLimits m, MapGeometry g)"));
        int assemble = loaded.indexOf("assemble();");
        int putBack = loaded.indexOf("putBack();");
        check(assemble >= 0 && putBack > assemble, "loaded() puts the state back after the screen is assembled");
        check(loaded.indexOf("showTab(tab);") > putBack, "the state is back before the tab is shown");
        String back = flat(method(corr, "private void putBack()"));
        check(back.contains("mapView.viewport().restore(Recreate.centreX(kept), Recreate.centreY(kept), Recreate.scale(kept))"),
                "putBack restores the view's centre and scale");
        check(back.contains("editor.show(") && back.contains("corrections.stretchOf(record)"), "putBack shows the selected stretch again");
        check(back.contains("kept = null;"), "the kept state is used once");
        // P4: on the main screen only a change of day or night recreates; a rail opacity change builds the page in place
        String follow = flat(method(main, "private void followTheme()"));
        int nightBranch = follow.indexOf("if (nightNow != night)");
        int recreateAt = follow.indexOf("recreate();");
        int opacityBranch = follow.indexOf("else if (o.opacity != opacity)");
        check(nightBranch >= 0 && recreateAt > nightBranch && opacityBranch > recreateAt, "recreate sits inside the day or night branch");
        String opacityPart = follow.substring(opacityBranch);
        check(!opacityPart.contains("recreate("), "a rail opacity change recreates the main screen");
        check(opacityPart.contains("applyTheme();") && opacityPart.contains("buildPage();"), "a rail opacity change builds the page in place");
        check(count(follow, "recreate(") == 1, "the main screen has one recreate in followTheme");
        // The main screen saves its scroll position with page 0
        check(flat(method(main, "protected void onSaveInstanceState(Bundle")).contains("Recreate.settings(0, scroll.getScrollY())"),
                "the main screen saves its scroll position");
    }

    static void activitiesWired() throws Exception {
        String settings = bare("SettingsActivity");
        String main = bare("SpeedLimitActivity");
        String corr = bare("CorrectionsActivity");
        // Map redesign M5: the map page no longer recreates (it is tested below); the other two still do
        for (String[] a : new String[][] {{"SettingsActivity", settings}, {"SpeedLimitActivity", main}}) {
            check(a[1].contains("new Recreate()"), a[0] + " holds one guard");
            eq(1, count(a[1], "recreate();"));
            check(a[1].contains(".once("), a[0] + " asks the guard before it recreates");
            check(a[1].contains("protected void onSaveInstanceState(Bundle"), a[0] + " saves its state");
        }
        // Settings: the day/night branch recreates and the in-place rebuild is gone; the page and scroll are read in onCreate
        String changed = method(settings, "private void onStoredChange()");
        check(changed.contains("SettingsPages.rebuilds(") && changed.contains("recreate();"), "a day or night change recreates Settings");
        check(!changed.contains("rebuild(") && !changed.contains("applyTheme("), "no in-place rebuild is left in onStoredChange");
        check(!settings.contains("private void rebuild("), "the old in-place rebuild is gone");
        String create = method(settings, "protected void onCreate(Bundle saved)");
        check(create.indexOf("Recreate.page(") > 0 && create.indexOf("Recreate.page(") < create.indexOf("build()"), "the page is back before the screen is built");
        check(create.contains("Recreate.scrollY("), "the scroll position is read from the saved state");
        String save = method(settings, "protected void onSaveInstanceState(Bundle");
        check(save.contains("Recreate.settings(keptPage,") && save.contains("int keptPage = pendingPage >= 0 ? pendingPage : page;"), "Settings saves its page");
        check(save.contains("scroll.getScrollY()"), "Settings saves the scroll position");
        // The main screen: only a change of day or night recreates; the opacity change still builds in place
        String follow = method(main, "private void followTheme()");
        check(follow.contains(".once(") && follow.contains("recreate();"), "the main screen recreates on a day or night change");
        check(follow.contains("o.opacity != opacity"), "a rail opacity change still builds the page in place");
        check(main.contains("scroll.getScrollY()") && main.contains("Recreate.scrollY("), "the main screen keeps its scroll position");
        // Corrections: the map view and selection are saved and put back after the map has loaded
        // M5: a day or night change on the map page makes no recreate and reads nothing again: it builds the views again from what is loaded
        check(!corr.contains("recreate("), "Corrections recreates");
        check(!corr.contains("new Recreate()"), "Corrections holds a recreate guard");
        String conf = method(corr, "public void onConfigurationChanged(Configuration c)");
        check(conf.contains("retheme();") && !conf.contains("recreate"), "a day or night change goes to retheme()");
        String re = method(corr, "private void retheme()");
        check(re.contains("applyTheme();") && re.indexOf("build();") > re.indexOf("applyTheme();") && re.indexOf("assemble();") > re.indexOf("build();"),
                "retheme sets the colours, then builds the screen and the map page again");
        for (String load : new String[] {"MapFile.load", "loadAsync", "MapGeometry.build", "new MapGeometry", "new OsmLimits", "OsmLimits.load", "loaded(", "new BackgroundPaths", "new Corrections("}) {
            check(!re.contains(load), "retheme reads or builds the map again: " + load);
        }
        check(re.contains("mapView.restoreView(") && re.contains("editor.show(Collections.singletonList(pick), \"\")") && re.contains("editor.restorePending(chosen)"),
                "the view, the pick (by stretch) and the unsaved limit are put back");
        check(re.contains("Corrections.Stretch pick = selectedStretch;"), "the pick is kept as a stretch, not as a record number");
        String saveMap = method(corr, "protected void onSaveInstanceState(Bundle");
        check(saveMap.contains("Recreate.map(") && saveMap.contains("viewport()"), "Corrections saves the tab, the view and the selection");
        check(corr.contains("Recreate.hasView(") && corr.contains("Recreate.selected("), "Corrections puts the view and the selection back");
        // The drive service and the rail and HUD windows are not activities: a recreate never reaches them
        for (String f : new String[] {"DriveService", "RailWindow", "HudWindow", "RailState"}) {
            check(!bare(f).contains("recreate("), f + " recreates");
        }
    }
}
