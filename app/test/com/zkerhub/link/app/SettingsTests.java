package com.zkerhub.link.app;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plain-JVM tests for A3b part B-1 (DECISIONS S64, S65; refuter-67 K1 to K19): the stored-settings parse layer, live
 * apply into the running engine, the overlay drag and hide maths, the window params, the brand colours in day and night,
 * the car-UI numbers and the contrast of every text pair. The Android classes are stubs that throw here, so the parts that
 * need a device (the touch handling, the Undo bar, the preferences listener, the status bar) are listed as not checked.
 */
public final class SettingsTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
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
        run("store: a wrong-type stored value gives that key's default and never throws (K1)", SettingsTests::wrongTypes);
        run("store: absurd values are clamped or defaulted; every engine field round-trips (K2)", SettingsTests::roundTrip);
        run("pages: the settings page constants are 0..n-1, each once, in the order of PAGES", SettingsTests::pageIndices);
        run("store: fade time out of range is ignored; Settings clamps it (G4)", SettingsTests::fadeRange);
        run("store: options clamp, unknown values give the default (B-1 overlay, sources)", SettingsTests::optionsClamp);
        run("store: Reset covers every setting and leaves the rail place, hidden state and HUD place alone (K7)", SettingsTests::resetKeys);
        run("live: a changed margin during ON re-evaluates by the clear-by rule (K5)", SettingsTests::liveMargin);
        run("live: master off ends the warning; chime off cancels; chime on gives one chime (K5)", SettingsTests::liveSwitches);
        run("live: 20 steps of a held stepper while over the limit give no extra chime (K6)", SettingsTests::heldStepper);
        run("live: settings and undo restore the exact earlier snapshot into the engine (K7)", SettingsTests::undoRestores);
        run("live: the event is stamped on delivery, an older stamp is dropped (K4)", SettingsTests::stamps);
        run("live: the next chime uses the new length and volume (S64)", SettingsTests::chimeValues);
        run("live: hiding the rail during ON keeps the state, sends no cancel and keeps the HUD text (S65 G2)", SettingsTests::hideKeepsWarning);
        run("rail: the hidden tab draws the sign's own warning, so it fades with FADING instead of dropping at once (H1a, supersedes the S65 G2 dot)", SettingsTests::tabDot);
        run("sources: OSM off takes the limit away; hidden keeps it without a tile; HUD pick and fall-back (S64 Q12)", SettingsTests::sources);
        run("drag: release inside the edge zone after travelling hides; otherwise snaps to the nearer edge (K15, K11)", SettingsTests::dragRelease);
        run("drag: a stored height survives a different display size and is clamped on screen (K11)", SettingsTests::dragHeight);
        run("drag: a press that wanders off before the long-press is no drag; the hold time is a Theme timing (K9)", SettingsTests::dragSlop);
        run("window: rail params carry side, x and y, never keep-screen-on, and stay not focusable (K18)", SettingsTests::windowParams);
        run("look: day and night differ, the Theme setting picks the mode (S65)", SettingsTests::themeModes);
        run("look: every Theme text and background pair is at least 4.5:1 in day and night (S65)", SettingsTests::contrast);
        run("look: car UI numbers - 56 dp targets, 12 dp gaps, 22 and 16 text, 26 titles, icons, 120 characters (S79)", SettingsTests::carNumbers);
        run("look: buttons are never full-width bars (S79)", SettingsTests::noFullWidthButtons);
        run("look: a button label never breaks mid-word (S79)", SettingsTests::noMidWordBreak);
        run("look: the Speed Limit page scrolls and keeps clear of the system bars (S79)", SettingsTests::speedLimitScrolls);
        run("look: resource colours match the Theme tokens; no Material default theme in the manifest (S65)", SettingsTests::brandResources);
        run("look: no string on a screen is longer than 120 characters (S65)", SettingsTests::labelLength);
        run("manifest: Settings is private, singleTop and has no filter (K19)", SettingsTests::manifest);
        run("rail: a tap on the HUD button flips the stored HUD switch both ways (S74)", SettingsTests::hudButtonFlips);
        run("rail: a tap on the HUD button never stops the drive (S74)", SettingsTests::hudButtonKeepsDrive);
        run("rail: the HUD button label follows the stored switch, also after a change in Settings (S74)", SettingsTests::hudButtonLabel);
        run("rail: a tap on the chime button flips the stored chime switch both ways (S84)", SettingsTests::chimeButtonFlips);
        run("rail: the chime button label follows the stored switch (S84)", SettingsTests::chimeButtonLabel);
        run("rail: the rail's height includes the chime button and its gap (S84)", SettingsTests::railHeightHasChimeButton);
        run("rail: every element is centred on the rail's one axis (S85)", SettingsTests::railOneAxis);
        run("rail: the three buttons have the same width, height and gaps (S85)", SettingsTests::railEqualButtons);
        run("rail: a tap finds the right button for each button rectangle (S85)", SettingsTests::railHitTest);
        run("rail: the height follows the laid-out content for every source mix (S85)", SettingsTests::railContentHeight);
        run("rail: the warning-coloured line is readable in day and night (S85)", SettingsTests::railColours);
        run("sign: with the default mark off, a guessed 50 is a plain centred number on rail and HUD (S86)", SettingsTests::defaultMarkOff);
        run("sign: the S86 key is stored, defaults to on and is part of Reset (S86)", SettingsTests::defaultMarkKey);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " settings cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   settings " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL settings " + name + ": " + t);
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

    private static OsmLimits real() throws Exception {
        try (java.io.InputStream in = Files.newInputStream(probeDir.resolve("res/raw/limits.bin"))) {
            return OsmLimits.load(in);
        }
    }

    private static CarInputs.Fix fix(double kmh) {
        return new CarInputs.Fix(PIE_LAT, PIE_LON, 5, kmh / 3.6, 270);
    }

    /** Every stored key name in SettingsCodec. */
    private static List<String> keys() throws Exception {
        List<String> keys = new ArrayList<>();
        for (Field f : SettingsCodec.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) && f.getType() == String.class) {
                f.setAccessible(true);
                keys.add((String) f.get(null));
            }
        }
        return keys;
    }

    private static String describe(Settings s) {
        return s.masterOn + " " + s.marginPercent + " " + s.margin + " " + s.clearBy + " " + s.minTimeMs + " " + s.carStaleMs + " "
                + s.gpsFallback + " " + s.limitStaleMs + " " + s.warnOnDefault + " " + s.signBadge + " " + s.chimeOn + " " + s.chimeRepeat + " "
                + s.chimeLengthMs + " " + s.chimeGapMs + " " + s.chimeSound + " " + s.chimeChannel + " " + s.volume + " " + s.rising + " " + s.risingStart + " " + s.risingMax
                + " " + s.risingAt + " " + s.snoozeMin + " " + s.fadeMs;
    }

    /* ------------------------------------------------------------------ store */

    static void wrongTypes() throws Exception {
        String defaults = describe(Settings.defaults());
        List<String> keys = keys();
        check(keys.size() >= 28, "found the keys: " + keys.size());
        // Every key holding a String, then a Boolean-for-numbers and a Double: none may throw, all give the defaults
        for (Object bad : new Object[] {"seven", Boolean.TRUE, 1.5, new int[0], 'x'}) {
            Map<String, Object> m = new HashMap<>();
            for (String k : keys) {
                m.put(k, bad);
            }
            if (bad instanceof Boolean) {
                // a Boolean is the right type for the switches, so only the numbers must come back as defaults
                Settings s = SettingsCodec.settings(m);
                eq(Settings.defaults().margin, s.margin);
                eq(Settings.defaults().chimeLengthMs, s.chimeLengthMs);
                eq(Settings.defaults().fadeMs, s.fadeMs);
                continue;
            }
            eq(defaults, describe(SettingsCodec.settings(m)));
            Options o = SettingsCodec.options(m);
            eq(describe(Options.defaults()), describe(o));
        }
        // One wrong key does not spoil its neighbours
        Map<String, Object> one = new HashMap<>();
        one.put(SettingsCodec.MARGIN, "ten");
        one.put(SettingsCodec.CLEAR_BY, 3);
        Settings s = SettingsCodec.settings(one);
        eq(Settings.defaults().margin, s.margin);
        eq(3, s.clearBy);
        // A null map value (a removed key) is also the default
        Map<String, Object> nulls = new HashMap<>();
        nulls.put(SettingsCodec.VOLUME, null);
        eq(Settings.defaults().volume, SettingsCodec.settings(nulls).volume);
    }

    private static String describe(Options o) {
        return o.osm + " " + o.car + " " + o.hudSource + " " + o.theme + " " + o.side + " " + o.yPct + " " + o.hidden + " "
                + o.showAge + " " + o.opacity;
    }

    static void roundTrip() throws Exception {
        // Absurd values come back clamped, in range
        Map<String, Object> m = new HashMap<>();
        m.put(SettingsCodec.MARGIN, -5);
        m.put(SettingsCodec.CLEAR_BY, Integer.MAX_VALUE);
        m.put(SettingsCodec.MIN_TIME, Long.MAX_VALUE);
        m.put(SettingsCodec.CAR_STALE, Long.MIN_VALUE);
        m.put(SettingsCodec.LIMIT_STALE, 3L);
        m.put(SettingsCodec.CHIME_LENGTH, Long.MAX_VALUE);
        m.put(SettingsCodec.CHIME_GAP, 0L);
        m.put(SettingsCodec.VOLUME, Long.MAX_VALUE);
        m.put(SettingsCodec.RISING_AT, -9);
        m.put(SettingsCodec.SNOOZE_LEN, 400);
        Settings s = SettingsCodec.settings(m);
        eq(0, s.margin);
        eq(5, s.clearBy);
        eq(3000L, s.minTimeMs);
        eq(1000L, s.carStaleMs);
        eq(5000L, s.limitStaleMs);
        eq(2000L, s.chimeLengthMs);
        eq(200L, s.chimeGapMs);
        eq(100, s.volume);
        eq(1, s.risingAt);
        eq(30, s.snoozeMin);
        // Every engine field survives store -> load, for several non-default snapshots
        Settings a = Settings.defaults().toBuilder().masterOn(false).marginPercent(13).clearBy(3).minTimeMs(2000).carStaleMs(3000)
                .gpsFallback(false).limitStaleMs(30000).warnOnDefault(true).chimeOn(true).chimeRepeat(false).chimeLengthMs(1200)
                .chimeGapMs(7300).chimeSound(9).chimeChannel(1).volume(85).rising(true, 20, 90, 17).snoozeMin(17).fadeMs(1500).build();
        Settings b = Settings.defaults().toBuilder().marginKmh(20).clearBy(5).minTimeMs(0).carStaleMs(5000).limitStaleMs(5000)
                .chimeLengthMs(200).chimeGapMs(10000).volume(10).rising(true, 100, 10, 30).snoozeMin(1).fadeMs(200).build();
        Settings zero = Settings.defaults().toBuilder().clearBy(0).build();
        eq(0, SettingsCodec.settings(SettingsCodec.encode(zero)).clearBy);
        for (Settings s0 : new Settings[] {Settings.defaults(), a, b, zero}) {
            eq(describe(s0), describe(SettingsCodec.settings(SettingsCodec.encode(s0))));
        }
        // The encode map has exactly one entry per engine field, with the editor's types
        Map<String, Object> enc = SettingsCodec.encode(a);
        eq(23, enc.size());
        for (Map.Entry<String, Object> e : enc.entrySet()) {
            check(SettingsCodec.isLong(e.getKey()) ? e.getValue() instanceof Long
                    : e.getValue() instanceof Integer || e.getValue() instanceof Boolean, "type of " + e.getKey());
        }
    }

    static void pageIndices() throws Exception {
        // S83: the page names and numbers live in SettingsPages; NAMES is one string split on "|" (a nine-name array literal would put a 9 in a UI class), or a plain array literal
        String src = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/SettingsPages.java")), StandardCharsets.UTF_8);
        Matcher pages = Pattern.compile("String\\[\\] NAMES = (?:\\{([^}]*)\\}|\"([^\"]*)\"\\.split\\([^;]*\\));").matcher(src);
        check(pages.find(), "found PAGES");
        List<String> titles = new ArrayList<>();
        if (pages.group(2) != null) {
            titles.addAll(Arrays.asList(pages.group(2).split("\\|")));
        } else {
            Matcher t = Pattern.compile("\"([^\"]*)\"").matcher(pages.group(1));
            while (t.find()) {
                titles.add(t.group(1));
            }
        }
        // A page number is a digit, or (above 8, which a UI class may not write) the name of a Theme number that holds it
        Matcher consts = Pattern.compile("static final int ([A-Z_]+) = (\\d+|Theme\\.[A-Z_]+);").matcher(src.substring(0, pages.start()));
        List<String> names = new ArrayList<>();
        List<Integer> values = new ArrayList<>();
        while (consts.find()) {
            names.add(consts.group(1));
            values.add(consts.group(2).startsWith("Theme.") ? themeNumber(consts.group(2).substring("Theme.".length())) : Integer.parseInt(consts.group(2)));
        }
        eq(titles.size(), names.size());
        for (int i = 0; i < names.size(); i++) {
            eq(i, values.get(i));
            String letters = titles.get(i).toUpperCase().replaceAll("[^A-Z]", "");
            // a page's constant is its name, or its feature and its name where the menu name alone is not unique (the three HUD pages, SS2)
            String constant = names.get(i).replace("_", "");
            check(letters.startsWith(constant) || constant.endsWith(letters), "page " + i + " " + names.get(i) + " is the " + titles.get(i) + " page");
        }
    }

    private static int themeNumber(String name) throws Exception {
        java.lang.reflect.Field f = Theme.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.getInt(null);
    }

    static void fadeRange() {
        for (long bad : new long[] {0, 199, 2001, Long.MAX_VALUE, -1}) {
            Map<String, Object> m = new HashMap<>();
            m.put(SettingsCodec.FADE, bad);
            eq(Theme.FADE_MS, SettingsCodec.settings(m).fadeMs);
        }
        Map<String, Object> ok = new HashMap<>();
        ok.put(SettingsCodec.FADE, 1500L);
        eq(1500L, SettingsCodec.settings(ok).fadeMs);
        eq((long) Theme.FADE_MS_MIN, Settings.defaults().toBuilder().fadeMs(0).build().fadeMs);
        eq((long) Theme.FADE_MS_MAX, Settings.defaults().toBuilder().fadeMs(Long.MAX_VALUE).build().fadeMs);
        eq(Theme.FADE_MS, Settings.defaults().fadeMs);
    }

    static void optionsClamp() {
        Map<String, Object> m = new HashMap<>();
        m.put(SettingsCodec.OSM, 7);
        m.put(SettingsCodec.CAR, -2);
        m.put(SettingsCodec.HUD_SOURCE, 99);
        m.put(SettingsCodec.THEME, 5);
        m.put(SettingsCodec.SIDE, 3);
        m.put(SettingsCodec.Y, 4000);
        m.put(SettingsCodec.OPACITY, 57);
        Options o = SettingsCodec.options(m);
        eq(Options.ON, o.osm);
        eq(Options.ON, o.car);
        eq(Options.FIRST, o.hudSource);
        eq(Theme.THEME_FOLLOW, o.theme);
        eq(Options.RIGHT, o.side);
        eq(Options.Y_MAX, o.yPct);
        eq(Theme.OPACITY_DEFAULT, o.opacity);
        m.put(SettingsCodec.Y, -4);
        eq(0, SettingsCodec.options(m).yPct);
        Options d = Options.defaults();
        check(!d.hidden && d.showAge && d.side == Options.RIGHT && d.theme == Theme.THEME_FOLLOW, "first-run options");
        eq(describe(d), describe(SettingsCodec.options(SettingsCodec.encode(d))));
        Options moved = new Options(Options.HIDDEN, Options.OFF, Options.CAR, Theme.THEME_DARK, Options.LEFT, 30, true, false, 60);
        eq(describe(moved), describe(SettingsCodec.options(SettingsCodec.encode(moved))));
    }

    static void resetKeys() throws Exception {
        Set<String> reset = new HashSet<>(java.util.Arrays.asList(SettingsCodec.RESET_KEYS));
        for (String keep : new String[] {SettingsCodec.SIDE, SettingsCodec.Y, SettingsCodec.HIDDEN, SettingsCodec.X, SettingsCodec.XF, SettingsCodec.YF,
            SettingsCodec.STYLE, SettingsCodec.HUD_X,
            SettingsCodec.HUD_Y, SettingsCodec.HUD_SIZE}) {
            check(!reset.contains(keep), "Reset must leave " + keep);
        }
        for (String k : SettingsCodec.encode(Settings.defaults()).keySet()) {
            check(reset.contains(k), "Reset covers engine key " + k);
        }
        for (String k : SettingsCodec.encode(Options.defaults()).keySet()) {
            check(reset.contains(k) == !(k.equals(SettingsCodec.SIDE) || k.equals(SettingsCodec.Y) || k.equals(SettingsCodec.HIDDEN)
                    || k.equals(SettingsCodec.X) || k.equals(SettingsCodec.XF) || k.equals(SettingsCodec.YF) || k.equals(SettingsCodec.STYLE)),
                    "option key " + k);
        }
        check(reset.contains(SettingsCodec.HUD_ON), "the HUD switch is a setting");
        Set<String> all = new HashSet<>(keys());
        check(all.containsAll(reset), "every reset key is a known key");
        check(all.size() == keys().size(), "no two keys share a name");
    }

    /* ------------------------------------------------------------------ live apply */

    /** A controller that has been over the limit at 90 km/h on a road limited to 80 for 1 s: ON. */
    private static DriveController on(Clock clock, Chimes chimes, Settings s) throws Exception {
        DriveController c = new DriveController(real(), clock, s, chimes);
        c.start();
        c.onFix(fix(90));
        clock.t += 1000;
        c.tick();
        eq(Output.State.ON, c.last().state);
        return c;
    }

    static void liveMargin() throws Exception {
        Settings base = Settings.defaults();
        // Margin 20: the warning point is 100, and 90 <= 100 - 2, so the warning starts to fade
        Clock clock = new Clock();
        DriveController c = on(clock, new Chimes(), base);
        c.apply(base.toBuilder().marginKmh(20).build(), Options.defaults());
        eq(Output.State.FADING, c.last().state);
        // Margin 11: the point is 91, and 90 is between 89 and 91, so it stays ON
        clock = new Clock();
        c = on(clock, new Chimes(), base);
        c.apply(base.toBuilder().marginKmh(11).build(), Options.defaults());
        eq(Output.State.ON, c.last().state);
        // The percentage mode re-evaluates too: 13 % of 80 is 10, the point is 90 and 90 > 90 is false, but 90 <= 88 is also false
        clock = new Clock();
        c = on(clock, new Chimes(), base);
        c.apply(base.toBuilder().marginPercent(13).build(), Options.defaults());
        eq(Output.State.ON, c.last().state);
        c.apply(base.toBuilder().marginPercent(20).build(), Options.defaults());
        eq(Output.State.FADING, c.last().state);
        // Lowering it again while FADING brings the warning back at once, without the minimum time
        c.apply(base, Options.defaults());
        eq(Output.State.ON, c.last().state);
        // A change of the minimum time during PENDING takes effect on the next evaluation
        clock = new Clock();
        DriveController p = new DriveController(real(), clock, base.toBuilder().minTimeMs(3000).build(), new Chimes());
        p.start();
        p.onFix(fix(90));
        clock.t += 1000;
        p.tick();
        eq(Output.State.PENDING, p.last().state);
        p.apply(base.toBuilder().minTimeMs(1000).build(), Options.defaults());
        eq(Output.State.ON, p.last().state);
    }

    static void liveSwitches() throws Exception {
        Settings base = Settings.defaults();
        Clock clock = new Clock();
        Chimes chimes = new Chimes();
        DriveController c = on(clock, chimes, base.toBuilder().chimeOn(true).build());
        eq(1, chimes.log.size());
        // Chime off while ON: a CHIME_CANCEL and nothing else
        c.apply(base.toBuilder().chimeOn(false).build(), Options.defaults());
        eq("cancel", chimes.log.get(chimes.log.size() - 1));
        eq(Output.State.ON, c.last().state);
        // Chime on while ON: exactly one immediate chime (S32 N2)
        int before = chimes.log.size();
        c.apply(base.toBuilder().chimeOn(true).build(), Options.defaults());
        eq(before + 1, chimes.log.size());
        eq("play 60 500", chimes.log.get(chimes.log.size() - 1));
        // Master off: OFF at once with a cancel
        c.apply(base.toBuilder().chimeOn(true).masterOn(false).build(), Options.defaults());
        eq(Output.State.OFF, c.last().state);
        eq("cancel", chimes.log.get(chimes.log.size() - 1));
        near0(c.state().warn);
    }

    private static void near0(float v) {
        check(Math.abs(v) < 1e-6, "expected zero but was " + v);
    }

    static void heldStepper() throws Exception {
        Settings base = Settings.defaults().toBuilder().chimeOn(true).build();
        Clock clock = new Clock();
        Chimes chimes = new Chimes();
        DriveController c = on(clock, chimes, base);
        int chimesBefore = chimes.log.size();
        // A held "+" on the margin: 20 settings events, each with the chime switch as stored (on, never toggled)
        for (int i = 0; i < 20; i++) {
            clock.t += 100;
            c.apply(base.toBuilder().marginKmh(i % 4).build(), Options.defaults());
        }
        eq(chimesBefore, chimes.log.size());
        eq(Output.State.ON, c.last().state);
    }

    static void undoRestores() throws Exception {
        Settings before = Settings.defaults().toBuilder().chimeOn(true).marginKmh(2).build();
        Clock clock = new Clock();
        DriveController c = on(clock, new Chimes(), before);
        Map<String, Object> snapshot = SettingsCodec.encode(before);
        // A change, then Undo: the snapshot read back gives the earlier settings and the engine follows
        c.apply(before.toBuilder().marginKmh(20).build(), Options.defaults());
        eq(Output.State.FADING, c.last().state);
        c.apply(SettingsCodec.settings(snapshot), Options.defaults());
        eq(Output.State.ON, c.last().state);
        // Reset to the defaults during ON, then Undo
        c.apply(Settings.defaults(), Options.defaults());
        eq(Output.State.ON, c.last().state);
        c.apply(SettingsCodec.settings(snapshot), Options.defaults());
        eq(describe(before), describe(SettingsCodec.settings(snapshot)));
    }

    static void stamps() throws Exception {
        // The engine drops an event older than the last one and counts it
        WarningEngine e = new WarningEngine(Settings.defaults());
        e.onEvent(Event.tick(1000));
        Output stale = e.onEvent(Event.settings(500, Settings.defaults().toBuilder().marginKmh(9).build()));
        check(stale.dropped, "an older settings event is dropped");
        // Equal stamps are fine, and the controller stamps with the clock at delivery
        Clock clock = new Clock();
        DriveController c = new DriveController(real(), clock, Settings.defaults(), new Chimes());
        c.start();
        c.tick();
        c.apply(Settings.defaults().toBuilder().marginKmh(9).build(), Options.defaults());
        check(!c.last().dropped, "a settings event at the same millisecond as the last is taken");
        clock.t += 1;
        c.apply(Settings.defaults().toBuilder().marginKmh(7).build(), Options.defaults());
        check(!c.last().dropped, "a later one is taken");
    }

    static void chimeValues() throws Exception {
        Settings base = Settings.defaults().toBuilder().chimeOn(true).build();
        Clock clock = new Clock();
        Chimes chimes = new Chimes();
        DriveController c = on(clock, chimes, base);
        eq("play 60 500", chimes.log.get(0));
        // A new length and volume: the playing chime is unchanged, the next one is new. The gap is 5 s after a 0.5 s chime.
        c.apply(base.toBuilder().chimeLengthMs(1200).volume(85).build(), Options.defaults());
        for (int i = 0; i < 5; i++) {
            clock.t += 1120;
            c.onFix(fix(90));
        }
        eq("play 85 1200", chimes.log.get(chimes.log.size() - 1));
    }

    static void hideKeepsWarning() throws Exception {
        Settings base = Settings.defaults().toBuilder().chimeOn(true).build();
        Clock clock = new Clock();
        Chimes chimes = new Chimes();
        DriveController c = on(clock, chimes, base);
        int logged = chimes.log.size();
        Options hiddenRail = new Options(Options.ON, Options.ON, Options.FIRST, Theme.THEME_FOLLOW, Options.RIGHT, 50, true, true, 80);
        clock.t += 100;
        c.apply(base, hiddenRail);
        eq(Output.State.ON, c.last().state);
        check(!c.last().cancel, "no cancel on hide");
        eq(logged, chimes.log.size());
        eq("80", c.state().hudText);
        check(c.state().on && c.state().warn > 0, "the warning is still shown to the HUD");
    }

    static void tabDot() throws Exception {
        Settings base = Settings.defaults();
        Clock clock = new Clock();
        DriveController c = on(clock, new Chimes(), base);
        check(c.state().on, "ON shows the dot");
        clock.t += 1000;
        c.tick();
        check(c.state().warn > 0.99f, "the warning has risen to full: " + c.state().warn);
        // A margin of 20 sends the warning into FADING: the dot goes with ON, whatever the opacity still is
        c.apply(base.toBuilder().marginKmh(20).build(), Options.defaults());
        eq(Output.State.FADING, c.last().state);
        check(!c.state().on, "FADING is not ON");
        clock.t += 100;
        c.onFix(fix(90));
        eq(Output.State.FADING, c.last().state);
        check(c.state().warn > 0 && c.state().warn < 1, "the sign still warns, part way, while FADING, so the tab fades with it: " + c.state().warn);
        String view = read("src/com/zkerhub/link/app/RailView.java");
        check(view.contains("renderer.drawTab(c, getWidth(), getHeight(), tabRight, state.tabSign(),") && !view.contains("state.on"), "the tab draws the sign's warning, not the ON flag");
    }

    static void sources() throws Exception {
        Settings base = Settings.defaults();
        Clock clock = new Clock();
        DriveController c = on(clock, new Chimes(), base);
        check(c.state().showOsm && c.state().showCar, "both tiles by default");
        eq("80", c.state().hudText);
        // OSM hidden: still used, no tile
        Options hidden = new Options(Options.HIDDEN, Options.ON, Options.FIRST, Theme.THEME_FOLLOW, Options.RIGHT, 50, false, true, 80);
        c.apply(base, hidden);
        check(!c.state().showOsm, "no OSM tile when hidden");
        eq("80", c.state().hudText);
        eq(Output.State.ON, c.last().state);
        // OSM off: the limit goes, the warning fades
        Options off = new Options(Options.OFF, Options.OFF, Options.FIRST, Theme.THEME_FOLLOW, Options.RIGHT, 50, false, true, 80);
        c.apply(base, off);
        check(!c.state().showOsm && !c.state().showCar, "no tiles when off");
        eq("—", c.state().hudText);
        eq(Output.State.FADING, c.last().state);
        c.onFix(fix(90));
        eq("—", c.state().osmText);
        // The HUD pick: explicit choice, first available, and the fall-back when the choice is off or hidden
        Options first = Options.defaults();
        eq(Options.OSM, first.hudPick(true, false));
        eq(Options.CAR, first.hudPick(true, true));
        eq(Options.NONE, first.hudPick(false, false));
        Options pickOsm = new Options(Options.ON, Options.ON, Options.OSM, Theme.THEME_FOLLOW, Options.RIGHT, 50, false, true, 80);
        eq(Options.OSM, pickOsm.hudPick(true, true));
        check(!pickOsm.hudFellBack(), "choice is on");
        Options pickOsmOff = new Options(Options.OFF, Options.ON, Options.OSM, Theme.THEME_FOLLOW, Options.RIGHT, 50, false, true, 80);
        check(pickOsmOff.hudFellBack(), "OSM chosen but off falls back");
        eq(Options.CAR, pickOsmOff.hudPick(true, true));
        eq(Options.NONE, pickOsmOff.hudPick(true, false));
        Options pickCarHidden = new Options(Options.ON, Options.HIDDEN, Options.CAR, Theme.THEME_FOLLOW, Options.RIGHT, 50, false, true, 80);
        check(pickCarHidden.hudFellBack(), "car chosen but hidden falls back");
        eq(Options.OSM, pickCarHidden.hudPick(true, true));
        Options allOff = new Options(Options.OFF, Options.OFF, Options.FIRST, Theme.THEME_FOLLOW, Options.RIGHT, 50, false, true, 80);
        eq(Options.NONE, allOff.hudPick(true, true));
    }

    /* ------------------------------------------------------------------ drag and hide */

    static void dragRelease() {
        float w = 3200;
        float d = 2;
        float zone = Theme.HIDE_EDGE_DP * d;
        float travel = Theme.HIDE_TRAVEL_DP * d;
        // The rail is docked on the right; the finger went down in its middle, 2800, and is dragged to the right edge
        eq(RailDrag.HIDE_RIGHT, RailDrag.release(w - 10, 2800, w, d));
        eq(RailDrag.HIDE_RIGHT, RailDrag.release(w - zone, w - zone - travel, w, d));
        // Just inside the zone: snaps
        eq(RailDrag.SNAP_RIGHT, RailDrag.release(w - zone - 1, 2800, w, d));
        // In the zone but without travel (the finger went down there and lifted there): no hide
        eq(RailDrag.SNAP_RIGHT, RailDrag.release(w - 10, w - 10, w, d));
        eq(RailDrag.SNAP_RIGHT, RailDrag.release(w - 10, w - 10 - travel + 1, w, d));
        // The left edge
        eq(RailDrag.HIDE_LEFT, RailDrag.release(5, 400, w, d));
        eq(RailDrag.SNAP_LEFT, RailDrag.release(zone + 1, 400, w, d));
        // Anywhere else: the nearer of left and right, never top or bottom
        eq(RailDrag.SNAP_LEFT, RailDrag.release(1599, 1000, w, d));
        eq(RailDrag.SNAP_RIGHT, RailDrag.release(1601, 1000, w, d));
        check(RailDrag.hides(RailDrag.HIDE_LEFT) && RailDrag.hides(RailDrag.HIDE_RIGHT), "hide outcomes");
        check(!RailDrag.hides(RailDrag.SNAP_LEFT) && !RailDrag.hides(RailDrag.SNAP_RIGHT), "snap outcomes");
        check(RailDrag.right(RailDrag.SNAP_RIGHT) && RailDrag.right(RailDrag.HIDE_RIGHT) && !RailDrag.right(RailDrag.SNAP_LEFT),
                "side of an outcome");
        check(Theme.HIDE_EDGE_DP > 0 && Theme.HIDE_TRAVEL_DP > 0, "the threshold is in Theme");
    }

    static void dragHeight() {
        // A share survives a display size change and the view always fits on screen
        int h = RailDrag.yPx(50, 2000, 800);
        eq(600, h);
        eq(50, RailDrag.yPct(h, 2000, 800));
        eq(0, RailDrag.yPx(0, 2000, 800));
        eq(1200, RailDrag.yPx(100, 2000, 800));
        eq(0, RailDrag.yPx(100, 700, 800));
        eq(0, RailDrag.yPct(30, 700, 800));
        for (int screen : new int[] {600, 1080, 2000, 4000}) {
            for (int pct = 0; pct <= 100; pct += 5) {
                int y = RailDrag.yPx(pct, screen, 800);
                check(y >= 0 && y + 800 <= Math.max(screen, 800), "on screen at " + screen + " " + pct);
            }
        }
        eq(0, RailDrag.clamp(-50, 3200, 132));
        eq(3200 - 132, RailDrag.clamp(9000, 3200, 132));
        eq(500, RailDrag.clamp(500, 3200, 132));
        eq(0, RailDrag.clamp(40, 100, 300));
        eq(200, RailDrag.yPx(Options.Y_MAX, 1000, 800));
    }

    static void dragSlop() {
        float d = 2;
        float slop = Theme.DRAG_SLOP_DP * d;
        check(!RailDrag.slipped(slop - 1, 0, d), "inside the slop");
        check(RailDrag.slipped(slop + 1, 0, d), "past the slop sideways");
        check(RailDrag.slipped(0, -(slop + 1), d), "past the slop up");
        check(RailDrag.slipped(slop * 0.8f, slop * 0.8f, d), "a diagonal past the slop");
        check(!RailDrag.slipped(0, 0, d), "no movement");
        check(Theme.Timing.DRAG_HOLD.ms == Theme.DRAG_HOLD_MS && Theme.DRAG_HOLD_MS >= 300 && Theme.DRAG_HOLD_MS <= 800,
                "the long-press wait is a Theme timing of a sensible length");
    }

    static void windowParams() {
        int[] right = RailWindow.spec();
        eq(8, right.length);
        eq(Theme.WINDOW_GRAVITY_RIGHT, right[5]);
        int[] left = RailWindow.spec(false, 123, 456);
        eq(Theme.WINDOW_GRAVITY_LEFT, left[5]);
        eq(123, left[6]);
        eq(456, left[7]);
        int[] docked = RailWindow.spec(true, 0, 321);
        eq(321, docked[7]);
        for (int[] s : new int[][] {right, left, docked}) {
            eq(0, s[3] & 128);
            check((s[3] & 8) != 0, "not focusable");
            check((s[3] & 32) != 0, "touches outside go to the app below");
            eq(2038, s[2]);
            eq(Theme.WINDOW_WRAP, s[0]);
            eq(Theme.WINDOW_WRAP, s[1]);
            eq(0x30, s[5] & 0x30);
        }
        check((Theme.WINDOW_GRAVITY_LEFT & 0x03) == 0x03 && (Theme.WINDOW_GRAVITY_RIGHT & 0x05) == 0x05, "left and right bits");
        // The hidden-rail tab and the rail sizes are in Theme and the tab is a real target
        check(Theme.TAB_WIDTH_DP >= Theme.TOUCH_MIN_DP && Theme.TAB_HEIGHT_DP >= Theme.TOUCH_MIN_DP, "the tab is a 76 dp target");
    }

    /* ------------------------------------------------------------------ look */

    static void themeModes() {
        int night = 0x20;
        int day = 0x10;
        eq(true, Theme.nightFor(Theme.THEME_FOLLOW, night));
        eq(false, Theme.nightFor(Theme.THEME_FOLLOW, day));
        eq(true, Theme.nightFor(Theme.THEME_DARK, day));
        eq(false, Theme.nightFor(Theme.THEME_LIGHT, night));
        Theme.apply(false);
        int[] dayColours = {Theme.pageBg, Theme.surface, Theme.raised, Theme.pageInk, Theme.pageMuted, Theme.accent, Theme.line};
        Theme.apply(true);
        int[] nightColours = {Theme.pageBg, Theme.surface, Theme.raised, Theme.pageInk, Theme.pageMuted, Theme.accent, Theme.line};
        Theme.apply(false);
        for (int i = 0; i < dayColours.length; i++) {
            check(dayColours[i] != nightColours[i], "day and night differ at token " + i);
        }
        // The rail opacity setting changes only the alpha of the rail
        Theme.apply(false, 40);
        int low = Theme.railBg;
        Theme.apply(false, 100);
        int full = Theme.railBg;
        Theme.apply(false);
        eq(low & 0xFFFFFF, full & 0xFFFFFF);
        eq(0x66, low >>> 24);
        eq(0xFF, full >>> 24);
        eq(0xCC, Theme.railBg >>> 24);
        for (int o : Theme.OPACITY_CHOICES) {
            check(o >= 40 && o <= 100, "opacity choice " + o);
        }
    }

    private static double luminance(int argb) {
        double[] c = {(argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF};
        for (int i = 0; i < 3; i++) {
            double v = c[i] / 255.0;
            c[i] = v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
    }

    static double contrast(int fg, int bg) {
        double a = luminance(fg);
        double b = luminance(bg);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    static void contrast() {
        for (boolean night : new boolean[] {false, true}) {
            for (int opacity : new int[] {40, 80, 100}) {
                Theme.apply(night, opacity);
                int[][] pairs = Theme.textPairs();
                check(pairs.length >= 15, "pairs listed: " + pairs.length);
                for (int i = 0; i < pairs.length; i++) {
                    double ratio = contrast(pairs[i][0], pairs[i][1]);
                    check(ratio >= Theme.CONTRAST_MIN, (night ? "night" : "day") + " pair " + i + " fg " + Integer.toHexString(pairs[i][0])
                            + " on " + Integer.toHexString(pairs[i][1]) + " is only " + String.format("%.2f", ratio));
                }
            }
        }
        Theme.apply(false);
        // The test itself: a known low-contrast pair fails, black on white is 21:1
        check(contrast(0xFF777777, 0xFFFFFFFF) < Theme.CONTRAST_MIN + 0.1 && contrast(0xFF999999, 0xFFFFFFFF) < Theme.CONTRAST_MIN,
                "the maths flags light grey");
        check(Math.abs(contrast(0xFF000000, 0xFFFFFFFF) - 21) < 1e-6, "black on white is 21:1");
    }

    static void carNumbers() throws Exception {
        // S79: smaller than the S65 numbers (76 dp targets, 24 dp gaps, 32 and 24 text)
        eq(56, Theme.TOUCH_MIN_DP);
        eq(12, Theme.TARGET_GAP_DP);
        eq(22, Theme.TEXT_PRIMARY_SP);
        eq(16, Theme.TEXT_SECONDARY_SP);
        eq(26, Theme.TEXT_TITLE_SP);
        eq(32, Theme.ICON_LARGE_DP);
        eq(28, Theme.ICON_MID_DP);
        eq(20, Theme.ICON_SMALL_DP);
        eq(24, Theme.PAGE_PAD_DP);
        eq(96, Theme.CHOICE_MIN_WIDTH_DP);
        eq(120, Theme.LABEL_MAX_CHARS);
        eq(250L, Theme.FEEDBACK_MS);
        check(Theme.CONTRAST_MIN == 4.5, "contrast 4.5");
        check(Theme.RAIL_RADIUS_DP == 16, "control radius 16");
        check(Theme.BUTTON_HEIGHT_DP >= Theme.TOUCH_MIN_DP, "the rail's buttons are 76 dp");
        check(Theme.PAGE_TEXT_SP >= Theme.TEXT_PRIMARY_SP && Theme.PAGE_SMALL_SP >= Theme.TEXT_SECONDARY_SP, "page text sizes");
        // The Back button is the first view of the top row in Settings, and the Settings page is built from Ui (76 dp)
        String settings = read("src/com/zkerhub/link/app/SettingsActivity.java");
        check(settings.indexOf("\"‹ Back\"") > 0 && settings.indexOf("\"‹ Back\"") < settings.indexOf("Ui.title(this, \"Settings\")"),
                "Back comes first, at the top left");
        String ui = read("src/com/zkerhub/link/app/Ui.java");
        check(ui.contains("setMinHeight(dp(c, overlay ? Theme.TOUCH_MIN_DP : UiSize.touchDp(sizeIndex(c))))") && ui.contains("setMinWidth(dpk(c, Theme.CHOICE_MIN_WIDTH_DP))"),
                "every button is at least 48 dp high (56 for an overlay's, SS7) and 96 dp wide");
        check(ui.contains("Theme.TEXT_PRIMARY_SP") && ui.contains("Theme.TEXT_SECONDARY_SP"), "text at 22 and 16");
        String widgets = read("src/com/zkerhub/link/app/Widgets.java");
        check(widgets.contains("new ChoiceRow(context)")
                && read("src/com/zkerhub/link/app/ChoiceRow.java").contains("Ui.dpk(context, Theme.TARGET_GAP_DP)"),
                "options in a row are separated by the Theme gap");
        check(ui.contains("p.leftMargin = dpk(c, Theme.TARGET_GAP_DP)"), "the gap is the Theme 12 dp");
        // Stacked targets: the only top margin on any screen is the 24 dp one in Ui.below, and nothing else sets a margin
        check(ui.contains("p.topMargin = dpk(c, Theme.TARGET_GAP_DP)"), "targets stacked vertically are 24 dp apart");
        for (String f : new String[] {"SettingsActivity", "SpeedLimitActivity", "Widgets", "HudPage", "RailView"}) {
            String src = read("src/com/zkerhub/link/app/" + f + ".java");
            check(!src.contains("topMargin") && !src.contains("bottomMargin") && !src.contains("setMargins"), f + " sets its own margin");
        }
        check(read("src/com/zkerhub/link/app/RailLayout.java").contains("buttonH + dp(Theme.TARGET_GAP_DP)"),
                "the rail's buttons are a Theme gap apart");
        // Visible feedback: the press colour is set on DOWN, in the same frame, well inside the 0.25 s
        check(ui.contains("ACTION_DOWN") && ui.contains("pressed"), "a press shows at once");
        check(Theme.FEEDBACK_MS <= 250, "feedback within 0.25 s");
    }

    /** The text of one method or block: from the first marker to the next one (or the end). */
    private static String between(String src, String from, String to) {
        int a = src.indexOf(from);
        check(a >= 0, from + " is in the source");
        int b = src.indexOf(to, a + from.length());
        return b < 0 ? src.substring(a) : src.substring(a, b);
    }

    static void noFullWidthButtons() throws Exception {
        String ui = read("src/com/zkerhub/link/app/Ui.java");
        check(!between(ui, "static TextView button(", "static void enable(").contains("LayoutParams"), "Ui.button sets no width");
        // The Speed Limit page puts its buttons in wrapping rows, not one per line at the width of the page
        String page = read("src/com/zkerhub/link/app/SpeedLimitActivity.java");
        String helper = between(page, "private TextView button(", "private ChoiceRow buttons(");
        check(!helper.contains("Ui.below") && !helper.contains("MATCH_PARENT") && !helper.contains("-1"),
                "the page's button helper sets no full width: " + helper);
        check(helper.contains("ChoiceRow") || helper.contains("into.addView(b)"), "buttons go into a wrapping row");
        for (String f : new String[] {"Widgets", "HudPage", "SettingsActivity"}) {
            String src = read("src/com/zkerhub/link/app/" + f + ".java");
            check(!src.contains("MATCH_PARENT"), f + " names MATCH_PARENT");
        }
        String widgets = read("src/com/zkerhub/link/app/Widgets.java");
        check(!between(widgets, "LinearLayout choice(", "LinearLayout stepper(").contains("Ui.weighted"),
                "the choice buttons are not stretched to share the row");
        check(read("src/com/zkerhub/link/app/ChoiceRow.java").contains("extends ViewGroup"), "the choice row wraps to a next line");
    }

    static void noMidWordBreak() throws Exception {
        String ui = read("src/com/zkerhub/link/app/Ui.java");
        String button = between(ui, "static TextView button(", "static void enable(");
        check(button.contains("setSingleLine") || button.contains("setHyphenationFrequency"), "a button label is one line or has hyphenation off");
        if (!button.contains("setSingleLine")) {
            check(button.contains("setBreakStrategy"), "no hyphenation and a simple break strategy: lines break at spaces");
        }
        check(button.contains("Theme.BUTTON_PAD_DP"), "the padding of a button comes from Theme");
    }

    static void speedLimitScrolls() throws Exception {
        String page = read("src/com/zkerhub/link/app/SpeedLimitActivity.java");
        String build = between(page, "private void buildPage()", "private void buildCheckSwitch(");
        check(build.contains("new ScrollView(this)") && build.contains("setContentView(scroll)"), "the page root is a ScrollView");
        check(build.contains("setFitsSystemWindows(true)") || build.contains("setOnApplyWindowInsetsListener"),
                "the page keeps clear of the system bars");
    }

    /** Calls a static method of the rail's HUD button rules by name, so a missing class fails the case rather than the compile. */
    private static Object hudToggle(String method, boolean arg) throws Exception {
        return Class.forName("com.zkerhub.link.app.HudToggle").getDeclaredMethod(method, boolean.class).invoke(null, arg);
    }

    static void hudButtonFlips() throws Exception {
        eq(Boolean.FALSE, hudToggle("next", true));
        eq(Boolean.TRUE, hudToggle("next", false));
        String placer = read("src/com/zkerhub/link/app/RailPlacer.java");
        check(placer.contains("prefs.setHudOn(HudToggle.next(prefs.hudOn()))"), "the tap stores the flipped HUD switch");
        String view = read("src/com/zkerhub/link/app/RailView.java");
        check(view.contains("host.hudToggle()") && !view.contains("host.off()"), "the button calls the HUD toggle");
    }

    static void hudButtonKeepsDrive() throws Exception {
        String placer = read("src/com/zkerhub/link/app/RailPlacer.java");
        check(!placer.contains("onOff") && !placer.contains("stopDrive"), "the placer has no way to stop the drive");
        String service = read("src/com/zkerhub/link/app/DriveService.java");
        int at = service.indexOf("new RailPlacer(");
        int end = service.indexOf("view = new RailView", at);
        check(at > 0 && end > at, "the placer is built in the drive service");
        check(!service.substring(at, end).contains("stopDrive"), "the rail's callbacks do not stop the drive");
    }

    static void hudButtonLabel() throws Exception {
        eq("HUD on", hudToggle("label", true));
        eq("HUD off", hudToggle("label", false));
        check(read("src/com/zkerhub/link/app/RailView.java").contains("RailLayout.BTN_HUD, !state.hudOn, radius)"), "the button draws the switch's off state (slash and word, RL2)");
        String service = read("src/com/zkerhub/link/app/DriveService.java");
        check(service.contains("state.hudOn = prefs.hudOn();"), "every refresh reads the stored switch");
        int at = service.indexOf("private void onSettingsChanged()");
        check(at > 0 && service.indexOf("refresh();", at) > at && service.indexOf("refresh();", at) < service.indexOf("private void onTick()"),
                "a change in Settings refreshes the rail at once");
    }

    /** Calls a static method of the rail's chime button rules by name, so a missing class fails the case rather than the compile. */
    private static Object chimeToggle(String method, boolean arg) throws Exception {
        return Class.forName("com.zkerhub.link.app.ChimeToggle").getDeclaredMethod(method, boolean.class).invoke(null, arg);
    }

    static void chimeButtonFlips() throws Exception {
        eq(Boolean.FALSE, chimeToggle("next", true));
        eq(Boolean.TRUE, chimeToggle("next", false));
        String placer = read("src/com/zkerhub/link/app/RailPlacer.java");
        check(placer.contains("prefs.setChimeOn(ChimeToggle.next(prefs.chimeOn()))"), "the tap stores the flipped chime switch");
        String view = read("src/com/zkerhub/link/app/RailView.java");
        check(view.contains("host.chimeToggle()"), "the button calls the chime toggle");
    }

    static void chimeButtonLabel() throws Exception {
        eq("Chime on", chimeToggle("label", true));
        eq("Chime off", chimeToggle("label", false));
        check(read("src/com/zkerhub/link/app/RailView.java").contains("RailLayout.BTN_CHIME, !state.chimeOn, radius)"), "the button draws the switch's off state (slash and word, RL2)");
        String service = read("src/com/zkerhub/link/app/DriveService.java");
        check(service.contains("state.chimeOn = prefs.chimeOn();"), "every refresh reads the stored switch");
    }

    static void railHeightHasChimeButton() throws Exception {
        // The layout holds the HUD, chime, Visual and settings buttons, a button height and a Theme gap apart; the view takes its height from it
        RailLayout l = RailLayout.of(1f, true, true, Options.OSM);
        eq(RailLayout.BTN_SETTINGS + 1, l.button.length);
        for (int i = 1; i < l.button.length; i++) {
            near(Theme.TARGET_GAP_DP, l.button[i][1] - l.button[i - 1][3]);
        }
        String view = read("src/com/zkerhub/link/app/RailView.java");
        check(view.contains("RailPlace.bounds(style.progress(), motion.progress(), layout, turns.up, shownRow(), turns.row, sx, sy, moving)") && view.contains("RailPlace.rect(l, open, grow, anchorX, anchorY)") && read("src/com/zkerhub/link/app/RailPlace.java").contains("arcRect(l, sx, sy, turn.side()) : rect(l, p, turn.dir(), sx, sy)"), "the view's size is the layout's");
    }

    private static void near(double expected, double actual) {
        if (Math.abs(expected - actual) > 0.01) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }

    /** Every mix of sources the rail can show: which are shown, and which one the HUD takes. */
    private static final boolean[][] SHOWN = {{true, true}, {true, false}, {false, true}, {false, false}};
    private static final int[] HUD_SOURCES = {Options.NONE, Options.OSM, Options.CAR};
    private static final float[] DENSITIES = {1f, 2.25f};

    private interface Each {
        void at(RailLayout l, float density) throws Exception;
    }

    private static void eachLayout(Each each) throws Exception {
        for (float density : DENSITIES) {
            for (boolean[] shown : SHOWN) {
                for (int hud : HUD_SOURCES) {
                    each.at(RailLayout.of(density, shown[0], shown[1], hud), density);
                }
            }
        }
    }

    static void railOneAxis() throws Exception {
        eachLayout((l, density) -> {
            near(Theme.RAIL_WIDTH_DP * density / 2, l.axis);
            near(l.width / 2, l.axis);
            check(l.signs >= 1 && l.signs <= 3, "signs " + l.signs);
            for (int i = 0; i < l.signs; i++) {
                near(l.axis, l.signCx[i]);
            }
            near(l.axis, l.speedCx);
            for (float[] b : l.button) {
                near(l.axis, (b[0] + b[2]) / 2);
            }
            // The caption group (dot, name, HUD tag) is centred as a whole, whatever the widths
            float[] at = new float[3];
            for (float[] w : new float[][] {{30, 0}, {30, 24}, {80, 24}, {5, 60}}) {
                RailLayout.captionLefts(l.axis, 8 * density, 4 * density, w[0] * density, w[1] * density, at);
                float right = w[1] > 0 ? at[2] + w[1] * density : at[1] + w[0] * density;
                near(l.axis, (at[0] + right) / 2);
                near(at[0] + 12 * density, at[1]);
            }
        });
    }

    static void railEqualButtons() throws Exception {
        eachLayout((l, density) -> {
            float w = l.button[0][2] - l.button[0][0];
            float h = l.button[0][3] - l.button[0][1];
            near(Theme.RAIL_BUTTON_SHARE * l.width, w);
            near(RailLayout.buttonHeight(density, 1), h);
            check(h >= Theme.TOUCH_MIN_DP * density - 1e-3 && h <= Theme.BUTTON_HEIGHT_DP * Theme.RAIL_BUTTON_HEIGHT_SHARE * density + 1e-3, "shorter than before, never below the touch minimum");
            for (int i = 1; i < l.button.length; i++) {
                near(w, l.button[i][2] - l.button[i][0]);
                near(h, l.button[i][3] - l.button[i][1]);
                near(Theme.TARGET_GAP_DP * density, l.button[i][1] - l.button[i - 1][3]);
            }
            check(l.button[0][0] > 0 && l.button[0][2] < l.width, "the buttons are inside the rail");
        });
    }

    static void railHitTest() throws Exception {
        int[] want = {RailLayout.HUD, RailLayout.CHIME, RailLayout.VISUAL, RailLayout.SETTINGS};
        eachLayout((l, density) -> {
            eq(want.length, l.button.length);
            for (int i = 0; i < l.button.length; i++) {
                float[] b = l.button[i];
                eq(want[i], l.hit((b[0] + b[2]) / 2, (b[1] + b[3]) / 2));
                eq(want[i], l.hit(b[0] + 1, b[1] + 1));
                eq(want[i], l.hit(b[2] - 1, b[3] - 1));
                eq(RailLayout.NONE, l.hit(b[0] - 1, (b[1] + b[3]) / 2));
                eq(RailLayout.NONE, l.hit(b[2] + 1, (b[1] + b[3]) / 2));
            }
            eq(RailLayout.NONE, l.hit(l.axis, (l.button[0][3] + l.button[1][1]) / 2));
            eq(RailLayout.NONE, l.hit(l.axis, l.signCy[0]));
            eq(RailLayout.NONE, l.hit(l.axis, l.height + l.chevronH + 1));
        });
    }

    static void railContentHeight() throws Exception {
        eachLayout((l, density) -> {
            float pad = Theme.RAIL_PAD_DP * density;
            float gap = Theme.GAP_DP * density;
            // quick-hub O5: the four buttons and the Quick tile's own row, each with the gap before it
            float expect = pad * 2 + l.band + (l.button.length + 1) * RailLayout.buttonHeight(density, 1) + l.button.length * Theme.TARGET_GAP_DP * density
                    + gap + (Theme.SPEED_LINE_DP + Theme.SPEED_NOTE_LINE_DP) * density;
            for (int i = 0; i < l.signs; i++) {
                float box = Theme.SIGN_DP * density * (l.full[i] ? 1 : Theme.RAIL_SMALL_SIGN);
                near(box, l.signBox[i]);
                // The main sign's block runs from the pad to the list's top, which is below its largest ring, glow and shake
                float e = RailLayout.signExtent(box, l.axis);
                float block = i == 0 ? Math.max(pad, e - box / 2) + box / 2 + e - pad : box;
                expect += block + gap + (l.kind[i] == RailLayout.STANDALONE ? 0 : (Theme.CAPTION_GAP_DP + Theme.CAPTION_HEIGHT_DP) * density);
            }
            near(expect, l.height);
            // Nothing is drawn below the content, and the signs are stacked in order without overlap
            check(l.quick[3] + pad <= l.height + 0.01f, "the last button, the Quick tile, fits");
            for (int i = 1; i < l.signs; i++) {
                check(l.signCy[i] - l.signBox[i] / 2 >= l.signCy[i - 1] + l.signBox[i - 1] / 2, "sign " + i + " below sign " + (i - 1));
            }
            // Exactly one sign is full size
            int full = 0;
            for (int i = 0; i < l.signs; i++) {
                full += l.full[i] ? 1 : 0;
            }
            eq(1, full);
        });
        // A source the HUD takes keeps its place and gets the tag; one that is not shown gives a captionless sign of its own
        RailLayout both = RailLayout.of(1f, true, true, Options.CAR);
        eq(2, both.signs);
        check(both.full[0] && !both.full[1] && both.kind[0] == RailLayout.CAR && both.kind[1] == RailLayout.OSM,
                "the car sign is the full one, and first (S96 C1)");
        RailLayout hiddenHud = RailLayout.of(1f, true, false, Options.CAR);
        eq(2, hiddenHud.signs);
        eq(RailLayout.STANDALONE, hiddenHud.kind[0]);
        check(hiddenHud.full[0] && !hiddenHud.full[1], "the warning sign leads when the HUD source has no sign");
    }

    static void railColours() {
        for (boolean night : new boolean[] {false, true}) {
            Theme.apply(night);
            boolean found = false;
            for (int[] pair : Theme.textPairs()) {
                found |= pair[0] == Theme.warnInk;
            }
            check(found, "the off line's colour is among the checked pairs, night=" + night);
        }
        Theme.apply(false);
    }

    private static double[] findDefaultRoad(OsmLimits l) {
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

    static void defaultMarkOff() throws Exception {
        double[] at = findDefaultRoad(real());
        for (boolean show : new boolean[] {true, false}) {
            DriveController c = new DriveController(real(), new Clock(), Settings.defaults().toBuilder().signBadge(show).build(), new Chimes());
            c.start();
            c.onFix(new CarInputs.Fix(at[0], at[1], 5, 30 / 3.6, Double.NaN));
            RailState s = c.state();
            eq("50", s.hudText);
            eq(show, s.hudDefault);
            eq(show, s.osmDefault);
            eq(show, s.sign().isDefault);
            eq(show, s.hudSign().isDefault);
            // The badge sits on the ring (7 Dec list a), so the number is never lifted: it stays on the sign's centre
            String draw = new SourcePins(probeDir).body("SignRenderer", "void draw(Canvas c, float cx, float cy, float d, float reach, SignState s, float opacity)", 2);
            check(draw.contains("floatlift=numberLift(dd,false);"), "the number is never lifted, show=" + show);
            check(draw.contains("rollRow(rollSlot,dd,s.roll.from,s.text,false)"), "the roll leaves no room for a mark, show=" + show);
            check(SignRenderer.hasMark(s.sign()) == show, "the mark is drawn only when shown, show=" + show);
        }
    }

    static void defaultMarkKey() throws Exception {
        check(!Settings.defaults().signBadge, "off by default (7 Dec list a, Q1)");
        check(!SettingsCodec.settings(new HashMap<String, Object>()).signBadge, "an empty store gives off");
        Map<String, Object> stored = new HashMap<>();
        stored.put(SettingsCodec.SIGN_BADGE, true);
        check(SettingsCodec.settings(stored).signBadge, "a stored on is read");
        stored.put(SettingsCodec.SIGN_BADGE, "yes");
        check(!SettingsCodec.settings(stored).signBadge, "a wrong type gives the default");
        Settings on = Settings.defaults().toBuilder().signBadge(true).build();
        eq(Boolean.TRUE, SettingsCodec.encode(on).get(SettingsCodec.SIGN_BADGE));
        check(SettingsCodec.settings(SettingsCodec.encode(on)).signBadge, "round-trips");
        check(new HashSet<>(java.util.Arrays.asList(SettingsCodec.RESET_KEYS)).contains(SettingsCodec.SIGN_BADGE), "Reset puts it back");
        // The old key is never read and Reset does not write it (W1)
        Map<String, Object> old = new HashMap<>();
        old.put("s_default_mark", true);
        check(!SettingsCodec.settings(old).signBadge, "a stored old key is ignored");
        check(!new HashSet<>(java.util.Arrays.asList(SettingsCodec.RESET_KEYS)).contains("s_default_mark"), "Reset does not name the old key");
        String page = read("src/com/zkerhub/link/app/SettingsActivity.java");
        String sources = between(page, "private void sources()", "private void speed()");
        check(sources.contains("widgets.toggle(\"Show d / e badge on the sign\", \"d: guessed default 50 · e: a limit you corrected\", SettingsCodec.SIGN_BADGE"), "the Sources page has the row");
    }

    private static String read(String relative) throws Exception {
        return new String(Files.readAllBytes(probeDir.resolve(relative)), StandardCharsets.UTF_8);
    }

    private static int colour(String xml, String name) {
        Matcher m = Pattern.compile("<color name=\"" + name + "\">#([0-9A-Fa-f]{6})</color>").matcher(xml);
        check(m.find(), "colour " + name + " in resources");
        return 0xFF000000 | Integer.parseInt(m.group(1), 16);
    }

    static void brandResources() throws Exception {
        String day = read("res/values/colors.xml");
        String night = read("res/values-night/colors.xml");
        for (boolean isNight : new boolean[] {false, true}) {
            String xml = isNight ? night : day;
            Theme.apply(isNight);
            eq(Theme.pageBg, colour(xml, "zker_canvas"));
            eq(Theme.surface, colour(xml, "zker_surface"));
            eq(Theme.raised, colour(xml, "zker_raised"));
            eq(Theme.pageInk, colour(xml, "zker_ink"));
            eq(Theme.pageMuted, colour(xml, "zker_muted"));
            eq(Theme.line, colour(xml, "zker_line"));
            eq(Theme.accent, colour(xml, "zker_accent"));
            check(xml.contains("<bool name=\"zker_light_bars\">" + !isNight + "</bool>"), "light bars flag, night=" + isNight);
        }
        Theme.apply(false);
        // The brand values themselves (researcher-68)
        eq(0xFFF2F0EC, Theme.pageBg);
        eq(0xFF076F97, Theme.accent);
        Theme.apply(true);
        eq(0xFF0E1417, Theme.pageBg);
        eq(0xFF53C7E4, Theme.accent);
        Theme.apply(false);
        // No Material default theme is named by the manifest: the app theme sets the status bar, navigation bar and controls
        String manifest = read("AndroidManifest.xml").replaceAll("(?s)<!--.*?-->", " ");
        check(manifest.contains("android:theme=\"@style/ZkerTheme\""), "the application uses ZkerTheme");
        check(!manifest.contains("android:style/Theme"), "no framework theme named in the manifest");
        String styles = read("res/values/styles.xml");
        for (String item : new String[] {"colorAccent", "colorButtonNormal", "colorControlActivated", "statusBarColor", "navigationBarColor",
            "windowBackground", "windowLightStatusBar", "windowLightNavigationBar", "textColorPrimary"}) {
            check(styles.contains("android:" + item), "the theme sets " + item);
        }
        // The Car readings screen takes the same app theme, so its bars follow the car like every screen (one look, D1, S152): pinned in OneLookTests.theme
        check(manifest.contains("android:name=\"com.zkerhub.link.readings.MainActivity\" android:theme=\"@style/ZkerTheme\""), "Car readings uses ZkerTheme");
        // The Java side paints the bars for the Always dark and Always light settings, in the one window class
        String rail = read("src/com/zkerhub/link/app/RailWindow.java");
        check(rail.contains("setStatusBarColor(Theme.pageBg)") && rail.contains("setNavigationBarColor(Theme.pageBg)"), "bars in canvas");
        for (String screen : new String[] {"SettingsActivity", "SpeedLimitActivity"}) {
            check(read("src/com/zkerhub/link/app/" + screen + ".java").contains("RailWindow.paintBars(this)"), screen + " paints the bars");
        }
        // S89: the bars follow a live night switch through the window controller, not only the old visibility flags
        check(rail.contains("setSystemBarsAppearance(Theme.barsAppearance(Theme.night), Theme.BARS_LIGHT_APPEARANCE)"), "paintBars sets the bar appearance");
        eq(24, Theme.BARS_LIGHT_APPEARANCE);
        eq(24, Theme.barsAppearance(false));
        eq(0, Theme.barsAppearance(true));
        String settings = read("src/com/zkerhub/link/app/SettingsActivity.java");
        String main = read("src/com/zkerhub/link/app/SpeedLimitActivity.java");
        // S89a: a day or night change makes the screen again (recreate); the new instance applies the Theme and build() paints the bars first
        check(settings.contains("sizeRecreating |= prefs.uiSize() != sizeNow;\n            if (again.once(wantNight(options()), night, prefs.uiSize(), sizeNow)) {\n                recreate();")
                && between(settings, "protected void onCreate(Bundle saved)", "private Options options()").contains("applyTheme();")
                && settings.contains("private void build() {\n        RailWindow.paintBars(this);"), "Settings theme change reaches paintBars");
        check(main.contains("applyTheme();\n                    buildPage();") && main.contains("RailWindow.paintBars(this)"), "main theme change reaches paintBars");
        // No default Material widget with its own colour is created in the app screens
        for (String f : new String[] {"SettingsActivity", "SpeedLimitActivity", "Widgets", "HudPage", "Ui"}) {
            String src = read("src/com/zkerhub/link/app/" + f + ".java");
            check(!src.contains("new Button(") && !src.contains("new CheckBox(") && !src.contains("new Switch("), f + " has a default widget");
        }
    }

    static void labelLength() throws Exception {
        Pattern literal = Pattern.compile("\"((?:[^\"\\\\\\n]|\\\\.)*)\"");
        for (String f : new String[] {"SettingsActivity", "SpeedLimitActivity", "Widgets", "HudPage", "Ui", "RailView", "SignRestRows"}) {
            String src = read("src/com/zkerhub/link/app/" + f + ".java");
            Matcher m = literal.matcher(src);
            while (m.find()) {
                check(m.group(1).length() <= Theme.LABEL_MAX_CHARS, f + " has a string of " + m.group(1).length() + " characters: "
                        + m.group(1));
            }
        }
        // Concatenated texts: each line's pieces are separate literals, so check the joined text of a statement too
        for (String f : new String[] {"SettingsActivity", "SpeedLimitActivity", "Widgets", "HudPage", "Ui", "RailView", "SignRestRows"}) {
            String src = read("src/com/zkerhub/link/app/" + f + ".java");
            Matcher joined = Pattern.compile("(\"(?:[^\"\\\\\\n]|\\\\.)*\"(?:\\s*\\+\\s*\"(?:[^\"\\\\\\n]|\\\\.)*\")+)").matcher(src);
            while (joined.find()) {
                int len = 0;
                Matcher part = literal.matcher(joined.group(1));
                while (part.find()) {
                    len += part.group(1).length();
                }
                check(len <= Theme.LABEL_MAX_CHARS, "joined text of " + len + " characters in " + f);
            }
        }
        eq("short", Ui.label("short"));
        StringBuilder long130 = new StringBuilder();
        for (int i = 0; i < 130; i++) {
            long130.append('x');
        }
        eq(Theme.LABEL_MAX_CHARS, Ui.label(long130.toString()).length());
    }

    static void manifest() throws Exception {
        String m = read("AndroidManifest.xml").replaceAll("(?s)<!--.*?-->", " ");
        Matcher a = Pattern.compile("<activity android:name=\"com.zkerhub.link.app.SettingsActivity\"([^>]*)/>").matcher(m);
        check(a.find(), "Settings is declared as a self-closing activity (no intent filter)");
        String attrs = a.group(1);
        check(attrs.contains("android:exported=\"false\""), "private");
        check(attrs.contains("android:launchMode=\"singleTop\""), "one instance when opened twice");
        check(attrs.contains("uiMode"), "a day or night change does not recreate it");
        eq(1, m.split("android.intent.category.LAUNCHER", -1).length - 1);
        eq(0x10000000, Theme.INTENT_NEW_TASK);
        eq(0x20000000, Theme.INTENT_SINGLE_TOP);
    }
}
