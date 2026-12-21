package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.View;
import java.util.List;

/**
 * The HUD sign (DECISIONS S53, S54). Pure black behind it, which the HUD shows as see-through. It draws only when the sign
 * would look different, or its place changes, so an idle HUD costs no frames (S53 H15). In the adjust page's preview the
 * window covers the whole display; the window is also the whole display when the HUD look has a screen edge (B-4), which is
 * drawn first. The Layout canvas alone adds the car's own graphics for the mode being edited (S157, S157a).
 */
final class HudView extends View {
    private final SignRenderer renderer = new SignRenderer(SignRenderer.Look.HUD);
    private final EdgePainter edge = new EdgePainter();
    private final CameraBadgeDraw camBadge = new CameraBadgeDraw();
    private CameraState camera = CameraState.NONE;
    private SignState sign = new RailState().sign();
    private SignState signBase = sign;
    private float boxPx;
    /** The sign's normal diameter; the box is bigger, to leave room for Larger sign, Shake and the glow. */
    private float signPx;
    private float boxLeft;
    private float boxTop;
    /** The visible area: left, top, width, height. The edge is drawn inside it (S100); the border lines mark it while adjusted (S103). */
    private int[] area = HudLayout.fullArea();
    private boolean guides;
    /** Whether the yellow visible-area border draws a full box (true) or corner brackets only (false, default). */
    private boolean guideFull;
    /** Whether the corner readouts are drawn with the border lines; the Layout page shows them in a line of its own instead (L2). */
    private boolean guideReadouts = true;
    /** The four inset values as stored (left, top, right, bottom), which the labels show; the area may be smaller (S117b). */
    private int[] stored = new int[4];
    private boolean signOn = true;
    /** Smooth fade-in / fade-out controllers for the speed limit sign and power bar on the live HUD. */
    private final HudFade signFade = new HudFade(true, Theme.SIGN_FADE_IN_MS);
    private final HudFade powerFade = new HudFade(false);
    private boolean powerWanted;
    private boolean powerFaded;
    /** The Layout canvas draws the car's own HUD items for this mode faintly under the sign (S129, S157a); null on the real HUD and the preview. */
    private HudMode carMode;
    private int cruiseCount;
    private final Paint car = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final HudBoxes.Measure measure = new HudBoxes.Measure() {
        @Override
        public float width(String text) {
            return car.measureText(text);
        }
    };
    /** The size of the labels in the car's boxes, set by the canvas so the scaled text is never under the least dp (L1). */
    private float labelPx = Theme.HUD_GUIDE_TEXT_PX;
    /** The live gear letter in the car's gear box (L1). */
    private String gearLetter = Theme.HUD_GEAR_UNKNOWN;
    /** The turn-signal arrows (hud-signals D3): where they are and which are lit; the view redraws only when that changes. */
    private final HudArrowDraw draw = new HudArrowDraw();
    /** The looks (hud-edge-glow D4a): the spec, the scene made from it and the boxes, the painter that made its gradients once, and the frame loop that runs only while a sweep or a march moves. */
    private final SignalPainter painter = new SignalPainter();
    private boolean sigFrozen;
    private final Anim.Frames sigFrames = new Anim.Frames(new Runnable() {
        @Override
        public void run() {
            signalFrame();
        }
    });
    /** The power bar (power-bar D3): whether it shows, and its box (left, top, width, height) in display pixels. */
    private final PowerBarDraw power = new PowerBarDraw();
    /** A solid, thin or smooth bar glides to each new reading on display frames while the view is up, and redraws only its own box (power-bar D6a). */
    private final PowerGlide powerGlide = PowerBarDraw.glide(new Runnable() {
        @Override
        public void run() {
            powerFrame();
        }
    });
    private PowerBar.Look powerLook;
    private boolean powerShow;
    /** True while the bar glides, is shown and is not a preview: the only time its frame loop may run. */
    private boolean powerUp;
    /** The growth glow's strength a preview tile shows (M9); 0 for the real window, whose strength is the glide's. */
    private double previewRise;
    private int[] powerBox = new int[4];
    /** The blind-spot orange edge glow/bar (hud-bsm): independent left/right state (calm pulse or fast blink) and shader painter; shares {@link #sigFrames} so HudView keeps one frame loop. */
    private final HudBsm.State bsmState = new HudBsm.State();
    private final HudBsmPainter bsmPainter = new HudBsmPainter();
    private HudBsm.Config bsmCfg = HudBsm.Config.DEFAULT;
    private boolean bsmFrozen;
    /** The sprint meter (builder-34 S3): whether it shows, its box (left, top, width, height) in display pixels and what it draws. It is drawn before the sign, so the sign and its warning are always over it. */
    private boolean sprintShow;
    private int[] sprintBox = new int[4];
    private SprintHud.Picture sprintPic;
    private List<PowerMeter.Op> sprintOps;
    private String sprintKey = "";
    private final Paint sprintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path sprintPath = new Path();
    private final android.graphics.drawable.Drawable carIcon;
    /** How many times the meter was drawn (a test of the frame cost reads it). */
    private int sprintDraws;
    private final String[] guideLabels = new String[4];
    private float[] guideY = new float[4];
    /** The eight drawn labels, made when the area was set: indexes 0 to 3 left-aligned, 4 to 7 right-aligned (S132a). */
    private final String[] guideText = new String[8];
    private final float[] guideTextX = new float[8];
    private final float[] guideTextY = new float[8];
    private final Paint guide = new Paint(Paint.ANTI_ALIAS_FLAG);

    HudView(Context context) {
        super(context);
        guide.setColor(Theme.hudGuide);
        guide.setTextSize(Theme.HUD_GUIDE_TEXT_PX);
        guide.setTypeface(Typeface.DEFAULT_BOLD);
        int carId = context.getResources().getIdentifier(Theme.HUD_CAR_ICON_RES, "drawable", context.getPackageName());
        carIcon = carId != 0 ? context.getDrawable(carId) : null;
        setArea(area, stored, false);
    }

    /** Shows or hides the turn-signal pair and takes the two boxes (left, top, width, height); redraws only when they changed. */
    void arrows(boolean show, int[] left, int[] right) {
        if (draw.set(show, left, right)) {
            painter.set(draw.scene());
            frames();
            invalidate();
        }
    }

    /** Takes the look settings; the scene and its gradients are made again only when something a drawing reads changed. */
    void looks(SignalSpec next) {
        if (draw.looks(next)) {
            painter.set(draw.scene());
            frames();
            invalidate();
        }
    }

    /** The Layout page and the previews show a fixed frame of a sweep or a march and run no frames (D4a). */
    void signalFrozen(boolean frozen) {
        if (sigFrozen != frozen) {
            sigFrozen = frozen;
            frames();
            invalidate();
        }
    }

    /** The frame loop runs only while a signal look moves, BSM is active/fading, or sign/power fade is animating. */
    private void frames() {
        long now = Anim.now();
        // A fade that ended since the last frame must still reach its end on the screen: the loop may stop right here (HF3)
        if (sign != signBase || powerFaded) {
            applyFades(now);
        }
        boolean sig = !sigFrozen && draw.frames(now);
        boolean bsm = !bsmFrozen && bsmCfg.on && bsmState.active(now);
        boolean fade = signFade.active(now) || powerFade.active(now);
        if (sig || bsm || fade) {
            sigFrames.start();
        } else {
            sigFrames.stop();
        }
    }

    private void signalFrame() {
        long now = Anim.now();
        boolean sig = !sigFrozen && draw.frames(now);
        boolean bsm = !bsmFrozen && bsmCfg.on && bsmState.active(now);
        boolean fade = signFade.active(now) || powerFade.active(now);
        applyFades(now);
        if (!sig && !bsm && !fade) {
            sigFrames.stop();
        }
        if (fade) {
            invalidate();
            return;
        }
        int[] b = draw.bounds();
        if (b != null) {
            invalidate(b[0], b[1], b[2], b[3]);
        }
        if (bsm) {
            int[] bb = bsmPainter.bounds(area, bsmState, bsmCfg, now);
            if (bb != null) {
                invalidate(bb[0], bb[1], bb[2], bb[3]);
            }
        }
    }

    /** {@code s} at {@code level} of its own strength; everything else, the double blink's half and the rolling number too, as it is. */
    private static SignState faded(SignState s, float level) {
        return level >= 1f ? s : new SignState(s.text, s.warn, s.pulse, s.mismatch, s.isDefault, s.caution, s.look, s.edited, s.grow, s.opacity, s.fade * level, s.roll, s.pair);
    }

    /** Applies the current fade-in / fade-out alpha to the speed limit sign and power bar, and asks for the redraw that shows it: a late frame after the end of a fade draws the end (HF3). */
    private void applyFades(long now) {
        SignState before = sign;
        sign = faded(signBase, signFade.value(now));
        if (!sign.sameLook(before) || powerFaded) {
            invalidate();
        }
        float pa = powerFade.value(now);
        powerShow = powerWanted || pa > 0f;
        if (powerLook != null) {
            if (pa < 1f) {
                powerFaded = true;
                power.place(powerLook.visHud, Math.max(0, Math.round(powerLook.opHud * pa)), powerLook.hudLook);
                power.set(powerLook, powerLook.hudVertical(), powerBox[2], powerBox[3], powerGlide.accel(), powerGlide.regen());
            } else if (powerFaded) {
                powerFaded = false;
                power.place(powerLook.visHud, powerLook.opHud, powerLook.hudLook);
                power.set(powerLook, powerLook.hudVertical(), powerBox[2], powerBox[3], powerGlide.accel(), powerGlide.regen());
            }
        }
    }

    /** The window went or the feed stopped: no frame loop, nothing remembered as lit (turn signals and blind-spot glow). */
    void signalStop() {
        sigFrames.stop();
        draw.clear();
        bsmState.clear();
    }

    /** Configures the HUD blind-spot edge glow/bar; redraws only if something changed. */
    void bsmConfig(HudBsm.Config cfg) {
        HudBsm.Config next = cfg == null ? HudBsm.Config.DEFAULT : cfg;
        if (bsmCfg.same(next)) {
            return;
        }
        bsmCfg = next;
        if (!bsmCfg.on) {
            bsmState.clear();
        }
        frames();
        invalidate();
    }

    /** Sets left and right blind-spot alert states ({@link HudBsm#OFF}, {@link HudBsm#LIT}, {@link HudBsm#BLINK}); redraws only on change. */
    void bsm(int left, int right) {
        int l = bsmCfg.on ? left : HudBsm.OFF;
        int r = bsmCfg.on ? right : HudBsm.OFF;
        if (bsmState.set(l, r, Anim.now())) {
            frames();
            invalidate();
        }
    }

    /** Freezes blind-spot animation for still previews. */
    void bsmFrozen(boolean frozen) {
        if (bsmFrozen != frozen) {
            bsmFrozen = frozen;
            frames();
            invalidate();
        }
    }

    /** Stops the blind-spot glow and clears both sides. */
    void bsmStop() {
        bsmState.clear();
        frames();
    }

    /**
     * Shows or hides the power bar and takes its look, its box and its newest two shares; redraws only when something changed. A solid, thin or smooth
     * bar or the analog meter glides to them when {@code glides} (the window is up and is not a preview); a stepped segmented bar, a preview and a window that is not up show them
     * at once.
     */
    void power(boolean show, PowerBar.Look look, int[] box, double accel, double regen, boolean glides) {
        powerGlide.show(look == null ? PowerBar.SHOW_BOTH : look.show);
        boolean moved = show != powerWanted || !java.util.Arrays.equals(powerBox, box);
        long now = Anim.now();
        if (show != powerWanted) {
            powerWanted = show;
            powerFade.set(show, now, glides && !sigFrozen && carMode == null);
            frames();
        }
        float pa = powerFade.value(now);
        powerShow = powerWanted || pa > 0f;
        if (show || powerLook == null) {
            powerBox = box.clone();
            powerLook = look;
        }
        boolean edgeLook = look != null && look.hudEdge();
        boolean meter = look != null && look.hudMeter();
        powerUp = show && glides && look != null && (edgeLook ? PowerBar.edgeGlides(look) : PowerBar.glides(meter, look.style, look.fill, look.hudVertical() ? box[2] : box[3]));
        powerGlide.oneSide(meter);
        powerGlide.peakOn(meter && look.peak);
        powerGlide.riseOn(PowerBar.riseWanted(meter, look));
        if (!show) {
            powerGlide.stop();
        } else if (powerUp) {
            powerGlide.to(accel, regen);
        } else {
            powerGlide.snap(accel, regen);
        }
        // The HUD draws the meter with the night tokens only (M8c)
        power.meter(meter, true, powerGlide.peak());
        power.rise(glides ? powerGlide.rise() : previewRise);
        power.edge(edgeLook ? area : null, edgeLook ? box : null);
        power.place(look == null ? 0 : look.visHud, look == null ? Theme.ITEM_OPACITY_DEFAULT : look.opHud, look == null ? 0 : look.hudLook);
        if (pa < 1f && look != null) {
            powerFaded = true;
            power.place(look.visHud, Math.max(0, Math.round(look.opHud * pa)), look.hudLook);
        } else {
            powerFaded = false;
        }
        boolean looks = look != null && power.set(look, look.hudVertical(), box[2], box[3], powerGlide.accel(), powerGlide.regen());
        if (moved || looks) {
            invalidate();
        }
    }

    /** Sets the growth glow a preview shows in its next {@link #power}: the Power bar page's tile, or 0. */
    void showRise(double strength) {
        previewRise = strength;
    }

    /** One display frame of the bar's glide: only the bar's box is redrawn; a view that is no longer up or a bar that is hidden asks for no more. */
    private void powerFrame() {
        if (!powerUp || !powerShow || powerLook == null) {
            powerGlide.stop();
            return;
        }
        powerGlide.frame();
        power.meter(powerLook.hudMeter(), true, powerGlide.peak());
        power.rise(powerGlide.rise());
        power.edge(powerLook.hudEdge() ? area : null, powerLook.hudEdge() ? powerBox : null);
        if (power.set(powerLook, powerLook.hudVertical(), powerBox[2], powerBox[3], powerGlide.accel(), powerGlide.regen())) {
            invalidateBand();
        }
    }

    /** Redraws only the bar's box, or each band's own zone for an edge look, never the whole display (D4 E12). */
    private void invalidateBand() {
        if (powerLook.hudEdge()) {
            for (float[] z : PowerEdge.zones(powerLook, area, powerLook.edgeIn)) {
                invalidate((int) Math.floor(z[0]), (int) Math.floor(z[1]), (int) Math.ceil(z[2]), (int) Math.ceil(z[3]));
            }
            return;
        }
        invalidate(powerBox[0], powerBox[1], powerBox[0] + powerBox[2], powerBox[1] + powerBox[3]);
    }

    /** The feed or the window ended: the bar is 0 at once, no frame loop, and the next value is taken as it is. */
    void powerStop() {
        powerUp = false;
        powerGlide.stop();
    }

    /** Snaps any in-flight HUD fade on window teardown so no frame loop stays alive. */
    void fadeStop() {
        signFade.snap(signOn);
        powerFade.snap(powerWanted);
        powerShow = powerWanted;
    }

    /**
     * Shows or hides the sprint meter and takes its box and picture; redraws only its own box (the old one and the new one), never the whole display, and only when something changed.
     */
    void sprint(boolean show, int[] box, SprintHud.Picture pic) {
        boolean on = show && pic != null && box != null && box[2] > 0 && box[3] > 0;
        String key = on ? pic.key() + box[2] + Theme.SPRINT_KEY_SEP + box[3] : "";
        if (on == sprintShow && key.equals(sprintKey) && (!on || java.util.Arrays.equals(sprintBox, box))) {
            return;
        }
        int[] was = sprintBox;
        boolean wasShown = sprintShow;
        boolean remake = on && !key.equals(sprintKey);
        sprintShow = on;
        sprintKey = key;
        if (box != null) {
            sprintBox = box.clone();
        }
        sprintPic = on ? pic : null;
        if (remake) {
            sprintOps = SprintHud.ops(pic, box[2], box[3]);
        }
        if (wasShown) {
            invalidate(was[0], was[1], was[0] + was[2], was[1] + was[3]);
        }
        if (on) {
            invalidate(sprintBox[0], sprintBox[1], sprintBox[0] + sprintBox[2], sprintBox[1] + sprintBox[3]);
        }
    }

    /** How many times the sprint meter was drawn. */
    int sprintDraws() {
        return sprintDraws;
    }

    /** The meter and its centre figure in their box: the board's ops, then the clock in the bundled digit face (or the system bold). */
    private void drawSprint(Canvas c) {
        sprintDraws++;
        int w = sprintBox[2];
        int h = sprintBox[3];
        c.save();
        c.translate(sprintBox[0], sprintBox[1]);
        SweepDraw.replay(c, sprintOps, sprintPaint, sprintPath, null);
        Typeface digits = SprintFont.face();
        double size = SprintHud.figureSize(sprintPic.sizing, w, h);
        sprintPaint.setStyle(Paint.Style.FILL);
        sprintPaint.setTypeface(digits != null ? digits : Typeface.DEFAULT_BOLD);
        sprintPaint.setTextAlign(Paint.Align.LEFT);
        sprintPaint.setTextSize((float) size);
        float base = digits != null ? SprintHud.digitBase(w, h) : SprintHud.centre(w, h)[1] - (sprintPaint.ascent() + sprintPaint.descent()) / 2;
        for (SprintFigure.Part part : SprintHud.parts(sprintPic, w, h, base)) {
            sprintPaint.setColor(part.alphaPct == Theme.PERCENT ? SprintHud.toneColour(sprintPic.tone) : SprintHud.withAlpha(Theme.sprintHudInk, part.alphaPct));
            sprintPaint.setTextSize((float) part.sizeDp);
            c.drawText(part.text, part.x, part.baseline, sprintPaint);
        }
        c.restore();
    }

    /** Which arrows are lit now; redraws only when that changed. */
    void signals(boolean left, boolean right) {
        if (draw.lit(left, right, Anim.now())) {
            frames();
            invalidate();
        }
    }

    /**
     * Takes the visible area, the four stored insets the labels show, and whether the four border lines are shown; redraws only
     * when something changed.
     */
    void setArea(int[] next, int[] insets, boolean lines) {
        if (java.util.Arrays.equals(area, next) && java.util.Arrays.equals(stored, insets) && guides == lines && guideLabels[0] != null) {
            return;
        }
        area = next.clone();
        stored = insets.clone();
        guides = lines;
        guideLabels[0] = HudLayout.guideLabel("L", stored[0], area[0]);
        guideLabels[1] = HudLayout.guideLabel("R", stored[2], Theme.HUD_WIDTH_PX - area[0] - area[2]);
        guideLabels[2] = HudLayout.guideLabel("T", stored[1], area[1]);
        guideLabels[3] = HudLayout.guideLabel("B", stored[3], Theme.HUD_HEIGHT_PX - area[1] - area[3]);
        guideY = HudLayout.guideBaselines(area, Theme.HUD_GUIDE_PX, Theme.HUD_GUIDE_LABEL_GAP_PX, guide.ascent(), guide.descent());
        float edge = Theme.HUD_GUIDE_PX + Theme.HUD_GUIDE_LABEL_GAP_PX;
        HudLayout.guideTexts(guideLabels, HudLayout.guideLeft(area, edge), HudLayout.guideRight(area, edge), guideY, guideText, guideTextX, guideTextY);
        if (!guideReadouts) {
            java.util.Arrays.fill(guideText, "");
        }
        invalidate();
    }

    /** Switches the yellow visible-area border between corners only (false, default) and full yellow box (true). */
    void guideFull(boolean full) {
        if (guideFull != full) {
            guideFull = full;
            invalidate();
        }
    }

    /** Turns the corner readouts of the border lines off or on; the lines themselves are not touched. */
    void guideReadouts(boolean on) {
        if (guideReadouts != on) {
            guideReadouts = on;
            guideLabels[0] = null;
            setArea(area, stored, guides);
            invalidate();
        }
    }

    /** Draws the car's own items for a mode, approximate, faint and never touchable, under the sign (the Layout canvas only); null turns it off. The layer snaps on a change. */
    void carLayer(HudMode mode) {
        if (carMode != mode) {
            carMode = mode;
            invalidate();
        }
    }

    /** The cruise circles under the gear on the Layout canvas (L14): 0 none, 1 cruise, 2 both. */
    void cruiseCircles(int count) {
        if (cruiseCount != count) {
            cruiseCount = count;
            invalidate();
        }
    }

    /** Whether the sign is drawn; a window that stays up only for the border shows no sign (S117b, refuter 150 item 2). */
    void signShown(boolean on) {
        if (signOn != on) {
            signOn = on;
            long now = Anim.now();
            signFade.set(on, now, !sigFrozen && carMode == null);
            applyFades(now);
            frames();
            invalidate();
        }
    }

    /** The window has just come up: the sign it shows fades in from nothing, like one that is switched on (HF3). */
    void signIn() {
        if (signOn) {
            long now = Anim.now();
            signFade.snap(false);
            signFade.set(true, now, true);
            applyFades(now);
            frames();
            invalidate();
        }
    }

    /** The visible-area yellow border inside the area's edges (corners only by default, or full box when enabled), with the insets in pixels just inside each corner (S132a). */
    private void drawGuides(Canvas c) {
        float g = Theme.HUD_GUIDE_PX;
        float l = area[0];
        float t = area[1];
        float r = area[0] + area[2];
        float b = area[1] + area[3];
        guide.setStyle(Paint.Style.FILL);
        if (guideFull) {
            c.drawRect(l, t, l + g, b, guide);
            c.drawRect(r - g, t, r, b, guide);
            c.drawRect(l, t, r, t + g, guide);
            c.drawRect(l, b - g, r, b, guide);
        } else {
            float arm = Math.min(Theme.HUD_GUIDE_CORNER_PX, Math.min(area[2], area[3]) / 2f);
            c.drawRect(l, t, l + arm, t + g, guide);
            c.drawRect(l, t, l + g, t + arm, guide);
            c.drawRect(r - arm, t, r, t + g, guide);
            c.drawRect(r - g, t, r, t + arm, guide);
            c.drawRect(l, b - g, l + arm, b, guide);
            c.drawRect(l, b - arm, l + g, b, guide);
            c.drawRect(r - arm, b - g, r, b, guide);
            c.drawRect(r - g, b - arm, r, b, guide);
        }
        guide.setTextAlign(Paint.Align.LEFT);
        for (int i = 0; i < 4; i++) {
            c.drawText(guideText[i], guideTextX[i], guideTextY[i], guide);
        }
        guide.setTextAlign(Paint.Align.RIGHT);
        for (int i = 4; i < 8; i++) {
            c.drawText(guideText[i], guideTextX[i], guideTextY[i], guide);
        }
    }

    /** Takes a new sign; asks for a redraw only when it would look different. */
    void show(SignState next) {
        // What is on the screen now, not the last sign given: a fade may have ended since the last frame (HF3)
        SignState before = sign;
        signBase = next;
        sign = faded(next, signFade.value(Anim.now()));
        if (!sign.sameLook(before)) {
            invalidate();
        }
    }

    /** Takes the nearest speed camera alert for the HUD; redraws only when the HUD camera drawing changes (S53 H15). */
    void camera(CameraState next) {
        CameraState c = next == null ? CameraState.NONE : next;
        if (camera.sameHud(c)) {
            camera = c;
            return;
        }
        camera = c;
        invalidate();
    }

    /** Styles the sign again, after the glow strength changed. */
    void restyle() {
        renderer.restyle();
        invalidate();
    }

    /** The drawn diameter of the sign in pixels, for the rolling number's gate (sign-roll SR6 2). */
    float signPx() {
        return signPx;
    }

    /** Where the drawn box is inside this view, in pixels. */
    void layoutBox(float left, float top, float size, float diameter) {
        if (left == boxLeft && top == boxTop && size == boxPx && diameter == signPx) {
            return;
        }
        boxLeft = left;
        boxTop = top;
        boxPx = size;
        signPx = diameter;
        invalidate();
    }

    /** Takes the label size and redraws when it changed; the Layout canvas only. */
    void labelText(float px) {
        if (px != labelPx) {
            labelPx = px;
            invalidate();
        }
    }

    /** Takes the live gear's letter for the gear box; true when it changed, so the caller redraws that box only. */
    boolean letter(String letter) {
        if (letter.equals(gearLetter)) {
            return false;
        }
        gearLetter = letter;
        return true;
    }

    /** The car's items for the mode's state; in Standard the items that only show with a route are drawn too, dimmed and named so. */
    private void drawCar(Canvas c) {
        car.setStrokeWidth(Theme.HUD_OUTLINE_PX);
        car.setStrokeCap(Paint.Cap.ROUND);
        car.setColor(Theme.hudMark);
        car.setTextSize(labelPx);
        car.setTextAlign(Paint.Align.CENTER);
        int state = HudCar.state(carMode, HudCar.navigating());
        drawBlock(c, HudCar.bands(state));
        drawCruise(c);
        drawRows(c, Theme.HUD_CAR_ROWS[state], Theme.HUD_CAR_NAMES[state], Theme.HUD_CAR_SHORT[state], 1, state);
        if (state == Theme.HUD_CAR_STANDARD) {
            drawRows(c, Theme.HUD_CAR_ROUTE_ROWS, Theme.HUD_CAR_ROUTE_NAMES, Theme.HUD_CAR_ROUTE_SHORT, Theme.LAYOUT_ROUTE_FADE, -1);
        }
    }

    /** The cruise and lane-centre circles (L14): muted rings in the car's blue, the cruise one with a sample speed; reference only. */
    private void drawCruise(Canvas c) {
        float[][] circles = HudCar.cruiseCircles(carMode, HudCar.navigating(), cruiseCount);
        car.setColor(Theme.hudCruise);
        car.setAlpha(Math.round(Theme.LAYOUT_CAR_ALPHA * Theme.ALPHA_MAX));
        car.setStyle(Paint.Style.STROKE);
        for (float[] k : circles) {
            c.drawCircle(k[0], k[1], k[2], car);
        }
        if (circles.length > 0) {
            car.setStyle(Paint.Style.FILL);
            c.drawText(Theme.HUD_CRUISE_SAMPLE, circles[0][0], circles[0][1] - (car.ascent() + car.descent()) / 2f, car);
        }
        car.setColor(Theme.hudMark);
    }

    /**
     * Option B1: precision corner brackets with a faint slate fill and top-left micro-labels; the car icon box draws our rear-view
     * white 2026 Zeekr 7X directly with no border clutter; the car view draws converging AR lane guides behind the car.
     */
    private void drawRows(Canvas c, int[][] rows, String[] names, String[] shorts, float fade, int state) {
        int lineAlpha = Math.round(Theme.LAYOUT_CAR_ALPHA * fade * Theme.ALPHA_MAX);
        int fillAlpha = Math.round(Theme.LAYOUT_BOX_FILL_ALPHA * fade * Theme.ALPHA_MAX);
        float textH = car.descent() - car.ascent();
        for (int i = 0; i < rows.length; i++) {
            int[] b = rows[i];
            if (state > Theme.HUD_CAR_STANDARD && i == Theme.HUD_CAR_ICON_ROW) {
                drawCarIcon(c, b);
                continue;
            }
            car.setColor(Theme.hudMark);
            car.setAlpha(fillAlpha);
            car.setStyle(Paint.Style.FILL);
            c.drawRect(b[0], b[1], b[0] + b[2], b[1] + b[3], car);
            car.setAlpha(lineAlpha);
            bracketRect(c, b);
            if (state >= 0 && i == Theme.HUD_CAR_GEAR_ROW) {
                drawGear(c, b, names[i], textH, rows, state == Theme.HUD_CAR_STANDARD ? Theme.HUD_CAR_ROUTE_ROWS : null);
            } else if (state > Theme.HUD_CAR_STANDARD && i == Theme.HUD_CAR_VIEW_ROW) {
                drawLanes(c, b, fade);
                car.setAlpha(lineAlpha);
                String name = HudBoxes.pick(names[i], shorts[i], measure, textH, b);
                if (name != null) {
                    car.setStyle(Paint.Style.FILL);
                    car.setTextAlign(Paint.Align.CENTER);
                    c.drawText(name, b[0] + b[2] / 2f, b[1] + b[3] - Theme.LAYOUT_LABEL_GAP_PX - car.descent(), car);
                }
            } else {
                String name = HudBoxes.pick(names[i], shorts[i], measure, textH, b);
                if (name != null) {
                    car.setStyle(Paint.Style.FILL);
                    car.setTextAlign(Paint.Align.LEFT);
                    c.drawText(name, b[0] + Theme.LAYOUT_LABEL_GAP_PX + Theme.LAYOUT_LABEL_GAP_PX, b[1] + Theme.LAYOUT_LABEL_GAP_PX - car.ascent(), car);
                    car.setTextAlign(Paint.Align.CENTER);
                }
            }
        }
    }

    /** Converging AR lane guide lines inside the Car environment box, framing the rear-view Zeekr 7X. */
    private void drawLanes(Canvas c, int[] b, float fade) {
        car.setAlpha(Math.round(Theme.LAYOUT_LANE_ALPHA * fade * Theme.ALPHA_MAX));
        car.setStyle(Paint.Style.STROKE);
        float topY = b[1] + b[3] * Theme.LAYOUT_LANE_FRAC[2];
        float botY = b[1] + b[3] * (1f - Theme.LAYOUT_LANE_FRAC[3]);
        float topIn = b[2] * Theme.LAYOUT_LANE_FRAC[0];
        float botIn = b[2] * Theme.LAYOUT_LANE_FRAC[1];
        c.drawLine(b[0] + topIn, topY, b[0] + botIn, botY, car);
        c.drawLine(b[0] + b[2] - topIn, topY, b[0] + b[2] - botIn, botY, car);
    }

    /** Rear-view white 2026 Zeekr 7X graphic drawn inside the "Car icon" box in Dynamic / Navigation HUD Layout previews. */
    private void drawCarIcon(Canvas c, int[] b) {
        if (carIcon == null) {
            return;
        }
        float pad = Math.min(b[2], b[3]) * Theme.HUD_CAR_ICON_PAD;
        float aw = Math.max(0f, b[2] - 2f * pad);
        float ah = Math.max(0f, b[3] - 2f * pad);
        float w = Math.min(aw, ah * Theme.HUD_CAR_ICON_ASPECT);
        float h = w / Theme.HUD_CAR_ICON_ASPECT;
        int l = Math.round(b[0] + (b[2] - w) / 2f);
        int t = Math.round(b[1] + (b[3] - h) / 2f);
        carIcon.setBounds(l, t, l + Math.round(w), t + Math.round(h));
        carIcon.draw(c);
    }

    /** Sleek viewfinder corner L-brackets around a car element box (Option B1). */
    private void bracketRect(Canvas c, int[] b) {
        car.setStyle(Paint.Style.STROKE);
        float l = b[0];
        float t = b[1];
        float r = b[0] + b[2];
        float bt = b[1] + b[3];
        float arm = Math.min(Theme.LAYOUT_BRACKET_PX, Math.min(b[2], b[3]) * Theme.LAYOUT_BRACKET_MAX_SHARE);
        c.drawLine(l, t + arm, l, t, car);
        c.drawLine(l, t, l + arm, t, car);
        c.drawLine(r - arm, t, r, t, car);
        c.drawLine(r, t, r, t + arm, car);
        c.drawLine(l, bt - arm, l, bt, car);
        c.drawLine(l, bt, l + arm, bt, car);
        c.drawLine(r - arm, bt, r, bt, car);
        c.drawLine(r, bt, r, bt - arm, car);
    }

    /**
     * Option B1 warm amber keep-out band around Car environment: soft translucent amber fill across the 4 blocked margins,
     * one clean outer rounded hairline, and a centered top label — zero diagonal hatching.
     */
    private void drawBlock(Canvas c, int[][] bands) {
        if (bands.length == 0) {
            return;
        }
        car.setColor(Theme.hudBlockAmber);
        car.setAlpha(Math.round(Theme.LAYOUT_BLOCK_FILL_ALPHA * Theme.ALPHA_MAX));
        car.setStyle(Paint.Style.FILL);
        int minL = bands[0][0];
        int minT = bands[0][1];
        int maxR = bands[0][0] + bands[0][2];
        int maxB = bands[0][1] + bands[0][3];
        for (int[] b : bands) {
            c.drawRect(b[0], b[1], b[0] + b[2], b[1] + b[3], car);
            minL = Math.min(minL, b[0]);
            minT = Math.min(minT, b[1]);
            maxR = Math.max(maxR, b[0] + b[2]);
            maxB = Math.max(maxB, b[1] + b[3]);
        }
        car.setAlpha(Math.round(Theme.LAYOUT_BLOCK_EDGE_ALPHA * Theme.ALPHA_MAX));
        car.setStyle(Paint.Style.STROKE);
        c.drawRoundRect(minL, minT, maxR, maxB, Theme.LAYOUT_BLOCK_RADIUS_PX, Theme.LAYOUT_BLOCK_RADIUS_PX, car);
        int[] top = bands[0];
        float textH = car.descent() - car.ascent();
        String name = HudBoxes.pick(Theme.HUD_CAR_BLOCK_NAME, Theme.HUD_CAR_BLOCK_SHORT, measure, textH, top);
        if (name != null) {
            car.setAlpha(Math.round(Theme.LAYOUT_BLOCK_TEXT_ALPHA * Theme.ALPHA_MAX));
            car.setStyle(Paint.Style.FILL);
            c.drawText(name, top[0] + top[2] / 2f, top[1] + top[3] / 2f - (car.ascent() + car.descent()) / 2f, car);
        }
        car.setColor(Theme.hudMark);
        car.setAlpha(Math.round(Theme.LAYOUT_CAR_ALPHA * Theme.ALPHA_MAX));
    }

    /** The gear box: the live letter inside, dropped when it would be under the least size; "Gear" just above the box where nothing is in the way (L2). */
    private void drawGear(Canvas c, int[] b, String name, float textH, int[][] rows, int[][] more) {
        float[] g = HudBoxes.gear(b, labelPx);
        car.setStyle(Paint.Style.FILL);
        float[] at = HudBoxes.above(b, car.measureText(name), textH, rows, more, signOn ? boxLeft : 0, boxTop, signOn ? boxPx : 0);
        if (at != null) {
            c.drawText(name, at[0], at[1] - car.descent(), car);
        }
        if (g[0] > 0) {
            car.setAlpha(Math.round(Theme.LAYOUT_LETTER_ALPHA * Theme.ALPHA_MAX));
            float px = g[0];
            car.setTextSize(px);
            if (HudCar.fits(car.measureText(gearLetter), car.descent() - car.ascent(), b)) {
                c.drawText(gearLetter, b[0] + b[2] / 2f, g[1] - (car.ascent() + car.descent()) / 2f, car);
            }
            car.setTextSize(labelPx);
            car.setAlpha(Math.round(Theme.LAYOUT_CAR_ALPHA * Theme.ALPHA_MAX));
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        // The real HUD window is translucent and clears itself each frame: no opaque fill, so the car's minimap shows through (L15a)
        paintContent(c);
    }

    /** Draws the whole HUD in display pixels on the black backdrop; the Layout canvas and the previews call this on a scaled canvas, so they show exactly what the HUD draws. */
    void paint(Canvas c) {
        c.drawColor(Theme.hudBg);
        paintContent(c);
    }

    /** Everything the HUD draws, over whatever is behind it. */
    private void paintContent(Canvas c) {
        if (carMode != null) {
            drawCar(c);
        }
        // The sprint meter is under the sign, so the sign and its warning always stay on top of it (H7)
        if (sprintShow) {
            drawSprint(c);
        }
        // The HUD look's edge, over the whole display when the window is that big (the HUD is dark, so the night colours)
        boolean drawSign = signOn || signFade.visible(Anim.now());
        if (drawSign) {
            c.save();
            c.translate(boxLeft, boxTop);
            renderer.draw(c, boxPx / 2, boxPx / 2, signPx, boxPx / 2, sign);
            renderer.drawBorder(c, 0, 0, boxPx, boxPx, Theme.HUD_BORDER_PX, Theme.HUD_BORDER_RADIUS_PX, sign);
            c.restore();
            camBadge.drawHud(c, camera, boxLeft, boxTop, boxPx, area, getWidth(), getHeight());
            if (camBadge.rolling()) {
                invalidate();
            }
        }
        // The turn-signal looks are drawn with or without the sign; a frozen view (the Layout page, a preview) shows every lit side at its fixed frame
        painter.play(c, draw, sigFrozen, Anim.now());
        // The power bar is drawn with or without the sign, in display pixels like the arrows
        if (powerShow) {
            power.draw(c, powerBox[0], powerBox[1]);
        }
        // The blind-spot edge glow/bar sits over the turn signals and power bar so a side-mirror warning is never hidden (hud-bsm)
        if (bsmCfg.on && bsmState.active(Anim.now())) {
            bsmPainter.draw(c, area, bsmState, bsmCfg, bsmFrozen, Anim.now());
        }
        // The speed warning's edge goes last, over the signal and power bands (E7a)
        if (drawSign) {
            edge.draw(c, sign, Theme.EDGE_NIGHT, area);
        }
        if (guides) {
            drawGuides(c);
        }
    }
}
