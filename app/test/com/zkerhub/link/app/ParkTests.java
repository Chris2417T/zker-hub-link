package com.zkerhub.link.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Brief 271 (S187, S187a, S187b; refuter 269 attack list, rows P1 to P20): "Show the sign in P". The predicate, the hide decision, the
 * suppression and the stored switch run on the JVM; the rail head, the HUD window and the Settings row cannot, so they are pinned by
 * source. Rows only a car check covers: a real gear read, a real HUD, a real drag (P17), the Preview on the HUD (P10) and the look of the page (P9).
 */
public final class ParkTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    private interface Body {
        void run() throws Exception;
    }

    private static final class Clock implements DriveController.Clock {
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
            log.add("play");
        }

        @Override
        public void cancel() {
            log.add("cancel");
        }
    }

    /** The car's gear and speed text, as the feed reads them; a "!" text is a failed read. */
    private static final class Car implements CarFeed.Source {
        String gear = "2097712";
        String speed = "0";

        @Override
        public String read(int id) {
            return id == 0x100100 ? speed : gear;
        }
    }

    private static final String P = "2097712";
    private static final String D = "2097696";
    private static final double PIE_LAT = 1.3393659;
    private static final double PIE_LON = 103.6799249;

    /** A drive with its clock, a fake car and the feed that polls the car into it. */
    private static final class Rig {
        final Clock clock = new Clock();
        final Chimes chimes = new Chimes();
        final Car car = new Car();
        final CarFeed feed = new CarFeed(car);
        final DriveController c;

        Rig(boolean showInP) throws Exception {
            Settings s = Settings.defaults().toBuilder().chimeOn(true).fadeMs(Theme.FADE_MS).build();
            c = new DriveController(map(), clock, s, chimes);
            c.start();
            c.showInP(showInP);
            feed.bind(c);
        }

        /** One gear poll with this answer, one poll after the last. */
        void gear(String text) {
            clock.t += Theme.CAR_GEAR_POLL_MS;
            car.gear = text;
            feed.pollGear();
        }

        void speed(String mps) {
            car.speed = mps;
            feed.pollSpeed();
        }

        /** Parked: speed 0 and two good P reads. */
        void park() {
            speed("0");
            gear(P);
            gear(P);
        }
    }

    private static OsmLimits map() throws Exception {
        try (java.io.InputStream in = Files.newInputStream(probeDir.resolve("res/raw/limits.bin"))) {
            return OsmLimits.load(in);
        }
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("P1, P2, P5: on shows in P; off hides after two good P reads, not after one", ParkTests::hideAfterTwo);
        run("P3, P4, P11: off, the first non-P read, a failed read, an unknown code or two polls without a read shows again", ParkTests::showsAgain);
        run("P12, S187b: P with a speed that shows above 0 shows; below 0.5 km/h it does not", ParkTests::speedShows);
        run("P14, P18: Hide everything is apart from the P hide; the switch takes effect at once", ParkTests::quickAndLive);
        run("P6, P16: a chime outside P is untouched; in P the amber and warning levels are zero", ParkTests::suppression);
        run("P6, P15: one predicate; the hide, the chime and the state read it, nothing else decides P", ParkTests::onePredicate);
        run("P2, P17: the rail head draws no sign and its geometry does not read the flag", ParkTests::railPins);
        run("P7, P10, P13, P19: the HUD window, bar and arrows stay; a Preview draws; the real sign hides before the rest text", ParkTests::hudPins);
        run("P7, P13, P18: the service reads the switch each refresh and routes the P hide through neither windowWanted nor session.hidden", ParkTests::servicePins);
        run("P8, P9, P20: stored on by default, in Reset and the Overlay section only, one switch row on the page", ParkTests::stored);
        System.out.println("park: " + passed + " passed");
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " show-in-P cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   park " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL park " + name + ": " + t);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static SourcePins pins() {
        return new SourcePins(probeDir);
    }

    static void hideAfterTwo() throws Exception {
        Rig on = new Rig(true);
        on.park();
        check(on.c.inP(), "two good P reads at speed 0 is P");
        check(!on.c.pHidden() && !on.c.state().signHidden, "P1: the switch on, the sign shows in P");
        Rig off = new Rig(false);
        off.speed("0");
        check(!off.c.pHidden(), "a fresh drive is not P");
        off.gear(P);
        check(!off.c.inP() && !off.c.pHidden(), "P5: one P read does not hide");
        off.gear(P);
        check(off.c.pHidden() && off.c.state().signHidden, "P2: the second good P read hides");
        off.gear(D);
        off.gear(P);
        check(!off.c.pHidden(), "P5: a P after a D is one read again, it shows");
    }

    static void showsAgain() throws Exception {
        Rig r = new Rig(false);
        r.park();
        check(r.c.pHidden(), "hidden in P");
        r.gear(D);
        check(!r.c.pHidden() && !r.c.state().signHidden, "P3: shows at the first non-P read");
        r.gear(P);
        r.gear(P);
        check(r.c.pHidden(), "hidden again after two P reads");
        r.gear("!error");
        check(!r.c.pHidden(), "P11: a failed read shows at once");
        r.gear(P);
        r.gear(P);
        check(r.c.pHidden(), "hidden again");
        r.gear("12345");
        check(!r.c.pHidden(), "P4, P11: a code nobody knows shows at once");
        r.gear(P);
        r.gear(P);
        check(r.c.pHidden(), "hidden again");
        r.clock.t += 2 * Theme.CAR_GEAR_POLL_MS;
        check(r.c.pHidden(), "P11: exactly two polls after the last read it is still P");
        r.clock.t += 1;
        check(!r.c.pHidden() && !r.c.inP(), "P11: two polls without a good read shows (the feed stopped)");
        r.gear("!gate");
        r.gear("!absent");
        check(!r.c.inP(), "a gate or absent read is not P");
    }

    static void speedShows() throws Exception {
        Rig r = new Rig(false);
        r.park();
        r.speed("0.1");
        check(r.c.pHidden(), "0.36 km/h shows as 0: still hidden");
        r.speed("3");
        check(!r.c.pHidden() && !r.c.inP() && !r.c.state().signHidden, "P12: 10.8 km/h in P shows");
        r.speed("0");
        check(r.c.pHidden(), "back to 0: hidden again, the reads still stand");
    }

    static void quickAndLive() throws Exception {
        Rig r = new Rig(false);
        r.park();
        r.c.quick(false, false, true);
        check(r.c.pHidden(), "P14: Hide everything on does not change the P hide");
        r.c.quick(false, false, false);
        check(r.c.pHidden() && r.c.state().signHidden, "P14: un-hiding in P keeps the sign hidden");
        r.c.showInP(true);
        check(!r.c.pHidden() && !r.c.state().signHidden, "P18: the switch on shows within the call, no tick between");
        r.c.showInP(false);
        check(r.c.pHidden(), "P18: the switch off hides at once");
        r.c.quick(false, false, true);
        r.gear(D);
        check(!r.c.pHidden(), "P14: a gear change with everything hidden still shows the sign when it is un-hidden");
    }

    static void suppression() throws Exception {
        // Outside P the switch changes nothing: a warning chimes
        for (boolean showInP : new boolean[] {true, false}) {
            Rig r = new Rig(showInP);
            r.gear(D);
            r.c.onFix(new CarInputs.Fix(PIE_LAT, PIE_LON, 5, 100 / 3.6, 270));
            r.clock.t += 1000;
            r.c.tick();
            r.clock.t += 1000;
            r.c.onFix(new CarInputs.Fix(PIE_LAT, PIE_LON, 5, 100 / 3.6, 270));
            check(r.chimes.log.contains("play"), "a chime outside P, showInP " + showInP);
        }
        // Over the limit, then 0 in P at once: the amber ring is still fading
        for (boolean showInP : new boolean[] {true, false}) {
            Rig r = new Rig(showInP);
            r.gear(D);
            r.c.onFix(new CarInputs.Fix(PIE_LAT, PIE_LON, 5, 100 / 3.6, 270));
            r.gear(P);
            r.gear(P);
            r.speed("27.7");
            check(r.c.state().caution > 0, "amber over the limit");
            r.speed("0");
            RailState s = r.c.state();
            if (showInP) {
                check(!s.signHidden && s.caution > 0, "switch on: the fading amber ring shows in P");
            } else {
                check(r.c.pHidden() && s.signHidden && s.caution == 0 && s.warn == 0 && s.grow == 0 && s.pulse == 0 && !s.on,
                        "P16: hidden in P, the amber level and every warning level are zero");
            }
        }
    }

    static void onePredicate() throws Exception {
        SourcePins p = pins();
        p.same("DriveController", "boolean pHidden()", "{return!showInP&&inP();}");
        p.same("DriveController", "boolean inP()", "{long now = clock.now(); return park.inP(now) && Math.floor(shownKmh(now) + 0.5) == 0;}");
        p.times("DriveController", "pHidden()", 3);
        p.same("ParkWatch", "boolean inP(long now)", "{return run >= Theme.P_READS && seen && now - lastGood <= Theme.P_STALE_MS;}");
        p.timesAll("new ParkWatch()", 1);
        // 7 before the driver screen test (driver-test) added two readers of P: DriverScreen.allowed and the test screen's own gear read; neither decides the sign or the chime
        // 10 with the charging tracker (E3b): ChargeReader maps one gear read to its own PARKED, neither the sign nor the chime reads it
        p.timesAll("Gear.P", 10);
        String handle = p.body("DriveController", "private void handle(Output o)", 1);
        check(handle.contains(SourcePins.squash("if (!pHidden()) { for (Output.Chime c : o.chimes) { chimes.play(c.volume, settings.chimeLengthMs); } }")),
                "P6: the chime is played only when the sign is not hidden for P");
        p.same("CarFeed", "void pollGear()", """
                {
                    String text = source.read(GEAR);
                    String why = failure(text);
                    gearWhy = why;
                    if (why != null) {
                        sink.onGearRead(Event.Gear.UNKNOWN);
                        return;
                    }
                    Event.Gear gear = gearOf(text);
                    sink.onGearRead(gear);
                    if (gear != Event.Gear.UNKNOWN) {
                        sink.onGear(gear);
                    }
                }
                """);
        check(Theme.P_READS == 2 && Theme.P_STALE_MS == 2 * Theme.CAR_GEAR_POLL_MS, "two reads, two polls");
    }

    static void railPins() throws Exception {
        SourcePins p = pins();
        p.times("RailView", "if (!state.signHidden) { sign(c, l, 0); }", 1);
        p.times("RailView", "sign(c, l, 0)", 1);
        p.timesAll("signHidden", 4);
        for (String geometry : new String[] {"RailLayout", "RailPlace", "RailWindow", "RailPlacer", "RailMotion", "RailTurns", "QuickSession"}) {
            p.times(geometry, "signHidden", 0);
        }
    }

    static void hudPins() throws Exception {
        SourcePins p = pins();
        p.same("HudWindow", "boolean drawn()", "{return signOn && (!parked || played != null);}");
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
                }
                """);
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
                }
                """);
        String play = p.body("HudWindow", "static void play(SignState next)", 1);
        String shown = SourcePins.squash("current.view.signShown(current.drawn())");
        check(play.indexOf(shown) > 0 && play.indexOf(shown) < play.indexOf(SourcePins.squash("current.take(next)")),
                "P10: a Preview draws on the parked window, switched on before the sign is taken");
        p.times("HudWindow", "view.signShown(drawn())", 3);
        p.times("HudWindow", "view.signShown(on)", 0);
        // A Preview is not refused in P: the HUD part's gate has no part in P
        p.same("HudRun", "static boolean wanted(boolean switchOn, boolean found, boolean hudOn, boolean hidden, boolean paused, boolean real)",
                "{return switchOn && found && hudOn && !hidden && !paused && !real;}");
        p.times("HudRun", "pHidden", 0);
        p.times("VisualPage", "pHidden", 0);
        p.times("VisualPage", "signHidden", 0);
        p.times("HudView", "signHidden", 0);
    }

    static void servicePins() throws Exception {
        SourcePins p = pins();
        p.times("DriveService", "controller.showInP(prefs.showInP());", 1);
        String refresh = p.body("DriveService", "private void refresh()", 1);
        String read = SourcePins.squash("controller.showInP(prefs.showInP());");
        check(refresh.indexOf(read) > 0 && refresh.indexOf(read) < refresh.indexOf(SourcePins.squash("RailState state = controller.state();")),
                "P18: the switch is read before the state, at every refresh and every tick");
        p.times("DriveService", "pHidden", 0);
        p.times("DriveService", "signHidden", 0);
        p.times("DriveService", "inP", 0);
        p.times("DriveService", "if (!HudLayout.windowWanted(sign, HudWindow.borderOn(), arrows, hudBar, meter != null, bsm)) { hud.sprint(false, null, null); hud.close();", 1);
        p.times("DriveService", "boolean sign = session.hudShown(prefs.hudOn());", 1);
        p.same("QuickSession", "boolean hidden()", "{return hidden;}");
    }

    static void stored() throws Exception {
        Map<String, Object> m = new HashMap<>();
        check(SettingsCodec.bool(m, SettingsCodec.SHOW_IN_P, true), "P8: no key is on");
        m.put(SettingsCodec.SHOW_IN_P, false);
        check(!SettingsCodec.bool(m, SettingsCodec.SHOW_IN_P, true), "P20: a stored off reads off");
        m.put(SettingsCodec.SHOW_IN_P, "x");
        check(SettingsCodec.bool(m, SettingsCodec.SHOW_IN_P, true), "a wrong stored type is on");
        check(!SettingsCodec.isLong(SettingsCodec.SHOW_IN_P), "a bool key");
        check(Arrays.asList(SettingsCodec.RESET_KEYS).contains(SettingsCodec.SHOW_IN_P), "P8: Reset all puts it back");
        int owners = 0;
        for (int page = 0; page < SettingsPages.NAMES.length; page++) {
            if (Arrays.asList(SectionKeys.of(page)).contains(SettingsCodec.SHOW_IN_P)) {
                check(page == SettingsPages.RAIL, "only the Rail section owns it");
                owners++;
            }
        }
        check(owners == 1, "exactly one section resets it");
        SourcePins p = pins();
        p.times("AppPrefs", "boolean showInP() { return SettingsCodec.bool(all(), SettingsCodec.SHOW_IN_P, true); }", 1);
        p.times("SettingsActivity", "widgets.toggle(\"Show the sign in P\", \"\", SettingsCodec.SHOW_IN_P,", 1);
        String overlay = p.body("SettingsActivity", "private void rail()", 1);
        check(overlay.contains("SettingsCodec.SHOW_IN_P") && overlay.contains("prefs.showInP()?1:0"), "P9: the row is on the Overlay page and reads the stored value");
    }
}
