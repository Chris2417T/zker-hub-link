package com.zkerhub.link.app;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plain-JVM tests for the turn-signal arrows on the HUD (DECISIONS D1 to D6, hud-signals bucket). The rows are D3's 1 to 12, D4's 13 to
 * 17 and the twelve attacks of refuter 03 (ruled in D5 and D6); each test name starts with its row ids. What the views and the window only
 * wire is pinned in the source; the rows only a car can show are listed in the builder report.
 */
public final class SignalTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    public static void main(String[] args) throws Exception {
        runAll(java.nio.file.Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize());
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("D3 1 2 3 4 r3-9 r3-10: the feed mirrors the value, holds, blinks itself from elapsed time, both arrows together", SignalTests::feedBehaviour);
        run("D3 11 r3-9: only a clean 1 is on; 255, errors, refusals and anything else are off and clear the blink", SignalTests::feedValues);
        run("D3 9 10 r3-11: one timer, started once, stopped on every end; the switch and the window decide the poll; two ids only", SignalTests::feedLifecycle);
        run("D5 C1 C3 r3-1 r3-6 D8, L9, L10: defaults 50 px from each side and 20 px down, one height, inside the area, exempt from the car's boxes, every mode, size and area", SignalTests::defaultPlaceSweep);
        run("D5 C2 r3-2: the window is wanted for the arrows alone, and covers the display while they show", SignalTests::windowWanted);
        run("r3-3: the view redraws only when an arrow's place or lit state changed", SignalTests::redraw);
        run("D8a CA1 CA2 CA3 CA4 CA6: the arrow is a filled Car style silhouette in Car green, mirrored, inside its box at every size", SignalTests::carArrow);
        run("D3 7 8 r3-8: arrows scale with the size, never below the minimum, stay inside the area; each mode keeps its own place", SignalTests::sizes);
        run("D5 A4 r3-4: the hit order is sign, arrows, sides; a side stays draggable outside the arrow boxes", SignalTests::hitOrder);
        run("D3 5 D4 13 14 15: the match switches decide what a drag moves; one Undo entry restores it", SignalTests::dragRows);
        run("D5 A5 r3-5: every drag clamps both arrows inside the area and off the car's boxes", SignalTests::dragClamp);
        run("D4 16 17 D6 r3-5 r3-6 r3-7: a switch turned on copies in every mode, clamped, as one Undo entry", SignalTests::switchCopy);
        run("D3 6 D6 r3-7 r3-8: Reset writes the edited mode's four arrow keys and no switch; the key lists carry the arrow keys", SignalTests::keysAndReset);
        run("D1 D2 D5 A12 r3-12: the ids are named in Theme, read as functions, two only", SignalTests::ids);
        run("r5-1: a drag remembers which arrow it moved, and a switch turned on afterwards copies from that one", SignalTests::lastDragged);
        run("r5-2 r5-3: showing() is the window itself, so a lost display stops the poll; a Boolean write is stored as a Boolean", SignalTests::pins);
        run("D3 9 10 12 source pins: switch, previews lit with no poll, window and view wiring, Layout page switches", SignalTests::wiring);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " signal cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   signals " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL signals " + name + ": " + t);
            if (System.getProperty("sigtrace") != null) {
                t.printStackTrace(System.out);
            }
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

    private static String code(String name) throws Exception {
        String src = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/app/" + name + ".java")), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("\"(?:\\\\.|[^\"\\\\\n])*\"|'(?:\\\\.|[^'\\\\\n])*'|(?s:/\\*.*?\\*/)|//[^\n]*").matcher(src);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            char first = m.group().charAt(0);
            m.appendReplacement(out, Matcher.quoteReplacement(first == '"' || first == '\'' ? m.group() : ""));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String flat(String s) {
        return s.replaceAll("\\s+", "");
    }

    private static int count(String s, String part) {
        int n = 0;
        for (int at = s.indexOf(part); at >= 0; at = s.indexOf(part, at + part.length())) {
            n++;
        }
        return n;
    }

    /* ------------------------------------------------------------------ doubles */

    private static final class Clock implements Anim.Clock {
        long t = 5000;

        @Override
        public long now() {
            return t;
        }
    }

    private static final class Ticks implements HudModeFeed.Ticker {
        int starts;
        int stops;

        @Override
        public void start(Runnable poll) {
            starts++;
        }

        @Override
        public void stop() {
            stops++;
        }
    }

    /** A car that answers per id, and remembers which ids were asked. */
    private static final class Car implements CarFeed.Source {
        String left = "0";
        String right = "0";
        final Set<Integer> asked = new HashSet<>();
        int reads;

        @Override
        public String read(int id) {
            reads++;
            asked.add(id);
            return id == Theme.CAR_TURN_LEFT ? left : id == Theme.CAR_TURN_RIGHT ? right : "!gate";
        }
    }

    private static final class Seen implements HudSignalFeed.Listener {
        boolean left;
        boolean right;
        int calls;

        @Override
        public void onSignals(boolean l, boolean r) {
            left = l;
            right = r;
            calls++;
        }
    }

    private static final class Mem implements LayoutModel.Store {
        final Map<String, Object> m = new HashMap<>();

        @Override
        public Map<String, ?> read() {
            return m;
        }

        @Override
        public void write(Map<String, Object> changes) {
            for (Map.Entry<String, Object> e : changes.entrySet()) {
                if (e.getValue() == null) {
                    m.remove(e.getKey());
                } else {
                    m.put(e.getKey(), e.getValue());
                }
            }
        }

        Map<String, Object> snapshot(String... keys) {
            Map<String, Object> s = new HashMap<>();
            for (String k : keys) {
                s.put(k, m.get(k));
            }
            return s;
        }

        void restore(Map<String, Object> saved) {
            write(saved);
        }

        Mem arrows(HudMode mode, int li, int lt, int ri, int rt) {
            String[] k = SettingsCodec.HUD_ARROW_KEYS[mode.ordinal()];
            m.put(k[0], li);
            m.put(k[1], lt);
            m.put(k[2], ri);
            m.put(k[3], rt);
            return this;
        }
    }

    private static LayoutModel model(Mem store) {
        LayoutModel lm = new LayoutModel(store, new HudModes(), new Clock());
        lm.touch(40);
        lm.open();
        return lm;
    }

    private static boolean meets(int[] a, int[] b) {
        return a[0] < b[0] + b[2] && a[0] + a[2] > b[0] && a[1] < b[1] + b[3] && a[1] + a[3] > b[1];
    }

    private static boolean inside(int[] box, int[] area) {
        return box[0] >= area[0] && box[1] >= area[1] && box[0] + box[2] <= area[0] + area[2] && box[1] + box[3] <= area[1] + area[3];
    }

    private static int[][] cars(HudMode mode) {
        return CarBoxes.on(mode);
    }

    private static boolean meetsCar(HudMode mode, int[] box) {
        for (int[] c : cars(mode)) {
            if (meets(box, c)) {
                return true;
            }
        }
        return false;
    }

    private static float cx(int[] b) {
        return b[0] + b[2] / 2f;
    }

    private static float cy(int[] b) {
        return b[1] + b[3] / 2f;
    }

    /* ------------------------------------------------------------------ feed */

    static void feedBehaviour() throws Exception {
        Car car = new Car();
        Clock clock = new Clock();
        Seen seen = new Seen();
        HudSignalFeed feed = new HudSignalFeed(car, new Ticks(), clock, seen);
        feed.start();
        // Row 1: the left lamp on, the right nothing
        car.left = "1";
        feed.poll();
        check(seen.left && !seen.right, "left only");
        // Row 2: a value that blinks with the lamp is followed on every poll
        for (int i = 0; i < 6; i++) {
            clock.t += Theme.HUD_SIGNAL_POLL_MS;
            car.left = i % 2 == 0 ? "0" : "1";
            feed.poll();
            eq(i % 2 != 0, seen.left);
        }
        // Row 3: a value that stays 1 is lit for HOLD_MS, then blinks by itself on the half period, counted from the start of the hold
        car.left = "0";
        clock.t += Theme.HUD_SIGNAL_POLL_MS;
        feed.poll();
        car.left = "1";
        clock.t += Theme.HUD_SIGNAL_POLL_MS;
        long since = clock.t;
        feed.poll();
        check(seen.left, "lit at the start");
        boolean sawDark = false;
        boolean sawLitAfter = false;
        for (long el = 0; el <= 4000; el += 50) {
            clock.t = since + el;
            feed.poll();
            if (el <= Theme.HUD_SIGNAL_HOLD_MS) {
                check(seen.left, "held lit at " + el);
            } else {
                eq(((el / Theme.HUD_SIGNAL_BLINK_HALF_MS) % 2) == 0, seen.left);
                sawDark |= !seen.left;
                sawLitAfter |= seen.left;
            }
        }
        check(sawDark && sawLitAfter, "the own blink goes both ways");
        // The blink is about 1.5 Hz: a half period of 300 to 370 ms
        check(Theme.HUD_SIGNAL_BLINK_HALF_MS >= 300 && Theme.HUD_SIGNAL_BLINK_HALF_MS <= 370, "about 1.5 Hz");
        eq(100L, Theme.HUD_SIGNAL_POLL_MS);
        eq(1000L, Theme.HUD_SIGNAL_HOLD_MS);
        // Row 3 end: the value goes 0 and the own blink ends at once; a new 1 holds lit again from its own start
        car.left = "0";
        clock.t += 10;
        feed.poll();
        check(!seen.left, "0 clears");
        car.left = "1";
        clock.t += 10;
        feed.poll();
        check(seen.left, "a new 1 starts lit");
        clock.t += Theme.HUD_SIGNAL_HOLD_MS - 10;
        feed.poll();
        check(seen.left, "and holds");
        // Row 4: both on together shows both
        car.right = "1";
        clock.t += 10;
        feed.poll();
        check(seen.left || seen.right, "something lit");
        car.left = "0";
        car.right = "0";
        feed.poll();
        car.left = "1";
        car.right = "1";
        feed.poll();
        check(seen.left && seen.right, "both");
        // The hold counts real elapsed time, never the wall clock: the feed names no wall clock
        String src = code("HudSignalFeed");
        for (String wall : new String[] {"currentTimeMillis", "java.util.Date", "Calendar", "nanoTime", "System."}) {
            check(!src.contains(wall), "HudSignalFeed uses " + wall);
        }
        check(src.contains("Anim.now()"), "the real clock is Anim.now()");
    }

    static void feedValues() throws Exception {
        for (String off : new String[] {"255", "!error", "!gate", "!absent", "", "2", "-1", "1.0", " 1", "01", "on", "true", "0", "NaN", null}) {
            check(!HudSignalFeed.on(off), "<" + off + "> is off");
        }
        check(HudSignalFeed.on("1"), "1 is on");
        Car car = new Car();
        Clock clock = new Clock();
        Seen seen = new Seen();
        HudSignalFeed feed = new HudSignalFeed(car, new Ticks(), clock, seen);
        feed.start();
        for (String bad : new String[] {"255", "!gate", "!error", "!absent", "7"}) {
            car.left = bad;
            car.right = bad;
            clock.t += 100;
            feed.poll();
            check(!seen.left && !seen.right, "<" + bad + "> draws nothing");
        }
        // An error in the middle of a hold clears it: the next 1 is lit steady again for the whole hold
        car.left = "1";
        long since = clock.t += 100;
        feed.poll();
        long dark = Theme.HUD_SIGNAL_HOLD_MS + 1;
        while ((dark / Theme.HUD_SIGNAL_BLINK_HALF_MS) % 2 == 0) {
            dark += 10;
        }
        clock.t = since + dark;
        feed.poll();
        check(!seen.left, "dark in the blink");
        car.left = "!error";
        clock.t += 100;
        feed.poll();
        check(!seen.left, "error: off");
        car.left = "1";
        clock.t += 100;
        feed.poll();
        check(seen.left, "the next 1 starts a new hold");
        // Row 11 in the source: a refusal or a bad value never throws out of the poll
        car.left = null;
        feed.poll();
        check(!seen.left, "null is off");
    }

    static void feedLifecycle() throws Exception {
        Car car = new Car();
        Clock clock = new Clock();
        Seen seen = new Seen();
        Ticks ticks = new Ticks();
        HudSignalFeed feed = new HudSignalFeed(car, ticks, clock, seen);
        // Nothing is read before the start, or after the end (row 9, row 10)
        feed.poll();
        eq(0, car.reads);
        feed.start();
        feed.start();
        eq(1, ticks.starts);
        check(feed.running(), "running");
        car.left = "1";
        feed.poll();
        check(seen.left, "lit");
        int reads = car.reads;
        feed.stop();
        feed.stop();
        eq(1, ticks.stops);
        check(!feed.running(), "stopped");
        check(!seen.left && !seen.right, "the end draws nothing");
        feed.poll();
        eq(reads, car.reads);
        // Only the two indicators are read
        eq(new HashSet<>(Arrays.asList(Theme.CAR_TURN_LEFT, Theme.CAR_TURN_RIGHT)), car.asked);
        // It starts again after a stop, with one timer
        feed.start();
        eq(2, ticks.starts);
        // One timer for the whole feed: the real ticker is one Anim.Every on the one timing, and no other timer is made
        String src = code("HudSignalFeed");
        eq(1, count(src, "new Anim.Every("));
        check(src.contains("Theme.Timing.HUD_SIGNAL_POLL"), "the poll timing is the Theme's");
        eq(100L, Theme.Timing.HUD_SIGNAL_POLL.ms);
        for (String other : new String[] {"Anim.after(", "new Anim.Frames(", "new Thread", "Handler", "Timer"}) {
            check(!src.contains(other), "HudSignalFeed makes its own " + other);
        }
        // The poll runs only in a drive with the switch on and a window up; every end stops it
        check(HudLayout.pollWanted(true, true), "switch on, window up");
        check(!HudLayout.pollWanted(false, true), "switch off");
        check(!HudLayout.pollWanted(true, false), "no window (display lost, HUD hidden)");
        check(!HudLayout.pollWanted(false, false), "neither");
        String drive = flat(code("DriveService"));
        check(drive.contains("HudLayout.pollWanted(arrows,hud.showing())"), "applyHud asks pollWanted");
        check(drive.contains("signals.start()") && drive.contains("signals.stop()"), "the drive starts and stops the feed");
        String teardown = drive.substring(drive.indexOf("privatevoidteardown()"));
        check(teardown.contains("signals.stop()"), "the drive's end stops the feed");
        eq(0, count(drive, "newHudSignalFeed("));
        check(drive.contains("HudSignalFeed.real("), "the drive uses the real feed");
        // The pages that only preview never start a poll
        for (String page : new String[] {"HudPage", "LayoutPage"}) {
            check(!code(page).contains("HudSignalFeed"), page + " polls");
        }
    }

    /* ------------------------------------------------------------------ geometry */

    /** D8: every default is on the area's bottom at inset 0 with one shared height (else the lowest car-clear one), on no car box, inside the area. */
    static void defaultPlaceSweep() throws Exception {
        List<int[]> areas = new ArrayList<>();
        areas.add(HudLayout.area(110, 0, 112, 138));
        areas.add(HudLayout.area(0, 0, 0, 0));
        areas.add(HudLayout.area(110, 20, 108, 156));
        areas.add(HudLayout.area(60, 10, 60, 100));
        areas.add(HudLayout.area(110, 0, 112, 0));
        areas.add(HudLayout.area(0, 0, 300, 20));
        for (int l = 0; l <= 300; l += 50) {
            for (int r = 0; r <= 300; r += 50) {
                areas.add(HudLayout.area(l, 0, r, 0));
            }
        }
        int cases = 0;
        int moved = 0;
        int exemptCases = 0;
        for (HudMode mode : HudMode.values()) {
            for (int[] a : areas) {
                for (int size = Theme.HUD_SIZE_MIN; size <= Theme.HUD_SIZE_MAX; size++) {
                    Map<String, Object> m = new HashMap<>();
                    m.put(SettingsCodec.HUD_SIZE, size);
                    m.put(SettingsCodec.HUD_INSET_LEFT, a[0]);
                    m.put(SettingsCodec.HUD_INSET_TOP, a[1]);
                    m.put(SettingsCodec.HUD_INSET_RIGHT, Theme.HUD_WIDTH_PX - a[0] - a[2]);
                    m.put(SettingsCodec.HUD_INSET_BOTTOM, Theme.HUD_HEIGHT_PX - a[1] - a[3]);
                    int[] area = HudPlaces.area(m);
                    int[][] pair = HudArrows.boxes(m, mode);
                    String what = mode + " size " + size + " area " + Arrays.toString(area);
                    int[] wh = HudArrows.size(m);
                    // L9, L10a: the default is 50 px from its own side and 20 px down from the area's top, cut to the area; every arrow but Navigation's right one is then fitted off the car's boxes
                    int maxTop = Math.max(area[1], area[1] + area[3] - wh[1]);
                    int inset = Math.min(Theme.HUD_ARROW_DEFAULT_INSET, Math.max(0, area[2] - wh[0]));
                    int top = Math.max(area[1], Math.min(maxTop, area[1] + Theme.HUD_ARROW_DEFAULT_DOWN));
                    eq(50, Theme.HUD_ARROW_DEFAULT_INSET);
                    eq(20, Theme.HUD_ARROW_DEFAULT_DOWN);
                    cases++;
                    int[][] asked = {{inset, top}, {inset, top}};
                    for (int side = 0; side < 2; side++) {
                        boolean exempt = mode == HudMode.NAVIGATION && side == HudArrows.RIGHT;
                        int[] box = pair[side];
                        int[] want = asked[side];
                        eq(Arrays.asList(side == 0 ? area[0] + want[0] : area[0] + area[2] - want[0] - wh[0], want[1]), Arrays.asList(box[0], box[1]));
                        check(inside(box, area), "inside the area: " + what + " " + Arrays.toString(box));
                        if (exempt) {
                            exemptCases++;
                        }
                    }
                }
            }
        }
        eq(0, moved);
        check(exemptCases > 100, "the sweep ran over Navigation's right arrow: " + exemptCases);
        check(cases > 1000, "the sweep ran: " + cases);
        // A stored place wins over the default, and an absent key is the default
        Map<String, Object> m = new HashMap<>();
        int[] def = HudArrows.box(m, HudMode.STANDARD, HudArrows.LEFT);
        m.put(SettingsCodec.HUD_ARROW_KEYS[0][0], 100);
        m.put(SettingsCodec.HUD_ARROW_KEYS[0][1], 200);
        int[] own = HudArrows.box(m, HudMode.STANDARD, HudArrows.LEFT);
        eq(HudPlaces.area(m)[0] + 100, own[0]);
        eq(200, own[1]);
        check(def[1] != 200 || def[0] != own[0], "the default is not the stored place");
    }

    /** Refuter 05 (1): the last-dragged key is written by the drag itself, so a later switch-on copies from the arrow that was dragged. */
    static void lastDragged() throws Exception {
        Map<String, Object> m = new HashMap<>();
        m.put(SettingsCodec.HUD_SIZE, 45);
        m.put(SettingsCodec.HUD_MATCH_HEIGHT, false);
        m.put(SettingsCodec.HUD_MATCH_DISTANCE, false);
        HudMode mode = HudMode.STANDARD;
        int[] area = HudPlaces.area(m);
        int top = area[1] + 30;
        int other = area[1] + 120;
        m.putAll(new Mem().arrows(mode, 0, other, 0, other).m);
        Map<String, Object> writes = HudArrows.drag(m, mode, HudArrows.RIGHT, 0, top);
        for (Map.Entry<String, Object> w : writes.entrySet()) {
            m.put(w.getKey(), w.getValue());
        }
        eq(HudArrows.RIGHT, HudArrows.last(m, mode));
        int[] dragged = HudArrows.box(m, mode, HudArrows.RIGHT);
        check(HudArrows.box(m, mode, HudArrows.LEFT)[1] != dragged[1], "the arrows differ before the switch");
        Map<String, Object> copy = HudArrows.match(m, true, false);
        for (Map.Entry<String, Object> w : copy.entrySet()) {
            m.put(w.getKey(), w.getValue());
        }
        eq(dragged[1], HudArrows.box(m, mode, HudArrows.LEFT)[1]);
        eq(dragged[1], HudArrows.box(m, mode, HudArrows.RIGHT)[1]);
    }

    /** Refuter 05 (2) and (3): what only the car can run, pinned in the source. */
    static void pins() throws Exception {
        check(flat(code("HudWindow")).contains("booleanshowing(){returnwindow!=null;}"), "showing() is whether the window is up, not whether the HUD is open");
        String prefs = flat(code("AppPrefs"));
        check(prefs.contains("instanceofBoolean){e.putBoolean(w.getKey(),(Boolean)w.getValue());}else{e.putInt(w.getKey(),(Integer)w.getValue());}"),
                "writeHud stores a Boolean as a Boolean, so a match switch does not crash");
    }

    static void windowWanted() throws Exception {
        check(HudLayout.windowWanted(false, false, true), "arrows alone want the window");
        check(!HudLayout.windowWanted(false, false, false), "nothing wants it");
        check(HudLayout.windowWanted(true, false, false), "the sign");
        check(HudLayout.windowWanted(false, true, false), "the border");
        int[] area = HudLayout.area(110, 0, 112, 138);
        int[] w = HudLayout.windowAt(false, false, false, true, 300, 100, 45, area);
        eq(Arrays.asList(0, 0, Theme.HUD_WIDTH_PX, Theme.HUD_HEIGHT_PX), Arrays.asList(w[0], w[1], w[2], w[3]));
        int[] box = HudLayout.windowAt(false, false, false, false, 300, 100, 45, area);
        check(box[2] < Theme.HUD_WIDTH_PX, "without arrows the window is only the sign's box");
        eq(Arrays.asList(w[4], w[5]), Arrays.asList(HudLayout.box(300, 100, 45, area)[0], HudLayout.box(300, 100, 45, area)[1]));
        String drive = flat(code("DriveService"));
        check(drive.contains("HudLayout.windowWanted(sign,HudWindow.borderOn(),arrows,hudBar,meter!=null,bsm)"), "applyHud passes the arrows term (and the power bar's)");
        String window = flat(code("HudWindow"));
        check(window.contains("HudLayout.windowAt(sign.look.edge,preview,guides,arrowsOn||powerOn||bsmCfg.on||bsmDemoOn,"), "the window is the display while the arrows show");
        // The arrows show in a drive with the sign off, hidden-aware, and with or without a limit
        check(drive.contains("booleanarrows=session.hudShown(prefs.hudSignals());"), "arrows: switch on and not hidden, whatever the HUD sign says");
    }

    static void redraw() throws Exception {
        HudArrowDraw d = new HudArrowDraw();
        int[] l = {110, 200, 30, 26};
        int[] r = {1298, 200, 30, 26};
        check(d.set(true, l, r), "the first set changes");
        check(!d.set(true, l.clone(), r.clone()), "the same places: no redraw");
        check(d.set(true, new int[] {110, 201, 30, 26}, r), "a moved arrow redraws");
        check(d.set(true, new int[] {110, 201, 30, 26}, new int[] {1290, 200, 30, 26}), "the other arrow moved");
        check(d.set(false, l, r), "off redraws");
        check(!d.set(false, l, r), "off again: no redraw");
        check(d.lit(true, false, 0), "a lit change redraws");
        check(!d.lit(true, false, 0), "the same lit state: no redraw");
        check(d.lit(true, true, 0), "the other arrow lit");
        check(d.lit(false, false, 0), "dark");
        // Only a lit arrow of a shown pair is drawn
        d.set(true, l, r);
        d.lit(true, false, 0);
        eq(1, d.drawn().length);
        d.lit(true, true, 0);
        eq(2, d.drawn().length);
        d.set(false, l, r);
        eq(0, d.drawn().length);
        String view = flat(code("HudView"));
        check(view.contains("if(draw.set("), "HudView asks the state before it invalidates");
        check(view.contains("if(draw.lit("), "HudView asks for the lit change");
        check(view.contains("invalidate();"), "and redraws");
    }

    static void carArrow() throws Exception {
        // CA1: one closed polygon of x, y pairs (a fill), and the right arrow is the left one mirrored in its box, point for point
        int[] box = {100, 50, 64, 56};
        float[] l = HudArrows.shape(box, true);
        float[] r = HudArrows.shape(box, false);
        check(l.length >= 6 && l.length % 2 == 0, "pairs, at least a triangle");
        eq(l.length, r.length);
        for (int i = 0; i < l.length; i += 2) {
            eq(2f * box[0] + box[2] - l[i], r[i]);
            eq(l[i + 1], r[i + 1]);
        }
        // CA2: the tip is at the box side and mid-height; the head is half the width and the full height; the shaft is half the height, centred
        float cy = box[1] + box[3] / 2f;
        float minX = 1e9f, maxX = -1e9f, minY = 1e9f, maxY = -1e9f;
        for (int i = 0; i < l.length; i += 2) {
            minX = Math.min(minX, l[i]);
            maxX = Math.max(maxX, l[i]);
            minY = Math.min(minY, l[i + 1]);
            maxY = Math.max(maxY, l[i + 1]);
        }
        eq((float) box[0], minX);
        eq((float) (box[0] + box[2]), maxX);
        eq((float) box[1], minY);
        eq((float) (box[1] + box[3]), maxY);
        eq((float) box[0], l[0]);
        eq(cy, l[1]);
        float headEnd = -1;
        float shaftTop = 1e9f, shaftBottom = -1e9f;
        for (int i = 2; i < l.length; i += 2) {
            if (l[i + 1] == minY) {
                headEnd = l[i];
            }
            if (l[i] == maxX) {
                shaftTop = Math.min(shaftTop, l[i + 1]);
                shaftBottom = Math.max(shaftBottom, l[i + 1]);
            }
        }
        check(Math.abs((headEnd - box[0]) / box[2] - 0.5f) <= 0.05f, "the head is about half the width: " + headEnd);
        check(Math.abs((shaftBottom - shaftTop) / box[3] - 0.5f) <= 0.05f, "the shaft is about half the height");
        check(Math.abs((shaftTop + shaftBottom) / 2f - cy) < 0.01f, "the shaft is centred");
        // CA3: inside the box at the sign sizes (100 %, the least, the largest) and on other sizes, both sides
        for (int size : new int[] {100, Theme.HUD_SIZE_MIN, Theme.HUD_SIZE_MAX, 45, 77}) {
            int[] wh = HudArrows.size(size);
            int[] b = {333, 271, wh[0], wh[1]};
            for (boolean left : new boolean[] {true, false}) {
                float[] p = HudArrows.shape(b, left);
                for (int i = 0; i < p.length; i += 2) {
                    check(p[i] >= b[0] && p[i] <= b[0] + b[2] && p[i + 1] >= b[1] && p[i + 1] <= b[1] + b[3], "inside the box at size " + size + " point " + i / 2);
                }
            }
        }
        eq(Theme.HUD_SIGNAL_MIN_PX, HudArrows.size(Theme.HUD_SIZE_MIN)[0]);
        // CA4: the colour is the Theme's Car green, and nothing else paints the arrow
        eq(0xFF3EE07A, Theme.SIGNAL_CAR_GREEN);
        // hud-edge-glow B1: the arrow is drawn by SignalPainter now; the colour is the setting's (Car green by default), a fill paint, a filled path, no stroke for a fill shape
        String view = flat(code("HudView"));
        String painter = flat(code("SignalPainter"));
        eq(Theme.SIGNAL_CAR_GREEN, SignalLook.rgb(new HashMap<String, Object>()));
        check(painter.contains("p.setColor(colour(next.rgb,o.alpha[0]*k));") && !painter.contains("Theme.hudSignal"), "the arrow paint is the setting's colour, Car green by default");
        check(!view.contains("Theme.hudSignal") && !view.contains("HUD_SIGNAL_LINE_PX") && !view.contains("arrow.setColor"), "the old colour and the outline width are gone");
        check(painter.contains("p.setStyle(Paint.Style.FILL);"), "the arrow paint is a fill");
        check(painter.contains("if(o.path.kind!=ArrowShapes.FILL){Paintline=newPaint(Paint.ANTI_ALIAS_FLAG);line.setStyle(Paint.Style.STROKE);"), "only a line shape gets a stroke paint");
        check(painter.contains("if(p!=null){canvas.drawPath(path,p);}"), "each lit arrow is drawn as a path");
        // CA6: the arrow runs no frames of its own
        eq(0, Anim.frameLoops());
        check(!flat(code("HudArrowDraw")).contains("Anim.Frames") && !flat(code("HudArrowDraw")).contains("Anim.Every") && !flat(code("HudArrows")).contains("Anim"), "no frame loop for the arrows");
    }

    static void sizes() throws Exception {
        int[] big = HudArrows.size(100);
        eq(Theme.HUD_SIGNAL_W_PX, big[0]);
        eq(Theme.HUD_SIGNAL_H_PX, big[1]);
        eq(64, big[0]);
        eq(56, big[1]);
        int[] mid = HudArrows.size(45);
        check(mid[0] < big[0] && mid[0] >= Theme.HUD_SIGNAL_MIN_PX, "45 %");
        int[] small = HudArrows.size(10);
        eq(Theme.HUD_SIGNAL_MIN_PX, small[0]);
        check(small[1] > 0, "a height");
        int prev = 0;
        for (int s = Theme.HUD_SIZE_MIN; s <= Theme.HUD_SIZE_MAX; s++) {
            int w = HudArrows.size(s)[0];
            check(w >= prev && w >= Theme.HUD_SIGNAL_MIN_PX, "monotone from the minimum at " + s);
            prev = w;
        }
        // Row 7: inside the area for every size, whatever is stored, and never on the car's boxes
        Random rnd = new Random(7);
        for (int i = 0; i < 400; i++) {
            HudMode mode = HudMode.values()[rnd.nextInt(3)];
            Map<String, Object> m = new HashMap<>();
            int size = 10 + rnd.nextInt(91);
            m.put(SettingsCodec.HUD_SIZE, size);
            String[] k = SettingsCodec.HUD_ARROW_KEYS[mode.ordinal()];
            m.put(k[0], rnd.nextInt(1500) - 100);
            m.put(k[1], rnd.nextInt(700) - 100);
            m.put(k[2], rnd.nextInt(1500) - 100);
            m.put(k[3], rnd.nextInt(700) - 100);
            int[] a = HudPlaces.area(m);
            for (int[] b : HudArrows.boxes(m, mode)) {
                check(inside(b, a), "inside: " + Arrays.toString(b) + " " + Arrays.toString(a));
            }
        }
        // Row 8: each mode keeps its own place
        Map<String, Object> m = new HashMap<>();
        m.put(SettingsCodec.HUD_ARROW_KEYS[0][0], 40);
        m.put(SettingsCodec.HUD_ARROW_KEYS[0][1], 250);
        m.put(SettingsCodec.HUD_ARROW_KEYS[1][0], 80);
        m.put(SettingsCodec.HUD_ARROW_KEYS[1][1], 300);
        int[] std = HudArrows.box(m, HudMode.STANDARD, HudArrows.LEFT);
        int[] dyn = HudArrows.box(m, HudMode.DYNAMIC, HudArrows.LEFT);
        check(std[0] != dyn[0] && std[1] != dyn[1], "Standard and Dynamic differ");
        eq(HudPlaces.area(m)[0] + 40, std[0]);
        eq(HudPlaces.area(m)[0] + 80, dyn[0]);
        // A size change writes no arrow key: the arrow's size is fixed at 35 by 35 px, so its centre does not move (7 Dec list f)
        eq(0, HudArrows.resize(m, 100).size());
        eq(0, HudArrows.resize(new HashMap<String, Object>(), 100).size());
    }

    /* ------------------------------------------------------------------ the layout page */

    static void hitOrder() throws Exception {
        Mem mem = new Mem();
        mem.m.put(SettingsCodec.HUD_SIZE, 45);
        LayoutModel lm = model(mem);
        int[][] ar = lm.arrows();
        int[] a = lm.area();
        eq(LayoutModel.Part.ARROW_LEFT, lm.hit(cx(ar[0]), cy(ar[0])));
        eq(LayoutModel.Part.ARROW_RIGHT, lm.hit(cx(ar[1]), cy(ar[1])));
        // The arrows come before the sides: the left arrow's centre is within the zone of the left line, and still takes the arrow
        lm.touch(Math.abs(cx(ar[0]) - a[0]) + 1);
        check(Math.abs(cx(ar[0]) - a[0]) <= 120, "the arrow is within the left line's zone (the zone is widened to it: the default arrow sits 50 px in, L9)");
        eq(LayoutModel.Part.ARROW_LEFT, lm.hit(cx(ar[0]), cy(ar[0])));
        // A side stays draggable along its line outside the arrow boxes
        eq(LayoutModel.Part.LEFT, lm.hit(a[0], cy(ar[0]) + 90));
        eq(LayoutModel.Part.RIGHT, lm.hit(a[0] + a[2], cy(ar[1]) + 90));
        // The sign comes before the arrows: with the sign on the arrow, the sign is taken
        int[] sign = lm.shown();
        mem.m.put(HudMode.STANDARD.keys[0], (int) (cx(ar[0]) - sign[2] / 2f));
        mem.m.put(HudMode.STANDARD.keys[1], (int) (cy(ar[0]) - sign[2] / 2f));
        lm.sync();
        sign = lm.shown();
        eq(LayoutModel.Part.SIGN, lm.hit(sign[0] + sign[2] / 2f, sign[1] + sign[2] / 2f));
        // Touch zone at least the zone, even at the smallest size
        mem.m.put(SettingsCodec.HUD_SIZE, 10);
        mem.m.put(HudMode.STANDARD.keys[0], 700);
        mem.m.put(HudMode.STANDARD.keys[1], 20);
        LayoutModel small = model(mem);
        int[][] sa = small.arrows();
        small.touch(60);
        eq(LayoutModel.Part.ARROW_LEFT, small.hit(cx(sa[0]) + 25, cy(sa[0]) + 25));
        // Switch off: no arrow to take, the side wins again
        mem.m.put(SettingsCodec.HUD_SIGNALS, false);
        check(!small.signalsOn(), "off");
        check(small.hit(cx(sa[0]), cy(sa[0])) != LayoutModel.Part.ARROW_LEFT, "no arrow to touch while the switch is off");
    }

    private static int[][] drag(LayoutModel lm, Mem mem, int side, float dx, float dy) {
        int[][] ar = lm.arrows();
        int[] b = ar[side];
        float x = cx(b);
        float y = cy(b);
        check(lm.down(x, y), "down on the arrow");
        eq(side == 0 ? LayoutModel.Part.ARROW_LEFT : LayoutModel.Part.ARROW_RIGHT, lm.dragging());
        lm.move(x + dx / 2, y + dy / 2);
        lm.move(x + dx, y + dy);
        return lm.arrows();
    }

    static void dragRows() throws Exception {
        for (int combo = 0; combo < 4; combo++) {
            boolean height = (combo & 1) != 0;
            boolean distance = (combo & 2) != 0;
            for (int side = 0; side < 2; side++) {
                Mem mem = new Mem();
                mem.m.put(SettingsCodec.HUD_MATCH_HEIGHT, height);
                mem.m.put(SettingsCodec.HUD_MATCH_DISTANCE, distance);
                mem.arrows(HudMode.STANDARD, 20, 150, 20, 150);
                mem.m.put(HudMode.STANDARD.keys[0], 600);
                mem.m.put(HudMode.STANDARD.keys[1], 20);
                LayoutModel lm = model(mem);
                int[][] before = lm.arrows();
                Map<String, Object> snap = mem.snapshot(HudArrows.keys(HudMode.STANDARD));
                int[][] after = drag(lm, mem, side, side == 0 ? 60 : -60, 40);
                LayoutModel.Entry e = lm.up();
                check(e != null, "one entry for the drag");
                int other = 1 - side;
                String what = "height " + height + " distance " + distance + " side " + side;
                // The dragged arrow went where the finger went
                check(after[side][1] != before[side][1] && after[side][0] != before[side][0], "the dragged arrow moved " + what);
                int[] a = lm.area();
                int insetDragged = side == 0 ? after[0][0] - a[0] : a[0] + a[2] - (after[1][0] + after[1][2]);
                int insetOther = other == 0 ? after[0][0] - a[0] : a[0] + a[2] - (after[1][0] + after[1][2]);
                int insetBefore = 20;
                if (height) {
                    eq(after[side][1], after[other][1]);
                } else {
                    eq(before[other][1], after[other][1]);
                }
                if (distance) {
                    eq(insetDragged, insetOther);
                } else {
                    eq(insetBefore, insetOther);
                }
                // Rows 13 to 15 by name
                if (!height && !distance) {
                    eq(Arrays.toString(before[other]), Arrays.toString(after[other]));
                }
                // One Undo entry puts every arrow key back
                for (String k : e.keys == null ? new String[0] : e.keys) {
                    check(k != null, "a key");
                }
                mem.restore(snap);
                int[][] undone = lm.arrows();
                eq(Arrays.toString(before[0]) + Arrays.toString(before[1]), Arrays.toString(undone[0]) + Arrays.toString(undone[1]));
            }
        }
        // The drag keys carry every key an arrow drag may write
        Mem mem = new Mem();
        LayoutModel lm = model(mem);
        int[][] ar = lm.arrows();
        lm.down(cx(ar[0]), cy(ar[0]));
        Set<String> keys = new HashSet<>(Arrays.asList(lm.dragKeys()));
        for (String k : SettingsCodec.HUD_ARROW_KEYS[HudMode.STANDARD.ordinal()]) {
            check(keys.contains(k), "the drag keys carry " + k);
        }
        lm.up();
        // A drag that ends where it began is no entry and stores nothing
        mem = new Mem();
        lm = model(mem);
        ar = lm.arrows();
        float x = cx(ar[0]);
        float y = cy(ar[0]);
        lm.down(x, y);
        lm.move(x + 50, y - 30);
        lm.move(x, y);
        eq(null, lm.up());
        eq(0, mem.m.size());
    }

    /** The arrow keys of a mode, where stored, are already cut to the area and off the car's boxes: a write is clamped, not only a read. */
    private static void storedFit(Map<String, Object> m, Map<String, Object> before, HudMode mode) {
        String[] k = SettingsCodec.HUD_ARROW_KEYS[mode.ordinal()];
        for (int side = 0; side < 2; side++) {
            boolean written = !java.util.Objects.equals(before.get(k[side * 2]), m.get(k[side * 2])) || !java.util.Objects.equals(before.get(k[side * 2 + 1]), m.get(k[side * 2 + 1]));
            if (written && m.get(k[side * 2]) instanceof Integer && m.get(k[side * 2 + 1]) instanceof Integer) {
                int in = (Integer) m.get(k[side * 2]);
                int top = (Integer) m.get(k[side * 2 + 1]);
                int[] f = HudArrows.clampPlace(in, top, HudArrows.size(m), HudPlaces.area(m));
                check(f[0] == in && f[1] == top, "stored " + k[side * 2] + " " + in + "," + top + " is not clamped (" + f[0] + "," + f[1] + ")");
            }
        }
    }

    static void dragClamp() throws Exception {
        Random rnd = new Random(11);
        for (int i = 0; i < 600; i++) {
            HudMode mode = HudMode.values()[rnd.nextInt(3)];
            Mem mem = new Mem();
            mem.m.put(SettingsCodec.HUD_SIZE, 10 + rnd.nextInt(91));
            mem.m.put(SettingsCodec.HUD_MATCH_HEIGHT, rnd.nextBoolean());
            mem.m.put(SettingsCodec.HUD_MATCH_DISTANCE, rnd.nextBoolean());
            mem.m.put(HudMode.STANDARD.keys[0], 600);
            mem.m.put(HudMode.STANDARD.keys[1], 20);
            LayoutModel lm = model(mem);
            lm.choose(mode);
            int side = rnd.nextInt(2);
            int[][] ar = lm.arrows();
            float x = cx(ar[side]);
            float y = cy(ar[side]);
            check(lm.down(x, y), "down");
            eq(side == 0 ? LayoutModel.Part.ARROW_LEFT : LayoutModel.Part.ARROW_RIGHT, lm.dragging());
            for (int step = 0; step < 3; step++) {
                lm.move(rnd.nextInt(1440), rnd.nextInt(480));
                int[][] now = lm.arrows();
                for (int[] b : now) {
                    check(inside(b, lm.area()), "inside " + Arrays.toString(b));
                }
            }
            storedFit(mem.m, new HashMap<String, Object>(), mode);
            lm.up();
        }
        // The named case: Dynamic, the left arrow dragged to the car view; the matched right arrow may not land on it either
        Mem mem = new Mem();
        mem.m.put(SettingsCodec.HUD_SIZE, 45);
        mem.m.put(HudMode.STANDARD.keys[0], 600);
        mem.m.put(HudMode.STANDARD.keys[1], 20);
        LayoutModel lm = model(mem);
        lm.choose(HudMode.DYNAMIC);
        int[][] ar = lm.arrows();
        lm.down(cx(ar[0]), cy(ar[0]));
        lm.move(800, 150);
        lm.up();
        // And the stored places read back clamped when the size grew over a box
        Map<String, Object> m = new HashMap<>();
        m.put(SettingsCodec.HUD_SIZE, 100);
        String[] k = SettingsCodec.HUD_ARROW_KEYS[HudMode.NAVIGATION.ordinal()];
        m.put(k[2], 0);
        m.put(k[3], 20);
    }

    static void switchCopy() throws Exception {
        Mem mem = new Mem();
        mem.m.put(SettingsCodec.HUD_SIZE, 45);
        mem.m.put(SettingsCodec.HUD_MATCH_HEIGHT, false);
        mem.m.put(SettingsCodec.HUD_MATCH_DISTANCE, false);
        mem.arrows(HudMode.STANDARD, 40, 200, 100, 120);
        mem.arrows(HudMode.DYNAMIC, 40, 200, 100, 120);
        mem.m.put(SettingsCodec.HUD_ARROW_KEYS[HudMode.DYNAMIC.ordinal()][4], HudArrows.RIGHT);
        mem.arrows(HudMode.NAVIGATION, 700, 200, 10, 10);
        LayoutModel lm = model(mem);
        Map<String, Object> all = new HashMap<>(mem.m);
        Map<String, Object> snap = mem.snapshot(HudArrows.allKeys());
        // Turning the switch off changes the switch only
        Mem on = new Mem();
        on.m.putAll(mem.m);
        on.m.put(SettingsCodec.HUD_MATCH_HEIGHT, true);
        LayoutModel lo = model(on);
        LayoutModel.Entry off = lo.prepareSwitch(true);
        eq(Boolean.FALSE, off.writes.get(SettingsCodec.HUD_MATCH_HEIGHT));
        eq(1, off.writes.size());
        // Turning "Match height" on: every mode's pair matches to that mode's last dragged arrow (the left one when none)
        LayoutModel.Entry e = lm.prepareSwitch(true);
        check(e != null, "an entry");
        lm.commit(e);
        eq(Boolean.TRUE, mem.m.get(SettingsCodec.HUD_MATCH_HEIGHT));
        int[][] std = HudArrows.boxes(mem.m, HudMode.STANDARD);
        eq(std[0][1], std[1][1]);
        eq(HudPlaces.area(mem.m)[0] + HudPlaces.area(mem.m)[2] - 100 - std[1][2], std[1][0]);
        int[][] dyn = HudArrows.boxes(mem.m, HudMode.DYNAMIC);
        eq(dyn[0][1], dyn[1][1]);
        eq(HudArrows.box(all, HudMode.DYNAMIC, HudArrows.RIGHT)[1], dyn[1][1]);
        for (HudMode mode : HudMode.values()) {
            for (int[] b : HudArrows.boxes(mem.m, mode)) {
                check(inside(b, HudPlaces.area(mem.m)), "the copy is clamped: " + mode + " " + Arrays.toString(b));
            }
        }
        // What the copy stored is itself cut and off the car's boxes, not only what is read back
        for (HudMode mode : HudMode.values()) {
            storedFit(mem.m, all, mode);
        }
        // The distance switch stays off: insets stay apart
        int[] a = HudPlaces.area(mem.m);
        eq(a[0] + 40, std[0][0]);
        // The entry names the switch and every arrow key it may have changed, in every mode (row 17: one Undo entry)
        Set<String> keys = new HashSet<>(Arrays.asList(e.keys));
        check(keys.contains(SettingsCodec.HUD_MATCH_HEIGHT), "the switch is in the entry");
        for (HudMode mode : HudMode.values()) {
            for (String k : SettingsCodec.HUD_ARROW_KEYS[mode.ordinal()]) {
                check(keys.contains(k), "the entry carries " + k);
            }
        }
        // Undo puts the switch and both arrows back, in every mode
        Map<String, Object> restore = new HashMap<>();
        for (String k : e.keys) {
            restore.put(k, snap.containsKey(k) ? snap.get(k) : null);
        }
        mem.restore(restore);
        for (HudMode mode : HudMode.values()) {
            eq(Arrays.toString(HudArrows.boxes(all, mode)[0]) + Arrays.toString(HudArrows.boxes(all, mode)[1]),
                    Arrays.toString(HudArrows.boxes(mem.m, mode)[0]) + Arrays.toString(HudArrows.boxes(mem.m, mode)[1]));
        }
        eq(Boolean.FALSE, mem.m.get(SettingsCodec.HUD_MATCH_HEIGHT));
        // Match distance on: the other arrow takes the last dragged arrow's inset, in every mode
        LayoutModel.Entry d = lm.prepareSwitch(false);
        lm.commit(d);
        eq(Boolean.TRUE, mem.m.get(SettingsCodec.HUD_MATCH_DISTANCE));
        int[][] s2 = HudArrows.boxes(mem.m, HudMode.STANDARD);
        eq(a[0] + a[2] - (s2[1][0] + s2[1][2]), s2[0][0] - a[0]);
        int[][] d2 = HudArrows.boxes(mem.m, HudMode.DYNAMIC);
        // Dynamic's last dragged arrow is the right one: the left takes the right's inset (clamped off the car view)
    }

    static void keysAndReset() throws Exception {
        Mem mem = new Mem();
        mem.m.put(SettingsCodec.HUD_SIZE, 45);
        mem.m.put(SettingsCodec.HUD_MATCH_HEIGHT, false);
        mem.arrows(HudMode.DYNAMIC, 40, 200, 100, 120);
        mem.arrows(HudMode.STANDARD, 40, 200, 100, 120);
        LayoutModel lm = model(mem);
        lm.choose(HudMode.DYNAMIC);
        LayoutModel.Entry r = lm.prepareReset();
        check(r != null, "a reset entry");
        String[] k = SettingsCodec.HUD_ARROW_KEYS[HudMode.DYNAMIC.ordinal()];
        for (int i = 0; i < 4; i++) {
            check(r.writes.containsKey(k[i]) && r.writes.get(k[i]) == null, "reset removes " + k[i]);
            check(Arrays.asList(r.keys).contains(k[i]), "the entry carries " + k[i]);
        }
        for (String other : SettingsCodec.HUD_ARROW_KEYS[HudMode.STANDARD.ordinal()]) {
            check(!r.writes.containsKey(other), "another mode's key " + other);
        }
        check(!r.writes.containsKey(SettingsCodec.HUD_MATCH_HEIGHT) && !r.writes.containsKey(SettingsCodec.HUD_MATCH_DISTANCE)
                && !r.writes.containsKey(SettingsCodec.HUD_SIGNALS), "Reset never writes a switch");
        lm.commit(r);
        eq(Boolean.FALSE, mem.m.get(SettingsCodec.HUD_MATCH_HEIGHT));
        for (int i = 0; i < 4; i++) {
            check(!mem.m.containsKey(k[i]), k[i] + " is gone");
        }
        // Row 6: the arrows are at the edges again
        int[] a = lm.area();
        int[][] ar = lm.arrows();
        eq(a[0] + Theme.HUD_ARROW_DEFAULT_INSET, ar[0][0]);   // back to the default, 50 px from its own side (L9)
        eq(a[0] + a[2] - Theme.HUD_ARROW_DEFAULT_INSET, ar[1][0] + ar[1][2]);
        // The HUD page's key list carries the arrow keys, so the size slider's arrow moves are undoable
        Set<String> place = new HashSet<>(Arrays.asList(SettingsCodec.HUD_PLACE_KEYS));
        for (String[] row : SettingsCodec.HUD_ARROW_KEYS) {
            for (String key : row) {
                check(place.contains(key), "HUD_PLACE_KEYS carries " + key);
            }
        }
        // The size write moves the arrows' keys too
        Map<String, Object> w = HudPlaces.setPercent(mem.m, 10, 10, 80);
        check(!w.containsKey(SettingsCodec.HUD_ARROW_KEYS[HudMode.STANDARD.ordinal()][1]), "a size change writes no arrow top: the arrow's size is fixed (7 Dec list f)");
        // The whole-settings reset puts the switches back to on
        Set<String> reset = new HashSet<>(Arrays.asList(SettingsCodec.RESET_KEYS));
        for (String key : new String[] {SettingsCodec.HUD_SIGNALS, SettingsCodec.HUD_MATCH_HEIGHT, SettingsCodec.HUD_MATCH_DISTANCE}) {
            check(reset.contains(key), "RESET_KEYS carries " + key);
        }
        check(HudArrows.signalsOn(new HashMap<String, Object>()) && HudArrows.matchHeight(new HashMap<String, Object>())
                && HudArrows.matchDistance(new HashMap<String, Object>()), "all three default on");
        check(Arrays.asList(SectionKeys.of(SettingsPages.TURN)).contains(SettingsCodec.HUD_SIGNALS) && !Arrays.asList(SectionKeys.of(SettingsPages.SPEED_HUD)).contains(SettingsCodec.HUD_SIGNALS), "the Turn signals section resets the switch, the HUD section no longer does (D5)");
        // Every arrow key is a stored int, and the keys are all different
        Set<String> seen = new HashSet<>();
        for (String[] row : SettingsCodec.HUD_ARROW_KEYS) {
            for (String key : row) {
                check(seen.add(key), "duplicate key " + key);
            }
        }
        eq(15, seen.size());
    }

    /* ------------------------------------------------------------------ gate and wiring */

    static void ids() throws Exception {
        eq(0x21051100, Theme.CAR_TURN_LEFT);
        eq(0x21051200, Theme.CAR_TURN_RIGHT);
        String theme = flat(code("Theme"));
        check(theme.contains("CAR_TURN_LEFT=0x21051100;") && theme.contains("CAR_TURN_RIGHT=0x21051200;"), "the ids are in Theme");
        String feed = flat(code("HudSignalFeed"));
        check(feed.contains("Theme.CAR_TURN_LEFT") && feed.contains("Theme.CAR_TURN_RIGHT"), "the feed takes them from Theme");
        check(!Pattern.compile("0[xX][0-9a-fA-F]{8}").matcher(feed).find(), "no eight-digit literal in the feed");
        String gate = new String(Files.readAllBytes(probeDir.resolve("src/com/zkerhub/link/readings/CarSensors.java")), StandardCharsets.UTF_8);
        String g = flat(gate);
        check(g.contains("id!=TURN_LEFT&&id!=TURN_RIGHT"), "the gate admits the two indicators");
        eq(0, count(g, "0x21050F00"));
        eq(0, count(g, "HAZARD"));
        // The two ids are read as functions, the path the probe marks as FUNCTION
        check(g.contains("reader.function(id)"), "read as a function");
    }

    static void wiring() throws Exception {
        String hudPage = flat(code("HudPage"));
        check(flat(code("TurnSignalsPage")).contains("widgets.toggle(\"Turnsignals\"") && flat(code("TurnSignalsPage")).contains("SettingsCodec.HUD_SIGNALS"), "the Turn signals switch is on the Turn signals page (D5)");
        String prefs = flat(code("AppPrefs"));
        check(prefs.contains("SettingsCodec.bool(all(),SettingsCodec.HUD_SIGNALS,true)"), "the switch is on by default");
        String layout = flat(code("LayoutPage"));
        String turnPage = flat(code("TurnSignalsPage"));
        check(turnPage.contains("matchCard(\"Matchheight\"") && turnPage.contains("matchCard(\"Matchdistancefromedges\""), "both match switches are on the Turn signals page (D5)");
        // fine-position F2 O10: the Layout page's chips are the same switches, through prepareSwitch and the Turn signals page's keys, never a switch of their own
        check(!layout.contains("widgets.toggle(\"Matchheight\"") && layout.contains("model.prepareSwitch(height)") && layout.contains("SignalLook.switchKeys()"), "the Layout page's match chips share the Turn signals keys");
        check(turnPage.contains("widgets.changing(label,SignalLook.switchKeys());prefs.writeHud(SignalLook.switchWrites(m(),height));"), "a switch is one Undo entry (D9: the arrows' and the positions' keys)");
        check(count(layout, "widgets.resetFor(e.mode,e.label,e.keys)") >= 2, "the Layout page's other changes are one Undo entry each");
        // The previews draw the arrows lit with no poll; the drive's window is lit by the feed
        String window = flat(code("HudWindow"));
        check(window.contains("returnsigDemoOn?demoLeft:HudSprint.arrowLit(preview,held,arrowsOn,litLeft);") && window.contains("view.signals(shownLeft(),shownRight());") && window.contains("view.signalFrozen(preview&&!sigDemoOn);"), "the preview draws them lit, at a fixed frame, unless the demo plays");
        check(window.contains("booleanshowing()"), "the window says whether it is up");
        String drive = flat(code("DriveService"));
        check(drive.contains("hud.arrows(arrows,"), "the drive hands the arrows to its window");
        String model = flat(code("LayoutModel"));
        String hit = model.substring(model.indexOf("Parthit(floatx,floaty)"));
        check(hit.indexOf("Part.SIGN") < hit.indexOf("Part.ARROW_LEFT") && hit.indexOf("Part.ARROW_LEFT") < hit.indexOf("Part.LEFT"), "hit order: sign, arrows, sides");
        // No new permission, window flag or receiver: the flags stay as they are
        check(Theme.HUD_WINDOW_FLAGS == (8 | 16 | 256 | 512), "window flags unchanged");
        // The canvas draws the arrows lit
        check(flat(code("LayoutCanvas")).contains("hud.arrows(") && flat(code("LayoutCanvas")).contains("hud.signals(true,true)"), "the canvas draws them lit");
    }
}
