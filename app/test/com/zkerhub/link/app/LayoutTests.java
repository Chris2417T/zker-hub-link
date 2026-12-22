package com.zkerhub.link.app;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plain-JVM tests for the Layout page and the sign place per HUD mode (DECISIONS S129 to S129f, S131, S133; brief 170). The rows are
 * the J rows of refuter 169's attack list (reports/refuter-169.md); each test name starts with its row ids. The views, the window and
 * the car are Android: what they only wire is pinned in the source, and the C rows (car checks) are listed in the builder report.
 */
public final class LayoutTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    /** Runs only these cases, for a quick check: {@code java LayoutTests <probe dir>}. */
    public static void main(String[] args) throws Exception {
        runAll(java.nio.file.Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize());
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("A3 A4 A5 A11 A12: the Dynamic switch text is 1 or 0; anything else keeps the mode; the first known value snaps; Navigation is never automatic", LayoutTests::modeReading);
        run("A6 A7 B5 B9: a HUD that is off or a hidden sign snaps with no frames; a closed window ends a glide", LayoutTests::motionNoFrames);
        run("A8 A9: the poll runs only while someone holds it; a wake starts fresh; no service, wake lock or boot start", LayoutTests::feedLifetime);
        run("A2 B2: the id is kept in Theme, so no other app file has an eight-digit hex literal; no animator but Anim", LayoutTests::sourceRules);
        run("B1 B3 B4 B6: the glide is 400 ms on cubic-bezier(0.2, 0, 0, 1), exact ends, restarts from the place shown, 24 frames at 60 per second", LayoutTests::glide);
        run("B7 B8 B10: no glide frame is outside the area, with or without a border, an edge or the preview", LayoutTests::glideInside);
        run("D1 D2 D9: an old percentage place converts to pixels once, with 0 px change", LayoutTests::migration);
        run("D3 D4 D5: unplaced follows Standard, the first drag places, Reset, wrong values", LayoutTests::places);
        run("S142: a store holding the old defaults (insets 110/20/108/156, place 7/50) keeps them, not the new defaults", LayoutTests::oldDefaultsKept);
        run("D6 D7: a size change keeps each mode's centre and cuts it to the area", LayoutTests::resize);
        run("D8: the drive HUD, the preview, the canvas and the side limits read one placement function", LayoutTests::onePlacement);
        run("E1 E2 E8: a side stops at the drawn box, on the step, at 300 and before the area gets too small", LayoutTests::sideLimits);
        run("E3 E4 E5 E6 E7: the area's smallest size, every placed mode's sign, the sign inside, 7 px of travel, one stop for slider and canvas", LayoutTests::dragRules);
        run("E10: the labels do not overlap with the sides squeezed to the sign", LayoutTests::labelsSqueezed);
        run("C1 C2 C3 C4 C5 C6: the car's flips never move a touch or the edited mode; a mode choice stores nothing", LayoutTests::carAndTouch);
        run("F1 F2 F3 F4 F5 F6 F7: one entry per drag, never merged across modes, named, restored to the right mode", LayoutTests::undoRules);
        run("CP51: a side takes 12 dp inside its line and 48 dp outside, the sprint meter wins over a side", LayoutTests::sideReach);
        run("G1 G2 G3 G4 G7: the touch zones, sign first, nearest line, inset 0, colours never in the logic", LayoutTests::touchZones);
        run("G1 with the sprint meter on (SP40): its spot is SPRINT, a side line only outside its box, the sign wins over it", LayoutTests::meterOnZones);
        run("H1 H3 A9: no Park lock; the sign's edits reach the drive; the page holds the poll while visible", LayoutTests::pageWiring);
        run("S154c P2 P3: a drag clears a chosen place and every mode keeps what it showed; out and back keeps it; Undo brings it back", LayoutTests::choiceDrag);
        run("S154c P2 S157a P9: a place button stores one choice as the edited mode's entry; Reset area clears it", LayoutTests::choiceButtons);
        run("refuter 217 p6: Reset area with a choice works the other modes out in the area the reset gives back", LayoutTests::choiceResetArea);
        run("S157a P9 J12 J17 C1 C3: the chip picks the car table; only the canvas draws the layer; no outline; the controls release a chosen place first (source pins)", LayoutTests::choiceWiring);
        run("S167 S167a: the status line (car HUD mode, navigation info) is live, Not read when missing, the note shows only when Off, the nav id is read only while held", LayoutTests::hudStatusLine);
        run("S133 token pins: glide and layout tokens, the default size", LayoutTests::tokens);
        run("L8 (was D23 fix 1): the HUD mode card is one row, Mode with its chips then Moves with its chips, wrapping by whole chip only where the width runs out; the description moved to the notes (source pins and WrapRow lines)", LayoutTests::modeCardChips);
        run("Auto shift switches: Dynamic view shift and Navigation shift independently control HUD mode transitions", LayoutTests::shiftSwitches);
        run("CP46 F21: while Layout is open the HUD shows both arrows lit and the sprint meter's sample at the edited place, in both windows, and a running sprint keeps its picture", LayoutTests::hudWhileOpen);
        run("F4 drag staging: 200 drag moves = 1 save for every item, out-and-back = 0, drive tick sees staged place, pad hold/slider = 1 save, Undo and teardown clean", LayoutTests::f4DragStaging);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " layout cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   layout " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL layout " + name + ": " + t);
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

    /* ------------------------------------------------------------------ doubles */

    private static final class Clock implements Anim.Clock {
        long t = 1000;

        @Override
        public long now() {
            return t;
        }
    }

    /** The stored settings, with a count of writes; a null value removes a key. */
    private static final class Mem implements LayoutModel.Store {
        final Map<String, Object> m = new HashMap<>();
        int writes;

        // the places and clamps these cases pin are those without the car blockage (L4); LayoutBoxTests covers it on
        {
            m.put(SettingsCodec.HUD_CAR_BLOCKAGE, false);
            m.put(SettingsCodec.SPRINT_HUD_ON, false);   // these cases are about the sign, the sides and the bars; the meter's own zones are SprintHudTests
        }

        @Override
        public Map<String, ?> read() {
            return m;
        }

        @Override
        public void write(Map<String, Object> changes) {
            writes++;
            for (Map.Entry<String, Object> e : changes.entrySet()) {
                if (e.getValue() == null) {
                    m.remove(e.getKey());
                } else {
                    m.put(e.getKey(), e.getValue());
                }
            }
        }

        Mem place(HudMode mode, int x, int y) {
            m.put(mode.keys[0], x);
            m.put(mode.keys[1], y);
            return this;
        }

        Mem size(int s) {
            m.put(SettingsCodec.HUD_SIZE, s);
            return this;
        }

        Mem insets(int l, int t, int r, int b) {
            m.put(SettingsCodec.HUD_INSET_LEFT, l);
            m.put(SettingsCodec.HUD_INSET_TOP, t);
            m.put(SettingsCodec.HUD_INSET_RIGHT, r);
            m.put(SettingsCodec.HUD_INSET_BOTTOM, b);
            return this;
        }

        /** The values of some keys now, for an Undo snapshot. */
        Map<String, Object> snapshot(String... keys) {
            Map<String, Object> s = new HashMap<>();
            for (String k : keys) {
                s.put(k, m.get(k));
            }
            return s;
        }
    }

    private static final class Source implements CarFeed.Source {
        String next = "!error";
        int reads;
        int lastId;

        @Override
        public String read(int id) {
            reads++;
            lastId = id;
            return next;
        }
    }

    private static final class Ticks implements HudModeFeed.Ticker {
        int starts;
        int stops;
        boolean running;

        @Override
        public void start(Runnable poll) {
            starts++;
            running = true;
        }

        @Override
        public void stop() {
            stops++;
            running = false;
        }
    }

    private static final class Moves implements HudModes.Listener {
        final List<HudModes.Move> seen = new ArrayList<>();

        @Override
        public void onShown(HudModes.Move move) {
            seen.add(move);
        }
    }

    private static Anim.Place pl(float x, float y) {
        Anim.Place p = new Anim.Place();
        p.x = x;
        p.y = y;
        return p;
    }

    private static int floorStep(int v) {
        return v - v % Theme.HUD_INSET_STEP;
    }

    private static int[] defaultInsets() {
        return new int[] {Theme.HUD_INSET_LEFT, Theme.HUD_INSET_TOP, Theme.HUD_INSET_RIGHT, Theme.HUD_INSET_BOTTOM};
    }

    private static Mem base() {
        return new Mem().size(45).insets(110, 20, 108, 156).place(HudMode.STANDARD, 186, 105);
    }

    private static LayoutModel model(Mem store, HudModes modes, Clock clock) {
        LayoutModel m = new LayoutModel(store, modes, clock);
        m.touch(56);
        m.open();
        return m;
    }

    /** The centre of a box: where a finger takes the sign (its target is centred on the box). */
    private static float cx(int[] box) {
        return box[0] + box[2] / 2f;
    }

    private static float cy(int[] box) {
        return box[1] + box[2] / 2f;
    }

    /** The box's margin past its ring (D26 fault 4), found from its side: the most any size with that side gives, so the check is never stricter than the ring. */
    private static int margin(int[] box, int[] area) {
        int most = 0;
        for (int size = Theme.HUD_SIZE_MIN; size <= Theme.HUD_SIZE_MAX; size++) {
            if (HudLayout.extent(size, area) == box[2]) {
                most = Math.max(most, HudLayout.margin(size, area));
            }
        }
        return most;
    }

    /** Whether the sign's ring is inside the area: its box may pass the area by its own margin. */
    private static boolean inside(int[] box, int[] area) {
        int m = margin(box, area);
        return box[0] + m >= area[0] && box[1] + m >= area[1] && box[0] + box[2] - m <= area[0] + area[2] && box[1] + box[2] - m <= area[1] + area[3];
    }

    /* ------------------------------------------------------------------ A */

    static void modeReading() throws Exception {
        // A3: only a clean 1 or 0 is a reading
        String[] others = {"255", "-65535", "2", "", "1.0", "0.0", " ", "!error", "!gate", "!absent", "on", "true", "01", "+1", "1e0", "NaN"};
        eq(HudMode.DYNAMIC, HudModes.parse("1"));
        eq(HudMode.STANDARD, HudModes.parse("0"));
        eq(null, HudModes.parse(null));
        for (String s : others) {
            eq(null, HudModes.parse(s));
        }
        // The reader asks for the Dynamic switch and nothing else
        Source src = new Source();
        HudModes modes = new HudModes();
        HudModeFeed feed = new HudModeFeed(src, modes, new Ticks());
        src.next = "1";
        feed.poll();
        eq(0x27100900, src.lastId);
        eq(0x27100900, HudModeFeed.SR_MODE);
        eq(HudMode.DYNAMIC, modes.car());
        src.next = "0";
        feed.poll();
        eq(HudMode.STANDARD, modes.car());
        for (String s : others) {
            src.next = s;
            feed.poll();
            eq(HudMode.STANDARD, modes.car());
        }
        src.next = "1";
        feed.poll();
        for (String s : others) {
            src.next = s;
            feed.poll();
            eq(HudMode.DYNAMIC, modes.car());
        }
        // A4: starts in Dynamic; about a second of "!error" while connecting; the first known value snaps, once
        modes = new HudModes();
        Moves moves = new Moves();
        modes.listen(moves);
        eq(HudMode.STANDARD, modes.shown());
        for (int i = 0; i < 3; i++) {
            eq(HudModes.Move.NONE, modes.onRead("!error"));
        }
        eq(HudMode.STANDARD, modes.shown());
        eq(HudModes.Move.SNAP, modes.onRead("1"));
        eq(Arrays.asList(HudModes.Move.SNAP), moves.seen);
        eq(HudModes.Move.NONE, modes.onRead("1"));
        eq(1, moves.seen.size());
        // A4 again: a first known value equal to the shown mode moves nothing
        modes = new HudModes();
        eq(HudModes.Move.NONE, modes.onRead("0"));
        eq(HudModes.Move.GLIDE, modes.onRead("1"));
        // A5: 30 s of errors in Dynamic keep Dynamic with no motion; a 0 then glides
        modes = new HudModes();
        moves = new Moves();
        modes.onRead("1");
        modes.listen(moves);
        for (int i = 0; i < 30; i++) {
            modes.onRead("!error");
        }
        eq(HudMode.DYNAMIC, modes.shown());
        eq(0, moves.seen.size());
        eq(HudModes.Move.GLIDE, modes.onRead("0"));
        // A12: a flip between two polls is never seen, so nothing moves
        modes = new HudModes();
        modes.onRead("1");
        moves = new Moves();
        modes.listen(moves);
        modes.onRead("1");
        modes.onRead("1");
        eq(0, moves.seen.size());
        // A11: no reading can choose Navigation; only the Layout page's edit can
        modes = new HudModes();
        for (int i = -300; i <= 300; i++) {
            modes.onRead(String.valueOf(i));
            check(modes.car() != HudMode.NAVIGATION && modes.shown() != HudMode.NAVIGATION, "a read of " + i + " chose Navigation");
        }
        for (String s : new String[] {"navigation", "Navigation", "NAVIGATION", "nav", "3"}) {
            modes.onRead(s);
            check(modes.shown() != HudMode.NAVIGATION, s);
        }
        modes.edit(HudMode.NAVIGATION);
        eq(HudMode.NAVIGATION, modes.shown());
        eq(HudMode.DYNAMIC, modes.car());   // the last clean reading was the 1 of the loop; the edit did not touch the car's mode
    }

    static void motionNoFrames() throws Exception {
        // A6: the HUD display is off (no window): the sign is at the new place at once, no frames
        Clock clock = new Clock();
        HudSignMotion motion = new HudSignMotion(clock);
        motion.place(186, 105, HudModes.Move.SNAP, true);
        check(!motion.place(700, 105, HudModes.Move.GLIDE, false), "no frames while the window is off");
        check(!motion.active(), "not gliding");
        eq(700, motion.x());
        clock.t += 100;
        eq(700, motion.x());
        // A7: sign off, Hide everything: the same (the window can be up only for the border)
        check(!motion.place(300, 200, HudModes.Move.GLIDE, false), "A7");
        eq(300, motion.x());
        eq(200, motion.y());
        // A glide that can show does glide
        check(motion.place(900, 200, HudModes.Move.GLIDE, true), "a visible sign glides");
        check(motion.active(), "gliding");
        // B5: after the glide, nothing is left running
        clock.t += Theme.HUD_MODE_GLIDE_MS;
        check(!motion.active(), "arrived");
        check(!motion.place(900, 200, HudModes.Move.NONE, true), "no frames after a glide");
        eq(900, motion.x());
        // B9: the window goes (park, sleep, preview takes the HUD) mid-glide: a snap, no stale glide
        motion.place(100, 100, HudModes.Move.GLIDE, true);
        clock.t += 100;
        check(motion.active(), "mid-glide");
        motion.place(100, 100, HudModes.Move.SNAP, false);
        check(!motion.active(), "no glide left");
        eq(100, motion.x());
        clock.t += Theme.HUD_MODE_GLIDE_MS;
        eq(100, motion.x());
        // The window's own drop() does that, and stops its frame loop
        String drop = flat(code("HudWindow"));
        int at = drop.indexOf("privatevoiddrop(){");
        check(at >= 0 && drop.substring(at, at + 140).contains("frames.stop();motion.place(px,py,sizePct,HudModes.Move.SNAP,false);"), "drop() ends the glide and its frames");
        // A7: no relayout for a flip with the window closed: the drive moves only an open window
        String drive = flat(code("DriveService"));
        check(drive.contains("privatevoidonModeShown(HudModes.Movemove){if(controller==null||!hud.isOpen()){return;}"), "a closed HUD window is not touched by a flip");
        // The window glides only for a visible sign
        check(flat(code("HudWindow")).contains("animatable=!preview&&window!=null&&signOn;") && flat(code("HudWindow")).contains("motion.place(px,py,sizePct,move,animatable)"), "animatable only with a window and a sign, and never on a preview");
        check(flat(code("HudWindow")).contains("frames(frame&&window!=null);") && flat(code("HudWindow")).contains("privatevoidframes(booleanneeded){if(needed){frames.start();}elseif(!anyMotion()){frames.stop();}}"), "frames only while it glides");
        check(flat(code("HudWindow")).contains("privatevoidglideFrame(){if(window!=null){apply();}if(window==null||!anyMotion()){frames.stop();}}") && flat(code("HudWindow")).contains("privatebooleananyMotion(){returnmotion.active()||arrowMotionL.active()||arrowMotionR.active()||powerMotion.active()||sprint.active();}"), "the frame loop ends when the glide has arrived or the window is gone");
    }

    static void feedLifetime() throws Exception {
        Source src = new Source();
        HudModes modes = new HudModes();
        Ticks ticks = new Ticks();
        HudModeFeed feed = new HudModeFeed(src, modes, ticks);
        eq(0, src.reads);
        src.next = "1";
        feed.acquire();   // the drive starts
        eq(1, ticks.starts);
        eq(HudMode.DYNAMIC, modes.car());
        feed.acquire();   // the Layout page opens
        eq(1, ticks.starts);
        feed.release();   // the page closes: the drive still needs it
        check(ticks.running, "still running for the drive");
        feed.release();   // park or sleep
        check(!ticks.running, "A8: no poll once the drive and the page are both gone");
        eq(1, ticks.stops);
        feed.release();   // a stray release changes nothing
        eq(1, ticks.stops);
        eq(0, feed.users());
        // Wake: a fresh read, which snaps (no glide) to the car's mode now
        src.next = "0";
        feed.acquire();
        eq(2, ticks.starts);
        eq(HudMode.STANDARD, modes.car());
        Moves moves = new Moves();
        modes = new HudModes();
        modes.onRead("1");
        feed = new HudModeFeed(src, modes, ticks);
        modes.listen(moves);
        feed.acquire();
        eq(Arrays.asList(HudModes.Move.SNAP), moves.seen);
        // A9: the feed is a timer on the main thread through Anim, and nothing else
        String f = code("HudModeFeed");
        for (String banned : new String[] {"Service", "WakeLock", "BOOT", "Thread", "AlarmManager", "JobScheduler", "startForeground", "Handler", "Executor"}) {
            check(!f.contains(banned), "HudModeFeed uses " + banned);
        }
        check(flat(f).contains("newAnim.Every(Theme.Timing.CAR_MODE_POLL,poll)"), "the poll is Anim.Every on the Theme timing");
        eq(1000L, Theme.CAR_MODE_POLL_MS);
        // The drive takes it at its start and gives it back at its end, once each
        String d = flat(code("DriveService"));
        check(d.contains("HudModeFeed.real().acquire();modeHeld=true;"), "the drive acquires");
        check(d.contains("if(modeHeld){HudModeFeed.real().release();modeHeld=false;}"), "the drive releases once");
        String p = flat(code("LayoutPage"));
        check(p.contains("if(!fed){HudModeFeed.real().acquire();fed=true;}"), "the page acquires once while visible");
        check(p.contains("if(fed){HudModeFeed.real().release();fed=false;}"), "the page releases once");
    }

    static void modeCardChips() throws Exception {
        String p = flat(code("LayoutPage"));
        check(p.contains("topRow.addView(widgets.stacked(\"HUDmode\",\"\",modes),"), "the HUD mode card sits stacked on the left beside Auto shift");
        check(!p.contains("widgets.custom(\"HUDmode\""), "the HUD mode card puts its chips below the title");
        check(p.contains("LinearLayoutmodes=Ui.column(context);") && p.contains("LinearLayoutmoves=Ui.column(context);"), "modes stack vertically on the left and Moves chips stack vertically beside the Position pad");
        check(p.contains("pad.refresh();canvas.invalidate();"), "choosing a mode refreshes the position pad and redraws the canvas immediately");
        check(p.contains("Eachmodekeepsitsownsignplace,"), "the card has no description of its own: it moved to the notes");
        check(flat(code("Widgets")).contains("LinearLayoutstacked(Stringlabel,Stringsub,Viewcontrol){returnwideRow(label,sub,control);}"), "stacked is not the stacked card");
        // Wrap by chip: three chips of 300 in a row of 700 are two and one, never split inside a chip
        eq(java.util.Arrays.toString(new int[] {0, 0, 1}), java.util.Arrays.toString(WrapRow.lines(new int[] {300, 300, 300}, 700, 10)));
        eq(java.util.Arrays.toString(new int[] {0, 1, 2}), java.util.Arrays.toString(WrapRow.lines(new int[] {300, 300, 300}, 400, 10)));
    }

    static void sourceRules() throws Exception {
        // A2: the id written plainly is an eight-digit hex literal, which the app's colour rule refuses; the rule is not loosened
        Pattern colour = Pattern.compile("Color\\.(?:rgb|argb|parseColor)\\(|0[xX](?:_*[0-9a-fA-F]){8}|\"#(?:[0-9a-fA-F]{8}|[0-9a-fA-F]{6}|[0-9a-fA-F]{3})\"");
        check(colour.matcher("static final int SR = 0x27100900;").find(), "the plain id trips the colour rule");
        check(colour.matcher("static final int SR = 0x2710_0900;").find(), "the underscore spelling trips it too");
        // So the id lives in Theme, the one file that may hold such a number; the feed reads it from there
        check(colour.matcher(code("Theme")).find(), "Theme holds the id (and the colours)");
        check(flat(code("Theme")).contains("CAR_HUD_SR_MODE=0x27100900;"), "the id is in Theme");
        check(flat(code("HudModeFeed")).contains("staticfinalintSR_MODE=Theme.CAR_HUD_SR_MODE;"), "the feed takes it from Theme");
        for (String name : new String[] {"HudModeFeed", "HudModes", "HudMode", "HudPlaces", "HudSignMotion", "LayoutModel", "LayoutPage", "LayoutCanvas"}) {
            check(!colour.matcher(code(name)).find(), name + " has a colour literal");
        }
        // B2: the glide runs only through Anim
        for (String name : new String[] {"HudModeFeed", "HudModes", "HudPlaces", "HudSignMotion", "LayoutModel", "LayoutPage", "LayoutCanvas", "HudWindow", "DriveService"}) {
            String c = code(name);
            for (String w : new String[] {"Interpolator", "ValueAnimator", "ObjectAnimator", "AnimatorSet", "postDelayed", "Choreographer", "setDuration(", "TimerTask", "new Timer("}) {
                check(!c.contains(w), name + " uses " + w + " outside Anim");
            }
        }
        String allow = new String(Files.readAllBytes(probeDir.resolve("test/app-allowlist.txt")), StandardCharsets.UTF_8);
        check(!allow.contains("Interpolator"), "no interpolator class is on the app allowlist");
        check(code("Anim").contains("final class Glide"), "the glide is in Anim");
    }

    /* ------------------------------------------------------------------ B */

    /** Independent cubic-bezier through (0,0), (x1,y1), (x2,y2), (1,1): y at x, by dense sampling of the parametric curve. */
    private static double bezierY(double x1, double y1, double x2, double y2, double x) {
        double bestY = 0;
        double bestD = 9;
        for (int i = 0; i <= 200000; i++) {
            double u = i / 200000.0;
            double bx = 3 * u * (1 - u) * (1 - u) * x1 + 3 * u * u * (1 - u) * x2 + u * u * u;
            double by = 3 * u * (1 - u) * (1 - u) * y1 + 3 * u * u * (1 - u) * y2 + u * u * u;
            if (Math.abs(bx - x) < bestD) {
                bestD = Math.abs(bx - x);
                bestY = by;
            }
        }
        return bestY;
    }

    static void hudWhileOpen() throws Exception {
        // the arrows: both lit while the page is open and the arrows' switch is on, in a preview window and in the drive's; not after the page leaves, not with the switch off
        for (boolean preview : new boolean[] {true, false}) {
            check(HudSprint.arrowLit(preview, true, true, false), "lit while open, preview " + preview);
            check(!HudSprint.arrowLit(false, false, true, false), "not lit once cleared");
            check(!HudSprint.arrowLit(false, true, false, false), "not lit with the arrows' switch off");
            check(HudSprint.arrowLit(false, false, false, true), "the car's signal still lights");
        }
        check(HudSprint.arrowLit(true, false, false, false), "a preview window still lights both");
        // the meter: wanted while open with a box (Sprint on), not without a box (Sprint off), gone with the flag; the drive's own wins
        SprintHud.Picture sample = SprintHud.sample();
        int[] box = {10, 10, 100, 100};
        check(HudSprint.edit(true, box), "wanted while open with a box");
        check(!HudSprint.edit(true, null), "not wanted when Sprint is off");
        check(!HudSprint.edit(false, box), "goes with the flag");
        check(HudSprint.real(true, box, sample), "a running sprint is the drive's own");
        check(!HudSprint.real(false, box, sample) && !HudSprint.real(true, null, sample) && !HudSprint.real(true, box, null), "no drive meter without wish, box or picture");
        // source pins: the window shows the sample only when the drive has none; the page sets and clears the flag and hands the box
        String w = flat(code("HudWindow"));
        check(w.contains("booleanreal=HudSprint.real(realWanted,realBox,realPic);booleanedit=!real&&HudSprint.edit(held,editBox);"), "the sample only where the drive's own meter is not wanted");
        check(w.contains("edit?editBox:realBox,edit?samplePic:realPic"), "the sample picture only in the edit case");
        check(w.contains("held=on;if(!on){editBox=null;}"), "the box goes with the flag");
        check(w.contains("current.guides(border||on);current.editChanged();"), "the open window follows the flag at once");
        check(w.contains("HudSprint.arrowLit(preview,held,arrowsOn,litLeft)") && w.contains("HudSprint.arrowLit(preview,held,arrowsOn,litRight)"), "both arrows use the rule");
        check(w.contains("sigDemoOn?demoLeft:"), "a Turn signals demo still wins");
        String page = flat(code("LayoutPage"));
        check(page.contains("HudWindow.hold(true);") && page.contains("HudWindow.hold(false);"), "the page sets and clears the flag");
        check(page.contains("HudWindow.sprintLayout(sprintBox(m,model.mode()),HudModes.Move.NONE);"), "push hands the meter's box");
        check(page.contains("HudWindow.sprintLayout(sprintBox(m,HudModes.shared().shown()),move);"), "follow hands the meter's box");
        check(page.contains("returnSprintHud.on(m)?SprintHud.box(m,mode):null;"), "no box when Sprint is off");
    }

    static void glide() throws Exception {
        // The tokens: 600 ms (aligned to Zeekr 7X native HUD shift), cubic-bezier(0.33, 0.67, 0.67, 1) quadratic ease-out
        eq(600L, Theme.HUD_MODE_GLIDE_MS);
        eq(Arrays.asList(0.33f, 0.67f, 0.67f, 1f), Arrays.asList(Theme.MODE_MOVE_EASE[0], Theme.MODE_MOVE_EASE[1], Theme.MODE_MOVE_EASE[2], Theme.MODE_MOVE_EASE[3]));
        Clock clock = new Clock();
        Anim.Glide g = new Anim.Glide(clock);
        g.snap(pl(100, 50));
        check(!g.active(), "idle after a snap");
        check(g.to(pl(700, 250)), "a new target starts");
        eq(100f, g.x());
        eq(50f, g.y());
        // The curve against the independent one, and no overshoot at any millisecond
        float last = 100;
        for (int ms = 0; ms <= 600; ms++) {
            clock.t = 1000 + ms;
            double want = 100 + 600 * bezierY(0.33, 0.67, 0.67, 1, ms / 600.0);
            check(Math.abs(g.x() - want) < 0.6, "at " + ms + " ms: " + g.x() + " vs " + want);
            check(g.x() >= 100 && g.x() <= 700 && g.y() >= 50 && g.y() <= 250, "no overshoot at " + ms);
            check(g.x() >= last - 0.001, "never goes back at " + ms);
            last = g.x();
        }
        // Exact ends
        clock.t = 1000 + 599;
        check(g.active(), "still going at 599 ms");
        clock.t = 1000 + 600;
        eq(700f, g.x());
        eq(250f, g.y());
        check(!g.active(), "done at 600 ms");
        clock.t = 1000 + 5000;
        eq(700f, g.x());
        // B6: frames at 60 a second over one glide: about 24
        clock.t = 5000;
        g.snap(pl(0, 0));
        g.to(pl(1000, 0));
        int frames = 0;
        for (double t = 0; g.active(); t += 1000.0 / 60) {
            clock.t = 5000 + Math.round(t);
            frames++;
            if (frames > 100) {
                break;
            }
        }
        check(frames >= 35 && frames <= 38, "frames in one glide: " + frames);
        // B3: a second flip 200 ms in starts from the place shown, with no jump, then takes the full time
        clock.t = 10000;
        g.snap(pl(0, 0));
        g.to(pl(1000, 0));
        clock.t = 10200;
        float shown = g.x();
        check(shown > 0 && shown < 1000, "between");
        check(g.to(pl(0, 0)), "the new target restarts it");
        eq(shown, g.x());
        clock.t = 10200 + 200;
        check(g.x() > 0 && g.x() < shown, "on its way back");
        clock.t = 10200 + 600;
        eq(0f, g.x());
        check(!g.active(), "done");
        // B4: the same target again mid-glide restarts nothing
        clock.t = 20000;
        g.snap(pl(0, 0));
        g.to(pl(1000, 0));
        clock.t = 20100;
        float before = g.x();
        check(!g.to(pl(1000, 0)), "same target");
        eq(before, g.x());
        clock.t = 20600;
        eq(1000f, g.x());
        // The place the motion takes: the same value again keeps the glide
        HudSignMotion motion = new HudSignMotion(clock);
        motion.place(0, 0, HudModes.Move.SNAP, true);
        clock.t = 30000;
        check(motion.place(1000, 0, HudModes.Move.GLIDE, true), "starts");
        clock.t = 30100;
        int x = motion.x();
        check(motion.place(1000, 0, HudModes.Move.GLIDE, true), "same target mid-glide goes on");
        eq(x, motion.x());
        check(motion.place(1000, 0, HudModes.Move.NONE, true), "the drive's tick with the same place goes on");
        eq(x, motion.x());
        // One frame loop: Frames.start keeps one
        check(flat(code("Anim")).contains("voidstart(){if(!running){running=true;frameLoops++;"), "starting twice keeps one loop");
        check(flat(code("HudWindow")).contains("privatefinalAnim.Framesframes=newAnim.Frames("), "the window has one frame loop");
    }

    static void glideInside() throws Exception {
        int[][] insets = {{110, 20, 108, 156}, {0, 0, 0, 0}, {300, 300, 300, 300}, {110, 300, 108, 300}, {300, 20, 300, 156}};
        int[] sizes = {10, 45, 100};
        for (int[] in : insets) {
            int[] area = HudLayout.area(in[0], in[1], in[2], in[3]);
            for (int size : sizes) {
                // B7 and B8: the glide target is inside, or far outside; every frame is inside the area
                int[][] targets = {{in[0], in[1]}, {1000, 400}, {5000, 5000}, {-300, -300}, {0, 480}};
                for (int[] to : targets) {
                    Clock clock = new Clock();
                    HudSignMotion motion = new HudSignMotion(clock);
                    motion.place(in[0] + 5, in[1] + 5, HudModes.Move.SNAP, true);
                    motion.place(to[0], to[1], HudModes.Move.GLIDE, true);
                    for (int ms = 0; ms <= 460; ms += 7) {
                        clock.t = 1000 + ms;
                        int[] box = motion.box(size, area);
                        check(inside(box, area), "frame " + ms + " of " + Arrays.toString(in) + " size " + size + " to " + Arrays.toString(to) + ": " + Arrays.toString(box));
                    }
                }
                // B10: a border, an edge or the preview coming up mid-glide moves nothing: the box is in the same place
                int px = area[0] + 37;
                int py = area[1] + 11;
                int[] want = HudLayout.box(px, py, size, area);
                for (int bits = 0; bits < 8; bits++) {
                    int[] w = HudLayout.windowAt((bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0, px, py, size, area);
                    eq(want[0], w[0] + w[4]);
                    eq(want[1], w[1] + w[5]);
                    eq(want[2], bits == 0 ? w[2] : want[2]);
                }
            }
        }
    }

    /* ------------------------------------------------------------------ D */

    private static Map<String, Object> oldStored(int xPct, int yPct, int size, int[] in) {
        Map<String, Object> m = new HashMap<>();
        m.put(SettingsCodec.HUD_X, xPct);
        m.put(SettingsCodec.HUD_Y, yPct);
        m.put(SettingsCodec.HUD_SIZE, size);
        m.put(SettingsCodec.HUD_INSET_LEFT, in[0]);
        m.put(SettingsCodec.HUD_INSET_TOP, in[1]);
        m.put(SettingsCodec.HUD_INSET_RIGHT, in[2]);
        m.put(SettingsCodec.HUD_INSET_BOTTOM, in[3]);
        return m;
    }

    static void oldDefaultsKept() throws Exception {
        Map<String, Object> m = oldStored(7, 50, 45, new int[] {110, 20, 108, 156});
        eq(Arrays.asList(110, 20, 108, 156), Arrays.asList(HudPlaces.insets(m)[0], HudPlaces.insets(m)[1], HudPlaces.insets(m)[2], HudPlaces.insets(m)[3]));
        Mem mem = new Mem();
        mem.m.putAll(m);
        mem.write(HudPlaces.migration(m));
        eq(Arrays.asList(7, 50), Arrays.asList(HudPlaces.percent(mem.m)[0], HudPlaces.percent(mem.m)[1]));
        eq(Arrays.asList(110, 20, 108, 156), Arrays.asList(HudPlaces.insets(mem.m)[0], HudPlaces.insets(mem.m)[1], HudPlaces.insets(mem.m)[2], HudPlaces.insets(mem.m)[3]));
    }

    static void migration() throws Exception {
        int[][] insets = {{110, 20, 108, 156}, {0, 0, 0, 0}, {300, 300, 300, 300}, {110, 300, 108, 300}};
        int cases = 0;
        for (int x : new int[] {0, 7, 50, 100}) {
            for (int y : new int[] {0, 7, 50, 100}) {
                for (int size : new int[] {10, 45, 60, 100}) {
                    for (int[] in : insets) {
                        Map<String, Object> m = oldStored(x, y, size, in);
                        int[] area = HudPlaces.area(m);
                        // What the old code drew: the box from the percentages
                        int[] old = HudLayout.window(false, false, x, y, size, area);
                        // What the new code draws from the same stored values (before and after the conversion is written)
                        Mem mem = new Mem();
                        mem.m.putAll(m);
                        int[] before = HudPlaces.box(m, HudMode.STANDARD);
                        eq(old[0], before[0]);
                        eq(old[1], before[1]);
                        mem.write(HudPlaces.migration(m));
                        int[] now = HudPlaces.box(mem.m, HudMode.STANDARD);
                        int[] win = HudLayout.windowAt(false, false, false, now[0], now[1], size, area);
                        check(Arrays.equals(old, win), "0 px change at " + x + "/" + y + " size " + size + " insets " + Arrays.toString(in) + ": "
                                + Arrays.toString(old) + " vs " + Arrays.toString(win));
                        // D2: the second read converts nothing, and later insets do not change the pixel place
                        check(HudPlaces.migration(mem.m).isEmpty(), "converted once");
                        mem.insets(110, 20, 108, 156);
                        int[] again = HudPlaces.stored(mem.m, HudMode.STANDARD);
                        eq(Arrays.asList(now[0], now[1]), Arrays.asList(again[0], again[1]));
                        cases++;
                    }
                }
            }
        }
        check(cases == 4 * 4 * 4 * 4, "all cases ran");
        // D9: an old area smaller than the sign: 100 % in an area 60 px high, drawn the same
        Map<String, Object> small = oldStored(50, 50, 100, new int[] {110, 300, 108, 300});
        int[] area = HudPlaces.area(small);
        eq(60, area[3]);
        int[] old = HudLayout.window(false, false, 50, 50, 100, area);
        eq(60, old[2]);
        int[] b = HudPlaces.box(small, HudMode.STANDARD);
        eq(60, b[2]);
        eq(old[0], b[0]);
        eq(old[1], b[1]);
        // A fresh install converts the default seed: 0 % across and 36 % down of the default area at 45 %
        Map<String, Object> fresh = new HashMap<>();
        int[] seed = HudPlaces.migration(fresh).isEmpty() ? null : new int[] {(Integer) HudPlaces.migration(fresh).get(HudMode.STANDARD.keys[0]),
            (Integer) HudPlaces.migration(fresh).get(HudMode.STANDARD.keys[1])};
        eq(Arrays.asList(seedX(), seedY()), Arrays.asList(seed[0], seed[1]));
        // The percentage the HUD page shows comes back from the pixels
        Map<String, Object> m = oldStored(35, 20, 60, new int[] {110, 20, 108, 156});
        Mem mem = new Mem();
        mem.m.putAll(m);
        mem.write(HudPlaces.migration(m));
        eq(Arrays.asList(35, 20), Arrays.asList(HudPlaces.percent(mem.m)[0], HudPlaces.percent(mem.m)[1]));
        // The page's slider path writes pixels and no longer the old percentage keys
        Map<String, Object> w = HudPlaces.setPercent(mem.m, 35, 20, 60);
        check(!w.containsKey(SettingsCodec.HUD_X) && !w.containsKey(SettingsCodec.HUD_Y), "no percentage keys written");
        eq(mem.m.get(HudMode.STANDARD.keys[0]), w.get(HudMode.STANDARD.keys[0]));
        eq(mem.m.get(HudMode.STANDARD.keys[1]), w.get(HudMode.STANDARD.keys[1]));
        // A size change alone never nudges the sign
        Map<String, Object> bigger = HudPlaces.setPercent(mem.m, 35, 20, 70);
        int[] was = HudPlaces.box(mem.m, HudMode.STANDARD);
        Mem after = new Mem();
        after.m.putAll(mem.m);
        after.write(bigger);
        int[] now = HudPlaces.box(after.m, HudMode.STANDARD);
        near(was[0] + was[2] / 2.0, now[0] + now[2] / 2.0, 1.0, "centre across kept");
        near(was[1] + was[2] / 2.0, now[1] + now[2] / 2.0, 1.0, "centre down kept");
    }

    /** S142, L11a: the Standard seed, Across 0 %, Down 36 % of the default area at the default size (the ring 94 px down). */
    private static int seedX() {
        return HudLayout.left(0, Theme.HUD_DEFAULT_SIZE, HudLayout.area(110, 0, 112, 138));
    }

    private static int seedY() {
        return HudLayout.top(Theme.HUD_Y_PRESET, Theme.HUD_DEFAULT_SIZE, HudLayout.area(110, 0, 112, 138));
    }

    /** Reset's place for a mode in the default area (CP50). */
    private static int[] resetAt(HudMode mode) {
        return HudPlaces.seed(new HashMap<String, Object>(), HudLayout.area(110, 0, 112, 138), mode);
    }

    private static void near(double expected, double actual, double tol, String what) {
        if (Math.abs(expected - actual) > tol) {
            throw new AssertionError(what + ": expected " + expected + " +/- " + tol + " but was " + actual);
        }
    }

    static void places() throws Exception {
        // D3: Dynamic and Navigation follow Standard until placed
        Mem m = base();
        int[] std = HudPlaces.box(m.m, HudMode.STANDARD);
        eq(Arrays.asList(186, 105), Arrays.asList(std[0], std[1]));
        for (HudMode mode : new HudMode[] {HudMode.DYNAMIC, HudMode.NAVIGATION}) {
            check(!HudPlaces.placed(m.m, mode), mode + " unplaced");
            check(Arrays.equals(std, HudPlaces.box(m.m, mode)), mode + " follows Standard");
        }
        m.place(HudMode.STANDARD, 300, 60);
        check(Arrays.equals(HudPlaces.box(m.m, HudMode.STANDARD), HudPlaces.box(m.m, HudMode.DYNAMIC)), "Dynamic follows Standard's move");
        // The first drag in Dynamic places it; Standard and Navigation stay
        Clock clock = new Clock();
        HudModes modes = new HudModes();
        LayoutModel lm = model(m, modes, clock);
        lm.choose(HudMode.DYNAMIC);
        clock.t += 500;
        int[] b = lm.shown();
        Map<String, Object> snap = m.snapshot(HudMode.DYNAMIC.keys[0], HudMode.DYNAMIC.keys[1]);
        check(lm.down(cx(b), cy(b)), "took the sign");
        lm.move(cx(b) + 300, cy(b) + 50);
        LayoutModel.Entry e = lm.up();
        check(e != null, "the drag is an entry");
        check(HudPlaces.placed(m.m, HudMode.DYNAMIC), "Dynamic is placed now");
        eq(Arrays.asList(b[0] + 300, b[1] + 50), Arrays.asList(HudPlaces.stored(m.m, HudMode.DYNAMIC)[0], HudPlaces.stored(m.m, HudMode.DYNAMIC)[1]));
        check(!HudPlaces.placed(m.m, HudMode.NAVIGATION), "Navigation still unplaced");
        eq(Arrays.asList(300, 60), Arrays.asList(HudPlaces.stored(m.m, HudMode.STANDARD)[0], HudPlaces.stored(m.m, HudMode.STANDARD)[1]));
        // Undo of that first drag: the keys go back to absent, so Dynamic is unplaced again
        m.m.keySet().removeAll(Arrays.asList(HudMode.DYNAMIC.keys));
        for (Map.Entry<String, Object> s : snap.entrySet()) {
            if (s.getValue() != null) {
                m.m.put(s.getKey(), s.getValue());
            }
        }
        check(!HudPlaces.placed(m.m, HudMode.DYNAMIC), "Undo of the first drag: unplaced");
        check(Arrays.equals(HudPlaces.box(m.m, HudMode.STANDARD), HudPlaces.box(m.m, HudMode.DYNAMIC)), "and following Standard");
        // D4: Reset on Standard: Standard to the seed, the placed modes stay; on Dynamic: unplaced, Standard stays
        m = base().place(HudMode.STANDARD, 500, 60).place(HudMode.DYNAMIC, 700, 100).place(HudMode.NAVIGATION, 900, 120).insets(0, 0, 0, 0);
        modes = new HudModes();
        lm = model(m, modes, clock);
        LayoutModel.Entry reset = lm.prepareReset();
        check(reset != null, "something to reset");
        eq(HudMode.STANDARD, reset.mode);
        lm.commit(reset);
        eq(Arrays.asList(resetAt(HudMode.STANDARD)[0], resetAt(HudMode.STANDARD)[1]), Arrays.asList(HudPlaces.stored(m.m, HudMode.STANDARD)[0], HudPlaces.stored(m.m, HudMode.STANDARD)[1]));
        eq(Arrays.asList(700, 100), Arrays.asList(HudPlaces.stored(m.m, HudMode.DYNAMIC)[0], HudPlaces.stored(m.m, HudMode.DYNAMIC)[1]));
        eq(Arrays.asList(900, 120), Arrays.asList(HudPlaces.stored(m.m, HudMode.NAVIGATION)[0], HudPlaces.stored(m.m, HudMode.NAVIGATION)[1]));
        eq(Arrays.asList(110, 0, 112, 138), Arrays.asList(HudPlaces.insets(m.m)[0], HudPlaces.insets(m.m)[1], HudPlaces.insets(m.m)[2], HudPlaces.insets(m.m)[3]));
        check(lm.prepareReset() == null, "nothing left to reset");
        lm.choose(HudMode.DYNAMIC);
        LayoutModel.Entry resetDyn = lm.prepareReset();
        check(resetDyn != null, "Dynamic is placed: reset has work");
        lm.commit(resetDyn);
        eq(Arrays.asList(resetAt(HudMode.DYNAMIC)[0], resetAt(HudMode.DYNAMIC)[1]), Arrays.asList(HudPlaces.stored(m.m, HudMode.DYNAMIC)[0], HudPlaces.stored(m.m, HudMode.DYNAMIC)[1]));   // CP50: Reset puts the mode at its own default place
        eq(Arrays.asList(900, 120), Arrays.asList(HudPlaces.stored(m.m, HudMode.NAVIGATION)[0], HudPlaces.stored(m.m, HudMode.NAVIGATION)[1]));
        eq(Arrays.asList(resetAt(HudMode.STANDARD)[0], resetAt(HudMode.STANDARD)[1]), Arrays.asList(HudPlaces.stored(m.m, HudMode.STANDARD)[0], HudPlaces.stored(m.m, HudMode.STANDARD)[1]));
        // The global Reset leaves the HUD's place (K7); Speed limit > HUD's Reset does not reset the sign's place either: places are put back on Layout (SS3)
        List<String> resetKeys = Arrays.asList(SettingsCodec.RESET_KEYS);
        List<String> section = Arrays.asList(SectionKeys.of(SettingsPages.SPEED_HUD));
        for (HudMode mode : HudMode.values()) {
            for (String k : mode.keys) {
                check(!resetKeys.contains(k), "global Reset leaves " + k);
                check(!section.contains(k), "the HUD section Reset leaves the sign's place " + k);
            }
        }
        // Layout owns only its Car blockage switch (L4)
        eq(Arrays.asList(SettingsCodec.HUD_CAR_BLOCKAGE), Arrays.asList(SectionKeys.of(SettingsPages.LAYOUT)));
        // D5: wrong type, negative, beyond the display
        Mem w = base();
        w.m.put(HudMode.STANDARD.keys[0], "abc");
        check(HudPlaces.stored(w.m, HudMode.STANDARD) == null, "a text is not a place");
        int[] fall = HudPlaces.box(w.m, HudMode.STANDARD);
        int[] area = HudPlaces.area(w.m);
        check(inside(fall, area), "falls back inside the area");
        w.m.put(HudMode.STANDARD.keys[0], true);
        w.m.put(HudMode.STANDARD.keys[1], 2.5);
        check(HudPlaces.stored(w.m, HudMode.STANDARD) == null, "a boolean or a float is not a place");
        w.place(HudMode.STANDARD, -500, -9);
        int[] neg = HudPlaces.box(w.m, HudMode.STANDARD);
        check(inside(neg, area) && neg[0] + margin(neg, area) == Math.max(area[0], margin(neg, area)) && neg[1] + margin(neg, area) == Math.max(area[1], margin(neg, area)), "negative: the ring is cut to the area, or short of the display edge by its margin");
        w.place(HudMode.STANDARD, 99999, 77777);
        int[] big = HudPlaces.box(w.m, HudMode.STANDARD);
        check(inside(big, area) && big[0] + big[2] - margin(big, area) == Math.min(area[0] + area[2], Theme.HUD_WIDTH_PX - margin(big, area)) && big[1] + big[2] - margin(big, area) == Math.min(area[1] + area[3], Theme.HUD_HEIGHT_PX - margin(big, area)), "beyond: the ring is cut to the area, or short of the display edge by its margin");
        w.place(HudMode.DYNAMIC, 12345678, -12345678);
        check(inside(HudPlaces.box(w.m, HudMode.DYNAMIC), area), "Dynamic beyond: inside");
        w.m.put(HudMode.NAVIGATION.keys[0], "x");
        w.m.put(HudMode.NAVIGATION.keys[1], 5);
        check(!HudPlaces.placed(w.m, HudMode.NAVIGATION), "half a place is none");
        Object big64 = Long.valueOf(Long.MAX_VALUE);
        w.m.put(HudMode.STANDARD.keys[0], big64);
        check(inside(HudPlaces.box(w.m, HudMode.STANDARD), area), "a long cut to the int range stays inside");
    }

    static void resize() throws Exception {
        // D6: 45 to 100 % at the right edge, and back
        Mem m = base();
        int[] area = HudPlaces.area(m.m);
        int e45 = HudLayout.extent(45, area);
        int m45 = HudLayout.margin(45, area);
        m.place(HudMode.STANDARD, area[0] + area[2] - e45 + m45, 105);
        int[] box = HudPlaces.box(m.m, HudMode.STANDARD);
        eq(area[0] + area[2], box[0] + box[2] - m45);
        Mem big = new Mem();
        big.m.putAll(m.m);
        big.write(HudPlaces.resize(m.m, 100));
        big.size(100);
        int[] b100 = HudPlaces.box(big.m, HudMode.STANDARD);
        check(inside(b100, area), "re-clamped at 100 %");
        eq(area[0] + area[2], b100[0] + b100[2] - HudLayout.margin(100, area));
        Mem back = new Mem();
        back.m.putAll(big.m);
        back.write(HudPlaces.resize(big.m, 45));
        back.size(45);
        int[] b45 = HudPlaces.box(back.m, HudMode.STANDARD);
        check(inside(b45, area), "re-clamped back at 45 %");
        near(b100[0] + b100[2] / 2.0, b45[0] + b45[2] / 2.0, 1.0, "centre kept going back");
        // The centre is kept when it fits
        Mem mid = base().place(HudMode.STANDARD, 600, 100);
        int[] was = HudPlaces.box(mid.m, HudMode.STANDARD);
        Mem grown = new Mem();
        grown.m.putAll(mid.m);
        grown.write(HudPlaces.resize(mid.m, 60));
        grown.size(60);
        int[] now = HudPlaces.box(grown.m, HudMode.STANDARD);
        near(was[0] + was[2] / 2.0, now[0] + now[2] / 2.0, 1.0, "centre across");
        near(was[1] + was[2] / 2.0, now[1] + now[2] / 2.0, 1.0, "centre down");
        // D7: all three placed modes are re-clamped, near every edge, at every size
        for (int size : new int[] {10, 30, 45, 70, 100}) {
            for (int[] in : new int[][] {{110, 20, 108, 156}, {0, 0, 0, 0}, {300, 100, 300, 156}}) {
                Mem s = new Mem().size(45).insets(in[0], in[1], in[2], in[3]);
                int[] a = HudPlaces.area(s.m);
                s.place(HudMode.STANDARD, a[0], a[1]).place(HudMode.DYNAMIC, a[0] + a[2], a[1] + a[3]).place(HudMode.NAVIGATION, a[0] + a[2] / 2, a[1] + a[3]);
                Mem next = new Mem();
                next.m.putAll(s.m);
                next.write(HudPlaces.resize(s.m, size));
                next.size(size);
                for (HudMode mode : HudMode.values()) {
                    check(HudPlaces.stored(next.m, mode) != null, mode + " still placed");
                    int[] bx = HudPlaces.box(next.m, mode);
                    check(inside(bx, a), mode + " inside at " + size + " insets " + Arrays.toString(in));
                    int[] st = HudPlaces.stored(next.m, mode);
                    eq(Arrays.asList(bx[0], bx[1]), Arrays.asList(st[0], st[1]));
                }
            }
        }
        // An unplaced mode stays unplaced through a size change; it follows Standard
        Mem u = base();
        u.write(HudPlaces.resize(u.m, 80));
        check(!HudPlaces.placed(u.m, HudMode.DYNAMIC) && !HudPlaces.placed(u.m, HudMode.NAVIGATION), "unplaced stays unplaced");
    }

    static void onePlacement() throws Exception {
        // Every drawing takes the box from HudLayout.box, through HudLayout.windowAt or HudPlaces.box
        String hud = flat(code("HudWindow"));
        check(hud.contains("HudLayout.windowAt(sign.look.edge,preview,guides,arrowsOn||powerOn||bsmCfg.on||bsmDemoOn,sprint.on(),motion.x(),motion.y(),motion.size(),area)"), "the window");
        check(flat(code("LayoutModel")).contains("returnHudLayout.box(Math.round(at.x),Math.round(at.y),size(),area());"), "the canvas");
        check(flat(code("HudSignMotion")).contains("returnHudLayout.box(x(),y(),sizePct,area);"), "the motion");
        check(flat(code("HudPlaces")).contains("returnHudLayout.box(p[0],p[1],size(m),area(m));"), "the stored box");
        check(flat(code("AppPrefs")).contains("returnHudPlaces.box(hudStored(),mode);"), "the drive's and the preview's box");
        // No drawing path works the box out from percentages any more
        for (String name : new String[] {"DriveService", "LayoutPage", "LayoutCanvas", "LayoutModel", "HudSignMotion"}) {
            String c = code(name);
            check(!c.contains("HudLayout.left(") && !c.contains("HudLayout.top(") && !c.contains("HudLayout.window("), name + " works the box out from a percentage");
        }
        // The same numbers, whichever way they are asked for
        Random r = new Random(170);
        for (int i = 0; i < 400; i++) {
            Mem m = new Mem().size(10 + r.nextInt(91)).insets(r.nextInt(301), r.nextInt(301), r.nextInt(301), r.nextInt(301));
            m.place(HudMode.STANDARD, r.nextInt(1500) - 30, r.nextInt(520) - 30);
            int[] area = HudPlaces.area(m.m);
            int size = HudPlaces.size(m.m);
            int[] box = HudPlaces.box(m.m, HudMode.STANDARD);
            int[] w = HudLayout.windowAt(r.nextBoolean(), r.nextBoolean(), r.nextBoolean(), HudPlaces.place(m.m, HudMode.STANDARD)[0], HudPlaces.place(m.m, HudMode.STANDARD)[1], size, area);
            eq(box[0], w[0] + w[4]);
            eq(box[1], w[1] + w[5]);
            LayoutModel lm = model(m, new HudModes(), new Clock());
            check(Arrays.equals(box, lm.shown()), "the canvas shows the HUD's box");
            check(inside(box, area), "inside");
        }
    }

    /* ------------------------------------------------------------------ E */

    static void sideLimits() throws Exception {
        // E1: the box a side stops at is the effect box: diameter x 1.648
        near(1.648, Theme.SCALE_SIGN + 2 * Theme.GLOW_WIDTH + 2 * Theme.SHAKE_AMP, 0.0005, "effect box factor");
        eq(134, HudLayout.extent(45));
        // E2: every side x sign place x size x insets
        int[][] inSets = {{0, 0, 0, 0}, {110, 20, 108, 156}, {300, 300, 300, 300}, {300, 20, 300, 156}, {110, 300, 108, 300}};
        int cases = 0;
        for (int[] in : inSets) {
            for (int size : new int[] {10, 45, 100}) {
                for (int[] at : new int[][] {{0, 0}, {500, 200}, {1300, 440}, {200, 40}, {5000, 5000}}) {
                    Mem m = new Mem().size(size).insets(in[0], in[1], in[2], in[3]);
                    int[] area = HudPlaces.area(m.m);
                    int[] b = HudLayout.box(at[0], at[1], size, area);
                    m.place(HudMode.STANDARD, b[0], b[1]);
                    for (int side = 0; side < 4; side++) {
                        // the side stops at the sign's ring, not at the box's margin (D26 fault 4)
                        int rg = HudLayout.margin(size, area);
                        int edge = side == 0 ? b[0] + rg : side == 1 ? b[1] + rg : side == 2 ? 1440 - b[0] - b[2] + rg : 480 - b[1] - b[2] + rg;
                        int span = side % 2 == 0 ? 1440 : 480;
                        int opposite = HudLayout.clampInset(HudPlaces.effectiveInsets(m.m)[(side + 2) % 4]);
                        int want = Math.max(0, Math.min(Math.min(floorStep(edge), 300), span - Theme.HUD_AREA_MIN_PX - opposite));
                        // the area never gets smaller than the sign's box (the sign would shrink as the side moved), D26 fault 4
                        want = Math.min(want, span - opposite - HudLayout.extent(size, area));
                        want = floorStep(want);
                        eq(want, HudPlaces.clampSide(m.m, side, 5000));
                        eq(0, HudPlaces.clampSide(m.m, side, -40));
                        // The sign moves 0 px when the side is set to any value
                        for (int v : new int[] {0, 40, want, 5000}) {
                            Mem n = new Mem();
                            n.m.putAll(m.m);
                            n.write(HudPlaces.sideWrites(m.m, side, v));
                            int[] nb = HudPlaces.box(n.m, HudMode.STANDARD);
                            // (a sign cut to an area smaller than itself grows back to its size when the area does, and that can move its corner: D9)
                            check(b[2] < HudLayout.extent(size) || Arrays.equals(b, nb), "sign moved: side " + side + " to " + v + " insets " + Arrays.toString(in)
                                    + " size " + size + " at " + Arrays.toString(at));
                        }
                        cases++;
                    }
                }
            }
        }
        check(cases == 5 * 3 * 5 * 4, "E2 matrix ran: " + cases);
        // E8 (D26 fault 4: the ring is 26 px inside the 134 px box at size 45): the sign's ring edge on an odd pixel: left stops at 212, never 214
        Mem odd = base().place(HudMode.STANDARD, 187, 105);
        eq(212, HudPlaces.clampSide(odd.m, 0, 400));
        Mem right = base().place(HudMode.STANDARD, 1100, 105);   // the ring ends at 1208: room 232
        eq(232, HudPlaces.clampSide(right.m, 2, 300));
        Mem oddRight = base().place(HudMode.STANDARD, 1101, 105);   // room 231: stops at 230, never 232
        eq(230, HudPlaces.clampSide(oddRight.m, 2, 300));
        Mem oddTop = base().place(HudMode.STANDARD, 500, 135);   // ring top at 161: stops at 160
        eq(160, HudPlaces.clampSide(oddTop.m, 1, 300));
    }

    private static int[] drag(LayoutModel lm, float fromX, float fromY, float toX, float toY) {
        check(lm.down(fromX, fromY), "took something at " + fromX + "," + fromY);
        int steps = 20;
        for (int i = 1; i <= steps; i++) {
            lm.move(fromX + (toX - fromX) * i / steps, fromY + (toY - fromY) * i / steps);
        }
        lm.up();
        return HudPlaces.insets(lm.read());
    }

    static void dragRules() throws Exception {
        // E3: size 10, sign at the bottom: the top side stops at 264 and no other side moves
        Mem m = new Mem().size(10).insets(110, 20, 108, 156);
        int[] area = HudPlaces.area(m.m);
        int e = HudLayout.extent(10, area);
        eq(30, e);
        m.place(HudMode.STANDARD, 500, area[1] + area[3] - e);
        LayoutModel lm = model(m, new HudModes(), new Clock());
        int[] ins = drag(lm, 900, 20, 900, 400);
        eq(Arrays.asList(110, 264, 108, 156), Arrays.asList(ins[0], ins[1], ins[2], ins[3]));
        int[] area2 = HudPlaces.area(m.m);
        eq(area[1] + area[3], area2[1] + area2[3]);
        // E4: Standard at 110, Dynamic at 700; drag L to 400 editing Dynamic: no placed mode's sign is outside
        Mem two = base().place(HudMode.STANDARD, 110, 105).place(HudMode.DYNAMIC, 700, 105);
        HudModes modes = new HudModes();
        LayoutModel dyn = model(two, modes, new Clock());
        dyn.choose(HudMode.DYNAMIC);
        eq(HudMode.DYNAMIC, dyn.mode());
        dyn.sync();
        int[] after = drag(dyn, 110, 30, 400, 30);
        eq(110 + 26, after[0]);
        // The other way round: the sign on the right, Dynamic on the left: drag R in from the right
        Mem rl = base().place(HudMode.STANDARD, 1100, 105).place(HudMode.NAVIGATION, 300, 105);
        LayoutModel nav = model(rl, new HudModes(), new Clock());
        nav.choose(HudMode.NAVIGATION);
        nav.sync();
        int[] ia = drag(nav, 1332, 30, 700, 30);
        eq(floorStep(1440 - 1100 - 134 + 26), ia[2]);
        // E5: the HUD area page's slider takes the very same stop as the canvas
        for (int side = 0; side < 4; side++) {
            Mem s = base().place(HudMode.STANDARD, 400, 150).place(HudMode.DYNAMIC, 800, 200);
            LayoutModel c = model(s, new HudModes(), new Clock());
            int[] a = HudPlaces.area(s.m);
            float x = side == 0 ? a[0] : side == 2 ? a[0] + a[2] : 300;   // 300: clear of the power bar, which sits over the bottom line at 490 to 850
            float y = side == 1 ? a[1] : side == 3 ? a[1] + a[3] : 30;
            float tx = side == 0 ? 1000 : side == 2 ? 300 : 300;
            float ty = side == 1 ? 450 : side == 3 ? 30 : 30;
            int[] got = drag(c, x, y, tx, ty);
            eq(HudPlaces.clampSide(s.m, side, side == 0 ? 1000 : side == 2 ? 1140 : side == 1 ? 450 : 450), got[side]);
        }
        check(flat(code("AppPrefs")).contains("writeHud(HudPlaces.sideWrites(hudStored(),side,value));"), "the slider's stop is HudPlaces.clampSide, through sideWrites");
        check(flat(code("HudPage")).contains("prefs.setHudInset(side,(int)value);"), "the HUD area page's slider uses it");
        // E6: the sign dragged off the canvas, at sizes 10 and 100
        for (int size : new int[] {10, 100}) {
            Mem o = new Mem().size(size).insets(110, 20, 108, 156);
            o.place(HudMode.STANDARD, 400, 150);
            LayoutModel c = model(o, new HudModes(), new Clock());
            int[] b = c.shown();
            int[] a = c.area();
            c.touch(10);
            check(c.down(b[0] + b[2] / 2f, b[1] + b[2] / 2f), "took the sign");
            for (float[] to : new float[][] {{-500, -500}, {5000, 5000}, {-500, 5000}, {5000, -500}, {720, 240}}) {
                c.move(to[0], to[1]);
                check(inside(HudPlaces.box(o.m, HudMode.STANDARD), a), "inside after a drag to " + Arrays.toString(to) + " size " + size);
                int[] st = HudPlaces.stored(o.m, HudMode.STANDARD);
                check(st[0] + margin(HudPlaces.box(o.m, HudMode.STANDARD), a) >= a[0] && st[1] + margin(HudPlaces.box(o.m, HudMode.STANDARD), a) >= a[1], "stored place is inside too (its ring)");
            }
            c.up();
        }
        // E7: 100 % in 304 px of height: 7 px of travel, one pixel per pixel, no jitter
        Mem tall = new Mem().size(100).insets(110, 20, 108, 156);
        int[] ta = HudPlaces.area(tall.m);
        eq(304, ta[3]);
        eq(297, HudLayout.extent(100, ta));
        tall.place(HudMode.STANDARD, 500, 20);
        LayoutModel tm = model(tall, new HudModes(), new Clock());
        check(tm.down(500 + 148, 20 + 148), "took the big sign");
        int lastY = 20;
        for (int d = 0; d <= 12; d++) {
            tm.move(500 + 148, 20 + 148 + d);
            int y = HudPlaces.stored(tall.m, HudMode.STANDARD)[1];
            check(y >= lastY && y - lastY <= 1, "no jitter at step " + d + ": " + lastY + " to " + y);
            lastY = y;
        }
        eq(32, lastY);   // L11, D26 fault 4: the box may pass the area by its margin, so the 12 px move is all travel
        tm.up();
    }

    static void labelsSqueezed() throws Exception {
        // E10: the sides squeezed to the sign at 10 % and 100 %: the four label rows are in order and never overlap
        for (int size : new int[] {10, 100}) {
            for (int[] at : new int[][] {{110, 20}, {500, 150}, {1200, 300}, {110, 300}}) {
                Mem m = new Mem().size(size).insets(0, 0, 0, 0);
                int[] full = HudPlaces.area(m.m);
                int[] b = HudLayout.box(at[0], at[1], size, full);
                m.place(HudMode.STANDARD, b[0], b[1]);
                int[] in = new int[4];
                for (int side = 0; side < 4; side++) {
                    in[side] = HudPlaces.clampSide(m.m, side, 300);
                }
                int[] area = HudLayout.area(in[0], in[1], in[2], in[3]);
                check(inside(HudLayout.box(b[0], b[1], size, area), area) || area[2] <= 0, "the sign is inside the squeezed area");
                float[] rows = HudLayout.guideBaselines(area, Theme.HUD_GUIDE_PX, Theme.HUD_GUIDE_LABEL_GAP_PX, -Theme.HUD_GUIDE_TEXT_PX * 0.9f, Theme.HUD_GUIDE_TEXT_PX * 0.25f);
                for (int i = 1; i < 4; i++) {
                    check(rows[i] - rows[i - 1] >= Theme.HUD_GUIDE_TEXT_PX * 1.15f, "rows overlap: " + Arrays.toString(rows) + " area " + Arrays.toString(area));
                }
                String[] labels = {HudLayout.guideLabel("L", in[0], area[0]), HudLayout.guideLabel("R", in[2], 1440 - area[0] - area[2]),
                    HudLayout.guideLabel("T", in[1], area[1]), HudLayout.guideLabel("B", in[3], 480 - area[1] - area[3])};
                String[] text = new String[8];
                float[] x = new float[8];
                float[] base = new float[8];
                HudLayout.guideTexts(labels, 0, 1440, rows, text, x, base);
                eq(8, text.length);
                for (String s : text) {
                    check(s != null, "a label for each place");
                }
            }
        }
    }

    /* ------------------------------------------------------------------ C */

    static void carAndTouch() throws Exception {
        // C1: the car flips during a sign drag: the page keeps editing its mode, nothing glides under the finger
        Mem m = base();
        HudModes modes = new HudModes();
        Moves moves = new Moves();
        Clock clock = new Clock();
        LayoutModel lm = model(m, modes, clock);
        modes.listen(moves);
        int[] b = lm.shown();
        check(lm.down(cx(b), cy(b)), "took the sign");
        lm.move(cx(b) + 100, cy(b));
        modes.onRead("1");
        eq(HudMode.STANDARD, lm.mode());
        lm.move(cx(b) + 200, cy(b));
        eq(b[0] + 200, HudPlaces.stored(m.m, HudMode.STANDARD)[0]);
        eq(0, moves.seen.size());
        LayoutModel.Entry e = lm.up();
        check(e != null && e.mode == HudMode.STANDARD, "the entry is Standard's");
        eq(HudMode.DYNAMIC, modes.car());
        // C2: the car flips during a side drag: the stop point is unchanged
        Mem a = base().place(HudMode.STANDARD, 400, 150);
        Mem a2 = base().place(HudMode.STANDARD, 400, 150);
        HudModes m1 = new HudModes();
        HudModes m2 = new HudModes();
        LayoutModel l1 = model(a, m1, clock);
        LayoutModel l2 = model(a2, m2, clock);
        check(l1.down(110, 30), "side 1");
        check(l2.down(110, 30), "side 2");
        l1.move(300, 30);
        l2.move(300, 30);
        m2.onRead("1");
        l1.move(600, 30);
        l2.move(600, 30);
        m2.onRead("0");
        l1.move(900, 30);
        l2.move(900, 30);
        l1.up();
        l2.up();
        eq(HudPlaces.insets(a.m)[0], HudPlaces.insets(a2.m)[0]);
        // C3: the car flips on the page, Navigation chosen: the page keeps Navigation
        Mem n = base();
        HudModes mn = new HudModes();
        LayoutModel ln = model(n, mn, clock);
        ln.choose(HudMode.NAVIGATION);
        mn.onRead("1");
        eq(HudMode.NAVIGATION, ln.mode());
        eq(HudMode.NAVIGATION, mn.shown());
        mn.onRead("0");
        eq(HudMode.NAVIGATION, mn.shown());
        // C5: choosing a mode is view only: nothing stored, no entry
        Mem c5 = base();
        LayoutModel l5 = model(c5, new HudModes(), clock);
        int writes = c5.writes;
        Map<String, Object> keep = new HashMap<>(c5.m);
        l5.choose(HudMode.DYNAMIC);
        l5.choose(HudMode.NAVIGATION);
        l5.choose(HudMode.STANDARD);
        eq(writes, c5.writes);
        eq(keep, c5.m);
        check(l5.last() == null, "no Undo entry");
        // C4 (L12): the page jumps to the chosen mode's place, a tap on the sign stores nothing, and a drag starts from the place shown
        Mem c4 = base().place(HudMode.DYNAMIC, 800, 105);
        HudModes m4 = new HudModes();
        Clock k4 = new Clock();
        LayoutModel l4 = model(c4, m4, k4);
        l4.choose(HudMode.DYNAMIC);
        k4.t += 200;
        int[] shown = l4.shown();
        eq(800, shown[0]);
        int w4 = c4.writes;
        check(l4.down(cx(shown), cy(shown)), "tapped the sign in motion");
        check(l4.up() == null, "a tap is no entry");
        eq(Arrays.asList(800, 105), Arrays.asList(HudPlaces.stored(c4.m, HudMode.DYNAMIC)[0], HudPlaces.stored(c4.m, HudMode.DYNAMIC)[1]));
        eq(shown[0], l4.shown()[0]);
        check(l4.down(cx(shown), cy(shown)), "grabbed it again");
        l4.move(cx(shown) + 50, cy(shown));
        eq(shown[0] + 50, HudPlaces.stored(c4.m, HudMode.DYNAMIC)[0]);
        l4.up();
        check(w4 <= c4.writes, "writes counted");
        // C6: leaving the page returns the HUD to the car's mode with one glide; the border goes in the same call (HF1)
        Mem c6 = base();
        HudModes m6 = new HudModes();
        LayoutModel l6 = model(c6, m6, clock);
        m6.onRead("1");
        l6.choose(HudMode.NAVIGATION);
        Moves mv = new Moves();
        m6.listen(mv);
        l6.close();
        eq(Arrays.asList(HudModes.Move.GLIDE), mv.seen);
        eq(HudMode.DYNAMIC, m6.shown());
        check(!flat(code("LayoutPage")).contains("Anim.after("), "HF1: no timer keeps the border after leaving");
        // Leaving while the car's mode is the one edited moves nothing
        Mem c7 = base();
        HudModes m7 = new HudModes();
        LayoutModel l7 = model(c7, m7, clock);
        Moves mv7 = new Moves();
        m7.listen(mv7);
        l7.close();
        eq(0, mv7.seen.size());
    }

    /* ------------------------------------------------------------------ F */

    /** The Undo series as the page drives it, over a Mem: begin takes the snapshot, undo puts the first values back. */
    private static final class Pill {
        final Clock clock = new Clock();
        final UndoSeries series = new UndoSeries(clock, Theme.TOAST_MS, new UndoWindow.Timer() {
            @Override
            public void after(long ms) {
            }

            @Override
            public void cancel() {
            }
        });
        final Mem mem;

        Pill(Mem mem) {
            this.mem = mem;
        }

        void begin(LayoutModel lm) {
            Map<String, Object> now = new HashMap<>(mem.m);
            series.changing(lm.owner(), now, lm.dragKeys());
            series.hold();
        }

        void lift() {
            series.release();
        }

        void undo() {
            Map<String, Object> back = series.undo();
            if (back != null) {
                for (Map.Entry<String, Object> e : back.entrySet()) {
                    if (e.getValue() == null) {
                        mem.m.remove(e.getKey());
                    } else {
                        mem.m.put(e.getKey(), e.getValue());
                    }
                }
            }
        }
    }

    static void undoRules() throws Exception {
        // F1: drag Standard, choose Dynamic, drag Dynamic within 6 s, Undo: only the Dynamic drag reverts
        Mem m = base();
        HudModes modes = new HudModes();
        Clock clock = new Clock();
        LayoutModel lm = model(m, modes, clock);
        Pill pill = new Pill(m);
        int[] b = lm.shown();
        check(lm.down(cx(b), cy(b)), "Standard sign");
        pill.begin(lm);   // the page calls dragBegin once per drag, right after the touch is taken
        lm.move(cx(b) + 100, cy(b));
        LayoutModel.Entry e1 = lm.up();
        pill.lift();
        check(e1 != null, "Standard's drag is an entry");
        int[] std = HudPlaces.stored(m.m, HudMode.STANDARD);
        eq(b[0] + 100, std[0]);
        clock.t += 2000;
        lm.choose(HudMode.DYNAMIC);
        clock.t += 500;
        int[] d = lm.shown();
        check(lm.down(cx(d), cy(d)), "Dynamic sign");
        pill.begin(lm);
        lm.move(cx(d) + 200, cy(d) + 50);
        LayoutModel.Entry e2 = lm.up();
        pill.lift();
        check(e2 != null && e2.mode == HudMode.DYNAMIC, "Dynamic's drag is an entry");
        check(HudPlaces.placed(m.m, HudMode.DYNAMIC), "Dynamic placed");
        pill.undo();
        check(!HudPlaces.placed(m.m, HudMode.DYNAMIC), "Undo took back the Dynamic drag");
        eq(Arrays.asList(std[0], std[1]), Arrays.asList(HudPlaces.stored(m.m, HudMode.STANDARD)[0], HudPlaces.stored(m.m, HudMode.STANDARD)[1]));
        // F2: a drag that changed nothing is no entry (so no pill); the pill is shown by dragLift only for a change
        LayoutModel same = model(base(), new HudModes(), clock);
        int[] sb = same.shown();
        check(same.down(cx(sb), cy(sb)), "took");
        same.move(cx(sb) + 50, cy(sb) + 50);
        same.move(cx(sb), cy(sb));
        check(same.up() == null, "out and back is no entry");
        Mem tapOnly = base();
        LayoutModel tap = model(tapOnly, new HudModes(), clock);
        int[] tb = tap.shown();
        check(tap.down(cx(tb), cy(tb)), "took");
        check(tap.up() == null, "a tap is no entry");
        check(flat(code("Widgets")).contains("voiddragLift(Stringwhat,booleanchanged){series.release();if(changed){showBar(what);}}"), "the pill shows once, on the lift, only for a change");
        check(flat(code("LayoutPage")).contains("widgets.dragLift(entry==null?\"\":entry.label,entry!=null);"), "the page passes whether it changed");
        check(!flat(code("LayoutPage")).contains("showBar"), "the page never shows the pill during a drag");
        check(flat(code("Widgets")).contains("voiddragBegin(Objectowner,String...keys){hidePill();series.changing(owner,prefs.snapshot(),keys);series.hold();}"), "a pill left up from another setting hides when the drag starts");
        // An unplaced mode dragged out and back is still unplaced
        Mem un = base();
        LayoutModel lu = model(un, new HudModes(), clock);
        lu.choose(HudMode.DYNAMIC);
        clock.t += 500;
        int[] ub = lu.shown();
        check(lu.down(cx(ub), cy(ub)), "took");
        lu.move(cx(ub) + 190, cy(ub) + 90);
        lu.move(cx(ub), cy(ub));
        check(lu.up() == null, "no entry");
        check(!HudPlaces.placed(un.m, HudMode.DYNAMIC), "still unplaced");
        // F3: Standard's pill up, choose Dynamic, Undo: Standard's keys back, the canvas shows Standard
        Mem s3 = base();
        HudModes m3 = new HudModes();
        LayoutModel l3 = model(s3, m3, clock);
        Pill p3 = new Pill(s3);
        int[] b3 = l3.shown();
        check(l3.down(cx(b3), cy(b3)), "took");
        p3.begin(l3);
        l3.move(cx(b3) + 300, cy(b3));
        check(l3.up() != null, "entry");
        p3.lift();
        l3.choose(HudMode.DYNAMIC);
        eq(HudMode.DYNAMIC, l3.mode());
        p3.undo();
        eq(HudMode.STANDARD, l3.undone());
        eq(HudMode.STANDARD, l3.mode());
        eq(HudMode.STANDARD, m3.shown());
        eq(186, HudPlaces.stored(s3.m, HudMode.STANDARD)[0]);
        check(Arrays.equals(HudPlaces.box(s3.m, HudMode.STANDARD), l3.shown()), "the canvas shows Standard where it was put back");
        check(l3.undone() == null, "nothing more to undo");
        // F4: a side drag is one entry holding the inset and the sign keys
        Mem s4 = base();
        LayoutModel l4 = model(s4, new HudModes(), clock);
        check(l4.down(110, 30), "took the left side");
        LayoutModel.Entry e4 = null;
        List<String> keys = Arrays.asList(l4.dragKeys());
        check(keys.contains(SettingsCodec.HUD_INSET_LEFT), "the inset key");
        check(keys.contains(HudMode.STANDARD.keys[0]) && keys.contains(HudMode.STANDARD.keys[1]), "and the sign's keys");
        l4.move(60, 30);
        l4.move(20, 30);
        e4 = l4.up();
        check(e4 != null, "one entry");
        eq(20, HudPlaces.insets(s4.m)[0]);
        // F4b: a side drag starts from a sign place that is stored outside the area; Undo brings back that stored place, not the one made to match the drawing
        Mem stale = base().place(HudMode.STANDARD, 1400, 105);
        LayoutModel sl = model(stale, new HudModes(), new Clock());
        int[] was = HudPlaces.stored(stale.m, HudMode.STANDARD);
        int[] drawn = HudPlaces.box(stale.m, HudMode.STANDARD);
        check(was[0] != drawn[0], "the stored place is outside the area");
        Map<String, Object> keysBefore = new HashMap<>(stale.m);
        int[] sa = HudPlaces.area(stale.m);
        check(sl.down(700, sa[1]), "took the top side");
        Pill sp = new Pill(stale);
        sp.begin(sl);
        sl.move(700, sa[1] + 40);
        sl.up();
        sp.lift();
        check(!HudPlaces.stored(stale.m, HudMode.STANDARD).equals(was) && HudPlaces.stored(stale.m, HudMode.STANDARD)[0] == drawn[0], "the drag made the place match the drawing");
        sp.undo();
        eq(keysBefore, stale.m);
        // F5: the pill text names the mode
        for (HudMode mode : HudMode.values()) {
            Mem s5 = base();
            LayoutModel l5 = model(s5, new HudModes(), clock);
            l5.choose(mode);
            clock.t += 500;
            int[] b5 = l5.shown();
            check(l5.down(cx(b5), cy(b5)), "took");
            l5.move(cx(b5) + 70, cy(b5));
            LayoutModel.Entry e5 = l5.up();
            check(e5.label.contains(mode.label) && e5.label.contains("sign"), "sign pill names " + mode + ": " + e5.label);
            Mem s6 = base();
            LayoutModel l6 = model(s6, new HudModes(), clock);
            l6.choose(mode);
            check(l6.down(110, 30), "took side");
            l6.move(40, 30);
            LayoutModel.Entry e6 = l6.up();
            check(e6.label.contains(mode.label) && e6.label.contains("area"), "area pill names " + mode + ": " + e6.label);
        }
        // F6: the car flips while a pill is up, then Undo: the entry's own mode comes back
        Mem s7 = base();
        HudModes m7 = new HudModes();
        LayoutModel l7 = model(s7, m7, clock);
        int[] b7 = l7.shown();
        check(l7.down(cx(b7), cy(b7)), "took");
        l7.move(cx(b7) + 80, cy(b7));
        check(l7.up() != null, "entry");
        m7.onRead("1");
        m7.onRead("0");
        m7.onRead("1");
        eq(HudMode.STANDARD, l7.undone());
        eq(HudMode.STANDARD, m7.shown());
        // F7: a car flip is never an entry and stores nothing
        Mem s8 = base();
        HudModes m8 = new HudModes();
        LayoutModel l8 = model(s8, m8, clock);
        int w8 = s8.writes;
        m8.onRead("1");
        m8.onRead("0");
        m8.onRead("!error");
        check(l8.last() == null, "no entry from a flip");
        eq(w8, s8.writes);
        check(!flat(code("HudModes")).contains("Undo") && !code("HudModeFeed").contains("Widgets"), "the mode reader knows nothing of the Undo bar");
    }

    /* ------------------------------------------------------------------ G */

    static void meterOnZones() throws Exception {
        float zone = 56;
        // G1's spot with the meter on: no sign, lines at x 300 and 1140; the meter stored flush at the left line
        Mem m = base().insets(300, 0, 300, 0);
        m.m.put(SettingsCodec.SPRINT_HUD_ON, true);
        m.m.put(SettingsCodec.HUD_ON, false);
        m.m.put(SettingsCodec.SPRINT_HUD_KEYS[HudMode.STANDARD.ordinal()][0], 300);
        m.m.put(SettingsCodec.SPRINT_HUD_KEYS[HudMode.STANDARD.ordinal()][1], 140);
        LayoutModel lm = new LayoutModel(m, new HudModes(), new Clock());
        lm.touch(zone);
        lm.open();
        int[] mb = lm.sprint();
        check(mb != null, "the meter is there");
        float cy = mb[1] + mb[3] / 2f;
        eq(LayoutModel.Part.SPRINT, lm.hit(mb[0] + mb[2] / 2f, cy));
        eq(LayoutModel.Part.SPRINT, lm.hit(300 - 1.15f * zone > 0 ? mb[0] + 1.15f * zone : mb[0] + 100, cy));
        // the meter's box wins over the side line (CP51); just outside the box the line keeps the touch
        eq(LayoutModel.Part.SPRINT, lm.hit(300 + 0.5f * zone, cy));
        eq(LayoutModel.Part.LEFT, lm.hit(300 - 0.5f * zone, cy));
        // the sign: a small sign's touch square is wider than its extent, so a spot of the meter's box can be inside it, and the sign wins there
        Mem sm = new Mem().size(10).insets(110, 20, 108, 156).place(HudMode.STANDARD, 520, 200);
        sm.m.put(SettingsCodec.SPRINT_HUD_ON, true);
        LayoutModel ls = new LayoutModel(sm, new HudModes(), new Clock());
        ls.touch(2.5f * zone);   // a high-density screen: the touch square is wide
        ls.open();
        int[] sb = ls.shown();
        int[] box = ls.sprint();
        check(box != null, "the meter shows beside the small sign");
        float scx = sb[0] + sb[2] / 2f;
        float scy = sb[1] + sb[2] / 2f;
        float side = Math.max(HudLayout.diameter(ls.size(), ls.area()), 2.5f * zone);
        int both = 0;
        int meterOnly = 0;
        for (int y = box[1]; y < box[1] + box[3]; y += 2) {
            for (int x = box[0]; x < box[0] + box[2]; x += 2) {
                boolean inSign = Math.abs(x - scx) <= side / 2 && Math.abs(y - scy) <= side / 2;
                LayoutModel.Part got = ls.hit(x, y);
                if (inSign) {
                    eq(LayoutModel.Part.SIGN, got);
                    both++;
                } else if (got == LayoutModel.Part.SPRINT) {
                    meterOnly++;
                }
            }
        }
        check(meterOnly > 0, "the rest of the meter's box is the meter");
        check(both > 0, "the sign's touch square reaches the meter's box in this setup: " + both);
    }

    static void sideReach() throws Exception {
        eq(12, Theme.LAYOUT_SIDE_TOUCH_IN_DP);
        float out = 48;
        float in = 12;
        // lines at x 300 and 1140, y 200 and 700 (a tall area, so the lines are far apart)
        Mem m = base().insets(300, 200, 300, 200);
        m.m.put(SettingsCodec.HUD_ON, false);
        m.m.put(SettingsCodec.POWER_HUD, false);
        LayoutModel lm = new LayoutModel(m, new HudModes(), new Clock());
        lm.touch(out, in);
        int[] a = lm.area();
        float l = a[0];
        float t = a[1];
        float r = a[0] + a[2];
        float b = a[1] + a[3];
        float cx = l + a[2] / 2f;
        float cy = t + a[3] / 2f;
        eq(LayoutModel.Part.NONE, lm.hit(l + 30, cy));
        eq(LayoutModel.Part.LEFT, lm.hit(l + 10, cy));
        eq(LayoutModel.Part.LEFT, lm.hit(l - 40, cy));
        eq(LayoutModel.Part.NONE, lm.hit(l - 55, cy));
        eq(LayoutModel.Part.NONE, lm.hit(r - 30, cy));
        eq(LayoutModel.Part.RIGHT, lm.hit(r - 10, cy));
        eq(LayoutModel.Part.RIGHT, lm.hit(r + 40, cy));
        eq(LayoutModel.Part.NONE, lm.hit(r + 55, cy));
        eq(LayoutModel.Part.NONE, lm.hit(cx, t + 30));
        eq(LayoutModel.Part.TOP, lm.hit(cx, t + 10));
        eq(LayoutModel.Part.TOP, lm.hit(cx, t - 40));
        eq(LayoutModel.Part.NONE, lm.hit(cx, t - 55));
        eq(LayoutModel.Part.NONE, lm.hit(cx, b - 30));
        eq(LayoutModel.Part.BOTTOM, lm.hit(cx, b - 10));
        eq(LayoutModel.Part.BOTTOM, lm.hit(cx, b + 40));
        eq(LayoutModel.Part.NONE, lm.hit(cx, b + 55));
        // the sprint meter wins over a side when touched on its box
        Mem sm = base().insets(300, 0, 300, 0);
        sm.m.put(SettingsCodec.HUD_ON, false);
        sm.m.put(SettingsCodec.POWER_HUD, false);
        sm.m.put(SettingsCodec.SPRINT_HUD_ON, true);
        sm.m.put(SettingsCodec.SPRINT_HUD_KEYS[HudMode.STANDARD.ordinal()][0], 500);
        sm.m.put(SettingsCodec.SPRINT_HUD_KEYS[HudMode.STANDARD.ordinal()][1], 1000);   // clamped to the bottom line
        LayoutModel ls = new LayoutModel(sm, new HudModes(), new Clock());
        ls.touch(out, in);
        ls.open();
        int[] mb = ls.sprint();
        check(mb != null, "the meter is there");
        float line = ls.area()[1] + ls.area()[3];
        float mx = mb[0] + mb[2] / 2f;
        float my = line - 5;
        check(my >= mb[1] && my <= mb[1] + mb[3], "the meter's box reaches within 12 dp of the bottom line: " + mb[1] + "+" + mb[3] + " vs " + line);
        eq(LayoutModel.Part.SPRINT, ls.hit(mx, my));
        eq(LayoutModel.Part.BOTTOM, ls.hit(mx, line + 20));
    }

    static void touchZones() throws Exception {
        eq(48, Theme.LAYOUT_SIDE_TOUCH_DP);
        // G1: 48 dp, at two font scales (the canvas is the same width, dp does not scale with the font), and other canvas widths
        for (float density : new float[] {1f, 2f, 2.5f}) {
            for (float canvas : new float[] {900f, 1219f, 1500f}) {
                float zone = LayoutModel.zoneHud(48 * density, canvas);
                Mem m = base().insets(300, 0, 300, 0);   // lines at x 300 and 1140; the top and bottom lines are 480 apart, out of reach
                LayoutModel lm = new LayoutModel(m, new HudModes(), new Clock());
                lm.touch(zone);
                m.m.put(SettingsCodec.HUD_ON, false);   // no sign to take the touch
                eq(LayoutModel.Part.LEFT, lm.hit(300 - 0.9f * zone, 240));
                eq(LayoutModel.Part.LEFT, lm.hit(300 + 0.9f * zone, 240));
                eq(LayoutModel.Part.NONE, lm.hit(300 - 1.15f * zone, 240));
                eq(LayoutModel.Part.NONE, lm.hit(300 + 1.15f * zone, 240));
                eq(LayoutModel.Part.RIGHT, lm.hit(1140 + 0.9f * zone, 240));
                eq(LayoutModel.Part.NONE, lm.hit(1140 + 1.15f * zone, 240));
            }
        }
        // G2: the sign at 10 % has a target of at least 48 dp, the side is still grabbable, and the sign wins where they overlap
        Mem small = new Mem().size(10).insets(110, 20, 108, 156).place(HudMode.STANDARD, 120, 200);
        LayoutModel ls = new LayoutModel(small, new HudModes(), new Clock());
        float zone = 56;
        ls.touch(zone);
        ls.sync();
        int[] sb = ls.shown();
        float cx = sb[0] + sb[2] / 2f;
        float cy = sb[1] + sb[2] / 2f;
        eq(LayoutModel.Part.SIGN, ls.hit(cx + zone / 2 - 1, cy));
        eq(LayoutModel.Part.SIGN, ls.hit(cx, cy - zone / 2 + 1));
        eq(LayoutModel.Part.NONE, ls.hit(cx + 100, cy - 100));
        eq(LayoutModel.Part.LEFT, ls.hit(110, 40));   // far up the left line: the side
        eq(LayoutModel.Part.SIGN, ls.hit(110, cy));   // on the line, at the sign: the sign wins
        // G3: top and bottom 60 px apart: the nearest line wins, and never two sides
        Mem close = new Mem().size(10).insets(110, 200, 108, 220);
        close.m.put(SettingsCodec.HUD_ON, false);
        close.m.put(SettingsCodec.POWER_HUD, false);   // the power bar's default place would sit in this narrow area: this row is about the sides
        int[] ca = HudPlaces.area(close.m);
        eq(60, ca[3]);
        LayoutModel lc = new LayoutModel(close, new HudModes(), new Clock());
        lc.touch(56);
        eq(LayoutModel.Part.TOP, lc.hit(700, 200));
        eq(LayoutModel.Part.TOP, lc.hit(700, 200 + 29));
        eq(LayoutModel.Part.BOTTOM, lc.hit(700, 200 + 31));
        eq(LayoutModel.Part.BOTTOM, lc.hit(700, 260));
        for (int y = 140; y <= 330; y++) {
            LayoutModel.Part p = lc.hit(700, y);
            check(p == LayoutModel.Part.TOP || p == LayoutModel.Part.BOTTOM || p == LayoutModel.Part.NONE, "one part at " + y);
        }
        // G4: inset 0: the zone is still reachable
        Mem zero = new Mem().size(45).insets(0, 0, 0, 0);
        zero.m.put(SettingsCodec.HUD_ON, false);
        zero.m.put(SettingsCodec.POWER_HUD, false);   // as above: the bar's default place is at the foot of the area, where this row touches the bottom side
        LayoutModel lz = new LayoutModel(zero, new HudModes(), new Clock());
        lz.touch(56);
        eq(LayoutModel.Part.LEFT, lz.hit(0, 240));
        eq(LayoutModel.Part.LEFT, lz.hit(50, 240));
        eq(LayoutModel.Part.TOP, lz.hit(700, 0));
        eq(LayoutModel.Part.RIGHT, lz.hit(1440, 240));
        eq(LayoutModel.Part.BOTTOM, lz.hit(700, 480));
        // A touch that takes nothing is left to the page to scroll
        check(!lz.down(700, 240), "the middle of the canvas takes no touch");
        eq(LayoutModel.Part.NONE, lz.dragging());
        // G7: nothing in the touch logic reads a colour or the day and night state
        for (String name : new String[] {"LayoutModel", "HudPlaces", "HudModes", "HudSignMotion", "HudMode"}) {
            String c = code(name);
            for (String w : new String[] {"Theme.night", "Theme.accent", "Theme.pageBg", "Theme.hud", "Color", "Paint"}) {
                check(!c.contains(w), name + " reads " + w);
            }
        }
        // The canvas draws the zone and the outline only while a part is dragged, with the Theme's alpha
        String cv = flat(code("LayoutCanvas"));
        check(cv.contains("LayoutModel.Partp=model.dragging();"), "drawn only for the dragged part");
        check(cv.contains("zone.setAlpha(Math.round(Theme.LAYOUT_ZONE_ALPHA*Theme.ALPHA_MAX))"), "the faint zone from the Theme");
    }

    /* ------------------------------------------------------------------ H */

    static void pageWiring() throws Exception {
        // H1: no Park lock on the Layout page (S64 wins over S129's parked-only)
        String page = flat(code("LayoutPage")) + flat(code("LayoutCanvas")) + flat(code("LayoutModel"));
        for (String w : new String[] {"Ui.enable(", "setEnabled(", "parked", "Parked", "gear", "Gear", "DriveService.running()&&!"}) {
            check(!page.contains(w), "a lock on the Layout page: " + w);
        }
        check(code("LayoutPage").contains("DriveService.running()"), "the page asks only which window owns the HUD");
        // H3: shifting to D on the Layout page: the sign's edits reach the drive's window, not only the area
        check(flat(code("LayoutPage")).contains("HudWindow.layout(area,insets,box[0],box[1],size);"), "every edit is pushed to the drive");
        check(flat(code("HudWindow")).contains("staticvoidlayout(int[]area,int[]stored,intx,inty,intsize){if(current!=null&&!current.preview){current.area(area,stored);current.placeAt(x,y,size,HudModes.Move.NONE);}}"),
                "layout() moves the area and the sign of the drive's window");
        check(flat(code("LayoutPage")).contains("publicvoidmoved(){push();widgets.dragStep();}"), "a move is pushed at once");
        // The drive's own window follows the stored settings through its preference listener as well
        check(flat(code("DriveService")).contains("hud.placeAt(box[0],box[1],prefs.hudSize(),HudModes.Move.NONE);"), "the drive places the shown mode's box");
        // The page edits the mode while it is open and gives the HUD back with one glide
        check(flat(code("LayoutModel")).contains("voidclose(){if(part!=Part.NONE){up();}modes.edit(null);"), "leaving commits any drag and returns the HUD to the car");
        check(flat(code("LayoutPage")).contains("model.close();pad.release();leaveFeed();"), "hide()");
        // A9: the page reads the switch only while visible
        check(flat(code("LayoutPage")).contains("voidstop(){"), "stop() exists");
        check(flat(code("SettingsActivity")).contains("layout.stop();"), "Settings stops it");
        // The page's controls: no sliders, no arrow pad (S129b)
        for (String w : new String[] {"sliderOf(", "pad(", "Hold(", "stepX", "stepY"}) {
            check(!page.contains(w), "Layout page has " + w);
        }
        // One window at a time: the page's preview is a HudWindow, whose guard closes any other
        check(flat(code("HudWindow")).contains("if(current!=null&&current!=this){current.close();}"), "never two windows");
    }

    /** Puts the snapshot back as an Undo does: a key that held nothing is removed. */
    private static void restore(Mem m, Map<String, Object> snap) {
        for (Map.Entry<String, Object> e : snap.entrySet()) {
            if (e.getValue() == null) {
                m.m.remove(e.getKey());
            } else {
                m.m.put(e.getKey(), e.getValue());
            }
        }
    }

    private static List<Integer> at(int[] box) {
        return Arrays.asList(box[0], box[1]);
    }

    static void choiceDrag() throws Exception {
        Mem m = base();
        m.m.putAll(HudPlaces.choose(HudPlaces.BESIDE));
        HudModes modes = new HudModes();
        Clock clock = new Clock();
        LayoutModel lm = model(m, modes, clock);
        lm.choose(HudMode.DYNAMIC);
        clock.t += 500;
        int[] std = HudPlaces.box(m.m, HudMode.STANDARD);
        int[] dyn = HudPlaces.box(m.m, HudMode.DYNAMIC);
        int[] nav = HudPlaces.box(m.m, HudMode.NAVIGATION);
        check(!Arrays.equals(std, dyn) && !Arrays.equals(dyn, nav), "each mode has its own place under a choice");
        Map<String, Object> snap = m.snapshot(HudPlaces.placeKeys());
        // a drag out and back to the start changes nothing: the choice is still there, and no place key is stored for it
        check(lm.down(cx(dyn), cy(dyn)), "took the sign");
        eq(Arrays.asList(HudPlaces.placeKeys()), Arrays.asList(lm.dragKeys()));
        lm.move(cx(dyn) + 90, cy(dyn) + 30);
        eq(0, HudPlaces.choice(m.m));
        lm.move(cx(dyn), cy(dyn));
        check(lm.up() == null, "out and back is no entry");
        eq(HudPlaces.BESIDE, HudPlaces.choice(m.m));
        eq(snap, m.snapshot(HudPlaces.placeKeys()));
        // a real drag clears the choice; the other modes keep what they showed, as their own places
        check(lm.down(cx(dyn), cy(dyn)), "took the sign again");
        lm.move(cx(dyn) + 100, cy(dyn) + 20);
        LayoutModel.Entry e = lm.up();
        check(e != null, "the drag is an entry");
        eq(0, HudPlaces.choice(m.m));
        eq(Arrays.asList(dyn[0] + 100, dyn[1] + 20), at(HudPlaces.stored(m.m, HudMode.DYNAMIC)));
        eq(at(std), at(HudPlaces.box(m.m, HudMode.STANDARD)));
        eq(at(nav), at(HudPlaces.box(m.m, HudMode.NAVIGATION)));
        check(HudPlaces.placed(m.m, HudMode.NAVIGATION), "Navigation kept its place as its own");
        // Undo brings the choice back
        check(Arrays.asList(e.keys).containsAll(Arrays.asList(HudPlaces.placeKeys())), "the entry covers the choice and every place");
        restore(m, snap);
        eq(HudPlaces.BESIDE, HudPlaces.choice(m.m));
        eq(at(dyn), at(HudPlaces.box(m.m, HudMode.DYNAMIC)));
        // a side drag leaves the choice, and the sign follows the area
        m.write(HudPlaces.sideWrites(m.m, 0, 0));
        eq(HudPlaces.BESIDE, HudPlaces.choice(m.m));
        eq(0, HudPlaces.area(m.m)[0]);
        int[] area = HudPlaces.area(m.m);
        int[] p = HudPlaces.choicePlace(HudPlaces.BESIDE, HudMode.DYNAMIC, false, 45, area);
        eq(at(HudLayout.box(p[0], p[1], 45, area)), at(HudPlaces.box(m.m, HudMode.DYNAMIC)));
    }

    static void choiceButtons() throws Exception {
        Mem m = base();
        HudModes modes = new HudModes();
        Clock clock = new Clock();
        LayoutModel lm = model(m, modes, clock);
        lm.choose(HudMode.DYNAMIC);
        clock.t += 500;
        LayoutModel.Entry e = lm.prepareChoose(HudPlaces.RIGHT_OF);
        check(e != null, "a new choice is an entry");
        eq(HudMode.DYNAMIC, e.mode);
        eq("Right of gear \u00b7 Dynamic", e.label);
        check(Arrays.asList(e.keys).containsAll(Arrays.asList(HudPlaces.placeKeys())), "the entry covers the choice and every place");
        Map<String, Object> snap = m.snapshot(HudPlaces.placeKeys());
        lm.commit(e);
        eq(HudPlaces.RIGHT_OF, HudPlaces.choice(m.m));
        // the shown sign is Dynamic's own place, worked out from Dynamic's table
        int[] area = HudPlaces.area(m.m);
        int[] p = HudPlaces.choicePlace(HudPlaces.RIGHT_OF, HudMode.DYNAMIC, false, 45, area);
        eq(at(HudLayout.box(p[0], p[1], 45, area)), at(lm.shown()));
        check(lm.prepareChoose(HudPlaces.RIGHT_OF) == null, "the same choice again is nothing");
        // the chip changes the table the same button works from
        lm.choose(HudMode.STANDARD);
        clock.t += 500;
        int[] q = HudPlaces.choicePlace(HudPlaces.RIGHT_OF, HudMode.STANDARD, false, 45, area);
        eq(at(HudLayout.box(q[0], q[1], 45, area)), at(lm.shown()));
        check(!Arrays.equals(p, q), "Standard and Dynamic work out different places");
        // Undo restores the keys
        restore(m, snap);
        eq(0, HudPlaces.choice(m.m));
        // Reset area with a choice: the choice is cleared, the other modes keep what they showed, the area is back
        Mem r = base();
        r.m.putAll(HudPlaces.choose(HudPlaces.BESIDE));
        r.insets(0, 0, 0, 0);
        lm = model(r, new HudModes(), clock);
        lm.choose(HudMode.NAVIGATION);
        clock.t += 500;
        LayoutModel.Entry reset = lm.prepareReset();
        check(reset != null, "a chosen place is something to reset");
        check(Arrays.asList(reset.keys).contains(SettingsCodec.HUD_PLACE), "Reset's Undo covers the choice");
        lm.commit(reset);
        eq(0, HudPlaces.choice(r.m));
        eq(Arrays.asList(110, 0, 112, 138), Arrays.asList(HudPlaces.insets(r.m)[0], HudPlaces.insets(r.m)[1], HudPlaces.insets(r.m)[2], HudPlaces.insets(r.m)[3]));
        // Standard kept what it showed, worked out in the area the reset gives back
        int[] fresh = HudLayout.area(110, 0, 112, 138);
        eq(Arrays.asList(HudPlaces.choicePlace(HudPlaces.BESIDE, HudMode.STANDARD, false, 45, fresh)[0], HudPlaces.choicePlace(HudPlaces.BESIDE, HudMode.STANDARD, false, 45, fresh)[1]), at(HudPlaces.stored(r.m, HudMode.STANDARD)));
        eq(Arrays.asList(resetAt(HudMode.NAVIGATION)[0], resetAt(HudMode.NAVIGATION)[1]), at(HudPlaces.stored(r.m, HudMode.NAVIGATION)));   // CP50: Navigation is at its own default place
    }

    /** Refuter 217 p6: a chosen place that lands differently in the old and the fresh area is worked out in the fresh one. */
    static void choiceResetArea() throws Exception {
        Mem r = base();
        r.m.putAll(HudPlaces.choose(HudPlaces.LEFT));
        r.insets(0, 0, 0, 0);
        Clock clock = new Clock();
        LayoutModel lm = model(r, new HudModes(), clock);
        lm.choose(HudMode.NAVIGATION);
        clock.t += 500;
        int[] old = HudLayout.area(0, 0, 0, 0);
        int[] fresh = HudLayout.area(110, 0, 112, 138);
        check(HudPlaces.choicePlace(HudPlaces.LEFT, HudMode.STANDARD, false, 45, old)[0] != HudPlaces.choicePlace(HudPlaces.LEFT, HudMode.STANDARD, false, 45, fresh)[0], "the two areas differ");
        lm.commit(lm.prepareReset());
        eq(0, HudPlaces.choice(r.m));
        int[] want = HudPlaces.choicePlace(HudPlaces.LEFT, HudMode.STANDARD, false, 45, fresh);
        eq(Arrays.asList(want[0], want[1]), at(HudPlaces.stored(r.m, HudMode.STANDARD)));
        int[] dyn = HudPlaces.choicePlace(HudPlaces.LEFT, HudMode.DYNAMIC, false, 45, fresh);
        eq(Arrays.asList(dyn[0], dyn[1]), at(HudPlaces.box(r.m, HudMode.DYNAMIC)));
    }

    static void choiceWiring() throws Exception {
        // J17: the car layer is turned on only by the Layout canvas, from the edited mode; never by the HUD page, the window or the drive
        for (String name : new String[] {"HudWindow", "HudPage", "DriveService", "LayoutPage", "LayoutModel"}) {
            check(!flat(code(name)).contains("carLayer("), name + " draws a car layer");
        }
        check(flat(code("LayoutCanvas")).contains("hud.carLayer(model.mode());"), "the canvas sets the layer from the chip's mode");
        check(!flat(code("HudView")).contains("carLayer(boolean"), "no on/off layer any more");
        // J12 J16 P11: the layer reads the state's rows from Theme through HudCar, draws a name only when it fits, and dims a hidden sign
        String view = flat(code("HudView"));
        check(view.contains("intstate=HudCar.state(carMode,HudCar.navigating());"), "the layer reads the state");
        check(view.contains("drawRows(c,Theme.HUD_CAR_ROWS[state],Theme.HUD_CAR_NAMES[state],Theme.HUD_CAR_SHORT[state],1,state);"), "the state's rows are drawn");
        check(view.contains("Stringname=HudBoxes.pick(names[i],shorts[i],measure,textH,b);") && flat(code("HudBoxes")).contains("HudCar.fits(m.width(full),textHeight,box)"), "a name is drawn only when it fits");
        check(!view.contains("saveLayerAlpha") && !view.contains("HudCar.hidden"), "L11: nothing is dimmed where the car would cover the sign");
        // C3 and C1: no factory outline, no Across presets
        for (String name : new String[] {"HudView", "HudPage", "HudWindow", "LayoutCanvas"}) {
            String c = code(name);
            check(!c.contains("HUD_FACTORY") && !c.contains("hudOutline") && !c.contains("HUD_X_PRESETS") && !c.contains("outlineToo"), name + " still has the outline or the presets");
        }
        check(view.contains("voidlayoutBox(floatleft,floattop,floatsize,floatdiameter){"), "layoutBox has no outline flag");
        // the HUD page's sliders, arrows and Reset release a chosen place first; the size controls do not
        String hud = flat(code("HudPage"));
        // The sliders, arrows and Reset release a chosen place first through the Sign target's put (PositionTests J8); the page keeps no moving() of its own
        check(!hud.contains("moving()"), "the page has no second way of moving the sign");
        check(hud.contains("publicvoidto(longvalue){hs=(int)value;changed();}"), "the size slider does not release");
        check(!hud.contains("hs=size;changed();") && !hud.contains("HUD_SIZE_PRESETS.length"), "the size presets row is gone");
        check(hud.contains("prefs.writeHud(HudPlaces.choose(choice));"), "a button stores the choice");
        // the Layout page's button goes through the model's entry
        check(flat(code("LayoutPage")).contains("model.prepareChoose(choice);"), "the Layout page's button is an entry");
    }


    private static final class TwoSource implements CarFeed.Source {
        String mode = "1";
        String nav = "1";
        final List<Integer> ids = new ArrayList<>();

        @Override
        public String read(int id) {
            ids.add(id);
            return id == 0x27030300 ? nav : mode;
        }
    }

    /** S167 S167a: the line's two texts, the Off note, the nav id's lifetime, and the source pins for the page. */
    static void hudStatusLine() throws Exception {
        TwoSource src = new TwoSource();
        HudStatus st = new HudStatus();
        Ticks ticks = new Ticks();
        HudModeFeed feed = new HudModeFeed(src, new HudModes(), ticks, st);
        eq("Car HUD now: Not read", st.modeLine());
        eq("Navigation info on HUD: Not read", st.navLine());
        int[] told = {0};
        st.listen(() -> told[0]++);
        feed.acquire();
        // Mode rows: Standard, Dynamic, missing
        src.mode = "0";
        feed.poll();
        eq("Car HUD now: Standard", st.modeLine());
        src.mode = "1";
        feed.poll();
        eq("Car HUD now: Dynamic", st.modeLine());
        for (String bad : new String[] {"!error", "!absent", "!gate", "", "2", "1.0", null}) {
            src.mode = "1";
            feed.poll();
            src.mode = bad;
            feed.poll();
            eq("Car HUD now: Not read", st.modeLine());
        }
        // The nav id is not read until the page holds it
        src.mode = "1";
        src.ids.clear();
        feed.poll();
        check(!src.ids.contains(0x27030300), "no nav read without a holder");
        eq("Navigation info on HUD: Not read", st.navLine());
        feed.acquireNav();
        check(src.ids.contains(0x27030300), "the nav id is read at once when held");
        eq("Navigation info on HUD: On", st.navLine());
        check(!st.navOff(), "no Off note when On");
        src.nav = "0";
        feed.poll();
        eq("Navigation info on HUD: Off", st.navLine());
        check(st.navOff(), "the Off note shows when Off");
        src.nav = "1";
        feed.poll();
        eq("Navigation info on HUD: On", st.navLine());
        for (String bad : new String[] {"!error", "!absent", "!gate", "", "2", "on", null}) {
            src.nav = "0";
            feed.poll();
            src.nav = bad;
            feed.poll();
            eq("Navigation info on HUD: Not read", st.navLine());
            check(!st.navOff(), "no Off note for a missing reading");
        }
        // Closing the page: the nav id is no longer read and no old value is left
        src.nav = "0";
        feed.poll();
        eq("Navigation info on HUD: Off", st.navLine());
        feed.releaseNav();
        eq("Navigation info on HUD: Not read", st.navLine());
        src.ids.clear();
        feed.poll();
        check(!src.ids.contains(0x27030300), "no nav read after release");
        feed.releaseNav();
        eq(0, feed.navUsers());
        check(told[0] > 0, "listeners are told");
        // The first acquire after none starts from Not read
        feed.release();
        feed = new HudModeFeed(src, new HudModes(), ticks, st);
        src.mode = "!error";
        feed.acquire();
        eq("Car HUD now: Not read", st.modeLine());
        // Source pins: the id lives in Theme, the page holds and frees it, the line and the note come from Theme
        eq(0x27030300, Theme.CAR_HUD_NAV_INFO);
        check(flat(code("Theme")).contains("CAR_HUD_NAV_INFO=0x27030300;"), "the nav id is in Theme");
        check(flat(code("HudModeFeed")).contains("staticfinalintNAV_INFO=Theme.CAR_HUD_NAV_INFO;"), "the feed takes it from Theme");
        String p = flat(code("LayoutPage"));
        check(p.contains("if(!navFed){HudModeFeed.real().acquireNav();navFed=true;}"), "the page acquires the nav read once");
        check(p.contains("if(navFed){HudModeFeed.real().releaseNav();navFed=false;}"), "the page releases the nav read once");
        check(p.contains("HudStatus.shared().listen(status)") && p.contains("HudStatus.shared().unlisten(status)"), "the page listens while open and stops");
        check(p.contains("note.setVisibility(HudStatus.shared().navOff()?View.VISIBLE:View.GONE)"), "the note follows the Off reading");
        check(!code("LayoutPage").contains("Not read") && !code("HudStatus").contains("Not read"), "the words live in Theme");
        check(flat(code("HudStatus")).contains("Theme.HUD_STATUS_NOT_READ"), "the status takes the words from Theme");
        check(!code("HudStatus").contains("Thread") && !code("HudStatus").contains("Handler"), "the status is plain Java");
    }

    static void tokens() throws Exception {
        eq(45, Theme.HUD_DEFAULT_SIZE);
        eq(0.18f, Theme.LAYOUT_ZONE_ALPHA);
        eq(0.3f, Theme.LAYOUT_CAR_ALPHA);   // L11: muted from 0.45
        // S157: one table per state replaces the single set of boxes; each state's rows are named and on the display
        eq(3, Theme.HUD_CAR_ROWS.length);
        eq(3, Theme.HUD_CAR_NAMES.length);
        for (int s = 0; s < 3; s++) {
            eq(Theme.HUD_CAR_ROWS[s].length, Theme.HUD_CAR_NAMES[s].length);
            for (int[] b : Theme.HUD_CAR_ROWS[s]) {
                check(b[0] >= 0 && b[1] >= 0 && b[0] + b[2] <= 1440 && b[1] + b[3] <= 480, "a car box is on the display");
            }
        }
        for (int[] b : Theme.HUD_CAR_ROUTE_ROWS) {
            check(b[0] >= 0 && b[1] >= 0 && b[0] + b[2] <= 1440 && b[1] + b[3] <= 480, "a route box is on the display");
        }
        eq(Arrays.asList("Standard", "Dynamic", "Navigation"), Arrays.asList(HudMode.STANDARD.label, HudMode.DYNAMIC.label, HudMode.NAVIGATION.label));
    }

    static void shiftSwitches() throws Exception {
        // 1. Default: Dynamic shift ON, Navigation shift OFF
        HudModes modes = new HudModes();
        check(modes.dynamicShiftEnabled() && !modes.navShiftEnabled(), "defaults: dynamic on, nav off");
        modes.onRead("1");
        eq(HudMode.DYNAMIC, modes.car());
        modes.onNavRead("1");
        eq(HudMode.DYNAMIC, modes.car());   // nav shift is off, so nav reading does not switch to Navigation
        // 2. Turn Navigation shift ON: immediately glides to Navigation (priority over Dynamic)
        eq(HudModes.Move.GLIDE, modes.setShifts(true, true));
        eq(HudMode.NAVIGATION, modes.car());
        // Nav ends -> glides back to Dynamic (since Dynamic is still on)
        eq(HudModes.Move.GLIDE, modes.onNavRead("0"));
        eq(HudMode.DYNAMIC, modes.car());
        // 3. Turn Dynamic shift OFF while Dynamic is on -> glides to Standard
        eq(HudModes.Move.GLIDE, modes.setShifts(false, true));
        eq(HudMode.STANDARD, modes.car());
        // Nav turns on -> glides to Navigation even with Dynamic shift OFF
        eq(HudModes.Move.GLIDE, modes.onNavRead("1"));
        eq(HudMode.NAVIGATION, modes.car());
        // Both OFF -> glides back to Standard
        eq(HudModes.Move.GLIDE, modes.setShifts(false, false));
        eq(HudMode.STANDARD, modes.car());
        // 4. HudModeFeed only reads NAV_ACTIVE when navShiftEnabled is true
        final List<Integer> asked = new ArrayList<>();
        CarFeed.Source src = new CarFeed.Source() {
            @Override
            public String read(int id) {
                asked.add(id);
                return id == HudModeFeed.NAV_ACTIVE ? "1" : "0";
            }
        };
        HudModes m2 = new HudModes();
        HudModeFeed feed = new HudModeFeed(src, m2, new Ticks());
        feed.poll();
        check(!asked.contains(Theme.CAR_HUD_NAV_ACTIVE), "no nav active poll while Navigation shift is off");
        m2.setShifts(true, true);
        asked.clear();
        feed.poll();
        check(asked.contains(Theme.CAR_HUD_NAV_ACTIVE), "polls nav active when Navigation shift is on");
        eq(HudMode.NAVIGATION, m2.car());
        // 5. Per-element shifts: Speed limit + Sprint shift on Navigation while Turn signals + Power bar stay in Standard
        HudModes per = new HudModes();
        per.onRead("0");
        per.onNavRead("1");
        eq(HudModes.Move.GLIDE, per.setShifts(
            new boolean[] {true, false, false, true},
            new boolean[] {true, false, false, true},
            HudModes.STYLE_LAYOUT));
        eq(HudMode.NAVIGATION, per.modeFor(HudModes.ITEM_SIGN));
        eq(HudMode.STANDARD, per.modeFor(HudModes.ITEM_SIGNALS));
        eq(HudMode.STANDARD, per.modeFor(HudModes.ITEM_POWER));
        eq(HudMode.NAVIGATION, per.modeFor(HudModes.ITEM_SPRINT));
        // Enabling Power bar mid-nav still triggers Move.GLIDE even though aggregate car() was already NAVIGATION
        eq(HudModes.Move.GLIDE, per.setShifts(
            new boolean[] {true, false, false, true},
            new boolean[] {true, false, true, true},
            HudModes.STYLE_LAYOUT));
        eq(HudMode.NAVIGATION, per.modeFor(HudModes.ITEM_POWER));
        // 6. Follow-car (left only) style: exact measured car distances (192 px Dynamic, 182 px Nav, 374 px both), y unchanged, clamped inside area
        eq(192, HudModes.carShiftDynamicPx());
        eq(182, HudModes.carShiftNavPx());
        HudModes carOnly = new HudModes();
        carOnly.setShifts(
            new boolean[] {true, false, true, true},
            new boolean[] {true, false, false, true},
            HudModes.STYLE_CAR);
        carOnly.onRead("1");
        eq(192, carOnly.carShiftLeftPx(HudModes.ITEM_SIGN));
        eq(0, carOnly.carShiftLeftPx(HudModes.ITEM_SIGNALS));
        eq(192, carOnly.carShiftLeftPx(HudModes.ITEM_POWER));
        eq(HudModes.Move.GLIDE, carOnly.onNavRead("1"));
        eq(374, carOnly.carShiftLeftPx(HudModes.ITEM_SIGN));    // Dynamic + Nav
        eq(0, carOnly.carShiftLeftPx(HudModes.ITEM_SIGNALS));   // fixed in Standard
        eq(192, carOnly.carShiftLeftPx(HudModes.ITEM_POWER));   // Dynamic only
        eq(374, carOnly.carShiftLeftPx(HudModes.ITEM_SPRINT));  // Dynamic + Nav
        int[] area = HudLayout.fullArea();
        int[] shifted = HudModes.shiftBoxLeft(new int[] {700, 140, 120, 60}, 182, area);
        eq(518, shifted[0]);
        eq(140, shifted[1]);   // left-only: y preserved
        int[] clamped = HudModes.shiftBoxLeft(new int[] {area[0] + 40, 140, 120, 60}, 374, area);
        eq(area[0], clamped[0]);
        // While editing a mode on LayoutPage, follow-car shift is suspended so the edited mode is shown directly
        carOnly.edit(HudMode.NAVIGATION);
        eq(0, carOnly.carShiftLeftPx(HudModes.ITEM_SIGN));
        eq(HudMode.NAVIGATION, carOnly.modeFor(HudModes.ITEM_SIGNALS));
        carOnly.edit(null);
        // 7. Source pins: per-element switches + shift style live on LayoutPage and DriveService resolves per element
        String lp = flat(code("LayoutPage"));
        check(lp.contains("SettingsCodec.HUD_SHIFT_STYLE") && lp.contains("SettingsCodec.HUD_SHIFT_DYN_KEYS") && lp.contains("SettingsCodec.HUD_SHIFT_NAV_KEYS"),
            "LayoutPage has shift style and per-element switches");
        String ds = flat(code("DriveService"));
        check(ds.contains("HudModes.shared().setShifts(prefs.hudShiftDynamicAll(),prefs.hudShiftNavAll(),prefs.hudShiftStyle());"),
            "DriveService syncs per-element shifts and style");
        String ap = flat(code("AppPrefs"));
        check(ap.contains("modes.resolveSignBox(") && ap.contains("modes.resolveArrows(") && ap.contains("modes.resolvePowerBox(") && ap.contains("modes.resolveSprintBox("),
            "AppPrefs resolves all four elements through HudModes");
        // 8. Fast 100 ms poll wired in HudModeFeed for both Dynamic view and Navigation
        eq(100L, Theme.CAR_MODE_FAST_POLL_MS);
        String mf = flat(code("HudModeFeed"));
        check(mf.contains("newAnim.Every(Theme.Timing.CAR_MODE_FAST_POLL,poll)"),
            "HudModeFeed polls at 100 ms for fast Dynamic view and Navigation shift response");
    }

    /** Counting SharedPreferences double for testing AppPrefs drag staging (F4) on the JVM. */
    private static final class CountingPrefs implements android.content.SharedPreferences {
        final Map<String, Object> data = new HashMap<>();
        int applies;

        @Override public Map<String, ?> getAll() { return new HashMap<>(data); }
        @Override public String getString(String k, String d) { Object v = data.get(k); return v instanceof String ? (String) v : d; }
        @Override public java.util.Set<String> getStringSet(String k, java.util.Set<String> d) { return d; }
        @Override public int getInt(String k, int d) { Object v = data.get(k); return v instanceof Integer ? (Integer) v : d; }
        @Override public long getLong(String k, long d) { Object v = data.get(k); return v instanceof Long ? (Long) v : d; }
        @Override public float getFloat(String k, float d) { return d; }
        @Override public boolean getBoolean(String k, boolean d) { Object v = data.get(k); return v instanceof Boolean ? (Boolean) v : d; }
        @Override public boolean contains(String k) { return data.containsKey(k); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public Editor edit() {
            return new Editor() {
                final Map<String, Object> put = new HashMap<>();
                final java.util.Set<String> rem = new java.util.HashSet<>();
                @Override public Editor putString(String k, String v) { put.put(k, v); return this; }
                @Override public Editor putStringSet(String k, java.util.Set<String> v) { return this; }
                @Override public Editor putInt(String k, int v) { put.put(k, v); return this; }
                @Override public Editor putLong(String k, long v) { put.put(k, v); return this; }
                @Override public Editor putFloat(String k, float v) { return this; }
                @Override public Editor putBoolean(String k, boolean v) { put.put(k, v); return this; }
                @Override public Editor remove(String k) { rem.add(k); return this; }
                @Override public Editor clear() { data.clear(); return this; }
                @Override public boolean commit() { apply(); return true; }
                @Override public void apply() {
                    applies++;
                    for (String k : rem) { data.remove(k); }
                    data.putAll(put);
                }
            };
        }
    }

    /** F4: 200 drag moves = 1 save for every Layout item & area edge; out-and-back = 0; drive tick sees staged; pad hold & slider = 1 save; Undo & teardown leave nothing staged. */
    private static void f4DragStaging() throws Exception {
        AppPrefs.cancelDrag();
        CountingPrefs backing = new CountingPrefs();
        // Seed migrations so initial hudStored() has already migrated cleanly before we start counting drag writes
        AppPrefs pagePrefs = new AppPrefs(backing);
        AppPrefs drivePrefs = new AppPrefs(backing);   // separate instance, just like DriveService!
        pagePrefs.hudStored();
        // Enable signals, power bar, and sprint on HUD so all items can be dragged
        Map<String, Object> init = new HashMap<>();
        init.put(SettingsCodec.HUD_SIGNALS, true);
        init.put(SettingsCodec.POWER_HUD, true);
        init.put(SettingsCodec.SPRINT_HUD_ON, true);
        pagePrefs.writeHud(init);
        LayoutModel.Store stagedStore = PositionTargets.store(pagePrefs);
        HudModes modes = new HudModes();
        LayoutModel lm = new LayoutModel(stagedStore, modes, new Clock());
        lm.open();
        lm.touch(40f, 12f);

        // 1) Sign drag: 200 moves -> 0 writes during drag, drivePrefs sees live staged place, 1 write on up(), Undo restores exact pre-drag place
        Map<String, Object> preSignSnap = pagePrefs.snapshot();
        int[] signBefore = lm.shown();
        backing.applies = 0;
        check(lm.down(signBefore[0] + signBefore[2] / 2f, signBefore[1] + signBefore[2] / 2f), "down on sign");
        eq(LayoutModel.Part.SIGN, lm.dragging());
        for (int i = 1; i <= 200; i++) {
            lm.move(signBefore[0] + signBefore[2] / 2f + i * 0.5f, signBefore[1] + signBefore[2] / 2f);
        }
        eq(0, backing.applies);
        check(AppPrefs.hasStaged(), "sign drag is staged");
        int[] driveSaw = HudPlaces.box(drivePrefs.hudStored(), lm.mode());
        check(driveSaw[0] > signBefore[0] + 50, "drive tick sees live staged sign place: " + driveSaw[0] + " vs " + signBefore[0]);
        LayoutModel.Entry signEntry = lm.up();
        check(signEntry != null, "sign drag produced Undo entry");
        eq(1, backing.applies);
        check(!AppPrefs.hasStaged(), "nothing staged after up()");
        // Undo restores exact pre-drag sign place
        Map<String, Object> undoBack = new HashMap<>();
        for (String k : signEntry.keys) {
            undoBack.put(k, preSignSnap.get(k));
        }
        pagePrefs.restore(undoBack);
        lm.undone();
        eq(signBefore[0], HudPlaces.box(drivePrefs.hudStored(), lm.mode())[0]);

        // 2) Sign out-and-back (200 moves out, 200 back): 0 disk writes!
        backing.applies = 0;
        float sx = signBefore[0] + signBefore[2] / 2f;
        float sy = signBefore[1] + signBefore[2] / 2f;
        check(lm.down(sx, sy), "down for out-and-back");
        for (int i = 1; i <= 200; i++) {
            lm.move(sx + i * 0.5f, sy);
        }
        for (int i = 199; i >= 0; i--) {
            lm.move(sx + i * 0.5f, sy);
        }
        eq(null, lm.up());
        eq(0, backing.applies);
        check(!AppPrefs.hasStaged(), "nothing staged after out-and-back");

        // 3) Arrow drag: 200 moves = 1 save
        int[] arrow0 = lm.arrows()[0];
        backing.applies = 0;
        check(lm.down(arrow0[0] + arrow0[2] / 2f, arrow0[1] + arrow0[3] / 2f), "down on left arrow");
        eq(LayoutModel.Part.ARROW_LEFT, lm.dragging());
        for (int i = 1; i <= 200; i++) {
            lm.move(arrow0[0] + arrow0[2] / 2f + i * 0.25f, arrow0[1] + arrow0[3] / 2f + i * 0.1f);
        }
        eq(0, backing.applies);
        check(lm.up() != null, "arrow drag changed");
        eq(1, backing.applies);

        // 4) Power bar drag: 200 moves = 1 save
        int[] pwr = lm.power();
        backing.applies = 0;
        check(lm.down(pwr[0] + pwr[2] / 2f, pwr[1] + pwr[3] / 2f), "down on power bar");
        eq(LayoutModel.Part.POWER, lm.dragging());
        for (int i = 1; i <= 200; i++) {
            lm.move(pwr[0] + pwr[2] / 2f - i * 0.25f, pwr[1] + pwr[3] / 2f);
        }
        eq(0, backing.applies);
        check(lm.up() != null, "power drag changed");
        eq(1, backing.applies);

        // 5) Sprint meter drag: 200 moves = 1 save
        int[] spr = lm.sprint();
        check(spr != null, "sprint meter visible");
        backing.applies = 0;
        check(lm.down(spr[0] + spr[2] / 2f, spr[1] + spr[3] / 2f), "down on sprint meter");
        eq(LayoutModel.Part.SPRINT, lm.dragging());
        for (int i = 1; i <= 200; i++) {
            lm.move(spr[0] + spr[2] / 2f + i * 0.2f, spr[1] + spr[3] / 2f);
        }
        eq(0, backing.applies);
        check(lm.up() != null, "sprint drag changed");
        eq(1, backing.applies);

        // 6) Area edge drag: 200 moves = 1 save
        int[] area = lm.area();
        backing.applies = 0;
        check(lm.down(area[0] - 4f, area[1] + area[3] / 2f), "down on left area edge");
        eq(LayoutModel.Part.LEFT, lm.dragging());
        for (int i = 1; i <= 200; i++) {
            lm.move(area[0] - 4f - i * 0.2f, area[1] + area[3] / 2f);
        }
        eq(0, backing.applies);
        check(lm.up() != null, "area edge drag changed");
        eq(1, backing.applies);

        // 7) Turn-signal band drag (edge band look): 200 moves = 1 save
        Map<String, Object> bandLook = new HashMap<>();
        bandLook.put(SettingsCodec.HUD_SIG_LOOK, SignalLook.SOFT);
        pagePrefs.writeHud(bandLook);
        int[] band = lm.bandRect(0);
        check(band != null, "left band rect present");
        backing.applies = 0;
        check(lm.down(band[2] - 2f, (band[1] + band[3]) / 2f), "down on left band");
        eq(LayoutModel.Part.BAND_LEFT, lm.dragging());
        for (int i = 1; i <= 200; i++) {
            lm.move(band[2] - 2f, (band[1] + band[3]) / 2f + i * 0.25f);
        }
        eq(0, backing.applies);
        check(lm.up() != null, "band drag changed");
        eq(1, backing.applies);

        // 8) PositionPad held arrow (20 steps) and slider drag (50 steps): 1 save each, drive sees staged values mid-hold
        backing.applies = 0;
        for (int step = 1; step <= 20; step++) {
            PositionTarget t = PositionTargets.of(stagedStore, lm.mode(), PositionTargets.ITEM_SIGN);
            int[] at = t.at();
            t.stage(at[0] + 1, at[1]);
        }
        eq(0, backing.applies);
        check(AppPrefs.hasStaged(), "pad hold staged");
        PositionTargets.of(stagedStore, lm.mode(), PositionTargets.ITEM_SIGN).commit();
        eq(1, backing.applies);
        check(!AppPrefs.hasStaged(), "pad hold committed");

        backing.applies = 0;
        PositionTarget pStart = PositionTargets.of(stagedStore, lm.mode(), PositionTargets.ITEM_POWER);
        int p0 = pStart.at()[0];
        int[] pSpan = pStart.span();
        int pDir = p0 + 50 <= pSpan[1] ? 1 : -1;
        for (int step = 1; step <= 50; step++) {
            PositionTarget t = PositionTargets.of(stagedStore, lm.mode(), PositionTargets.ITEM_POWER);
            t.stage(p0 + pDir * step, t.at()[1]);
        }
        eq(0, backing.applies);
        PositionTargets.of(stagedStore, lm.mode(), PositionTargets.ITEM_POWER).commit();
        eq(1, backing.applies);
        check(!AppPrefs.hasStaged(), "pad slider committed");

        // 9) Mid-drag teardown via close() commits cleanly and leaves nothing staged
        lm.sync();
        int[] cur = lm.shown();
        backing.applies = 0;
        check(lm.down(cur[0] + cur[2] / 2f, cur[1] + cur[2] / 2f), "down for close() teardown");
        lm.move(cur[0] + cur[2] / 2f + 20f, cur[1] + cur[2] / 2f);
        eq(0, backing.applies);
        check(AppPrefs.hasStaged(), "staged before close()");
        lm.close();
        eq(1, backing.applies);
        check(!AppPrefs.hasStaged(), "nothing staged after close()");

        // 10) resetKeys() cancels any leftover staged edits first
        Map<String, Object> stray = new HashMap<>();
        stray.put(SettingsCodec.HUD_X, 999);
        pagePrefs.stageHud(stray);
        check(AppPrefs.hasStaged(), "stray staged");
        pagePrefs.resetKeys(SettingsCodec.HUD_X);
        check(!AppPrefs.hasStaged(), "resetKeys cleared staged");
    }
}
