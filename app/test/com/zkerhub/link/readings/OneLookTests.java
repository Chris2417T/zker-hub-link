package com.zkerhub.link.readings;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * One look (DECISIONS D1, S137, S152): the Car readings screens draw from ReadingsLook, which a test keeps equal to the app's
 * Theme; no colour, size or type face is written anywhere else in the readings part; the readings screens are behind developer
 * mode, follow day and night in place, and keep their capture out of the screen. What needs a screen is checked by reading the
 * source, as the other source pins in this suite do, and is listed as not run on a car in the builder report.
 */
final class OneLookTests {
    private static final String THEME = "com.zkerhub.link.app.Theme";
    private static final String READINGS = "src/com/zkerhub/link/readings";

    /** The shared colours, by name, and the shared sizes: a name missing on either side fails, and the counts are pinned (E3). */
    static final String[] COLOURS = {"pageBg", "surface", "raised", "line", "control", "accent", "onAccent", "stateOk", "pageInk",
        "pageMuted", "warnInk", "buttonBg", "buttonInk"};
    /** Sizes only the readings screens use: pinned by value here, and every other size in the look file must be listed (U6a, F6). */
    static final String[] READINGS_ONLY = {"MONO_SP", "RESULTS_MIN_HEIGHT_DP", "HOME_WIDE_MIN_DP", "HOME_RUN_COLUMN_DP", "HOME_WATCHES_DP", "STEP_TILE_HEIGHT_DP", "CANCEL_GAP_DP",
        "QR_PANEL_MIN_DP"};
    static final int[] READINGS_ONLY_VALUES = {15, 160, 1200, 440, 242, 88, 24, 480};
    static final String[] SIZES = {"SPACE_XS_DP", "SPACE_S_DP", "SPACE_L_DP", "PAGE_PAD_DP", "TEXT_PRIMARY_SP", "TEXT_SECONDARY_SP",
        "TEXT_TITLE_SP", "BUTTON_HEIGHT_DP", "APP_TOUCH_DP", "APP_VISUAL_DP", "APP_CHIP_TEXT_SP", "BUTTON_PAD_DP", "CHOICE_MIN_WIDTH_DP",
        "CONTROL_EDGE_DP", "TARGET_GAP_DP", "RADIUS_M_DP", "WINDOW_WRAP",
        "BARS_LIGHT_FLAGS", "BARS_LIGHT_APPEARANCE", "BARS_CONTROLLER_SDK", "THEME_FOLLOW", "THEME_DARK", "THEME_LIGHT", "NIGHT_MASK",
        "NIGHT_YES", "DISABLED_ALPHA"};
    /** The files that hold ids written as hex numbers, not colours: exempt from the colour rule by exact name (R3; RegenSweep holds the fixed ids of D24; RawCapture and RawForm the fast-list and decode ids of the raw capture). */
    static final List<String> SIGNAL_ID_FILES = Arrays.asList("CarSensors.java", "EcarxReader.java", "VehicleSignals.java", "RegenSweep.java",
            "RawCapture.java", "RawForm.java");
    static final String LOOK_FILE = "ReadingsLook.java";
    /** The readings files that draw (R4): no size written as a number, no type face. */
    static final List<String> UI_FILES = Arrays.asList("FlowRow.java", "MainActivity.java");

    private OneLookTests() {
    }

    private static Object read(Class<?> c, String name) throws Exception {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(null);
    }

    /** What differs between the look file and the theme: a token that is missing on a side, or has another value. Empty means equal. */
    static List<String> differences(Class<?> look, Class<?> theme, String[] names) {
        List<String> out = new ArrayList<>();
        for (String name : names) {
            try {
                Object a = read(look, name);
                Object b = read(theme, name);
                if (!a.equals(b)) {
                    out.add(name + ": look " + a + ", theme " + b);
                }
            } catch (Exception e) {
                out.add(name + ": not on both sides (" + e + ")");
            }
        }
        return out;
    }

    /* two stand-ins to prove the comparison fails when it should */
    static final class FakeLook {
        static final int accent = 0xFF076F97;
        static final int PAGE_PAD_DP = 24;
    }

    static final class FakeTheme {
        static final int accent = 0xFF076F96;
        static final int PAGE_PAD_DP = 24;
        static final int OTHER = 1;
    }

    static final class FakeThemeSame {
        static final int accent = 0xFF076F97;
        static final int PAGE_PAD_DP = 24;
    }

    static void equalToTheme() throws Exception {
        eq(13, COLOURS.length);
        eq(26, SIZES.length);
        Class<?> theme = Class.forName(THEME);
        Method apply = theme.getDeclaredMethod("apply", boolean.class);
        apply.setAccessible(true);
        for (boolean night : new boolean[] {false, true}) {
            apply.invoke(null, night);
            ReadingsLook.apply(night);
            eq(Collections.<String>emptyList(), differences(ReadingsLook.class, theme, COLOURS));
            eq(night, read(theme, "night"));
            eq(night, ReadingsLook.night);
        }
        apply.invoke(null, false);
        eq(Collections.<String>emptyList(), differences(ReadingsLook.class, theme, SIZES));
        eq(8, READINGS_ONLY.length);
        for (int i = 0; i < READINGS_ONLY.length; i++) {
            eq(READINGS_ONLY_VALUES[i], read(ReadingsLook.class, READINGS_ONLY[i]));
        }
        for (Field f : ReadingsLook.class.getDeclaredFields()) {
            String n = f.getName();
            if (f.getType() == int.class && (n.endsWith("_DP") || n.endsWith("_SP"))) {
                check(Arrays.asList(SIZES).contains(n) || Arrays.asList(READINGS_ONLY).contains(n), n + " is in the equality test or pinned");
            }
        }
        // The derived values are compared after apply, not by text: buttonBg is raised, buttonInk the page ink (E4)
        for (boolean night : new boolean[] {false, true}) {
            apply.invoke(null, night);
            ReadingsLook.apply(night);
            eq(read(theme, "raised"), read(theme, "buttonBg"));
            eq(ReadingsLook.raised, ReadingsLook.buttonBg);
        }
        // E1, E2: one bit apart, and E3: a name missing, each fails and names the token
        List<String> bit = differences(FakeLook.class, FakeTheme.class, new String[] {"accent", "PAGE_PAD_DP"});
        eq(1, bit.size());
        check(bit.get(0).startsWith("accent"), "the differing token is named: " + bit);
        check(differences(FakeLook.class, FakeThemeSame.class, new String[] {"accent", "PAGE_PAD_DP"}).isEmpty(), "equal sides pass");
        check(!differences(FakeLook.class, FakeThemeSame.class, new String[] {"accent", "RENAMED"}).isEmpty(), "a missing token fails, it is not skipped");
        check(differences(FakeLook.class, FakeThemeSame.class, new String[] {"RENAMED"}).get(0).startsWith("RENAMED"), "and is named");
        // E5: the units agree because the names agree (a _DP size is dp on both sides, a _SP size is sp)
        for (String s : SIZES) {
            check(s.endsWith("_DP") || s.endsWith("_SP") || s.startsWith("BARS_") || s.startsWith("THEME_") || s.startsWith("NIGHT_") || s.startsWith("WINDOW_")
                    || s.equals("DISABLED_ALPHA"), s + " names its unit");
        }
        // The look file's own text: its colours are the only place the readings part holds them
        apply.invoke(null, false);
    }

    /** The readings part reads the app's stored settings by the same names the app writes them (S152 O11). */
    static void keyNamesPinned() throws Exception {
        Class<?> prefs = Class.forName("com.zkerhub.link.app.AppPrefs");
        Class<?> codec = Class.forName("com.zkerhub.link.app.SettingsCodec");
        eq(read(prefs, "FILE"), ReadingsLook.PREFS_FILE);
        eq(read(prefs, "DEV_MODE"), ReadingsLook.KEY_DEV);
        eq(read(codec, "THEME"), ReadingsLook.KEY_THEME);
        Class<?> theme = Class.forName(THEME);
        // The theme values the look file decodes the stored Theme setting with
        eq(read(theme, "THEME_FOLLOW"), ReadingsLook.THEME_FOLLOW);
        eq(read(theme, "THEME_DARK"), ReadingsLook.THEME_DARK);
        eq(read(theme, "THEME_LIGHT"), ReadingsLook.THEME_LIGHT);
    }

    /* ------------------------------------------------------------------ R: literals */

    static final Pattern COLOUR_WORD = Pattern.compile("\\bColor\\b");
    static final Pattern COLOUR_DECIMAL = Pattern.compile("(?<![\\w.])-\\d{7,10}(?![\\w.])");

    /** What writes a colour in readings code (file name to code, comments stripped) outside the look file and the signal-id files. */
    static List<String> colourIssues(Map<String, String> codeByFile) {
        List<String> issues = new ArrayList<>();
        for (Map.Entry<String, String> e : codeByFile.entrySet()) {
            String name = e.getKey();
            if (name.equals(LOOK_FILE) || SIGNAL_ID_FILES.contains(name)) {
                continue;
            }
            String c = e.getValue();
            if (ProbeTests.APP_COLOUR.matcher(c).find() || COLOUR_WORD.matcher(c).find() || COLOUR_DECIMAL.matcher(c).find()) {
                issues.add(name + " writes a colour outside ReadingsLook");
            }
        }
        return issues;
    }

    /** What a drawing file writes besides the look: a size as a number, a type face. */
    static List<String> drawIssues(String name, String code) {
        List<String> issues = new ArrayList<>();
        if (ProbeTests.sizeLiteral(code)) {
            issues.add(name + " has a size written as a number outside ReadingsLook");
        }
        if (Pattern.compile("\\bTypeface\\b").matcher(code).find()) {
            issues.add(name + " names a type face outside ReadingsLook");
        }
        return issues;
    }

    private static Map<String, String> readingsCode(Path probeDir) throws Exception {
        Map<String, String> out = new TreeMap<>();
        try (Stream<Path> s = Files.walk(probeDir.resolve(READINGS))) {
            for (Path p : s.filter(f -> f.toString().endsWith(".java")).sorted().collect(Collectors.toList())) {
                String rel = probeDir.resolve(READINGS).relativize(p).toString().replace('\\', '/');
                out.put(rel, ProbeTests.appCode(new String(Files.readAllBytes(p), StandardCharsets.UTF_8)));
            }
        }
        return out;
    }

    static void literals(Path probeDir) throws Exception {
        Map<String, String> code = readingsCode(probeDir);
        for (String f : SIGNAL_ID_FILES) {
            check(code.containsKey(f), "the exempt file exists: " + f);
        }
        check(code.containsKey(LOOK_FILE), "the look file exists");
        for (String f : UI_FILES) {
            check(code.containsKey(f), "the drawing file exists: " + f);
        }
        eq(Collections.<String>emptyList(), colourIssues(code));
        for (String f : UI_FILES) {
            eq(Collections.<String>emptyList(), drawIssues(f, code.get(f)));
        }
        // Plants: each fails (R1 to R4); the signal-id files pass only by exact name; a UI file is never exempt
        for (String plant : new String[] {"Color.rgb(1,2,3)", "Color.BLACK", "Color.WHITE", "-16777216", "0xFF121418", "\"#121418\"",
            "Color.argb(1,2,3,4)"}) {
            Map<String, String> one = new TreeMap<>();
            one.put("MainActivity.java", ProbeTests.appCode("class A { int c = " + plant + "; }"));
            check(!colourIssues(one).isEmpty(), "planted " + plant + " in MainActivity fails");
        }
        Map<String, String> ids = new TreeMap<>();
        ids.put("VehicleSignals.java", ProbeTests.appCode("class A { int c = 0xFF121418; }"));
        check(colourIssues(ids).isEmpty(), "a hex id in a signal-id file passes");
        ids.clear();
        ids.put("x/VehicleSignals.java", ProbeTests.appCode("class A { int c = 0xFF121418; }"));
        ids.put("OtherSignals.java", ProbeTests.appCode("class A { int c = 0xFF121418; }"));
        eq(2, colourIssues(ids).size());
        for (String plant : new String[] {"t.setTextSize(16)", "x = dp(12)", "t.setPadding(0, dp(14), 0, 0)", "b.setMargins(0, 5, 0, 0)"}) {
            check(!drawIssues("MainActivity.java", ProbeTests.appCode("class A { void f() { " + plant + "; } }")).isEmpty(), "planted " + plant + " fails");
        }
        check(!drawIssues("MainActivity.java", ProbeTests.appCode("class A { Object o = Typeface.MONOSPACE; }")).isEmpty(), "planted Typeface fails");
        check(drawIssues("MainActivity.java", ProbeTests.appCode("class A { void f() { t.setTextSize(ReadingsLook.TEXT_PRIMARY_SP); x = dp(0); } }")).isEmpty(),
                "tokens and zero pass");
    }

    /** The one file that reads the app's stored settings may only read them (S152 O11): no editor, no put, no commit. */
    static List<String> readOnlyPrefs(String code) {
        List<String> issues = new ArrayList<>();
        for (String w : new String[] {".edit(", "Editor", ".putInt(", ".putBoolean(", ".putString(", ".putLong(", ".apply()", ".commit(", ".remove(", ".clear("}) {
            if (code.contains(w)) {
                issues.add("ReadingsLook writes stored settings: " + w);
            }
        }
        return issues;
    }

    /** The class-file check (javac inlines constants, so a colour is any int with a top byte, and the Color class is named). */
    static List<String> classIssues(ClassGate.Parsed c) {
        List<String> issues = new ArrayList<>();
        // Drawing classes only: the other files hold resource ids and rules, and the source rule above covers every file
        if (!UI_FILES.contains(c.source)) {
            return issues;
        }
        Set<Integer> ok = new HashSet<>(Arrays.asList(-1, Integer.MIN_VALUE, Integer.MAX_VALUE));
        for (List<Integer> ints : Arrays.asList(c.ints, c.codeInts)) {
            for (int v : ints) {
                if ((v >>> 24) != 0 && !ok.contains(v)) {
                    issues.add(c.self + ": int constant 0x" + Integer.toHexString(v) + " has an alpha byte (colours live in ReadingsLook)");
                }
            }
        }
        for (int i = 1; i < c.n; i++) {
            if (c.tag[i] == 7 && "android/graphics/Color".equals(c.utf[c.a[i]])) {
                issues.add(c.self + ": refers to android/graphics/Color (colours live in ReadingsLook)");
            }
        }
        return issues;
    }

    static void classFiles(Path probeDir) throws Exception {
        Path dir = probeDir.resolve("build/classes/com/zkerhub/link/readings");
        int seen = 0;
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path p : s.filter(f -> f.toString().endsWith(".class")).collect(Collectors.toList())) {
                eq(Collections.<String>emptyList(), classIssues(ClassGate.parse(Files.readAllBytes(p))));
                seen++;
            }
        }
        check(seen >= 20, "readings classes checked: " + seen);
        // Plants, compiled: the same class in an ordinary file fails, in the look file passes
        Path tmp = Files.createTempDirectory("onelook");
        try {
            Path src = tmp.resolve("src/com/zkerhub/link/readings");
            Path out = tmp.resolve("out");
            Files.createDirectories(src);
            Files.createDirectories(out);
            String[][] plants = {{"PlantBlack", "int c = android.graphics.Color.BLACK;"}, {"PlantDecimal", "int c = -16777216;"},
                {"PlantRgb", "int c = android.graphics.Color.rgb(1, 2, 3);"}, {"PlantHex", "int c = 0xFF121418;"}};
            List<String> files = new ArrayList<>();
            for (String[] p : plants) {
                Path f = src.resolve(p[0] + ".java");
                Files.write(f, ("package com.zkerhub.link.readings;\nclass " + p[0] + " { " + p[1] + " }\n").getBytes(StandardCharsets.UTF_8));
                files.add(f.toString());
            }
            javax.tools.JavaCompiler javac = javax.tools.ToolProvider.getSystemJavaCompiler();
            check(javac != null, "tests run on a JDK");
            List<String> args = new ArrayList<>(Arrays.asList("-source", "8", "-target", "8", "-Xlint:-options", "-encoding", "UTF-8",
                    "-classpath", System.getProperty("java.class.path"), "-d", out.toString()));
            args.addAll(files);
            check(javac.run(null, null, null, args.toArray(new String[0])) == 0, "plants compile");
            for (String[] p : plants) {
                ClassGate.Parsed c = ClassGate.parse(Files.readAllBytes(out.resolve("com/zkerhub/link/readings/" + p[0] + ".class")));
                c.source = "MainActivity.java";
                check(!classIssues(c).isEmpty(), p[0] + " fails: " + classIssues(c));
                c.source = LOOK_FILE;
                check(classIssues(c).isEmpty(), p[0] + " passes as the look file");
            }
        } finally {
            try (Stream<Path> s = Files.walk(tmp)) {
                for (Path p : s.sorted(java.util.Comparator.reverseOrder()).collect(Collectors.toList())) {
                    Files.delete(p);
                }
            }
        }
    }

    /* ------------------------------------------------------------------ the screens */

    private static String file(Path probeDir, String rel) throws Exception {
        return ProbeTests.appCode(new String(Files.readAllBytes(probeDir.resolve(rel)), StandardCharsets.UTF_8));
    }

    private static String flat(String s) {
        return s.replaceAll("\\s+", "");
    }

    static void screens(Path probeDir) throws Exception {
        String main = flat(file(probeDir, READINGS + "/MainActivity.java"));
        String session = flat(file(probeDir, READINGS + "/ReadingsSession.java"));
        String look = flat(file(probeDir, READINGS + "/ReadingsLook.java"));
        // L1, L16, L17: the page comes from the look, no text size buttons, no extra 130 %
        for (String bad : new String[] {"TextScale", "textPercent", "\"A−\"", "\"A+\"", "HOME_BACKGROUND", "ProbeTheme"}) {
            check(!main.contains(flat(bad)), "MainActivity has no " + bad);
        }
        check(main.contains("setBackgroundColor(ReadingsLook.pageBg)"), "the page paints the look's page colour");
        check(main.contains("ReadingsLook.TEXT_PRIMARY_SP") && main.contains("ReadingsLook.BUTTON_HEIGHT_DP")
                && main.contains("ReadingsLook.APP_VISUAL_DP") && main.contains("ReadingsLook.APP_CHIP_TEXT_SP"), "text and buttons use the look's sizes");
        check(main.contains("ReadingsLook.CONTROL_EDGE_DP") && main.contains("newFlowRow(this)"), "buttons sit in a wrapping row with the control edge");
        check(!main.contains("newButton(this)") && !main.contains("android.widget.Button"), "no stock Button");
        // L3, L7: the headers take the look's colours, the changes keep a mono face from the look
        check(main.contains("ReadingsLook.errorInk") && main.contains("ReadingsLook.accent"), "RUNNING and ERROR headers use the look");
        check(main.contains("ReadingsLook.mono()"), "the changes and readings keep a mono face from the look");
        // L9: the code is black on white from the look; the quiet zone is the look's
        check(main.contains("ReadingsLook.QR_INK") && main.contains("ReadingsLook.QR_PAPER") && main.contains("ReadingsLook.QR_BORDER_MODULES"),
                "the QR keeps its own two colours and its quiet zone");
        // L10, L12: the bars follow the page, the screen redraws in place on a day or night change
        check(main.contains("setStatusBarColor(ReadingsLook.pageBg)") && main.contains("setNavigationBarColor(ReadingsLook.pageBg)"), "bars take the page colour");
        check(main.contains("setSystemBarsAppearance(") && main.contains("ReadingsLook.BARS_LIGHT_APPEARANCE"), "bar icons follow day or night");
        check(main.contains("onConfigurationChanged(Configurationc)") && main.contains("ReadingsLook.nightFor(this)"), "a day or night change is seen");
        check(!main.contains("recreate()"), "no recreate: the capture and the watch survive (L13)");
        eq(java.util.Collections.<String>emptyList(), readOnlyPrefs(look));
        for (String w : new String[] {"p.edit().putInt(\"a\", 1).apply();", "SharedPreferences.Editor e = p.edit();", "p.edit().clear().commit();"}) {
            check(!readOnlyPrefs(w).isEmpty(), "planted " + w + " fails");
        }
        // L11: the app's Theme setting decides, through the look file
        check(look.contains("getInt(KEY_THEME,THEME_FOLLOW)"), "the look reads the stored Theme setting");
        // L16: the look's sizes are sp, never multiplied again
        // R3 reads the font scale once, to pick the step page's columns; any other use (a text size times it) fails (DN3: the metrics log reads it once more, to compare)
        check(main.replace("returngetResources().getConfiguration().fontScale;", "").split("fontScale", -1).length == 2 && main.contains("ReadingsLook.stepWeights(getResources().getConfiguration().fontScale,widthDp())"),
                "no second text scale: the font scale is read once, only to pick the columns");
        // fontNow() is the metrics log's read: declared once and used in logMetrics and the guard, never in a size
        check((main.length() - main.replace("fontNow()", "").length()) / "fontNow()".length() == 3 && !main.contains("*fontNow()") && !main.contains("fontNow()*"),
                "fontNow() is only the metrics read, no text size uses it");
        check(!look.replace("floatfontScale", "").replace("booleanlarge=fontScale>=STEP_STACK_FONT_SCALE;", "").contains("fontScale"), "no second text scale in the look");
        check((main + "t.setTextSize(sp*c.fontScale);").split("fontScale", -1).length != 2, "a planted second use of the font scale is seen");
        // D1, D12, O3: the screen asks the stored developer mode when it opens and when it comes back
        check(main.contains("ReadingsLook.devMode(this)"), "the screen asks for developer mode");
        int resume = main.indexOf("protectedvoidonResume()");
        check(resume > 0 && main.indexOf("devGate()", resume) > 0 && main.indexOf("devGate()", resume) < main.indexOf("protectedvoidonDestroy()"),
                "onResume gates on developer mode");
        check(main.contains("Developermodeisoff"), "the note when it is off");
        // O2, W1, W7: the capture, the guided session and the board are the process's, not the screen's
        check(!main.contains("newCapture(") && !main.contains("newGuidedSession(") && !main.contains("newResultBoard(") && !main.contains("newEcarxReader("),
                "MainActivity makes no capture, session, board or reader");
        check(session.contains("finalCapturecapture=newCapture(") && session.contains("finalGuidedSessionguided=newGuidedSession(")
                && session.contains("finalResultBoardboard=newResultBoard("), "the session makes them once");
        check(main.contains("ReadingsSession.get()"), "the screen takes the session");
        int destroy = main.indexOf("protectedvoidonDestroy()");
        String destroyBody = main.substring(destroy, main.indexOf("/*---", destroy) > 0 ? main.indexOf("/*---", destroy) : main.length());
        check(destroyBody.contains("w.isOn()") && destroyBody.indexOf("w.isOn()") < destroyBody.indexOf("guided.stop(\"appclosed\")"),
                "closing the screen stops the step only when no watch is on");
        check(session.contains("interfaceSink") && main.contains("session.attach(") && main.contains("session.detach("), "the screen attaches and lets go");
        check(main.contains("guided.running()&&session.stepIndex>=0"), "a screen that opens finds the running step (W8)");
        // Rework 1 (refuter 04): exact statements, not strings somewhere in the file
        check(main.contains("WatchEventsw=session.watchEvents;if(!(guided.running()&&w!=null&&w.isOn())){guided.stop(\"appclosed\");"),
                "W1/O2: closing the screen stops the step only under exactly this condition");
        check(main.contains("publicvoidonConfigurationChanged(Configurationc){super.onConfigurationChanged(c);followLook(\"config\");}"),
                "L12: a configuration change calls followLook");
        check(main.contains("if(!metrics&&ReadingsLook.nightFor(this)==ReadingsLook.night){return;}redrawPosted=true;"),
                "L12: followLook redraws when day or night changed");
        check(main.contains("if(session==null||!devGate()){return;}screenHidden=false;followLook(\"resume\");"), "L12, D12: onResume gates, then follows the look");
        check(main.contains("if(!devGate()){return;}session=ReadingsSession.get();"), "D1, O3: onCreate gates before it builds anything");
        check(main.contains("privatebooleandevGate(){if(ReadingsLook.devMode(this)){returntrue;}Toast.makeText(this,\"Developermodeisoff\",Toast.LENGTH_SHORT).show();finish();returnfalse;}"),
                "D1, O3: devGate lets developer mode through and nothing else");
        check(main.contains("if(w!=null&&keep){w.hidden();}else{guided.stop(\"appleft\");}"), "W2: a step without its watch ends when the screen is hidden");
        check(main.contains("HidePolicy.Phasephase=HidePolicy.phase(w!=null&&w.isOn(),tick!=null&&tick.asked(),tick!=null&&tick.counting());HidePolicy.Actionaction=HidePolicy.onHide(session.watchSwitchOn,phase,isFinishing());booleankeep=action==HidePolicy.Action.KEEP||action==HidePolicy.Action.START_SERVICE&&tick.startNow();"),
                "S158b, S158c 2: the hide decision comes from HidePolicy (phase, finishing) and a start must succeed to keep the step");
        check(main.contains("protectedvoidonPause(){super.onPause();if(session==null){return;}screenHidden=true;"), "S158c: hidden is known before the decision");
        check(main.contains("events.off(\"stepended(nowatch)\");guided.stop(\"nowatch\");"),
                "S158c 1: no watch under a hidden step ends it and logs off: step ended (no watch)");
        check(main.contains("privatevoidfail(Stringerror){if(screenHidden){endNoWatch();return;}"), "S158c 1: a failed start while hidden ends the step");
        // S158d 1: the tick that finds the service gone ends the step whether the screen is shown or hidden, in this order:
        // cancel the tick, write the off line, end the step. No screenHidden test may stand between the check and the end.
        check(main.contains("if(!BackgroundWatch.running()){booleanlimit=BackgroundWatch.timedOut();cancel();events.off(limit?\"timelimit\":\"servicestopped\");"
                + "showWatch(limit?\"Backgroundwatchoff:timelimit.\":\"Backgroundwatchoff:theservicestopped.\");guided.stop(\"servicestopped\");return;}"),
                "S158d 1: the service stopping while on ends the step (shown or hidden), cancelling the tick");
        check(main.contains("privatevoidendNoWatch(){cancel();") && main.contains("if(error!=null){fail(error);returnfalse;}"),
                "S158c 1: a failed start (error from the ask) goes through fail(), which ends a hidden step with the no-watch line");
        check(main.contains("screenHidden&&HidePolicy.endsHidden(false,BackgroundWatch.running(),failure,now-ask.askedAt(),WATCH_CONFIRM_MS)"), "S158c 1: unconfirmed within WATCH_CONFIRM_MS while hidden ends the step");
        check(main.contains("if(!ask.begin(now)){returntrue;}"), "S158b: the ask is recorded once, before the service is started");
        check(main.contains("privatebooleanask(longnow){") && main.contains("BackgroundWatch.reset(watched==null?null:watched.title,limit);") && main.contains("limit=guided.limitMs();Stringerror=null;synchronized(watchLock){")
                && main.contains("returnask.asked()||ask(SystemClock.elapsedRealtime());") && main.contains("}elseif(!ask(now)){return;}"),
                "S158b: both starts go through ask(), with the run's own length cap, under the watch lock");
        check(look.contains("returnp.getBoolean(KEY_DEV,false);}catch(RuntimeExceptione){returnfalse;}"), "D1: developer mode is off when nothing is stored or unreadable");
        check(flat(file(probeDir, "src/com/zkerhub/link/app/AppPrefs.java")).contains("returnprefs.getBoolean(DEV_MODE,false);"), "D1: the app stores developer mode off by default");
    }

    /** S158b: hiding the screen with the switch On starts the service at once, in the countdown and after; Off ends the step. */
    static void hidePolicy() throws Exception {
        // The phase from what the screen sees
        eq(HidePolicy.Phase.ON, HidePolicy.phase(true, true, false));
        eq(HidePolicy.Phase.ON, HidePolicy.phase(true, false, true));
        eq(HidePolicy.Phase.ASKED, HidePolicy.phase(false, true, false));
        eq(HidePolicy.Phase.COUNTDOWN, HidePolicy.phase(false, false, true));
        eq(HidePolicy.Phase.NONE, HidePolicy.phase(false, false, false));
        // The decision: Off always stops, finishing in the countdown stops, otherwise the countdown starts the service
        for (HidePolicy.Phase p : HidePolicy.Phase.values()) {
            for (boolean fin : new boolean[] {false, true}) {
                eq(HidePolicy.Action.STOP_STEP, HidePolicy.onHide(false, p, fin));
            }
        }
        eq(HidePolicy.Action.START_SERVICE, HidePolicy.onHide(true, HidePolicy.Phase.COUNTDOWN, false));
        eq(HidePolicy.Action.STOP_STEP, HidePolicy.onHide(true, HidePolicy.Phase.COUNTDOWN, true));
        eq(HidePolicy.Action.KEEP, HidePolicy.onHide(true, HidePolicy.Phase.ASKED, false));
        eq(HidePolicy.Action.KEEP, HidePolicy.onHide(true, HidePolicy.Phase.ON, true));
        // Back after the countdown with the watch asked of the service: the service owns the step (S158d 3, S152 O2)
        eq(HidePolicy.Action.KEEP, HidePolicy.onHide(true, HidePolicy.Phase.ASKED, true));
        eq(HidePolicy.Action.STOP_STEP, HidePolicy.onHide(true, HidePolicy.Phase.NONE, false));
        // The ask is recorded once, with its time
        WatchAsk ask = new WatchAsk();
        check(!ask.asked(), "not asked at first");
        check(ask.begin(4_000), "the first begin starts the service");
        check(ask.asked() && ask.askedAt() == 4_000, "and is recorded");
        check(!ask.begin(9_000) && ask.askedAt() == 4_000, "a second begin starts nothing");
        // A hidden step with no watch under it ends: failed start, stopped while on, not confirmed within the wait
        check(HidePolicy.endsHidden(false, false, "boom", 0, 5_000), "failed start");
        check(HidePolicy.endsHidden(true, false, null, 0, 5_000), "service stopped while on");
        check(!HidePolicy.endsHidden(false, false, null, 5_000, 5_000), "not yet past the wait");
        check(HidePolicy.endsHidden(false, false, null, 5_001, 5_000), "not confirmed within the wait");
        check(!HidePolicy.endsHidden(false, true, null, 9_000, 5_000), "running and confirmed is fine");
        check(!HidePolicy.endsHidden(true, true, null, 0, 5_000), "on and running is fine");
        // Drive the pure parts as the screen does, at 0 ms, mid-countdown, 9.9 s: the capture logs countdown, then on, never off
        // Three distinct cases: each hide lands at its own time, so its "hidden" line carries its own offset from the marker
        java.util.Set<String> offsets = new java.util.HashSet<>();
        for (long at : new long[] {0, 5_000, 9_900}) {
            Capture c = new Capture(1L, "test");
            final long[] now = {1000L};
            WatchEvents w = new WatchEvents(c, () -> now[0], "drive", 1000L);
            WatchAsk a = new WatchAsk();
            w.shown();
            check(w.countdown(), "countdown starts");
            now[0] = 1000L + at;
            HidePolicy.Action act = HidePolicy.onHide(true, HidePolicy.phase(w.isOn(), a.asked(), !a.asked()), false);
            eq(HidePolicy.Action.START_SERVICE, act);
            check(a.begin(at), "hide at " + at + " ms asks the service once");
            w.hidden();
            String hiddenLine = c.toJsonLines(Capture.Profile.FULL, 9);
            check(hiddenLine.contains("\"sinceMarkerMs\":" + at + ",\"changes\":[{\"path\":\"value\",\"before\":\"shown\",\"after\":\"hidden\"}"), "the hide is logged at " + at + " ms: " + hiddenLine);
            offsets.add(String.valueOf(at));
            check(!HidePolicy.endsHidden(false, true, null, 100, 5_000), "service confirmed");
            check(w.on(), "on");
            String out = c.toJsonLines(Capture.Profile.FULL, 9);
            check(out.contains("\"after\":\"countdown\"") && out.contains("\"after\":\"on\"") && !out.contains("off:"), "logs countdown then on: " + at);
        }
        eq(3, offsets.size());
        // A failed start while hidden ends the step and logs off: step ended (no watch)
        Capture c = new Capture(1L, "test");
        WatchEvents w = new WatchEvents(c, () -> 1000L, "drive", 1000L);
        w.shown();
        w.countdown();
        w.hidden();
        check(HidePolicy.endsHidden(false, false, "startForeground threw", 100, 5_000), "failed start ends the hidden step");
        check(w.off("step ended (no watch)"), "the end is logged");
        check(c.toJsonLines(Capture.Profile.FULL, 9).contains("off: step ended (no watch)"), "the capture says why");
        // Switch Off: no countdown ever began, so the watch writes no line; the step end is the marker answer "app left"
        Capture off = new Capture(1L, "test");
        WatchEvents wo = new WatchEvents(off, () -> 1000L, "drive", 1000L);
        wo.shown();
        check(!wo.off("step ended"), "switch Off: no watch line to write");
        // S158d 2: Off and hidden: the step ends with its own end marker "app left", and no probe:backgroundWatch line is written
        Capture offCap = new Capture(1L, "test");
        GuidedSession offGuided = new GuidedSession(offCap, () -> 1000L);
        WatchEvents offEvents = new WatchEvents(offCap, () -> 1000L, "drive", 1000L);
        int driveIndex = -1;
        for (int i = 0; i < GuidedSession.STEPS.size(); i++) {
            if (GuidedSession.STEPS.get(i).id.equals("drive")) {
                driveIndex = i;
            }
        }
        check(driveIndex >= 0, "the drive step exists");
        offGuided.start(driveIndex, java.util.Collections.<GuidedSession.Watch>emptyList(), null);
        offEvents.shown();
        for (HidePolicy.Phase p : HidePolicy.Phase.values()) {
            eq(HidePolicy.Action.STOP_STEP, HidePolicy.onHide(false, p, false));
        }
        offGuided.stop("app left");
        check(!offEvents.off("step ended"), "switch Off: the step end writes no watch line");
        String offOut = offCap.toJsonLines(Capture.Profile.FULL, 9);
        check(!offOut.contains(WatchEvents.WATCH), "switch Off, hidden: no probe:backgroundWatch line: " + offOut);
        check(offOut.contains("\"type\":\"marker\"") && offOut.contains("\"answer\":\"app left\""), "switch Off, hidden: the step-ended marker is written: " + offOut);
        // A step with no watch never gets a countdown, so it is never started: the nine watch steps only
        for (GuidedSession.Step s : GuidedSession.STEPS) {
            check(GuidedSession.allowsBackgroundWatch(s) == (s.id.equals("turnSignal") || s.id.equals("acLimit") || s.id.equals("drive")
                    || s.id.equals("navSweep") || s.id.equals("factory360") || s.id.equals("sentry") || s.id.equals("explore")
                    || s.id.equals("regenSweep") || s.id.equals("signSpeed") || s.id.equals("everyValue") || s.id.equals("rawCapture")), s.id);
        }
    }

    /** S158d 4, S158c 1: the countdown is 10 s (the CLAUDE.md exception's "10 s countdown") and a started service has 5 s to confirm. */
    static void watchTimes(Path probeDir) throws Exception {
        String main = flat(file(probeDir, READINGS + "/MainActivity.java"));
        check(main.contains("privatestaticfinallongWATCH_COUNTDOWN_MS=10_000;"), "the background watch countdown is exactly 10 s");
        check(main.contains("privatestaticfinallongWATCH_CONFIRM_MS=5_000;"), "the service has exactly 5 s to confirm");
    }

    /** Brief 05, S158a, N-PROBE-6 O1: the background watch switch starts On on all nine watch steps; the other two steps have none. */
    static void watchDefaults(Path probeDir) throws Exception {
        int watchSteps = 0;
        for (GuidedSession.Step s : GuidedSession.STEPS) {
            if (GuidedSession.allowsBackgroundWatch(s)) {
                watchSteps++;
                check(GuidedSession.watchDefaultOn(s), s.id + " starts On");
            } else {
                check(!GuidedSession.watchDefaultOn(s), s.id + " starts Off");
            }
        }
        eq(11, watchSteps);
        check(flat(file(probeDir, READINGS + "/MainActivity.java")).contains("if(!resumed){session.watchMessage=null;session.watchSwitchOn=GuidedSession.watchDefaultOn(step);}"),
                "each time a step screen is shown (not resumed) the switch takes its step's default");
    }

    /** P1, P2: the name is Car readings in everything the owner reads; the QR instruction keeps the phone app's menu name. */
    static void names(Path probeDir) throws Exception {
        List<String> found = new ArrayList<>();
        for (String dir : new String[] {READINGS, "src/com/zkerhub/link/app"}) {
            try (Stream<Path> s = Files.walk(probeDir.resolve(dir))) {
                for (Path p : s.filter(f -> f.toString().endsWith(".java")).sorted().collect(Collectors.toList())) {
                    String code = ProbeTests.appCode(new String(Files.readAllBytes(p), StandardCharsets.UTF_8));
                    java.util.regex.Matcher m = Pattern.compile("\"[^\"\\n]*(?i:car probe)[^\"\\n]*\"").matcher(code);
                    while (m.find()) {
                        found.add(p.getFileName() + " " + m.group());
                    }
                }
            }
        }
        // The QR instruction names the phone app's menu (P2); the capture's protocol title is read by the phone app, not by the owner
        eq(2, found.size());
        check(found.get(0).startsWith("Capture.java"), "the protocol title: " + found);
        check(found.get(1).startsWith("MainActivity.java") && found.get(1).contains("Scan car probe"), "only the QR instruction says car probe: " + found);
        check(file(probeDir, READINGS + "/MainActivity.java").contains("Car readings"), "the screen is called Car readings");
        // UI step 7: the hub's card is registered under that name (SettingsPages) and the hub builds its cards from the registry
        check(file(probeDir, "src/com/zkerhub/link/app/SettingsPages.java").contains("new Card(4, \"Car readings\""), "the hub card is called Car readings");
        check(file(probeDir, "src/com/zkerhub/link/app/SpeedLimitActivity.java").contains("SettingsPages.cards(devShown)"), "the hub shows the registry's cards");
    }

    /** The manifest and styles: the readings screen takes the app theme, which follows the car; no fixed dark page (E9, P4). */
    static void theme(Path probeDir) throws Exception {
        String manifest = new String(Files.readAllBytes(probeDir.resolve("AndroidManifest.xml")), StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", " ");
        check(manifest.contains("android:name=\"com.zkerhub.link.readings.MainActivity\" android:theme=\"@style/ZkerTheme\""), "Car readings uses ZkerTheme");
        String styles = new String(Files.readAllBytes(probeDir.resolve("res/values/styles.xml")), StandardCharsets.UTF_8);
        check(!styles.contains("ProbeTheme"), "no separate probe theme");
        for (String v : new String[] {"res/values/colors.xml", "res/values-night/colors.xml", "res/values/styles.xml"}) {
            check(!new String(Files.readAllBytes(probeDir.resolve(v)), StandardCharsets.UTF_8).contains("probe_page"), v + " has no fixed dark page");
        }
        eq(5, manifest.split("<activity ", -1).length - 1);
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }

    private static void eq(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected " + expected + " but was " + actual);
        }
    }

}
