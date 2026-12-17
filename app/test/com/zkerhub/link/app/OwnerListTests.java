package com.zkerhub.link.app;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Brief builder-03 of owner-list-1207 (DECISIONS L1 to L4; reports/designer-01.md rows Q1 to Q23 and reports/refuter-02-attack.md rows W1 to W14, items a to h
 * of the owner's 7 Dec list). Logic runs on the JVM; the renderers, views and Settings pages cannot, so they are pinned by source text. Rows only the emulator
 * covers: the look of each part and the fit at 1600x849 and 1600x697 dp, day and night (Q16-Q23, W9-W12 by eye).
 */
public final class OwnerListTests {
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
        run("a1 Q1, W1 a fresh install shows no badge; the old key is not read", OwnerListTests::a1);
        run("a2 Q2, Q3, W2 the badge is a disc on the ring at 45 degrees, no lift, hidden under a warning, caution, growth or the mismatch badge", OwnerListTests::a2);
        run("a3 Q4, W3 no roll makes room for a mark", OwnerListTests::a3);
        run("a4 the contrast pairs and the Sources row", OwnerListTests::a4);
        run("b1 Q5 speed 1, 3 and 5: a pair lasts 900, 600 and 300 ms, the lead is 400, the floor 1 s", OwnerListTests::b1);
        run("b2 Q6, W4 the key, its steps, Reset, and a change mid-pair waits for the next pair", OwnerListTests::b2);
        run("b3 W5, P2 speed 1 with a 1 s chime: pairs 1000 ms apart, steady 100 ms, readable 400 of every 1000 ms", OwnerListTests::b3);
        run("b4 W6 the drive and the Preview read the speed; the row shows only with the switch on", OwnerListTests::b4);
        run("c1 Q7, W10 the one line under the tabs: a gap only under the open tab, from the first tab's left to the last tab's right", OwnerListTests::c1);
        run("c2 W9 a resting feature tab has no bottom stroke; the Look page's folder tabs are unchanged", OwnerListTests::c2);
        run("d1 Q8, Q16-Q23 each card's settings icon opens its page, 48 dp target, 24 dp glyph, muted and accent", OwnerListTests::d1);
        run("d2 W11, W12 the icon is the head row's own, the removed buttons leave no empty row", OwnerListTests::d2);
        run("f1 Q12, W8 fresh install: 35 by 35 px arrows, 50 and 20 px, Car style, the tick at 35", OwnerListTests::f1);
        run("f2 Q13, W7 a stored shape 1 or 10 draws and shows as Car style and is not written; 11 shapes", OwnerListTests::f2);
        run("g1 Q14 the march: outward chevrons, never vertical, the inner one first, lit in turn toward the edge", OwnerListTests::g1);
        run("e1 Q9, W13 the switch moves the other side's own target: HUD keys on HUD, Screen keys on Screen, each its own Undo keys", OwnerListTests::e1);
        run("e2 Q10 Turn signals has no Screen side: the chip is dimmed with its line, a tap does nothing", OwnerListTests::e2);
        run("e3 Q11, P5 a switch ends a hold first and leaves no timer; the HUD window follows the side", OwnerListTests::e3);
        run("e4 the five pads have the switch: each page's native side and the other", OwnerListTests::e4);
        run("e5 L7 the position card's sub-line follows the HUD / Screen switch on every pad that has a Screen side", OwnerListTests::e5);
        run("h1 Q15 Limit change: 60, 80, 100, 80, 60, each held 2 s, rolling, fading and coming back, stopping", OwnerListTests::h1);
        run("h2 Q15, W14 the button, its note, and what stops it", OwnerListTests::h2);
        run("h3 L7 Limit change shows only where a preview tile shows the sign, not on Rail", OwnerListTests::h3);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " owner list rows failed: " + failures);
        }
        System.out.println("owner list: " + passed + " passed");
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   owner list " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL owner list " + name + ": " + t);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void eq(Object want, Object got, String message) {
        check(want.equals(got), message + ": wanted " + want + ", got " + got);
    }

    private static SourcePins pins() {
        return new SourcePins(probeDir);
    }

    private static String draw() throws Exception {
        return pins().body("SignRenderer", "void draw(Canvas c, float cx, float cy, float d, float reach, SignState s, float opacity)", 2);
    }

    /* ---------------------------------------------------------------- a: the d / e badge */

    static void a1() throws Exception {
        check(!Settings.defaults().signBadge, "a fresh install: off");
        check(!SettingsCodec.settings(new java.util.HashMap<String, Object>()).signBadge, "an empty store: off");
        java.util.Map<String, Object> old = new java.util.HashMap<>();
        old.put("s_default_mark", true);
        check(!SettingsCodec.settings(old).signBadge, "the old key, on, is not read");
        old.put("s_default_mark", false);
        check(!SettingsCodec.settings(old).signBadge, "the old key, off, is not read");
        String c = pins().flat("DriveController");
        check(c.contains("s.osmDefault=osmDefault&&settings.signBadge;") && c.contains("s.osmEdited=osmEdited&&settings.signBadge;"), "both letters follow the one switch");
        check(!pins().flat("SettingsCodec").contains("s_default_mark"), "the codec has no old key");
    }

    static void a2() throws Exception {
        String d = draw();
        check(d.contains("floatlift=numberLift(dd,false);"), "no lift");
        check(d.contains("if((hasMark(s)||s.edited)&&!s.mismatch&&s.warn<=0&&s.caution<=0&&s.grow<=0){"), "hidden under a warning, caution, growth and the mismatch badge");
        check(d.contains("floattagX=x+ringRadius*Theme.SIGN_TAG_COS;") && d.contains("floattagY=cy-ringRadius*Theme.SIGN_TAG_COS;"), "45 degrees top-right on the ring's centre line");
        check(d.contains("floattagR=dd*Theme.SIGN_TAG_R;"), "radius from the theme");
        check(d.contains("hasMark(s)?\"d\":\"e\""), "the letters");
        check(!d.contains("\"default\"") && !d.contains("\"edited\""), "the words are gone");
        check(d.indexOf("tone(face,k);c.drawCircle(tagX,tagY,tagR,face);") > 0, "a disc in the face colour");
        eq(0.12f, Theme.SIGN_TAG_R, "radius share");
        eq(1.4f, Theme.SIGN_TAG_TEXT, "letter size");
        check(Math.abs(Theme.SIGN_TAG_COS - Math.cos(Math.PI / 4)) < 1e-6, "cos 45");
        String edited = pins().flat("SignRenderer");
        check(edited.contains("hud?Theme.hudEdited:Theme.signEdited"), "the e keeps its colour");
        check(!pins().flat("SignRenderer").contains("DEFAULT_MARK_DROP*"), "nothing is drawn under the number any more");
    }

    static void a3() throws Exception {
        String r = pins().body("DriveController", "private void roll(RailState s, long now, boolean busy, boolean parked)", 1);
        check(r.contains("booleanmark=false;"), "no roll carries a mark");
        check(!r.contains("hudDefault") && !r.contains("hudEdited"), "the roll does not read the letters, so a badge switching on never steps a roll");
        check(draw().contains("rollRow(rollSlot,dd,s.roll.from,s.text,false)"), "the renderer's roll leaves no room either");
    }

    static void a4() throws Exception {
        String t = pins().flat("Theme");
        for (String pair : new String[] {"{signEdited,signFace}", "{hudEdited,hudFace}", "{hudMark,hudFace}"}) {
            check(t.contains(pair), "contrast pair " + pair);
        }
        String s = pins().flat("SettingsActivity");
        check(s.contains("\"Showd/ebadgeonthesign\""), "the row's label");
        check(Arrays.asList(SectionKeys.of(0)).contains(SettingsCodec.SIGN_BADGE), "Reset of Sources covers it");
    }

    /* ---------------------------------------------------------------- b: the double blink speed */

    /** The starts and ends of every pair a schedule gives in {@code until} ms of ON, sampled every 10 ms; a chime every {@code chimeEvery} ms when it is above 0. */
    private static List<long[]> pairs(int speed, long until, long chimeEvery, long lengthMs, long gapMs) {
        DoubleBlink b = new DoubleBlink();
        b.half(DoubleBlink.halfMs(speed));
        List<long[]> out = new ArrayList<>();
        long start = -1;
        for (long t = 0; t <= until; t += 10) {
            b.update(t, true, chimeEvery > 0, lengthMs, gapMs, false);
            if (chimeEvery > 0 && t % chimeEvery == 0) {
                b.chime(t);
            }
            boolean in = b.level(t) != DoubleBlink.NO_PAIR;
            if (in && start < 0) {
                start = t;
            } else if (!in && start >= 0) {
                out.add(new long[] {start, t});
                start = -1;
            }
        }
        return out;
    }

    static void b1() throws Exception {
        long[] want = {900, 750, 600, 450, 300};
        for (int speed = 1; speed <= 5; speed++) {
            eq(want[speed - 1], DoubleBlink.pairMs(DoubleBlink.halfMs(speed)), "pair length at speed " + speed);
            List<long[]> p = pairs(speed, 3000, 0, 500, 5000);
            check(!p.isEmpty(), "a pair at speed " + speed);
            eq(400L, p.get(0)[0], "the lead at speed " + speed);
            eq(want[speed - 1], p.get(0)[1] - p.get(0)[0], "the pair's length as played at speed " + speed);
        }
        // Dark, bright, dark, each a half
        DoubleBlink b = new DoubleBlink();
        b.half(DoubleBlink.halfMs(1));
        for (long t = 0; t <= 400; t += 10) {
            b.update(t, true, false, 500, 5000, false);
        }
        eq(0f, b.level(400 + 290), "dark in the first half, 300 ms at speed 1");
        eq(1f, b.level(400 + 300), "bright from 300");
        eq(1f, b.level(400 + 590), "still bright just before 600 at speed 1");
        eq(1f, b.level(400 + 599), "and in the last ms of the bright half");
        eq(0f, b.level(400 + 600), "dark again from 600");
        eq(DoubleBlink.NO_PAIR, b.level(400 + 900), "steady from 900");
        eq(1000L, Theme.DBL_FLOOR_MS, "the floor");
        eq(400L, Theme.DBL_LEAD_MS, "the lead");
        eq(DoubleBlink.halfMs(1), DoubleBlink.halfMs(-3), "a step under the range is the slowest");
        eq(DoubleBlink.halfMs(5), DoubleBlink.halfMs(9), "a step over the range is the fastest");
        // No pair of any speed reaches the floor
        for (int speed = 1; speed <= 5; speed++) {
            check(DoubleBlink.pairMs(DoubleBlink.halfMs(speed)) < Theme.DBL_FLOOR_MS, "pairs never overlap at speed " + speed);
        }
    }

    static void b2() throws Exception {
        eq("hud_dbl_speed", SettingsCodec.HUD_DBL_SPEED, "the key");
        eq(3, Theme.DBL_SPEED_DEFAULT, "the default step");
        eq(Arrays.toString(new long[] {300, 250, 200, 150, 100}), Arrays.toString(Theme.DBL_HALF_MS), "the half-lengths");
        eq(200L, DoubleBlink.halfMs(Theme.DBL_SPEED_DEFAULT), "Normal is today's timing");
        check(Arrays.asList(SettingsCodec.RESET_KEYS).contains(SettingsCodec.HUD_DBL_SPEED), "Reset all has it");
        int over = Arrays.asList(SettingsPages.NAMES).indexOf("Over-limit");
        check(Arrays.asList(SectionKeys.of(over)).contains(SettingsCodec.HUD_DBL_SPEED), "the Over-limit Reset clears it");
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        eq(3, SettingsCodec.stepped(m, SettingsCodec.HUD_DBL_SPEED, Theme.DBL_SPEED_MIN, Theme.DBL_SPEED_MAX, 1, Theme.DBL_SPEED_DEFAULT), "absent is 3");
        m.put(SettingsCodec.HUD_DBL_SPEED, 9);
        eq(5, SettingsCodec.stepped(m, SettingsCodec.HUD_DBL_SPEED, Theme.DBL_SPEED_MIN, Theme.DBL_SPEED_MAX, 1, Theme.DBL_SPEED_DEFAULT), "high is cut to 5");
        check(pins().flat("AppPrefs").contains("SettingsCodec.stepped(all(),SettingsCodec.HUD_DBL_SPEED,Theme.DBL_SPEED_MIN,Theme.DBL_SPEED_MAX,1,Theme.DBL_SPEED_DEFAULT)"), "the reader");
        // W4: the half is snapshotted when the pair is scheduled
        DoubleBlink b = new DoubleBlink();
        b.half(300);
        for (long t = 0; t <= 400; t += 10) {
            b.update(t, true, false, 500, 5000, false);
        }
        b.half(100);
        b.update(400 + 350, true, false, 500, 5000, false);
        eq(1f, b.level(400 + 350), "the running pair keeps its 300 ms halves");
        eq(0f, b.level(400 + 650), "and its second dark half");
        eq(DoubleBlink.NO_PAIR, b.level(400 + 900), "and ends at 900");
    }

    static void b3() throws Exception {
        List<long[]> p = pairs(1, 12000, 1000, 500, 500);
        check(p.size() >= 10, "pairs go on: " + p.size());
        for (int i = 1; i < p.size(); i++) {
            check(p.get(i)[0] - p.get(i - 1)[0] >= 1000, "pairs start at least 1000 ms apart at " + p.get(i)[0]);
            check(p.get(i)[0] - p.get(i - 1)[1] >= 100, "the steady part is at least 100 ms at " + p.get(i)[0]);
        }
        // P2: Slow keeps the sign dark 600 of every 1000 ms; the limit is readable for the other 400 (bright 300 + steady 100)
        long dark = 2 * DoubleBlink.halfMs(1);
        long readable = Theme.DBL_FLOOR_MS - dark;
        eq(600L, dark, "dark share of 1000 ms at Slow");
        check(readable >= 400, "the limit is readable for at least 400 ms of every 1000: " + readable);
        // The late-start tolerance follows the half, not a fixed 200
        String d = pins().body("DoubleBlink", "void update(long now, boolean on, boolean locked, long lengthMs, long gapMs, boolean returning)", 1);
        check(d.contains("schedule(now-due<half?due:now);"), "late start reads the half");
        check(!pins().flat("DoubleBlink").contains("DBL_OFF_MS") && !pins().flat("DoubleBlink").contains("DBL_ON_MS"), "no fixed halves left");
    }

    static void b4() throws Exception {
        String load = pins().body("DriveService", "private void loadLooks()", 1);
        check(load.contains("hudBlinkHalf=DoubleBlink.halfMs(prefs.hudDoubleBlinkSpeed());"), "loadLooks reads the speed");
        String refresh = pins().body("DriveService", "private void refresh()", 1);
        check(refresh.contains("controller.hudBlinkHalf(hudBlinkHalf);"), "each refresh gives it to the drive");
        check(pins().body("DriveController", "void hudBlinkHalf(long ms)", 1).contains("pairs.half(ms);"), "the drive passes it on");
        String v = pins().flat("VisualPage");
        check(v.contains("preview.blinkHalf(DoubleBlink.halfMs(prefs.hudDoubleBlinkSpeed()));floatpair=preview.pair("), "the HUD tile and the real HUD Preview read it before each pair");
        check(Applies.hudBlinkSpeedRow(true, true, true), "shown with all three on");
        check(!Applies.hudBlinkSpeedRow(true, true, false), "hidden with the switch off");
        check(!Applies.hudBlinkSpeedRow(false, true, true) && !Applies.hudBlinkSpeedRow(true, false, true), "hidden without the warning or its visual");
        String a = pins().flat("SettingsActivity");
        check(a.contains("\"Doubleblinkspeed\""), "the slider is there");
        check(a.contains("add(whenBlink(widgets.slider(\"Doubleblinkspeed\""), "under the switch, behind its rule");
        check(a.contains("Widgets.fixed(Theme.DBL_SPEED_DEFAULT)"), "the default tick is Normal");
    }

    /* ---------------------------------------------------------------- c: the joined tab line */

    static void c1() throws Exception {
        int n = SettingsPages.FEATURES.length;
        check(n >= 5, "the registry has its features: " + n);
        int[] lefts = new int[n];
        int[] rights = new int[n];
        for (int i = 0; i < n; i++) {
            lefts[i] = 100 + i * 130;
            rights[i] = lefts[i] + 120;
        }
        for (int open = 0; open < n; open++) {
            int[] spans = TabLine.spans(lefts, rights, open);
            int[] want = open == 0 ? new int[] {rights[0], rights[n - 1]} : open == n - 1 ? new int[] {lefts[0], lefts[n - 1]} : new int[] {lefts[0], lefts[open], rights[open], rights[n - 1]};
            eq(Arrays.toString(want), Arrays.toString(spans), "open tab " + open);
            // The line covers the gaps between the tabs
            for (int g = 0; g + 1 < n; g++) {
                int mid = rights[g] + 5;
                boolean covered = false;
                for (int k = 0; k + 1 < spans.length; k += 2) {
                    covered |= mid >= spans[k] && mid <= spans[k + 1];
                }
                check(covered, "the gap after tab " + g + " is under the line with tab " + open + " open");
            }
            // The break is exactly under the open tab
            int under = (lefts[open] + rights[open]) / 2;
            for (int k = 0; k + 1 < spans.length; k += 2) {
                check(!(under > spans[k] && under < spans[k + 1]), "nothing under the open tab " + open);
            }
        }
        eq(Arrays.toString(new int[] {lefts[0], rights[n - 1]}), Arrays.toString(TabLine.spans(lefts, rights, -1)), "none open: one whole line");
        eq(0, TabLine.spans(new int[0], new int[0], 0).length, "no tabs, no line");
        String draw = pins().body("TabLine", "protected void onDraw(Canvas canvas)", 1);
        check(draw.contains("lefts[i]=t.getLeft();rights[i]=t.getRight();") && draw.contains("Boolean.TRUE.equals(t.getTag())") && draw.contains("paint.setColor(Theme.folderLine);"),
                "it reads where the tabs are and which is open each time it draws, in the folder line colour");
        String a = pins().flat("SettingsActivity");
        check(a.contains("fitHeader();tabLine.invalidate();") && pins().body("SettingsActivity", "private void showFeature()", 1).contains("tabLine.invalidate();"), "a layout or a new open tab draws it again");
    }

    static void c2() throws Exception {
        String bg = pins().body("Ui", "private static Drawable tabBackground(Context c, int fill, boolean chosen, boolean feature)", 1);
        check(bg.contains("if(!chosen&&feature){LayerDrawablerest=newLayerDrawable(newDrawable[]{tabShape(c,fill,true)});rest.setLayerInset(0,0,0,0,-dp(c,Theme.FOLDER_BORDER_DP)-dp(c,Theme.FOLDER_BORDER_DP));returnrest;}if(!chosen){returntabShape(c,fill,feature);}"),
                "only a resting feature tab pushes its bottom stroke out of view; a resting folder tab is as it was");
        check(bg.contains("LayerDrawablejoined=newLayerDrawable(newDrawable[]{tabShape(c,fill,false)});"), "the Look page's chosen folder tab is as it was");
    }

    /* ---------------------------------------------------------------- d: the settings icon on the cards */

    static void d1() throws Exception {
        String sl = pins().flat("SpeedLimitActivity");
        String of = pins().body("SpeedLimitActivity", "private Runnable settingsOf(SettingsPages.Card c)", 1);
        check(of.contains("c.id==SettingsPages.CARD_SPEED){returnnewRunnable(){@Overridepublicvoidrun(){prefs.setSettingsPage(SettingsPages.speedPage(prefs.settingsPage()));startActivity(newIntent(SpeedLimitActivity.this,SettingsActivity.class));}};}"),
                "Speed limit opens its last page");
        check(of.contains("c.id==SettingsPages.CARD_HUD){returnopenPage(SettingsPages.LAYOUT);}"), "HUD opens Display > HUD layout");
        check(of.contains("c.id==SettingsPages.CARD_POWER||c.id==SettingsPages.CARD_TURN||c.id==SettingsPages.CARD_GEAR||c.id==SettingsPages.CARD_CHARGE||c.id==SettingsPages.CARD_BSM){returnopenPage(c.page);}"), "Power bar and Turn signals open their own page");
        check(of.contains("c.id==SettingsPages.CARD_SPRINT){returnopenPage(SettingsPages.SPRINT);}"), "Sprint opens its Settings tab (settings-tidy P4)");
        check(of.endsWith("returnnull;}"), "Car readings and the card that is not built have none");
        // charge-tracker C4: Gear tones is a card like the others, so its icon is the head's, from settingsOf (the pin above)
        check(!sl.contains("band.addView(Ui.gearButton(this,openPage(SettingsPages.GEAR))") && sl.contains("top.addView(Ui.gearButton(this,settings),at);"), "the Gear tones card ends with the head's icon, opening Gear tones");
        for (String gone : new String[] {"\"Adjust\"", "\"Settings\",false", "\"Setup\""}) {
            check(!sl.contains(gone), "the old button " + gone + " is gone");
        }
        String ui = pins().body("Ui", "static TextView gearButton(Context c, final Runnable action)", 1);
        check(ui.contains("finalintside=dp(c,Theme.APP_TOUCH_DP);finalintglyph=dp(c,Theme.CARD_GEAR_DP);"), "a 48 dp target around a 24 dp glyph");
        check(ui.contains("icons.gear(canvas,(side-glyph)/2f,(side-glyph)/2f,glyph,down[0]?Theme.accent:Theme.pageMuted);"), "muted, accent while pressed");
        eq(48, Theme.APP_TOUCH_DP, "the target");
        eq(24, Theme.CARD_GEAR_DP, "the glyph");
        check(ui.contains("setContentDescription(\"Settings\")") && ui.contains("action.run();"), "it is named and runs its action");
        // The icon's colours read on the page and the card in both modes (the contrast list holds pageMuted and accent on the surface)
        boolean muted = false;
        boolean accent = false;
        for (int[] pair : Theme.textPairs()) {
            muted |= pair[0] == Theme.pageMuted && pair[1] == Theme.surface;
            accent |= pair[0] == Theme.accent && pair[1] == Theme.surface;
        }
        check(muted && accent, "pageMuted and accent are held to 4.5:1 on the card");
    }

    static void d2() throws Exception {
        String card = pins().body("SpeedLimitActivity", "private LinearLayout card(SettingsPages.Card c)", 1);
        check(card.contains("LinearLayouttop=Ui.row(this);top.addView(head,Ui.weighted(this,1,false));LinearLayout.LayoutParamsat=Ui.wrap(this,true);at.gravity=Theme.GRAVITY_TOP;top.addView(Ui.gearButton(this,settings),at);card.addView(top,Ui.hubHead());"),
                "the icon is beside the head row at the top right, so the head row wrapping never drops it under the name");
        check(!card.contains("\"Testchime\""), "Test chime removed from Speed limit card header");
        for (String m : new String[] {"private void powerCard(LinearLayout card, int page)", "private void turnCard(LinearLayout card, int page)", "private void hudCard(LinearLayout card)"}) {
            String b = pins().body("SpeedLimitActivity", m, 1);
            check(!b.contains("button(buttons(card)"), m + " leaves no empty buttons row behind");
        }
        check(pins().body("SpeedLimitActivity", "private void turnCard(LinearLayout card, int page)", 1).contains("buttons(card).addView(Ui.switchRow(this,\"HUD\",signalsSwitch,flip(SettingsCodec.HUD_SIGNALS)));"), "the switch row keeps its place");
        check(pins().body("SpeedLimitActivity", "private void powerCard(LinearLayout card, int page)", 1).contains("toggles.addView(Ui.switchRow(this,\"HUD\",powerHudSwitch,flip(SettingsCodec.POWER_HUD)));"), "so does the Power bar's");
    }

    /* ---------------------------------------------------------------- f: the turn signals on the HUD */

    static void f1() throws Exception {
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        for (int size : new int[] {Theme.HUD_SIZE_MIN, 45, 100, Theme.HUD_SIZE_MAX}) {
            m.put(SettingsCodec.HUD_SIZE, size);
            eq("[35, 35]", Arrays.toString(HudArrows.size(m)), "fresh size at HUD size " + size);
        }
        eq(35, Theme.SIGNAL_ARROW_DEFAULT_W, "width");
        eq(35, Theme.SIGNAL_ARROW_DEFAULT_H, "height");
        eq(50, Theme.HUD_ARROW_DEFAULT_INSET, "50 px in");
        eq(20, Theme.HUD_ARROW_DEFAULT_DOWN, "20 px down");
        eq(ArrowShapes.CAR_STYLE, SignalLook.shape(new java.util.HashMap<String, Object>()), "Car style");
        check(HudArrows.resize(m, 100).isEmpty(), "a sign size change writes nothing");
        java.util.Map<String, Object> stored = new java.util.HashMap<>();
        stored.put(SettingsCodec.HUD_SIG_AW, 70);
        stored.put(SettingsCodec.HUD_SIG_AH, 50);
        eq("[70, 50]", Arrays.toString(HudArrows.size(stored)), "a stored size is kept (O6)");
        String t = pins().flat("TurnSignalsPage");
        check(t.contains("Widgets.fixed(Theme.SIGNAL_ARROW_DEFAULT_W),Widgets.withUnit(\"px\")") && t.contains("Widgets.fixed(Theme.SIGNAL_ARROW_DEFAULT_H),Widgets.withUnit(\"px\")"), "both ticks are at 35");
        check(!t.contains("HudArrows.size(HudPlaces.size("), "no tick follows the sign size");
    }

    static void f2() throws Exception {
        for (int gone : new int[] {1, 10}) {
            java.util.Map<String, Object> m = new java.util.HashMap<>();
            m.put(SettingsCodec.HUD_SIG_SHAPE, gone);
            eq(ArrowShapes.CAR_STYLE, SignalLook.shape(m), "stored " + gone + " reads as Car style");
            eq(ArrowShapes.CAR_STYLE, ArrowShapes.valid(gone), "valid(" + gone + ")");
            int[] box = {100, 50, 35, 35};
            ArrowShapes.Built b = ArrowShapes.build(gone, box, true);
            eq(Arrays.toString(HudArrows.shape(box, true)), Arrays.toString(b.pts), "id " + gone + " is drawn as Car style");
            check(!SettingsCodec.HUD_SIG_SHAPE.isEmpty() && m.get(SettingsCodec.HUD_SIG_SHAPE).equals(gone), "reading does not write the key");
            for (int id : ArrowShapes.ORDER) {
                check(id != gone, "the picker's list has no id " + gone);
            }
            for (String name : ArrowShapes.NAMES) {
                check(!name.equals("Current arrow") && !name.equals("Curved turn arrow"), "no name " + name);
            }
        }
        eq(11, ArrowShapes.ORDER.length, "eleven shapes");
        eq(ArrowShapes.ORDER.length, ArrowShapes.NAMES.length, "the names are parallel to the order");
        eq(13, ArrowShapes.ORDER[0] + 0, "Car style first");
        // Every other id, and the data indexed by id, is as it was
        eq(12, Theme.SIGNAL_SHAPE_KIND.length, "the data indexed by id is untouched");
        for (int id : ArrowShapes.ORDER) {
            eq(id, ArrowShapes.valid(id), "id " + id + " survives");
        }
        // Opening the page writes nothing: the picker only reads the shape
        String t = pins().flat("TurnSignalsPage");
        check(t.contains("returnSignalLook.shape(m());"), "the picker reads the shape through the Car style fallback");
    }

    /* ---------------------------------------------------------------- g: the chevron march */

    /** Every call a frame of the march makes on a stand-in canvas. */
    private static final class March implements SignalScene.Sink {
        final List<int[]> clips = new ArrayList<>();
        final List<float[]> ops = new ArrayList<>();
        final SignalScene scene;
        float dy;
        final int[] lastClip = {-1, -1};

        March(SignalScene scene) {
            this.scene = scene;
        }

        @Override
        public void save() {
        }

        @Override
        public void clip(int l, int t, int r, int b) {
            clips.add(new int[] {l, t, r, b});
        }

        @Override
        public void translate(float dx, float ty) {
            dy += Math.abs(ty);
        }

        @Override
        public void op(int side, int index) {
            ops.add(scene.side[side].ops[index].g);
            lastClip[side] = clips.size() - 1;
        }

        @Override
        public void restore() {
        }
    }

    private static SignalScene marchScene() {
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        m.put(SettingsCodec.HUD_SIG_LOOK, SignalLook.MARCH);
        int[][] ar = HudArrows.boxes(m, HudMode.STANDARD);
        return SignalScene.build(SignalSpec.of(m, HudMode.STANDARD), ar[0], ar[1]);
    }

    static void g1() throws Exception {
        SignalScene sc = marchScene();
        int cols = Theme.SIGNAL_MARCH_COLS;
        eq(3, cols, "three chevrons across each row");
        for (int side = 0; side < 2; side++) {
            SignalScene.Group g = sc.side[side];
            eq(SignalScene.MARCH, g.motion, "side " + side + " marches");
            check(g.ops.length > 0 && g.ops.length % cols == 0, "a whole number of rows of three: " + g.ops.length);
            for (int o = 0; o < g.ops.length; o++) {
                float[] p = g.ops[o].g;
                // Outward: the apex (middle point) is the outermost point, left for the left side, right for the right
                check(side == 0 ? p[2] < p[0] && p[2] < p[4] : p[2] > p[0] && p[2] > p[4], "side " + side + " op " + o + " points outward");
                // Never vertical: the two arms are mirror images about the apex's y, so the chevron is level
                check(Math.abs((p[1] + p[5]) / 2 - p[3]) < 0.01f && Math.abs(p[0] - p[4]) < 0.01f, "op " + o + " is level and upright");
            }
            // Within a row the inner chevron comes first and the others lie further out
            for (int o = 0; o + cols <= g.ops.length; o += cols) {
                for (int j = 1; j < cols; j++) {
                    float a = g.ops[o + j - 1].g[2];
                    float b = g.ops[o + j].g[2];
                    check(side == 0 ? b < a : b > a, "chevron " + j + " lies further out than " + (j - 1));
                }
            }
            // The reveal edges step outward as more are lit
            for (int j = 1; j < cols; j++) {
                check(side == 0 ? g.reveal[j] < g.reveal[j - 1] : g.reveal[j] > g.reveal[j - 1], "the lit part grows outward at " + j);
            }
        }
        // Frames: nothing moves up or down at any moment, and the lit part grows 1, 2, 3 then starts again
        int[] seen = new int[cols + 1];
        for (long t = 0; t < 2 * Theme.SIGNAL_MARCH_PERIOD_MS; t += 25) {
            March r = new March(sc);
            sc.play(r, t, t);
            eq(0f, r.dy, "no vertical move at " + t);
            seen[SignalScene.litColumns(t)]++;
            eq(sc.calls(true, true), r.ops.size(), "every operation is still drawn, as the count says, at " + t);
        }
        check(seen[1] > 0 && seen[2] > 0 && seen[3] > 0 && seen[0] == 0, "1, 2 and 3 chevrons lit in turn: " + Arrays.toString(seen));
        eq(1, SignalScene.litColumns(0), "the inner one first");
        eq(3, SignalScene.litColumns(Theme.SIGNAL_MARCH_PERIOD_MS - 1), "all three last");
        eq(1, SignalScene.litColumns(Theme.SIGNAL_MARCH_PERIOD_MS), "and round again");
        eq(0f, SignalScene.offset(sc.side[0], 400), "the march has no offset");
        // The clip of each frame grows outward: the left side's edge moves left, the right side's right
        March first = new March(sc);
        sc.play(first, 10, 10);
        March last = new March(sc);
        sc.play(last, Theme.SIGNAL_MARCH_PERIOD_MS - 10, Theme.SIGNAL_MARCH_PERIOD_MS - 10);
        int[] l1 = first.clips.get(first.clips.size() - 1);
        int[] l2 = last.clips.get(last.clips.size() - 1);
        check(first.clips.size() == last.clips.size() && first.clips.size() > 0, "same number of clips");
        String sceneSrc = pins().flat("SignalScene");
        check(!sceneSrc.contains("s.translate(0,off);"), "no translate along y in the scene");
        check(l1 != null && l2 != null, "clips recorded");
        // Each side's own reveal edge: the left side's clip starts at the edge and ends at its box's right; the right side's starts at its box's left and ends at the edge
        for (long t : new long[] {10, Theme.SIGNAL_MARCH_PERIOD_MS / 2, Theme.SIGNAL_MARCH_PERIOD_MS - 10}) {
            March r = new March(sc);
            sc.play(r, t, t);
            for (int i = 0; i < 2; i++) {
                SignalScene.Group g = sc.side[i];
                int e = Math.round(g.reveal[SignalScene.litColumns(t) - 1]);
                int[] b = g.bounds;
                int[] want = i == 0 ? new int[] {e, b[1], b[2], b[3]} : new int[] {b[0], b[1], e, b[3]};
                check(r.lastClip[i] >= 0, "side " + i + " drew at " + t);
                eq(Arrays.toString(want), Arrays.toString(r.clips.get(r.lastClip[i])), "side " + i + " clip at " + t);
            }
        }
    }

    /* ---------------------------------------------------------------- e: the HUD / Screen switch */

    private static PositionTargets.Room room() {
        return new PositionTargets.Room() {
            @Override
            public int[] area() {
                return new int[] {2400, 1274, 0, 0};
            }

            @Override
            public float density() {
                return 1.5f;
            }
        };
    }

    static void e1() throws Exception {
        for (int item = 0; item < 2; item++) {
            final PositionTests.Mem store = new PositionTests.Mem();
            final boolean sign = item == 0;
            PositionPad.Source hud = () -> PositionTargets.of(store, HudMode.STANDARD, sign ? PositionTargets.ITEM_SIGN : PositionTargets.ITEM_POWER);
            PositionPad.Source screen = () -> sign ? new PositionTargets.Rail(store, room()) : new PositionTargets.Floating(store, room());
            PadSides sides = new PadSides(hud, screen, true, "");
            eq("HUD", sides.label(), "starts on the HUD");
            check(!sides.dimmed() && "".equals(sides.line()), "a switch with two sides is not dimmed");
            PositionTarget t = sides.source().get();
            String[] hudKeys = t.keys();
            int[] at = t.at();
            t.put(at[0] + 7, at[1] + 5);
            Map<String, Object> afterHud = new HashMap<>(store.read());
            check(!afterHud.isEmpty(), "the HUD step wrote its keys");
            check(sides.flip(), "a tap flips");
            eq("Screen", sides.label(), "the chip now says Screen");
            PositionTarget other = sides.source().get();
            for (String k : other.keys()) {
                check(!Arrays.asList(hudKeys).contains(k), "no key shared with the HUD target: " + k);
            }
            check(!other.owner().equals(t.owner()) || !Arrays.equals(other.keys(), hudKeys), "an Undo after the switch is the Screen target's own");
            int[] was = other.at();
            other.put(was[0] + 11, was[1] + 13);
            for (String k : hudKeys) {
                eq(String.valueOf(afterHud.get(k)), String.valueOf(store.read().get(k)), "a Screen step never writes the HUD key " + k);
            }
            check(!store.read().equals(afterHud), "the Screen step wrote its own keys");
            Map<String, Object> before = new HashMap<>(store.read());
            check(sides.flip(), "and back");
            eq("HUD", sides.label(), "HUD again");
            eq(before.toString(), store.read().toString(), "a switch writes nothing");
        }
        PadSides screenFirst = new PadSides(() -> null, () -> null, false, "");
        eq("Screen", screenFirst.label(), "a Screen page opens on Screen");
        check(!screenFirst.onHud(), "not on the HUD");
    }

    static void e2() throws Exception {
        PadSides turn = new PadSides(() -> null, null, true, "Turn signals show on the HUD only");
        check(turn.dimmed(), "dimmed");
        eq("Turn signals show on the HUD only", turn.line(), "its line");
        check(!turn.flip(), "a tap does nothing");
        eq("HUD", turn.label(), "still HUD");
        check(turn.onHud(), "still on the HUD");
        check(new PadSides(() -> null, null, false, "x").onHud(), "a one-sided item never starts on Screen");
        String pad = pins().body("PositionPad", "void sides(PadSides s, Runnable switched)", 1);
        check(pad.contains("Ui.enable(chip,!sides.dimmed())") && pad.contains("Ui.say(chipLine,s.line())"), "the chip is dimmed and the line shown from PadSides");
        pins().times("TurnSignalsPage", "layoutPage,null,false,\"Turn signals show on the HUD only\"", 1);
    }

    static void e3() throws Exception {
        PositionTests.Mem store = new PositionTests.Mem();
        new PositionTargets.Sign(store, HudMode.STANDARD).put(100, 100);
        PositionTests.Rig rig = new PositionTests.Rig(() -> new PositionTargets.Sign(store, HudMode.STANDARD));
        PositionHold hold = new PositionHold(rig);
        eq(PositionHold.MOVED, hold.press(1, 0, 0), "a finger is on an arrow");
        check(hold.held(), "held");
        hold.release();
        check(!hold.held(), "the hold ended");
        eq(1, rig.lifts, "its Undo entry closed once");
        check(!hold.tick(500), "and a late timer tick moves nothing");
        eq(1, rig.steps.size(), "no step after the switch");
        String flip = pins().body("PositionPad", "void flip()", 1);
        check(flip.indexOf("release();") >= 0 && flip.indexOf("release();") < flip.indexOf("sides.flip()"), "the pad releases before it flips");
        check(flip.contains("source=sides.source();"), "W13: after a switch the pad's own source is the other side's, so its steps and Undo keys are that side's");
        check(pins().body("PositionPad", "private void touchBegins()", 1).contains("PositionTargett=source.get();") && pins().body("PositionPad", "private void touchEnds()", 1).contains("PositionTargett=source.get();"), "W13: an Undo entry is made from the side the pad moves");
        String release = pins().body("PositionPad", "void release()", 1);
        check(release.contains("every.stop();") && release.contains("Anim.cancel(begin);") && release.contains("core.release();"), "release stops the repeat timer and the pending start");
        String hudSrc = pins().flat("HudPosition");
        check(hudSrc.contains("if(!wanted||!pad.onHud()){own.close();"), "the HUD window closes on the Screen side");
        check(hudSrc.contains("if(pad.onHud()){push(HudModes.Move.NONE);"), "a Screen step does not push to the HUD");
    }

    static void e4() throws Exception {
        SourcePins p = pins();
        p.times("HudPosition", "pad.sides(newPadSides(hud,screen,!startOnScreen,noScreen)", 1);
        check(p.flat("HudPage").contains("PositionTargets.Rail(PositionTargets.store(prefs),PositionTargets.roomOf(context));}},false,\"\")"), "Speed limit > HUD: Rail on the other side");
        String act = p.flat("SettingsActivity");
        check(act.contains("PositionTargets.Floating(PositionTargets.store(prefs),floatRoom());}},false,\"\")"), "Power bar > HUD: Floating on the other side");
        check(act.contains("screenPad(PositionTargets.ITEM_SIGN,") && act.contains("screenPad(PositionTargets.ITEM_POWER,"), "the two Screen pages");
        check(act.contains("layoutOpener(),screen,true,\"\")"), "a Screen page opens on Screen");
        check(!act.contains("newPositionPad("), "no pad is made without the switch");
        check(p.flat("LayoutPage").contains("newPositionPad(") && !p.flat("LayoutPage").contains(".sides("), "Display > Layout keeps its pad with no switch (O4)");
    }

    static void e5() throws Exception {
        SourcePins p = pins();
        String flip = p.body("PositionPad", "void flip()", 1);
        check(flip.contains("showSub();") && flip.indexOf("showSub();") < flip.indexOf("switched.run()"), "a switch changes the sub-line");
        check(p.body("PositionPad", "private void showSub()", 1).contains("sub.setText(Ui.label(onHud()?subHud:subScreen));"), "the sub-line is the side's own");
        check(p.flat("HudPage").contains("pad.subtitle(Widgets.subOf(wide),"), "Speed limit > HUD");
        eq(3, SourcePins.count(p.flat("SettingsActivity"), "subtitle(Widgets.subOf("), "Power bar > HUD, Power bar > Screen, Speed limit > Screen");
        check(!p.flat("TurnSignalsPage").contains("subtitle("), "Turn signals has no Screen side, so one sub-line");
        check(p.flat("Widgets").contains("staticTextViewsubOf(LinearLayoutcard)"), "the helper");
    }

    /* ---------------------------------------------------------------- h: Limit change */

    private static SignRest.Config fade(boolean on, int sec) {
        return new SignRest.Config(false, false, 50, 5, on, 40, sec);
    }

    static void h1() throws Exception {
        long hold = Theme.LIMIT_DEMO_HOLD_MS;
        eq("[60, 80, 100, 80, 60]", Arrays.toString(Theme.LIMIT_DEMO_SCRIPT), "the script");
        eq(2000L, hold, "each held 2 s");
        for (int style : new int[] {SignRoll.ONE_STEP, SignRoll.THROUGH}) {
            LimitDemo d = new LimitDemo();
            SignRest.Config off = fade(false, 5);
            d.play(style, new SignRest.Config[] {off, off}, new int[] {100, 100}, 0);
            String[] want = {"60", "80", "100", "80", "60"};
            for (int i = 0; i < 5; i++) {
                eq(want[i], d.text(i * hold + 1500, "x"), "step " + i + " shows");
                check(d.active(i * hold + 1500), "active in step " + i);
                if (i >= 1) {
                    check(d.roll(i * hold + 10) != null, "style " + style + ": step " + i + " rolls in");
                } else {
                    check(d.roll(10) == null, "the first number does not roll");
                }
                check(d.roll(i * hold + 1900) == null, "style " + style + " holds after the roll at step " + i);
                eq(1f, d.level(false, i * hold + 1500), "fade off: the screen sign stays full");
                eq(1f, d.level(true, i * hold + 1500), "fade off: the HUD sign stays full");
            }
            check(!d.active(5 * hold), "over after the fifth hold");
            eq("x", d.text(5 * hold, "x"), "and the tile shows the rest number again");
        }
        LimitDemo f = new LimitDemo();
        f.play(SignRoll.ONE_STEP, new SignRest.Config[] {fade(true, 5), fade(false, 5)}, new int[] {100, 100}, 0);
        float dim = 1;
        float back = 1;
        for (long t = 0; t < 5 * hold; t += 25) {
            float l = f.level(false, t);
            check(l <= 1f && l >= 0.4f - 0.001f, "within 40 to 100 percent at " + t + ": " + l);
            if (t == 1900) {
                dim = l;
            }
            if (t == hold + 600) {
                back = l;
            }
            eq(1f, f.level(true, t), "the HUD place has no fade");
        }
        check(dim < 1f, "dimmed by the end of the first hold: " + dim);
        check(back > dim, "and coming back after the change: " + back + " vs " + dim);
        f.stop();
        check(!f.active(100), "a stop ends it");
        eq(1f, f.level(false, 100), "full again");
        check(LimitDemo.shortened(fade(true, 5)), "a 5 s wait is shortened");
        check(!LimitDemo.shortened(fade(true, Theme.LIMIT_DEMO_SAME_S)), "a 1 s wait is not");
        check(!LimitDemo.shortened(fade(false, 5)), "no fade, no note");
    }

    static void h2() throws Exception {
        SourcePins p = pins();
        String v = p.flat("VisualPage");
        check(v.contains("rollSample.stop();limitDemo.stop();hudFound="), "building the page (a Reset, an Undo, leaving) ends it");
        check(p.body("VisualPage", "void rollSample()", 1).contains("limitDemo.stop();"), "a Number change tap ends it, so it never plays a stale roll style");
        check(p.body("VisualPage", "void togglePreview()", 1).contains("limitDemo.stop();"), "a starting Preview ends it");
        String change = p.body("VisualPage", "void limitChange()", 1);
        check(change.contains("!preview.running()&&!DriveService.warningShown()"), "a running Preview or a real warning wins");
        check(change.contains("prefs.signRoll()") && change.contains("prefs.signRest(false),prefs.signRest(true)"), "the roll and fade are read when it starts");
        check(p.body("VisualPage", "private void sampleFrame()", 1).contains("DriveService.warningShown()||DriveService.running()!=demoDriving"), "a warning or the drive starting or stopping ends it");
        check(v.contains("limitDemo.level(false,now)") && v.contains("limitDemo.level(true,now)"), "both tiles take the fade");
        String act = p.flat("SettingsActivity");
        check(act.contains("visual.limitChange();") && act.contains("visual.limitControls(limit,limitNote);"), "the button under Preview");
        eq(1, SourcePins.count(act, "Ui.button(this,\"\u25b6Limitchange\""), "one button");
        check(v.contains("Thefadewaits"), "the tile says its fade wait is shortened (P4)");
    }

    static void h3() throws Exception {
        SourcePins p = pins();
        check(p.flat("SettingsActivity").contains("visual.limitVisible(page!=SettingsPages.RAIL);"), "the page change shows it everywhere but Rail");
        String v = p.body("VisualPage", "void limitVisible(boolean on)", 1);
        check(v.contains("if(!on){limitDemo.stop();limitLine();}") && v.contains("limitButton.setVisibility(on?View.VISIBLE:View.GONE);") && v.contains("limitNote.setVisibility(on?View.VISIBLE:View.GONE);"), "hiding ends a running demo and hides the note too");
    }
}
