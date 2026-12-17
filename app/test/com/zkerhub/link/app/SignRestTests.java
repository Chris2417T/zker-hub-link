package com.zkerhub.link.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Brief builder-01 of sign-fade (SF1, SF3; sign-no-limit NL1, NL3; sign-roll/reports/designer-01.md rows F1-F29 and L1-L18, refuter-02 attack
 * rows 1-16, 21-23 and 25, without the roll): the sign's rest. The rules run on the JVM through {@link SignRest} and the real
 * {@link DriveController}; the rail, the HUD window and the service cannot run here, so they are pinned by source. Rows only a car or the emulator
 * covers: a real finger, drag and tap under 500 ms (13), the day and night restyle, a Preview over a faded sign, a Settings page recreated during a
 * sample (21, 22), the look of any fade (F1, F9, F20, F22, F26 by eye) and the rows of Settings (24, not built here).
 */
public final class SignRestTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    private interface Body {
        void run() throws Exception;
    }

    private static final double PIE_LAT = 1.3393659;
    private static final double PIE_LON = 103.6799249;

    public static void main(String[] args) throws Exception {
        runAll(java.nio.file.Paths.get(args[0]));
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("F1, F6, F7, F8: not over, same limit and both; the lower wins; 800 ms down", SignRestTests::fadeTimers);
        run("F9, F10, F11, F23: a new number or a mismatch wakes (300 ms up, timers restart); the same number and a live slider do not", SignRestTests::wakes);
        run("F12, F13, O11, O16: a hold is full and shown, the timers start when it ends; the tab is never faded", SignRestTests::holds);
        run("F14, F15, P2: the floor is 10 % of the whole sign; hiding is not held to it", SignRestTests::floor);
        run("F17, F27: no speed holds N; the speed flipping over and under never fades", SignRestTests::speedRules);
        run("F19, F20, F21, F26, row 14, 15: invisible places wake on return; no frames while idle or unseen", SignRestTests::visibility);
        run("F24, F25, L3, row 9: a gap under 3 s changes nothing; over 3 s the fade lets go; alternating limits and dashes", SignRestTests::gaps);
        run("L1, L2, L4, L5, L8, L11, L13, L15a: hide after 3 s, 800 ms; back at once and full; a hold and the tab show the dash", SignRestTests::hide);
        run("row 11, L14, L15, O17: invisible for P or a switch, the clocks run on, so the way back shows no flash; P-hide and no-limit hide are two flags", SignRestTests::hiddenWays);
        run("HF2: a camera alert brings the sign to full and keeps it, the waits start when it ends; a sign hidden for no limit stays hidden", SignRestTests::cameraAlert);
        run("HF2: the drive gives the alert to the HUD's place only, read in the same refresh, for every way an alert is not drawn there", SignRestTests::cameraWired);
        run("HF3: every way back to full takes the 300 ms fade in, with no step of more than its share", SignRestTests::fadesIn);
        run("row 4, F2-F5: a drive with every option on gives the warning, pulse, grow, caution and chime of a drive with none; the sign is full in the same state", SignRestTests::warningsEqual);
        run("row 5, F18, row 6, F28: over with the switches off is full; no speed the engine would use is not over", SignRestTests::overRules);
        run("row 7, 8, L10: over while hidden is full in the same refresh; a limit lost while ON waits for the warning and caution to end, then 3 s", SignRestTests::warnFirst);
        run("row 10, L6: a stale limit counts as none from that moment: dash at stale, gone 3 s and 0.8 s after", SignRestTests::stale);
        run("row 25, L18: every option off equals no rest at all, and a new drive starts at full", SignRestTests::allOff);
        run("row 1, 2, 3: hudSign and sameLook compare fade and hide; the HUD copy keeps its own", SignRestTests::stateTrap);
        run("row 4, 12, 13, 22, F29: the border, edge, tab and list signs never read the fade; the level is the rest's alone", SignRestTests::drawingPins);
        run("row 13, 14, 16, 21, 25, P7, P8: the service wiring: a touch event, keys read per tick, places, frames, one object per drive", SignRestTests::servicePins);
        run("row 23: 14 keys, absent is off, damaged is the default or clamped, no collision, in Reset all and in the right sections", SignRestTests::keys);
        System.out.println("sign rest: " + passed + " passed");
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " sign rest cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   sign rest " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL sign rest " + name + ": " + t);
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

    /* ---- the rest on its own ---- */

    private static SignRest.Config cfg(boolean hide, boolean not, int notPct, int notSec, boolean same, int samePct, int sameSec) {
        return new SignRest.Config(hide, not, notPct, notSec, same, samePct, sameSec);
    }

    private static final SignRest.Config N5_60 = cfg(false, true, 60, 5, false, 40, 30);
    private static final SignRest.Config S30_40 = cfg(false, false, 60, 5, true, 40, 30);
    private static final SignRest.Config BOTH = cfg(false, true, 60, 5, true, 40, 30);
    private static final SignRest.Config HIDE = cfg(true, false, 60, 5, false, 40, 30);
    private static final SignRest.Config ALL = cfg(true, true, 60, 5, true, 40, 30);

    /** One place with a clock: a limit of 60 known, a speed of 55, nothing over. */
    private static final class Rest {
        final SignRest r = new SignRest();
        final SignRest.Input in = new SignRest.Input();
        long t = 1000;

        Rest(SignRest.Config c) {
            in.config = c;
            in.limitKnown = true;
            in.number = "60";
            in.speedKnown = true;
            r.step(t, in);
        }

        Rest go(long ms) {
            t += ms;
            r.step(t, in);
            return this;
        }

        /** Steps every 100 ms for {@code ms}. */
        Rest run(long ms) {
            for (long i = 0; i < ms; i += 100) {
                go(100);
            }
            return this;
        }

        float level() {
            return r.level();
        }
    }

    static void fadeTimers() {
        Rest a = new Rest(N5_60);
        a.run(4900);
        near(1, a.level(), "F1: full before T_N");
        a.run(400);
        check(a.level() < 1 && a.level() > 0.6, "F1: on its way down 0.4 s after T_N: " + a.level());
        a.run(600);
        near(0.6, a.level(), "F1: at its level 800 ms after T_N");
        Rest s = new Rest(S30_40);
        s.run(29900);
        near(1, s.level(), "F6: full before T_S");
        s.run(1000);
        s.run(1000);
        near(0.4, s.level(), "F6: down to F_S");
        Rest b = new Rest(BOTH);
        b.run(6000);
        near(0.6, b.level(), "F7: 60 % at 5 s");
        b.run(25000);
        near(0.4, b.level(), "F7: 40 % at 30 s");
        Rest c = new Rest(cfg(false, true, 20, 5, true, 80, 5));
        c.run(7000);
        near(0.2, c.level(), "F8: both met, the lower");
        Rest off = new Rest(SignRest.Config.OFF);
        off.run(400000);
        near(1, off.level(), "off: never fades");
        check(!off.r.hidden() && !off.r.active(), "off: not hidden, no frames");
    }

    static void wakes() {
        Rest a = new Rest(BOTH);
        a.run(10000);
        near(0.6, a.level(), "faded");
        a.in.number = "80";
        a.go(0);
        a.go(150);
        check(a.level() > 0.6 && a.level() < 1, "F9: on its way up");
        a.go(150);
        near(1, a.level(), "F9: up in 300 ms");
        a.run(4600);
        near(1, a.level(), "F9: the timers started again at the change");
        a.run(1500);
        near(0.6, a.level(), "F9: faded again 5 s after the change");
        // F10: the same number again is no wake (the mark, day and night, HUD mode are not inputs)
        a.in.number = "80";
        a.run(1000);
        near(0.6, a.level(), "F10: the same number is no wake");
        a.in.mismatch = true;
        a.go(0);
        a.go(300);
        near(1, a.level(), "F11: a mismatch wakes");
        a.in.mismatch = false;
        a.run(6000);
        near(0.6, a.level(), "F11: and the clocks start again");
        // F23: a slider moved while faded never wakes; an option off rises in 300 ms; a condition met when an option is switched on fades at once
        for (int pct = 10; pct <= 90; pct += 10) {
            a.in.config = cfg(false, true, pct, 5, true, 40, 30);
            a.go(1000);
            check(a.level() < 1 || pct == 90, "F23: slider at " + pct + " never wakes: " + a.level());
        }
        a.in.config = SignRest.Config.OFF;
        a.go(0);
        a.go(150);
        check(a.level() > 0.1 && a.level() < 1, "F23: off, on its way up");
        a.go(150);
        near(1, a.level(), "F23: off, full in 300 ms");
        a.in.config = N5_60;
        a.go(100);
        a.go(900);
        near(0.6, a.level(), "F23: on again, a condition already met fades at once (no wake)");
    }

    static void holds() {
        Rest a = new Rest(BOTH);
        a.run(10000);
        a.in.hold = true;
        a.go(0);
        a.go(300);
        near(1, a.level(), "F12: held, full");
        a.run(20000);
        near(1, a.level(), "F12: held for long, still full");
        a.in.hold = false;
        a.run(4800);
        near(1, a.level(), "F12: the timers start when the hold ends");
        a.run(1500);
        near(0.6, a.level(), "F12: and fade after");
        // The place with no hold stays faded while this one is held
        Rest h = new Rest(BOTH);
        h.run(10000);
        near(0.6, h.level(), "F12: the HUD, no hold, stays faded");
        // F13: the hidden tab is a hold: full, and on the reveal the timers start again
        Rest tab = new Rest(BOTH);
        tab.run(10000);
        tab.in.hold = true;
        tab.run(1000);
        near(1, tab.level(), "F13: the tab is full always");
        tab.in.hold = false;
        near(1, tab.go(100).level(), "F13: the reveal is full");
        tab.run(2000);
        near(1, tab.level(), "F13: and the timers started again");
    }

    static void floor() {
        Rest a = new Rest(cfg(false, true, 10, 1, false, 40, 30));
        a.in.opacity = 30;
        a.run(3000);
        near(0.10, a.level() * 0.30, "F14: Opacity 30 and fade-to 10 draws 10 %, not 3 %");
        Rest b = new Rest(cfg(false, true, 60, 1, false, 40, 30));
        b.in.opacity = 50;
        b.run(3000);
        near(0.30, b.level() * 0.50, "F15: Opacity 50, 60 % draws 30 %");
        Rest c = new Rest(cfg(false, true, 10, 1, false, 40, 30));
        c.run(3000);
        near(0.10, c.level(), "full Opacity, 10 % draws 10 %");
        // Hiding is not held to the floor
        Rest h = new Rest(HIDE);
        h.in.opacity = 30;
        h.in.limitKnown = false;
        h.run(5000);
        near(0, h.level(), "hiding goes to 0, not to the floor");
    }

    static void speedRules() {
        Rest a = new Rest(BOTH);
        a.in.speedKnown = false;
        a.run(10000);
        near(1, a.level(), "F17: no speed, N holds full");
        a.run(25000);
        near(0.4, a.level(), "F17: S fades on time with no speed");
        Rest f = new Rest(N5_60);
        for (int i = 0; i < 60; i++) {
            f.in.over = i % 2 == 1;
            f.go(1000);
            near(1, f.level(), "F27: 60, 61, 60 each second, never fades, step " + i);
        }
    }

    static void visibility() {
        Rest a = new Rest(BOTH);
        a.run(10000);
        a.in.visible = false;
        a.run(5000);
        check(!a.r.active(), "row 14: nothing moves where it is not seen");
        a.in.visible = true;
        a.go(0);
        a.go(300);
        near(1, a.level(), "F19, F20: full on the return");
        a.run(4600);
        near(1, a.level(), "F19: and the timers start again");
        a.run(1500);
        near(0.6, a.level(), "F19: faded 5 s after");
        // Row 14: a ramp under way where nothing is seen needs no frames
        Rest b = new Rest(N5_60);
        b.run(5100);
        check(b.r.active(), "the fade is moving");
        b.in.visible = false;
        b.go(100);
        check(!b.r.active(), "row 14: not moving when no place draws it");
        // Row 15, F26: waiting for T_N, T_S or 3 s needs no frames
        Rest w = new Rest(BOTH);
        w.run(4000);
        check(!w.r.active(), "row 15: waiting on T_N is no motion");
        w.run(2000);
        w.run(1000);
        check(!w.r.active(), "F26: faded and idle, no frames");
        Rest l = new Rest(HIDE);
        l.in.limitKnown = false;
        l.run(2500);
        check(!l.r.active(), "row 15: waiting on the 3 s is no motion");
        l.run(500);
        l.run(300);
        check(l.r.active() && l.level() < 1, "while it goes, frames");
        l.run(800);
        check(!l.r.active() && l.r.hidden(), "gone, no frames");
        // F21: a new drive is a new object
        Rest fresh = new Rest(BOTH);
        near(1, fresh.level(), "F21: a new drive starts at full");
        fresh.run(4900);
        near(1, fresh.level(), "F21: with both timers at 0");
    }

    static void gaps() {
        Rest a = new Rest(BOTH);
        a.run(10000);
        near(0.6, a.level(), "faded");
        a.in.limitKnown = false;
        a.run(2000);
        near(0.6, a.level(), "F24: a 2 s gap changes nothing");
        a.in.limitKnown = true;
        a.run(500);
        near(0.6, a.level(), "F24: the same number back is no wake");
        // F25: over 3 s with no limit and hideNoLimit off, fade options still dim the dash; a real limit returning wakes it
        Rest b = new Rest(BOTH);
        b.run(10000);
        b.in.limitKnown = false;
        b.run(2800);
        near(0.6, b.level(), "L3: 2.8 s still faded");
        b.run(1500);
        near(0.6, b.level(), "F25: gap over 3 s with fade on still keeps the dash faded");
        check(!b.r.hidden(), "F25: with hiding off it is not hidden");
        b.in.limitKnown = true;
        b.run(4800);
        near(1, b.level(), "F25: the number back wakes: timers start again");
        b.run(1500);
        near(0.6, b.level(), "F25: and fades 5 s later");
        // Dash from drive start also fades after the configured wait when fade options are on
        Rest dash = new Rest(BOTH);
        dash.in.limitKnown = false;
        dash.run(6000);
        near(0.6, dash.level(), "dash with no limit fades after notSec when fadeNot is on");
        // Row 9: alternating 60 / dash every second never lets go; 60 -> dash -> 80 is a wake
        Rest c = new Rest(cfg(true, true, 60, 5, false, 40, 30));
        for (int i = 0; i < 30; i++) {
            c.in.limitKnown = i % 2 == 0;
            c.go(1000);
            check(!c.r.hidden(), "row 9: alternating, never hidden, step " + i);
        }
        Rest d = new Rest(BOTH);
        d.run(10000);
        d.in.limitKnown = false;
        d.run(1000);
        d.in.limitKnown = true;
        d.in.number = "80";
        d.go(0);
        d.go(300);
        near(1, d.level(), "row 9: 60 -> dash -> 80 wakes");
    }

    static void hide() {
        Rest a = new Rest(HIDE);
        a.in.limitKnown = false;
        a.run(2900);
        near(1, a.level(), "L3: 2.9 s, still shown");
        check(!a.r.hidden() && !a.r.active(), "L3: no motion yet");
        a.run(300);
        check(a.level() < 1 && a.r.active(), "L3: 3.1 s starts to go");
        a.run(800);
        near(0, a.level(), "L1: gone 800 ms later");
        check(a.r.hidden(), "L1: hidden");
        // L2, L4 as amended by HF3: a limit brings it back from that refresh on, with the fade in
        a.in.limitKnown = true;
        a.in.number = "70";
        a.go(0);
        check(a.r.active(), "L2: on its way in the very refresh, with frames");
        a.go(150);
        check(a.level() > 0.1 && a.level() < 1 && !a.r.hidden(), "L2: shown and half way: " + a.level());
        a.go(150);
        near(1, a.level(), "L2: full after the fade in");
        check(!a.r.active(), "L2: and no frames after it");
        Rest b = new Rest(HIDE);
        b.in.limitKnown = false;
        b.run(3500);
        check(b.level() > 0 && b.level() < 1, "L4: on its way away");
        b.in.limitKnown = true;
        float was = b.level();
        b.go(0);
        near(was, b.level(), "L4: a limit back starts from where the sign is, with no jump");
        b.go(300);
        near(1, b.level(), "L4: and is full after the fade in");
        // L8: a guessed 50 is a known limit
        Rest d = new Rest(HIDE);
        d.in.number = "50";
        d.run(60000);
        near(1, d.level(), "L8: a known limit never hides");
        // L11, O16: a finger shows the dash, and it goes 3 s after
        Rest f = new Rest(HIDE);
        f.in.limitKnown = false;
        f.run(5000);
        near(0, f.level(), "gone");
        f.in.hold = true;
        f.go(0);
        f.go(300);
        near(1, f.level(), "L11: a finger shows the dash");
        f.in.hold = false;
        f.run(2800);
        near(1, f.level(), "L11: 3 s after the finger it is still shown");
        f.run(2000);
        near(0, f.level(), "L11: and goes");
        // L15a: a drive start with no limit shows the dash 3 s, then it goes
        Rest g = new Rest(HIDE);
        g.in.limitKnown = false;
        near(1, g.level(), "L15a: the dash at a drive start");
        g.run(4000);
        near(0, g.level(), "L15a: then gone");
        // L5: the tab never hides
        Rest t = new Rest(HIDE);
        t.in.limitKnown = false;
        t.in.hold = true;
        t.run(10000);
        near(1, t.level(), "L5: the tab shows the dash as today");
        // L13: HIDE on one place only: the other place (OFF) is untouched
        Rest h = new Rest(SignRest.Config.OFF);
        h.in.limitKnown = false;
        h.run(10000);
        near(1, h.level(), "L13: the place with the option off is shown");
    }

    static void cameraAlert() {
        Rest a = new Rest(BOTH);
        a.run(40000);
        near(0.4, a.level(), "faded");
        a.in.alert = true;
        a.go(0);
        a.go(150);
        check(a.level() > 0.4 && a.level() < 1 && a.r.active(), "HF2: on its way up");
        a.go(150);
        near(1, a.level(), "HF2: full");
        a.run(90000);
        near(1, a.level(), "HF2: full for as long as the alert shows");
        a.in.alert = false;
        a.run(4800);
        near(1, a.level(), "HF2: the waits start when the alert ends");
        a.run(1500);
        near(0.6, a.level(), "HF2: and then it fades again");
        // the alert on its own number change, and on a dash: no limit stays hidden
        Rest h = new Rest(ALL);
        h.in.limitKnown = false;
        h.run(5000);
        check(h.r.hidden(), "gone for no limit");
        h.in.alert = true;
        h.run(2000);
        check(h.r.hidden(), "HF2: an alert brings no dash back");
        h.in.limitKnown = true;
        h.go(0);
        h.go(300);
        near(1, h.level(), "a limit back during the alert is full");
        Rest o = new Rest(SignRest.Config.OFF);
        o.in.alert = true;
        o.run(1000);
        check(o.level() == 1 && !o.r.active(), "with the options off an alert changes nothing");
    }

    private static CameraState cam(boolean active, boolean muted, boolean hudShow) {
        return new CameraState(active, 1, CameraFile.TYPE_FIXED, false, false, 200, 500, muted, false, true, hudShow, true, Theme.CAM_LOOK_ICON_DIST, 0, 0, 0, 0);
    }

    static void cameraWired() throws Exception {
        for (int i = 0; i < 8; i++) {
            boolean active = (i & 1) != 0;
            boolean muted = (i & 2) != 0;
            boolean show = (i & 4) != 0;
            check(cam(active, muted, show).onHud() == (active && !muted && show), "onHud " + i);
        }
        SourcePins p = pins();
        p.times("CameraBadgeDraw", "if (cam == null || !cam.onHud()) {", 1);
        String rest = p.body("DriveController", "private void rest(RailState s, long now, boolean force, boolean parked)", 1);
        int screen = rest.indexOf("screenRest.step(now,in);");
        int alert = rest.indexOf("in.alert=hudPlace.alert||s.hudCamera.onHud();");
        int hud = rest.indexOf("hudRest.step(now,in);");
        check(screen > 0 && alert > screen && hud > alert, "the alert is set after the screen's step and before the HUD's");
        p.times("DriveController", "in.alert =", 2);
        p.times("DriveController", "in.alert = p.alert;", 1);
        String state = p.body("DriveController", "RailState state()", 1);
        int cams = state.indexOf("s.hudCamera=cameras.hudState();");
        check(cams > state.indexOf("parkedNow=parked;") && cams < state.indexOf("rest(s,now,busy,parked);"), "the cameras are read after the P flag and before the rest");
        // a place's own alert reaches that place only
        Fixture f = new Fixture(Settings.defaults(), N5_60);
        f.run(8000);
        near(0.6, f.state().hudFade, "faded");
        for (int i = 0; i < 10; i++) {
            f.c.places(new SignRest.Place(N5_60, true, false, 100), new SignRest.Place(N5_60, true, false, true, 100));
            f.c.state();
            f.clock.t += 100;
        }
        RailState s = f.c.state();
        check(s.hudFade == 1 && Math.abs(s.fade - 0.6) < 0.001, "the HUD is full, the centre screen as it was: " + s.hudFade + " " + s.fade);
    }

    static void fadesIn() {
        String[] ways = {"over", "force", "hold", "alert", "number", "mismatch", "options off", "seen again"};
        for (int way = 0; way < ways.length; way++) {
            Rest a = new Rest(cfg(false, true, 10, 1, false, 40, 30));
            a.run(3000);
            near(0.1, a.level(), ways[way] + ": faded to 10 %");
            switch (way) {
                case 0 -> a.in.over = true;
                case 1 -> a.in.force = true;
                case 2 -> a.in.hold = true;
                case 3 -> a.in.alert = true;
                case 4 -> a.in.number = "90";
                case 5 -> a.in.mismatch = true;
                case 6 -> a.in.config = SignRest.Config.OFF;
                default -> {
                    a.in.visible = false;
                    a.go(10);
                    a.in.visible = true;
                }
            }
            a.go(0);
            float last = a.level();
            for (int t = 10; t <= Theme.SIGN_FADE_IN_MS; t += 10) {
                check(a.r.active(), ways[way] + ": frames while it rises, at " + t);
                a.go(10);
                check(a.level() > last && a.level() - last < 0.05, ways[way] + ": no jump at " + t + ": " + last + " to " + a.level());
                last = a.level();
            }
            near(1, a.level(), ways[way] + ": full after the fade in");
            check(!a.r.active(), ways[way] + ": no frames at rest");
        }
        check(Theme.Timing.SIGN_FADE_IN.ms == Theme.SIGN_FADE_IN_MS && Theme.SIGN_FADE_IN_MS >= 200 && Theme.SIGN_FADE_IN_MS <= 400, "a fade one can see, and short");
        String rest = flatRest();
        check(!rest.contains("jump("), "nothing puts the level anywhere at once");
        SourcePins p = pins();
        try {
            p.same("HudView", "void signIn()", """
                    {
                        if (signOn) {
                            long now = Anim.now();
                            signFade.snap(false);
                            signFade.set(true, now, true);
                            applyFades(now);
                            frames();
                            invalidate();
                        }
                    }""");
            p.times("HudWindow", "view.signIn();", 1);
            p.times("HudView", "new HudFade(true, Theme.SIGN_FADE_IN_MS)", 1);
            // a frame that comes after the fade's end, or a loop that stops there, still draws the end: the sign is never left part-way
            String apply = p.body("HudView", "private void applyFades(long now)", 1);
            check(apply.startsWith("{SignStatebefore=sign;sign=faded(signBase,signFade.value(now));if(!sign.sameLook(before)||powerFaded){invalidate();}"), "a changed level is always drawn");
            check(p.body("HudView", "private void frames()", 1).startsWith("{longnow=Anim.now();if(sign!=signBase||powerFaded){applyFades(now);}"), "before the loop can stop, the end of a fade is applied");
            p.same("HudView", "private static SignState faded(SignState s, float level)",
                    "{ return level >= 1f ? s : new SignState(s.text, s.warn, s.pulse, s.mismatch, s.isDefault, s.caution, s.look, s.edited, s.grow, s.opacity, s.fade * level, s.roll, s.pair); }");
            p.same("HudView", "void show(SignState next)",
                    "{ SignState before = sign; signBase = next; sign = faded(next, signFade.value(Anim.now())); if (!sign.sameLook(before)) { invalidate(); } }");
            p.times("HudView", "sign = faded(", 2);
            HudFade fade = new HudFade(false, Theme.SIGN_FADE_IN_MS);
            fade.set(true, 1000, true);
            check(fade.value(1000) == 0 && fade.value(1000 + Theme.SIGN_FADE_IN_MS / 2) < 1 && fade.value(1000 + Theme.SIGN_FADE_IN_MS) == 1 && !fade.active(1000 + Theme.SIGN_FADE_IN_MS), "the HUD's own fade in takes the same time");
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static String flatRest() {
        try {
            return pins().flat("SignRest");
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    static void hiddenWays() throws Exception {
        // Invisible (P, Hide everything, a switch off) for 60 s with no limit: the clocks run on
        Rest a = new Rest(HIDE);
        a.in.limitKnown = false;
        a.in.visible = false;
        a.run(60000);
        a.in.visible = true;
        a.go(0);
        near(0, a.level(), "L14: no flash of the dash on the way back");
        check(a.r.hidden(), "L14: still hidden");
        a.run(2000);
        near(0, a.level(), "L15: stays hidden");
        // The tab is the way back with the dash: it holds, so the reveal is a dash for 3 s
        Rest b = new Rest(HIDE);
        b.in.limitKnown = false;
        b.run(10000);
        b.in.hold = true;
        b.go(0);
        b.go(300);
        near(1, b.level(), "reveal: the dash");
        b.in.hold = false;
        b.run(3500);
        check(b.level() < 1, "reveal: goes again 3 s after");
        // Two flags: no limit hides without P, P hides without no limit; the controller sets both
        Fixture f = new Fixture(Settings.defaults(), ALL);
        f.lose();
        f.run(5000);
        f.park();
        f.c.showInP(false);
        RailState s = f.state();
        check(s.signHidden && s.restHidden && s.hudRestHidden, "P-hide and no-limit hide are both on, as two flags");
        f.c.showInP(true);
        s = f.state();
        check(!s.signHidden && s.restHidden, "P switch on: only the no-limit flag is left");
        Fixture g = new Fixture(Settings.defaults(), ALL);
        g.run(1000);
        g.park();
        g.c.showInP(false);
        RailState t = g.c.state();
        check(t.signHidden && !t.restHidden, "P-hide with a limit: the no-limit flag is not set");
    }

    /* ---- the drive ---- */

    private static final class Clock implements DriveController.Clock {
        long t = 100000;

        @Override
        public long now() {
            return t;
        }
    }

    private static final class Chimes implements DriveController.ChimeSink {
        final List<String> log = new ArrayList<>();

        @Override
        public void play(int volumePct, long lengthMs) {
            log.add("play@" + volumePct);
        }

        @Override
        public void cancel() {
            log.add("cancel");
        }
    }

    private static OsmLimits map() throws Exception {
        try (java.io.InputStream in = Files.newInputStream(probeDir.resolve("res/raw/limits.bin"))) {
            return OsmLimits.load(in);
        }
    }

    /** A drive with a clock, a map and the one set of options of the screen and the HUD. */
    private static final class Fixture {
        final Clock clock = new Clock();
        final Chimes chimes = new Chimes();
        final DriveController c;
        SignRest.Config config;
        boolean visible = true;
        boolean hold;
        boolean limitHere = true;
        double kmh = 40;
        int opacity = Theme.ITEM_OPACITY_DEFAULT;
        long lastFix;

        Fixture(Settings s, SignRest.Config config) throws Exception {
            this.config = config;
            c = new DriveController(map(), clock, s, chimes);
            c.start();
            c.onGear(Event.Gear.D);
            fix();
        }

        void fix() {
            lastFix = clock.t;
            if (limitHere) {
                c.onFix(new CarInputs.Fix(PIE_LAT, PIE_LON, 5, kmh / 3.6, 270));
            } else {
                c.onFix(new CarInputs.Fix(0, 0, 5, kmh / 3.6, 270));
            }
        }

        void lose() {
            limitHere = false;
            fix();
        }

        void park() {
            c.onGear(Event.Gear.P);
            c.onGearRead(Event.Gear.P);
            clock.t += Theme.CAR_GEAR_POLL_MS;
            c.onGearRead(Event.Gear.P);
            kmh = 0;
            fix();
        }

        /** The sign's fade in runs: the state now, and the one SIGN_FADE_IN_MS later. */
        RailState up() {
            state();
            clock.t += Theme.SIGN_FADE_IN_MS;
            return state();
        }

        RailState state() {
            c.places(new SignRest.Place(config, visible, hold, opacity), new SignRest.Place(config, visible, false, opacity));
            return c.state();
        }

        /** Runs {@code ms} in 250 ms steps: a fix every second while {@code fixes}, a tick every 500 ms, a state each step. */
        RailState run(long ms) {
            RailState s = null;
            for (long i = 0; i < ms; i += 250) {
                clock.t += 250;
                if (clock.t - lastFix >= 1000 && !stopFixes) {
                    fix();
                }
                if ((i / 250) % 2 == 1) {
                    c.tick();
                }
                s = state();
            }
            return s;
        }

        boolean stopFixes;
    }

    /** The limit the map gives at the test road, in km/h. */
    private static int limitHere() throws Exception {
        Fixture f = new Fixture(Settings.defaults(), SignRest.Config.OFF);
        return Integer.parseInt(f.state().hudText);
    }

    static void warningsEqual() throws Exception {
        int limit = limitHere();
        check(limit > 20, "the test road has a limit: " + limit);
        Settings[] grid = {
            Settings.defaults().toBuilder().chimeOn(true).minTimeMs(0).marginKmh(0).build(),
            Settings.defaults().toBuilder().chimeOn(true).minTimeMs(1000).marginKmh(10).build(),
            Settings.defaults().toBuilder().chimeOn(true).minTimeMs(0).marginPercent(10).clearBy(5).build(),
            Settings.defaults().toBuilder().chimeOn(true).minTimeMs(1000).marginKmh(20).fadeMs(2000).build()};
        int faded = 0;
        for (Settings s : grid) {
            Fixture on = new Fixture(s, cfg(true, true, 10, 1, true, 10, 5));
            Fixture off = new Fixture(s, SignRest.Config.OFF);
            long busySince = -1;
            double[] speeds = {limit - 10, limit + 1, limit + 12, limit - 10, limit + 30, limit - 2, limit + 8, limit - 10};
            for (double v : speeds) {
                on.kmh = v;
                off.kmh = v;
                on.fix();
                off.fix();
                for (int i = 0; i < 20; i++) {
                    on.run(250);
                    off.run(250);
                    RailState a = on.state();
                    RailState b = off.state();
                    check(a.warn == b.warn && a.pulse == b.pulse && a.grow == b.grow && a.caution == b.caution && a.on == b.on,
                            "row 4: the warning levels equal the options-off drive at " + v + ", step " + i);
                    boolean busy = b.warn > 0 || b.caution > 0 || off.c.last().state != Output.State.OFF;
                    busySince = busy || v > limit ? busySince < 0 ? on.clock.t : busySince : -1;
                    if (busySince >= 0 && on.clock.t - busySince >= Theme.SIGN_FADE_IN_MS) {
                        check(a.fade == 1 && a.hudFade == 1 && !a.restHidden && !a.hudRestHidden, "F2, F5, HF3: full once the fade in has run at " + v + ", step " + i + ": " + a.fade + " limit " + limit + " busy " + busy + " warn " + b.warn + " caution " + b.caution + " state " + off.c.last().state);
                    }
                    if (a.fade < 1) {
                        faded++;
                    }
                    check(b.fade == 1, "options off: always full");
                }
            }
            check(on.chimes.log.equals(off.chimes.log), "F3: the chime times are equal: " + on.chimes.log + " vs " + off.chimes.log);
        }
        check(faded > 0, "the run did fade while not over (else it tests nothing)");
        // F3: the warning's first frame, margin 0 and min time 0: the very refresh the speed goes over
        Settings s0 = Settings.defaults().toBuilder().chimeOn(true).minTimeMs(0).marginKmh(0).build();
        Fixture f = new Fixture(s0, ALL);
        f.kmh = limit - 5;
        f.run(8000);
        check(f.state().fade < 1, "faded before");
        f.kmh = limit + 1;
        f.fix();
        RailState s = f.state();
        check(s.warn > 0 || f.c.last().state != Output.State.OFF || s.caution > 0 || f.c.animating(), "F3: the warning itself starts in the refresh of the first over fix");
        check(f.c.animating(), "HF3: the sign starts back in that refresh, with frames");
        f.clock.t += Theme.SIGN_FADE_IN_MS / 2;
        float half = f.state().hudFade;
        check(half > s.hudFade && half < 1, "HF3: half way it is between: " + s.hudFade + " " + half);
        f.clock.t += Theme.SIGN_FADE_IN_MS / 2;
        s = f.state();
        check(s.fade == 1 && s.hudFade == 1, "F3, HF3: full 300 ms after the first over fix: " + s.fade);
        // F4: margin 10, 65 in a 60 zone: amber, full, and stays full until the caution is 0
        Settings s10 = Settings.defaults().toBuilder().chimeOn(true).minTimeMs(0).marginKmh(10).build();
        Fixture g = new Fixture(s10, ALL);
        g.kmh = limit - 5;
        g.run(8000);
        g.kmh = limit + 5;
        g.fix();
        g.state();
        g.run(500);
        for (int i = 0; i < 8; i++) {
            RailState t = g.run(250);
            check(t.caution > 0 && t.fade == 1, "F4: amber, full, step " + i);
        }
        g.kmh = limit - 5;
        g.fix();
        boolean sawAmberFade = false;
        for (int i = 0; i < 40; i++) {
            RailState t = g.run(250);
            if (t.caution > 0) {
                sawAmberFade = true;
                check(t.fade == 1, "F4: full while the caution fades");
            }
        }
        check(sawAmberFade, "the caution did fade");
    }

    static void overRules() throws Exception {
        int limit = limitHere();
        // The sign is full when over, whatever the warning switches say
        Settings master = Settings.defaults().toBuilder().masterOn(false).build();
        Fixture a = new Fixture(master, ALL);
        a.kmh = limit - 5;
        a.run(8000);
        check(a.state().fade < 1, "faded before");
        a.kmh = limit + 5;
        a.fix();
        a.up();
        check(a.state().fade == 1 && a.state().hudFade == 1, "F18: master off, over: full");
        Fixture b = new Fixture(Settings.defaults(), ALL);
        b.kmh = limit - 5;
        b.run(8000);
        b.c.quick(true, false, false);
        b.kmh = limit + 5;
        b.fix();
        b.up();
        check(b.state().fade == 1, "F18: snoozed, over: full");
        Fixture c = new Fixture(Settings.defaults(), ALL);
        c.kmh = limit - 5;
        c.run(8000);
        c.c.quick(false, true, false);
        c.kmh = limit + 5;
        c.fix();
        RailState s = c.up();
        check(s.fade == 1 && s.caution == 0, "F18: Visual off, over: full with no amber: " + s.fade);
        // Row 6, F28: GPS fallback off and no car speed: no speed the engine would use. N holds full, S runs
        Settings noGps = Settings.defaults().toBuilder().gpsFallback(false).build();
        Fixture d = new Fixture(noGps, cfg(false, true, 60, 5, false, 40, 30));
        d.kmh = limit - 5;
        d.run(20000);
        near(1, d.state().fade, "row 6: no speed, N is full");
        Fixture e = new Fixture(noGps, cfg(false, false, 60, 5, true, 40, 10));
        e.kmh = limit + 20;
        e.run(15000);
        near(0.4, e.state().fade, "row 6: S fades on time, and a speed that is over but unused does not hold it");
        // F28: with the fallback on the GPS speed is used
        Fixture g = new Fixture(Settings.defaults(), cfg(false, true, 60, 5, false, 40, 30));
        g.kmh = limit - 5;
        g.run(8000);
        near(0.6, g.state().fade, "F28: the GPS speed is the engine's choice with the fallback on");
    }

    static void warnFirst() throws Exception {
        int limit = limitHere();
        Settings s = Settings.defaults().toBuilder().chimeOn(true).minTimeMs(0).marginKmh(0).fadeMs(2000).build();
        // Row 7: hidden, then the limit returns with the car over it: full and not hidden in the same refresh
        Fixture h = new Fixture(s, ALL);
        h.kmh = limit + 10;
        h.lose();
        h.run(6000);
        check(h.state().restHidden, "hidden with no limit");
        h.limitHere = true;
        h.fix();
        check(h.state().hudHas && h.c.animating(), "row 7: on its way in the same refresh");
        h.clock.t += 20;
        check(!h.state().restHidden && !h.state().hudRestHidden, "row 7: shown from the next frame");
        RailState t = h.up();
        check(t.fade == 1 && t.hudFade == 1, "row 7, HF3: over while hidden is full after the fade in");
        // Row 8, L10: a limit lost while ON: full until warn and caution are 0, and the 3 s count from then
        Fixture f = new Fixture(s, ALL);
        f.kmh = limit + 10;
        f.run(3000);
        check(f.state().warn > 0, "a warning is showing");
        f.lose();
        long lostAt = f.clock.t;
        long zeroAt = -1;
        for (int i = 0; i < 80; i++) {
            RailState x = f.run(250);
            boolean busy = x.warn > 0 || x.caution > 0 || f.c.last().state != Output.State.OFF;
            if (busy) {
                check(x.fade == 1 && !x.restHidden, "L10: full while the warning or caution is on, " + (f.clock.t - lostAt) + " ms after the loss");
            } else if (zeroAt < 0) {
                zeroAt = f.clock.t;
            }
            if (zeroAt >= 0 && f.clock.t - zeroAt < Theme.SIGN_NO_LIMIT_MS - 250) {
                check(x.fade == 1 && !x.restHidden, "row 8: within 3 s of the end it is still shown");
            }
        }
        check(zeroAt > lostAt + 500, "the warning outlasted the loss, so a clock from the loss would differ: " + (zeroAt - lostAt));
        check(f.state().restHidden && f.state().fade == 0, "L10: gone after the 3 s and the fade");
        check(f.clock.t - zeroAt > Theme.SIGN_NO_LIMIT_MS, "and not before");
    }

    static void stale() throws Exception {
        for (int staleS : new int[] {5, 10, 60}) {
            Settings s = Settings.defaults().toBuilder().limitStaleMs(staleS * 1000L).build();
            Fixture f = new Fixture(s, HIDE);
            f.run(1000);
            f.stopFixes = true;
            long last = f.lastFix;
            long goneAt = -1;
            long dashAt = -1;
            for (int i = 0; i < (staleS + 8) * 4; i++) {
                RailState x = f.run(250);
                long age = f.clock.t - last;
                if (dashAt < 0 && !x.hudHas) {
                    dashAt = age;
                }
                if (goneAt < 0 && x.fade == 0) {
                    goneAt = age;
                }
                if (age < staleS * 1000L) {
                    check(x.hudHas && x.fade == 1, "L6: the number shows to " + staleS + " s");
                }
            }
            check(dashAt > staleS * 1000L && dashAt <= staleS * 1000L + 500, "L6: the dash at stale " + staleS + " s: " + dashAt);
            long want = staleS * 1000L + Theme.SIGN_NO_LIMIT_MS + Theme.FADE_MS;
            check(goneAt >= want && goneAt <= want + 750, "row 10: gone at stale + 3 s + 0.8 s (+ a tick) for " + staleS + " s: " + goneAt + " vs " + want);
        }
    }

    static void allOff() throws Exception {
        int limit = limitHere();
        Settings s = Settings.defaults().toBuilder().chimeOn(true).minTimeMs(0).marginKmh(0).build();
        // The same 10 minute drive with no places at all (as 0.14.7) and with every option off and every visibility flag mixed
        Fixture base = new Fixture(s, SignRest.Config.OFF);
        Fixture off = new Fixture(s, SignRest.Config.OFF);
        double[] speeds = {limit - 20, limit - 1, limit + 3, limit - 30, 0, limit + 15, limit - 5};
        long steps = 10 * 60 * 4;
        for (long i = 0; i < steps; i++) {
            double v = speeds[(int) (i / 80 % speeds.length)];
            base.kmh = v;
            off.kmh = v;
            base.limitHere = (i / 500) % 3 != 2;
            off.limitHere = base.limitHere;
            off.visible = (i / 97) % 2 == 0;
            off.hold = (i / 131) % 3 == 0;
            base.clock.t += 250;
            off.clock.t += 250;
            if (base.clock.t - base.lastFix >= 1000) {
                base.fix();
                off.fix();
            }
            if (i % 2 == 1) {
                base.c.tick();
                off.c.tick();
            }
            RailState a = base.c.state();
            RailState b = off.state();
            check(a.fade == 1 && b.fade == 1 && b.hudFade == 1 && !b.restHidden && !b.hudRestHidden, "options off: full, shown, step " + i);
            check(a.hudText.equals(b.hudText) && a.warn == b.warn && a.pulse == b.pulse && a.grow == b.grow && a.caution == b.caution && a.on == b.on
                    && a.mismatch == b.mismatch && a.signHidden == b.signHidden, "L18: the state equals the drive with no rest, step " + i);
            check(!off.c.animating() || base.c.animating(), "L18: no frames the drive with no rest does not need, step " + i);
            check(b.hudSign() == b.sign(), "the HUD takes the very same sign object");
            check(b.sign().fade == 1, "the sign is drawn full");
        }
        check(base.chimes.log.equals(off.chimes.log), "L18: the chimes are equal");
        // Row 25, O20: nothing is kept across drives: every drive has its own two objects
        SourcePins p = pins();
        p.times("DriveController", "private final SignRest screenRest = new SignRest();", 1);
        p.times("DriveController", "private final SignRest hudRest = new SignRest();", 1);
        p.times("DriveController", "new SignRest()", 2);
        String rest = p.flat("SignRest");
        check(!rest.contains("staticint") && !rest.contains("staticlong") && !rest.contains("staticboolean") && !rest.contains("staticfloat")
                && !rest.contains("staticSignRest") && !rest.contains("staticString"), "row 25: no static state in the rest");
        Fixture again = new Fixture(s, ALL);
        near(1, again.state().fade, "a new drive starts at full");
    }

    static void stateTrap() {
        RailState s = new RailState();
        check(s.hudSign() == s.sign(), "equal looks, one object");
        s.hudFade = 0.5f;
        check(s.hudSign() != s.sign() && s.hudSign().fade == 0.5f && s.sign().fade == 1, "row 1: only the fade differs: separate, each its own");
        RailState t = new RailState();
        t.fade = 0.5f;
        check(t.hudSign() != t.sign() && t.hudSign().fade == 1 && t.sign().fade == 0.5f, "F16: the screen faded, the HUD full, same look and Opacity");
        RailState u = new RailState();
        u.restHidden = true;
        check(u.hudSign() != u.sign(), "row 1: only the hide differs: separate");
        RailState v = new RailState();
        v.hudRestHidden = true;
        check(v.hudSign() != v.sign(), "row 1: only the HUD hide differs: separate");
        RailState w = new RailState();
        w.hudSignOpacity = 50;
        w.hudFade = 0.4f;
        w.fade = 0.7f;
        check(w.hudSign().fade == 0.4f && w.hudSign().opacity == 50 && w.sign().fade == 0.7f, "row 2: the HUD copy keeps its own fade and Opacity");
        SignState a = new SignState("60", 0, 0, false, false, 0, WarningLook.DEFAULT, false, 0, 100, 1);
        SignState b = new SignState("60", 0, 0, false, false, 0, WarningLook.DEFAULT, false, 0, 100, 0.5f);
        check(!a.sameLook(b) && a.sameLook(a), "row 3: sameLook compares the fade");
        check(a.sameLook(new SignState("60", 0, 0, false, false, 0, WarningLook.DEFAULT, false, 0, 100)), "row 3: a state with no fade given is full");
    }

    static void drawingPins() throws Exception {
        SourcePins p = pins();
        SignState warned = new SignState("60", 0.5f, 0, false, false, 0, WarningLook.DEFAULT, false, 0.5f, 100, 0.2f);
        SignState amber = new SignState("60", 0, 0, false, false, 0.3f, WarningLook.DEFAULT, false, 0, 100, 0.2f);
        SignState quiet = new SignState("60", 0, 0, false, false, 0, WarningLook.DEFAULT, false, 0, 100, 0.2f);
        near(0.2, SignRenderer.rest(warned), "HF3: the sign is drawn at the rest's level in a warning too, so it fades in");
        near(0.2, SignRenderer.rest(amber), "HF3: and in a caution");
        near(0.2, SignRenderer.rest(quiet), "F1: otherwise the fade");
        p.times("SignRenderer", "* s.opacity / Theme.PERCENT * rest(s);", 1);
        // F29: the border, the edge and the tab never read the fade
        p.same("SignRenderer", "static int borderAlpha(SignState s, boolean hud)",
                "{ return (int) (Theme.ALPHA_MAX * effect(s.look, s.warn, s.pulse) * blinkOpacity(s.look, hud, s.warn, s.pulse, s.pair) * s.opacity / Theme.PERCENT); }");
        p.times("EdgePainter", ".fade", 0);
        p.times("EdgePainter", "rest(", 0);
        p.times("TabPlan", "fade", 0);
        p.times("TabPlan", ".rest(", 0);
        String tab = p.body("SignRenderer", "void drawTab(Canvas c, float w, float h, boolean right, SignState s, float opacity, int tabLook)", 1);
        check(!tab.contains("fade") && !tab.contains("rest("), "row 12: the tab draws no fade and no hide");
        p.times("RailView", "renderer.drawTab(c, getWidth(), getHeight(), tabRight, state.tabSign(), state.hudHas ? 1 : Theme.RAIL_DIM_ALPHA, tabLook);", 1);
        p.times("RailView", "restHidden", 1);
        // Row 13, O7: the list's other signs are made with no fade
        p.times("RailState", "new SignState(osmText, 0, 0, false, osmDefault, 0, look, osmEdited, 0, signOpacity);", 1);
        p.times("RailState", "new SignState(carText, 0, 0, false, false, 0, look, false, 0, signOpacity);", 1);
        // The head hides on the rest's own flag, apart from P's; the HUD draws the level 0 the rest gives
        p.same("RailView", "private void sign(Canvas c, RailLayout l, int i)", 1, """
                {
                    if (i == 0 && state.restHidden) {
                        return;
                    }
                    int kind = l.kind[i];
                    SignState sign = signOf(l, i);
                    boolean has = kind == RailLayout.STANDALONE ? state.hudHas : kind == RailLayout.OSM ? state.osmHas : state.carHas;
                    float opacity = has ? 1 : Theme.RAIL_DIM_ALPHA;
                    float box = l.signBox[i];
                    renderer.draw(c, l.signCx[i], l.signCy[i], SignRenderer.diameterOf(box), l.signReach[i], sign, opacity);
                }
                """);
        // Row 22: the real sign is taken after the Preview check, and hidden before the rest text is taken
        String show = p.body("HudWindow", "public void show(RailState state, SignState next)", 1);
        int at = show.indexOf(SourcePins.squash("rest = state.hudSign();"));
        int hide = show.indexOf(SourcePins.squash("view.signShown(drawn());"));
        int take = show.indexOf(SourcePins.squash("take(played != null ? played : rest);"));
        check(at >= 0 && at < hide && hide < take, "row 22: the Preview wins, and the real sign is hidden before its text is taken");
        p.same("HudWindow", "boolean drawn()", "{ return signOn && (!parked || played != null); }");
        p.times("HudWindow", "sign.look, sign.edited, sign.grow, pct, sign.fade)", 1);
    }

    static void servicePins() throws Exception {
        SourcePins p = pins();
        // Row 13, P8: a finger down wakes by event; the rail calls it at the touch itself, not from a poll
        p.times("RailView", "touching = true; if (onTouch != null) { onTouch.run(); }", 1);
        p.times("DriveService", "view.onTouch(new Runnable() { @Override public void run() { refresh(); } });", 1);
        p.times("DriveService", "view.touching()", 1);
        // Row 16: the 14 keys are read at a tick or a stored change (loadLooks), never in a refresh, which also runs per frame
        String refresh = p.body("DriveService", "private void refresh()", 1);
        check(!refresh.contains("signRest("), "row 16: no key reads in refresh()");
        String looks = p.body("DriveService", "private void loadLooks()", 1);
        check(looks.contains("screenRest=prefs.signRest(false);") && looks.contains("hudRest=prefs.signRest(true);"), "the options are read where the looks are");
        p.times("DriveService", "loadLooks();", 3);
        p.times("DriveService", "prefs.signRest(", 2);
        // The places are given just before the state, at every refresh
        check(refresh.contains(SourcePins.squash("controller.places(restPlace(false), restPlace(true)); RailState state = controller.state();")),
                "the places are set just before the state, every refresh");
        // P7: the rail's visibility is railUp(), the HUD's is its window with no Preview; the Opacities come with the looks
        String place = p.body("DriveService", "private SignRest.Place restPlace(boolean hudPlace)", 1);
        check(place.contains("newSignRest.Place(screenRest,railUp()&&!view.isHidden(),hold,screenOpacity)"), "P7: the rail's visibility is railUp() and not the tab (SF4)");
        check(place.contains("session.hudShown(prefs.hudOn())&&hud.showing()&&hud.drawn()&&!HudWindow.playing()"), "P7: the HUD's visibility");
        check(place.contains("SignHold.hud(),camPreview!=null&&camPreview.onHud(),hudOpacity)"), "HF2: a camera alert tried from Settings counts on the HUD");
        check(place.contains("view.touching()||view.isHidden()||view.listProgress()>0"), "the finger, the tab and the list hold the rail's sign");
        check(looks.contains("screenOpacity=prefs.signOpacity(false);") && looks.contains("hudOpacity=prefs.signOpacity(true);"), "the Opacities are read with the looks");
        // Row 14: frames follow the controller's answer, which counts only places that show the sign
        p.times("DriveController", "return fx.active() || cautionFx.active() || screenRest.active() || hudRest.active() || rollMoving;", 1);
        // Row 21: nothing in the restyle, settings or tick path touches the rests
        p.times("DriveService", "screenRest", 3);
        p.times("DriveService", "new SignRest()", 0);
        p.times("DriveController", "private SignRest.Place screenPlace = SignRest.Place.NONE;", 1);
        String apply = p.body("DriveController", "void apply(Settings next, Options nextOptions)", 1);
        check(!apply.contains("Rest"), "row 24: a stored change never resets the rests");
        // Row 10: the limit is the HUD's, the same as state() reads it, with the stale time of state()
        String rest = p.body("DriveController", "private void rest(RailState s, long now, boolean force, boolean parked)", 1);
        check(rest.contains("in.limitKnown=s.hudHas;") && rest.contains("in.number=s.hudText;"), "the limit the rest reads is the one state() shows");
        check(rest.contains("in.over=s.hudHas&&speed!=NONE&&speed>osmLimit;"), "row 5: over is the limit and the speed only");
        check(rest.contains("in.force=force;"), "the engine's busy flag is the rest's force");
        String busy = SourcePins.squash("boolean busy = s.warn > 0 || s.caution > 0 || (last != null && last.state != Output.State.OFF);");
        check(p.body("DriveController", "RailState state()", 1).contains(busy), "P1: full while the engine or a level is not 0");
        check(!rest.contains("aboveLimit"), "row 5: over is not aboveLimit()");
        String state = p.body("DriveController", "RailState state()", 1);
        check(state.indexOf(busy) > 0 && state.indexOf(busy) < state.indexOf("booleanparked=pHidden();") && state.indexOf("rest(s,now,busy,parked);") > state.indexOf("if(parked)"),
                "the rest reads the levels before the P hide clears them and is stepped after it, for the flag");
    }

    static void keys() throws Exception {
        String[] screen = SettingsCodec.SIGN_REST_SCREEN;
        String[] hud = SettingsCodec.SIGN_REST_HUD;
        check(screen.length == 7 && hud.length == 7, "7 keys a place");
        Set<String> all = new HashSet<>();
        all.addAll(Arrays.asList(screen));
        all.addAll(Arrays.asList(hud));
        check(all.size() == 14, "14 distinct keys");
        for (String k : all) {
            check(!k.equals(SettingsCodec.FADE) && !k.equals(SettingsCodec.SIGN_OP_SCREEN) && !k.equals(SettingsCodec.SIGN_OP_HUD), "no collision with s_fade or sg_op*: " + k);
        }
        Set<String> reset = new HashSet<>(Arrays.asList(SettingsCodec.RESET_KEYS));
        check(reset.containsAll(all), "Reset all (and its Undo) covers all 14");
        // Every key is in exactly one section: the screen's with Sign, the HUD's with HUD
        Set<String> sign = new HashSet<>(Arrays.asList(SectionKeys.of(SettingsPages.SIGN)));
        Set<String> hudPage = new HashSet<>(Arrays.asList(SectionKeys.of(SettingsPages.SPEED_HUD)));
        check(sign.containsAll(Arrays.asList(screen)) && !sign.removeAll(Arrays.asList(hud)), "Sign owns the screen seven and none of the HUD's");
        check(hudPage.containsAll(Arrays.asList(hud)) && !hudPage.removeAll(Arrays.asList(screen)), "HUD owns its seven and none of the screen's");
        for (String k : all) {
            int owners = 0;
            for (int page = 0; page < SettingsPages.NAMES.length; page++) {
                owners += Arrays.asList(SectionKeys.of(page)).contains(k) ? 1 : 0;
            }
            check(owners == 1, "one section resets " + k);
            check(!SettingsCodec.isLong(k), "stored as int or bool: " + k);
        }
        // Absent is off with the defaults; the Reset removes the keys, so both options go off
        Map<String, Object> m = new HashMap<>();
        SignRest.Config d = SettingsCodec.signRest(m, false);
        check(!d.hideNoLimit && !d.fadeNot && !d.fadeSame && !d.any(), "absent: everything off");
        check(d.notPct == 60 && d.notSec == 5 && d.samePct == 40 && d.sameSec == 30, "absent: the defaults 60 % / 5 s and 40 % / 30 s");
        for (String k : screen) {
            check(!SettingsCodec.signRest(m, true).any(), "the HUD reads only its own keys");
        }
        m.put(SettingsCodec.SIGN_FADE_NOT_HUD, true);
        check(SettingsCodec.signRest(m, true).fadeNot && !SettingsCodec.signRest(m, false).fadeNot, "the HUD key is the HUD's: not swapped");
        m.clear();
        m.put(SettingsCodec.SIGN_NOLIMIT_SCREEN, true);
        m.put(SettingsCodec.SIGN_FADE_NOT_PCT_SCREEN, 55);
        m.put(SettingsCodec.SIGN_FADE_NOT_S_SCREEN, 500);
        m.put(SettingsCodec.SIGN_FADE_SAME_SCREEN, true);
        m.put(SettingsCodec.SIGN_FADE_SAME_PCT_SCREEN, 5);
        m.put(SettingsCodec.SIGN_FADE_SAME_S_SCREEN, 12);
        SignRest.Config c = SettingsCodec.signRest(m, false);
        check(c.hideNoLimit && c.fadeSame && c.notPct == 60 && c.notSec == 60 && c.samePct == 10 && c.sameSec == 10, "off-step and out of range: clamped onto the step: " + c.notPct + " " + c.notSec + " " + c.samePct + " " + c.sameSec);
        m.put(SettingsCodec.SIGN_FADE_NOT_PCT_SCREEN, "x");
        m.put(SettingsCodec.SIGN_FADE_NOT_S_SCREEN, 2.5);
        m.put(SettingsCodec.SIGN_NOLIMIT_SCREEN, "yes");
        m.put(SettingsCodec.SIGN_FADE_SAME_SCREEN, 1);
        c = SettingsCodec.signRest(m, false);
        check(c.notPct == 60 && c.notSec == 5 && !c.hideNoLimit && !c.fadeSame, "wrong types: the default, off");
        m.put(SettingsCodec.SIGN_FADE_NOT_PCT_SCREEN, Long.valueOf(-50));
        check(SettingsCodec.signRest(m, false).notPct == 10, "a long below the range is the lowest");
        for (String k : SettingsCodec.RESET_KEYS) {
            m.remove(k);
        }
        check(!SettingsCodec.signRest(m, false).any(), "Reset all: both options off");
        for (int page : new int[] {SettingsPages.SIGN, SettingsPages.SPEED_HUD}) {
            for (String k : SectionKeys.removedOf(page)) {
                m.remove(k);
            }
        }
        pins().times("AppPrefs", "SignRest.Config signRest(boolean hud) { return SettingsCodec.signRest(all(), hud); }", 1);
    }
}
