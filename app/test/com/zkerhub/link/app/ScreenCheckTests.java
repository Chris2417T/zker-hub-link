package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Plain-JVM tests for the screen check frames (DECISIONS S70): the band geometry, the colour order, the window
 * params and the switch removing both windows. The drawing and the real windows need a display, so they are SKIPPED here.
 */
public final class ScreenCheckTests {
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    public static void runAll() {
        passed = 0;
        failures.clear();
        run("check modes: exactly Off, Rulers, Matrix, Car graphics, Car graphics fine, in that order, wrapping to Off (S104, S130, S156)", ScreenCheckTests::modes);
        run("car graphics: four different markers at the visible area corners, exact px at defaults and at insets 0 (S130)", ScreenCheckTests::carMarkers);
        run("car graphics: a grid line every 10 px, a labelled one every 50 px (S153)", ScreenCheckTests::carGrid);
        run("car graphics fine: a line every 5 px, a stronger one every 25 px, a label every 50 px (S156)", ScreenCheckTests::fineGrid);
        run("car graphics fine: labels never overlap at the label text size (S156)", ScreenCheckTests::fineLabels);
        run("car graphics fine: Hide and drawn at once like car graphics (S156, L16)", ScreenCheckTests::fineSwitch);
        run("car graphics: the colour rules (S130)", ScreenCheckTests::carSteps);
        run("car graphics: Hide removes the window and runs nothing, Show brings it back; leaving the page ends car graphics only (S130)", ScreenCheckTests::carHide);
        run("car graphics: every marker, stroke included, stays inside its box and the visible area (refuter 179)", ScreenCheckTests::carInk);
        run("screen checks S2: every mode starts in any gear and draws at once (L16)", ScreenCheckTests::anyGear);
        run("screen checks S3: the first good read of speed > 0 or a gear other than P/N stops every mode with a note unless the switch is on (L13, L16)", ScreenCheckTests::motionStops);
        run("screen checks L16a: the check reads the car itself from on to off, with no page (plant: stop only while home is open)", ScreenCheckTests::ownWatch);
        run("screen checks S5: an unknown or failed read keeps the current state (L16)", ScreenCheckTests::unknownKeeps);
        run("screen checks S4: the switch is dev-only, default off, cleared with developer mode, not a user setting (L16)", ScreenCheckTests::keepSwitch);
        run("check rulers: a tick every 10 px to 300 px, a long numbered one every 50 px, labels like L 120 (S101)", ScreenCheckTests::rulers);
        run("check rulers: four sides, four different non-black colours, letters L R T B (S101)", ScreenCheckTests::sides);
        run("check grid: 9 lines every 10 % with labels x 30 % and y 60 % (S101)", ScreenCheckTests::grid);
        run("check matrix: 40 px cells, 36 x 12 over 1440x480, names like C7, pixels like 240,280, every 5th line bright (S104)", ScreenCheckTests::matrix);
        run("check switch: Matrix and Rulers each show the window, Off removes it, a refusal leaves Off (S104)", ScreenCheckTests::threeModes);
        run("check window: full screen overlay, not touchable, not focusable, alpha 0.8, never keep-screen-on", ScreenCheckTests::window);
        run("check text: at least 24 dp", ScreenCheckTests::textSize);
        run("check switch: off at start, off removes the HUD window, on shows the HUD window only", ScreenCheckTests::switchOff);
        run("check switch: no HUD found leaves nothing shown and stays off", ScreenCheckTests::refused);
        run("check switch: a refusal while a mode was on leaves Off (refuter 144 plant 6)", ScreenCheckTests::refusedWhileOn);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " check cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL " + name + ": " + t);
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

    static void modes() {
        eq(5, Theme.SCREEN_CHECK_MODES.length);
        eq("Off", Theme.SCREEN_CHECK_MODES[ScreenCheck.OFF]);
        eq("Rulers", Theme.SCREEN_CHECK_MODES[ScreenCheck.RULERS]);
        eq("Matrix", Theme.SCREEN_CHECK_MODES[ScreenCheck.MATRIX]);
        eq("Car graphics", Theme.SCREEN_CHECK_MODES[ScreenCheck.CAR_GRAPHICS]);
        eq("Car graphics, fine", Theme.SCREEN_CHECK_MODES[ScreenCheck.CAR_GRAPHICS_FINE]);
        eq(5, CheckGeometry.modes());
        eq(ScreenCheck.RULERS, CheckGeometry.next(ScreenCheck.OFF));
        eq(ScreenCheck.MATRIX, CheckGeometry.next(ScreenCheck.RULERS));
        eq(ScreenCheck.CAR_GRAPHICS, CheckGeometry.next(ScreenCheck.MATRIX));
        eq(ScreenCheck.CAR_GRAPHICS_FINE, CheckGeometry.next(ScreenCheck.CAR_GRAPHICS));
        eq(ScreenCheck.OFF, CheckGeometry.next(ScreenCheck.CAR_GRAPHICS_FINE));
    }

    static void rulers() {
        eq(31, CheckGeometry.ticks());
        eq(0, CheckGeometry.tickAt(0));
        eq(300, CheckGeometry.tickAt(30));
        int longs = 0;
        for (int i = 0; i < CheckGeometry.ticks(); i++) {
            eq(i * 10, CheckGeometry.tickAt(i));
            if (CheckGeometry.isLong(i)) {
                longs++;
                eq(0, CheckGeometry.tickAt(i) % 50);
            }
        }
        eq(7, longs);
        eq("L 120", CheckGeometry.rulerLabel(CheckGeometry.LEFT, 120));
        eq("R 50", CheckGeometry.rulerLabel(CheckGeometry.RIGHT, 50));
        eq("T 300", CheckGeometry.rulerLabel(CheckGeometry.TOP, 300));
        eq("B 0", CheckGeometry.rulerLabel(CheckGeometry.BOTTOM, 0));
        // the numbers of one side stack in distinct rows, so they never overlap
        for (int i = 0; i < CheckGeometry.ticks(); i++) {
            for (int j = i + 1; j < CheckGeometry.ticks(); j++) {
                if (CheckGeometry.isLong(i) && CheckGeometry.isLong(j)) {
                    check(CheckGeometry.numberRow(i) != CheckGeometry.numberRow(j), "rows of " + i + " and " + j + " differ");
                }
            }
        }
    }

    static void sides() {
        eq("LRTB", Theme.RULER_LETTERS);
        eq(4, Theme.RULER_COLOURS.length);
        for (int i = 0; i < 4; i++) {
            check((Theme.RULER_COLOURS[i] >>> 24) == 0xFF, "side " + i + " is opaque");
            check((Theme.RULER_COLOURS[i] & 0xFFFFFF) != 0, "side " + i + " is not black (black is see-through on the HUD)");
            for (int j = i + 1; j < 4; j++) {
                check(Theme.RULER_COLOURS[i] != Theme.RULER_COLOURS[j], "sides " + i + " and " + j + " differ");
            }
        }
    }

    static void grid() {
        eq(9, CheckGeometry.gridLines());
        eq("x 10 %", CheckGeometry.gridLabel(true, 0));
        eq("x 30 %", CheckGeometry.gridLabel(true, 2));
        eq("y 60 %", CheckGeometry.gridLabel(false, 5));
        eq(144f, CheckGeometry.gridAt(0, 1440));
        eq(432f, CheckGeometry.gridAt(2, 1440));
        eq("1440 × 480", CheckGeometry.sizeLabel(1440, 480));
    }

    static void matrix() {
        eq(40, Theme.MATRIX_CELL_PX);
        eq(36, CheckGeometry.cols(1440));
        eq(12, CheckGeometry.rows(480));
        eq(13, CheckGeometry.rows(481));
        check(CheckGeometry.tone(0, 0) != CheckGeometry.tone(1, 0), "alternate across");
        check(CheckGeometry.tone(0, 0) != CheckGeometry.tone(0, 1), "alternate down");
        eq(CheckGeometry.tone(0, 0), CheckGeometry.tone(1, 1));
        check((Theme.MATRIX_TONES[0] & 0xFFFFFF) != 0 && (Theme.MATRIX_TONES[1] & 0xFFFFFF) != 0, "no tone is black");
        eq("A1", CheckGeometry.cellName(0, 0));
        eq("C7", CheckGeometry.cellName(2, 6));
        eq("Z1", CheckGeometry.cellName(25, 0));
        eq("AA1", CheckGeometry.cellName(26, 0));
        eq("AJ12", CheckGeometry.cellName(35, 11));
        eq("240,280", CheckGeometry.cellPixel(6, 7));
        eq("0,0", CheckGeometry.cellPixel(0, 0));
        eq("1400,440", CheckGeometry.cellPixel(35, 11));
        check(CheckGeometry.isMajor(0) && CheckGeometry.isMajor(5) && CheckGeometry.isMajor(10), "every 5th line is bright");
        check(!CheckGeometry.isMajor(1) && !CheckGeometry.isMajor(4) && !CheckGeometry.isMajor(6), "the others are not");
    }

    static void window() {
        int[] s = RailWindow.checkSpec();
        eq(6, s.length);
        eq(-1, s[0]);
        eq(-1, s[1]);
        eq(2038, s[2]);
        int f = s[3];
        eq(f, RailWindow.checkFlags());
        eq(0, f & 128);
        check((f & 8) != 0, "not focusable");
        check((f & 16) != 0, "not touchable");
        check((f & 256) != 0, "FLAG_LAYOUT_IN_SCREEN");
        check((f & 512) != 0, "FLAG_LAYOUT_NO_LIMITS");
        check(RailWindow.checkAlpha() <= 0.8f, "alpha " + RailWindow.checkAlpha());
        check(RailWindow.checkAlpha() > 0f, "visible");
    }

    static void textSize() {
        check(Theme.SCREEN_CHECK_TEXT_DP >= 24, "text " + Theme.SCREEN_CHECK_TEXT_DP + " dp");
    }

    private static final class Fake implements ScreenCheck.Pane {
        boolean accept;
        boolean up;
        int shown = ScreenCheck.OFF;
        int shows;

        Fake(boolean accept) {
            this.accept = accept;
        }

        @Override
        public boolean show(int mode) {
            shows++;
            up = accept;
            shown = accept ? mode : ScreenCheck.OFF;
            return accept;
        }

        @Override
        public void hide() {
            up = false;
        }
    }

    static void switchOff() {
        Fake hud = new Fake(true);
        ScreenCheck c = new ScreenCheck(hud);
        check(!c.isOn(), "off at start");
        check(!hud.up, "nothing shown at start");
        check(c.set(ScreenCheck.RULERS), "switch on");
        check(c.isOn(), "on");
        check(hud.up, "HUD window shown");
        c.off();
        check(!c.isOn(), "off");
        check(!hud.up, "HUD window removed");
        c.off();
        check(!hud.up, "off twice is safe");
    }

    static void refused() {
        Fake hud = new Fake(false);
        ScreenCheck c = new ScreenCheck(hud);
        check(!c.set(ScreenCheck.MATRIX), "no HUD display found");
        check(!c.isOn(), "stays off");
        check(!hud.up, "no window");
    }

    static void refusedWhileOn() {
        Fake hud = new Fake(true);
        ScreenCheck c = new ScreenCheck(hud);
        check(c.set(ScreenCheck.RULERS), "rulers up");
        hud.accept = false;
        check(!c.set(ScreenCheck.MATRIX), "the window is refused");
        check(!c.isOn(), "a refusal after a mode was on leaves Off");
        eq(ScreenCheck.OFF, c.mode());
        check(!hud.up, "no window");
    }

    private static final int[] DEFAULTS = {110, 20, 108, 156};

    static void carMarkers() {
        int[][] want = {{110, 20, 150, 60}, {1292, 20, 1332, 60}, {110, 284, 150, 324}, {1292, 284, 1332, 324}};
        String[] labels = {"110,20", "1332,20", "110,324", "1332,324"};
        for (int k = 0; k < 4; k++) {
            int[] b = CheckGeometry.markerBox(k, 1440, 480, DEFAULTS);
            for (int i = 0; i < 4; i++) {
                eq(want[k][i], b[i]);
            }
            eq(labels[k], CheckGeometry.markerLabel(k, 1440, 480, DEFAULTS));
        }
        int[][] zero = {{0, 0, 40, 40}, {1400, 0, 1440, 40}, {0, 440, 40, 480}, {1400, 440, 1440, 480}};
        String[] zeroLabels = {"0,0", "1440,0", "0,480", "1440,480"};
        int[] none = {0, 0, 0, 0};
        for (int k = 0; k < 4; k++) {
            int[] b = CheckGeometry.markerBox(k, 1440, 480, none);
            for (int i = 0; i < 4; i++) {
                eq(zero[k][i], b[i]);
            }
            eq(zeroLabels[k], CheckGeometry.markerLabel(k, 1440, 480, none));
        }
        int[][] sets = {DEFAULTS, none, {300, 100, 300, 100}, {0, 20, 108, 156}, {110, 0, 0, 136}};
        for (int[] in : sets) {
            for (int k = 0; k < 4; k++) {
                int[] b = CheckGeometry.markerBox(k, 1440, 480, in);
                check(b[0] >= in[0] && b[1] >= in[1] && b[2] <= 1440 - in[2] && b[3] <= 480 - in[3], "marker " + k + " inside the area");
                eq(Theme.CAR_GFX_MARKER_PX, b[2] - b[0]);
                eq(Theme.CAR_GFX_MARKER_PX, b[3] - b[1]);
            }
        }
        eq(0, CheckGeometry.TOP_LEFT);
        eq(3, CheckGeometry.BOTTOM_RIGHT);
    }

    static void carGrid() {
        eq(145, CheckGeometry.carLines(1440));
        eq(49, CheckGeometry.carLines(480));
        eq(0, CheckGeometry.carLineAt(0));
        eq(10, CheckGeometry.carLineAt(1));
        eq(1440, CheckGeometry.carLineAt(144));
        eq(480, CheckGeometry.carLineAt(48));
        int across = 0;
        for (int i = 0; i < CheckGeometry.carLines(1440); i++) {
            eq(i * 10, CheckGeometry.carLineAt(i));
            if (CheckGeometry.carLabelled(i)) {
                across++;
                eq(0, CheckGeometry.carLineAt(i) % 50);
            }
        }
        eq(29, across);
        int down = 0;
        for (int i = 0; i < CheckGeometry.carLines(480); i++) {
            if (CheckGeometry.carLabelled(i)) {
                down++;
            }
        }
        eq(10, down);
        check(CheckGeometry.carLabelled(5) && !CheckGeometry.carLabelled(1) && !CheckGeometry.carLabelled(4), "every 5th line");
    }

    static void fineGrid() {
        eq(5, Theme.CAR_GFX_FINE_GRID_PX);
        eq(25, Theme.CAR_GFX_FINE_STRONG_EVERY_PX);
        eq(50, Theme.CAR_GFX_FINE_LABEL_EVERY_PX);
        eq(289, CheckGeometry.fineLines(1440));
        eq(97, CheckGeometry.fineLines(480));
        eq(0, CheckGeometry.fineLineAt(0));
        eq(5, CheckGeometry.fineLineAt(1));
        eq(1440, CheckGeometry.fineLineAt(288));
        eq(480, CheckGeometry.fineLineAt(96));
        int strong = 0;
        int labelled = 0;
        for (int i = 0; i < CheckGeometry.fineLines(1440); i++) {
            eq(i * 5, CheckGeometry.fineLineAt(i));
            boolean s = CheckGeometry.fineStrong(i);
            boolean l = CheckGeometry.fineLabelled(i);
            eq(i * 5 % 25 == 0, s);
            eq(i * 5 % 50 == 0, l);
            check(!l || s, "a labelled line is also strong");
            strong += s ? 1 : 0;
            labelled += l ? 1 : 0;
        }
        eq(58, strong);
        eq(29, labelled);
        int down = 0;
        int downStrong = 0;
        for (int i = 0; i < CheckGeometry.fineLines(480); i++) {
            down += CheckGeometry.fineLabelled(i) ? 1 : 0;
            downStrong += CheckGeometry.fineStrong(i) ? 1 : 0;
        }
        eq(10, down);
        eq(20, downStrong);
        check(CheckGeometry.fineStrong(5) && !CheckGeometry.fineStrong(1) && !CheckGeometry.fineStrong(4), "every 5th line is strong");
        check(CheckGeometry.fineLabelled(10) && !CheckGeometry.fineLabelled(5), "every 10th line is labelled");
        eq(145, CheckGeometry.carLines(1440));
    }

    static void fineLabels() {
        java.awt.Font font = new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, Math.round(Theme.CAR_GFX_TEXT_PX));
        java.awt.font.FontRenderContext ctx = new java.awt.font.FontRenderContext(null, true, true);
        double widest = 0;
        for (int i = 0; i < CheckGeometry.fineLines(1440); i++) {
            if (CheckGeometry.fineLabelled(i)) {
                widest = Math.max(widest, font.getStringBounds(String.valueOf(CheckGeometry.fineLineAt(i)), ctx).getWidth());
            }
        }
        check(widest > 0 && widest <= Theme.CAR_GFX_FINE_LABEL_EVERY_PX, "widest label " + widest + " px fits in " + Theme.CAR_GFX_FINE_LABEL_EVERY_PX);
        int labelled = -1;
        for (int i = 0; i < CheckGeometry.fineLines(1440); i++) {
            if (CheckGeometry.fineLabelled(i)) {
                check(labelled < 0 || CheckGeometry.fineLineAt(i) - labelled >= Theme.CAR_GFX_FINE_LABEL_EVERY_PX, "labels are at least 50 px apart");
                labelled = CheckGeometry.fineLineAt(i);
            }
        }
    }

    static void fineSwitch() {
        Fake hud = new Fake(true);
        ScreenCheck c = new ScreenCheck(hud);
        check(c.set(ScreenCheck.CAR_GRAPHICS_FINE), "on");
        eq(ScreenCheck.CAR_GRAPHICS_FINE, c.mode());
        check(hud.up, "drawn at once, no car read needed (L16 S2)");
        eq(ScreenCheck.CAR_GRAPHICS_FINE, hud.shown);
        c.setHidden(true);
        check(!hud.up && c.isHidden(), "Hide removes the window");
        c.setHidden(false);
        check(hud.up, "Show brings it back");
        c.carState(Event.Gear.P, 20, false);
        eq(ScreenCheck.OFF, c.mode());
        check(c.set(ScreenCheck.CAR_GRAPHICS_FINE), "on again");
        c.leftPage();
        eq(ScreenCheck.OFF, c.mode());
    }

    static void carSteps() {
        int c = Theme.CAR_GFX_COLOUR;
        eq(0xFF, c >>> 24);
        for (int ruler : Theme.RULER_COLOURS) {
            check(ruler != c, "no ruler colour is the car graphics colour");
        }
        check(c != Theme.SCREEN_CHECK_INK && c != Theme.hudRed && c != Theme.hudAmber, "not white, red or amber, which the car uses");
        check((Theme.CAR_GFX_GRID_COLOUR >>> 24) < 0xFF && (Theme.CAR_GFX_GRID_COLOUR >>> 24) < (Theme.CAR_GFX_MAJOR_COLOUR >>> 24),
                "the grid is dim, the labelled lines a little less");
        eq(c & 0xFFFFFF, Theme.CAR_GFX_GRID_COLOUR & 0xFFFFFF);
        check(RailWindow.checkAlpha() <= 0.8f, "the overlay alpha rule");
        check(Theme.CAR_GFX_TEXT_PX >= 16, "label text size");
    }

    /** L16 S2: every mode starts in any gear and at any speed, and draws at once. */
    static void anyGear() {
        for (int mode : new int[] {ScreenCheck.RULERS, ScreenCheck.MATRIX, ScreenCheck.CAR_GRAPHICS, ScreenCheck.CAR_GRAPHICS_FINE}) {
            Fake hud = new Fake(true);
            ScreenCheck c = new ScreenCheck(hud);
            check(c.set(mode), "on " + mode);
            check(hud.up && c.isOn(), "drawn with no car read, mode " + mode);
            eq(mode, hud.shown);
        }
    }

    /** L16 S3: the first good read of moving stops every mode, with the note, unless the switch is on. */
    static void motionStops() {
        double[] kmh = {0, 0, 0, 0.1, -3, 50, 0};
        Event.Gear[] gear = {Event.Gear.D, Event.Gear.R, Event.Gear.UNKNOWN, Event.Gear.P, Event.Gear.N, Event.Gear.D, Event.Gear.D};
        boolean[] stops = {true, true, false, true, true, true, true};
        for (int mode : new int[] {ScreenCheck.RULERS, ScreenCheck.MATRIX, ScreenCheck.CAR_GRAPHICS, ScreenCheck.CAR_GRAPHICS_FINE}) {
            for (int i = 0; i < kmh.length; i++) {
                Fake hud = new Fake(true);
                ScreenCheck c = new ScreenCheck(hud);
                check(c.set(mode), "on");
                c.carState(gear[i], kmh[i], false);
                String at = "mode " + mode + " " + gear[i] + " " + kmh[i];
                check(c.isOn() == !stops[i] && hud.up == !stops[i], at);
                check(c.stoppedByMotion() == stops[i], "note " + at);
            }
            Fake hud = new Fake(true);
            ScreenCheck c = new ScreenCheck(hud);
            check(c.set(mode), "on");
            c.carState(Event.Gear.D, 50, true);
            check(c.isOn() && hud.up && !c.stoppedByMotion(), "the switch keeps it running, mode " + mode);
            c.carState(Event.Gear.P, 0, false);
            check(c.isOn(), "P at rest stays on");
            c.carState(Event.Gear.D, 50, false);
            check(!c.isOn() && !hud.up && c.stoppedByMotion(), "the switch turned off stops it");
            check(c.set(mode), "on again");
            check(!c.stoppedByMotion(), "a new check clears the note");
            c.off();
            check(!c.stoppedByMotion(), "Off by hand leaves no note");
        }
        Fake hud = new Fake(true);
        ScreenCheck c = new ScreenCheck(hud);
        c.carState(Event.Gear.D, 50, false);
        check(!c.isOn() && !c.stoppedByMotion(), "nothing on, nothing stopped, no note");
        eq("Stopped: the car moved", Theme.CHECK_STOPPED_NOTE);
    }

    private static final class FakeWatch implements ScreenCheck.Watch {
        int starts;
        int stops;
        boolean running;
        ScreenCheck check;

        @Override
        public void start(ScreenCheck c) {
            starts++;
            running = true;
            check = c;
        }

        @Override
        public void stop() {
            stops++;
            running = false;
        }
    }

    /** L16a: the car is read by the check itself from the moment it is on, so motion stops it with no page involved. */
    static void ownWatch() {
        for (int mode : new int[] {ScreenCheck.RULERS, ScreenCheck.MATRIX, ScreenCheck.CAR_GRAPHICS, ScreenCheck.CAR_GRAPHICS_FINE}) {
            Fake hud = new Fake(true);
            FakeWatch w = new FakeWatch();
            ScreenCheck c = new ScreenCheck(hud, w);
            check(!w.running, "nothing read while off");
            check(c.set(mode), "on");
            check(w.running && w.check == c, "reading starts with the check, mode " + mode);
            c.carState(Event.Gear.D, 30, false);
            check(!c.isOn() && !w.running, "a read from the watch alone stops the check and the reading");
            check(c.stoppedByMotion(), "with the note");
            check(c.set(mode), "on again");
            c.off();
            check(!w.running, "Off stops the reading");
            check(c.set(mode), "on");
            c.leftPage();
            check(w.running == c.isOn(), "leaving the page leaves the watch as the check is");
        }
        Fake hud = new Fake(false);
        FakeWatch w = new FakeWatch();
        ScreenCheck c = new ScreenCheck(hud, w);
        check(!c.set(ScreenCheck.RULERS) && !w.running, "a refused window reads nothing");
        hud = new Fake(true);
        w = new FakeWatch();
        c = new ScreenCheck(hud, w);
        c.set(ScreenCheck.RULERS);
        c.setHidden(true);
        c.set(ScreenCheck.OFF);
        check(!w.running, "set Off stops it");
    }

    /** L16 S5: a failed or unknown read never stops a check and never starts one. */
    static void unknownKeeps() {
        for (int mode : new int[] {ScreenCheck.RULERS, ScreenCheck.MATRIX, ScreenCheck.CAR_GRAPHICS, ScreenCheck.CAR_GRAPHICS_FINE}) {
            Fake hud = new Fake(true);
            ScreenCheck c = new ScreenCheck(hud);
            check(c.set(mode), "on");
            c.carState(Event.Gear.UNKNOWN, Double.NaN, false);
            c.carState(Event.Gear.P, Double.NaN, false);
            c.carState(Event.Gear.UNKNOWN, 0, false);
            check(c.isOn() && hud.up && !c.stoppedByMotion(), "unreadable reads keep it, mode " + mode);
            c.carState(Event.Gear.P, 0, false);
            c.carState(Event.Gear.N, 0, false);
            check(c.isOn() && hud.up, "P and N at rest keep it");
        }
    }

    /** L16 S4: the switch is developer-only, off by default, cleared with developer mode, and not a user setting. */
    static void keepSwitch() throws Exception {
        WizardTests.Store store = new WizardTests.Store();
        AppPrefs prefs = new AppPrefs(store);
        eq("keep_checks", AppPrefs.KEEP_CHECKS);
        check(!prefs.keepChecks(), "default off");
        store.edit().putBoolean(AppPrefs.KEEP_CHECKS, true).apply();
        check(!prefs.keepChecks(), "stored on but developer mode off: off");
        prefs.setDevMode(true);
        check(prefs.keepChecks(), "on with developer mode");
        prefs.setDevMode(false);
        check(!prefs.keepChecks(), "developer mode off turns it off");
        prefs.setDevMode(true);
        check(!prefs.keepChecks(), "and it stays off after");
        check(!WizardModel.hasSettings(java.util.Arrays.asList(AppPrefs.KEEP_CHECKS)), "not a user setting (Resets' keys)");
        eq("Keep screen tests while driving", DevMode.KEEP_CHECKS_LABEL);
        eq("For supervised testing only: screen checks keep running while the car moves.", DevMode.KEEP_CHECKS_NOTE);
    }

    /** One good car read at rest in P. */
    private static void read(ScreenCheck c) {
        c.carState(Event.Gear.P, 0, false);
    }

    static void carHide() {
        Fake hud = new Fake(true);
        ScreenCheck c = new ScreenCheck(hud);
        c.setHidden(true);
        check(!c.isHidden(), "Hide does nothing while off");
        check(c.set(ScreenCheck.CAR_GRAPHICS), "on");
        int shows = hud.shows;
        c.setHidden(true);
        check(c.isHidden() && c.isOn(), "hidden but the check stays on");
        check(!hud.up, "window removed: no frames running");
        read(c);
        check(!hud.up, "reads while hidden draw nothing");
        eq(shows, hud.shows);
        c.setHidden(false);
        check(hud.up && !c.isHidden(), "Show brings it back");
        c.setHidden(true);
        c.off();
        check(!hud.up && !c.isOn() && !c.isHidden(), "off while hidden ends clean");
        check(c.set(ScreenCheck.CAR_GRAPHICS), "on again");
        check(!c.isHidden(), "a new check starts shown");
        c.setHidden(true);
        c.carState(Event.Gear.D, 40, false);
        check(!c.isOn() && !c.isHidden(), "ends while hidden too");
        check(c.set(ScreenCheck.CAR_GRAPHICS), "on");
        c.setHidden(true);
        hud.accept = false;
        c.setHidden(false);
        check(!c.isOn(), "a refusal on Show leaves Off");
        hud.accept = true;
        check(c.set(ScreenCheck.CAR_GRAPHICS), "on");
        c.leftPage();
        check(!c.isOn() && !hud.up, "leaving the page turns car graphics off");
        check(c.set(ScreenCheck.MATRIX), "matrix");
        c.leftPage();
        check(c.isOn(), "Rulers and Matrix are not tied to the page");
    }

    /** Refuter 179 must-fix 3: the strokes of every marker, their width included, stay inside the box and so inside the area. */
    static void carInk() {
        int[][] sets = {DEFAULTS, {0, 0, 0, 0}, {0, 20, 108, 156}, {110, 0, 0, 136}};
        for (int[] in : sets) {
            for (int k = 0; k < 4; k++) {
                int[] b = CheckGeometry.markerBox(k, 1440, 480, in);
                float[] ink = CheckGeometry.markerInk(k, b);
                check(ink[0] >= in[0] && ink[1] >= in[1] && ink[2] <= 1440 - in[2] && ink[3] <= 480 - in[3],
                        "marker " + k + " ink " + java.util.Arrays.toString(ink) + " inside the area");
                check(ink[0] >= b[0] && ink[1] >= b[1] && ink[2] <= b[2] && ink[3] <= b[3], "marker " + k + " ink inside its box");
            }
        }
        int[] box = {0, 0, 40, 40};
        eq(0, CheckGeometry.markerLines(CheckGeometry.TOP_LEFT, box).length);
        eq(0, CheckGeometry.markerLines(CheckGeometry.TOP_RIGHT, box).length);
        eq(3, CheckGeometry.markerLines(CheckGeometry.BOTTOM_LEFT, box).length);
        eq(2, CheckGeometry.markerLines(CheckGeometry.BOTTOM_RIGHT, box).length);
    }

    static void threeModes() {
        Fake hud = new Fake(true);
        ScreenCheck c = new ScreenCheck(hud);
        eq(ScreenCheck.OFF, c.mode());
        eq(ScreenCheck.RULERS, c.nextMode());
        check(c.set(c.nextMode()), "rulers");
        eq(ScreenCheck.RULERS, hud.shown);
        check(c.set(c.nextMode()), "matrix");
        eq(ScreenCheck.MATRIX, c.mode());
        eq(ScreenCheck.MATRIX, hud.shown);
        check(c.set(c.nextMode()), "car graphics");
        eq(ScreenCheck.CAR_GRAPHICS, c.mode());
        check(hud.up, "car graphics draw at once");
        check(c.set(c.nextMode()), "car graphics, fine");
        eq(ScreenCheck.CAR_GRAPHICS_FINE, c.mode());
        check(hud.up, "fine draws at once");
        eq(ScreenCheck.CAR_GRAPHICS_FINE, hud.shown);
        check(c.set(c.nextMode()), "back to off");
        eq(ScreenCheck.OFF, c.mode());
        check(!hud.up, "Off draws nothing: the window is gone");
    }
}
