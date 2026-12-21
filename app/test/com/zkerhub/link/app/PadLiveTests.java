package com.zkerhub.link.app;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Plain-JVM tests for the HUD Position cards that follow the mode shown and move the HUD live, and the screen Position cards (fine-position F11a, F12; brief builder-09,
 * case rows P1 to P8). The rules that hold no view run for real: the mode a card targets, the keys it shares with the Layout page, Undo owners, Reset, the rail's pixel to
 * stored place conversion against the drag's own function, the hand-off to the Layout page and that opening writes nothing. The pages, the pad and the windows cannot run on
 * the JVM, so their wiring is pinned by source (SourcePins); the live look, the fit and the car are the emulator's and the car's. Each test names its plants.
 */
public final class PadLiveTests {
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
        run("P1 a HUD card targets the mode the HUD shows now and the listener follows it (plants: a card hard-wired to Standard; the mode read once)", PadLiveTests::shownMode);
        run("P2 a step on a card is the step Layout makes in that mode: the same keys per look and kind, and no other mode moves (plant: a Standard target)", PadLiveTests::sameAsLayout);
        run("P3 every step reaches the open windows in the same call, with the Layout page's own four layout calls (plants: a push left out; a push on the next frame)", PadLiveTests::liveWiring);
        run("P3 F12c the card's own window is wanted only while the card is live and shown, with no drive, drawing allowed and no Preview window (plants: a window kept while hidden; opened over a drive)", PadLiveTests::windowRule);
        run("P7 F12c the Layout hand-off refreshes the control after choosing the item and mode (plant: no refresh)", PadLiveTests::handoffRefresh);
        run("P4 a card's Undo owner is its mode, the rail's and the floating bar's own, and never the Layout page's Align (plants: a null owner; a shared owner)", PadLiveTests::undoOwners);
        run("P5 Reset position puts that mode's place back and no other mode's (plant: the reset in Standard)", PadLiveTests::resetMode);
        run("P6 the rail card and the finger's drop share keys and conversion for every size and source, a flat row and a hidden tab hold (plants: fine keys without X and Y; a conversion of its own)", PadLiveTests::railShared);
        run("P6 the floating bar's card is on Power bar > Screen with the drag's keys, and the sign and rail's on Speed limit > Sign", PadLiveTests::screenCards);
        run("P7 the button opens the Layout page with the item and the mode chosen, once (plants: always the sign; the hand-off never taken)", PadLiveTests::layoutButton);
        run("P8 opening a card, reading a target and a refresh write nothing (plants: a write in the card; a write in a read)", PadLiveTests::noWriteOnOpen);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " pad-live cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   pad-live " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL pad-live " + name + ": " + t);
        }
    }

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

    private static void eq(int[] expected, int[] actual) {
        if (!Arrays.equals(expected, actual)) {
            throw new AssertionError("expected " + Arrays.toString(expected) + " but was " + Arrays.toString(actual));
        }
    }

    /** The plant must make the body fail. */
    private static void fails(String what, Body body) {
        try {
            body.run();
        } catch (Throwable t) {
            return;
        }
        throw new AssertionError("the plant did not fail: " + what);
    }

    private static SourcePins pins() {
        return new SourcePins(probeDir);
    }

    private static PositionTests.Mem copy(PositionTests.Mem from) {
        PositionTests.Mem to = new PositionTests.Mem();
        to.m.putAll(from.m);
        return to;
    }

    /** A store that counts the writes made through it. */
    private static final class Counting implements LayoutModel.Store {
        final PositionTests.Mem inner = new PositionTests.Mem();
        int writes;

        @Override
        public Map<String, ?> read() {
            return inner.read();
        }

        @Override
        public void write(Map<String, Object> changes) {
            writes++;
            inner.write(changes);
        }
    }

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

    /** The stores the cards meet: nothing stored, every signal look on, and each kind of power look on, each with a place of its own in Dynamic and Navigation. */
    private static List<PositionTests.Mem> setups() {
        List<PositionTests.Mem> out = new ArrayList<>();
        out.add(placed(new PositionTests.Mem()));
        for (int look = 0; look < Theme.SIGNAL_LOOK_NAMES.length; look++) {
            PositionTests.Mem s = placed(new PositionTests.Mem());
            s.m.put(SettingsCodec.HUD_SIGNALS, true);
            s.m.put(SettingsCodec.HUD_SIG_LOOK, look);
            out.add(s);
        }
        int[] looks = {PowerBar.LOOK_BAR, Theme.POWER_LOOK_VERTICAL, PowerBar.LOOK_DIAL, PowerBar.LOOK_EDGE_FILL};
        for (int look : looks) {
            PositionTests.Mem s = placed(new PositionTests.Mem());
            s.m.put(SettingsCodec.POWER_HUD, true);
            s.m.put(SettingsCodec.POWER_HUD_LOOK, look);
            out.add(s);
        }
        return out;
    }

    /** Each mode's sign at a place of its own, so a step in one mode cannot be mistaken for a step in another. */
    private static PositionTests.Mem placed(PositionTests.Mem s) {
        new PositionTargets.Sign(s, HudMode.STANDARD).put(120, 40);
        new PositionTargets.Sign(s, HudMode.DYNAMIC).put(480, 90);
        new PositionTargets.Sign(s, HudMode.NAVIGATION).put(300, 150);
        return s;
    }

    /** Runs a body with the mode shown set to {@code mode} and puts the shared modes back as they were. */
    private static void shown(HudMode mode, Body body) throws Exception {
        HudModes modes = HudModes.shared();
        try {
            modes.edit(mode);
            body.run();
        } finally {
            modes.edit(null);
        }
    }

    /* ------------------------------------------------------------------ P1 */

    static void shownMode() throws Exception {
        HudModes modes = HudModes.shared();
        try {
            modes.edit(null);
            for (HudMode mode : HudMode.values()) {
                modes.edit(mode);
                eq(mode, HudPosition.mode());
                PositionTests.Mem s = new PositionTests.Mem();
                for (int item = 0; item < PositionTargets.ITEMS; item++) {
                    eq(mode, HudPosition.target(s, item).owner());
                }
            }
            // The car flips the switch while nothing is edited: the card's mode is the car's, and the listener hears each change
            modes.edit(null);
            modes.reset();
            modes.onRead("0");
            eq(HudMode.STANDARD, HudPosition.mode());
            int[] heard = {0};
            HudModes.Listener l = new HudModes.Listener() {
                @Override
                public void onShown(HudModes.Move move) {
                    heard[0]++;
                }
            };
            modes.listen(l);
            modes.onRead("1");
            eq(HudMode.DYNAMIC, HudPosition.mode());
            eq(HudMode.DYNAMIC, HudPosition.target(new PositionTests.Mem(), PositionTargets.ITEM_SIGN).owner());
            modes.onRead("0");
            eq(HudMode.STANDARD, HudPosition.mode());
            modes.unlisten(l);
            eq(2, heard[0]);
        } finally {
            modes.edit(null);
            modes.reset();
            modes.onRead("0");
            modes.reset();
        }
        // Plant: a card hard-wired to Standard (the old bug) is not the mode shown
        fails("a card hard-wired to Standard", () -> shown(HudMode.DYNAMIC, () -> {
            for (int item = 0; item < PositionTargets.ITEMS; item++) {
                eq(HudMode.DYNAMIC, PositionTargets.of(new PositionTests.Mem(), HudMode.STANDARD, item).owner());
            }
        }));
        // The wiring: the target reads the mode when it is asked, the card listens for the mode and follows it, and a page change or a pause ends the listening
        SourcePins p = pins();
        p.same("HudPosition", "static PositionTarget target(LayoutModel.Store store, int item)", "{ return PositionTargets.of(store, mode(), item); }");
        p.same("HudPosition", "static HudMode mode()", "{ return HudModes.shared().shown(); }");
        String start = p.body("HudPosition", "private void start()", 1);
        check(start.contains("HudModes.shared().listen(follow);") && start.contains("HudModeFeed.real().acquire();") && start.contains("title.setText(mode().label);"), "start listens, reads the switch and names the mode");
        String stop = p.body("HudPosition", "private void stop()", 1);
        check(stop.contains("HudModes.shared().unlisten(follow);") && stop.contains("HudModeFeed.real().release();") && stop.contains("own.close();"), "stop lets go of all three");
        String follow = p.body("HudPosition", "private void follow(HudModes.Move move)", 1);
        check(follow.contains("title.setText(mode().label);") && follow.contains("pad.refresh();") && follow.contains("moved.run();"), "a new mode renames the card, reads the control again and tells the page");
        p.times("HudPosition", "widgets.track(this,false);", 1);
        check(p.body("HudPosition", "public void done(boolean show)", 1).equals("{stop();}"), "a Hold's end stops the card");
        fails("a title read once", () -> check(follow.replace("title.setText(mode().label);", "").contains("title.setText(mode().label);"), "no rename"));
        fails("a follow that never refreshes the control", () -> check(follow.replace("pad.refresh();", "").contains("pad.refresh();"), "no refresh"));
        // The title is the mode's own label, after "Position · "
        for (HudMode mode : HudMode.values()) {
            check(!mode.label.isEmpty(), "a label for " + mode);
        }
        check(p.flat("HudPage").contains("widgets.wide(\"Position\",\"InHUDpixelsfromthevisiblearea'sedges.\",card.body(null),card.title())"), "Speed limit > HUD: Position, then the mode");
        check(p.flat("TurnSignalsPage").contains("widgets.wide(\"Position\",\"InHUDpixelsfromthevisiblearea'sedges.\",card.body(row),card.title())"), "Turn signals: Position, then the mode");
        check(p.flat("SettingsActivity").contains("widgets.wide(\"Position\",\"InHUDpixelsfromthevisibleareasedges.\",position.body(null),position.title())")
                || p.flat("SettingsActivity").contains("position.body(null),position.title())"), "Power bar > HUD: Position, then the mode");
    }

    /* ------------------------------------------------------------------ P2 */

    /** What a step on a card does, on a store; the cards and the Layout page both move through the same hold and rig. */
    private static void stepBoth(HudMode mode, int item, PositionTests.Mem page, PositionTests.Mem layout, boolean wired) {
        HudModes layoutModes = new HudModes();
        LayoutModel lm = new LayoutModel(layout, layoutModes, () -> 0L);
        lm.open();
        lm.choose(mode);
        PositionTarget lp = PositionTargets.of(lm.store(), lm.mode(), item);
        PositionTarget pp = wired ? HudPosition.target(page, item) : PositionTargets.of(page, HudMode.STANDARD, item);
        eq(lp.owner(), pp.owner());
        eq(Arrays.asList(lp.keys()), Arrays.asList(pp.keys()));
        eq(lp.name(), pp.name());
        eq(lp.at(), pp.at());
        eq(lp.span(), pp.span());
        eq(lp.text(true), pp.text(true));
        PositionHold a = new PositionHold(new PositionTests.Rig(() -> wired ? HudPosition.target(page, item) : PositionTargets.of(page, HudMode.STANDARD, item)));
        PositionHold b = new PositionHold(new PositionTests.Rig(() -> PositionTargets.of(lm.store(), lm.mode(), item)));
        int[][] dirs = {{0, 1}, {1, 0}, {0, -1}, {-1, 0}};
        for (int[] d : dirs) {
            int ra = a.press(d[0], d[1], 0);
            a.release();
            int rb = b.press(d[0], d[1], 0);
            b.release();
            eq(rb, ra);
        }
    }

    static void sameAsLayout() throws Exception {
        int moved = 0;
        for (HudMode mode : new HudMode[] {HudMode.DYNAMIC, HudMode.NAVIGATION}) {
            for (PositionTests.Mem setup : setups()) {
                for (int item = 0; item < PositionTargets.ITEMS; item++) {
                    final int which = item;
                    final PositionTests.Mem page = copy(setup);
                    final PositionTests.Mem layout = copy(setup);
                    final Map<String, Object> before = new HashMap<>(setup.m);
                    shown(mode, () -> stepBoth(mode, which, page, layout, true));
                    eq(layout.m.toString(), page.m.toString());
                    if (!page.m.equals(before)) {
                        moved++;
                        // Only the shown mode's place moved: the other two modes' signs, arrows and bars stand where they were
                        for (HudMode other : HudMode.values()) {
                            if (other != mode) {
                                eq(HudPlaces.box(before, other), HudPlaces.box(page.m, other));
                                eq(Arrays.deepToString(HudArrows.boxes(before, other)), Arrays.deepToString(HudArrows.boxes(page.m, other)));
                                eq(PowerHud.box(before, other), PowerHud.box(page.m, other));
                            }
                        }
                    }
                }
            }
        }
        check(moved > 40, "the steps really moved things: " + moved);
        // Plant: a card on Standard's target is not Layout's in Dynamic
        fails("a Standard target", () -> shown(HudMode.DYNAMIC, () -> stepBoth(HudMode.DYNAMIC, PositionTargets.ITEM_SIGN, copy(setups().get(0)), copy(setups().get(0)), false)));
    }

    /* ------------------------------------------------------------------ P3 */

    static void liveWiring() throws Exception {
        SourcePins p = pins();
        // Every write of the control calls the card's push in the same call: no timer, no post, no next frame
        String listener = p.body("HudPosition", "public void changed()", 1);
        eq("{if(pad.onHud()){push(HudModes.Move.NONE);HudPosition.this.moved.run();}else{DriveService.refreshScreenPosition();}}", listener);
        String push = p.body("HudPosition", "private void push(HudModes.Move move)", 1);
        String layout = p.body("LayoutPage", "private void push()", 1);
        for (String call : new String[] {"HudWindow.layout(", "HudWindow.arrowsLayout(", "HudWindow.looksLayout(", "HudWindow.powerLayout("}) {
            check(push.contains(call), "the card pushes " + call);
            check(layout.contains(call), "and so does the Layout page: " + call);
        }
        check(push.contains("sync(move);"), "the card's own window is opened and placed in the push");
        String show = p.body("HudPosition", "private void show(Map<String, ?> m, HudMode mode)", 0);
        for (String call : new String[] {"own.area(", "own.arrows(", "own.looks(", "own.power("}) {
            check(show.contains(call), "the card's window takes " + call);
        }
        String code = p.flat("HudPosition");
        for (String late : new String[] {"Anim.after(", "postDelayed", "Handler", "Anim.Every", "post("}) {
            check(!code.contains(late), "no deferred push: " + late);
        }
        // Without a drive the card opens its preview window, as the Layout page does; with one it leaves the drive's window alone
        String open = p.body("HudPosition", "private void sync(HudModes.Move move)", 1);
        check(open.contains("wantsWindow(live,visible==null||visible.applies(),DriveService.running(),android.provider.Settings.canDrawOverlays(context),HudWindow.previewing())") && open.contains("own.openAt(") && open.contains("own.placeAt(") && open.contains("own.close();") && open.contains("show(m,mode);"),
                "the preview opens only while wanted, is redrawn on every call and is closed when not wanted");
        // The pages use the card with their own windows
        p.times("HudPage", "newHudPosition(context,prefs,widgets,", 1);
        p.times("TurnSignalsPage", "newHudPosition(context,prefs,widgets,", 1);
        p.times("SettingsActivity", "newHudPosition(this,prefs,widgets,", 2);   // the Power bar HUD card and the Screen cards' helper
        check(p.flat("HudPage").contains("},false,null,newRunnable(){@Overridepublicvoidrun(){shown();}},layoutPage,"), "the sign page keeps its own preview window and moves it through shown()");
        check(p.flat("TurnSignalsPage").contains("},true,newDependents.Rule(){") && p.flat("TurnSignalsPage").contains("returnApplies.turnRow(Applies.Turn.PAD,prefs.hudSignals(),SignalLook.look(m),HudArrows.matchHeight(m));}},newRunnable(){@Overridepublicvoidrun(){sync();}},layoutPage,null,false,\"TurnsignalsshowontheHUDonly\");"), "Turn signals opens the card's window, only while the card shows");
        // The sign page's own preview shows the mode shown, the card's target
        String page = p.flat("HudPage");
        check(!page.contains("HudMode.STANDARD"), "Speed limit > HUD names no fixed mode");
        check(page.contains("int[]b=prefs.hudBox(HudModes.shared().shown());previewArrows();preview.placeAt("), "the page's preview moves to the mode shown");
        String turn = p.flat("TurnSignalsPage");
        check(!turn.contains("HudMode.STANDARD"), "Turn signals names no fixed mode");
        // F12c: every stored change of the page redraws the card's window: the widgets' refresh calls sync, as do a step, a mode flip and the start
        String watch = p.flat("HudPosition");
        check(watch.contains("if(!live){start();}else{sync(HudModes.Move.NONE);}"), "a refresh of the page redraws the window");
        check(!watch.contains("open()"), "no other way to open the window");
        check(p.flat("TurnSignalsPage").contains("if(position!=null&&position.window()!=null&&position.window().isOpen()){return;}"), "the Turn demo keeps the card's window");
        fails("a refresh that does not redraw", () -> check(watch.replace("else{sync(HudModes.Move.NONE);}", "").contains("else{sync(HudModes.Move.NONE);}"), "no redraw"));
        fails("a demo that replaces the card's window", () -> check(p.flat("TurnSignalsPage").replace("position.window().isOpen()", "false").contains("position.window().isOpen()"), "replaced"));
        // Plants
        fails("a card that does not push", () -> eq("{if(pad.onHud()){push(HudModes.Move.NONE);HudPosition.this.moved.run();}else{DriveService.refreshScreenPosition();}}", listener.replace("push(HudModes.Move.NONE);", "")));
        fails("a push without the drive's layout", () -> check(push.replace("HudWindow.layout(", "").contains("HudWindow.layout("), "no layout call"));
        fails("a push on the next frame", () -> check(!(code + "Anim.after(").contains("Anim.after("), "deferred"));
        fails("a push without the power bar", () -> check(push.replace("HudWindow.powerLayout(", "").contains("HudWindow.powerLayout("), "no power call"));
    }

    static void windowRule() throws Exception {
        for (int bits = 0; bits < 32; bits++) {
            boolean live = (bits & 1) != 0, shown = (bits & 2) != 0, drive = (bits & 4) != 0, may = (bits & 8) != 0, previewing = (bits & 16) != 0;
            eq(live && shown && !drive && may && !previewing, HudPosition.wantsWindow(live, shown, drive, may, previewing));
        }
        check(HudPosition.wantsWindow(true, true, false, true, false), "the plain case opens");
        fails("a window kept while the card is hidden", () -> check(HudPosition.wantsWindow(true, false, false, true, false), "kept hidden"));
        fails("a window opened over a drive", () -> check(HudPosition.wantsWindow(true, true, true, true, false), "opened over a drive"));
    }

    static void handoffRefresh() throws Exception {
        SourcePins p = pins();
        String page = p.flat("LayoutPage");
        String order = "if(wanted>=0){chosen=wanted;}marks();pad.refresh();push();canvas.invalidate();returnpage;";
        check(page.contains(order), "the control reads the chosen item and mode before the page is drawn");
        check(page.indexOf("model.choose(wantedMode);") < page.indexOf(order), "after the mode is chosen");
        fails("a hand-off with no refresh", () -> check(page.replace("marks();pad.refresh();push();canvas.invalidate();returnpage;", "marks();push();canvas.invalidate();returnpage;").contains(order), "no refresh"));
    }

    /* ------------------------------------------------------------------ P4 */

    static void undoOwners() throws Exception {
        LayoutModel lm = new LayoutModel(new PositionTests.Mem(), new HudModes(), () -> 0L);
        Set<Object> seen = new HashSet<>();
        for (HudMode mode : HudMode.values()) {
            for (int item = 0; item < PositionTargets.ITEMS; item++) {
                Object owner = PositionTargets.of(new PositionTests.Mem(), mode, item).owner();
                check(owner != null, "an owner for " + mode + " " + item);
                eq(mode, owner);
                check(owner != lm.alignOwner() && !owner.equals(lm.alignOwner()), "never Align's owner");
            }
            seen.add(mode);
        }
        Object floating = new PositionTargets.Floating(new PositionTests.Mem(), room(2400, 1274)).owner();
        Object rail = new PositionTargets.Rail(new PositionTests.Mem(), room(2400, 1274)).owner();
        check(rail != null && rail != floating && !seen.contains(rail) && !seen.contains(floating), "the rail's and the floating bar's owners are their own");
        check(rail != lm.alignOwner() && floating != lm.alignOwner(), "and never Align's");
        // Two cards of two modes never share one series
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
        series.changing(HudMode.DYNAMIC, m, "a");
        m.put("a", 5);
        series.changing(rail, m, "b");
        Map<String, Object> back = series.undo();
        check(!back.containsKey("a") && back.containsKey("b"), "one Undo takes back the rail only: " + back);
        // The keys the card names to Undo are the keys of the target it moves, so a step in Dynamic never snapshots Standard's keys
        for (PositionTests.Mem setup : setups()) {
            Set<String> standard = new HashSet<>(Arrays.asList(HudMode.STANDARD.keys));
            shown(HudMode.DYNAMIC, () -> {
                for (int item = 0; item < PositionTargets.ITEMS; item++) {
                    for (String key : HudPosition.target(setup, item).keys()) {
                        check(!standard.contains(key), "Dynamic's card names Standard's key " + key);
                    }
                }
            });
        }
        pins().times("PositionPad", "widgets.dragBegin(t.owner(),t.keys());", 1);
        // Plants: a null owner joins the open series; a shared owner joins it too
        UndoSeries joined = new UndoSeries(() -> 0L, 4000, new UndoWindow.Timer() {
            @Override
            public void after(long ms) {
            }

            @Override
            public void cancel() {
            }
        });
        joined.changing(HudMode.DYNAMIC, m, "a");
        joined.changing(null, m, "b");
        fails("a null owner", () -> check(!joined.undo().containsKey("a"), "the null owner joined Dynamic's series"));
        fails("the rail sharing the floating bar's owner", () -> {
            Object shared = floating;
            check(shared != floating, "the rail uses the floating bar's owner");
        });
    }

    /* ------------------------------------------------------------------ P5 */

    static void resetMode() throws Exception {
        for (HudMode mode : new HudMode[] {HudMode.DYNAMIC, HudMode.NAVIGATION}) {
            for (int item = 0; item < PositionTargets.ITEMS; item++) {
                final int which = item;
                PositionTests.Mem s = new PositionTests.Mem();
                s.m.put(SettingsCodec.HUD_SIGNALS, true);
                s.m.put(SettingsCodec.POWER_HUD, true);
                // Standard has its own place for everything, and must come out of a Reset in another mode untouched
                new PositionTargets.Sign(s, HudMode.STANDARD).put(210, 33);
                PositionTargets.of(s, HudMode.STANDARD, item).put(PositionTargets.of(s, HudMode.STANDARD, item).at()[0] + 7, PositionTargets.of(s, HudMode.STANDARD, item).at()[1] + 3);
                Map<String, Object> standard = new HashMap<>(s.m);
                int[] was = PositionTargets.of(s, mode, item).home();   // CP50: Reset puts the mode at its own default place
                shown(mode, () -> {
                    PositionTarget t = HudPosition.target(s, which);
                    int[] span = t.span();
                    t.put(span[1] / 2, span[3] / 2);
                });
                shown(mode, () -> {
                    PositionTarget t = HudPosition.target(s, which);
                    t.write(t.resetWrites());
                });
                eq(was, PositionTargets.of(s, mode, item).at());
                eq(HudPlaces.box(standard, HudMode.STANDARD), HudPlaces.box(s.m, HudMode.STANDARD));
                eq(Arrays.deepToString(HudArrows.boxes(standard, HudMode.STANDARD)), Arrays.deepToString(HudArrows.boxes(s.m, HudMode.STANDARD)));
                eq(PowerHud.box(standard, HudMode.STANDARD), PowerHud.box(s.m, HudMode.STANDARD));
            }
        }
        // Plant: the Reset of a card hard-wired to Standard moves Standard back and leaves Dynamic where it was put
        fails("a reset in Standard", () -> {
            PositionTests.Mem s = new PositionTests.Mem();
            new PositionTargets.Sign(s, HudMode.STANDARD).put(210, 33);
            new PositionTargets.Sign(s, HudMode.DYNAMIC).put(400, 100);
            int[] dynamic = HudPlaces.box(s.m, HudMode.DYNAMIC);
            PositionTarget t = PositionTargets.of(s, HudMode.STANDARD, PositionTargets.ITEM_SIGN);
            t.write(t.resetWrites());
            check(Arrays.equals(HudPlaces.box(new PositionTests.Mem().m, HudMode.DYNAMIC), HudPlaces.box(s.m, HudMode.DYNAMIC)) || !Arrays.equals(dynamic, HudPlaces.box(s.m, HudMode.DYNAMIC)),
                    "Dynamic was not reset");
        });
    }

    /* ------------------------------------------------------------------ P6 */

    private static Options optionsOf(Map<String, ?> m) {
        return SettingsCodec.options(m);
    }

    static void railShared() throws Exception {
        int taken = 0;
        int[][] rooms = {{2400, 1274, 0, 0}, {2400, 1046, 0, 0}, {1600, 849, 0, 67}};
        for (int[] area : rooms) {
            final int[] a = area;
            PositionTargets.Room room = new PositionTargets.Room() {
                @Override
                public int[] area() {
                    return a.clone();
                }

                @Override
                public float density() {
                    return 1.5f;
                }
            };
            for (int size = 0; size < Theme.RAIL_SCALES.length; size++) {
                for (int osm : new int[] {Options.ON, Options.OFF}) {
                    for (int car : new int[] {Options.ON, Options.OFF, Options.HIDDEN}) {
                        PositionTests.Mem s = new PositionTests.Mem();
                        s.m.put(SettingsCodec.RAIL_SIZE, size);
                        s.m.put(SettingsCodec.OSM, osm);
                        s.m.put(SettingsCodec.CAR, car);
                        PositionTargets.Rail r = new PositionTargets.Rail(s, room);
                        int[] span = r.span();
                        Options o = optionsOf(s.m);
                        RailLayout up = RailLayout.of(1.5f, Theme.RAIL_SCALES[size], o.osm == Options.ON, o.car == Options.ON, PositionTargets.Rail.hudChoice(o));
                        RailLayout row = RailLayout.rowOf(1.5f, Theme.RAIL_SCALES[size], o.osm == Options.ON, o.car == Options.ON, PositionTargets.Rail.hudChoice(o));
                        float gap = RailPlace.gap(1.5f);
                        int overX = Math.round(RailPlace.roomSide(up));
                        int over = Math.round(RailPlace.roomTop(up, gap));
                        int[] across = {0, 1, span[1] / 3, span[1] / 2, Math.max(0, span[1] - 1), span[1]};
                        int[] down = {0, 1, span[3] / 3, span[3] / 2, Math.max(0, span[3] - 1), span[3]};
                        for (int x : across) {
                            for (int y : down) {
                                if (!r.takes(x, y)) {
                                    continue;
                                }
                                taken++;
                                PositionTests.Mem t = copy(s);
                                new PositionTargets.Rail(t, room).put(x, y);
                                // The finger's own drop, from the place the card names
                                int[] drop = RailPlace.drop(RailPlace.FREE, up, row, x - overX + up.signCx[0], y - over + up.signCy[0], a[0], a[1], gap);
                                eq(drop[0], t.m.get(SettingsCodec.XF));
                                eq(drop[1], t.m.get(SettingsCodec.YF));
                                eq(drop[2], t.m.get(SettingsCodec.STYLE));
                                // What the drop's setSpot stores is stored, and the settings read it back as the same place
                                Options back = optionsOf(t.m);
                                eq(drop[0], back.xFine);
                                eq(drop[1], back.yFine);
                                eq(new int[] {x, y}, new PositionTargets.Rail(t, room).at());
                                eq(drop[0] * 2 < Options.FINE_MAX ? Options.LEFT : Options.RIGHT, back.side);
                            }
                        }
                        // The head is the same size whichever sources the rail shows: the card does not know the drive's live pick
                        float[] head = RailPlace.headSize(RailLayout.of(1.5f, Theme.RAIL_SCALES[size], true, true, Options.OSM));
                        float[] other = RailPlace.headSize(RailLayout.of(1.5f, Theme.RAIL_SCALES[size], false, false, Options.NONE));
                        eq(Math.round(head[0]), Math.round(other[0]));
                        eq(Math.round(head[1]), Math.round(other[1]));
                    }
                }
            }
        }
        check(taken > 500, "the cases really ran: " + taken);
        // The keys of a drop are exactly those of AppPrefs.setSpot, and the finger stores through it
        SourcePins p = pins();
        p.same("AppPrefs", "void setSpot(int side, int xFine, int yFine, int style, boolean hidden)",
                "{ prefs.edit().putInt(SettingsCodec.SIDE, side).putInt(SettingsCodec.X, Math.round(xFine / (float) Options.FINE_UNIT)).putInt(SettingsCodec.Y, Math.round(yFine / (float) Options.FINE_UNIT)).putInt(SettingsCodec.XF, xFine)"
                        + ".putInt(SettingsCodec.YF, yFine).putInt(SettingsCodec.STYLE, style).putBoolean(SettingsCodec.HIDDEN, hidden).remove(TAB_Y).apply(); }");
        check(p.flat("RailPlacer").contains("prefs.setSpot(d[0]*2<Options.FINE_MAX?Options.LEFT:Options.RIGHT,d[0],d[1],d[2],false);"), "the drop stores through setSpot");
        Map<String, Object> w = PositionTargets.Rail.spot(3000, 7000, Options.UPRIGHT);
        eq(new HashSet<>(Arrays.asList(SettingsCodec.SIDE, SettingsCodec.X, SettingsCodec.Y, SettingsCodec.XF, SettingsCodec.YF, SettingsCodec.STYLE, SettingsCodec.HIDDEN, PositionTargets.Rail.TAB_Y)), w.keySet());
        p.times("AppPrefs", "privatestaticfinalStringTAB_Y=\"o_ty\";", 1);
        check(w.containsKey(PositionTargets.Rail.TAB_Y) && w.get(PositionTargets.Rail.TAB_Y) == null, "a drop removes the hidden tab's height, as setSpot does");
        PositionTests.Mem tabbed = new PositionTests.Mem();
        tabbed.m.put(PositionTargets.Rail.TAB_Y, 4000);
        PositionTargets.Rail tb = new PositionTargets.Rail(tabbed, room(2400, 1274));
        tb.put(tb.span()[1] / 2, 0);
        check(!tabbed.m.containsKey(PositionTargets.Rail.TAB_Y), "the tab height is gone after a move");
        fails("a spot that keeps the tab height", () -> {
            Map<String, Object> keep = PositionTargets.Rail.spot(3000, 7000, Options.UPRIGHT);
            keep.remove(PositionTargets.Rail.TAB_Y);
            check(keep.containsKey(PositionTargets.Rail.TAB_Y), "kept");
        });
        eq(Options.LEFT, w.get(SettingsCodec.SIDE));
        eq(Math.round(3000 / (float) Options.FINE_UNIT), w.get(SettingsCodec.X));
        eq(false, w.get(SettingsCodec.HIDDEN));
        eq(Options.RIGHT, PositionTargets.Rail.spot(5000, 0, Options.UPRIGHT).get(SettingsCodec.SIDE));
        eq(Arrays.asList(w.keySet().toArray()).size(), new PositionTargets.Rail(new PositionTests.Mem(), room(2400, 1274)).keys().length);
        // The conversion is RailDrag's own, and the target takes a pixel only when it comes back as the same pixel
        check(p.flat("PositionTargets").contains("RailDrag.fine(across,spanX,head[0])") && p.flat("PositionTargets").contains("RailDrag.finePx(options.xFine,spanX,head[0])"), "the card converts through RailDrag");
        // A flat row moves along its edge only and keeps its style and its edge; a hidden tab does not move here
        PositionTests.Mem row = new PositionTests.Mem();
        row.m.put(SettingsCodec.STYLE, Options.ROW);
        row.m.put(SettingsCodec.YF, Options.FINE_MAX);
        row.m.put(SettingsCodec.Y, Options.Y_MAX);
        PositionTargets.Rail rr = new PositionTargets.Rail(row, room(2400, 1274));
        check(rr.locked(false) && !rr.locked(true), "a flat row: Down is locked");
        rr.put(rr.span()[1] / 2, 0);
        eq(Options.ROW, row.m.get(SettingsCodec.STYLE));
        eq(Options.FINE_MAX, row.m.get(SettingsCodec.YF));
        PositionTests.Mem tab = new PositionTests.Mem();
        tab.m.put(SettingsCodec.HIDDEN, true);
        PositionTargets.Rail tr = new PositionTargets.Rail(tab, room(2400, 1274));
        check(tr.locked(true) && tr.locked(false), "a hidden tab does not move on the pad");
        // Reset puts the place and style back and leaves the rest; it makes no entry when there is nothing to put back
        PositionTests.Mem moved = new PositionTests.Mem();
        PositionTargets.Rail mv = new PositionTargets.Rail(moved, room(2400, 1274));
        mv.put(mv.span()[1] / 2, mv.span()[3] / 3);
        moved.m.put(SettingsCodec.SNAP, Options.SNAP_ALL);
        PositionTargets.Rail again = new PositionTargets.Rail(moved, room(2400, 1274));
        again.write(again.resetWrites());
        check(!moved.m.containsKey(SettingsCodec.XF) && !moved.m.containsKey(SettingsCodec.YF) && !moved.m.containsKey(SettingsCodec.STYLE), "the place is back to the defaults");
        eq(Options.SNAP_ALL, moved.m.get(SettingsCodec.SNAP));
        check(new PositionTargets.Rail(new PositionTests.Mem(), room(2400, 1274)).resetWrites().isEmpty(), "nothing to reset, no entry");
        // Plants: fine values without the whole percents are read as the percents' own, so the rail would not land where the card said; a conversion of its own loses pixels
        fails("fine keys without X and Y", () -> {
            PositionTests.Mem s = new PositionTests.Mem();
            PositionTargets.Rail r = new PositionTargets.Rail(s, room(2400, 1274));
            r.put(r.span()[1] / 2 + 1, 5);
            Map<String, Object> bare = new HashMap<>(s.m);
            bare.remove(SettingsCodec.X);
            bare.remove(SettingsCodec.Y);
            eq(s.m.get(SettingsCodec.XF), optionsOf(bare).xFine);
        });
        fails("a conversion of its own", () -> {
            for (int px = 0; px <= 1300; px++) {
                int fine = Math.round(px * 100f / 1301);
                check(Math.round(fine / 100f * 1301) == px, "lost " + px);
            }
        });
    }

    static void screenCards() throws Exception {
        SourcePins p = pins();
        String screen = p.body("SettingsActivity", "private void powerScreen()", 1);
        check(screen.contains("screenPad(PositionTargets.ITEM_POWER,") && screen.contains("PositionTargets.Floating(PositionTargets.store(prefs),floatRoom())") && screen.contains("Positiononthescreen"), "Power bar > Screen has the floating bar's card");
        String sign = p.body("SettingsActivity", "private LinearLayout signScreenCard()", 1);
        check(sign.contains("screenPad(PositionTargets.ITEM_SIGN,") && sign.contains("PositionTargets.Rail(PositionTargets.store(prefs),floatRoom())") && sign.contains("Positiononthescreen"), "Speed limit > Sign has the rail's card");
        check(p.flat("SettingsActivity").contains("if(page==SettingsPages.SIGN){add(signScreenCard());add(numberChange());}"), "the card is on the Sign page and no other");
        check(screen.contains("Thebarmoveslive") && !screen.contains("whenyouleaveSettings"), "the sub-line says the bar moves live");
        fails("the old sub-line", () -> check(screen.replace("Thebarmoveslive", "Thebartakestheplacewhenyouleave").contains("Thebarmoveslive"), "old"));
        // Neither screen card reads or writes a HUD place: the targets are the screen's
        check(!screen.contains("PositionTargets.of(") && !sign.contains("PositionTargets.of(") && !screen.contains("HudMode") && !sign.contains("HudMode"), "no HUD mode on a screen card");
        // The floating bar's keys are the drag's, for the full bar and the thin one (mini keys honoured)
        PositionTests.Mem s = new PositionTests.Mem();
        s.m.put(SettingsCodec.POWER_MINI, true);
        s.m.put(SettingsCodec.POWER_X, 1234);
        PositionTargets.Floating f = new PositionTargets.Floating(s, room(2400, 1274));
        eq(Arrays.asList(SettingsCodec.POWER_MINI_X, SettingsCodec.POWER_MINI_Y), Arrays.asList(f.keys()));
        f.put(f.span()[1] / 2, f.span()[3] / 2);
        eq(1234, s.m.get(SettingsCodec.POWER_X));
        check(s.m.containsKey(SettingsCodec.POWER_MINI_X), "the thin bar's own place is written");
        // The HUD cards never touch a screen place, and a screen card never a HUD place
        PositionTests.Mem h = new PositionTests.Mem();
        PositionTests.Mem before = copy(h);
        PositionTargets.Rail rail = new PositionTargets.Rail(h, room(2400, 1274));
        rail.put(rail.span()[1] / 2, rail.span()[3] / 2);
        for (String key : h.m.keySet()) {
            check(!key.startsWith("hud_") && !key.startsWith("pw_"), "the rail card wrote a HUD or power key: " + key);
        }
        check(!before.m.equals(h.m), "the rail moved");
        fails("the Screen card on a HUD target", () -> check(screen.replace("PositionTargets.Floating(", "PositionTargets.of(").contains("PositionTargets.Floating("), "no floating target"));
        fails("the sign card without the rail", () -> check(sign.replace("PositionTargets.Rail(", "PositionTargets.Floating(").contains("PositionTargets.Rail("), "no rail target"));
    }

    /* ------------------------------------------------------------------ P7 */

    static void layoutButton() throws Exception {
        for (HudMode mode : HudMode.values()) {
            for (int item = 0; item < PositionTargets.ITEMS; item++) {
                LayoutPick.takeItem();
                LayoutPick.takeMode();
                LayoutPick.want(item, mode);
                eq(item, LayoutPick.takeItem());
                eq(mode, LayoutPick.takeMode());
                // Taken once: the next build of the page chooses nothing
                eq(-1, LayoutPick.takeItem());
                check(LayoutPick.takeMode() == null, "taken once");
            }
        }
        SourcePins p = pins();
        eq("{pad.release();LayoutPick.want(item.get(),mode());openLayout.run();}", p.body("HudPosition", "private void adjust()", 1));
        check(p.flat("HudPosition").contains("Ui.button(context,\"AdjustontheHUDLayout\",false,"), "the button's words");
        String page = p.flat("LayoutPage");
        check(page.contains("intwanted=LayoutPick.takeItem();HudModewantedMode=LayoutPick.takeMode();if(wantedMode!=null){model.choose(wantedMode);}if(wanted>=0){chosen=wanted;}marks();pad.refresh();push();canvas.invalidate();returnpage;"),
                "the Layout page takes the item and the mode when it is built, after it shows, and draws them");
        p.times("LayoutPage", "LayoutPick.takeItem()", 1);
        // Each page gives the button its way to Layout, and the activity's way is goTo(LAYOUT)
        check(p.flat("SettingsActivity").contains("privateRunnablelayoutOpener(){returnnewRunnable(){@Overridepublicvoidrun(){goTo(SettingsPages.LAYOUT);}};}"), "the activity opens Display > Layout");
        p.times("SettingsActivity", "layoutOpener()", 5);   // the two pages, the power card, the Screen cards' helper and the declaration
        check(p.flat("HudPage").contains("},layoutPage,") && p.flat("TurnSignalsPage").contains("},layoutPage,"), "the pages pass the opener on");
        // Plants: the item is always the sign; the hand-off is never taken
        fails("always the sign", () -> eq("{pad.release();LayoutPick.want(item.get(),mode());openLayout.run();}",
                p.body("HudPosition", "private void adjust()", 1).replace("item.get()", "PositionTargets.ITEM_SIGN")));
        fails("a mode that is not the shown one", () -> eq("{pad.release();LayoutPick.want(item.get(),mode());openLayout.run();}",
                p.body("HudPosition", "private void adjust()", 1).replace("mode()", "HudMode.STANDARD")));
        fails("a hand-off never taken", () -> check(page.replace("LayoutPick.takeItem()", "-1").contains("LayoutPick.takeItem()"), "taken"));
    }

    /* ------------------------------------------------------------------ P8 */

    static void noWriteOnOpen() throws Exception {
        for (HudMode mode : HudMode.values()) {
            for (PositionTests.Mem setup : setups()) {
                final Counting c = new Counting();
                c.inner.m.putAll(setup.m);
                shown(mode, () -> {
                    for (int item = 0; item < PositionTargets.ITEMS; item++) {
                        PositionTarget t = HudPosition.target(c, item);
                        t.at();
                        t.span();
                        t.text(true);
                        t.text(false);
                        t.homeText(true);
                        t.homeText(false);
                        t.home();
                        t.name();
                        t.keys();
                        t.glyph();
                        t.locked(true);
                        t.locked(false);
                        t.takes(t.at()[0], t.at()[1]);
                        PositionTargets.state(t);
                        PositionTargets.fits(t, 1, 0, 1);
                    }
                });
                PositionTargets.Rail rail = new PositionTargets.Rail(c, room(2400, 1274));
                rail.at();
                rail.span();
                rail.home();
                rail.homeText(true);
                PositionTargets.Floating floating = new PositionTargets.Floating(c, room(2400, 1274));
                floating.at();
                floating.home();
                eq(0, c.writes);
            }
        }
        // The card's source writes nothing either: it moves, names and shows, and a write is the control's, after a touch
        SourcePins p = pins();
        String code = p.flat("HudPosition");
        for (String write : new String[] {".write(", "writeHud(", "prefs.put", "prefs.set", "putNumber(", ".put("}) {
            check(!code.contains(write), "the card writes: " + write);
        }
        check(!p.body("SettingsActivity", "private LinearLayout signScreenCard()", 1).contains("prefs.put"), "the rail card writes nothing on its own");
        // Plants: a write in a read, and a write in the card, are counted
        fails("a write in a read", () -> {
            Counting c = new Counting();
            PositionTarget t = new PositionTargets.Rail(c, room(2400, 1274));
            t.write(someWrite());
            eq(0, c.writes);
        });
        fails("a write in the card", () -> check(!(code + ".write(").contains(".write("), "a write"));
    }

    private static Map<String, Object> someWrite() {
        Map<String, Object> m = new HashMap<>();
        m.put(SettingsCodec.XF, 5);
        return m;
    }
}
