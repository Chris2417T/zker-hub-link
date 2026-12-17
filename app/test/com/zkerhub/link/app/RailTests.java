package com.zkerhub.link.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Plain-JVM tests for the collapsible rail, the sign part without a background, the HUD size range and the outward ring glow
 * (DECISIONS S93 to S99, refuter 121's attack list). Nothing here touches an Android class: the motion, the layout, the anchor
 * and the glow curves are plain Java, and what only a window or a canvas can show is checked in the source or left to the
 * screen (listed SKIPPED in the builder report).
 */
public final class RailTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    private static final class Clock implements Anim.Clock {
        long t = 1000;

        @Override
        public long now() {
            return t;
        }
    }

    private static final float[] SIZES = Theme.RAIL_SCALES;
    private static final float[] DENSITIES = {1f, 2.25f};
    private static final int SCREEN_H = 1080;

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("S93 1 first run: closed, progress 0, nothing moving, no frames (railExpanded_defaultFalse, startCollapsed)", RailTests::startCollapsed);
        run("S93 2-3 toggle: stored once, reaches its target and stops (toggle_storesOnceAndReachesTarget)", RailTests::toggleReaches);
        run("S93 4 reverse at 0.1, 0.5 and 0.9: no step in height or angle (reverseAt_noHeightOrAngleStep)", RailTests::reverseNoStep);
        run("S93 5 five taps in 300 ms: the last wins, no frames after, no Undo entry (rapidTaps_lastWins_framesZero)", RailTests::rapidTaps);
        run("S93 7 a hold on the chevron drags and never toggles (holdOnChevron_dragNoToggle)", RailTests::holdNoToggle);
        run("S93 14 taps on the hidden list do nothing: hits follow the visible height (hit_respectsVisibleHeight)", RailTests::hitVisible);
        run("S93 8 back from the edge tab: the stored state at once, no motion (reveal_snapsToStored)", RailTests::revealSnaps);
        run("S93 13, 16 Hide everything and stopping stop the frames (hideEverythingMidMotion_framesStop, stopDrive_frameLoopsZero)", RailTests::framesStop);
        run("S93 11 frames run while the list moves and not while idle (refresh_railMotionKeepsFrames_idleStops)", RailTests::framesWhileMoving);
        run("S96 the chevron's tap height is at least 56 dp at every size step (chevronTarget_minAtEverySize)", RailTests::chevronTarget);
        run("S93 10 a new size step mid-motion: the height tracks the progress (setSizeMidMotion_heightTracksProgress)", RailTests::sizeMidMotion);
        run("S93 11 the collapsed height holds the largest sign (collapsedHeight_fitsLargerSign)", RailTests::collapsedFits);
        run("S93 12 the main sign is dim when it has no value, collapsed too (collapsed_dimWhenNoValue)", RailTests::dimWhenNoValue);
        run("S93 15 the chevron has 3:1 on its own halo, day and night (chevronContrast_dayNight)", RailTests::chevronContrast);
        run("S96 C4 the chevron turns 180 degrees in step with the progress", RailTests::chevronTurns);
        run("S96 C5 Reset and Undo cover the rail's state and the glow (resetKeys_includeRailExpanded)", RailTests::resetKeys);
        run("S93 9 day or night mid-motion: colours change and the progress does not (restyleMidMotion_progressUnchanged)", RailTests::restyleKeepsProgress);
        run("S96 C6 a stored change of the rail state alone never restarts a motion (settingsChangedMidMotion_noRestart)", RailTests::noRestart);
        run("S96 C1 the HUD's source is on top, full size, whatever the order (collapsed_mainSignWhenNotFirst, case 18)", RailTests::mainFirst);
        run("S93 only Anim animates: no animator, no View.animate(), no setRotation (AppRules)", RailTests::onlyAnim);
        run("S94 the sign part has no background; the list has it, at the stored opacity, sliding with the list", RailTests::signPartTransparent);
        run("S94 the rail background is a 0 to 100 % slider in 5 % steps; the old values stay valid", RailTests::backgroundSlider);
        run("S95, S98 the HUD size is 10 to 100 %, ten presets, a stored 160 reads as 100", RailTests::hudRange);
        run("S95 the sign draws at 10 %: no zero or negative size, a ring of at least 1 px, the number inside the face", RailTests::smallSign);
        run("S97 the glow: outside the ring only, strength scales opacity and reach, default 70, no clipping", RailTests::glow);
        run("S97 the Glow strength slider, its key, Reset and the section", RailTests::glowSlider);
        run("S99 every slider has - and +: new Slider( appears only in Widgets.sliderOf", RailTests::slidersOnlyThroughSliderOf);
        run("E1 (RL1) every text in the rail's list is at least the 16 dp floor, scaled with the step and never under 14 dp, and write() never shrinks under it", RailTests::textFloor);
        run("E2 (RL1) no \"No HUD\" row: the list ends at the last button and has no note", RailTests::noNoteRow);
        run("E3 (RL2) each list button has its icon, the slash only while off, and a word of at least the floor under it, inside the box; Settings has the gear", RailTests::buttonIconsAndWords);
        run("E5 (Q23) a caption is the source's name only (Map, Car) and the speed label the source word only (GPS, Car)", RailTests::captionsNameOnly);
        run("E6 (Q23) the off line is gone from the rail's list and from its layout", RailTests::noOffLine);
        run("E8 (Q21) the gear glyph has its own Theme arrays, inside the 24 grid, drawn by Icons.gear", RailTests::gearGlyph);
        run("E9 (RL1) the open list, with every off icon showing, fits the 849 and 697 dp windows at every step", RailTests::listFitsWindow);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " rail cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   rail " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL rail " + name + ": " + t);
        }
    }

    /* ---------------------------------------------------------------- helpers */

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void eq(Object expected, Object actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }

    private static void near(double expected, double actual, double eps, String what) {
        if (Math.abs(expected - actual) > eps) {
            throw new AssertionError(what + ": expected " + expected + " +/- " + eps + " but was " + actual);
        }
    }

    private static String read(String relative) throws IOException {
        return new String(Files.readAllBytes(probeDir.resolve(relative)), StandardCharsets.UTF_8);
    }

    private static String src(String name) throws IOException {
        return read("src/com/zkerhub/link/app/" + name + ".java");
    }

    /** The text from the first {@code from} to the next {@code to} after it. */
    private static String between(String s, String from, String to) {
        int a = s.indexOf(from);
        check(a >= 0, "found: " + from);
        int b = s.indexOf(to, a + from.length());
        check(b >= 0, "found after it: " + to);
        return s.substring(a, b);
    }

    private static int count(String s, String what) {
        int n = 0;
        for (int i = s.indexOf(what); i >= 0; i = s.indexOf(what, i + what.length())) {
            n++;
        }
        return n;
    }

    /** A motion that is part way to its target: run the clock until the progress first reaches {@code p}. */
    private static void advanceTo(RailMotion m, Clock clock, float p, boolean opening) {
        for (int i = 0; i < 5000; i++) {
            float now = m.progress();
            if (opening ? now >= p : now <= p) {
                return;
            }
            clock.t += 1;
        }
        throw new AssertionError("never reached " + p);
    }

    private static RailLayout layout(float density, float scale, boolean osm, boolean car, int hud) {
        return RailLayout.of(density, scale, osm, car, hud);
    }

    private static double luminance(int c) {
        double[] v = {(c >> 16 & 255) / 255.0, (c >> 8 & 255) / 255.0, (c & 255) / 255.0};
        for (int i = 0; i < 3; i++) {
            v[i] = v[i] <= 0.03928 ? v[i] / 12.92 : Math.pow((v[i] + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }

    private static double contrast(int a, int b) {
        double x = luminance(a);
        double y = luminance(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    /* ---------------------------------------------------------------- the motion */

    static void startCollapsed() throws Exception {
        eq(false, SettingsCodec.railExpanded(new HashMap<String, Object>()));
        Map<String, Object> odd = new HashMap<>();
        odd.put(SettingsCodec.RAIL_EXPANDED, 7);
        eq(false, SettingsCodec.railExpanded(odd));
        odd.put(SettingsCodec.RAIL_EXPANDED, true);
        eq(true, SettingsCodec.railExpanded(odd));
        Clock clock = new Clock();
        RailMotion m = new RailMotion(clock);
        eq(0f, m.progress());
        check(!m.target() && !m.moving(), "closed and still");
        check(!DriveService.needsFrames(false, m.moving(), true), "no frame is started for a closed rail");
        // A drive that starts open starts open, with no motion (case 16)
        m.start(true);
        eq(1f, m.progress());
        check(m.target() && !m.moving(), "open and still");
        // The first layout is the collapsed one: the main sign and the chevron
        RailLayout l = layout(1, 1, true, true, Options.OSM);
        eq(l.collapsedHeight(), l.heightAt(0));
        check(l.collapsedHeight() < l.heightAt(1), "closed is shorter than open");
        check(src("DriveService").contains("view.startExpanded(prefs.railExpanded());"), "a drive starts in the stored state");
    }

    static void toggleReaches() throws Exception {
        Clock clock = new Clock();
        RailMotion m = new RailMotion(clock);
        eq(true, m.toggle());
        check(m.moving(), "moving after the tap");
        float last = 0;
        for (int i = 0; i < 400; i++) {
            clock.t += 1;
            float p = m.progress();
            check(p >= last - 1e-6f && p <= 1, "monotonic and inside 0..1: " + p);
            last = p;
        }
        eq(1f, m.progress());
        check(!m.moving(), "stopped at the target");
        eq(false, m.toggle());
        clock.t += Theme.RAIL_SLIDE_MS + 1;
        eq(0f, m.progress());
        check(!m.moving(), "stopped closed");
        // The tap stores the state exactly once, and the chevron's turn comes from the same progress
        String placer = src("RailPlacer");
        String body = between(placer, "public void chevron()", "@Override");
        eq(1, count(body, "setRailExpanded("));
        check(body.contains("view.toggleExpanded()"), "the tap drives the motion directly (C6)");
        eq(1, count(src("RailView"), "host.chevron()"));
    }

    static void reverseNoStep() throws Exception {
        for (float p : new float[] {0.1f, 0.5f, 0.9f}) {
            Clock clock = new Clock();
            RailMotion m = new RailMotion(clock);
            RailLayout l = layout(1, 1, true, true, Options.OSM);
            m.toggle();
            advanceTo(m, clock, p, true);
            float before = m.progress();
            float heightBefore = l.heightAt(before);
            float angleBefore = RailLayout.chevronAngle(before);
            m.toggle();
            float after = m.progress();
            eq(before, after);
            eq(heightBefore, l.heightAt(after));
            eq(angleBefore, RailLayout.chevronAngle(after));
            // And it goes down from there, never up first, and ends closed
            float prev = after;
            for (int i = 0; i < 400; i++) {
                clock.t += 1;
                float now = m.progress();
                check(now <= prev + 1e-6f, "turns round at " + p + ", then only falls: " + now + " after " + prev);
                prev = now;
            }
            eq(0f, m.progress());
        }
    }

    static void rapidTaps() throws Exception {
        Clock clock = new Clock();
        RailMotion m = new RailMotion(clock);
        boolean last = false;
        for (int i = 0; i < 5; i++) {
            last = m.toggle();
            clock.t += 75;
        }
        eq(true, last);
        eq(true, m.target());
        clock.t += Theme.RAIL_SLIDE_MS + 1;
        eq(1f, m.progress());
        check(!m.moving() && !DriveService.needsFrames(false, m.moving(), true), "no frame left running");
        // Six taps in all end closed
        for (int i = 0; i < 3; i++) {
            m.toggle();
            clock.t += 10;
        }
        eq(false, m.target());
        clock.t += Theme.RAIL_SLIDE_MS + 1;
        eq(0f, m.progress());
        // A tap is the rail's own motion: nothing of the quick panel's Undo is involved
        for (String name : new String[] {"RailPlacer", "RailView", "RailMotion"}) {
            check(!src(name).contains("QuickModel") && !src(name).contains("Undo"), name + " names no Undo");
        }
    }

    static void holdNoToggle() throws Exception {
        String view = src("RailView");
        String up = between(view, "case MotionEvent.ACTION_UP:", "case MotionEvent.ACTION_CANCEL:");
        int drag = up.indexOf("host.dragEnd(rawX, rawY, downX, false);");
        int tap = up.indexOf("host.chevron()");
        check(drag >= 0 && tap > drag, "the chevron's tap is in the branch after the drag's");
        check(up.indexOf("} else {", drag) < tap, "the chevron's tap is only in the not-dragging branch");
        check(up.contains("tap && hit == RailLayout.CHEVRON"), "a press that wandered off is no tap");
        eq(1, count(view, "host.chevron()"));
        // A wandered press and a long-press both leave the stored state alone
        check(view.contains("if (dragging) {\n                    endTouch();\n                    host.dragEnd(rawX, rawY, downX, false);"),
                "a drag ends without any chevron call");
    }

    static void hitVisible() {
        for (float density : DENSITIES) {
            for (float scale : SIZES) {
                RailLayout l = layout(density, scale, true, true, Options.OSM);
                for (float p : new float[] {0f, 0.3f, 1f}) {
                    // The list lies after the head (S136), so a content point is moved by the offset to meet the window
                    float shown = l.headLen() + l.listLen() * p;
                    for (int i = 0; i < l.button.length; i++) {
                        float[] b = l.button[i];
                        float cy = (b[1] + b[3]) / 2 + l.contentOffset(p, RailLayout.DOWN);
                        int got = l.hit((b[0] + b[2]) / 2, cy, p, RailLayout.DOWN);
                        if (cy >= shown) {
                            check(got != RailLayout.HUD && got != RailLayout.CHIME && got != RailLayout.VISUAL && got != RailLayout.SETTINGS,
                                    "a hidden button is hit: scale " + scale + " p " + p + " button " + i + " got " + got);
                        } else {
                            eq(new int[] {RailLayout.HUD, RailLayout.CHIME, RailLayout.VISUAL, RailLayout.SETTINGS}[i], got);
                        }
                    }
                    // The toggle is a square about the arrow (S179a O3, not the rail's whole width), and it is where it was whatever the progress
                    float mid = l.toggleAlong(p, RailLayout.DOWN);
                    eq(RailLayout.CHEVRON, l.hit(l.axis - l.chevronH / 2 + 1, mid, p, RailLayout.DOWN));
                    eq(RailLayout.CHEVRON, l.hit(l.axis + l.chevronH / 2 - 1, mid, p, RailLayout.DOWN));
                    eq(RailLayout.CHEVRON, l.hit(l.axis, mid, p, RailLayout.DOWN));
                    check(l.hit(0, mid, p, RailLayout.DOWN) != RailLayout.CHEVRON && l.hit(l.width, mid, p, RailLayout.DOWN) != RailLayout.CHEVRON, "not the rail's whole width");
                    eq(RailLayout.NONE, l.hit(l.axis, shown + 1, p, RailLayout.DOWN));
                }
                // Collapsed: nothing but the toggle answers below the main sign
                for (float y = 0; y < l.collapsedHeight(); y += 3) {
                    int got = l.hit(l.axis, y, 0, RailLayout.DOWN);
                    check(got == RailLayout.NONE || got == RailLayout.CHEVRON, "collapsed hit " + got + " at " + y);
                }
            }
        }
    }

    static void revealSnaps() throws Exception {
        for (boolean open : new boolean[] {true, false}) {
            Clock clock = new Clock();
            RailMotion m = new RailMotion(clock);
            m.start(!open);
            m.expand(open);
            clock.t += 100;
            check(m.moving(), "part way");
            m.hide(true);
            check(!m.moving(), "hidden: nothing to draw, no frame wanted");
            m.hide(false);
            eq(open ? 1f : 0f, m.progress());
            check(!m.moving(), "back at its target with no motion");
        }
        // Changed while hidden: it comes back in the new state
        Clock clock = new Clock();
        RailMotion m = new RailMotion(clock);
        m.hide(true);
        m.expand(true);
        check(!m.moving(), "a change while hidden makes no motion");
        m.hide(false);
        eq(1f, m.progress());
        // P3: the view hands every hide and every return to the motion, or it would come back mid-slide
        String hide = between(src("RailView"), "void setHidden(boolean on, boolean right) {", "boolean isHidden()");
        check(hide.contains("if (hidden != on) {") && hide.contains("hidden = on;") && hide.contains("motion.hide(on);")
                && hide.contains("requestLayout();") && hide.contains("invalidate();"), "setHidden tells the motion and the layout");
        check(hide.indexOf("hidden = on;") < hide.indexOf("motion.hide(on);"), "the motion is told after the state is set");
    }

    static void framesStop() throws Exception {
        check(!DriveService.needsFrames(false, true, false), "the rail is hidden: its motion needs no frames");
        check(DriveService.needsFrames(true, true, false), "an effect still does");
        String service = src("DriveService");
        check(service.contains("needsFrames(controller.animating(), view.moving(), railUp())"), "refresh asks with the session's state");
        String teardown = between(service, "private void teardown()", "@Override\n    public void onDestroy()");
        check(teardown.contains("frames.stop();") && teardown.contains("view.release();") && teardown.contains("window.hide();"),
                "the end of the drive stops the loop and drops the touch");
        eq(0, Anim.frameLoops());
        // A motion that was running when the drive ended draws nothing further: RailMotion starts no loop of its own
        for (String bad : new String[] {"Choreographer", "Anim.Frames", "postDelayed", "ValueAnimator", "Handler"}) {
            check(!src("RailMotion").contains(bad), "RailMotion has no " + bad);
        }
    }

    static void framesWhileMoving() throws Exception {
        Clock clock = new Clock();
        RailMotion m = new RailMotion(clock);
        m.toggle();
        clock.t += 50;
        check(DriveService.needsFrames(false, m.moving(), true), "moving: frames run");
        clock.t += Theme.RAIL_SLIDE_MS;
        check(!DriveService.needsFrames(false, m.moving(), true), "idle: they stop");
        String service = src("DriveService");
        String refresh = between(service, "private void refresh()", "/** F4/F5/F6");
        check(refresh.contains("frames.start();") && refresh.contains("frames.stop();"), "refresh starts and stops the loop");
        check(refresh.contains("controller.animating()"), "the engine's own need for frames is still asked");
    }

    /* ---------------------------------------------------------------- the layout */

    static void chevronTarget() {
        for (float density : DENSITIES) {
            for (float scale : SIZES) {
                RailLayout l = layout(density, scale, true, true, Options.OSM);
                check(l.chevronH >= Theme.TOUCH_MIN_DP * density - 1e-3f, "scale " + scale + ": chevron row " + l.chevronH);
                check(l.chevronH >= Theme.RAIL_CHEVRON_ROW_DP * density * scale - 1e-3f, "scale " + scale + ": never below its drawn row");
            }
        }
        eq(56, Theme.TOUCH_MIN_DP);
    }

    static void sizeMidMotion() throws Exception {
        for (float p : new float[] {0f, 0.3f, 0.7f, 1f}) {
            float previous = 0;
            for (float scale : SIZES) {
                RailLayout l = layout(1, scale, true, true, Options.OSM);
                near(l.listTop + p * (l.height - l.listTop) + l.chevronH, l.heightAt(p), 1e-3, "height at " + p);
                check(l.heightAt(p) > previous, "a bigger step is taller at " + p);
                previous = l.heightAt(p);
            }
        }
        String view = src("RailView");
        String setSize = between(view, "void setSize(int step)", "void setState(");
        check(!setSize.contains("motion"), "a new size step leaves the motion's progress alone");
        // P11: a new height of the rail asks the window for a new layout, once, and only when it changed
        String sync = between(view, "void sync() {", "/** The tab's width in pixels");
        check(sync.contains("if (winW != laidOutWidth || winH != laidOutHeight) {\n            laidOutWidth = winW;\n            laidOutHeight = winH;\n            requestLayout();\n        }"),
                "a changed size is remembered and asks for a layout");
        check(sync.contains("invalidate();"), "and the rail is drawn again");
        check(between(view, "void setState(RailState next)", "/** The rail draws the sign").contains("requestLayout();"), "new sources ask for a layout");
        check(between(view, "void setSize(int step)", "void setState(").contains("requestLayout();"), "a new size step does too");
    }

    static void collapsedFits() throws Exception {
        for (float density : DENSITIES) {
            for (float scale : SIZES) {
                RailLayout l = layout(density, scale, true, true, Options.CAR);
                float box = l.signBox[0];
                float d = SignRenderer.diameterOf(box);
                float reach = l.signReach[0];
                near(RailLayout.signExtent(box, l.axis), reach, 1e-3, "the renderer is given the one extent");
                near(l.signCy[0] + reach, l.listTop, 1e-3, "the list starts where the main sign's reach ends");
                near(l.listTop + l.chevronH, l.collapsedHeight(), 1e-3, "collapsed height");
                for (WarningLook.Motion motion : WarningLook.Motion.values()) {
                    WarningLook look = WarningLook.DEFAULT.toBuilder().size(WarningLook.Size.BOTH).motion(motion).glow(true).build();
                    // What the renderer really draws at full warning and full glow, from the sign's centre
                    float dd = d * SignRenderer.scale(look, 1);
                    float shake = SignRenderer.shakeAmp(look, d);
                    float glow = SignRenderer.glowWidth(dd, shake, reach, Theme.PERCENT);
                    float drawn = dd * Theme.RING_OUTER + shake + glow;
                    check(drawn <= l.axis + 1e-3f, "inside the rail's width: " + motion + " scale " + scale);
                    check(l.signCy[0] - drawn >= -1e-3f, "not cut at the top: " + motion + " scale " + scale);
                    check(l.signCy[0] + drawn <= l.listTop + 1e-3f,
                            "no ring or glow under the list: " + motion + " scale " + scale + " density " + density + " drawn " + (l.signCy[0] + drawn) + " list " + l.listTop);
                }
            }
        }
        // The numbers of the report: at 1 x the ring reaches 53.3 dp and the glow 62 dp or more, and the list starts below both
        RailLayout open = layout(1, 1, true, true, Options.OSM);
        float d = SignRenderer.diameterOf(open.signBox[0]);
        float ring = d * Theme.SCALE_SIGN * Theme.RING_OUTER;
        near(53.3, ring, 0.05, "the Larger sign's ring");
        check(open.listTop - open.signCy[0] >= ring + d * Theme.SHAKE_AMP + 5, "the list starts below the ring, its shake and most of the glow: " + (open.listTop - open.signCy[0]));
        check(open.listTop - open.signCy[0] > 62, "below the 62 dp the old layout allowed");
        // The extent grows with the box, and is one place: the layout, the view and the test all read it
        check(RailLayout.signExtent(200, 1000) > RailLayout.signExtent(100, 1000), "a bigger box reaches further");
        near(66, RailLayout.signExtent(104, 66), 1e-3, "never past the half width");
        check(src("RailView").contains("l.signReach[i]") && !src("RailView").contains("box / 2 + pad"), "the view draws with the layout's reach");
    }

    static void dimWhenNoValue() throws Exception {
        String view = src("RailView");
        String sign = between(view, "private void sign(Canvas c, RailLayout l, int i)", "private void caption(");
        check(sign.contains("float opacity = has ? 1 : Theme.RAIL_DIM_ALPHA;"), "no value: 0.55 of the opacity");
        eq(0.55f, Theme.RAIL_DIM_ALPHA);
        String draw = between(view, "private void drawStyle(", "/** What the list holds");
        int main = draw.indexOf("sign(c, l, 0);");
        int open = draw.indexOf("if (open > 0) {");
        check(main >= 0 && main < open, "the main sign is drawn whether the list is open or not");
    }

    static void chevronContrast() {
        for (boolean night : new boolean[] {false, true}) {
            Theme.apply(night);
            check(contrast(Theme.chevronInk, Theme.chevronHalo) >= Theme.CONTROL_CONTRAST_MIN, "chevron night=" + night);
            check(contrast(Theme.chevronInk, Theme.chevronHalo) >= 3, "3:1 on its own halo, night=" + night);
            boolean listed = false;
            for (int[] pair : Theme.controlPairs()) {
                listed |= pair[0] == Theme.chevronInk && pair[1] == Theme.chevronHalo;
            }
            check(listed, "the pair is in the contrast list the tests walk");
        }
        Theme.apply(false);
    }

    static void chevronTurns() {
        eq(0f, RailLayout.chevronAngle(0));
        eq(180f, RailLayout.chevronAngle(1));
        eq(90f, RailLayout.chevronAngle(0.5f));
        eq(180f, RailLayout.chevronAngle(3));
        eq(0f, RailLayout.chevronAngle(-1));
        eq(180f, Theme.CHEVRON_TURN_DEG);
    }

    static void mainFirst() {
        // Case 18: the HUD takes the car source while OSM is shown: the car sign is on top, at full size
        RailLayout l = layout(1, 1, true, true, Options.CAR);
        eq(RailLayout.CAR, l.kind[0]);
        eq(RailLayout.OSM, l.kind[1]);
        check(l.full[0] && !l.full[1], "the car sign is the full one");
        near(Theme.SIGN_DP, l.signBox[0], 1e-3, "full size on top");
        near(Theme.SIGN_DP * Theme.RAIL_SMALL_SIGN, l.signBox[1], 1e-3, "the other is small");
        near(l.listTop, l.signCy[0] + l.signReach[0], 1e-3, "the collapsed rail ends with the main sign and its reach");
        // OSM taken: the order is as in S85
        RailLayout osm = layout(1, 1, true, true, Options.OSM);
        eq(RailLayout.OSM, osm.kind[0]);
        eq(RailLayout.CAR, osm.kind[1]);
        // The source taken is not shown: the standalone warning sign leads
        RailLayout stand = layout(1, 1, true, false, Options.CAR);
        eq(RailLayout.STANDALONE, stand.kind[0]);
        eq(RailLayout.OSM, stand.kind[1]);
        check(stand.full[0], "the standalone sign is full size");
        // Every mix has exactly one full sign and it is first
        for (boolean osmShown : new boolean[] {true, false}) {
            for (boolean carShown : new boolean[] {true, false}) {
                for (int hud : new int[] {Options.NONE, Options.OSM, Options.CAR}) {
                    RailLayout m = layout(1, 1, osmShown, carShown, hud);
                    check(m.full[0], "first is full: " + osmShown + carShown + hud);
                    for (int i = 1; i < m.signs; i++) {
                        check(!m.full[i], "only one full sign");
                    }
                    int seen = 0;
                    for (int i = 0; i < m.signs; i++) {
                        seen += m.kind[i] == RailLayout.OSM ? 1 : 0;
                    }
                    eq(osmShown ? 1 : 0, seen);
                }
            }
        }
    }

    static void resetKeys() throws Exception {
        List<String> reset = Arrays.asList(SettingsCodec.RESET_KEYS);
        check(reset.contains(SettingsCodec.RAIL_EXPANDED), "Reset puts the list back to closed");
        check(reset.contains(SettingsCodec.GLOW_STRENGTH), "and the glow to its default");
        check(Arrays.asList(SectionKeys.of(PageFrame.pageNamed("Overlay"))).contains(SettingsCodec.RAIL_EXPANDED), "the display section resets it too");
        // The codec comment no longer says Reset leaves the rail's state alone
        String codec = src("SettingsCodec");
        check(codec.contains("and the rail's list closed"), "the comment says the list is reset");
        // Undo after Reset: the screen snapshots exactly RESET_KEYS before it removes them, so the stored list state comes back
        String page = src("SettingsActivity");
        check(page.contains("widgets.changing(\"Reset all settings\", SettingsCodec.RESET_KEYS);"), "Undo covers every reset key");
        Map<String, Object> stored = new HashMap<>();
        stored.put(SettingsCodec.RAIL_EXPANDED, true);
        Map<String, Object> saved = new HashMap<>();
        for (String key : SettingsCodec.RESET_KEYS) {
            saved.put(key, stored.get(key));
        }
        eq(true, saved.get(SettingsCodec.RAIL_EXPANDED));
        // Reset removes the key, and the codec reads the default: closed
        stored.remove(SettingsCodec.RAIL_EXPANDED);
        eq(false, SettingsCodec.railExpanded(stored));
        // The key's value is a bool, so the restore puts a bool back
        check(saved.get(SettingsCodec.RAIL_EXPANDED) instanceof Boolean, "a yes or no");
    }

    static void restyleKeepsProgress() throws Exception {
        String view = src("RailView");
        String restyle = between(view, "void restyle()", "/** Hidden:");
        check(!restyle.contains("motion") && restyle.contains("renderer.restyle()"), "restyle changes colours only");
        Clock clock = new Clock();
        RailMotion m = new RailMotion(clock);
        m.toggle();
        clock.t += 100;
        float p = m.progress();
        Theme.apply(true);
        Theme.apply(false);
        eq(p, m.progress());
        check(m.moving(), "still moving");
        String service = src("DriveService");
        String r = between(service, "private void restyle(Options options)", "/** The session switches");
        check(!r.contains("setExpanded") && !r.contains("startExpanded"), "a restyle never sets the list's state");
    }

    static void noRestart() throws Exception {
        check(DriveService.railOnly(SettingsCodec.RAIL_EXPANDED), "the rail's own key");
        for (String key : SettingsCodec.RESET_KEYS) {
            check(DriveService.railOnly(key) == key.equals(SettingsCodec.RAIL_EXPANDED), "only the rail's key: " + key);
        }
        check(!DriveService.railOnly(AppPrefs.EDITS_REV), "the edits' key is not the rail's");
        // P6: no other stored key is the rail's own: the place, the side and the rest still go the full way
        int keys = 0;
        for (java.lang.reflect.Field f : SettingsCodec.class.getDeclaredFields()) {
            if (f.getType() == String.class && java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.getName().equals(f.getName().toUpperCase())
                    && !f.getName().equals("RAIL_EXPANDED")) {
                f.setAccessible(true);
                Object key = f.get(null);
                if (key instanceof String && ((String) key).matches("[a-z]+(_[a-z0-9]+)+")) {
                    keys++;
                    check(!DriveService.railOnly((String) key), "not the rail's only: " + f.getName());
                }
            }
        }
        check(keys > 30, "the walk found the keys: " + keys);
        check(!DriveService.railOnly(SettingsCodec.Y) && !DriveService.railOnly(SettingsCodec.SIDE) && !DriveService.railOnly(SettingsCodec.HIDDEN),
                "Y, SIDE and HIDDEN");
        check(!DriveService.railOnly("") && !DriveService.railOnly(SettingsCodec.RAIL_EXPANDED + "x") && !DriveService.railOnly(null), "an exact match only");
        // The same state again, mid-motion, leaves the curve exactly as it was
        Clock a = new Clock();
        Clock b = new Clock();
        RailMotion plain = new RailMotion(a);
        RailMotion told = new RailMotion(b);
        plain.toggle();
        told.toggle();
        for (int i = 0; i < 40; i++) {
            a.t += 10;
            b.t += 10;
            told.expand(true);
            told.expand(true);
            eq(plain.progress(), told.progress());
        }
        eq(1f, told.progress());
        String service = src("DriveService");
        String rail = between(service, "private void onRailChanged()", "/** The stored settings changed");
        for (String full : new String[] {"controller.apply(", "restyle(", "applyQuick(", "placer.apply(", "applyHud(", "loadLooks("}) {
            check(!rail.contains(full), "the rail's change runs no " + full);
        }
        check(rail.contains("view.setExpanded(prefs.railExpanded())") && rail.contains("refresh()"), "it follows the stored state and refreshes");
        check(service.contains("public void rail() {\n                onRailChanged();"), "the rail reaction goes there (the key is routed in SettingsScreenTests.frameDriveListener)");
    }

    static void onlyAnim() throws Exception {
        try (Stream<Path> files = Files.list(probeDir.resolve("src/com/zkerhub/link/app"))) {
            for (Path f : (Iterable<Path>) files::iterator) {
                String name = f.getFileName().toString();
                if (name.equals("Anim.java")) {
                    continue;
                }
                String code = new String(Files.readAllBytes(f), StandardCharsets.UTF_8);
                for (String bad : new String[] {"setRotation(", ".animate(", "ValueAnimator", "ObjectAnimator", "AnimatorSet", "setDuration(",
                    "LayoutTransition"}) {
                    check(!code.contains(bad), name + " uses " + bad);
                }
            }
        }
        check(read("test/com/zkerhub/link/readings/ProbeTests.java").contains("\"setRotation(\""), "AppRules names setRotation");
        // The slide is read from the clock inside Anim
        check(src("Anim").contains("static final class Slide"), "the slide is in Anim");
    }

    /* ---------------------------------------------------------------- S94 */

    static void signPartTransparent() throws Exception {
        String view = src("RailView");
        String draw = between(view, "protected void onDraw(Canvas c)", "private void list(");
        // quick-hub Q4: the list's box, its fill and its border, is the shared RailButtons.list, which the floating quick button draws with too
        int bg = draw.indexOf("buttons.list(c, left, top, right, bottom, radius, dp(Theme.RAIL_LINE_DP));");
        int open = draw.indexOf("if (open > 0) {");
        int chevron = draw.indexOf("chevron(c, l, open, turn);");
        check(open >= 0 && bg > open && bg < chevron, "the background is drawn only inside the list's block");
        check(count(draw, "buttons.list(") == 1 && !draw.contains("Theme.railBg"), "one background, drawn by the shared routine");
        check(!draw.contains("drawRoundRect"), "nothing is drawn as a rectangle in the view itself: the shared routine draws the box");
        check(draw.contains("from + l.listLen() * open}};") && draw.contains("l.headLen() + l.after * open, h}"), "the background spans the part of the list that is open and follows the list's motion");
        // P5: the 1 px border belongs to the list alone: one stroke, from the list's top, inside the shared routine's box
        String box = between(src("RailButtons"), "void list(", "void tile(");
        check(box.contains("c.drawRoundRect(left, top, right, bottom, radius, radius, fill);") && count(box, "Theme.railBg") == 1, "the background spans the box given");
        check(count(box, "drawRoundRect") == 2, "the list's fill and its border, nothing else");
        check(count(box, "Theme.line") == 1 && count(box, "Paint.Style.STROKE") == 1, "one border");
        check(box.contains("c.drawRoundRect(left + line / 2, top + line / 2, right - line / 2, bottom - line / 2, radius, radius, fill);"),
                "the border runs from the list's top to its bottom, not round the sign");
        int border = box.indexOf("Theme.line");
        check(box.indexOf("fill.setStyle(Paint.Style.FILL);", border) > border, "and the fill style is put back after it");
        String chev = between(view, "private void chevron(Canvas c, RailLayout l, float open, RailTurn turn)", "private void sign(");
        check(!chev.contains("railBg") && chev.contains("Theme.chevronHalo"), "the chevron has no background of its own, only a halo");
        // The list's background follows the stored opacity, 0 to 100 %
        for (int pct : new int[] {0, 5, 35, 80, 100}) {
            Theme.apply(false, pct);
            eq(255 * pct / 100, Theme.railBg >>> 24);
            Theme.apply(true, pct);
            eq(255 * pct / 100, Theme.railBg >>> 24);
        }
        Theme.apply(false);
    }

    static void backgroundSlider() throws Exception {
        for (int v = 0; v <= 100; v += 5) {
            eq(v, new Options(0, 0, 0, 0, 0, 0, false, true, v).opacity);
        }
        for (int old : new int[] {40, 60, 80, 100}) {
            eq(old, new Options(0, 0, 0, 0, 0, 0, false, true, old).opacity);
        }
        for (int bad : new int[] {-5, 1, 57, 101, 105, 1000}) {
            eq(Theme.OPACITY_DEFAULT, new Options(0, 0, 0, 0, 0, 0, false, true, bad).opacity);
        }
        eq(80, Theme.OPACITY_DEFAULT);
        eq(0, Theme.OPACITY_MIN);
        eq(5, Theme.OPACITY_STEP);
        String page = src("SettingsActivity");
        String row = between(page, "widgets.slider(\"Rail background\"", "Widgets.withUnit(\" %\")));");
        check(row.contains("SettingsCodec.OPACITY") && row.contains("Theme.OPACITY_MIN, Theme.PERCENT, Theme.OPACITY_STEP"), "the row's range and step");
        check(row.contains("hard to read"), "the sub-text warns about low values");
        check(!page.contains("widgets.choice(\"Rail background\""), "no row of buttons any more");
        // The value now stored is the one the drive reads
        Map<String, Object> m = new HashMap<>();
        m.put(SettingsCodec.OPACITY, 35);
        eq(35, SettingsCodec.options(m).opacity);
        m.put(SettingsCodec.OPACITY, 0);
        eq(0, SettingsCodec.options(m).opacity);
    }

    /* ---------------------------------------------------------------- S95, S98 */

    static void hudRange() throws Exception {
        eq(10, Theme.HUD_SIZE_MIN);
        eq(100, Theme.HUD_SIZE_MAX);
        eq(Arrays.asList(10, 20, 30, 40, 50, 60, 70, 80, 90, 100), toList(Theme.HUD_SIZE_PRESETS));
        check(Theme.HUD_SIZE_MIN <= Theme.HUD_DEFAULT_SIZE && Theme.HUD_DEFAULT_SIZE <= Theme.HUD_SIZE_MAX, "the default is inside the range");
        eq(45, Theme.HUD_DEFAULT_SIZE);
        eq(10, HudLayout.clampSize(0));
        eq(10, HudLayout.clampSize(-30));
        eq(10, HudLayout.clampSize(10));
        eq(100, HudLayout.clampSize(100));
        eq(100, HudLayout.clampSize(101));
        eq(100, HudLayout.clampSize(160));
        eq(100, HudLayout.clampSize(125));
        // A stored 160 reads as 100, whichever way it arrives
        Map<String, Object> m = new HashMap<>();
        m.put(SettingsCodec.HUD_SIZE, 160);
        eq(100, HudLayout.clampSize(SettingsCodec.integer(m, SettingsCodec.HUD_SIZE, HudLayout.DEFAULT_SIZE)));
        m.put(SettingsCodec.HUD_SIZE, 160L);
        eq(100, HudLayout.clampSize(SettingsCodec.integer(m, SettingsCodec.HUD_SIZE, HudLayout.DEFAULT_SIZE)));
        check(src("AppPrefs").contains("return HudLayout.clampSize(SettingsCodec.integer(all(), SettingsCodec.HUD_SIZE"), "the stored size is clamped when read");
        // The slider's step is no coarser than 5, and the presets wrap
        check(Theme.HUD_STEP_PCT <= 5, "step " + Theme.HUD_STEP_PCT);
        String page = src("HudPage");
        check(page.contains("Theme.HUD_SIZE_PRESETS") && page.contains("new ChoiceRow(context)"), "the presets wrap in a ChoiceRow");
        check(page.contains("Theme.HUD_SIZE_MIN, Theme.HUD_SIZE_MAX, Theme.HUD_STEP_PCT"), "the slider covers the range");
        // X and Y keep the sign on the display at every size
        for (int size = Theme.HUD_SIZE_MIN; size <= Theme.HUD_SIZE_MAX; size++) {
            int e = HudLayout.extent(size);
            for (int p : new int[] {0, 7, 50, 100}) {
                check(HudLayout.left(p, size) >= 0 && HudLayout.left(p, size) + e <= Theme.HUD_WIDTH_PX, "x at " + size);
                check(HudLayout.top(p, size) >= 0 && HudLayout.top(p, size) + e <= Theme.HUD_HEIGHT_PX, "y at " + size);
            }
        }
    }

    private static List<Integer> toList(int[] v) {
        List<Integer> out = new ArrayList<>();
        for (int x : v) {
            out.add(x);
        }
        return out;
    }

    static void smallSign() {
        float d = HudLayout.diameter(Theme.HUD_SIZE_MIN);
        near(18, d, 1e-4, "10 % is 18 px");
        for (float scale : new float[] {1f, 1.3f}) {
            float dd = d * scale;
            float stroke = SignRenderer.ringStroke(dd);
            check(stroke >= 1, "a ring of at least 1 px: " + stroke);
            check(dd * Theme.RING_OUTER - stroke / 2 > 0, "a ring with a radius");
        }
        check(SignRenderer.ringStroke(1000) == 1000 * Theme.RING_WIDTH, "a big sign keeps its share");
        int box = HudLayout.extent(Theme.HUD_SIZE_MIN);
        check(box > 0, "a box");
        float reach = SignRenderer.reach(box);
        for (WarningLook.Size size : WarningLook.Size.values()) {
            WarningLook look = WarningLook.DEFAULT.toBuilder().size(size).glow(true).build();
            float dd = d * SignRenderer.scale(look, 1);
            for (int pct = 0; pct <= 100; pct += 5) {
                float g = SignRenderer.glowWidth(dd, SignRenderer.shakeAmp(look, d), reach, pct);
                check(g >= 0 && !Float.isNaN(g), "glow width " + g);
                check(g == 0 || g / Theme.GLOW_STEPS > 0, "a glow step above zero");
            }
        }
        // The number never leaves the face, at any width of text
        for (String text : new String[] {"5", "40", "120", "888", "—"}) {
            float em = d * Theme.NUMBER_SIZE;
            float measured = text.equals("—") ? em : text.length() * 0.75f * em;
            float shown = SignRenderer.numberSize(d, measured);
            check(shown > 0 && !Float.isNaN(shown), "number size " + shown);
            check(measured / em * shown <= d * Theme.NUMBER_MAX_WIDTH + 1e-3f, text + " inside the face");
            check(measured / em * shown <= d * (1 - 2 * Theme.RING_WIDTH), text + " inside the ring");
        }
        eq(d * Theme.NUMBER_SIZE, SignRenderer.numberSize(d, 0));
        // The box and the window are never smaller than the drawn sign, so nothing is cut at 10 %
        check(HudLayout.extent(10) >= d * (Theme.SCALE_SIGN + 2 * Theme.GLOW_WIDTH), "the extent holds the larger sign and its glow");
    }

    /* ---------------------------------------------------------------- S97 */

    static void glow() throws Exception {
        eq(70, Theme.GLOW_STRENGTH_DEFAULT);
        // 30 % is the glow that was in use: its opacity, and 0.67 of the full reach (0.86 of it at 70 %, all of it at 100 %)
        near(Theme.GLOW_STRENGTH, SignRenderer.glowOpacity(30), 1e-6, "opacity at 30 %");
        near(Theme.GLOW_REF_REACH, SignRenderer.glowReach(30), 1e-6, "reach at 30 %");
        near(0.86, SignRenderer.glowReach(70), 5e-3, "reach at 70 %");
        near(0, SignRenderer.glowOpacity(0), 1e-6, "none at 0");
        near(0, SignRenderer.glowReach(0), 1e-6, "no reach at 0");
        near(1, SignRenderer.glowOpacity(100), 1e-6, "full at 100");
        near(1, SignRenderer.glowReach(100), 1e-6, "full reach at 100");
        // The strength scales both, and never down as it goes up
        float lastO = -1;
        float lastR = -1;
        for (int pct = 0; pct <= 100; pct += 5) {
            check(SignRenderer.glowOpacity(pct) > lastO && SignRenderer.glowReach(pct) > lastR, "both rise at " + pct);
            lastO = SignRenderer.glowOpacity(pct);
            lastR = SignRenderer.glowReach(pct);
        }
        check(SignRenderer.glowOpacity(70) > Theme.GLOW_STRENGTH * 1.5f, "70 % is clearly stronger than the old glow");
        check(SignRenderer.glowReach(70) > Theme.GLOW_REF_REACH, "and reaches further");
        int weak = SignRenderer.glowAlpha(0, 32, 1, 30);
        int strong = SignRenderer.glowAlpha(0, 32, 1, 70);
        check(strong > weak && weak > 0, "alpha " + weak + " to " + strong);
        eq(0, SignRenderer.glowAlpha(0, 32, 1, 0));
        eq(weak, SignRenderer.glowAlpha(0, 32, 1));
        check(SignRenderer.glowAlpha(0, 32, 1, 100) <= Theme.ALPHA_MAX, "never above the alpha ceiling");
        // It starts at the ring's outer edge and fades outward; nothing is drawn inside the ring
        String draw = between(src("SignRenderer"), "if (glowNow > 0) {", "tone(face, k);");
        check(draw.contains("c.drawCircle(x, cy, dd * ringOuter + (i + 0.5f) * step, glow);"), "each layer is outside the ring's outer edge, at its own radius");
        check(!draw.contains("ringOuter -") && !draw.contains("ringRadius"), "none inside it");
        check(count(draw, "drawCircle") == 1 && draw.contains("glow.setStrokeWidth(step);") && draw.contains("float step = glowNow / n;"),
                "one ring per step, a step wide, nothing scaled");
        // The strength reaches both the width and the alpha of what is drawn
        String head = between(src("SignRenderer"), "void draw(Canvas c, float cx, float cy, float d, float reach, SignState s, float opacity)", "if (glowNow > 0) {");
        check(head.contains("glowWidth(dd, shakeAmp(look, d), reach, glowPct)"), "the strength sets the width");
        check(draw.contains("glow.setAlpha(glowAlpha(i, n, effect * k, glowPct));"), "and the alpha");
        check(EdgeGeometry.glowLevel(0, 32) > EdgeGeometry.glowLevel(31, 32), "it fades outward");
        // The room is the full glow's, whatever the strength: the box, the window and the view never lose margin
        for (int size = Theme.HUD_SIZE_MIN; size <= Theme.HUD_SIZE_MAX; size += 10) {
            int box = HudLayout.extent(size);
            float d = HudLayout.diameter(size);
            float reach = SignRenderer.reach(box);
            for (WarningLook.Size s : WarningLook.Size.values()) {
                for (WarningLook.Motion motion : WarningLook.Motion.values()) {
                    WarningLook look = WarningLook.DEFAULT.toBuilder().size(s).motion(motion).glow(true).build();
                    float dd = d * SignRenderer.scale(look, 1);
                    for (int pct = 0; pct <= 100; pct += 5) {
                        float g = SignRenderer.glowWidth(dd, SignRenderer.shakeAmp(look, d), reach, pct);
                        check(dd * Theme.RING_OUTER + g + SignRenderer.shakeAmp(look, d) <= reach + 1e-2f, "glow inside the box at " + size + " " + pct);
                    }
                    check(SignRenderer.glowWidth(dd, SignRenderer.shakeAmp(look, d), reach, 100)
                            >= SignRenderer.glowWidth(dd, SignRenderer.shakeAmp(look, d), reach, 70), "reach grows with strength");
                }
            }
        }
        near(0.134, Theme.GLOW_WIDTH, 1e-6, "the margin round the sign is unchanged");
        // The renderer reads the strength when it is styled, not while it draws
        String r = src("SignRenderer");
        check(count(r, "Theme.glowPct") == 2, "read at construction and in restyle only");
        // The same renderer draws the rail's sign and the HUD's, and both restyle on a change
        check(src("DriveService").contains("hud.restyle();") && src("DriveService").contains("view.restyle();"), "both signs take a new strength");
    }

    static void glowSlider() throws Exception {
        eq(0, Theme.GLOW_STRENGTH_MIN);
        eq(5, Theme.GLOW_STRENGTH_STEP);
        eq(70, SettingsCodec.glowStrength(new HashMap<String, Object>()));
        Map<String, Object> m = new HashMap<>();
        for (int v = 0; v <= 100; v += 5) {
            m.put(SettingsCodec.GLOW_STRENGTH, v);
            eq(v, SettingsCodec.glowStrength(m));
        }
        for (int bad : new int[] {-5, 33, 105, 999}) {
            m.put(SettingsCodec.GLOW_STRENGTH, bad);
            eq(70, SettingsCodec.glowStrength(m));
        }
        check(Arrays.asList(SettingsCodec.RESET_KEYS).contains(SettingsCodec.GLOW_STRENGTH), "Reset puts it back");
        check(Arrays.asList(SectionKeys.of(SettingsPages.SIGN)).contains(SettingsCodec.GLOW_STRENGTH), "the Sign section resets it");
        for (int page = 0; page < 9; page++) {
            if (page != SettingsPages.SIGN) {
                check(!Arrays.asList(SectionKeys.of(page)).contains(SettingsCodec.GLOW_STRENGTH), "in no other section: " + page);
            }
        }
        String visual = src("VisualPage");
        String row = between(visual, "widgets.sliderOf(\"Glow strength\"", "Widgets.withUnit(\" %\")), new Rule() {");
        check(row.contains("Theme.GLOW_STRENGTH_MIN") && row.contains("Theme.PERCENT") && row.contains("Theme.GLOW_STRENGTH_STEP"), "0 to 100 in 5 % steps");
        check(row.contains("SettingsCodec.GLOW_STRENGTH"), "its stored key");
        check(src("AppPrefs").contains("int glowStrength()"), "the drive reads it");
    }

    /* ---------------------------------------------------------------- S99 */

    static void slidersOnlyThroughSliderOf() throws Exception {
        int total = 0;
        try (Stream<Path> files = Files.list(probeDir.resolve("src/com/zkerhub/link/app"))) {
            for (Path f : (Iterable<Path>) files::iterator) {
                String name = f.getFileName().toString();
                String code = new String(Files.readAllBytes(f), StandardCharsets.UTF_8);
                int n = count(code, "new Slider(");
                if (name.equals("Widgets.java")) {
                    eq(1, n);
                    String of = between(code, "Parts(final Spec sp, boolean pin) {", "\n    }\n");
                    check(of.contains("newSlider(") && between(code, "Slider newSlider(", "\n    }\n").contains("new Slider("), "the one constructor call is in newSlider, which Parts calls");
                    check(of.contains("HoldButton"), "Parts puts - and + at its ends");
                    check(between(code, "private LinearLayout sliderOf(", "\n    }\n").contains("new Parts(")
                            && between(code, "LinearLayout sliderCard(", "\n    }\n").contains("new Parts("), "both slider rows are made of Parts");
                } else {
                    check(n == 0, name + " builds a Slider itself");
                }
                total += n;
            }
        }
        eq(1, total);
    }
    /* ---------------------------------------------------------------- D-E: the rail's list density (U3 RL1, RL2) */

    private static final int[] SOURCES = {Options.OSM, Options.CAR, Options.NONE};

    /** Every layout of the rail: upright, row and mirrored row, at every size step and density, every source shown and every HUD source. */
    private static void eachLayout(java.util.function.BiConsumer<RailLayout, Float> each) {
        for (float density : DENSITIES) {
            for (float scale : SIZES) {
                for (boolean osm : new boolean[] {false, true}) {
                    for (boolean car : new boolean[] {false, true}) {
                        for (int hud : SOURCES) {
                            each.accept(RailLayout.of(density, scale, osm, car, hud), scale);
                            each.accept(RailLayout.rowOf(density, scale, osm, car, hud), scale);
                            each.accept(RailLayout.rowMirrorOf(density, scale, osm, car, hud), scale);
                        }
                    }
                }
            }
        }
    }

    /** E1: the floor's numbers, the clamp in write(), and every dp size a list text draws at is at the floor or above. */
    static void textFloor() throws Exception {
        eq(16, Theme.RAIL_TEXT_FLOOR_DP);
        eq(14, Theme.RAIL_TEXT_MIN_DP);
        float[] want = {14, 16, 19.2f, 22.4f};
        for (float density : DENSITIES) {
            for (int i = 0; i < SIZES.length; i++) {
                near(want[i] * density, RailLayout.textFloor(density, SIZES[i]), 1e-3, "the floor at step " + SIZES[i] + ", density " + density);
            }
        }
        String view = src("RailView");
        String write = between(view, "Typeface face, float opacity) {", "\n    }\n");
        check(write.contains("Math.max(RailLayout.textFloor(density, hidden ? 1 : scale), SignRenderer.fit("), "write() takes the larger of the floor and the fitted size");
        for (String gone : new String[] {"LABEL_TEXT_DP", "CAPTION_TEXT_DP", "SMALL_TEXT_DP", "NOTE_TEXT_DP"}) {
            check(!view.contains(gone) && !src("Theme").contains(gone), gone + " is gone: the list's text sizes are the floor");
        }
        // every text the list, the captions and the buttons write is drawn from a Theme size at or above the floor
        String drawn = between(view, "private void list(", "private void offIcons(") + between(view, "private void caption(", "private void drawTab(");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:write\\(c, [^;]*?|float size = dp\\()Theme\\.([A-Z_]+_DP)").matcher(drawn);
        int seen = 0;
        while (m.find()) {
            int dp = Theme.class.getDeclaredField(m.group(1)).getInt(null);
            check(dp >= Theme.RAIL_TEXT_FLOOR_DP, m.group(1) + " is " + dp + " dp, under the floor");
            seen++;
        }
        check(seen >= 5, "the sizes were found: " + seen);
        // the hidden tab keeps its own sizes: the floor is the list's, never the tab's
        check(!src("TabPlan").contains("RAIL_TEXT") && !src("SignRenderer").contains("RAIL_TEXT") && !src("PreviewTile").contains("RAIL_TEXT")
                && !between(view, "private void drawTab(", "private int touchTarget(").contains("textFloor"), "the floor is not applied to the hidden tab");
    }

    /** E2: no note row: the column's height is the last button plus the pad, and nothing of "No HUD" is left. */
    static void noNoteRow() throws Exception {
        eachLayout((l, scale) -> {
            if (!l.row) {
                float pad = Theme.RAIL_PAD_DP * l.width / Theme.RAIL_WIDTH_DP;
                // quick-hub O5: the Quick tile has its own row under Settings, so the list ends at it and the pad
                near(l.quick[3] + pad, l.height, 1e-2, "the list ends at the last button and the pad");
            }
        });
        for (String gone : new String[] {"noteBase", "noteCx"}) {
            boolean has = true;
            try {
                RailLayout.class.getDeclaredField(gone);
            } catch (NoSuchFieldException e) {
                has = false;
            }
            check(!has, "RailLayout has no " + gone);
        }
        check(!src("RailView").contains("No HUD") && !src("RailView").contains("state.noHud"), "the view draws no No HUD");
        check(!src("Theme").contains("NOTE_HEIGHT_DP"), "the note's height is gone");
    }

    /** E3: the icon and the word of each button, inside its box, the word at the floor or above, the slash only while off. */
    static void buttonIconsAndWords() throws Exception {
        eq(5, RailLayout.WORDS.length);
        eq("Quick", RailLayout.WORDS[RailLayout.BTN_QUICK]);
        check("HUD".equals(RailLayout.WORDS[RailLayout.BTN_HUD]) && "Chime".equals(RailLayout.WORDS[RailLayout.BTN_CHIME])
                && "Visual".equals(RailLayout.WORDS[RailLayout.BTN_VISUAL]) && "Settings".equals(RailLayout.WORDS[RailLayout.BTN_SETTINGS]), "the words (Q21)");
        for (float density : DENSITIES) {
            for (float scale : SIZES) {
                for (RailLayout l : new RailLayout[] {RailLayout.of(density, scale, true, true, Options.OSM), RailLayout.rowOf(density, scale, true, true, Options.OSM)}) {
                    float word = Math.max(Theme.BUTTON_TEXT_DP * density * scale, RailLayout.textFloor(density, scale));
                    float[][] boxes = {l.button[0], l.button[1], l.button[2], l.button[3], l.quick};
                    for (float[] b : boxes) {
                        check(b[3] - b[1] >= Theme.TOUCH_MIN_DP * density - 1e-3, "a button is at least the touch minimum high");
                        float[] at = RailLayout.buttonContent(b, density, scale, word);
                        String here = " at " + density + " x " + scale;
                        check(at[1] >= b[1] && at[1] + at[2] <= b[3], "the icon is inside the box vertically" + here);
                        check(at[0] >= b[0] && at[0] + at[2] <= b[2], "the icon is inside the box across" + here);
                        near((b[0] + b[2]) / 2, at[0] + at[2] / 2, 1e-3, "the icon is centred");
                        check(at[3] - word * Theme.RAIL_BTN_WORD_BASELINE >= at[1] + at[2], "the word's line starts below the icon" + here);
                        check(at[3] + word * 0.25f <= b[3], "the word's descent is inside the box" + here);
                    }
                }
            }
        }
        // quick-hub Q4: the button's drawing is the shared RailButtons.tile, which the rail's list and the floating quick button both use
        String button = between(src("RailButtons"), "void tile(", "void row(");
        check(button.contains("off ? 1 : 0, 0)"), "the slash is drawn only while off, and no Z's");
        check(button.contains("glyphs.gear(") && button.contains("RailLayout.WORDS[which]") && button.contains("glyphs.sliders("), "Settings has the gear, Quick the sliders, every button its word");
        check(between(src("RailView"), "private void button(", "private void drawTab(").contains("buttons.tile(c, box, which, off, radius, density, scale, false)"), "the rail's button goes through it");
        check(button.contains("Theme.buttonInk") && button.contains("Theme.buttonBg"), "the icon is in the button's own ink on its own background");
        String list = between(src("RailView"), "private void list(", "private void offIcons(");
        check(list.contains("RailLayout.BTN_HUD, !state.hudOn, radius)") && list.contains("RailLayout.BTN_CHIME, !state.chimeOn, radius)")
                && list.contains("RailLayout.BTN_VISUAL, state.visualOff, radius)") && list.contains("RailLayout.BTN_SETTINGS, false, radius)")
                && list.contains("l.quick, RailLayout.BTN_QUICK, false, radius)"), "each button is off by its own switch, Settings and Quick never");
    }

    /** E5: the caption's text and the speed label are words, never an age or a reason. */
    static void captionsNameOnly() throws Exception {
        RailState s = new RailState();
        s.osmAge = "59 min";
        s.carAge = "12 min";
        eq("Map", s.osmCaption());
        eq("Car", s.carCaption());
        eq("GPS", new RailState().speedLabel);
        String drive = src("DriveController");
        check(drive.contains("s.speedLabel = \"Car\";") && !drive.contains("\"GPS, car: \""), "the label is the source word, the reason is kept apart in carWhy");
        check(drive.contains("s.carWhy = carWhy;"), "the reason is kept for the Sources page");
    }

    /** E6: the off line is not drawn and its row is not in the layout (the slashed buttons and icons say it). */
    static void noOffLine() throws Exception {
        check(!src("RailView").contains("offLine()") && !src("RailView").contains("l.offBase"), "the view does not draw the off line");
        try {
            RailLayout.class.getDeclaredField("offBase");
            throw new AssertionError("RailLayout still has offBase");
        } catch (NoSuchFieldException expected) {
            // gone
        }
        // the speed block is the number and one line, then the gap, then the first button
        RailLayout l = RailLayout.of(1, 1, true, true, Options.OSM);
        float lineTop = l.sourceBase - Theme.SPEED_NOTE_LINE_DP * Theme.NOTE_LINE_BASELINE;
        near(l.button[0][1], lineTop + Theme.SPEED_NOTE_LINE_DP + Theme.GAP_DP, 1e-3, "the buttons follow the one line at the gap");
    }

    /** E8: the gear. */
    static void gearGlyph() throws Exception {
        for (float[] c : Theme.ICON_GEAR_CIRCLES) {
            eq(3, c.length);
            check(c[0] - c[2] >= 0 && c[0] + c[2] <= Theme.BRAND_ICON_GRID && c[1] - c[2] >= 0 && c[1] + c[2] <= Theme.BRAND_ICON_GRID, "a gear circle is inside the grid");
        }
        eq(8, Theme.ICON_GEAR_TEETH.length);
        for (float[] t : Theme.ICON_GEAR_TEETH) {
            eq(4, t.length);
            for (float v : t) {
                check(v >= 0 && v <= Theme.BRAND_ICON_GRID, "a tooth is inside the grid");
            }
            // each tooth runs outward from the ring
            float r0 = (float) Math.hypot(t[0] - 12, t[1] - 12);
            float r1 = (float) Math.hypot(t[2] - 12, t[3] - 12);
            check(r0 >= Theme.ICON_GEAR_CIRCLES[0][2] - 0.1f && r1 > r0, "a tooth runs outward from the ring");
        }
        check(src("Icons").contains("void gear(Canvas c, float x, float y, float size, int ink)") && between(src("Icons"), "void gear(", "\n    }\n").contains("Theme.ICON_GEAR_TEETH"), "Icons draws the gear from the Theme arrays");
    }

    /**
     * E9: the list's height at the car's two window heights. With every off icon showing and the list open it fits 849 dp at the 0.8 and 1.0 steps and
     * 697 dp at 0.8; with no icon showing it fits 697 dp at 1.0 (0.48 dp to spare). The 1.2 and 1.4 steps never fitted whole (they are cut to the free
     * area by {@link RailPlace#crop}, which always keeps the window inside it): measured slack in the report.
     */
    static void listFitsWindow() throws Exception {
        float density = 1;
        float gap = RailPlace.gap(density);
        // quick-hub O5: the Quick tile adds one row (and its gap) to the upright list. The list fits as it did apart from that row: 849 dp at 0.8 and 1.0 whole
        // with every icon; 697 dp at 0.8 with every icon and at 1.0 with none are over by no more than the Quick tile's own row, which RailPlace.crop cuts
        // (reported to the owner: the last tile is partly cut there)
        Object[][] fits = {{849, 0.8f, 7, false}, {849, 1f, 7, false}, {697, 0.8f, 7, true}, {697, 1f, 0, true}};
        for (Object[] f : fits) {
            RailLayout l = RailLayout.of(density, (Float) f[1], true, true, Options.OSM);
            float quickRow = (l.quick[3] - l.quick[1]) + Theme.TARGET_GAP_DP * density * (Float) f[1];
            for (int grow : new int[] {RailLayout.DOWN, RailLayout.UP}) {
                float[] lim = RailPlace.limits(l, grow, (Integer) f[2], true, (Integer) f[0], gap);
                float over = lim[0] - lim[1];
                check(over <= ((Boolean) f[3] ? quickRow : 0) + 1e-3f, "the open list fits " + f[0] + " dp at step " + f[1] + ", icons " + f[2] + ", grow " + grow + ": top " + lim[0] + " bottom " + lim[1]);
            }
        }
        // whatever the step, the window is cropped to the free area
        for (int windowDp : new int[] {849, 697}) {
            for (float scale : SIZES) {
                RailLayout l = RailLayout.of(density, scale, true, true, Options.OSM);
                int[] w = RailPlace.crop(RailPlace.rect(l, 1, RailLayout.DOWN, 300, windowDp / 2f), 1600, windowDp);
                check(w[1] >= 0 && w[1] + w[3] <= windowDp, "the window stays inside " + windowDp + " dp at step " + scale);
            }
        }
    }
}
