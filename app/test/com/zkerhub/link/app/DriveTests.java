package com.zkerhub.link.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Plain-JVM tests for the A3a drive frame (DECISIONS S47, S48): the effect opacity, the controller that joins GPS, the
 * OSM file and the engine, the chime wave, the window flags and the sign text fit. Nothing here touches the Android
 * classes (the stubs in android.jar throw), so the parts that need a device are listed as SKIPPED in the builder report.
 */
public final class DriveTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    /** A bare position fix. */
    private static CarInputs.Fix fix(double lat, double lon, double mps, double bearing) {
        return new CarInputs.Fix(lat, lon, 5, mps, bearing);
    }

    private static final double PIE_LAT = 1.3393659;
    private static final double PIE_LON = 103.6799249;

    private static final class Clock implements DriveController.Clock {
        long t = 1000;

        @Override
        public long now() {
            return t;
        }
    }

    /** An effect with a clock of its own that each call sets: the real Fx reads its clock and takes no number (S56). */
    private static final class TFx {
        final Clock clock = new Clock();
        final Anim.Fx fx = new Anim.Fx(clock);

        void update(Output.State s, long at) {
            clock.t = at;
            fx.update(s);
        }

        float alpha(long at) {
            clock.t = at;
            return fx.alpha();
        }

        float phase(long at) {
            clock.t = at;
            return fx.phase();
        }

        boolean active(long at) {
            clock.t = at;
            return fx.active();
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

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("effect: fade is linear in time over 800 ms and ignores any animator scale", DriveTests::fxFade);
        run("effect: FADING to ON rises from the current opacity at 10, 400 and 790 ms (R10)", DriveTests::fxRise);
        run("effect: 60 s of ON/FADING swings never jumps more than one frame step (R9)", DriveTests::fxSwings);
        run("effect: the pulse runs during FADING and stops at OFF; PENDING looks like OFF", DriveTests::fxPulse);
        run("controller: GPS over the limit goes ON, then fades and ends (F16, F17, F18)", DriveTests::driveCycle);
        run("S141 controller: the live state carries the eased size, apart from the opacity", DriveTests::driveSize);
        run("controller: the amber level fades; one tick over the limit and 80.4/80.6 jitter never step it (S22, S65)", DriveTests::cautionFades);
        run("controller: no fix yet, lost fix and the OSM age (F9, F11)", DriveTests::fixLost);
        run("controller: no bearing still gives the limit (F10)", DriveTests::noBearing);
        run("controller: untagged road is shown as default and does not warn (F12)", DriveTests::untagged);
        run("controller: a bad map file shows Map error and nothing crashes (F14, R19)", DriveTests::mapError);
        run("controller: a fix after a later tick is not dropped; no speed means no speed event (R18)", DriveTests::stamps);
        run("controller: gear P cancels the chime and ends the warning (F6)", DriveTests::park);
        run("controller: the chime plays only when switched on (F21, F22)", DriveTests::chimeSwitch);
        run("controller: the not-equal mark ignores sources that show a dash (G7)", DriveTests::mismatch);
        run("controller: no location permission shows No GPS (F2)", DriveTests::noGps);
        run("car feed: speed is m/s x 3.6 with no rounding before the engine (S51, S57)", DriveTests::carSpeed);
        run("S144e controller: moving is gear known and not P, or a shown speed above 0; parked, speed 0 with no gear, and a stale or GPS-noise speed are not", DriveTests::moving);
        run("S177a O12 status line: the 10 combinations of running and gear (row 9 text), no 'park'", DriveTests::statusLine);
        run("S177 row 8: a moving car does not stop shouldStart (S177a O1)", DriveTests::startWhileMoving);
        run("car feed: gear P ends nothing, an unknown gear stays manual (S46, S57, S180)", DriveTests::carGear);
        run("car feed: speed refused while gear works keeps its reason on the rail (S59)", DriveTests::carSpeedRefusedGearWorks);
        run("car feed: the speed reaches the engine unrounded; a rounding plant fails (S51, S59)", DriveTests::carUnrounded);
        run("car feed: gate, absent and error send no event, say why, and GPS takes over (S27, S57)", DriveTests::carFailures);
        run("open start: first open, open while running, after Stop and return from a permission screen (S61)", DriveTests::openStart);
        run("chime wave: length, fades, peak and no click (S35)", DriveTests::wave);
        run("window flags: never keep the screen on; the rest of the screen stays touchable (G3, F25)", DriveTests::windowFlags);
        run("sign text fit: 3 digits fit at every size (F15)", DriveTests::textFit);
        run("theme: day and night differ, and the values are read each time", DriveTests::theme);
        run("chime: ends at length + margin and the next one plays, with no end marker (S56)", DriveTests::chimeEndsWithoutMarker);
        run("credits: OSM and LTA texts are on the screen (F27)", DriveTests::credits);
        run("F2 last location: own file, 2 min & 100 m throttle, teardown flush, legacy migration, never triggers settings listener", DriveTests::f2LastLocation);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " drive cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   drive " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL drive " + name + ": " + t);
        }
    }

    private static void statusLine() {
        String[] names = {"P", "R", "N", "D", "—"};
        Event.Gear[] gears = {Event.Gear.P, Event.Gear.R, Event.Gear.N, Event.Gear.D, Event.Gear.UNKNOWN};
        for (int i = 0; i < gears.length; i++) {
            // U14: the chip in the Speed limit card header reads "Running · D" or "Stopped · P", the gear letter live and "—" when unknown
            eq("Running · " + names[i], OpenStart.statusText(true, gears[i]));
            eq("Stopped · " + names[i], OpenStart.statusText(false, gears[i]));
            check(!OpenStart.statusText(true, gears[i]).toLowerCase().contains("park"), "no 'park' in the status text");
        }
    }

    /** S177a O1: the start decision has no speed or gear input, so a moving car starts the drive on open. */
    private static void startWhileMoving() {
        OpenStart.clearStopped();
        OpenStart open = new OpenStart();
        open.opened();
        check(open.shouldStart(false), "row 8: open with the car moving still starts the drive");
        check(OpenStart.startNow(false, false, false), "row 8: startNow takes stopped, exited and running only");
    }

    private static void openStart() {
        OpenStart.clearStopped();
        OpenStart.launched();
        OpenStart open = new OpenStart();
        // S186c A3: every resume starts, with or without a coming to the front; a drive that ended by itself starts again
        check(open.shouldStart(false), "S186c: a resume with no opened() starts (a recreate may start)");
        check(open.shouldStart(false), "S186c: a second resume starts again while no drive runs");
        check(!open.shouldStart(true), "S186a 4: a drive running is never started again");
        open.opened();
        check(open.shouldStart(false), "first attempt of a visit");
        check(!open.shouldStart(true), "opened while a drive runs, nothing starts");

        // S61, S120d: the home screen's one overlay retry and one location retry per visit, fresh at each opened() (A4)
        open = new OpenStart();
        open.opened();
        check(open.shouldStart(false), "10: first attempt");
        check(open.overlayStep(), "10: auto overlay step");
        check(open.shouldStart(false), "10: the return from the overlay screen starts");
        check(!open.overlayStep(), "10: the overlay retry is used up");
        open.opened();
        check(open.overlayStep(), "10: a new visit has its retry again");
        open = new OpenStart();
        open.opened();
        open.shouldStart(false);
        open.locationStep();
        check(!open.wizardTurn(), "5: the setup waits for the location answer");
        check(open.shouldStart(false), "5: the return from the location request starts");
        open.locationStep();
        check(open.wizardTurn(), "5: a second location request gets no further wait; the setup turn comes");

        // S186a 3, S186c A2: the notification's Stop holds across coming to the front and moving between screens
        OpenStart.clearStopped();
        open = new OpenStart();
        open.opened();
        OpenStart.markStopped();
        check(OpenStart.stopped(), "11: the notification Stop sets the process flag");
        check(!open.shouldStart(false), "11: after the Stop nothing starts");
        open.opened();
        check(OpenStart.stopped(), "A2: coming to the front does not clear the Stop");
        check(!open.shouldStart(false), "row 6/7: Stop, then home -> Settings -> home or another app and back: stays stopped");
        open.leftForWizard();
        open.opened();
        check(OpenStart.stopped() && !open.shouldStart(false), "S168a-b: the return from the setup leaves the Stop");
        // Sleep ends the Stop (S186c A1, A12): with no drive, the next screen shown starts again
        OpenStart.onSleep();
        check(!OpenStart.stopped(), "row 8: sleep clears the Stop");
        check(open.shouldStart(false), "row 8: the next resume after sleep starts");
        // Exit (A7): the latch holds while the screens close, and clearing the Stop does not lift it
        OpenStart.markStopped();
        OpenStart.markExited();
        OpenStart.clearStopped();
        check(OpenStart.exited() && !open.shouldStart(false), "A7: Exit latch: nothing starts while screens close");
        OpenStart.onSleep();
        check(!open.shouldStart(false), "A7: sleep does not lift the Exit latch");
        OpenStart.launched();
        check(!OpenStart.exited() && open.shouldStart(false), "14: a launch lifts the Exit latch; the next resume starts");

        // The pure decision, every input combination
        for (int bits = 0; bits < 8; bits++) {
            boolean stopped = (bits & 1) != 0;
            boolean exited = (bits & 2) != 0;
            boolean running = (bits & 4) != 0;
            check(OpenStart.startNow(stopped, exited, running) == (!stopped && !exited && !running), "decision " + bits);
        }
        // S186b/S186c A6, A10: the screen-off rule, every combination: ends only when really off and the switch is not keeping it
        for (int bits = 0; bits < 8; bits++) {
            boolean awake = (bits & 1) != 0;
            boolean dev = (bits & 2) != 0;
            boolean keep = (bits & 4) != 0;
            check(OpenStart.endsOnScreenOff(awake, dev, keep) == (!awake && !(dev && keep)), "screen off " + bits);
        }
        check(OpenStart.endsOnScreenOff(false, false, false), "row 14: fresh install, sleep ends the drive");
        check(OpenStart.endsOnScreenOff(false, false, true), "A10: a stored switch with developer mode off does not keep the sign");
        check(!OpenStart.endsOnScreenOff(false, true, true), "row 12: switch and developer mode on keep the sign");
        check(!OpenStart.endsOnScreenOff(true, true, false) && !OpenStart.endsOnScreenOff(true, false, false), "A6: a late screen-off with the screen on ends nothing");
        // A saved state in a process that already showed the screen is a recreate; a new process always opens
        check(OpenStart.cameToFront(false, false), "15: a fresh launch");
        check(OpenStart.cameToFront(false, true), "15: a launch on a live process");
        check(!OpenStart.cameToFront(true, true), "16: a recreate (density, font, locale, display move) is not a front");
        check(OpenStart.cameToFront(true, false), "17: restored from recents after the process was killed is a front");
        OpenStart.clearStopped();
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

    private static void near(double expected, double actual, double tol, String what) {
        if (Math.abs(expected - actual) > tol) {
            throw new AssertionError(what + ": expected " + expected + " +/- " + tol + " but was " + actual);
        }
    }

    private static OsmLimits real() throws Exception {
        try (java.io.InputStream in = Files.newInputStream(probeDir.resolve("res/raw/limits.bin"))) {
            return OsmLimits.load(in);
        }
    }

    private static DriveController controller(Clock clock, Chimes chimes, boolean chimeOn) throws Exception {
        Settings s = Settings.defaults().toBuilder().signBadge(true).chimeOn(chimeOn).fadeMs(Theme.FADE_MS).build();
        DriveController c = new DriveController(real(), clock, s, chimes);
        c.start();
        return c;
    }

    /* ------------------------------------------------------------------ effect */

    static void fxFade() {
        TFx fx = new TFx();
        fx.update(Output.State.ON, 0);
        near(1, fx.alpha(150), 1e-6, "full after the rise");
        fx.update(Output.State.FADING, 1000);
        near(1, fx.alpha(1000), 1e-6, "fade starts from full");
        near(0.5, fx.alpha(1400), 1e-6, "half at 400 ms");
        near(0, fx.alpha(1800), 1e-6, "zero at 800 ms");
        near(0, fx.alpha(5000), 1e-6, "stays zero");
        // The value is a function of the time given; there is no other clock or scale
        near(fx.alpha(1234), fx.alpha(1234), 0, "same time, same value");
    }

    static void fxRise() {
        for (long at : new long[] {10, 400, 790}) {
            TFx fx = new TFx();
            fx.update(Output.State.ON, 0);
            fx.update(Output.State.FADING, 1000);
            float before = fx.alpha(1000 + at);
            fx.update(Output.State.ON, 1000 + at);
            near(before, fx.alpha(1000 + at), 1e-6, "no jump at the switch (" + at + ")");
            check(fx.alpha(1000 + at) > 0, "does not start from zero");
            check(fx.alpha(1000 + at + 75) >= before, "rises from the current value (" + at + ")");
            near(1, fx.alpha(1000 + at + 150), 1e-6, "full 150 ms later (" + at + ")");
            check(fx.alpha(1000 + at + 1) >= before - 1e-6, "never below the starting value");
        }
    }

    static void fxSwings() {
        TFx fx = new TFx();
        Output.State[] now = {Output.State.ON};
        float last = 0;
        float worst = 0;
        long switchAt = 0;
        fx.update(Output.State.ON, 0);
        // O3: ON and FADING alternating every 300 ms for 60 s, sampled at 16 ms frames
        for (long t = 0; t <= 60_000; t += 16) {
            if (t - switchAt >= 300) {
                switchAt = t;
                now[0] = now[0] == Output.State.ON ? Output.State.FADING : Output.State.ON;
                fx.update(now[0], t);
            }
            float a = fx.alpha(t);
            worst = Math.max(worst, Math.abs(a - last));
            last = a;
            check(a >= 0 && a <= 1, "alpha in range at " + t);
        }
        // A frame is 16 ms: the quickest ramp (150 ms) moves 16/150 per frame
        check(worst <= 16f / 150f + 1e-4f, "largest step " + worst);
    }

    static void fxPulse() {
        TFx fx = new TFx();
        fx.update(Output.State.PENDING, 0);
        near(0, fx.alpha(10), 0, "PENDING draws nothing");
        check(!fx.active(10), "PENDING is idle");
        fx.update(Output.State.ON, 1000);
        near(0.25, fx.phase(1250), 1e-6, "phase after 250 ms");
        near(0.5, fx.phase(2500), 1e-6, "one cycle is 1000 ms");
        fx.update(Output.State.FADING, 3000);
        check(fx.active(3300), "active while fading");
        near(0.3, fx.phase(3300), 1e-6, "pulse keeps its phase during FADING");
        fx.update(Output.State.ON, 3400);
        near(0.4, fx.phase(3400), 1e-6, "a rise does not restart the pulse");
        fx.update(Output.State.FADING, 3600);
        fx.update(Output.State.OFF, 4400);
        check(!fx.active(4400), "OFF is idle");
        near(0, fx.alpha(4400), 0, "OFF is zero");
        near(0, fx.phase(4500), 0, "no pulse at OFF");
        fx.update(Output.State.ON, 5000);
        fx.update(Output.State.OFF, 5100);
        near(0, fx.alpha(5100), 0, "OFF from ON is at once (master off, Park)");
    }

    /* ------------------------------------------------------------------ controller */

    static void cautionFades() throws Exception {
        double limit = 80;
        float frame = 16f;
        float step = frame / Theme.RISE_MS + 1e-3f;
        // One fix over the limit, then under: the level rises and falls, never a jump
        Clock clock = new Clock();
        DriveController c = controller(clock, new Chimes(), true);
        c.onFix(fix(PIE_LAT, PIE_LON, (limit + 1) / 3.6, 270));
        float last = c.state().caution;
        float top = 0;
        for (int t = 0; t < 3000; t += 16) {
            clock.t += 16;
            if (t == 160) {
                c.onFix(fix(PIE_LAT, PIE_LON, (limit - 1) / 3.6, 270));
            }
            float now = c.state().caution;
            check(Math.abs(now - last) <= step, "caution jumped " + last + " to " + now + " at " + t);
            top = Math.max(top, now);
            last = now;
        }
        check(top > 0.5f, "it rose: " + top);
        near(0, last, 0, "and fell away");
        check(!c.animating(), "idle afterwards");
        // Jitter round the limit for 10 s: 80.4 rounds to 80, 80.6 to 81
        Clock jc = new Clock();
        DriveController j = controller(jc, new Chimes(), true);
        last = 0;
        for (int t = 0; t < 10000; t += 16) {
            jc.t += 16;
            if (t % 500 == 0) {
                j.onFix(fix(PIE_LAT, PIE_LON, (t % 1000 == 0 ? 80.4 : 80.6) / 3.6, 270));
            }
            float now = j.state().caution;
            check(Math.abs(now - last) <= step, "jitter jumped " + last + " to " + now + " at " + t);
            last = now;
        }
    }

    /** S141: the live state carries the eased size, separate from the opacity, from the controller to the rail and the HUD. */
    static void driveSize() throws Exception {
        Clock clock = new Clock();
        DriveController c = controller(clock, new Chimes(), false);
        c.onFix(fix(PIE_LAT, PIE_LON, 100 / 3.6, 270));
        near(0, c.state().grow, 0, "normal size before the warning");
        clock.t += 1000;
        c.tick();
        eq(Output.State.ON, c.last().state);
        clock.t += Theme.RISE_MS;
        near(1, c.state().warn, 1e-6, "opacity full at the rise time");
        float early = c.state().grow;
        check(early > 0 && early < 0.9f, "the size is still growing then: " + early);
        check(c.animating(), "frames wanted while the size grows");
        clock.t += Theme.GROW_MS;
        near(1, c.state().grow, 0, "full size at the end");
        c.onFix(fix(PIE_LAT, PIE_LON, 70 / 3.6, 270));
        clock.t += Theme.FADE_MS / 2;
        float down = c.state().grow;
        check(down > 0 && down < 1, "shrinking: " + down);
        clock.t += Theme.FADE_MS;
        c.tick();
        near(0, c.state().grow, 0, "back to normal");
        check(!c.animating(), "idle again");
    }

    static void driveCycle() throws Exception {
        Clock clock = new Clock();
        Chimes chimes = new Chimes();
        DriveController c = controller(clock, chimes, true);
        double kmh100 = 100 / 3.6;
        c.onFix(fix(PIE_LAT, PIE_LON, kmh100, 270));
        eq("80", c.state().hudText);
        eq("100", c.state().speedText);
        eq("GPS", c.state().speedLabel);
        near(0, c.state().warn, 0, "PENDING looks like OFF");
        clock.t += 500;
        c.tick();
        near(0, c.state().warn, 0, "still PENDING at 500 ms");
        clock.t += 500;
        c.tick();
        eq(Output.State.ON, c.last().state);
        eq(1, chimes.log.size());
        eq("play 60 500", chimes.log.get(0));
        clock.t += 150;
        c.tick();
        near(1, c.state().warn, 1e-6, "full after 150 ms");
        // Speed drops: FADING over 800 ms
        c.onFix(fix(PIE_LAT, PIE_LON, 70 / 3.6, 270));
        eq(Output.State.FADING, c.last().state);
        clock.t += 400;
        near(0.5, c.state().warn, 1e-3, "half way through the fade");
        check(c.animating(), "animating while fading");
        // Back over: rises from where it is, not from zero
        float mid = c.state().warn;
        c.onFix(fix(PIE_LAT, PIE_LON, kmh100, 270));
        eq(Output.State.ON, c.last().state);
        near(mid, c.state().warn, 1e-3, "no jump when O3 flips back");
        clock.t += 150;
        near(1, c.state().warn, 1e-6, "full again");
        c.onFix(fix(PIE_LAT, PIE_LON, 70 / 3.6, 270));
        clock.t += 800;
        c.tick();
        eq(Output.State.OFF, c.last().state);
        near(0, c.state().warn, 0, "zero at OFF");
        check(!c.animating(), "idle at OFF");
    }

    static void fixLost() throws Exception {
        Clock clock = new Clock();
        DriveController c = controller(clock, new Chimes(), false);
        eq("…", c.state().speedText);
        eq("GPS", c.state().speedLabel);
        eq("—", c.state().osmText);
        eq("—", c.state().hudText);
        c.onFix(fix(PIE_LAT, PIE_LON, 100 / 3.6, 270));
        clock.t += 1000;
        c.tick();
        eq(Output.State.ON, c.last().state);
        // Last fix at +0; ticks go on
        long lastFix = clock.t - 1000;
        clock.t = lastFix + 1500;
        c.tick();
        eq("", c.state().osmAge);
        eq("100", c.state().speedText);
        clock.t = lastFix + 3500;
        c.tick();
        eq(Output.Source.NONE, c.last().source);
        eq(Output.State.FADING, c.last().state);
        eq("…", c.state().speedText);
        eq("80", c.state().osmText);
        eq("3 s", c.state().osmAge);
        clock.t = lastFix + 5000;
        c.tick();
        eq("5 s", c.state().osmAge);
        eq("80", c.state().hudText);
        clock.t = lastFix + 10_500;
        c.tick();
        eq("—", c.state().osmText);
        eq("—", c.state().hudText);
        eq(Output.State.OFF, c.last().state);
    }

    static void noBearing() throws Exception {
        Clock clock = new Clock();
        DriveController c = controller(clock, new Chimes(), false);
        // Puay Hee Avenue, two-way: found with no heading, and a bearing of NaN
        c.onFix(fix(1.3321735, 103.8726993, 3, Double.NaN));
        eq("40", c.state().osmText);
        // Below 5 km/h a bearing is not used even if given (wrong way round would find nothing on a one-way road)
        c = controller(clock, new Chimes(), false);
        c.onFix(fix(PIE_LAT, PIE_LON, 1, 90));
        eq("80", c.state().osmText);
    }

    private static double[] findDefault(OsmLimits l) {
        for (double lat = 1.30; lat < 1.40; lat += 0.0007) {
            for (double lon = 103.70; lon < 103.95; lon += 0.0007) {
                OsmLimits.Result r = l.lookup(lat, lon, Double.NaN, 5);
                if (r != null && r.isDefault) {
                    l.reset();
                    return new double[] {lat, lon};
                }
            }
        }
        throw new AssertionError("no untagged road found in the file");
    }

    static void untagged() throws Exception {
        double[] at = findDefault(real());
        Clock clock = new Clock();
        DriveController c = controller(clock, new Chimes(), true);
        c.onFix(fix(at[0], at[1], 90 / 3.6, Double.NaN));
        eq("50", c.state().osmText);
        check(c.state().osmDefault && c.state().hudDefault, "marked default");
        for (int i = 0; i < 5; i++) {
            clock.t += 1000;
            c.onFix(fix(at[0], at[1], 90 / 3.6, Double.NaN));
            c.tick();
        }
        eq(Output.State.OFF, c.last().state);
        near(0, c.state().warn, 0, "no warning on a default limit");
    }

    static void mapError() throws Exception {
        check(DriveController.parseMap(new byte[] {1, 2, 3}) == null, "garbage is refused");
        byte[] bytes = Files.readAllBytes(probeDir.resolve("res/raw/limits.bin"));
        bytes[bytes.length / 2] ^= 0x55;
        check(DriveController.parseMap(bytes) == null, "a flipped byte is refused");
        check(DriveController.parseMap(new byte[0]) == null, "an empty file is refused");
        Clock clock = new Clock();
        DriveController c = new DriveController(null, clock, Settings.defaults(), new Chimes());
        c.start();
        c.onFix(fix(PIE_LAT, PIE_LON, 100 / 3.6, 270));
        clock.t += 1500;
        c.tick();
        eq("Map error", c.state().osmText);
        eq("—", c.state().hudText);
        eq("100", c.state().speedText);
        eq(Output.State.OFF, c.last().state);
    }

    static void stamps() throws Exception {
        Clock clock = new Clock();
        DriveController c = controller(clock, new Chimes(), false);
        clock.t = 5000;
        c.tick();
        // A fix that the system stamped earlier arrives later: the controller stamps it on delivery
        clock.t = 5100;
        c.onFix(fix(PIE_LAT, PIE_LON, 100 / 3.6, 270));
        eq(0, c.engineDropped());
        eq("100", c.state().speedText);
        // A fix with no speed sends no speed event, so a warning is not cleared by a made-up zero
        clock.t = 6200;
        c.tick();
        eq(Output.State.ON, c.last().state);
        clock.t = 6300;
        c.onFix(fix(PIE_LAT, PIE_LON, Double.NaN, 270));
        clock.t = 6400;
        c.tick();
        eq(Output.State.ON, c.last().state);
        eq(0, c.engineDropped());
        eq("80", c.state().osmText);
    }

    static void park() throws Exception {
        Clock clock = new Clock();
        Chimes chimes = new Chimes();
        DriveController c = controller(clock, chimes, true);
        c.onFix(fix(PIE_LAT, PIE_LON, 100 / 3.6, 270));
        clock.t += 1000;
        c.tick();
        eq(Output.State.ON, c.last().state);
        chimes.log.clear();
        c.onGear(Event.Gear.P);
        eq(Output.State.OFF, c.last().state);
        eq("cancel", chimes.log.get(0));
        near(0, c.state().warn, 0, "no fade at Park");
    }

    static void chimeSwitch() throws Exception {
        for (boolean on : new boolean[] {false, true}) {
            Clock clock = new Clock();
            Chimes chimes = new Chimes();
            DriveController c = controller(clock, chimes, on);
            c.onFix(fix(PIE_LAT, PIE_LON, 100 / 3.6, 270));
            clock.t += 1000;
            c.tick();
            clock.t += 1000;
            c.onFix(fix(PIE_LAT, PIE_LON, 100 / 3.6, 270));
            eq(on ? 1 : 0, chimes.log.size());
        }
    }

    static void mismatch() {
        check(!DriveController.mismatch(80, -1), "a dash is left out");
        check(!DriveController.mismatch(-1, -1), "nothing to compare");
        check(!DriveController.mismatch(60, 60), "equal");
        check(DriveController.mismatch(60, 70), "different");
        check(DriveController.mismatch(-1, 60, 70), "different among three");
    }

    static void noGps() throws Exception {
        Clock clock = new Clock();
        DriveController c = controller(clock, new Chimes(), false);
        c.onUnavailable();
        eq("No GPS", c.state().speedText);
        eq("—", c.state().osmText);
        c.tick();
        eq(Output.Source.NONE, c.last().source);
    }

    /* ------------------------------------------------------------------ car speed and gear (S57) */

    /** A car that answers from a script. */
    private static final class FakeCarSource implements CarFeed.Source {
        String speed = "13.40348";
        String gear = "2097712";
        final List<Integer> asked = new ArrayList<>();

        @Override
        public String read(int id) {
            asked.add(id);
            return id == 0x00100100 ? speed : gear;
        }
    }

    static void carSpeed() throws Exception {
        Clock clock = new Clock();
        DriveController c = controller(clock, new Chimes(), false);
        FakeCarSource car = new FakeCarSource();
        CarFeed feed = new CarFeed(car);
        feed.bind(c);
        feed.pollSpeed();
        // 13.40348 m/s x 3.6 = 48.25 km/h, rounded by the engine only
        eq(Output.Source.CAR, c.last().source);
        eq("48", c.state().speedText);
        eq("Car", c.state().speedLabel);
        // Not rounded before the engine: 13.8 m/s is 49.68 km/h
        car.speed = "13.8";
        feed.pollSpeed();
        eq("50", c.state().speedText);
        eq(Arrays.asList(0x00100100, 0x00100100), car.asked);
    }

    static void moving() throws Exception {
        Clock clock = new Clock();
        DriveController c = controller(clock, new Chimes(), false);
        check(!c.moving(), "a fresh drive, gear unreadable, speed unknown: not moving (shows 60)");
        c.onCarSpeed(0);
        check(!c.moving(), "speed 0 with the gear unreadable: not moving");
        c.onGear(Event.Gear.P);
        check(!c.moving(), "parked in P: not moving");
        c.onCarSpeed(0.4);
        check(!c.moving(), "a speed that shows as 0 is not moving");
        c.onGear(Event.Gear.D);
        c.onCarSpeed(0);
        check(c.moving(), "gear D at speed 0: moving, so the real limit or the dash shows");
        for (Event.Gear g : new Event.Gear[] {Event.Gear.R, Event.Gear.N}) {
            c.onGear(g);
            check(c.moving(), "gear " + g + ": moving");
        }
        c.onGear(Event.Gear.P);
        check(!c.moving(), "back in P: not moving");
        c.onCarSpeed(30);
        check(c.moving(), "a speed above 0 in P: moving");
        clock.t += 60000;
        check(!c.moving(), "a stale car speed is not moving");
        DriveController g = controller(clock, new Chimes(), false);
        g.onFix(fix(PIE_LAT, PIE_LON, 20 / 3.6, 270));
        check(g.moving(), "a GPS speed above 0 with no gear: moving");
    }

    static void carGear() throws Exception {
        Clock clock = new Clock();
        DriveController c = controller(clock, new Chimes(), false);
        FakeCarSource car = new FakeCarSource();
        CarFeed feed = new CarFeed(car);
        feed.bind(c);
        // S180: a gear P ends nothing. R, N, D, P and unknown codes only move the gear the controller knows
        for (String code : new String[] {"2097728", "2097680", "2097696", "0", "999", "abc", "", "null", "0x00200231"}) {
            car.gear = code;
            feed.pollGear();
            check(c.last() != null, "drive running");
        }
        car.gear = "2097696";
        feed.pollGear();
        check(c.moving(), "D: moving");
        car.gear = "2097712";
        feed.pollGear();
        check(!c.moving(), "S180 row 3: D to P: the controller sees P and nothing ends");
        car.gear = "0x00200230";
        feed.pollGear();
        check(!c.moving(), "P as hex text is P");
        String p = "2097712";
        String dr = "2097696";
        String u = "999";
        check(!movingAfter(p), "S180 row 3b: opened in P, stays in P");
        check(!movingAfter(p, dr, p), "P, D, P: no stop handler, parked again");
        check(movingAfter(dr, u, p, dr), "D, unknown, P, D: moving");
        check(!movingAfter("2097728", p), "R then P");
        check(!movingAfter("2097680", p), "N then P");
        // S180a O1: the park handler, the latch, ACTION_PARK and the park parameter are gone
        String ctl = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/DriveController.java")), java.nio.charset.StandardCharsets.UTF_8);
        String svc = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/DriveService.java")), java.nio.charset.StandardCharsets.UTF_8);
        for (String gone : new String[] {"onPark", "leftPark", "parkHandler", "void park("}) {
            check(!ctl.contains(gone), "DriveController still has " + gone);
        }
        for (String gone : new String[] {"ACTION_PARK", "onPark", "stopDrive(true)", "boolean park", "controller.park"}) {
            check(!svc.contains(gone), "DriveService still has " + gone);
        }
        eq(Event.Gear.P, CarFeed.gearOf("2097712"));
        eq(Event.Gear.R, CarFeed.gearOf("0x00200240"));
        eq(Event.Gear.N, CarFeed.gearOf("2097680"));
        eq(Event.Gear.D, CarFeed.gearOf("0x00200220"));
        eq(Event.Gear.UNKNOWN, CarFeed.gearOf("0x00200200"));
        eq(Event.Gear.UNKNOWN, CarFeed.gearOf(null));
    }

    static void carFailures() throws Exception {
        String[][] cases = {{"!gate", "gate"}, {"!absent", "absent"}, {"!error", "error"},
                {"garbage", "error"}, {"NaN", "error"}, {"", "error"}, {null, "error"}};
        for (String[] k : cases) {
            Clock clock = new Clock();
            DriveController c = controller(clock, new Chimes(), false);
            FakeCarSource car = new FakeCarSource();
            CarFeed feed = new CarFeed(car);
            feed.bind(c);
            car.speed = k[0];
            c.onFix(fix(PIE_LAT, PIE_LON, 100 / 3.6, 270));
            Output before = c.last();
            feed.pollSpeed();
            // A failed read sends no event: the engine saw nothing new
            check(c.last() == before, "no event for " + k[0]);
            // The rail says the source only; the reason is kept apart for the Sources page
            eq("GPS", c.state().speedLabel);
            eq(k[1], c.state().carWhy);
            eq("100", c.state().speedText);
            eq(Output.Source.GPS, c.last().source);
        }
        // The car works, then fails: its value is shown until the stale time, then GPS takes over (S27)
        Clock clock = new Clock();
        DriveController c = controller(clock, new Chimes(), false);
        FakeCarSource car = new FakeCarSource();
        CarFeed feed = new CarFeed(car);
        feed.bind(c);
        feed.pollSpeed();
        eq("Car", c.state().speedLabel);
        car.speed = "!gate";
        clock.t += 1500;
        feed.pollSpeed();
        c.onFix(fix(PIE_LAT, PIE_LON, 100 / 3.6, 270));
        eq("Car", c.state().speedLabel);
        eq(Output.Source.CAR, c.last().source);
        clock.t += 600;
        c.tick();
        eq(Output.Source.GPS, c.last().source);
        eq("GPS", c.state().speedLabel);
        eq("gate", c.state().carWhy);
        eq("100", c.state().speedText);
        // The car comes back: the failure text goes
        car.speed = "20";
        feed.pollSpeed();
        eq("Car", c.state().speedLabel);
        eq("72", c.state().speedText);
        // A gear read that fails is kept apart: it neither shows a reason nor clears the speed's one (S59)
        DriveController g = controller(new Clock(), new Chimes(), false);
        CarFeed gf = new CarFeed(car);
        gf.bind(g);
        car.gear = "!absent";
        gf.pollGear();
        eq("GPS", g.state().speedLabel);
        eq("absent", gf.gearStatus());
    }

    /** Speed refused while gear works (the at-risk case in S57): the reason stays across gear polls. */
    static void carSpeedRefusedGearWorks() throws Exception {
        Clock clock = new Clock();
        DriveController c = controller(clock, new Chimes(), false);
        FakeCarSource car = new FakeCarSource();
        CarFeed feed = new CarFeed(car);
        feed.bind(c);
        car.speed = "!gate";
        car.gear = "2097696";
        feed.pollSpeed();
        eq("GPS", c.state().speedLabel);
        eq("gate", c.state().carWhy);
        for (int i = 0; i < 5; i++) {
            feed.pollGear();
            eq("GPS", c.state().speedLabel);
            eq("gate", c.state().carWhy);
            feed.pollSpeed();
            eq("GPS", c.state().speedLabel);
            eq("gate", c.state().carWhy);
        }
        eq(null, feed.gearStatus());
    }

    /** Whether the controller sees the car moving after the car gives these gear codes in turn. */
    private static boolean movingAfter(String... codes) throws Exception {
        DriveController c = controller(new Clock(), new Chimes(), false);
        FakeCarSource car = new FakeCarSource();
        CarFeed feed = new CarFeed(car);
        feed.bind(c);
        for (String code : codes) {
            car.gear = code;
            feed.pollGear();
        }
        return c.moving();
    }

    /** Records the speeds a feed sends. */
    private static final class SpeedLog implements CarInputs.Sink {
        final List<Double> kmh = new ArrayList<>();

        @Override
        public void onFix(CarInputs.Fix fix) {
        }

        @Override
        public void onCarSpeed(double v) {
            kmh.add(v);
        }

        @Override
        public void onGear(Event.Gear gear) {
        }

        @Override
        public void onCarStatus(String why) {
        }

        @Override
        public void onUnavailable() {
        }
    }

    /** Something that turns the car's text into a speed event for a sink: the real feed, or a plant. */
    private interface SpeedPath {
        void send(String metresPerSecond, CarInputs.Sink sink);
    }

    /** The speed reaches the sink as exactly m/s x 3.6 (S51): 13.40348 m/s is 48.252528 km/h, not 48. */
    private static void checkUnrounded(SpeedPath path) {
        SpeedLog log = new SpeedLog();
        path.send("13.40348", log);
        eq(1, log.kmh.size());
        near(13.40348 * 3.6, log.kmh.get(0), 1e-9, "speed sent to the engine");
        check(log.kmh.get(0) != Math.rint(log.kmh.get(0)), "not a whole number");
    }

    static void carUnrounded() {
        checkUnrounded(new SpeedPath() {
            @Override
            public void send(String mps, CarInputs.Sink sink) {
                CarFeed f = new CarFeed(new CarFeed.Source() {
                    @Override
                    public String read(int id) {
                        return mps;
                    }
                });
                f.bind(sink);
                f.pollSpeed();
            }
        });
        // A feed that rounds before the engine must fail the same check
        boolean caught = false;
        try {
            checkUnrounded(new SpeedPath() {
                @Override
                public void send(String mps, CarInputs.Sink sink) {
                    sink.onCarSpeed(Math.rint(Double.parseDouble(mps) * 3.6));
                }
            });
        } catch (AssertionError e) {
            caught = true;
        }
        check(caught, "a rounding plant fails the check");
    }

    /* ------------------------------------------------------------------ wave, window, text */

    static void wave() {
        int rate = 8000;
        short[] w = ChimeWave.render(rate, 500, 40, 100);
        eq(rate * 500 / 1000, w.length);
        eq(0, (int) w[0]);
        check(Math.abs(w[w.length - 1]) < 400, "ends near zero: " + w[w.length - 1]);
        int peak = 0;
        int worst = 0;
        for (int i = 1; i < w.length; i++) {
            peak = Math.max(peak, Math.abs(w[i]));
            worst = Math.max(worst, Math.abs(w[i] - w[i - 1]));
        }
        // The mockup's Ding is one sine at gain 0.6 (S82)
        check(peak > 15000 && peak <= 32767, "peak " + peak);
        // No click: the biggest step between samples is that of the tone itself, never a jump
        check(worst < 25000, "largest step " + worst);
        // The first 40 ms ramp up, the last 40 ms ramp down
        int fade = rate * 40 / 1000;
        int maxStart = 0;
        int maxEnd = 0;
        for (int i = 0; i < fade / 4; i++) {
            maxStart = Math.max(maxStart, Math.abs(w[i]));
            maxEnd = Math.max(maxEnd, Math.abs(w[w.length - 1 - i]));
        }
        check(maxStart < peak / 2 && maxEnd < peak / 2, "fade in " + maxStart + " out " + maxEnd);
        short[] half = ChimeWave.render(rate, 500, 40, 50);
        int halfPeak = 0;
        for (short s : half) {
            halfPeak = Math.max(halfPeak, Math.abs(s));
        }
        near(peak / 2.0, halfPeak, peak * 0.02, "volume scales the peak");
        eq(0, ChimeWave.render(rate, 0, 40, 100).length);
        eq(rate * 30 / 1000, ChimeWave.render(rate, 30, 40, 100).length);
    }

    static void windowFlags() {
        // The params the window is built from, not only flags(): spec() is what params() passes to LayoutParams
        int[] spec = RailWindow.spec();
        eq(8, spec.length);
        int f = spec[3];
        eq(f, RailWindow.flags());
        eq(2038, spec[2]);
        eq(0, f & 128);
        check(Theme.isNight(0x20) && !Theme.isNight(0x10) && !Theme.isNight(0x00), "night comes from the uiMode bits");
        check((f & 8) != 0, "not focusable");
        check((f & 32) != 0, "touches outside go to the app below");
    }

    static void textFit() {
        for (float size : new float[] {40, 100, 160, 400}) {
            for (float width : new float[] {10, 50, 300, 1000}) {
                float shown = SignRenderer.fit(size, width, size * 0.6f);
                check(shown <= size + 1e-3f, "never larger than asked");
                check(shown / size * width <= size * 0.6f + 1e-3f, "fits: " + size + " " + width);
            }
        }
        eq(50f, SignRenderer.fit(50, 10, 100));
        near(0.5, SignRenderer.wave(0.25f) * 1.0, 1e-6, "pulse wave a quarter in");
        near(1, SignRenderer.wave(0.5f), 1e-6, "pulse wave at the half");
    }

    /** A chime whose end marker never fires, like a static track that stays "playing". */
    private static final class SilentHandle implements ChimeSequencer.Handle {
        boolean released;
        boolean faded;

        @Override
        public boolean done() {
            return false;
        }

        @Override
        public void release() {
            released = true;
        }

        @Override
        public void fadeOutAndRelease() {
            faded = true;
            released = true;
        }
    }

    static void chimeEndsWithoutMarker() {
        final Clock clock = new Clock();
        final List<SilentHandle> started = new ArrayList<>();
        ChimeSequencer seq = new ChimeSequencer(new ChimeSequencer.Device() {
            @Override
            public ChimeSequencer.Handle start(int volumePct, long lengthMs, int sound, int channel) {
                SilentHandle h = new SilentHandle();
                started.add(h);
                return h;
            }
        }, clock);
        long length = 500;
        clock.t = 10_000;
        seq.play(60, length);
        eq(1, started.size());
        // Before the end the next chime is dropped and the first is still held
        clock.t = 10_000 + length;
        seq.play(60, length);
        seq.poll();
        eq(1, started.size());
        check(!started.get(0).released && seq.active(), "held until length + margin");
        // At length + margin the poll gives the track and the focus back, with no marker
        clock.t = 10_000 + length + Theme.CHIME_END_MARGIN_MS;
        seq.poll();
        check(started.get(0).released && !seq.active(), "released at length + margin");
        seq.play(60, length);
        eq(2, started.size());
        // Without a poll, the next play at or after the end releases the old one and starts
        clock.t += length + Theme.CHIME_END_MARGIN_MS;
        seq.play(60, length);
        check(started.get(1).released, "the old chime is released by the next play");
        eq(3, started.size());
        // A cancel fades out and releases
        seq.cancel();
        check(started.get(2).faded && !seq.active(), "cancel fades out and releases");
    }

    static void credits() throws Exception {
        String src = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/SpeedLimitActivity.java")),
                java.nio.charset.StandardCharsets.UTF_8);
        check(src.contains("AboutCredits.SHORT"), "OSM and data.gov.sg credit");
        check(AboutCredits.SHORT.contains("OpenStreetMap contributors") && AboutCredits.SHORT.contains("LTA School Zone"), "OSM and LTA credit words");
    }

    static void theme() {
        Theme.apply(false);
        int day = Theme.railBg;
        Theme.apply(true);
        int night = Theme.railBg;
        check(day != night, "day and night differ");
        Theme.apply(false);
        eq(day, Theme.railBg);
        check(Theme.FADE_MS == 800 && Theme.RISE_MS == 150 && Theme.PULSE_MS == 1000, "S22, S28, G6 values");
        check(Theme.CHIME_FADE_MS >= 30 && Theme.CHIME_FADE_MS <= 50, "chime fade 30-50 ms (S35)");
    }

    /** Minimal counting SharedPreferences fake for JVM tests of ApproxLocation (F2). */
    private static final class MemPrefs implements android.content.SharedPreferences {
        final java.util.Map<String, Object> data = new java.util.HashMap<>();
        int applies;
        int listenerCalls;

        @Override public java.util.Map<String, ?> getAll() { return new java.util.HashMap<>(data); }
        @Override public String getString(String k, String d) { Object v = data.get(k); return v instanceof String ? (String) v : d; }
        @Override public java.util.Set<String> getStringSet(String k, java.util.Set<String> d) { return d; }
        @Override public int getInt(String k, int d) { return d; }
        @Override public long getLong(String k, long d) { return d; }
        @Override public float getFloat(String k, float d) { return d; }
        @Override public boolean getBoolean(String k, boolean d) { return d; }
        @Override public boolean contains(String k) { return data.containsKey(k); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public Editor edit() {
            return new Editor() {
                final java.util.Map<String, Object> staged = new java.util.HashMap<>();
                final java.util.Set<String> removed = new java.util.HashSet<>();
                @Override public Editor putString(String k, String v) { staged.put(k, v); return this; }
                @Override public Editor putStringSet(String k, java.util.Set<String> v) { return this; }
                @Override public Editor putInt(String k, int v) { staged.put(k, v); return this; }
                @Override public Editor putLong(String k, long v) { staged.put(k, v); return this; }
                @Override public Editor putFloat(String k, float v) { staged.put(k, v); return this; }
                @Override public Editor putBoolean(String k, boolean v) { staged.put(k, v); return this; }
                @Override public Editor remove(String k) { removed.add(k); return this; }
                @Override public Editor clear() { data.clear(); return this; }
                @Override public boolean commit() { apply(); return true; }
                @Override public void apply() {
                    applies++;
                    for (String k : removed) { data.remove(k); listenerCalls++; }
                    for (java.util.Map.Entry<String, Object> e : staged.entrySet()) { data.put(e.getKey(), e.getValue()); listenerCalls++; }
                }
            };
        }
    }

    static void f2LastLocation() throws Exception {
        eq(120_000L, Theme.LAST_LOC_SAVE_MS);
        check(Theme.LAST_LOC_MIN_M == 100.0, "LAST_LOC_MIN_M is 100 m");
        // 1) One hour parked with 1 Hz fixes: at most 1 save on fresh install, 0 on restart at same spot, 0 touches to main settings
        MemPrefs loc = new MemPrefs();
        MemPrefs main = new MemPrefs();
        ApproxLocation.Tracker parked = new ApproxLocation.Tracker();
        for (int s = 0; s < 3600; s++) {
            parked.remember(loc, main, fix(PIE_LAT, PIE_LON, 0, 0), s * 1000L);
        }
        check(loc.applies <= 1, "parked 1 h fresh install saves at most once: " + loc.applies);
        eq(1, loc.applies);
        eq(0, main.applies);
        eq(0, main.listenerCalls);
        // Restart at same parked spot: loads stored fix, makes 0 new saves over another hour
        ApproxLocation.Tracker parkedRestart = new ApproxLocation.Tracker();
        int before = loc.applies;
        for (int s = 0; s < 3600; s++) {
            parkedRestart.remember(loc, main, fix(PIE_LAT + 0.0001, PIE_LON, 0, 0), s * 1000L);   // ~11 m jitter (< 100 m)
        }
        eq(before, loc.applies);
        eq(0, main.applies);

        // 2) One hour driving at 1 Hz (~17 m/s -> ~61 km/h): at most 31 saves, never touches main settings
        MemPrefs driveLoc = new MemPrefs();
        MemPrefs driveMain = new MemPrefs();
        ApproxLocation.Tracker driving = new ApproxLocation.Tracker();
        for (int s = 0; s < 3600; s++) {
            // ~0.00015 deg lat per second (~16.7 m/s)
            driving.remember(driveLoc, driveMain, fix(PIE_LAT + s * 0.00015, PIE_LON, 16.7, 0), s * 1000L);
        }
        check(driveLoc.applies <= 31 && driveLoc.applies >= 29, "1 h driving saves <= 31 times: " + driveLoc.applies);
        eq(0, driveMain.applies);
        eq(0, driveMain.listenerCalls);

        // 3) Teardown flush: short drive (< 2 min) of 300 m into underground garage saves once on flush; < 100 m saves 0
        MemPrefs garageLoc = new MemPrefs();
        MemPrefs garageMain = new MemPrefs();
        ApproxLocation.Tracker garage = new ApproxLocation.Tracker();
        garage.remember(garageLoc, garageMain, fix(PIE_LAT, PIE_LON, 10, 0), 0);
        eq(1, garageLoc.applies);
        garage.remember(garageLoc, garageMain, fix(PIE_LAT + 0.0003, PIE_LON, 10, 0), 30_000);   // ~33 m
        garage.flush(garageLoc, garageMain, 35_000);
        eq(1, garageLoc.applies);   // < 100 m: flush skips
        garage.remember(garageLoc, garageMain, fix(PIE_LAT + 0.003, PIE_LON, 10, 0), 60_000);    // ~333 m, < 2 min
        eq(1, garageLoc.applies);   // throttled during drive
        garage.flush(garageLoc, garageMain, 65_000);
        eq(2, garageLoc.applies);   // flushed on teardown
        CarInputs.Fix cached = new ApproxLocation.Tracker().cached(garageLoc, garageMain);
        check(cached != null && Math.abs(cached.lat - (PIE_LAT + 0.003)) < 1e-6, "restarted map editor reads flushed garage location");

        // 4) Migration from legacy speed_limit prefs: reads old key once, moves it to last_loc file, removes old key from main prefs
        MemPrefs migLoc = new MemPrefs();
        MemPrefs migMain = new MemPrefs();
        migMain.data.put(AppPrefs.LAST_LOC, PIE_LAT + "," + PIE_LON + ",12");
        ApproxLocation.Tracker mig = new ApproxLocation.Tracker();
        CarInputs.Fix migrated = mig.cached(migLoc, migMain);
        check(migrated != null && Math.abs(migrated.lat - PIE_LAT) < 1e-6 && Math.abs(migrated.lon - PIE_LON) < 1e-6, "migrated legacy last_loc");
        check(!migMain.data.containsKey(AppPrefs.LAST_LOC), "legacy last_loc removed from main settings");
        eq(1, migLoc.applies);
        eq(1, migMain.applies);
        // After migration, further location saves never touch main settings again
        mig.remember(migLoc, migMain, fix(PIE_LAT + 0.01, PIE_LON, 15, 0), 200_000);
        eq(2, migLoc.applies);
        eq(1, migMain.applies);

        // 5) Source pins: AppPrefs never writes LAST_LOC, ApproxLocation uses its own file
        String appPrefs = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/AppPrefs.java")),
                java.nio.charset.StandardCharsets.UTF_8);
        check(!appPrefs.contains("saveLastLocation") && !appPrefs.contains("putString(LAST_LOC"), "AppPrefs never writes last_loc to main settings");
    }
}
