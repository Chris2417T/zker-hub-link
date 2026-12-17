package com.zkerhub.link.app;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Brief builder-02 of sign-fade (SF1, SF3, SF4; sign-no-limit NL1, NL3; sign-roll/reports/designer-01.md section 5 and rows S1-S3; refuter-02
 * attack rows 22-24): the Settings rows of the sign's rest, their rule, the tile sample, and the hold of SF3 P5. The rows are views and the
 * service is a service, so the rules run as pure classes and the wiring is pinned by source. Rows only a car or the emulator covers: the fit of both
 * pages at the five UI sizes (S1), the tile and the day and night look (S3), a Preview and a Layout page over a faded sign (22).
 */
public final class SignRowsTests {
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
        run("row 24, S2: the seven rows, in order, with their keys, ranges and defaults; every label and sub-line is at most 120 characters", SignRowsTests::rows);
        run("row 24, SS4: the two sliders under each fade switch show only while it is on; hiding never writes a value", SignRowsTests::applies);
        run("row 24, SF4: the rows sit after 'Show on the centre screen' and before the Position card, and after the HUD Opacity; the HUD has no sample (P6)", SignRowsTests::pages);
        run("row 24, S3, O19: a slider's sample shows its level (floor kept) for 1.5 s, restarts on each move, and ends alone", SignRowsTests::sample);
        run("row 22, P5, SF4: the hold of a Position card, Layout page or preview is full and shown in that place only, and lets go on leaving", SignRowsTests::hold);
        run("row 22, P7, SF4: the rail is visible while railUp() and not the tab; the hold also covers the tab, the finger and the list", SignRowsTests::visible);
        run("S2: each fade key stores and clears through Reset section, Reset all and Undo (the snapshot of each row covers its own keys)", SignRowsTests::undo);
        System.out.println("sign rows: " + passed + " passed");
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " sign rows cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   sign rows " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL sign rows " + name + ": " + t);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void near(double want, double got, String message) {
        check(Math.abs(want - got) < 0.001, message + ": wanted " + want + ", got " + got);
    }

    private static SourcePins pins() {
        return new SourcePins(probeDir);
    }

    static void rows() throws Exception {
        SourcePins p = pins();
        String src = p.flat("SignRestRows");
        // Order as listed in designer-01 section 5, the same on both pages
        String[] order = {"\"Hidewhennolimitisknown\"", "\"Fadewhennotoverthelimit\"", "\"Notover:fadeto\"", "\"Notover:after\"",
            "\"Fadewhenthelimitstaysthesame\"", "\"Samelimit:fadeto\"", "\"Samelimit:after\""};
        int at = -1;
        for (String label : order) {
            int i = src.indexOf(label);
            check(i > at, "row " + label + " is there, after the one before it");
            at = i;
        }
        // Keys, by place: the screen's and the HUD's, one each
        String[] screen = SettingsCodec.SIGN_REST_SCREEN;
        String[] hud = SettingsCodec.SIGN_REST_HUD;
        check(src.contains("hud?SettingsCodec.SIGN_REST_HUD:SettingsCodec.SIGN_REST_SCREEN"), "the keys follow the place");
        for (int i = 0; i < 7; i++) {
            check(src.contains("keys[" + i + "]"), "key " + i + " is used");
        }
        // Each row stores under its own key, in the order of SIGN_REST_*: no-limit, not-over switch, level, wait, same switch, level, wait
        check(src.contains("keys[0],newWidgets.Value()") && src.contains("keys[1],newWidgets.Value()") && src.contains("keys[4],newWidgets.Value()"), "the switches store under keys 0, 1 and 4");
        check(src.contains("level(\"Notover:fadeto\",keys[2],") && src.contains("level(\"Samelimit:fadeto\",keys[5],"), "the levels store under keys 2 and 5");
        check(src.contains("wait(\"Notover:after\",\"Howlongyouhavebeenatorunderthelimit\",keys[3],") && src.contains("wait(\"Samelimit:after\",\"Howlongthesamelimithasshown\",keys[6],"), "the waits store under keys 3 and 6");
        check(src.contains("prefs.putNumber(key,value);"), "a level slider stores under the key it was given");
        check(screen.length == 7 && hud.length == 7, "7 a place");
        // Ranges and defaults come from Theme
        for (String t : new String[] {"Theme.SIGN_FADE_TO_MIN", "Theme.SIGN_FADE_TO_MAX", "Theme.SIGN_FADE_TO_STEP", "Theme.SIGN_NOT_OVER_S_MIN",
            "Theme.SIGN_NOT_OVER_S_MAX", "Theme.SIGN_NOT_OVER_S_STEP", "Theme.SIGN_SAME_S_MIN", "Theme.SIGN_SAME_S_MAX", "Theme.SIGN_SAME_S_STEP",
            "Theme.SIGN_NOT_OVER_FADE_DEFAULT", "Theme.SIGN_SAME_FADE_DEFAULT", "Theme.SIGN_NOT_OVER_S_DEFAULT", "Theme.SIGN_SAME_S_DEFAULT"}) {
            check(src.contains(t), "the row reads " + t);
        }
        // The two places have their own sub-line for the no-limit switch (the buttons stay, the other HUD items stay)
        check(src.contains("Thebuttonsstay.") && src.contains("OtherHUDitemsstay."), "a sub-line for each place");
        // Every string of the new class is within the S65 limit, which SettingsTests reads for the other files
        String test = p.flat("SignRestRows");
        check(!test.isEmpty(), "read");
        String all = new String(java.nio.file.Files.readAllBytes(probeDir.resolve("test/com/zkerhub/link/app/SettingsTests.java")), "UTF-8");
        check(all.contains("\"SignRestRows\""), "S65: SettingsTests reads SignRestRows for label length");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"((?:[^\"\\\\\\n]|\\\\.)*)\"").matcher(p.bare("SignRestRows"));
        while (m.find()) {
            check(m.group(1).length() <= Theme.LABEL_MAX_CHARS, "a string of " + m.group(1).length() + ": " + m.group(1));
        }
    }

    static void applies() throws Exception {
        check(Applies.restRows(true), "the sliders show with their switch on");
        check(!Applies.restRows(false), "and not with it off");
        String src = pins().flat("SignRestRows");
        // The switch rows are always there; each pair of sliders is a dependent row of its own switch's stored state
        check(src.contains("widgets.dependent("), "the sliders are dependent rows (SS4)");
        check(SourcePins.squash(pins().bare("SignRestRows")).split("Applies\\.restRows\\(", -1).length - 1 == 2, "two rules, one for each switch");
        String rule = pins().body("SignRestRows", "private static Dependents.Rule notRule(AppPrefs prefs, boolean hud)", 1);
        check(!rule.contains("put"), "hiding writes no value: the rule only reads");
    }

    static void pages() throws Exception {
        SourcePins p = pins();
        String card = p.body("SettingsActivity", "private LinearLayout signScreenCard()", 1);
        int toggle = card.indexOf("\"Showonthecentrescreen\"");
        int rows = card.indexOf("SignRestRows.add(");
        int pad = card.indexOf("PositionPadscreenPad");
        check(toggle >= 0 && rows > toggle && pad > rows, "the rows sit between the switch and the Position card");
        check(card.contains("SignRestRows.add(widgets,prefs,false,"), "the screen's rows");
        String hud = p.flat("HudPage");
        int opacity = hud.indexOf("SettingsCodec.SIGN_OP_HUD,Theme.ITEM_OPACITY_MIN");
        int hrows = hud.indexOf("SignRestRows.add(");
        check(opacity > 0 && p.body("HudPage", "private void signRows(LinearLayout page)", 1).contains("SettingsCodec.SIGN_OP_HUD,Theme.ITEM_OPACITY_MIN"),
                "Opacity is the last card of signRows");
        check(hrows > 0 && hrows > hud.indexOf("signRows(page);") && hrows < hud.indexOf("show();"), "and come last on the page, after the sign's own rows");
        check(hud.contains("SignRestRows.add(widgets,prefs,true,null,"), "the HUD's rows");
        check(hud.contains("SignRestRows.add(widgets,prefs,true,null,"), "P6: the HUD page has no sample");
        // The screen rows hand the sample to the Visual page's tile
        check(card.contains("visual.sample("), "the screen's sample goes to the tile");
        check(!hud.contains("sample("), "P6: nothing on the HUD page samples");
    }

    static void sample() throws Exception {
        FadeSample s = new FadeSample();
        near(1, s.at(0), "nothing shown: full");
        check(!s.active(0), "idle");
        s.show(60, 100, 1000);
        near(0.6, s.at(1000), "the level at once");
        near(0.6, s.at(1000 + Theme.SIGN_FADE_SAMPLE_MS - 1), "still shown just before the end");
        near(1, s.at(1000 + Theme.SIGN_FADE_SAMPLE_MS), "back to full at 1.5 s");
        check(!s.active(1000 + Theme.SIGN_FADE_SAMPLE_MS), "and idle");
        check(s.active(1500), "active while it shows");
        // A move restarts the 1.5 s, and shows the new level
        s.show(40, 100, 5000);
        s.show(30, 100, 6000);
        near(0.3, s.at(6000), "the newest level");
        near(0.3, s.at(7400), "restarted by the move");
        near(1, s.at(7500), "ends 1.5 s after the last move");
        // The floor of the whole sign (P2): 10 % in all, so 10 % of a 50 % sign is a 20 % fade
        s.show(10, 50, 9000);
        near(0.2, s.at(9000), "the floor holds in the sample, as on the real sign");
        near(1.0, FadeSample.floored(1, 100), "a full fade is full");
        near(0.1, FadeSample.floored(0.1f, 100), "10 % of 100 %");
        near(0.2, FadeSample.floored(0.1f, 50), "10 % of 50 % is lifted to 20 %");
        String vp = pins().flat("VisualPage");
        check(vp.contains("sample.at(Anim.now())"), "the tile reads the sample at the real clock");
        check(vp.contains("if(!sample.active(now)&&!rollSample.active(now)&&!limitDemo.active(now)){sampleFrames.stop();}"), "the sample's own frame loop runs while it shows, and stops with it");
        check(vp.contains("sample.show(pct,SettingsCodec.itemOpacity(stored(),SettingsCodec.SIGN_OP_SCREEN),Anim.now());sync();sampleFrames.start();"),
                "a move shows the sample at the screen's Opacity and starts its loop");
        check(pins().flat("VisualPage").contains("sample=newFadeSample()"), "one sample for a page: a recreated page starts with none");
    }

    static void hold() throws Exception {
        // The pages that adjust the sign: Position card (Sign, HUD), Layout, and the previews of the look pages
        check(SignHold.screenPage(SettingsPages.SIGN) && SignHold.screenPage(SettingsPages.LAYOUT) && SignHold.screenPage(SettingsPages.EDGE), "screen pages");
        check(SignHold.hudPage(SettingsPages.SPEED_HUD) && SignHold.hudPage(SettingsPages.LAYOUT) && SignHold.hudPage(SettingsPages.SIGN), "HUD pages");
        check(!SignHold.screenPage(SettingsPages.SPEED_HUD), "the HUD page does not hold the screen's sign");
        check(!SignHold.hudPage(SettingsPages.RAIL) && !SignHold.screenPage(SettingsPages.RAIL), "the Rail page holds nothing");
        check(!SignHold.screenPage(SettingsPages.SOURCES) && !SignHold.hudPage(SettingsPages.OVER), "Sources and Over-limit hold nothing");
        SignHold.clear();
        check(!SignHold.screen() && !SignHold.hud(), "none at the start");
        SignHold.set(true, false);
        check(SignHold.screen() && !SignHold.hud(), "one place only");
        SignHold.clear();
        check(!SignHold.screen() && !SignHold.hud(), "cleared on leaving");
        SourcePins p = pins();
        String place = p.body("DriveService", "private SignRest.Place restPlace(boolean hudPlace)", 1);
        check(place.contains("SignHold.hud()") && place.contains("SignHold.screen()"), "the service reads both flags");
        String open = p.body("SettingsActivity", "private void open(int index)", 1);
        check(open.contains("SignHold.set(SignHold.screenPage(page),SignHold.hudPage(page));"), "a page change sets the hold from the page");
        check(open.indexOf("SignHold.set(") > open.indexOf("joins.clear();") && open.indexOf("SignHold.set(") < open.indexOf("about();}visual.showTiles()"), "after the page is cleared, before it is built");
        String stop = p.body("SettingsActivity", "protected void onStop()", 1);
        check(stop.contains("AppStart.stopped(this);super.onStop();SignHold.clear();}"), "leaving Settings lets go");
        String start = p.body("SettingsActivity", "protected void onStart()", 1);
        check(start.contains("AppStart.started();SignHold.set(SignHold.screenPage(page),SignHold.hudPage(page));}"), "coming back holds the open page's place again");
        // The state of the drive: a held place is full at once and the hold, once let go, restarts the timers (SignRestTests F12, L12)
        SignRest.Config c = new SignRest.Config(true, true, 60, 5, true, 40, 30);
        SignRest r = new SignRest();
        SignRest.Input in = new SignRest.Input();
        in.config = c;
        in.limitKnown = true;
        in.number = "60";
        in.speedKnown = true;
        long t = 1000;
        for (int i = 0; i < 80; i++) {
            t += 250;
            r.step(t, in);
        }
        check(r.level() < 1, "faded before the hold");
        in.hold = true;
        t += Theme.SIGN_FADE_IN_MS;
        r.step(t, in);
        t += Theme.SIGN_FADE_IN_MS;
        r.step(t, in);
        near(1, r.level(), "held: full");
        in.hold = false;
        for (int i = 0; i < 16; i++) {
            t += 250;
            r.step(t, in);
        }
        near(1, r.level(), "4 s after the hold the timers have not run out");
        for (int i = 0; i < 10; i++) {
            t += 250;
            r.step(t, in);
        }
        check(r.level() < 1, "and fade once they have");
    }

    static void visible() throws Exception {
        SourcePins p = pins();
        String place = p.body("DriveService", "private SignRest.Place restPlace(boolean hudPlace)", 1);
        check(place.contains("newSignRest.Place(screenRest,railUp()&&!view.isHidden(),hold,screenOpacity)"), "P7: rail visible = railUp() and not the tab");
        check(place.contains("view.touching()||view.isHidden()||view.listProgress()>0"), "the finger, the tab and the list hold the sign");
        check(place.contains("session.hudShown(prefs.hudOn())&&hud.showing()&&hud.drawn()&&!HudWindow.playing()"), "P7: the HUD is visible while shown, drawn and with no Preview");
    }

    static void undo() throws Exception {
        String[] screen = SettingsCodec.SIGN_REST_SCREEN;
        String[] hud = SettingsCodec.SIGN_REST_HUD;
        java.util.Set<String> signSection = new java.util.HashSet<>(java.util.Arrays.asList(SectionKeys.of(SettingsPages.SIGN)));
        java.util.Set<String> hudSection = new java.util.HashSet<>(java.util.Arrays.asList(SectionKeys.of(SettingsPages.SPEED_HUD)));
        java.util.Set<String> reset = new java.util.HashSet<>(java.util.Arrays.asList(SettingsCodec.RESET_KEYS));
        for (String k : screen) {
            check(signSection.contains(k) && reset.contains(k), "screen key " + k + " resets with Sign and with Reset all");
        }
        for (String k : hud) {
            check(hudSection.contains(k) && reset.contains(k), "HUD key " + k + " resets with HUD and with Reset all");
        }
        // Each row's own change records its keys for Undo: a switch its one key, a slider its one key
        String src = pins().flat("SignRestRows");
        check(src.contains("widgets.toggle("), "the switches are plain stored toggles, whose tap snapshots the key for Undo");
        check(src.contains("widgets.slider("), "the sliders snapshot their key for Undo");
        // Reset removes keys, so the stored value reads as the default and the switch as off
        SignRest.Config none = SettingsCodec.signRest(new java.util.HashMap<String, Object>(), false);
        check(!none.any(), "a removed key is off");
        check(none.notPct == Theme.SIGN_NOT_OVER_FADE_DEFAULT && none.sameSec == Theme.SIGN_SAME_S_DEFAULT, "and its slider the default");
    }
}
