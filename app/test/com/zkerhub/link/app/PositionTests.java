package com.zkerhub.link.app;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Plain-JVM tests for the common position control (fine-position F1 to F4; case table J1 to J23 and F4 rows in reports/designer-01.md and DECISIONS F4, attack
 * list A1 to A25 in reports/refuter-01.md). The rules that hold no view run for real: the hold core, the targets' stops and fits, the readouts, the
 * Undo series, the floating bar's pixel to stored value round trip. The pad, the sliders and the pages cannot run on the JVM, so their wiring is pinned by
 * source (SourcePins) and the emulator and the car check the rest. Each test names the plant it was written to catch.
 */
public final class PositionTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("J1 a tap moves one unit, opens one entry and starts no repeat (plant: a tap stepping twice)", PositionTests::tap);
        run("J2 the hold's steps are 1, 5 and 20 from 0.4, 1.5 and 3.0 s (plants: the stage times swapped, no acceleration)", PositionTests::holdStages);
        run("J3 A9 a step that would pass the stop lands on it and the repeat ends (plant: a core that never tries a smaller step)", PositionTests::landsOnStop);
        run("J4 a press at a stop moves nothing and opens no entry; the arrow is dim before and after (plant: an entry for a dead press)", PositionTests::deadPress);
        run("J8 the sign's first move clears a chosen place, once, in one entry (plant: a move that leaves the place chosen)", PositionTests::signReleases);
        run("J9 Reset position puts the sign back and never the size (plant: Reset writing the size)", PositionTests::resetSign);
        run("J10 Reset on an arrow resets that mode's two arrows only", PositionTests::resetArrows);
        run("J11 a hold is one Undo entry that puts the whole hold back (plant: a step opening an entry each)", PositionTests::holdOneEntry);
        run("J12 J13 one hold at a time; a lift or a release ends it and leaves nothing running (plant: a second press taking over)", PositionTests::oneHold);
        run("J14 J15 A13 A16 the match switches move the partner as a drag does, and a partner held back by a box refuses the step (plant: a step that lets the partner jump)", PositionTests::matches);
        run("J16 A14 the right arrow counts from the right edge: one unit right is one less (plant: readout counted from the left)", PositionTests::rightArrow);
        run("J17 A17 an edge look locks Down and steps one percent along its edge within -50 to 50 (plant: Down writing the edge)", PositionTests::edgeLook);
        run("J18 A19 the floating bar's pixel survives the stored value for every room, and the window and the target share the two functions (plant: a round that loses a pixel)", PositionTests::floatRoundTrip);
        run("J19 the thin bar moves its own place and leaves the full bar's (plant: the full place written)", PositionTests::thinBar);
        run("J20 an item that is off the HUD falls back to the sign", PositionTests::fallBack);
        run("J21 a match chip is one entry that Undo takes back (plant: the entry leaves a key out)", PositionTests::matchChip);
        run("J22 readouts: 0 px, the most, 2400 px, +12 % and a band's tenths", PositionTests::readouts);
        run("F10 F12 the HUD cards sit on Power bar > HUD and Turn signals, the floating bar's on Power bar > Screen (plants: the Screen card on a HUD target; a card on a widgets the page does not clear; a fixed signal)", PositionTests::padOnHud);
        run("CP49 the Up/down readout and its default count from the bottom of the span, stored values unchanged (plant: a readout counted from the top)", PositionTests::downFromBottom);
        run("J23 A24 the hold tokens are Theme's, one core serves every user and nothing else repeats", PositionTests::oneCore);
        run("A4 the floating bar and the sign never share an Undo entry (plant: a null owner)", PositionTests::owners);
        run("A3 an Undo after a hold or a slider shows that item's mode (plant: nothing noted)", PositionTests::undoShowsMode);
        run("A8 one predicate dims an arrow and steps it", PositionTests::onePredicate);
        run("A10 A11 A12 the control starts from the drawn place and keeps the bar's length", PositionTests::drawnPlace);
        run("A5 A6 A7 A20 A23 every exit path of the pad ends a hold: widgets, pages, the item changing (plants: a pad not tracked, a hold that follows the other form)", PositionTests::exitPaths);
        run("A1 A2 a canvas touch, a Moves chip and a mode chip end the hold first", PositionTests::pageTakesTouch);
        run("A18 a signal band steps one stored unit, a thousandth of its edge (plant: tens)", PositionTests::bandUnit);
        run("F6 a hold that reaches the stop ends, the opposite arrow moves at once, and no arrow is ever disabled (plant: setEnabled(false) in enable)", PositionTests::holdAtStop);
        run("F6 one touch at a time across the arrows and the sliders (plants: the arrow or slider guard removed)", PositionTests::onePress);
        run("F8 the owner is a pointer id, a lift is UP or POINTER_UP, the page never scrolls a slider drag, and the pad refreshes after every release (plants: slider release removed, show() or range() without their guard)", PositionTests::pointers);
        run("F6 the readouts are single line and the Down column grows at font 1.3 (plant: setSingleLine removed)", PositionTests::readoutsSingleLine);
        run("A25 the arrows are 64 dp, the sliders and their rows 48 dp or more", PositionTests::sizes);
        run("F4 the upright slider follows the item: its top is the top, thumb down is item down and the value rises, for every user (plant: the inverted mapping)", PositionTests::uprightFollows);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " position cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   position " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL position " + name + ": " + t);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void eq(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected " + expected + " but was " + actual);
        }
    }

    private static void eq(int[] expected, int[] actual) {
        if (!Arrays.equals(expected, actual)) {
            throw new AssertionError("expected " + Arrays.toString(expected) + " but was " + Arrays.toString(actual));
        }
    }

    private static void fails(String what, Body body) {
        try {
            body.run();
        } catch (Throwable t) {
            return;
        }
        throw new AssertionError("the plant did not fail: " + what);
    }

    /** MotionEvent's action values as the platform fixes them. */
    private static final class MotionEventConstants {
        static final int DOWN = android.view.MotionEvent.ACTION_DOWN;
        static final int UP = android.view.MotionEvent.ACTION_UP;
        static final int MOVE = android.view.MotionEvent.ACTION_MOVE;
        static final int CANCEL = android.view.MotionEvent.ACTION_CANCEL;
        static final int POINTER_DOWN = android.view.MotionEvent.ACTION_POINTER_DOWN;
        static final int POINTER_UP = android.view.MotionEvent.ACTION_POINTER_UP;
    }

    private static SourcePins pins() {
        return new SourcePins(probeDir);
    }

    /** The stored settings in a map. */
    static final class Mem implements LayoutModel.Store {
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
    }

    /** What the pad does for the arrows, on a target: the steps it took, the entries it opened. */
    static class Rig implements PositionHold.Host {
        final Supplier<PositionTarget> source;
        final List<Integer> steps = new ArrayList<>();
        int begins;
        int lifts;
        Runnable onBegin;

        Rig(Supplier<PositionTarget> source) {
            this.source = source;
        }

        @Override
        public boolean fits(int dx, int dy, int k) {
            return PositionTargets.fits(source.get(), dx, dy, k);
        }

        @Override
        public void begin() {
            begins++;
            if (onBegin != null) {
                onBegin.run();
            }
        }

        @Override
        public void step(int dx, int dy, int k) {
            PositionTarget t = source.get();
            int[] at = t.at();
            t.put(at[0] + dx * k, at[1] + dy * k);
            steps.add(k);
        }

        @Override
        public void lift() {
            lifts++;
        }
    }

    private static PositionTargets.Sign sign(Mem s) {
        return new PositionTargets.Sign(s, HudMode.STANDARD);
    }

    /** The sign put at {@code across}, with the stored size as it is. */
    private static Mem signAt(int across, int down) {
        Mem s = new Mem();
        sign(s).put(across, down);
        return s;
    }

    /* ------------------------------------------------------------------ the hold */

    static void tap() throws Exception {
        Mem s = signAt(0, 100);
        Rig r = new Rig(() -> sign(s));
        PositionHold h = new PositionHold(r);
        eq(PositionHold.MOVED, h.press(1, 0, 0));
        eq(1, sign(s).at()[0]);
        h.release();
        eq(1, h.entries());
        eq(1, r.begins);
        eq(1, r.lifts);
        eq(Arrays.asList(1), r.steps);
    }

    /** The k each repeat tick takes in a hold from 0 on a wide stretch. */
    private static List<Integer> ticks(IntSupplier unused) {
        Mem s = signAt(0, 100);
        Rig r = new Rig(() -> sign(s));
        PositionHold h = new PositionHold(r);
        h.press(1, 0, 0);
        for (long t = Theme.Timing.HOLD_DELAY.ms; t <= 3500; t += Theme.Timing.HOLD_REPEAT.ms) {
            h.tick(t);
        }
        return r.steps;
    }

    static void holdStages() throws Exception {
        List<Integer> k = ticks(() -> 0);
        // The press, then 400 ms to 1400 ms at 1 (11 ticks), 1500 ms to 2900 ms at 5 (15 ticks), 3000 ms and after at 20 (6 ticks)
        List<Integer> want = new ArrayList<>();
        want.add(1);
        for (int i = 0; i < 11; i++) {
            want.add(1);
        }
        for (int i = 0; i < 15; i++) {
            want.add(Theme.POS_ACCEL1_STEP);
        }
        for (int i = 0; i < 6; i++) {
            want.add(Theme.POS_ACCEL2_STEP);
        }
        eq(want, k);
        eq(1, PositionHold.stage(Theme.POS_ACCEL1_MS - 1));
        eq(Theme.POS_ACCEL1_STEP, PositionHold.stage(Theme.POS_ACCEL1_MS));
        eq(Theme.POS_ACCEL1_STEP, PositionHold.stage(Theme.POS_ACCEL2_MS - 1));
        eq(Theme.POS_ACCEL2_STEP, PositionHold.stage(Theme.POS_ACCEL2_MS));
        eq(1500L, Theme.POS_ACCEL1_MS);
        eq(3000L, Theme.POS_ACCEL2_MS);
        eq(5, Theme.POS_ACCEL1_STEP);
        eq(20, Theme.POS_ACCEL2_STEP);
        eq(400L, Theme.Timing.HOLD_DELAY.ms);
        eq(100L, Theme.Timing.HOLD_REPEAT.ms);
        // Plants: the stages swapped in time, and no acceleration, each give another list
        check(!want.equals(plantStages(true)), "the plant with the stages swapped differs");
        check(!want.equals(plantStages(false)), "the plant with no acceleration differs");
    }

    private static List<Integer> plantStages(boolean swapped) {
        List<Integer> out = new ArrayList<>();
        out.add(1);
        for (long t = Theme.Timing.HOLD_DELAY.ms; t <= 3500; t += Theme.Timing.HOLD_REPEAT.ms) {
            int k = swapped ? (t >= Theme.POS_ACCEL1_MS ? 20 : 1) : 1;
            out.add(k);
        }
        return out;
    }

    static void landsOnStop() throws Exception {
        Mem s = signAt(0, 100);
        int max = sign(s).span()[1];
        sign(s).put(max - 3, 100);
        Rig r = new Rig(() -> sign(s));
        PositionHold h = new PositionHold(r);
        eq(PositionHold.MOVED, h.press(1, 0, 0));
        check(h.tick(Theme.POS_ACCEL2_MS), "the 20-step tick takes what is left");
        eq(max, sign(s).at()[0]);
        eq(Arrays.asList(1, 2), r.steps);
        check(!h.tick(Theme.POS_ACCEL2_MS + 100), "the repeat ends at the stop");
        check(!h.can(1, 0), "the arrow is dim");
        h.release();
        eq(1, h.entries());
        // Plant: a host that only answers for the step asked would stop short of the stop
        fails("a core that never tries a smaller step", () -> {
            Mem t = signAt(0, 100);
            t.write(new HashMap<>(Map.of(HudMode.STANDARD.keys[0], HudPlaces.area(t.m)[0] + sign(t).span()[1] - 3 - HudLayout.margin(HudPlaces.size(t.m), HudPlaces.area(t.m)))));
            PositionHold plant = new PositionHold(new Rig(() -> sign(t)) {
                @Override
                public boolean fits(int dx, int dy, int k) {
                    return k == 1 ? super.fits(dx, dy, k) : false;
                }
            });
            plant.press(1, 0, 0);
            plant.tick(Theme.POS_ACCEL2_MS);
            check(sign(t).at()[0] == sign(t).span()[1], "landed on the stop");
        });
    }

    static void deadPress() throws Exception {
        Mem s = signAt(0, 100);
        Rig r = new Rig(() -> sign(s));
        PositionHold h = new PositionHold(r);
        check(!h.can(-1, 0), "dim before");
        eq(PositionHold.STUCK, h.press(-1, 0, 0));
        h.release();
        eq(0, h.entries());
        eq(0, r.begins);
        eq(0, r.lifts);
        eq(0, sign(s).at()[0]);
        check(!h.can(-1, 0), "dim after");
        check(h.can(1, 0), "the other way is free");
    }

    /* ------------------------------------------------------------------ stops and fits */

    /** Standard's gear box on the HUD, with the blockage off so it is the only thing in the way. */
    private static int[] gear() {
        return HudCar.gearBox(HudMode.STANDARD, false);
    }

    private static Mem arrowsAt(int leftInset, int leftTop, int rightInset, int rightTop) {
        Mem s = new Mem();
        s.m.put(SettingsCodec.HUD_CAR_BLOCKAGE, false);
        String[] k = SettingsCodec.HUD_ARROW_KEYS[HudMode.STANDARD.ordinal()];
        s.m.put(k[0], leftInset);
        s.m.put(k[1], leftTop);
        s.m.put(k[2], rightInset);
        s.m.put(k[3], rightTop);
        return s;
    }

    private static PositionTargets.Arrow arrow(Mem s, int side) {
        return new PositionTargets.Arrow(s, HudMode.STANDARD, side);
    }

    /* ------------------------------------------------------------------ sign */

    static void signReleases() throws Exception {
        Mem s = new Mem();
        s.m.putAll(HudPlaces.choose(HudPlaces.BESIDE));
        check(HudPlaces.choice(s.m) != 0, "a place is chosen");
        PositionTargets.Sign t = sign(s);
        List<String> keys = Arrays.asList(t.keys());
        check(keys.contains(SettingsCodec.HUD_PLACE), "the touch's keys cover the choice");
        Rig r = new Rig(() -> sign(s));
        PositionHold h = new PositionHold(r);
        int[] was = sign(s).at();
        eq(PositionHold.MOVED, h.press(0, 1, 0));
        h.release();
        eq(0, HudPlaces.choice(s.m));
        eq(was[1] + 1, sign(s).at()[1]);
        eq(was[0], sign(s).at()[0]);
        eq(1, h.entries());
        // Plant: a put that leaves the choice in place
        fails("a move that leaves the place chosen", () -> {
            Mem p = new Mem();
            p.m.putAll(HudPlaces.choose(HudPlaces.BESIDE));
            PositionTarget lax = new PositionTargets.Sign(p, HudMode.STANDARD) {
                @Override
                public void put(int across, int down) {
                    int[] b = HudLayout.box(HudPlaces.area(p.m)[0] + across, HudPlaces.area(p.m)[1] + down, HudPlaces.size(p.m), HudPlaces.area(p.m));
                    p.write(HudPlaces.set(HudMode.STANDARD, b[0], b[1]));
                }
            };
            lax.put(lax.at()[0], lax.at()[1] + 1);
            eq(0, HudPlaces.choice(p.m));
        });
    }

    static void resetSign() throws Exception {
        Mem s = new Mem();
        s.m.put(SettingsCodec.HUD_SIZE, 70);
        sign(s).put(300, 20);
        Map<String, Object> w = sign(s).resetWrites();
        check(!w.containsKey(SettingsCodec.HUD_SIZE), "no size in the reset");
        s.write(w);
        eq(70, HudPlaces.size(s.m));
        int[] seed = HudPlaces.seed(s.m, HudPlaces.area(s.m), HudMode.STANDARD);
        int[] area = HudPlaces.area(s.m);
        int mgn = HudLayout.margin(70, area);   // D26 fault 4: the readout counts from the ring
        eq(new int[] {seed[0] - area[0] + mgn, seed[1] - area[1] + mgn}, sign(s).at());
        check(sign(s).resetWrites().isEmpty(), "at the seed there is nothing to reset (no entry)");
        // Plant: a reset that writes the size
        fails("Reset writing the size", () -> {
            Map<String, Object> bad = new HashMap<>(sign(s).resetWrites());
            bad.put(SettingsCodec.HUD_SIZE, HudLayout.DEFAULT_SIZE);
            check(!bad.containsKey(SettingsCodec.HUD_SIZE), "no size");
        });
    }

    static void resetArrows() throws Exception {
        Mem s = arrowsAt(50, 100, 60, 100);
        String[] dyn = SettingsCodec.HUD_ARROW_KEYS[HudMode.DYNAMIC.ordinal()];
        s.m.put(dyn[0], 70);
        s.m.put(dyn[1], 120);
        Map<String, Object> w = new PositionTargets.Arrow(s, HudMode.DYNAMIC, HudArrows.LEFT).resetWrites();
        for (String key : w.keySet()) {
            check(Arrays.asList(dyn).contains(key), "only Dynamic's keys: " + key);
        }
        eq(null, w.get(dyn[0]));
        check(w.size() == 4 && w.containsKey(dyn[3]), "its two arrows' four place keys");
    }

    static void holdOneEntry() throws Exception {
        final long[] clock = {0};
        Mem s = signAt(0, 100);
        UndoSeries series = new UndoSeries(() -> clock[0], 4000, new UndoWindow.Timer() {
            @Override
            public void after(long ms) {
            }

            @Override
            public void cancel() {
            }
        });
        Rig r = new Rig(() -> sign(s));
        r.onBegin = () -> {
            series.changing(HudMode.STANDARD, new HashMap<String, Object>(s.m), sign(s).keys());
            series.hold();
        };
        PositionHold h = new PositionHold(r);
        h.press(1, 0, 0);
        long at = Theme.Timing.HOLD_DELAY.ms;
        for (int i = 0; i < 200 && h.tick(at); i++) {
            clock[0] = at;
            series.change();
            at += Theme.Timing.HOLD_REPEAT.ms;
        }
        check(sign(s).at()[0] > 100, "it moved");
        clock[0] = 20000;
        check(series.holding(), "held until the lift");
        h.release();
        series.release();
        eq(1, h.entries());
        eq(1, r.begins);
        Map<String, Object> back = series.undo();
        s.write(back);
        eq(0, sign(s).at()[0]);
    }

    static void oneHold() throws Exception {
        Mem s = signAt(300, 100);
        Rig r = new Rig(() -> sign(s));
        PositionHold h = new PositionHold(r);
        eq(PositionHold.MOVED, h.press(1, 0, 0));
        eq(PositionHold.IGNORED, h.press(-1, 0, 5));
        eq(301, sign(s).at()[0]);
        check(h.held(), "the first hold goes on");
        check(h.tick(Theme.Timing.HOLD_DELAY.ms), "and keeps its direction");
        eq(302, sign(s).at()[0]);
        h.release();
        check(!h.held(), "a release ends it");
        check(!h.tick(5000), "no repeat after the release");
        eq(1, h.entries());
        eq(1, r.lifts);
        // The pad ends a hold on every path, cancels both timers, and commits any staged edits (F4): pinned whole
        pins().same("PositionPad", "void release()", "{Anim.cancel(begin);every.stop();core.release();across.cancel();down.cancel();source.get().commit();for(Arrowa:arrows){a.up();}press.reset();}");
        // Plant: a core where a second press takes over (checked on the source: the guard is the first line of press)
        pins().times("PositionHold", "if(down){returnIGNORED;}", 1);
    }

    /* ------------------------------------------------------------------ match switches and the right arrow */

    private static Mem pair(boolean height, boolean distance) {
        Mem s = arrowsAt(100, 150, 100, 150);
        s.m.put(SettingsCodec.HUD_MATCH_HEIGHT, height);
        s.m.put(SettingsCodec.HUD_MATCH_DISTANCE, distance);
        return s;
    }

    static void matches() throws Exception {
        // J14: distance matched, height not: the left arrow right is one in the right arrow's inset too
        Mem d = pair(false, true);
        PositionHold h = new PositionHold(new Rig(() -> arrow(d, HudArrows.LEFT)));
        eq(PositionHold.MOVED, h.press(1, 0, 0));
        h.release();
        eq(101, HudArrows.place(d.m, HudMode.STANDARD, HudArrows.LEFT)[0]);
        eq(101, HudArrows.place(d.m, HudMode.STANDARD, HudArrows.RIGHT)[0]);
        eq(150, HudArrows.place(d.m, HudMode.STANDARD, HudArrows.RIGHT)[1]);
        // J15: height matched, distance not: both tops go down, the insets stay
        Mem t = pair(true, false);
        PositionHold g = new PositionHold(new Rig(() -> arrow(t, HudArrows.LEFT)));
        eq(PositionHold.MOVED, g.press(0, 1, 0));
        g.release();
        eq(151, HudArrows.place(t.m, HudMode.STANDARD, HudArrows.LEFT)[1]);
        eq(151, HudArrows.place(t.m, HudMode.STANDARD, HudArrows.RIGHT)[1]);
        eq(100, HudArrows.place(t.m, HudMode.STANDARD, HudArrows.LEFT)[0]);
        eq(100, HudArrows.place(t.m, HudMode.STANDARD, HudArrows.RIGHT)[0]);
        // A16: the touch's keys are the mode's five (the last dragged one too) and so cover everything a drag wrote
        eq(Arrays.asList(SettingsCodec.HUD_ARROW_KEYS[HudMode.STANDARD.ordinal()]), Arrays.asList(arrow(t, HudArrows.LEFT).keys()));
    }

    static void rightArrow() throws Exception {
        for (int size : new int[] {10, 100}) {
            Mem s = arrowsAt(100, 150, 100, 150);
            s.m.put(SettingsCodec.HUD_SIZE, size);
            s.m.put(SettingsCodec.HUD_MATCH_HEIGHT, false);
            s.m.put(SettingsCodec.HUD_MATCH_DISTANCE, false);
            PositionTargets.Arrow a = arrow(s, HudArrows.RIGHT);
            int[] was = a.at();
            String text = a.text(true);
            PositionHold h = new PositionHold(new Rig(() -> arrow(s, HudArrows.RIGHT)));
            h.press(1, 0, 0);
            h.release();
            PositionTargets.Arrow now = arrow(s, HudArrows.RIGHT);
            eq(was[0] + 1, now.at()[0]);
            eq(Integer.parseInt(text.replace(" px", "")) - 1 + " px", now.text(true));
            int[] area = HudPlaces.area(s.m);
            int[] box = HudArrows.box(s.m, HudMode.STANDARD, HudArrows.RIGHT);
            eq(area[2] - box[2] - (box[0] - area[0]) + " px", now.text(true));
        }
        // Plant: the readout counted from the left would rise
        fails("a readout counted from the left", () -> {
            Mem s = arrowsAt(100, 150, 100, 150);
            PositionTarget r = arrow(s, HudArrows.RIGHT);
            int before = r.at()[0];
            r.put(before + 1, r.at()[1]);
            check(Integer.parseInt(r.text(true).replace(" px", "")) > Integer.parseInt(String.valueOf(before)), "rises");
        });
    }

    static void edgeLook() throws Exception {
        Mem s = new Mem();
        s.m.put(SettingsCodec.POWER_HUD_LOOK, PowerBar.LOOK_EDGE_FILL);
        PositionTargets.Power p = new PositionTargets.Power(s, HudMode.STANDARD);
        check(p.locked(false) && !p.locked(true), "Down is locked, Across is free");
        eq(new int[] {Theme.POWER_EDGE_POS_MIN, Theme.POWER_EDGE_POS_MAX, 0, 0}, p.span());
        eq("A band moves along its edge only", PositionTargets.state(p));
        check(!PositionTargets.fits(p, 0, 1, 1) && !PositionTargets.fits(p, 0, -1, 1), "no Down step");
        Map<String, Object> before = new HashMap<>(s.m);
        p.put(p.at()[0], 40);
        eq(PowerBar.look(before).edgePos, PowerBar.look(s.m).edgePos);
        PositionHold h = new PositionHold(new Rig(() -> new PositionTargets.Power(s, HudMode.STANDARD)));
        eq(PositionHold.STUCK, h.press(0, 1, 0));
        h.release();
        eq(PowerBar.look(before).edgePos, PowerBar.look(s.m).edgePos);
        // One percent a step, and a stop at 50 that is dim with no write beyond it
        s.m.put(SettingsCodec.POWER_EDGE_POS, Theme.POWER_EDGE_POS_MAX - 1);
        PositionHold g = new PositionHold(new Rig(() -> new PositionTargets.Power(s, HudMode.STANDARD)));
        eq(PositionHold.MOVED, g.press(1, 0, 0));
        eq(Theme.POWER_EDGE_POS_MAX, new PositionTargets.Power(s, HudMode.STANDARD).at()[0]);
        check(!g.can(1, 0), "dim at +50");
        g.release();
        s.m.put(SettingsCodec.POWER_EDGE_POS, Theme.POWER_EDGE_POS_MIN);
        check(!new PositionHold(new Rig(() -> new PositionTargets.Power(s, HudMode.STANDARD))).can(-1, 0), "dim at -50");
        eq("-50 %", new PositionTargets.Power(s, HudMode.STANDARD).text(true));
        eq("–", new PositionTargets.Power(s, HudMode.STANDARD).text(false));
        // Plant: a Down slider that writes the edge
        fails("Down writing the edge", () -> {
            Mem t = new Mem();
            t.m.put(SettingsCodec.POWER_HUD_LOOK, PowerBar.LOOK_EDGE_FILL);
            PositionTarget lax = new PositionTargets.Power(t, HudMode.STANDARD) {
                @Override
                public void put(int across, int down) {
                    t.m.put(SettingsCodec.POWER_EDGE_POS, down);
                }
            };
            lax.put(0, 20);
            eq(0, PowerBar.look(t.m).edgePos);
        });
    }

    /* ------------------------------------------------------------------ the floating bar */

    private static PositionTargets.Room room(final int w, final int h) {
        return new PositionTargets.Room() {
            @Override
            public int[] area() {
                return new int[] {w, h, 0, 0};
            }

            @Override
            public float density() {
                return 1.5f;
            }
        };
    }

    static void floatRoundTrip() throws Exception {
        // Every room from 1 to 2400 pixels: a pixel goes to the stored value and comes back as the same pixel
        for (int room = 1; room <= 2400; room++) {
            int bar = Math.min(room, 64);
            for (int px = 0; px <= room - bar; px++) {
                int fine = RailDrag.fine(px, room, bar);
                check(RailDrag.finePx(fine, room, bar) == px, "room " + room + " px " + px);
            }
        }
        Mem s = new Mem();
        PositionTargets.Floating f = new PositionTargets.Floating(s, room(2400, 1274));
        int[] span = f.span();
        PositionHold h = new PositionHold(new Rig(() -> new PositionTargets.Floating(s, room(2400, 1274))));
        int[] was = f.at();
        eq(PositionHold.MOVED, h.press(1, 0, 0));
        h.release();
        eq(was[0] + 1, new PositionTargets.Floating(s, room(2400, 1274)).at()[0]);
        eq(was[1], new PositionTargets.Floating(s, room(2400, 1274)).at()[1]);
        check(span[1] > 0, "there is room");
        // The window and the target share the two functions: the window's rest place is PowerBar.floatBox of the stored value
        pins().times("PowerWindow", "PowerBar.floatBox(fine[0],fine[1],winW,winH,area)", 1);
        pins().times("PositionTargets", "PowerBar.floatBox(", 2);
        pins().times("PositionTargets", "PowerBar.floatFine(", 2);
        // The stored value reads back to the pixel for the full bar at the stop
        PositionTarget end = new PositionTargets.Floating(s, room(2400, 1274));
        end.put(end.span()[1], end.span()[3]);
        eq(end.span()[1], new PositionTargets.Floating(s, room(2400, 1274)).at()[0]);
        eq(end.span()[3], new PositionTargets.Floating(s, room(2400, 1274)).at()[1]);
        // Plant: a floor in place of a round loses pixels at some room
        fails("a round that loses a pixel", () -> {
            for (int room = 1; room <= 2400; room++) {
                int bar = Math.min(room, 64);
                int room2 = Math.max(0, room - bar);
                for (int px = 0; px <= room2; px++) {
                    int fine = room2 == 0 ? 0 : Math.round(px * 100f / room2);
                    check(Math.round(fine / 100f * room2) == px, "lost at " + room + " " + px);
                }
            }
        });
    }

    static void thinBar() throws Exception {
        Mem s = new Mem();
        s.m.put(SettingsCodec.POWER_MINI, true);
        s.m.put(SettingsCodec.POWER_X, 1234);
        s.m.put(SettingsCodec.POWER_Y, 4321);
        PositionTargets.Floating f = new PositionTargets.Floating(s, room(2400, 1274));
        eq(Arrays.asList(SettingsCodec.POWER_MINI_X, SettingsCodec.POWER_MINI_Y), Arrays.asList(f.keys()));
        PositionHold h = new PositionHold(new Rig(() -> new PositionTargets.Floating(s, room(2400, 1274))));
        eq(PositionHold.MOVED, h.press(0, 1, 0));
        h.release();
        check(s.m.containsKey(SettingsCodec.POWER_MINI_X) && s.m.containsKey(SettingsCodec.POWER_MINI_Y), "the thin bar's place is written");
        eq(1234, s.m.get(SettingsCodec.POWER_X));
        eq(4321, s.m.get(SettingsCodec.POWER_Y));
        eq("Thin power bar", f.name());
        // A20: the bar is minimized mid-hold: it is not the item the touch began on, so nothing is written to the other form
        Mem full = new Mem();
        PositionTarget began = new PositionTargets.Floating(full, room(2400, 1274));
        Object[] held = {began.owner(), began.name()};
        full.m.put(SettingsCodec.POWER_MINI, true);
        check(!PositionTargets.sameItem(held, new PositionTargets.Floating(full, room(2400, 1274))), "minimizing is another item");
        check(PositionTargets.sameItem(null, began), "no touch open: nothing to compare");
        check(PositionTargets.sameItem(held, began), "the same form is the same item");
        pins().times("PositionPad", "returnPositionTargets.sameItem(heldItem,t)&&PositionTargets.fits(t,dx,dy,k);", 1);
    }

    static void fallBack() throws Exception {
        Mem s = new Mem();
        s.m.put(SettingsCodec.HUD_SIGNALS, false);
        eq(PositionTargets.ITEM_SIGN, PositionTargets.usable(s.m, HudMode.STANDARD, PositionTargets.ITEM_LEFT));
        eq(PositionTargets.ITEM_SIGN, PositionTargets.usable(s.m, HudMode.STANDARD, PositionTargets.ITEM_RIGHT));
        s.m.put(SettingsCodec.HUD_SIGNALS, true);
        eq(PositionTargets.ITEM_LEFT, PositionTargets.usable(s.m, HudMode.STANDARD, PositionTargets.ITEM_LEFT));
        eq(PositionTargets.ITEM_SIGN, PositionTargets.usable(s.m, HudMode.STANDARD, PositionTargets.ITEM_SIGN));
        // The power bar is off the HUD until its switch is on
        s.m.put(SettingsCodec.POWER_HUD, false);
        eq(PositionTargets.ITEM_SIGN, PositionTargets.usable(s.m, HudMode.STANDARD, PositionTargets.ITEM_POWER));
        s.m.put(SettingsCodec.POWER_HUD, true);
        eq(PositionTargets.ITEM_POWER, PositionTargets.usable(s.m, HudMode.STANDARD, PositionTargets.ITEM_POWER));
        eq(PositionTargets.ITEM_LEFT, PositionTargets.itemOf(LayoutModel.Part.ARROW_LEFT));
        eq(PositionTargets.ITEM_RIGHT, PositionTargets.itemOf(LayoutModel.Part.BAND_RIGHT));
        eq(-1, PositionTargets.itemOf(LayoutModel.Part.TOP));
    }

    static void matchChip() throws Exception {
        Mem s = pair(false, false);
        // The pair is unmatched: the left one is not at the right one's height
        String[] k = SettingsCodec.HUD_ARROW_KEYS[HudMode.STANDARD.ordinal()];
        s.m.put(k[3], 300);
        LayoutModel lm = new LayoutModel(s, new HudModes(), () -> 0L);
        lm.open();
        Map<String, Object> keep = new HashMap<>();
        for (String key : HudArrows.allKeys()) {
            keep.put(key, s.m.get(key));
        }
        LayoutModel.Entry e = lm.prepareSwitch(true);
        lm.commit(e);
        eq(Boolean.TRUE, s.m.get(SettingsCodec.HUD_MATCH_HEIGHT));
        eq(HudArrows.place(s.m, HudMode.STANDARD, HudArrows.LEFT)[1], HudArrows.place(s.m, HudMode.STANDARD, HudArrows.RIGHT)[1]);
        UndoSeries series = new UndoSeries(() -> 0L, 4000, new UndoWindow.Timer() {
            @Override
            public void after(long ms) {
            }

            @Override
            public void cancel() {
            }
        });
        Mem before = pair(false, false);
        before.m.put(k[3], 300);
        series.changing(e.mode, new HashMap<String, Object>(before.m), e.keys);
        s.write(series.undo());
        for (String key : HudArrows.allKeys()) {
            eq(before.m.get(key), s.m.get(key));
        }
        check(pins().body("LayoutPage", "private void match(boolean height)", 1).contains("widgets.resetFor(e.mode,e.label,e.keys);model.commit(e);"), "one entry for the switch and every arrow");
        // Plant: an entry that leaves the other arrow's keys out cannot put the pair back
        fails("the entry leaves a key out", () -> {
            Mem t = pair(false, false);
            t.m.put(k[3], 300);
            Mem snap = new Mem();
            snap.m.putAll(t.m);
            LayoutModel lm2 = new LayoutModel(t, new HudModes(), () -> 0L);
            lm2.open();
            LayoutModel.Entry e2 = lm2.prepareSwitch(true);
            lm2.commit(e2);
            UndoSeries u = new UndoSeries(() -> 0L, 4000, new UndoWindow.Timer() {
                @Override
                public void after(long ms) {
                }

                @Override
                public void cancel() {
                }
            });
            u.changing(e2.mode, new HashMap<String, Object>(snap.m), SettingsCodec.HUD_MATCH_HEIGHT);
            t.write(u.undo());
            eq(snap.m.get(k[3]), t.m.get(k[3]));
        });
    }

    static void readouts() throws Exception {
        Mem s = new Mem();
        PositionTargets.Sign t = sign(s);
        // L11b 2: the box never leaves the display, so the least readout is the margin at a display edge
        t.put(0, 0);
        eq(sign(s).span()[0] + " px", sign(s).text(true));
        eq(sign(s).span()[3] - sign(s).at()[1] + " px", sign(s).text(false));
        sign(s).put(sign(s).span()[1], sign(s).span()[3]);
        eq(sign(s).span()[1] + " px", sign(s).text(true));
        eq("0 px", sign(s).text(false));
        // A 4-digit screen pixel, and a band in percent
        Mem bigStore = new Mem();
        PositionTarget big = new PositionTargets.Floating(bigStore, room(2600, 1274));
        big.put(big.span()[1], 0);
        check(big.span()[1] >= 1000, "a 4-digit value exists");
        eq(big.span()[1] + " px", new PositionTargets.Floating(bigStore, room(2600, 1274)).text(true));
        eq("+12 %", PositionTargets.signedPercent(12));
        eq("0 %", PositionTargets.signedPercent(0));
        eq("+1.2 %", PositionTargets.bandText(12));
        eq("-0.5 %", PositionTargets.bandText(-5));
        eq("0.0 %", PositionTargets.bandText(0));
    }

    /** CP49: for every position target kind the lowest place reads 0, one step up reads one more, the default line follows, and the stored values are the drawn places. */
    static void downFromBottom() throws Exception {
        Mem s = new Mem();
        PositionTarget[] kinds = {sign(s), new PositionTargets.Arrow(s, HudMode.STANDARD, HudArrows.LEFT), new PositionTargets.Power(s, HudMode.STANDARD),
            new PositionTargets.Sprint(s, HudMode.STANDARD), new PositionTargets.Floating(s, room(2400, 1274))};
        for (PositionTarget k : kinds) {
            String n = k.name();
            int[] span = k.span();
            int[] was = k.at();
            // the readout is the span's most down minus the stored place, whichever place the item stands at
            eq(span[3] - was[1] + " px", k.text(false));
            eq(span[3] - k.home()[1] + " px", k.homeText(false));
            k.put(was[0], span[3]);
            PositionTarget low = fresh(k, s);
            check(low.at()[1] == span[3] && low.text(false).equals("0 px"), n + ": the lowest place reads 0");
            low.put(low.at()[0], span[3] - 1);
            PositionTarget up = fresh(k, s);
            check(up.at()[1] == span[3] - 1 && up.text(false).equals("1 px"), n + ": one step up reads 1, stored one less than the lowest");
        }
        // the percent kinds: a band's readout and the banner's source
        PositionTargets.Band b = new PositionTargets.Band(s, HudMode.STANDARD, SignalLook.LEFT);
        if (!b.locked(false)) {
            int r = b.span()[3];
            eq(PositionTargets.bandText(r - b.at()[1]), b.text(false));
        }
        check(pins().flat("CameraPage").contains("Theme.PERCENT-curY)+\"%\""), "the camera banner's Up/down counts from the bottom");
        check(pins().flat("CameraPage").contains("Theme.PERCENT-defY)+\"%\""), "the camera banner's default counts from the bottom");
    }

    private static PositionTarget fresh(PositionTarget k, Mem s) {
        if (k instanceof PositionTargets.Floating) {
            return new PositionTargets.Floating(s, room(2400, 1274));
        }
        return ((PositionTargets.Base) k).again(s);
    }

    static void oneCore() throws Exception {
        SourcePins p = pins();
        // J23: no hold timing literal in the control, and the repeat is the one in Theme.Timing
        for (String cls : new String[] {"PositionPad", "PositionHold", "PositionTargets"}) {
            String code = p.flat(cls);
            for (String bad : new String[] {"1500", "3000", "400L", "100L", "HOLD_ACCEL"}) {
                check(!code.contains(bad), cls + " has the literal " + bad);
            }
        }
        // A24: one core (the pad's), one repeat timer built from HOLD_REPEAT, and the old nudge bar and its tokens are gone
        p.times("PositionPad", "newPositionHold(", 1);
        p.timesAll("newPositionHold(", 1);
        p.timesAll("HOLD_ACCEL", 0);
        p.timesAll("NudgeHold", 0);
        p.times("PositionPad", "newAnim.Every(Theme.Timing.HOLD_REPEAT,", 1);
        // The users: each page builds its control from a target, and none from its own hold
        p.times("HudPage", "newHudPosition(", 1);
        p.times("HudPage", "PositionTargets.Sign(", 0);
        p.times("HudPosition", "PositionTargets.of(", 1);
        p.times("LayoutPage", "PositionTargets.of(", 1);
        p.times("SettingsActivity", "PositionTargets.Floating(", 3);
        p.times("SettingsActivity", "PositionTargets.Rail(", 1);
    }

    /** F10: the pad sits on the HUD pages only, bound to the Standard targets the Layout page uses. */
    static void padOnHud() throws Exception {
        SourcePins p = pins();
        String screen = p.body("SettingsActivity", "void powerScreen()", 1);
        String hud = p.body("SettingsActivity", "void powerHud()", 1);
        String padCard = p.body("TurnSignalsPage", "LinearLayout padCard()", 1);
        String turn = p.flat("TurnSignalsPage");
        padPages(screen, hud, padCard, turn);
        fails("the Screen card on a HUD target", () -> padPages(screen.replace("PositionTargets.Floating(", "PositionTargets.of("), hud, padCard, turn));
        fails("the Turn signals card bound to a fixed signal", () -> padPages(screen, hud, padCard.replace("returnmoves;", "returnPositionTargets.ITEM_LEFT;"), turn));
        fails("a pad on a widgets the page does not clear", () -> padPages(screen, hud.replace("newHudPosition(this,prefs,widgets,", "newHudPosition(this,prefs,other,"), padCard, turn));
        fails("a signals pad on a widgets the page does not clear", () -> padPages(screen, hud, padCard.replace("newHudPosition(context,prefs,widgets,", "newHudPosition(context,prefs,other,"), turn));
        fails("the card shown on every look", () -> padPages(screen, hud, padCard, turn.replace("row(Applies.Turn.PAD,padCard())", "row(Applies.Turn.LOOK,padCard())")));
        // The card shows for the arrow and place looks and never on the corner glow, and never with the switch off
        for (int look = 0; look < Theme.SIGNAL_LOOK_NAMES.length; look++) {
            eq(look != SignalLook.CORNER, Applies.turnRow(Applies.Turn.PAD, true, look, false));
            eq(look != SignalLook.CORNER, Applies.turnRow(Applies.Turn.PAD, true, look, true));
            eq(false, Applies.turnRow(Applies.Turn.PAD, false, look, false));
        }
        fails("the card shown on the corner glow", () -> eq(false, Applies.turnRow(Applies.Turn.LOOK, true, SignalLook.CORNER, false)));
        p.times("SettingsActivity", "newPositionPad(", 0);   // none of its own: the two Screen cards are made by screenPad, as HudPosition's pad with the HUD / Screen chip (7 Dec list e)
        p.times("SettingsActivity", "screenPad(PositionTargets.ITEM_", 2);
        // A move on the page is the move Layout makes in Standard: the same target class, so the same stored keys
        for (int item : new int[] {PositionTargets.ITEM_LEFT, PositionTargets.ITEM_RIGHT}) {
            Mem page = arrowsAt(100, 150, 100, 150);
            Mem layout = arrowsAt(100, 150, 100, 150);
            PositionHold a = new PositionHold(new Rig(() -> PositionTargets.of(page, HudMode.STANDARD, item)));
            PositionHold b = new PositionHold(new Rig(() -> PositionTargets.of(layout, HudMode.STANDARD, item)));
            eq(PositionHold.MOVED, a.press(0, 1, 0));
            eq(PositionHold.MOVED, b.press(0, 1, 0));
            a.release();
            b.release();
            eq(layout.m.toString(), page.m.toString());
            check(!page.m.isEmpty(), "the move reached the store");
        }
        Mem s = new Mem();
        eq(Arrays.toString(new PositionTargets.Power(s, HudMode.STANDARD).keys()), Arrays.toString(PositionTargets.of(s, HudMode.STANDARD, PositionTargets.ITEM_POWER).keys()));
    }

    private static void padPages(String screen, String hud, String padCard, String turn) {
        check(screen.contains("screenPad(PositionTargets.ITEM_POWER,") && screen.contains("PositionTargets.Floating(PositionTargets.store(prefs),floatRoom())") && screen.contains("Positiononthescreen"), "Power bar > Screen has the floating bar's card");
        check(hud.contains("newHudPosition(this,prefs,widgets,") && hud.contains("returnPositionTargets.ITEM_POWER;") && hud.contains("layoutOpener()"), "Power bar > HUD has a card on the bar, in the mode shown, with the Layout button");
        check(padCard.contains("newHudPosition(context,prefs,widgets,") && padCard.contains("returnmoves;") && padCard.contains("layoutPage"), "Turn signals has a card on the chosen signal, on the activity's widgets, with the Layout button");
        check(!hud.contains("HudMode.STANDARD") && !padCard.contains("HudMode.STANDARD"), "no HUD card is hard-wired to Standard");
        check(turn.contains("row(Applies.Turn.PAD,padCard())") && padCard.contains("PositionTargets.ITEM_LEFT") && padCard.contains("PositionTargets.ITEM_RIGHT") && !turn.contains("position(\"Position"), "one card, Left and Right chips, no old position sliders");
    }

    static void owners() throws Exception {
        check(new PositionTargets.Sign(new Mem(), HudMode.STANDARD).owner() != null, "the sign has an owner");
        check(new PositionTargets.Floating(new Mem(), room(2400, 1274)).owner() != null, "the floating bar has an owner");
        check(!new PositionTargets.Floating(new Mem(), room(2400, 1274)).owner().equals(HudMode.STANDARD), "and it is no HUD mode");
        for (HudMode mode : HudMode.values()) {
            check(new PositionTargets.Arrow(new Mem(), mode, HudArrows.LEFT).owner() != null && new PositionTargets.Power(new Mem(), mode).owner() != null, "an owner in " + mode);
        }
        UndoSeries series = new UndoSeries(() -> 0L, 4000, new UndoWindow.Timer() {
            @Override
            public void after(long ms) {
            }

            @Override
            public void cancel() {
            }
        });
        Map<String, Object> m = new HashMap<>();
        m.put("a", 1);
        m.put("b", 2);
        series.changing(HudMode.STANDARD, m, "a");
        m.put("a", 5);
        series.changing(PositionTargets.Floating.OWNER, m, "b");
        // One Undo takes back the floating bar's change only: the sign's snapshot was dropped
        Map<String, Object> back = series.undo();
        check(!back.containsKey("a") && back.containsKey("b"), "one Undo never reverts both: " + back);
        // Plant: a null owner joins whichever series is open, and one Undo would take both back
        UndoSeries joined = new UndoSeries(() -> 0L, 4000, new UndoWindow.Timer() {
            @Override
            public void after(long ms) {
            }

            @Override
            public void cancel() {
            }
        });
        joined.changing(HudMode.STANDARD, m, "a");
        joined.changing(null, m, "b");
        check(joined.undo().containsKey("a"), "the null owner joined the sign's series, which is what A4 forbids");
        pins().times("PositionPad", "widgets.dragBegin(t.owner(),t.keys());", 1);
    }

    static void undoShowsMode() throws Exception {
        Mem s = new Mem();
        LayoutModel lm = new LayoutModel(s, new HudModes(), () -> 0L);
        lm.open();
        lm.record("HUD sign position", HudMode.DYNAMIC, new String[] {"x"});
        eq(HudMode.DYNAMIC, lm.last().mode);
        eq(HudMode.DYNAMIC, lm.undone());
        check(lm.undone() == null, "once");
        // The pages note the entry after every touch and Reset (the page's listener): pinned
        pins().times("LayoutPage", "model.record(target.label(),(HudMode)target.owner(),target.keys());", 1);
        pins().times("PositionPad", "listener.entry(t);", 2);
        // Plant: a page that notes nothing leaves Undo with no mode to show
        LayoutModel plant = new LayoutModel(new Mem(), new HudModes(), () -> 0L);
        plant.open();
        check(plant.undone() == null, "nothing noted, no mode");
    }

    static void onePredicate() throws Exception {
        // For states along a row: the dimming (can) and the step (press) agree, at the area's ends and beside a box
        int[] g = gear();
        int[] area = HudPlaces.area(new HashMap<String, Object>());
        int h0 = HudArrows.size(new HashMap<String, Object>())[1];
        List<Mem> states = new ArrayList<>();
        for (int d : new int[] {0, 1, 2, 5, 8}) {
            Mem a = arrowsAt(g[0] - area[0], g[1] - h0 - d, g[0] - area[0], g[1] - h0 - d);
            a.m.put(SettingsCodec.HUD_MATCH_HEIGHT, false);
            a.m.put(SettingsCodec.HUD_MATCH_DISTANCE, false);
            states.add(a);
        }
        states.add(signAt(0, 0));
        states.add(signAt(10000, 10000));
        int[][] dirs = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
        for (Mem s : states) {
            Supplier<PositionTarget> src = s.m.containsKey(HudMode.STANDARD.keys[0]) ? () -> sign(s) : () -> arrow(s, HudArrows.LEFT);
            for (int[] d : dirs) {
                PositionHold probe = new PositionHold(new Rig(src));
                boolean dim = probe.can(d[0], d[1]);
                Mem copy = new Mem();
                copy.m.putAll(s.m);
                Supplier<PositionTarget> csrc = s.m.containsKey(HudMode.STANDARD.keys[0]) ? () -> sign(copy) : () -> arrow(copy, HudArrows.LEFT);
                int[] was = csrc.get().at();
                PositionHold press = new PositionHold(new Rig(csrc));
                boolean moved = press.press(d[0], d[1], 0) == PositionHold.MOVED;
                press.release();
                eq(dim, moved);
                check(moved == !Arrays.equals(was, csrc.get().at()), "a press that moved changed the place");
            }
        }
        pins().times("PositionPad", "a.enable(core.can(a.dx,a.dy));", 1);
        pins().same("PositionHold", "boolean can(int dx, int dy)", "{returnhost.fits(dx,dy,1);}");
    }

    static void drawnPlace() throws Exception {
        // A10: a sign stored outside a shrunk area is read from where it is drawn, with no hidden write
        Mem s = new Mem();
        s.m.put(HudMode.STANDARD.keys[0], 1400);
        s.m.put(HudMode.STANDARD.keys[1], 400);
        s.m.put(SettingsCodec.HUD_INSET_RIGHT, 700);
        Map<String, Object> before = new HashMap<>(s.m);
        PositionTargets.Sign t = sign(s);
        int[] box = HudPlaces.box(s.m, HudMode.STANDARD);
        int[] area = HudPlaces.area(s.m);
        int mgn = HudLayout.margin(HudPlaces.size(s.m), area);   // D26 fault 4: the readout counts from the ring
        eq(new int[] {box[0] - area[0] + mgn, box[1] - area[1] + mgn}, t.at());
        check(t.at()[0] <= t.span()[1], "inside the span");
        t.at();
        t.text(true);
        PositionTargets.state(t);
        eq(before, new HashMap<String, Object>(s.m));
        pins().times("PositionTargets", "returnstandsAt(PowerHud.box(overlay(m,PowerHud.drag(m,mode,area[0]+across,area[1]+down)),mode),area,across,down,box);", 1);
    }

    static void holdAtStop() throws Exception {
        // F6: a hold that reaches the stop ends, and the opposite arrow moves at once (within the 100 ms of the next repeat)
        Mem s = signAt(0, 100);
        int max = sign(s).span()[1];
        sign(s).put(max - 1, 100);
        Rig r = new Rig(() -> sign(s));
        PositionHold h = new PositionHold(r);
        eq(PositionHold.MOVED, h.press(1, 0, 0));
        check(!h.can(1, 0), "dim at the stop");
        check(!h.tick(Theme.Timing.HOLD_REPEAT.ms), "the repeat ends at the stop");
        h.release();
        check(!h.held(), "the hold ended");
        eq(PositionHold.MOVED, h.press(-1, 0, Theme.Timing.HOLD_REPEAT.ms));
        h.release();
        eq(max - 1, sign(s).at()[0]);
        eq(2, h.entries());
        SourcePins p = pins();
        // The arrow is dimmed, never disabled, so it always gets its up and cancel; a dead press changes nothing (the core's STUCK)
        check(!p.flat("PositionPad").contains("setEnabled("), "no view of the pad is disabled");
        p.times("PositionPad", "voidenable(booleanon){setAlpha(on?1:Theme.DISABLED_ALPHA);}", 1);
        p.times("PositionPad", "if(event==PositionPress.UP||event==PositionPress.CANCEL){release();refresh();}", 1);
        // Plant: a dead press that still opened an entry
        Mem dead = signAt(0, 100);
        PositionHold d = new PositionHold(new Rig(() -> sign(dead)));
        eq(PositionHold.STUCK, d.press(-1, 0, 0));
        d.release();
        eq(0, d.entries());
    }

    /** The slider the way the pad drives it: one gesture, the claim at the down, a write (and so a refresh) in the middle of the drag. */
    private static final class Finger {
        final PositionPress press;
        final SliderGesture gesture = new SliderGesture(0, 1000, 1);
        final int id;
        final List<Long> values = new ArrayList<>();
        int begins;
        int lifts;
        boolean replaceOnRefresh;
        SliderGesture live = gesture;

        Finger(PositionPress press, int id) {
            this.press = press;
            this.id = id;
            gesture.setSpan(0, 1000);
        }

        final SliderGesture.Host host = new SliderGesture.Host() {
            @Override
            public void begin() {
                begins++;
            }

            @Override
            public void set(long value) {
                values.add(value);
                refresh();
            }

            @Override
            public void block() {
            }

            @Override
            public void lift() {
                lifts++;
            }
        };

        /** What the pad does on every write: the slider is shown again, between touches only. */
        void refresh() {
            if (replaceOnRefresh) {
                live = new SliderGesture(0, 1000, 1);
                live.setSpan(0, 1000);
                return;
            }
            if (!live.dragging()) {
                live.range(0, 1000);
                live.set(0);
            }
        }

        boolean touch(int kind, float x, float y) {
            if (kind == SliderGesture.DOWN) {
                if (!press.claim(id, 0)) {
                    return false;
                }
            } else if (!press.owns(id)) {
                return false;
            }
            live.touch(kind, x, y, 8f, host);
            if (kind == SliderGesture.UP || kind == SliderGesture.CANCEL) {
                press.release(id);
            }
            return true;
        }
    }

    static void onePress() throws Exception {
        // F7: one press at a time across the arrows and the sliders, from the touch down to that finger's up or cancel
        PositionPress press = new PositionPress();
        check(press.idle(), "idle at first");
        check(press.claim(0, 0), "an arrow claims at the down");
        check(!press.claim(1, 1) && !press.claim(PositionPress.FLAT, 1), "nothing else while it is held");
        press.release(1);
        check(!press.idle(), "another id's up changes nothing");
        press.release(0);
        check(press.claim(PositionPress.UPRIGHT, 0), "the next press works at once");
        check(!press.claim(2, 1), "an arrow is out while a slider is down");
        press.reset();
        check(press.idle(), "the page's exit lets go");
        // A resting slider finger (no value changed) keeps an arrow out: the claim was made at the down
        Finger rest = new Finger(press, PositionPress.FLAT);
        check(rest.touch(SliderGesture.DOWN, 100, 0), "the slider takes the touch");
        check(!press.claim(3, 1), "an arrow cannot start under a resting slider finger");
        check(rest.touch(SliderGesture.UP, 100, 0), "the lift");
        check(press.claim(3, 0), "and the arrow works the moment the finger is up");
        press.release(3);
        // A drag with a write in the middle: the same gesture goes on, every move reaches it, the lift closes the entry
        Finger drag = new Finger(press, PositionPress.UPRIGHT);
        drag.touch(SliderGesture.DOWN, 100, 0);
        drag.touch(SliderGesture.MOVE, 120, 0);
        drag.touch(SliderGesture.MOVE, 300, 0);
        drag.touch(SliderGesture.MOVE, 500, 0);
        eq(Arrays.asList(120L, 300L, 500L), drag.values);
        check(!press.claim(0, 1), "still held mid-drag");
        drag.touch(SliderGesture.UP, 500, 0);
        eq(1, drag.begins);
        eq(1, drag.lifts);
        check(press.idle(), "the lift releases");
        // A cancel releases and closes the entry too, and the next press works at once
        Finger cancelled = new Finger(press, PositionPress.FLAT);
        cancelled.touch(SliderGesture.DOWN, 100, 0);
        cancelled.touch(SliderGesture.MOVE, 200, 0);
        cancelled.touch(SliderGesture.CANCEL, 200, 0);
        eq(1, cancelled.lifts);
        check(press.idle() && press.claim(1, 0), "a cancel lets go");
        press.release(1);
        // Plant: a refresh that replaces the gesture leaves the later moves and the lift with nothing to do
        fails("the gesture replaced on a refresh", () -> {
            Finger bad = new Finger(press, PositionPress.FLAT);
            bad.replaceOnRefresh = true;
            bad.touch(SliderGesture.DOWN, 100, 0);
            bad.touch(SliderGesture.MOVE, 120, 0);
            bad.touch(SliderGesture.MOVE, 300, 0);
            bad.touch(SliderGesture.UP, 300, 0);
            eq(2, bad.values.size());
            eq(1, bad.lifts);
        });
        press.reset();
        SourcePins p = pins();
        // The pad: one gesture per slider for its life, the claim in the down branches, a dimmed press claims nothing and shows no ring
        p.times("PositionPad", "newSliderGesture(", 1);
        p.times("PositionPad", "press.claim(", 2);
        p.times("PositionPad", "if(!on||!press.claim(id,pointerId)){returnfalse;}", 1);
        p.times("PositionPad", "if(!core.can(dx,dy)||!press.claim(direction,e.getPointerId(e.getActionIndex()))){returntrue;}", 1);
        String flat = p.flat("PositionPad");
        check(flat.indexOf("press.claim(direction,") < flat.indexOf("face(true);"), "no pressed ring before the claim");
        check(flat.indexOf("press.claim(id,") < flat.indexOf("gesture.touch(kind,along,cross,slop,host);"), "the claim comes before the gesture");
        check(!flat.contains("sliding"), "no count of changing sliders");
        // Two arrows (the core)
        Mem s = signAt(300, 100);
        PositionHold h = new PositionHold(new Rig(() -> sign(s)));
        eq(PositionHold.MOVED, h.press(1, 0, 0));
        eq(PositionHold.IGNORED, h.press(0, 1, 1));
        h.release();
    }

    /** The pad's slider, driven by the arbiter's own reading of events: (action, the pointer it is about, that pointer's coordinate). */
    private static final class TwoFingers {
        final PositionPress press = new PositionPress();
        final SliderGesture gesture = new SliderGesture(0, 1000, 1);
        final List<Long> values = new ArrayList<>();
        int lifts;
        int refreshes;
        boolean released;

        TwoFingers() {
            gesture.setSpan(0, 1000);
        }

        final SliderGesture.Host host = new SliderGesture.Host() {
            @Override
            public void begin() {
            }

            @Override
            public void set(long value) {
                values.add(value);
            }

            @Override
            public void block() {
            }

            @Override
            public void lift() {
                lifts++;
            }
        };

        /** One event as the slider's onTouchEvent reads it; {@code ownerX} is the owner's coordinate where it is in the event. */
        void event(int action, int pointerId, float ownerX) {
            int kind;
            if (action == PositionPress.ACTION_DOWN) {
                if (!press.claim(PositionPress.FLAT, pointerId)) {
                    return;
                }
                kind = SliderGesture.DOWN;
            } else {
                if (!press.owns(PositionPress.FLAT)) {
                    return;
                }
                int e = press.mean(action, pointerId);
                if (e == PositionPress.NONE) {
                    return;
                }
                kind = e == PositionPress.MOVE ? SliderGesture.MOVE : e == PositionPress.UP ? SliderGesture.UP : SliderGesture.CANCEL;
            }
            gesture.touch(kind, ownerX, 0, 8f, host);
            if (kind == SliderGesture.UP || kind == SliderGesture.CANCEL) {
                press.release(PositionPress.FLAT);
                released = true;
                refreshes++;
            }
        }
    }

    static void pointers() throws Exception {
        eq(MotionEventConstants.POINTER_UP, PositionPress.ACTION_POINTER_UP);
        eq(MotionEventConstants.DOWN, PositionPress.ACTION_DOWN);
        eq(MotionEventConstants.UP, PositionPress.ACTION_UP);
        eq(MotionEventConstants.MOVE, PositionPress.ACTION_MOVE);
        eq(MotionEventConstants.CANCEL, PositionPress.ACTION_CANCEL);
        // The owner is a pointer id (F8): finger 7 lands on the slider, finger 9 lands elsewhere and is routed here too
        TwoFingers t = new TwoFingers();
        t.event(PositionPress.ACTION_DOWN, 7, 100);
        t.event(MotionEventConstants.POINTER_DOWN, 9, 800);
        t.event(PositionPress.ACTION_MOVE, 9, 120);
        t.event(PositionPress.ACTION_MOVE, 9, 300);
        t.event(MotionEventConstants.POINTER_UP, 9, 800);
        check(t.values.size() == 2, "the second finger's own lift is nothing and the moves are the owner's: " + t.values);
        check(!t.press.idle() && !t.released, "the owner is still down");
        // The owner lifts first as POINTER_UP: it releases, and the second finger's later moves and up do nothing
        TwoFingers u = new TwoFingers();
        u.event(PositionPress.ACTION_DOWN, 7, 100);
        u.event(MotionEventConstants.POINTER_DOWN, 9, 800);
        u.event(PositionPress.ACTION_MOVE, 7, 200);
        u.event(MotionEventConstants.POINTER_UP, 7, 200);
        eq(1, u.lifts);
        check(u.press.idle(), "the owner's POINTER_UP released");
        int seen = u.values.size();
        u.event(PositionPress.ACTION_MOVE, 9, 900);
        u.event(PositionPress.ACTION_UP, 9, 900);
        eq(seen, u.values.size());
        eq(1, u.lifts);
        // The plain up of the owner and a cancel release too; a second finger's UP never does
        TwoFingers v = new TwoFingers();
        v.event(PositionPress.ACTION_DOWN, 3, 100);
        v.event(PositionPress.ACTION_UP, 4, 100);
        check(!v.press.idle(), "another finger's up releases nothing");
        v.event(PositionPress.ACTION_CANCEL, 4, 100);
        check(v.press.idle(), "a cancel releases");
        // The next press works at once
        v.event(PositionPress.ACTION_DOWN, 5, 50);
        check(!v.press.idle() && v.press.pointer() == 5, "the next finger owns it");
        PositionPress idle = new PositionPress();
        eq(PositionPress.NONE, idle.mean(PositionPress.ACTION_MOVE, 0));
        eq(PositionPress.DOWN, idle.mean(PositionPress.ACTION_DOWN, 0));
        // After every release the pad refreshes once from the item's real place: a drag that ends clamped on a car box leaves the thumb at the item, not the finger
        int[] g = gear();
        int[] area = HudPlaces.area(new HashMap<String, Object>());
        int h0 = HudArrows.size(new HashMap<String, Object>())[1];
        Mem s = arrowsAt(g[0] + 10 - area[0], g[1] - h0 - 30, g[0] + 10 - area[0], g[1] - h0 - 30);
        s.m.put(SettingsCodec.HUD_MATCH_HEIGHT, false);
        s.m.put(SettingsCodec.HUD_MATCH_DISTANCE, false);
        PositionTarget arrow = arrow(s, HudArrows.LEFT);
        int[] span = arrow.span();
        SliderGesture slider = new SliderGesture(span[2], span[3], 1);
        slider.setSpan(0, span[3] - span[2]);
        slider.set(arrow.at()[1]);
        long finger = g[1] + 5 - area[1];
        slider.set(finger);
        arrow.put(arrow.at()[0], (int) finger);
        long item = arrow(s, HudArrows.LEFT).at()[1];
        eq(finger, item);   // L11: the item goes where the finger holds it, over the car box too
        slider.set(arrow(s, HudArrows.LEFT).at()[1]);
        eq(item, slider.value());
        // The guards: a gesture in a touch keeps its range, and the pad's show() never touches it
        SliderGesture g2 = new SliderGesture(0, 1000, 1);
        g2.setSpan(0, 1000);
        g2.touch(SliderGesture.DOWN, 100, 0, 8f, new SliderGesture.Host() {
            @Override
            public void begin() {
            }

            @Override
            public void set(long value) {
            }

            @Override
            public void block() {
            }

            @Override
            public void lift() {
            }
        });
        g2.range(0, 10);
        g2.touch(SliderGesture.MOVE, 800, 0, 8f, new SliderGesture.Host() {
            @Override
            public void begin() {
            }

            @Override
            public void set(long value) {
            }

            @Override
            public void block() {
            }

            @Override
            public void lift() {
            }
        });
        eq(800L, g2.value());
        SourcePins p = pins();
        check(p.body("PositionPad", "void show(long value, long least, long most, boolean enabled, long home)", 1).contains("if(gesture.dragging()){return;}"), "show() leaves a gesture in a touch alone");
        String flat = p.flat("PositionPad");
        // The page never scrolls during a slider drag: the disallow at the claimed down and its clear at the release
        p.times("PositionPad", "getParent().requestDisallowInterceptTouchEvent(true);", 3);
        p.times("PositionPad", "getParent().requestDisallowInterceptTouchEvent(false);", 1);
        check(flat.indexOf("!press.claim(id,pointerId)") < flat.indexOf("requestDisallowInterceptTouchEvent(true);", flat.indexOf("!press.claim(id,pointerId)")), "the disallow follows the claim at the down");
        p.times("PositionPad", "if(kind==SliderGesture.UP||kind==SliderGesture.CANCEL){press.release(id);free();refresh();}", 1);
        p.times("PositionPad", "if(event==PositionPress.UP||event==PositionPress.CANCEL){release();refresh();}", 1);
        p.times("PositionPad", "intat=e.findPointerIndex(press.pointer());", 0);
        p.times("PositionPad", "at=e.findPointerIndex(press.pointer());", 1);
    }

    static void readoutsSingleLine() throws Exception {
        SourcePins p = pins();
        // U24b: each readout is two fixed lines (the value, its default), set by Ui.defaultLine, so it takes its height always; it is no longer single line. The Down column still grows with the text size
        p.times("PositionPad", "acrossValue.setSingleLine(true);", 0);
        p.times("PositionPad", "downValue.setSingleLine(true);", 0);
        p.times("PositionPad", "Ui.defaultLine(acrossValue,", 1);
        p.times("PositionPad", "Ui.defaultLine(downValue,", 1);
        p.times("PositionPad", "booleanbig=font>1f;", 1);
        check(Theme.POS_DOWN_COL_BIG_DP > Theme.POS_DOWN_COL_DP, "the Down column is wider at a larger text size");
    }

    static void exitPaths() throws Exception {
        SourcePins p = pins();
        // A5 A6 A7 A23: the pad is a Hold of the page's widgets, which every page change, sleep and Exit ends (and a recreate rebuilds)
        p.times("PositionPad", "widgets.track(newHold(){@Overridepublicvoiddone(booleanshow){release();}},false);", 1);
        String widgets = p.flat("Widgets");
        check(widgets.contains("voidclear(){for(Holdh:holds){stopHold(h);}"), "a page change stops every hold");
        check(widgets.contains("voidstop(){stopHolds();Anim.cancel(hideBar);}"), "sleep and Exit stop every hold");
        // The pages' own exits
        check(p.body("HudPage", "void hide()", 1).equals("{stop();}"), "HudPage.hide");
        check(p.body("HudPage", "void stop()", 1).contains("pad.release();"), "HudPage.stop");
        check(p.body("LayoutPage", "void hide()", 1).contains("pad.release();"), "LayoutPage.hide");
        check(p.body("LayoutPage", "void stop()", 1).contains("pad.release();"), "LayoutPage.stop");
        // The Power bar HUD page and the signals have no hook of their own: the track above is its exit (plant: a pad that is not tracked keeps a timer after a page change)
        check(p.flat("SettingsActivity").contains("HudPositionposition=newHudPosition(this,prefs,widgets,"), "the Power bar HUD page builds its card on the activity's widgets");
        p.times("HudPosition", "widgets.track(this,false);", 1);
        p.times("HudPosition", "newPositionPad(context,widgets,", 1);
        // A timer: the repeat starts only after a first step moved, and a release cancels the pending start and the repeat
        p.times("PositionPad", "Anim.after(Theme.Timing.HOLD_DELAY,begin);", 1);
        p.times("PositionPad", "Anim.cancel(begin);", 1);
        p.times("PositionPad", "every.stop();", 1);
        // A7: a day or night recreate rebuilds the page: the pad's views are new and carry no timer (Anim has no posted callback of the old pad after release)
        p.times("PositionPad", "Anim.after(", 1);
    }

    static void pageTakesTouch() throws Exception {
        SourcePins p = pins();
        String begin = p.body("LayoutPage", "public void begin()", 1);
        check(begin.indexOf("pad.release();") >= 0 && begin.indexOf("pad.release();") < begin.indexOf("widgets.dragBegin("), "a canvas touch ends the hold before its own entry begins (A1)");
        check(p.body("LayoutPage", "private void pick(int item)", 1).contains("pad.release();"), "a Moves chip (A2)");
        check(p.body("LayoutPage", "private void choose(HudMode mode)", 1).contains("pad.release();"), "a mode chip (A2)");
        check(p.body("LayoutPage", "private void match(boolean height)", 1).contains("pad.release();"), "a match chip");
        // A chip chooses nothing stored: no write in pick
        check(!p.body("LayoutPage", "private void pick(int item)", 1).contains("prefs."), "choosing writes nothing");
    }

    static void bandUnit() throws Exception {
        Mem s = new Mem();
        s.m.put(SettingsCodec.HUD_SIG_LOOK, SignalLook.SWEEP);
        s.m.put(SettingsCodec.HUD_SIGNALS, true);
        PositionTargets.Band b = new PositionTargets.Band(s, HudMode.STANDARD, SignalLook.LEFT);
        check(b.locked(false) && !b.locked(true), "a sweep band moves along its edge: Across");
        eq(new int[] {-Theme.SIGNAL_POS_RANGE, Theme.SIGNAL_POS_RANGE, 0, 0}, b.span());
        PositionHold h = new PositionHold(new Rig(() -> new PositionTargets.Band(s, HudMode.STANDARD, SignalLook.LEFT)));
        eq(PositionHold.MOVED, h.press(1, 0, 0));
        h.release();
        eq(1, SignalLook.position(s.m, SignalLook.LEFT));
        eq(500, Theme.SIGNAL_POS_RANGE);
        eq(10, Theme.SIGNAL_POS_STEP);
        eq("+0.1 %", new PositionTargets.Band(s, HudMode.STANDARD, SignalLook.LEFT).text(true));
        eq(Arrays.asList(SettingsCodec.SIGNAL_POS_KEYS), Arrays.asList(b.keys()));
        // Plant: a step of ten would read +1.0 %
        check(!"+0.1 %".equals(PositionTargets.bandText(Theme.SIGNAL_POS_STEP)), "ten is a whole percent");
    }

    static void sizes() throws Exception {
        eq(64, Theme.POS_ARROW_DP);
        check(Theme.POS_ARROW_DP >= Theme.TOUCH_COMFORT_DP, "arrows are 64 dp");
        check(Theme.POS_SLIDER_DP >= 48, "the sliders' touch rows are 48 dp or more, flat and upright");
        eq(80, Theme.POS_DOWN_COL_DP);
        eq(104, Theme.POS_DOWN_COL_BIG_DP);
        // Both orientations take their cross size from the same token; the upright one is as tall as the pad
        pins().times("PositionPad", "setMeasuredDimension(flat?MeasureSpec.getSize(widthSpec):row,flat?row:MeasureSpec.getSize(heightSpec));", 1);
        pins().times("PositionPad", "booleanbig=font>1f;", 1);
        pins().times("PositionPad", "intdownPx=Math.max(Ui.dp(context,big?Theme.POS_DOWN_COL_BIG_DP:Theme.POS_DOWN_COL_DP),Ui.dp(context,fitDp));", 1);
    }

    /* ------------------------------------------------------------------ F4 */

    /** The thumb's place along a track of 0 to 1000 for the item's place, as the pad draws it. */
    private interface Thumb {
        float at(long value, long least, long most);
    }

    private static void thumbRows(PositionTarget t, Thumb thumb, String who) {
        int[] span = t.span();
        if (t.locked(false)) {
            return;
        }
        float top = thumb.at(span[2], span[2], span[3]);
        float bottom = thumb.at(span[3], span[2], span[3]);
        float middle = thumb.at((span[2] + span[3]) >> 1, span[2], span[3]);
        check(top == 0f, who + ": the top of the area is the top of the track (" + top + ")");
        check(bottom == 1000f, who + ": the bottom of the area is the bottom of the track (" + bottom + ")");
        check(Math.abs(middle - 500f) <= 1000f / Math.max(1, span[3] - span[2]), who + ": the middle is the middle of the track (" + middle + ")");
        // The value rises as the thumb goes down: one unit further down is a thumb further down
        int y = t.at()[1];
        if (y < span[3]) {
            check(thumb.at(y + 1, span[2], span[3]) > thumb.at(y, span[2], span[3]), who + ": thumb down is the value up");
        }
    }

    static void uprightFollows() throws Exception {
        Thumb real = (v, lo, hi) -> PositionPad.thumbAt(v, lo, hi, 0f, 1000f);
        Thumb inverted = (v, lo, hi) -> PositionPad.thumbAt(v, lo, hi, 1000f, 0f);
        List<PositionTarget> users = new ArrayList<>();
        List<String> names = new ArrayList<>();
        users.add(sign(new Mem()));
        names.add("sign");
        Mem arrows = arrowsAt(100, 150, 100, 150);
        users.add(arrow(arrows, HudArrows.LEFT));
        names.add("left arrow");
        users.add(arrow(arrows, HudArrows.RIGHT));
        names.add("right arrow");
        users.add(new PositionTargets.Power(new Mem(), HudMode.STANDARD));
        names.add("power bar");
        Mem meter = new Mem();
        meter.m.put(SettingsCodec.POWER_HUD_LOOK, PowerBar.LOOK_DIAL);
        users.add(new PositionTargets.Power(meter, HudMode.STANDARD));
        names.add("power meter");
        users.add(new PositionTargets.Floating(new Mem(), room(2400, 1274)));
        names.add("floating bar");
        Mem thin = new Mem();
        thin.m.put(SettingsCodec.POWER_MINI, true);
        users.add(new PositionTargets.Floating(thin, room(2400, 1274)));
        names.add("thin bar");
        Mem vertical = new Mem();
        vertical.m.put(SettingsCodec.HUD_SIG_LOOK, SignalLook.SWEEP + 1);
        for (int i = 0; i < users.size(); i++) {
            PositionTarget t = users.get(i);
            check(t.span()[3] > t.span()[2], names.get(i) + " has room to go down");
            thumbRows(t, real, names.get(i));
            // 0 px at the top, for the users that nothing holds back (a car box can fit the others off the top)
            if (names.get(i).equals("sign") || names.get(i).contains("bar") && names.get(i).contains("loat") || names.get(i).equals("thin bar")) {
                t.put(t.at()[0], t.span()[2]);
                eq(0, t.at()[1] - t.span()[2]);
            }
        }
        // The edge band and the signal bands move along an edge only: their Down is locked, so there is no upright thumb to place
        Mem edge = new Mem();
        edge.m.put(SettingsCodec.POWER_HUD_LOOK, PowerBar.LOOK_EDGE_FILL);
        check(new PositionTargets.Power(edge, HudMode.STANDARD).locked(false), "the edge band's Down is locked");
        // The slider's touch maps the finger's y the same way: the top of the track is the least value, the bottom the most (the upright slider feeds y as the along coordinate)
        eq(0L, SliderGesture.valueAt(0f, 0f, 200f, 0, 1000, 1));
        eq(1000L, SliderGesture.valueAt(200f, 0f, 200f, 0, 1000, 1));
        eq(500L, SliderGesture.valueAt(100f, 0f, 200f, 0, 1000, 1));
        pins().times("PositionPad", "floatalong=flat?e.getX(at):e.getY(at);", 1);
        pins().times("PositionPad", "floatat=thumbAt(gesture.value(),min,max,from,to);", 1);
        pins().times("PositionPad", "rect.set(c0,a0,c1,a1);", 1);
        // The thumb's own value is the item's place, with the least at the top: the Down slider is given at()[1] over the span's down range
        pins().times("PositionPad", "down.show(at[1],span[2],span[3],!t.locked(false),home[1]);", 1);
        // Plant: the inverted mapping fails the same rows
        fails("the inverted mapping", () -> {
            for (PositionTarget t : users) {
                thumbRows(t, inverted, "plant");
            }
        });
        // The labels (F4)
        pins().times("PositionPad", "Ui.text(context,\"Left/right\",false,true)", 1);
        pins().times("PositionPad", "Ui.text(context,\"Up/down\",false,true)", 1);
        pins().times("PositionPad", "\"Across\"", 0);
        pins().times("PositionPad", "\"Down\"", 0);
    }
}
