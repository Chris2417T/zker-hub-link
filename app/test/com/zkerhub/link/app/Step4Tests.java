package com.zkerhub.link.app;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Plain-JVM tests for UI step 4 (S173; case table and attacks in ui-round2-build/reports/refuter-07.md, STEP 4): the HUD nudge bar
 * and the slider detents, bubble and ticks. The rules that hold no view run for real (the pull to a detent, the arrow hold, the
 * readout); the views and the page wiring cannot run on the JVM, so they are pinned by source (SourcePins) and the car checks the
 * rest. Each test names the plant it was written to catch.
 */
public final class Step4Tests {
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
        run("C8 C9 attack 1, 2: a drag is pulled to a detent within the window; only a drag (plant: a detent in the clamp)", Step4Tests::pull);
        run("C9 attack 1: the clamp, the grid step and the - and + path never snap (plants: a detent in the clamp, in - and +)", Step4Tests::noSnapOutsideDrag);
        run("C10 C11: a stored value off a detent shows as stored, and the drag reports through the one gesture entry (plant: X 37 snapped on open)", Step4Tests::openAndUndoPins);
        // C3, C11, C2 and J5 (the nudge bar's hold, Undo entry, dimming and Reset) are PositionTests' now, with the same plants; C1 attack 3 (the readout never wraps) is PositionTests.readoutsSingleLine
        run("J4 C6: guides use the existing linger and the bar ignores the HUD switch (plants: a new guide token, a greyed bar)", Step4Tests::guidesAndOff);
        run("C7: the bubble stays inside the slider at both ends, and the held thumb and bubble sizes come from Theme (plant: bubble unclamped)", Step4Tests::bubble);
        run("C8: ticks and labels: the three sliders carry detents, labels only when there are four or fewer (plant: labels on the sizes)", Step4Tests::ticks);
        run("attack 6: the bubble and tick colours read 3:1 on the card, day and night", Step4Tests::contrast);
        run("rulings: no 5x on - and +, no Sign/List size sliders, SliderGesture untouched in its rules", Step4Tests::scope);
        run("round 2 fix 1: only a slider with a bubble turns off clipping, and only up to its card (plants: a bare slider unclipping, a walk past the card)", Step4Tests::clipWalk);
        run("round 2 fix 3: no bubble is drawn when the format gives no text (plant: an empty bubble drawn)", Step4Tests::emptyBubble);
        run("round 2 fix 2: a finger-up, cancel or leaving the page ends the hold, and the repeat waits HOLD_DELAY (plants: no core.release, HOLD_DELAY swapped for HOLD_REPEAT)", Step4Tests::holdEnds);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " step 4 cases failed: " + failures);
        }
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   step4 " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL step4 " + name + ": " + t);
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

    private static SourcePins pins() {
        return new SourcePins(probeDir);
    }

    private static long[] longs(int... v) {
        return Widgets.longs(v);
    }

    /* ------------------------------------------------------------------ detents */

    static void pull() {
        long[] across = longs(0, 35, 65, 95);
        eq(0L, Slider.pull(0, across, 0, 100));
        eq(0L, Slider.pull(2, across, 0, 100));
        eq(3L, Slider.pull(3, across, 0, 100));
        eq(35L, Slider.pull(33, across, 0, 100));
        eq(35L, Slider.pull(37, across, 0, 100));
        eq(32L, Slider.pull(32, across, 0, 100));
        eq(38L, Slider.pull(38, across, 0, 100));
        eq(65L, Slider.pull(63, across, 0, 100));
        eq(95L, Slider.pull(97, across, 0, 100));
        eq(98L, Slider.pull(98, across, 0, 100));
        eq(100L, Slider.pull(100, across, 0, 100));
        long[] down = longs(45);
        eq(45L, Slider.pull(43, down, 0, 100));
        eq(45L, Slider.pull(47, down, 0, 100));
        eq(48L, Slider.pull(48, down, 0, 100));
        // The size: ten detents 10 apart on a range of 90, the window is 1.8, so 9, 10 and 11 land on 10 and 12 does not (attack 2)
        long[] size = longs(Theme.HUD_SIZE_PRESETS);
        eq(10L, Slider.pull(9, size, 10, 100));
        eq(10L, Slider.pull(11, size, 10, 100));
        eq(12L, Slider.pull(12, size, 10, 100));
        eq(20L, Slider.pull(19, size, 10, 100));
        eq(100L, Slider.pull(99, size, 10, 100));
        // No detents: the value comes back as it is
        eq(37L, Slider.pull(37, null, 0, 100));
        // The nearest wins when two windows meet
        eq(4L, Slider.pull(5, new long[] {4, 7}, 0, 100));
        eq(7L, Slider.pull(6, new long[] {4, 7}, 0, 100));
    }

    static void noSnapOutsideDrag() throws Exception {
        // Behaviour: the clamp and the grid step are the plain ones, so - and + walk through every value next to a detent
        eq(37, HudLayout.clampX(37));
        eq(36, HudLayout.clampX(36));
        eq(46, HudLayout.clampY(46));
        eq(11, HudLayout.clampSize(11));
        eq(19, HudLayout.clampSize(19));
        eq(36, HudLayout.stepX(35, 1));
        eq(34, HudLayout.stepX(35, -1));
        eq(37, HudLayout.stepX(36, 1));
        eq(44, HudLayout.stepY(45, -1));
        long now = 10;
        long next = SliderGesture.nudge(now, 1, 10, 100, 1);
        eq(11L, next);
        eq(12L, SliderGesture.nudge(next, 1, 10, 100, 1));
        eq(37L, SliderGesture.nudge(36, 1, 0, 100, 1));
        // Source: the pull is called from the drag in Slider and from nowhere else (no clamp, no step, no button, no page)
        SourcePins p = pins();
        for (String cls : new String[] {"HudLayout", "SliderGesture", "Widgets", "HudPage", "PositionHold", "PositionTargets", "LayoutPage", "AppPrefs"}) {
            p.times(cls, "pull(", 0);
        }
        // The one new drag that takes the pull is the position control's own slider, with its one centre detent (fine-position O9)
        p.times("PositionPad", "Slider.pull(", 1);
        p.times("Slider", "pull(", 2);   // its declaration and the one call
        p.times("Slider", "longv=pull(value,stops,Slider.this.min,Slider.this.max);", 1);
        p.timesAll("Slider.pull(", 1);
        // The stored value never goes through Slider.set or the gesture's snap to a detent either: Widgets passes the stops on and no more
        p.times("Widgets", "track.marks(sp.stops,sp.format);", 1);
    }

    static void openAndUndoPins() throws Exception {
        SourcePins p = pins();
        // Showing a stored value only snaps it to the step grid (a stored 37 is on it), never to a detent
        eq(37L, SliderGesture.snap(37, 0, 100, 1));
        p.same("Slider", "void show(long value)", "{if(gesture.dragging()){return;}gesture.set(value);invalidate();}");
        // The page stores only from apply(), which a control calls; opening the page calls neither
        p.times("HudPage", "prefs.setHud(", 1);
        p.same("HudPage", "private void apply()", "{hx=HudLayout.clampX(hx);hy=HudLayout.clampY(hy);hs=HudLayout.clampSize(hs);prefs.setHud(hx,hy,hs);"
                + "widgets.refreshAll();placeInfo();if(preview.isOpen()){placePreview();}}");
        // A drag: the first value of a touch is always sent (it follows begin(), so the one Undo entry of S111 is kept even when it is pulled
        // to the value the thumb started on), and a pulled drag says nothing new until it leaves the detent
        p.same("Slider", "public void set(long value)", 2, "{longv=pull(value,stops,Slider.this.min,Slider.this.max);if(v!=value){gesture.set(v);}"
                + "if(!sent||v!=last){sent=true;last=v;listener.set(v);}invalidate();}");
        p.same("Slider", "public void begin()", 2, "{listener.begin();}");
    }

    static void guidesAndOff() throws Exception {
        // J4, HF1: no linger and no time token for the guides
        for (Field f : Theme.class.getDeclaredFields()) {
            check(!(f.getName().contains("GUIDE") && f.getName().endsWith("_MS")), "Theme has a guide time " + f.getName());
        }
        pins().times("HudPage", "Anim.after(", 0);
        pins().times("HudPage", "new HudBorder()", 1);
        // C6: with the HUD off the control stays usable at its normal look: nothing in the page or the pad reads the switch
        SourcePins p = pins();
        p.times("HudPage", "hudOn", 3);   // the switch's own row, and Display > HUD's "On the HUD now" line (the sign and the power bar): the position control and the place rows read none of it
        p.times("PositionPad", "hudOn", 0);
        p.times("HudPage", "setEnabled(", 0);
        p.times("HudPage", "setAlpha(", 0);
    }

    /* ------------------------------------------------------------------ bubble, ticks, colours */

    static void bubble() throws Exception {
        // At both ends the bubble is held inside the slider's width (so inside the card); in the middle it is centred on the thumb
        eq(0f, Slider.bubbleLeft(22f, 72f, 600f));
        eq(600f - 72f, Slider.bubbleLeft(600f - 22f, 72f, 600f));
        eq(300f - 36f, Slider.bubbleLeft(300f, 72f, 600f));
        eq(0f, Slider.bubbleLeft(0f, 120f, 600f));
        eq(480f, Slider.bubbleLeft(600f, 120f, 600f));
        check(Slider.bubbleLeft(22f, 72f, 600f) >= 0 && Slider.bubbleLeft(578f, 72f, 600f) + 72f <= 600f, "inside at both ends");
        eq(52, Theme.SLIDER_THUMB_HELD_DP);
        check(Theme.SLIDER_THUMB_HELD_DP > Theme.SLIDER_THUMB_DP, "the held thumb is larger");
        eq(72, Theme.SLIDER_BUBBLE_W_DP);
        eq(44, Theme.SLIDER_BUBBLE_H_DP);
        eq(150L, Theme.BUBBLE_HIDE_MS);
        eq(150L, Theme.Timing.BUBBLE_HIDE.ms);
        // The bubble hides after the lift through a named timing, never a raw delay
        SourcePins p = pins();
        p.times("Slider", "Anim.after(Theme.Timing.BUBBLE_HIDE,linger);", 1);
        p.times("Slider", "Anim.cancel(linger);", 2);
        p.times("Slider", "bubbleLeft(at,bw,w)", 1);
    }

    static void ticks() throws Exception {
        check(Slider.labelled(1) && Slider.labelled(4), "labels for one to four detents");
        check(!Slider.labelled(5) && !Slider.labelled(10) && !Slider.labelled(0), "no labels for five or more, or none");
        eq(10, Theme.HUD_SIZE_PRESETS.length);
        check(!Slider.labelled(Theme.HUD_SIZE_PRESETS.length), "the size's ten ticks are not");
        // The three sliders of the HUD page carry them, and no other page does (Sign and List size have no slider yet: S115, S116)
        SourcePins p = pins();
        // Across and Down have no detents or tick labels (ui-audit Q7, SS8 B6): only the size's presets are ticks
        p.times("HudPage", "Widgets.longs(0, 35, 65, 95)", 0);
        p.times("HudPage", "Widgets.longs(45)", 0);
        p.times("HudPage", "Widgets.longs(Theme.HUD_SIZE_PRESETS)", 1);
        // The Across and Down detent constants and the X/Y readout are gone (SS10, SS11)
        p.times("Theme", "HUD_X_DETENTS", 0);
        p.times("Theme", "HUD_Y_DETENTS", 0);
        p.timesAll("Theme.HUD_X_DETENTS", 0);
        p.timesAll("Theme.HUD_Y_DETENTS", 0);
        // The preset row and the Fine size slider are gone
        p.times("HudPage", "\"Fine size\"", 0);
        p.times("HudPage", "\"Fine position\"", 0);
        p.times("HudPage", "HUD_SIZE_PRESETS.length", 0);
        // One tick per detent, in the page's muted colour; a label when few
        // the ticks, and the default mark of U23
        p.times("Slider", "paint.setColor(Theme.pageMuted);", 1);
        p.times("Slider", "paint.setColor(Theme.sliderDefault);", 1);
        p.times("Slider", "text.setColor(Theme.pageMuted);", 1);
        p.times("Slider", "if(names&&drawn[i]){c.drawText(String.valueOf(stops[i]),centre[i],bottom-text.ascent(),text);}", 1);
    }

    private static double luminance(int c) {
        double[] v = new double[3];
        for (int i = 0; i < 3; i++) {
            double s = ((c >> (16 - 8 * i)) & 0xff) / 255.0;
            v[i] = s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }

    private static double ratio(int a, int b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    static void contrast() {
        for (boolean night : new boolean[] {false, true}) {
            Theme.apply(night);
            String mode = night ? "night" : "day";
            double bubble = ratio(Theme.pageInk, Theme.pageBg);
            double tick = ratio(Theme.pageMuted, Theme.surface);
            double bubbleOnCard = ratio(Theme.pageInk, Theme.surface);
            double thumb = ratio(Theme.accent, Theme.surface);
            check(bubble >= 3, mode + " bubble text on the bubble " + bubble);
            check(bubbleOnCard >= 3, mode + " bubble against the card " + bubbleOnCard);
            check(tick >= 3, mode + " tick and label on the card " + tick);
            check(thumb >= 3, mode + " thumb ring on the card " + thumb);
            System.out.println(String.format("     step4 %s: bubble %.2f, bubble on card %.2f, tick %.2f, thumb ring %.2f", mode, bubble, bubbleOnCard, tick, thumb));
        }
        Theme.apply(false);
    }

    static void scope() throws Exception {
        SourcePins p = pins();
        // The slider's - and + keep today's step and repeat: no 5x and no nudge rules there
        p.times("Widgets", "HOLD_ACCEL", 0);
        p.times("Widgets", "PositionHold", 0);
        p.times("SliderGesture", "HOLD_ACCEL", 0);
        // No size slider for Sign or List (S115, S116): the HUD page's three sliders are the only ones with detents
        p.times("SettingsActivity", "Slider(", 0);
        p.times("SettingsActivity", "HUD_X_DETENTS", 0);
        // The size slider's apply is still the page's one prefs.setHud; the sign's place goes through the position control's writes
        p.times("HudPage", "prefs.setHud(", 1);
        p.times("HudPage", "HudLayout.stepX(", 0);
    }

    static void clipWalk() throws Exception {
        Widgets.Format none = v -> "";
        Widgets.Format text = v -> v + " km/h";
        check(!Slider.bubbled(null, 0), "no format, no bubble");
        check(!Slider.bubbled(none, 0), "an empty format, no bubble");
        check(Slider.bubbled(text, 0), "a format with text shows a bubble");
        eq(0, Slider.unclipLevels(false));
        eq(2, Slider.unclipLevels(true));
        SourcePins p = pins();
        // The walk asks the pure rules, stops at the card and at the scroll view, and the draw and the walk share one test of "has a bubble"
        p.times("Slider", "level<unclipLevels(bubbled(format,min))&&pinstanceofViewGroup", 1);
        p.times("Slider", "setClipChildren(false)", 1);
        p.times("Slider", "bubbled(format,min)", 2);
        p.times("Slider", "for(ViewParentp=getParent();", 0);
    }

    static void emptyBubble() throws Exception {
        pins().times("Slider", "if(down&&bubbled(format,min)){bubble(c,at,mid,w);}", 1);
        pins().times("Slider", "format!=null", 1);
    }

    static void holdEnds() throws Exception {
        SourcePins p = pins();
        // The one end of a hold: the timers stop and the core ends the Undo entry; the pad is a Hold of the page's widgets, so a page change or sleep ends it too
        p.same("PositionPad", "void release()", "{Anim.cancel(begin);every.stop();core.release();across.cancel();down.cancel();source.get().commit();for(Arrowa:arrows){a.up();}press.reset();}");
        p.times("PositionPad", "if(event==PositionPress.UP||event==PositionPress.CANCEL){release();refresh();}", 1);
        p.times("PositionPad", "if(!core.tick(Anim.now())){release();}", 1);
        p.times("PositionPad", "widgets.track(newHold(){@Overridepublicvoiddone(booleanshow){release();}},false);", 1);
        check(p.body("HudPage", "void hide()", 1).equals("{stop();}"), "hide ends the hold");
        check(p.body("HudPage", "void stop()", 1).contains("pad.release();"), "stop ends the hold");
        // The first repeat waits HOLD_DELAY (400 ms), then the repeat is HOLD_REPEAT
        p.times("PositionPad", "Anim.after(Theme.Timing.HOLD_DELAY,begin);", 1);
        p.times("PositionPad", "newAnim.Every(Theme.Timing.HOLD_REPEAT,", 1);
        eq(400L, Theme.Timing.HOLD_DELAY.ms);
        eq(100L, Theme.Timing.HOLD_REPEAT.ms);
    }
}
