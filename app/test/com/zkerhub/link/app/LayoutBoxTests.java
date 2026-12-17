package com.zkerhub.link.app;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Plain-JVM tests for the labels, the car drawing and the live gear in the car's boxes on the Layout canvas (DECISIONS L1). The drawing
 * itself is Android: what only wires it is pinned in the source, and the look (is it nice) is a car or emulator check this suite does not make.
 */
public final class LayoutBoxTests {
    private static Path probeDir;
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    /**
     * The clamp, the places and the touch results over a grid, from the same functions, with the switch off and on. Pinned again by L8 (the oval, the one
     * block row and the push off the car view are gone: the presets, the hides and the arrows (L9, L10: 50/20, exempt from the car) changed on purpose); before it they were those
     * of afef4fd, "40452:1644663794".
     */

    public static void main(String[] args) throws Exception {
        runAll(java.nio.file.Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize());
    }

    public static void runAll(Path probe) throws Exception {
        probeDir = probe;
        passed = 0;
        failures.clear();
        run("L1: every box kind has a full name and a short one; the car view says Car environment, the gear Gear", LayoutBoxTests::names);
        run("L8: the oval is gone: no top-view car in the boxes, no Car class, no car tokens, no round rectangle on the car layer", LayoutBoxTests::ovalGone);
        run("L1: the gear letter is P, R, N, D, and a dash for anything else", LayoutBoxTests::letters);
        run("L1: labels and letters are never clipped, and never under the least dp at font 1.0 and 1.3", LayoutBoxTests::textFits);
        run("L1: muted tokens only, no literal colour, nothing brighter than the car layer allows", LayoutBoxTests::tokens);
        run("L2: Gear sits just above its box, outside it, inside the canvas, never over another box or the sign", LayoutBoxTests::labelAbove);
        run("L2: the page reads the gear itself at the gear rate, read only, stops on close, live with no drive", LayoutBoxTests::pageFeed);
        run("L1: the live gear is the drive's reading, listeners hear changes only, and only the gear box is redrawn", LayoutBoxTests::liveGear);
        run("L3: the car boxes are dashed from Theme lengths, one effect built once, the user's frame and the car drawing stay solid", LayoutBoxTests::dashed);
        run("L3: leaving the Layout page releases the gear feed", LayoutBoxTests::stopLeavesFeed);
        run("L8: the blocked band is four rectangles cut from the car view by the Theme band, by value in every state; Standard has none; the picture is the fifth", LayoutBoxTests::blockArea);
        run("L8: the state of every mode and navigation comes from one Theme table", LayoutBoxTests::stateTable);
        run("L8: the picture placeholder is the outlined box of its row, drawn under the sign", LayoutBoxTests::placeholder);
        run("L4: the hatch lies inside its box at 45 degrees and is the same each time", LayoutBoxTests::hatchInside);
        run("L8: the band is drawn only while the switch is on, each rectangle's hatch made once, under the car boxes", LayoutBoxTests::blockDrawn);
        run("L4: the switch is in the Layout section Reset and Reset all and no other", LayoutBoxTests::blockReset);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " layout box cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   layout boxes " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL layout boxes " + name + ": " + t);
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

    /** A text of this many pixels is about 0.6 of it wide per letter. */
    private static HudBoxes.Measure measure(final float px) {
        return new HudBoxes.Measure() {
            @Override
            public float width(String text) {
                return text.length() * px * 0.6f;
            }
        };
    }

    private static String source(String cls) throws Exception {
        return new SourcePins(probeDir).bare(cls);
    }

    /* ------------------------------------------------------------------ names */

    static void names() {
        for (int s = 0; s < 3; s++) {
            eq(Theme.HUD_CAR_ROWS[s].length, Theme.HUD_CAR_NAMES[s].length);
            eq(Theme.HUD_CAR_ROWS[s].length, Theme.HUD_CAR_SHORT[s].length);
            for (int i = 0; i < Theme.HUD_CAR_ROWS[s].length; i++) {
                check(!Theme.HUD_CAR_NAMES[s][i].isEmpty(), "state " + s + " box " + i + " has a name");
                check(!Theme.HUD_CAR_SHORT[s][i].isEmpty(), "state " + s + " box " + i + " has a short name");
                check(Theme.HUD_CAR_SHORT[s][i].length() <= Theme.HUD_CAR_NAMES[s][i].length(), "the short form is not longer: " + Theme.HUD_CAR_NAMES[s][i]);
            }
            eq("Gear", Theme.HUD_CAR_NAMES[s][Theme.HUD_CAR_GEAR_ROW]);
        }
        eq("Car environment", Theme.HUD_CAR_NAMES[Theme.HUD_CAR_DYNAMIC][Theme.HUD_CAR_VIEW_ROW]);
        eq("Car environment", Theme.HUD_CAR_NAMES[Theme.HUD_CAR_DYNAMIC_NAV][Theme.HUD_CAR_VIEW_ROW]);
        eq(Theme.HUD_CAR_ROUTE_ROWS.length, Theme.HUD_CAR_ROUTE_NAMES.length);
        eq(Theme.HUD_CAR_ROUTE_ROWS.length, Theme.HUD_CAR_ROUTE_SHORT.length);
        for (int i = 0; i < Theme.HUD_CAR_ROUTE_ROWS.length; i++) {
            check(!Theme.HUD_CAR_ROUTE_SHORT[i].isEmpty(), "a route item has a short name");
        }
    }

    /* ------------------------------------------------------------------ car drawing */

    static void ovalGone() throws Exception {
        String hud = source("HudView");
        String boxes = source("HudBoxes");
        check(!hud.contains("drawCarShape") && !hud.contains("carShape") && !hud.contains("drawRoundRect"), "the car layer draws no top-view car and no round rectangle");
        check(!boxes.contains("class Car") && !boxes.contains("static Car car(") && !boxes.contains("LAYOUT_CAR_"), "HudBoxes holds no car drawing");
        for (java.lang.reflect.Field f : Theme.class.getDeclaredFields()) {
            check(!f.getName().equals("LAYOUT_CAR_SHAPE") && !f.getName().equals("LAYOUT_CAR_RATIO") && !f.getName().equals("LAYOUT_CAR_MARGIN") && !f.getName().equals("LAYOUT_CAR_MIN_PX"), "Theme still has " + f.getName());
        }
        for (java.lang.reflect.Method mt : HudBoxes.class.getDeclaredMethods()) {
            check(!mt.getName().equals("car"), "HudBoxes still has car()");
        }
        // the car view row's name is still drawn at its bottom, where the oval's label strip was
        check(hud.contains("c.drawText(name, b[0] + b[2] / 2f, b[1] + b[3] - Theme.LAYOUT_LABEL_GAP_PX - car.descent(), car);"), "the car view keeps its label at the bottom");
    }

    /* ------------------------------------------------------------------ gear letter */

    static void letters() {
        eq("P", HudBoxes.letter(Event.Gear.P));
        eq("R", HudBoxes.letter(Event.Gear.R));
        eq("N", HudBoxes.letter(Event.Gear.N));
        eq("D", HudBoxes.letter(Event.Gear.D));
        eq("—", HudBoxes.letter(Event.Gear.UNKNOWN));
        eq("—", HudBoxes.letter(null));
        eq("—", Theme.HUD_GEAR_UNKNOWN);
    }

    /* ------------------------------------------------------------------ text */

    static void textFits() throws Exception {
        for (float font : new float[] {1.0f, 1.3f}) {
            for (float density : new float[] {1.0f, 1.5f, 2.0f}) {
                for (float canvas : new float[] {500, 700, 1000, 1440, 2400}) {
                    float scale = canvas / Theme.HUD_WIDTH_PX;
                    float px = HudBoxes.labelPx(canvas, density, font);
                    check(px >= Theme.HUD_GUIDE_TEXT_PX, "never under the base size");
                    check(px * scale >= Theme.LAYOUT_BOX_TEXT_MIN_DP * density * font - 0.01f, "shown at least " + Theme.LAYOUT_BOX_TEXT_MIN_DP + " dp at font " + font + ", canvas " + canvas + ", density " + density);
                    float h = px * 1.2f;
                    // every name, in every state: the pick either fits the box or is dropped
                    for (int s = 0; s < 3; s++) {
                        for (int i = 0; i < Theme.HUD_CAR_ROWS[s].length; i++) {
                            int[] box = Theme.HUD_CAR_ROWS[s][i];
                            String p = HudBoxes.pick(Theme.HUD_CAR_NAMES[s][i], Theme.HUD_CAR_SHORT[s][i], measure(px), h, box);
                            check(p == null || (measure(px).width(p) <= box[2] && h <= box[3]), "a picked label fits: " + p + " at " + px);
                            // the full form wins when it fits; the short one only when the full does not
                            if (p != null && p.equals(Theme.HUD_CAR_SHORT[s][i]) && !p.equals(Theme.HUD_CAR_NAMES[s][i])) {
                                check(!HudCar.fits(measure(px).width(Theme.HUD_CAR_NAMES[s][i]), h, box), "the short form only when the full one does not fit");
                            }
                        }
                    }
                    for (int i = 0; i < Theme.HUD_CAR_ROUTE_ROWS.length; i++) {
                        int[] box = Theme.HUD_CAR_ROUTE_ROWS[i];
                        String p = HudBoxes.pick(Theme.HUD_CAR_ROUTE_NAMES[i], Theme.HUD_CAR_ROUTE_SHORT[i], measure(px), h, box);
                        check(p == null || (measure(px).width(p) <= box[2] && h <= box[3]), "a route label fits: " + p);
                    }
                    // the gear box: the letter is at least the least size or dropped, and lies inside the box
                    for (int st = 0; st < 3; st++) {
                        int[] box = Theme.HUD_CAR_ROWS[st][Theme.HUD_CAR_GEAR_ROW];
                        float[] g = HudBoxes.gear(box, px);
                        check(g[0] == 0 || g[0] >= px, "the letter is at least the least size or dropped");
                        check(g[0] * Theme.LAYOUT_LETTER_H <= box[3] + 0.001f && g[0] * Theme.LAYOUT_LETTER_W <= box[2] + 0.001f, "the letter lies inside the gear box");
                    }
                }
            }
        }
        check(HudBoxes.gear(Theme.HUD_CAR_ROWS[Theme.HUD_CAR_DYNAMIC][Theme.HUD_CAR_GEAR_ROW], 28)[0] >= 28, "the real gear box shows a letter");
        // a box too small for the least size drops the letter, never shrinks it
        eq(0f, HudBoxes.gear(new int[] {0, 0, 20, 20}, 28)[0]);
        // the drawing code checks the letter again against the box and takes its sizes from the canvas
        String view = source("HudView");
        check(view.contains("HudBoxes.pick(") && view.contains("HudBoxes.gear(") && view.contains("HudBoxes.above(") && view.contains("HudCar.fits(car.measureText(gearLetter)"), "the drawing asks for fits before every text");
    }

    /* ------------------------------------------------------------------ clamp and touch */


    static void tokens() throws Exception {
        check(Theme.LAYOUT_CAR_ALPHA > 0 && Theme.LAYOUT_CAR_ALPHA < 1, "the car layer is muted");
        check(Theme.LAYOUT_LETTER_ALPHA > 0 && Theme.LAYOUT_LETTER_ALPHA < 1, "the gear letter is muted, under the sign's full strength");
        check(Theme.LAYOUT_BLOCK_FILL_ALPHA > 0 && Theme.LAYOUT_BLOCK_HATCH_ALPHA > 0 && Theme.LAYOUT_BLOCK_FILL_ALPHA <= Theme.LAYOUT_CAR_ALPHA && Theme.LAYOUT_BLOCK_HATCH_ALPHA <= Theme.LAYOUT_CAR_ALPHA, "the blockage is never brighter than the car layer");
        check(Theme.LAYOUT_BOX_TEXT_MIN_DP >= Theme.RAIL_TEXT_MIN_DP, "the least text is the app's");
        String hud = source("HudView");
        String boxes = source("HudBoxes");
        // the day and night tokens: the HUD is dark, so the one mark colour, set once per draw, and no colour written in the drawing
        check(hud.contains("car.setColor(Theme.hudMark);"), "the car layer takes the HUD mark colour");
        for (String src : new String[] {hud, boxes}) {
            check(!src.contains("Color.") && !src.contains("0xFF") && !src.contains("0xff"), "no colour is written in the drawing");
        }
        // every alpha in the car layer is a Theme token
        for (String line : hud.split("\n")) {
            if (line.contains("car.setAlpha(")) {
                check(line.contains("Theme.LAYOUT_CAR_ALPHA") || line.contains("Theme.LAYOUT_LETTER_ALPHA") || line.contains("Theme.LAYOUT_BLOCK_FILL_ALPHA") || line.contains("Theme.LAYOUT_BLOCK_HATCH_ALPHA"), "an alpha is a token: " + line.trim());
            }
        }
        // no number is written for a size: text sizes come from the tokens or the box
        check(!boxes.contains("setTextSize"), "HudBoxes draws nothing");
    }

    /* ------------------------------------------------------------------ L2 */

    static void labelAbove() throws Exception {
        for (int st = 0; st < 3; st++) {
            int[][] rows = Theme.HUD_CAR_ROWS[st];
            int[] box = rows[Theme.HUD_CAR_GEAR_ROW];
            int[][] more = st == Theme.HUD_CAR_STANDARD ? Theme.HUD_CAR_ROUTE_ROWS : null;
            for (float w : new float[] {40, 58, 90}) {
                for (float h : new float[] {20, 34}) {
                    float[] at = HudBoxes.above(box, w, h, rows, more, 0, 0, 0);
                    check(at != null, "the real gear boxes have room above: state " + st + " " + w + "x" + h);
                    float l = at[0] - w / 2;
                    check(at[1] <= box[1] - Theme.LAYOUT_LABEL_GAP_PX + 0.001f, "outside the box, above it, with the gap");
                    check(at[1] - h >= 0 && l >= 0 && l + w <= Theme.HUD_WIDTH_PX, "inside the canvas");
                    check(Math.abs(at[0] - (box[0] + box[2] / 2f)) < 0.01f, "centred on the box");
                    for (int i = 0; i < rows.length; i++) {
                        check(i == Theme.HUD_CAR_GEAR_ROW || !overlap(l, at[1] - h, w, h, rows[i]), "not over car box " + i);
                    }
                    if (more != null) {
                        for (int[] r : more) {
                            check(!overlap(l, at[1] - h, w, h, r), "not over a route box");
                        }
                    }
                }
            }
            // the sign over the label's place drops it; a sign elsewhere does not
            float[] free = HudBoxes.above(box, 58, 28, rows, more, 0, 0, 0);
            check(HudBoxes.above(box, 58, 28, rows, more, free[0] - 20, free[1] - 20, 40) == null, "a sign over the label drops it");
            check(HudBoxes.above(box, 58, 28, rows, more, 1000, 400, 40) != null, "a sign elsewhere does not");
        }
        // too near the top, over another box, or too wide for the display: dropped
        check(HudBoxes.above(new int[] {100, 20, 42, 55}, 58, 28, new int[0][], null, 0, 0, 0) == null, "no room above");
        int[] g = {300, 100, 42, 55};
        check(HudBoxes.above(g, 58, 28, new int[][] {g, {290, 50, 80, 30}}, null, 0, 0, 0) == null, "another box above");
        check(HudBoxes.above(g, 58, 28, new int[][] {g}, new int[][] {{290, 50, 80, 30}}, 0, 0, 0) == null, "a route box above");
        check(HudBoxes.above(g, 2000, 28, new int[][] {g}, null, 0, 0, 0) == null, "wider than the display");
        // near the right edge the label slides in, still centred as near as it can be
        float[] edge = HudBoxes.above(new int[] {1410, 100, 30, 55}, 90, 28, new int[0][], null, 0, 0, 0);
        check(edge != null && edge[0] + 45 <= Theme.HUD_WIDTH_PX + 0.01f, "slid inside the display");
        // the drawing passes the sign only while it shows, and the label is muted like the box outlines
        String view = source("HudView");
        check(view.contains("signOn ? boxLeft : 0") && view.contains("signOn ? boxPx : 0"), "a hidden sign is no obstacle");
    }

    private static boolean overlap(float l, float t, float w, float h, int[] r) {
        return r[0] < l + w && r[0] + r[2] > l && r[1] < t + h && r[1] + r[3] > t;
    }

    private static final class Ticks implements HudModeFeed.Ticker {
        int starts;
        int stops;
        Runnable poll;

        @Override
        public void start(Runnable p) {
            starts++;
            poll = p;
        }

        @Override
        public void stop() {
            stops++;
            poll = null;
        }
    }

    static void pageFeed() throws Exception {
        HudShift shift = new HudShift();
        Heard h = new Heard();
        shift.listen(h);
        final List<Integer> asked = new ArrayList<>();
        final String[] answer = {"0x00200230"};
        Ticks t = new Ticks();
        HudShiftFeed feed = new HudShiftFeed(new CarFeed.Source() {
            @Override
            public String read(int id) {
                asked.add(id);
                return answer[0];
            }
        }, shift, t);
        // no drive anywhere: opening the page reads once and the letter is live
        feed.acquire();
        eq("P", shift.letter());
        eq(1, t.starts);
        eq(1, asked.size());
        answer[0] = "0x00200220";
        t.poll.run();
        eq("D", shift.letter());
        answer[0] = "!absent";
        t.poll.run();
        eq("\u2014", shift.letter());
        answer[0] = "0x00200240";
        t.poll.run();
        eq("R", shift.letter());
        // a second holder does not start a second timer; the last release stops it
        feed.acquire();
        eq(1, t.starts);
        feed.release();
        eq(0, t.stops);
        feed.release();
        eq(1, t.stops);
        check(t.poll == null, "no poll is left");
        feed.release();
        eq(1, t.stops);
        // read only, and one id, the gear's
        for (int id : asked) {
            eq(0x200200, id);
        }
        // the page takes the feed on show and gives it back in leaveFeed, which hide and stop both run; the timer is the Theme's gear rate
        SourcePins p = new SourcePins(probeDir);
        p.times("LayoutPage", "HudShiftFeed.real().acquire();", 1);
        p.times("LayoutPage", "HudShiftFeed.real().release();", 1);
        p.same("HudShiftFeed", "void poll()", "{ shift.set(CarFeed.readGear(source)); }");
        p.times("HudShiftFeed", "Theme.Timing.CAR_GEAR_POLL", 1);
        eq(1000L, Theme.CAR_GEAR_POLL_MS);
        String src = source("HudShiftFeed");
        check(!src.contains("setFunctionValue") && !src.contains("write") && !src.contains("Settings."), "read only");
        check(src.contains("ticker.stop();"), "the last release stops the timer");
    }

    /* ------------------------------------------------------------------ live gear */

    private static final class Heard implements HudShift.Listener {
        final List<String> seen = new ArrayList<>();

        @Override
        public void onShift(String letter) {
            seen.add(letter);
        }
    }

    static void liveGear() throws Exception {
        HudShift g = new HudShift();
        Heard h = new Heard();
        g.listen(h);
        g.listen(h);
        eq(Event.Gear.UNKNOWN, g.gear());
        g.set(Event.Gear.UNKNOWN);
        eq(0, h.seen.size());
        for (Event.Gear x : new Event.Gear[] {Event.Gear.P, Event.Gear.P, Event.Gear.R, Event.Gear.N, Event.Gear.D, Event.Gear.D}) {
            g.set(x);
        }
        eq(Arrays.asList("P", "R", "N", "D"), h.seen);
        g.set(null);
        eq(Event.Gear.UNKNOWN, g.gear());
        g.unlisten(h);
        g.set(Event.Gear.P);
        eq(5, h.seen.size());
        // the drive's feed puts each answer in the shared state: a good read, a failed read, a stop
        HudShift shared = HudShift.shared();
        Heard sh = new Heard();
        shared.listen(sh);
        final String[] answer = {"2097712"};
        CarFeed feed = new CarFeed(new CarFeed.Source() {
            @Override
            public String read(int id) {
                return answer[0];
            }
        });
        feed.bind(CarFeed.shifting(new CarInputs.Sink() {
            @Override
            public void onFix(CarInputs.Fix fix) {
            }

            @Override
            public void onCarSpeed(double kmh) {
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
        }));
        shared.set(Event.Gear.UNKNOWN);
        sh.seen.clear();
        answer[0] = "0x00200220";
        feed.pollGear();
        eq(Event.Gear.D, shared.gear());
        answer[0] = "0x00200230";
        feed.pollGear();
        eq(Event.Gear.P, shared.gear());
        answer[0] = "!error";
        feed.pollGear();
        eq(Event.Gear.UNKNOWN, shared.gear());
        answer[0] = "0x00200240";
        feed.pollGear();
        eq(Event.Gear.R, shared.gear());
        feed.stop();
        eq(Event.Gear.UNKNOWN, shared.gear());
        eq(Arrays.asList("D", "P", "\u2014", "R", "\u2014"), sh.seen);
        eq("\u2014", shared.letter());
        shared.unlisten(sh);
        // only the gear box is redrawn on a change: the dirty rectangle is that box at the canvas scale, nothing more
        for (float scale : new float[] {0.4f, 0.75f, 1f, 1.7f}) {
            for (HudMode mode : HudMode.values()) {
                int[] box = HudCar.gearBox(mode, false);
                int[] d = HudBoxes.dirty(box, scale);
                check(d[0] <= box[0] * scale && d[1] <= box[1] * scale && d[2] >= (box[0] + box[2]) * scale && d[3] >= (box[1] + box[3]) * scale, "covers the gear box");
                check(d[2] - d[0] <= box[2] * scale + 4 && d[3] - d[1] <= box[3] * scale + 4, "no more than the gear box and a pixel each side");
            }
        }
        // the canvas and page wiring
        SourcePins p = new SourcePins(probeDir);
        p.same("LayoutCanvas", "void shift(String letter)", """
                {
                    if (hud.letter(letter)) {
                        refit();
                        int[] r = HudBoxes.dirty(HudBoxes.shiftBox(model.mode()), LayoutView.scale(getWidth(), view), view[0], view[1]);
                        invalidate(r[0], r[1], r[2], r[3]);
                    }
                }""");
        p.same("HudBoxes", "static int[] shiftBox(HudMode mode)", "{ return HudCar.gearBox(mode, HudCar.navigating()); }");
        p.same("HudView", "boolean letter(String letter)", """
                {
                    if (letter.equals(gearLetter)) {
                        return false;
                    }
                    gearLetter = letter;
                    return true;
                }""");
        p.times("HudView", "gearLetter =", 2);
        p.times("LayoutPage", "HudShift.shared().listen(shiftHeard);", 1);
        p.times("LayoutPage", "HudShift.shared().unlisten(shiftHeard);", 1);
        p.same("LayoutPage", "private void leaveFeed()", """
                {
                    HudModes.shared().unlisten(moved);
                    HudShift.shared().unlisten(shiftHeard);
                    if (shiftFed) {
                        HudShiftFeed.real().release();
                        shiftFed = false;
                    }
                    if (fed) {
                        HudModeFeed.real().release();
                        fed = false;
                    }
                    HudStatus.shared().unlisten(status);
                    if (navFed) {
                        HudModeFeed.real().releaseNav();
                        navFed = false;
                    }
                }""");
        // no poll of its own: the page reads the shared state and the feed puts into it; nothing here starts a timer
        check(!source("HudShift").contains("Anim.") && !source("HudBoxes").contains("Anim."), "no timer in the gear state or the boxes");
        p.times("CarFeed", "HudShift.shared().set(", 2);
        p.times("CarFeed", "bind(shifting(sink));", 1);
        // the canvas never asks for the whole view on a gear change, and the label size comes from the canvas width, density and font scale
        String canvas = source("LayoutCanvas");
        int at = canvas.indexOf("void shift(String letter)");
        String body = canvas.substring(at, canvas.indexOf("}\n    }", at) + 7);
        check(!body.contains("invalidate()") && body.contains("invalidate(r[0], r[1], r[2], r[3])"), "a gear change never redraws the whole canvas");
        // L8: the label size and the touch zone come from the view's scale, never from the 1440 pixel display
        p.same("LayoutCanvas", "protected void onSizeChanged(int w, int h, int oldw, int oldh)", """
                {
                    refit();
                    rescale();
                }""");
        p.same("LayoutCanvas", "private void rescale()", """
                {
                    if (getWidth() > 0 && view != null) {
                        model.touch(LayoutModel.zoneHud(Ui.dp(context, Theme.LAYOUT_SIDE_TOUCH_DP), getWidth(), view[2]),
                                LayoutModel.zoneHud(Ui.dp(context, Theme.LAYOUT_SIDE_TOUCH_IN_DP), getWidth(), view[2]));
                        hud.labelText(HudBoxes.labelPx(getWidth(), view[2], context.getResources().getDisplayMetrics().density, context.getResources().getConfiguration().fontScale));
                    }
                }""");
        check(!canvas.contains("HUD_WIDTH_PX"), "the canvas never scales by the display's width");
    }

    /* ------------------------------------------------------------------ L3 */

    static void dashed() throws Exception {
        check(Theme.LAYOUT_DASH_PX > 0 && Theme.LAYOUT_DASH_GAP_PX > 0, "the dash and the gap are Theme lengths");
        String hud = source("HudView");
        check(count(hud, "new DashPathEffect(") == 1, "one dash effect is built");
        check(hud.contains("private final DashPathEffect dashed = new DashPathEffect(new float[] {Theme.LAYOUT_DASH_PX, Theme.LAYOUT_DASH_GAP_PX}, 0);"),
                "the effect is a field made once from the tokens, not built per frame");
        check(count(hud, "setPathEffect(") == 2 && count(hud, "car.setPathEffect(dashed);") == 1 && count(hud, "car.setPathEffect(null);") == 1, "set on the car paint, then cleared");
        // the car box outline is dashed in one helper, and the dash is gone before any text or the car drawing is drawn (L3, L4: every outline goes through it)
        int help = hud.indexOf("private void dashedRect(");
        int on = hud.indexOf("car.setPathEffect(dashed);", help);
        int box = hud.indexOf("c.drawRect(b[0], b[1], b[0] + b[2], b[1] + b[3], car);", help);
        int off = hud.indexOf("car.setPathEffect(null);", help);
        check(help > 0 && on > help && on < box && box < off && off < hud.indexOf("}", off) && count(hud.substring(help, hud.indexOf("\n    }\n", help)), "c.draw") == 1,
                "the dash is on for the box outline only");
        int rows = hud.indexOf("private void drawRows(");
        int row = hud.indexOf("dashedRect(c, b);", rows);
        check(rows > 0 && row > rows && row < hud.indexOf("c.drawText(", rows) && row < hud.indexOf("drawGear(c, b,", rows),
                "each car box is outlined dashed before its text and its gear box, which are drawn solid");
        int block = hud.indexOf("private void drawBlock(");
        check(block > 0 && hud.indexOf("dashedRect(c, b);", block) > block && hud.indexOf("dashedRect(c, b);", block) < hud.indexOf("c.drawText(", block), "the band's outlines are dashed the same way");
        // the user's area frame, guides and items never take the effect
        check(!hud.contains("guide.setPathEffect") && !source("LayoutCanvas").contains("PathEffect") && !source("SignRenderer").contains("DashPathEffect"), "the user's frame and items stay solid");
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
            n++;
        }
        return n;
    }

    static void stopLeavesFeed() throws Exception {
        SourcePins p = new SourcePins(probeDir);
        p.same("LayoutPage", "void stop()", """
                {
                    if (pad != null) {
                        pad.release();
                    }
                    if (canvas != null) {
                        canvas.stop();
                    }
                    if (shown) {
                        shown = false;
                        model.close();
                    }
                    leaveFeed();
                    letGo();
                }""");
    }

    /* ------------------------------------------------------------------ L4 */

    /** Whether two boxes (x, y, width, height) share any area; touching edges do not. */
    private static boolean rectsMeet(int[] a, int[] b) {
        return a[0] < b[0] + b[2] && a[0] + a[2] > b[0] && a[1] < b[1] + b[3] && a[1] + a[3] > b[1];
    }

    /** The refuter's band rectangles by value (refuter-25 row 1): Dynamic and Dynamic with a route, then the picture box. */
    private static final int[][][] BAND_D = new int[][][] {
        {{695, 30, 414, 64}, {695, 94, 34, 172}, {1065, 94, 44, 172}, {695, 266, 414, 34}},
        {{512, 30, 416, 64}, {512, 94, 34, 176}, {884, 94, 44, 176}, {512, 270, 416, 34}}};

    static void blockArea() {
        eq(Arrays.asList(64, 34, 44, 34), Arrays.asList(Theme.HUD_CAR_BAND[0], Theme.HUD_CAR_BAND[1], Theme.HUD_CAR_BAND[2], Theme.HUD_CAR_BAND[3]));
        for (java.lang.reflect.Field f : Theme.class.getDeclaredFields()) {
            check(!f.getName().equals("HUD_CAR_BLOCK"), "the one block row is retired");
        }
        int[][][] want = {BAND_D[0], BAND_D[1]};
        int[][] picture = {{863, 193, 78, 70}, {682, 195, 75, 58}};
        int[] states = {Theme.HUD_CAR_DYNAMIC, Theme.HUD_CAR_DYNAMIC_NAV};
        for (int i = 0; i < 2; i++) {
            int[][] bands = HudCar.bands(states[i]);
            eq(4, bands.length);
            for (int k = 0; k < 4; k++) {
                eq(Arrays.toString(want[i][k]), Arrays.toString(bands[k]));
            }
            eq(Arrays.toString(picture[i]), Arrays.toString(Theme.HUD_CAR_ROWS[states[i]][Theme.HUD_CAR_ICON_ROW]));
            // no two overlap, every one lies inside the car view, together they are the view less its clear inside
            int[] view = Theme.HUD_CAR_ROWS[states[i]][Theme.HUD_CAR_VIEW_ROW];
            long area = 0;
            for (int a = 0; a < 4; a++) {
                area += (long) bands[a][2] * bands[a][3];
                check(bands[a][0] >= view[0] && bands[a][1] >= view[1] && bands[a][0] + bands[a][2] <= view[0] + view[2] && bands[a][1] + bands[a][3] <= view[1] + view[3], "inside the car view");
                for (int b = a + 1; b < 4; b++) {
                    check(!rectsMeet(bands[a], bands[b]), "the band rectangles do not overlap");
                }
            }
            int clearW = view[2] - Theme.HUD_CAR_BAND[1] - Theme.HUD_CAR_BAND[2];
            int clearH = view[3] - Theme.HUD_CAR_BAND[0] - Theme.HUD_CAR_BAND[3];
            check(clearW > 0 && clearH > 0, "the clear inside is not empty");
            eq((long) view[2] * view[3] - (long) clearW * clearH, area);
            // the clear inside meets no rectangle
            int[] inside = {view[0] + Theme.HUD_CAR_BAND[1], view[1] + Theme.HUD_CAR_BAND[0], clearW, clearH};
            for (int[] b : bands) {
                check(!rectsMeet(inside, b), "the clear inside is clear of the band");
            }
        }
        // Standard has no car view: no band, no picture, no block, no NPE
        eq(0, HudCar.bands(Theme.HUD_CAR_STANDARD).length);
        eq("Blocked by the car", Theme.HUD_CAR_BLOCK_NAME);
        check(!Theme.HUD_CAR_BLOCK_SHORT.isEmpty() && Theme.HUD_CAR_BLOCK_SHORT.length() <= Theme.HUD_CAR_BLOCK_NAME.length(), "the label has a short form");
        for (HudMode mode : HudMode.values()) {
            int s = HudCar.state(mode, false);
            for (int[] b : HudCar.bands(s)) {
                check(b[0] + b[2] <= Theme.HUD_WIDTH_PX && b[1] + b[3] <= Theme.HUD_HEIGHT_PX, "the band lies on the display: " + mode);
            }
            if (s != Theme.HUD_CAR_STANDARD) {
                check(HudBoxes.pick(Theme.HUD_CAR_BLOCK_NAME, Theme.HUD_CAR_BLOCK_SHORT, measure(Theme.HUD_GUIDE_TEXT_PX), Theme.HUD_GUIDE_TEXT_PX, HudCar.bands(s)[0]) != null, "the label fits the top band");
            }
        }
    }

    /** L8a: the mode to state mapping is one Theme table; Navigation uses the route layout, Dynamic only while navigating. */
    static void stateTable() throws Exception {
        for (boolean nav : new boolean[] {false, true}) {
            eq(Theme.HUD_CAR_STANDARD, HudCar.state(HudMode.STANDARD, nav));
            eq(Theme.HUD_CAR_DYNAMIC_NAV, HudCar.state(HudMode.NAVIGATION, nav));
        }
        eq(Theme.HUD_CAR_DYNAMIC, HudCar.state(HudMode.DYNAMIC, false));
        eq(Theme.HUD_CAR_DYNAMIC_NAV, HudCar.state(HudMode.DYNAMIC, true));
        for (HudMode mode : HudMode.values()) {
            for (int n = 0; n < 2; n++) {
                eq(Theme.HUD_CAR_STATE[mode.ordinal()][n], HudCar.state(mode, n == 1));
            }
        }
        String car = source("HudCar");
        check(!car.contains("HudMode.STANDARD") && !car.contains("HudMode.NAVIGATION") && car.contains("Theme.HUD_CAR_STATE[mode.ordinal()]"), "state() reads the table and holds no branch of its own");
    }

    /** L8a: the picture slot is a plain outlined box at its measured row, drawn as the other rows are, under the sign. */
    static void placeholder() throws Exception {
        eq("[863, 193, 78, 70]", Arrays.toString(Theme.HUD_CAR_ROWS[Theme.HUD_CAR_DYNAMIC][Theme.HUD_CAR_ICON_ROW]));
        eq("[682, 195, 75, 58]", Arrays.toString(Theme.HUD_CAR_ROWS[Theme.HUD_CAR_DYNAMIC_NAV][Theme.HUD_CAR_ICON_ROW]));
        String hud = source("HudView");
        // every row, the icon row included, is outlined by the one dashed helper at the row's own numbers, with no other box drawn for it
        check(hud.contains("int[] b = rows[i];\n            dashedRect(c, b);"), "each row is outlined at its own box");
        check(!hud.contains("HUD_CAR_IMAGE_BOX") && !hud.contains("hud_car") && !hud.contains("drawBitmap"), "no artwork: a plain outlined box");
        // the car layer is drawn before the sign, so the sign lies over the placeholder
        check(hud.indexOf("drawCar(c);") < hud.indexOf("renderer.draw(c, boxPx / 2"), "the placeholder is under the sign");
    }

    static void hatchInside() {
        for (int[] b : new int[][] {{692, 38, 411, 271}, {0, 0, 10, 10}, {5, 7, 1, 300}, {100, 100, 300, 3}}) {
            float[] h = HudBoxes.hatch(b, Theme.LAYOUT_HATCH_GAP_PX);
            check(h.length >= 4 && h.length % 4 == 0, "the hatch has lines");
            for (int i = 0; i < h.length; i += 4) {
                check(h[i] >= b[0] - 0.001f && h[i] <= b[0] + b[2] + 0.001f && h[i + 2] >= b[0] - 0.001f && h[i + 2] <= b[0] + b[2] + 0.001f, "a hatch line stays inside the box across");
                check(h[i + 1] >= b[1] - 0.001f && h[i + 1] <= b[1] + b[3] + 0.001f && h[i + 3] >= b[1] - 0.001f && h[i + 3] <= b[1] + b[3] + 0.001f, "a hatch line stays inside the box down");
                check(Math.abs((h[i] - h[i + 2]) - (h[i + 3] - h[i + 1])) < 0.01f, "a hatch line runs at 45 degrees");
            }
        }
        float[] a = HudBoxes.hatch(new int[] {692, 38, 411, 271}, Theme.LAYOUT_HATCH_GAP_PX);
        check(Arrays.equals(a, HudBoxes.hatch(new int[] {692, 38, 411, 271}, Theme.LAYOUT_HATCH_GAP_PX)), "the hatch is the same each time it is made");
    }

    static void blockDrawn() throws Exception {
        String hud = source("HudView");
        int call = hud.indexOf("drawBlock(c, HudCar.bands(state));");
        check(call > 0 && count(hud, "drawBlock(c,") == 1 && !hud.contains("if (blocked)") && !hud.contains("carBlocked"), "L11: the band is always drawn, as a muted marking, with no switch");
        // each rectangle's hatch is made once for a box, not per frame, and the drawing allocates nothing
        eq(1, count(hud, "HudBoxes.hatch("));
        int made = hud.indexOf("HudBoxes.hatch(");
        int once = hud.lastIndexOf("if (!java.util.Arrays.equals(bands[i], hatchBox[i]))", made);
        check(once > hud.indexOf("private void drawBlock(") && made - once < 200, "the hatch is made only when the rectangle changed");
        int from = hud.indexOf("private void drawBlock(");
        String body = hud.substring(from, hud.indexOf("\n    }\n", from));
        int noNew = body.indexOf("hatchBox[i] = bands[i].clone();");
        check(noNew > 0 && !body.substring(0, noNew).contains("new ") && !body.substring(noNew + 40).contains("new ") && body.contains("c.drawLines(hatchLines[i], car);"), "no allocation while drawing the band but the one made with the hatch");
        check(body.contains("Theme.LAYOUT_BLOCK_FILL_ALPHA") && body.contains("Theme.LAYOUT_BLOCK_HATCH_ALPHA") && body.contains("Theme.HUD_CAR_BLOCK_NAME"), "dimmed, hatched and labelled from tokens");
        check(hud.indexOf("drawBlock(c, HudCar.bands(state));") < hud.indexOf("drawRows(c, Theme.HUD_CAR_ROWS[state]"), "the band lies under the car's boxes");
        // the label sits in the top rectangle only
        check(body.contains("int[] b = bands[0];"), "the label is in the top rectangle");
    }

    static void blockReset() {
        eq(Arrays.asList(SettingsCodec.HUD_CAR_BLOCKAGE), Arrays.asList(SectionKeys.of(SettingsPages.LAYOUT)));
        check(Arrays.asList(SettingsCodec.RESET_KEYS).contains(SettingsCodec.HUD_CAR_BLOCKAGE), "Reset all puts the switch back");
        for (int page = 0; page <= SettingsPages.ABOUT; page++) {
            if (page != SettingsPages.LAYOUT) {
                check(!Arrays.asList(SectionKeys.of(page)).contains(SettingsCodec.HUD_CAR_BLOCKAGE), "no other section resets it: " + page);
            }
        }
    }
}
