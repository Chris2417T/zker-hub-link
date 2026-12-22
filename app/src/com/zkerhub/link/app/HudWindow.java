package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.view.Display;

/**
 * The one owner of the sign on the HUD display (DECISIONS S53, S54 items 2, 3 and 6). While driving, DriveService owns
 * it; in Park the adjust page owns a preview, only while the service is not running. A static guard allows one open
 * instance: opening a second closes the first, so there are never two windows. The HUD is found by its size on every
 * display event (added, removed or changed), never by id. A HUD display that is off hides the window, and a new id is
 * treated as remove plus add. It is an overlay window made by {@link RailWindow}, never a Presentation.
 */
final class HudWindow implements DisplayManager.DisplayListener, SignFeed.Sink {
    private static final int NONE = -1;
    private static HudWindow current;
    /** The border of the visible area is shown (S117). One flag for whichever window is open; never stored, so a new process starts without it. */
    private static boolean border;
    /** Whether the yellow visible-area border shows a full box (true) or corners only (false, default). */
    private static boolean guideFull;
    /** Run when the drive's window goes, so the adjust page can take the HUD again (S117a row 11). */
    private static Runnable freed;
    /** The Layout page's own callback for the same moment, so the two pages never replace each other's (S129). */
    private static Runnable freedLayout;
    /** The Layout page keeps the border lines up for as long as it is open, besides whatever the HUD page wants (S129c). */
    private static boolean held;
    /** The meter's box for the mode the Layout page edits, null when none (CP46). */
    private static int[] editBox;
    /** The made-up warning the Settings Preview plays on the open window instead of its real sign (S144); null when none. Never part of the engine state. */
    private static SignState played;

    private final Context context;
    private final DisplayManager displays;
    private final boolean preview;
    /** The Preview's own window (S144): sized as in a drive, and closing it frees nothing for a page to take over. */
    private final boolean run;
    private boolean open;
    private boolean found;
    /** The sign box's left and top in HUD pixels, where it is to be (S129d). */
    private int px;
    private int py;
    private final HudSignMotion motion = new HudSignMotion(new Anim.Clock() {
        @Override
        public long now() {
            return Anim.now();
        }
    });
    /** The turn-signal arrows' and the power bar's own motions: they glide to another mode's place with the sign (L12). */
    private final HudSignMotion arrowMotionL = new HudSignMotion(clock());
    private final HudSignMotion arrowMotionR = new HudSignMotion(clock());
    private final HudSignMotion powerMotion = new HudSignMotion(clock());
    private final Anim.Frames frames = new Anim.Frames(new Runnable() {
        @Override
        public void run() {
            glideFrame();
        }
    });
    private int sizePct = HudLayout.DEFAULT_SIZE;
    private int[] area = HudLayout.fullArea();
    private int[] stored = new int[4];
    private boolean signOn = true;
    /** The drive says the car is parked with "Show the sign in P" off: the real sign is not drawn, a Preview still is (S187, S187a). */
    private boolean parked;
    private boolean guides;
    /** The turn-signal arrows (hud-signals D5): shown or not, their two boxes, and which are lit by the drive's feed. A preview window shows them both lit, with no poll. */
    private boolean arrowsOn;
    /** The turn-signal looks (hud-edge-glow D4a): the spec every new key reaches live, and the Turn signals page's demo, which shows its own lit sides until it ends (D9). */
    private SignalSpec sigSpec = SignalSpec.standard(HudMode.STANDARD);
    private boolean sigDemoOn;
    private boolean demoLeft;
    private boolean demoRight;
    private int[] arrowL = new int[4];
    private int[] arrowR = new int[4];
    private boolean litLeft;
    private boolean litRight;
    /** Blind-spot edge glow/bar on the HUD (hud-bsm): full config, live states and Settings test demo override. */
    private HudBsm.Config bsmCfg = HudBsm.Config.DEFAULT;
    private int bsmLeft = HudBsm.OFF;
    private int bsmRight = HudBsm.OFF;
    private boolean bsmDemoOn;
    private int bsmDemoLeft = HudBsm.OFF;
    private int bsmDemoRight = HudBsm.OFF;
    /** Speed-camera HUD badge state and optional Settings test-preview override (A6 P4). */
    private CameraState camera = CameraState.NONE;
    private CameraState camDemo;
    /** The power bar (power-bar D3): shown or not, its look and box on the display, and the two shares the drive's feed gives. A preview window shows demo shares, with no poll. */
    private boolean powerOn;
    private PowerBar.Look powerLook;
    private int[] powerBox = new int[4];
    private double powerAccel;
    private double powerRegen;
    /** The sprint meter (builder-34 S3): wanted or not, its box and picture as the drive gives them, and its own glide with the sign (L12). */
    private final HudSprint sprint = new HudSprint(clock());
    /** What the drive last asked of the meter (kept apart from what is shown, so the Layout page's sample never replaces a running sprint's picture, CP46). */
    private boolean realWanted;
    private int[] realBox;
    private SprintHud.Picture realPic;
    private SprintHud.Picture samplePic;
    /** The Power bar page's demo (D6, D6a): while on, the shares it plays replace the feed's and the preview's, with no glide of the window's own. */
    private boolean demoOn;
    private double demoAccel;
    private double demoRegen;
    private int shownId = NONE;
    private RailWindow window;
    private HudView view;
    private SignState sign;
    /** The sign this window would show without a Preview playing: the last real one. */
    private SignState rest;

    private static Anim.Clock clock() {
        return new Anim.Clock() {
            @Override
            public long now() {
                return Anim.now();
            }
        };
    }

    /** {@code preview}: the adjust page's sample sign, on a window as big as the display. */
    HudWindow(Context context, boolean preview) {
        this(context, preview, false);
    }

    /** {@code run}: the window of the Settings Preview when no drive or page has one (S144b); it is not a preview window. */
    HudWindow(Context context, boolean preview, boolean run) {
        this.context = context;
        this.preview = preview;
        this.run = run;
        displays = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        sign = preview ? new SignState(Theme.HUD_PREVIEW_TEXT, 0, 0, false, false) : new RailState().sign();
        rest = sign;
    }

    boolean isOpen() {
        return open;
    }

    /** True when a HUD display exists (even if it is off). The rail says "No HUD" otherwise (S53 H1). */
    boolean found() {
        return found;
    }

    /** Starts watching the displays and shows the sign as soon as a HUD display is there, at a place given in percent of its free range. Closes any other owner first. */
    void open(int x, int y, int size) {
        int s = HudLayout.clampSize(size);
        openAt(HudLayout.left(x, s, area), HudLayout.top(y, s, area), s);
    }

    /** As {@link #open}, for a place in HUD pixels: the box's left and top (S129d). */
    void openAt(int x, int y, int size) {
        if (open) {
            placeAt(x, y, size, HudModes.Move.NONE);
            return;
        }
        if (current != null && current != this) {
            current.close();
        }
        current = this;
        open = true;
        px = x;
        py = y;
        sizePct = HudLayout.clampSize(size);
        motion.place(px, py, sizePct, HudModes.Move.SNAP, false);
        guides = border || held;
        displays.registerDisplayListener(this, null);
        recheck();
    }

    /** Moves and resizes the sign, to a place given in percent of its free range, with no glide. */
    void place(int x, int y, int size) {
        int s = HudLayout.clampSize(size);
        placeAt(HudLayout.left(x, s, area), HudLayout.top(y, s, area), s, HudModes.Move.NONE);
    }

    /**
     * Moves and resizes the sign to a place in HUD pixels (S129d). {@code move} says how it gets there: a glide for a change of HUD
     * mode, but only while the sign is really showing, otherwise it is simply there (no frames); {@code NONE} is an edit or the
     * same place again.
     */
    void placeAt(int x, int y, int size, HudModes.Move move) {
        px = x;
        py = y;
        sizePct = HudLayout.clampSize(size);
        boolean animatable = !preview && window != null && signOn;
        boolean frame = motion.place(px, py, sizePct, move, animatable);
        if (window != null) {
            apply();
        }
        frames(frame && window != null);
    }

    /** Whether any of the window's items is still on its way: the frame loop runs only then and never at rest (L12). */
    private boolean anyMotion() {
        return motion.active() || arrowMotionL.active() || arrowMotionR.active() || powerMotion.active() || sprint.active();
    }

    /** One display frame of a glide: the sign takes its place for this frame, and the loop ends when it has arrived. */
    private void glideFrame() {
        if (window != null) {
            apply();
        }
        if (window == null || !anyMotion()) {
            frames.stop();
        }
    }

    /**
     * Sets the visible area (left, top, width, height): the sign is kept inside it and the edge is drawn inside it (S100, S103).
     * {@code insets} are the four stored values (left, top, right, bottom) that the border labels show.
     */
    void area(int[] next, int[] insets) {
        if (java.util.Arrays.equals(area, next) && java.util.Arrays.equals(stored, insets)) {
            return;
        }
        area = next.clone();
        stored = insets.clone();
        if (window != null) {
            apply();
        }
    }

    /** The sign's drawn diameter in pixels, 0 with no window (sign-roll SR6 2). */
    float signPx() {
        return view == null ? 0 : view.signPx();
    }

    /** True while the window is really up on a display; false with no HUD display, a HUD that is off, or no window yet. */
    boolean showing() {
        return window != null;
    }

    /** Shows or hides the turn-signal pair and takes its two boxes; the window is the whole display while they show. */
    void arrows(boolean on, int[] left, int[] right) {
        arrows(on, left, right, HudModes.Move.NONE);
    }

    /** As above; {@code move} says how the arrows reach the boxes: a glide for a change of HUD mode while they show (L12), else at once. */
    void arrows(boolean on, int[] left, int[] right, HudModes.Move move) {
        if (arrowsOn == on && java.util.Arrays.equals(arrowL, left) && java.util.Arrays.equals(arrowR, right)) {
            return;
        }
        arrowsOn = on;
        arrowL = left.clone();
        arrowR = right.clone();
        boolean animatable = !preview && window != null && on;
        boolean frameL = arrowMotionL.place(arrowL[0], arrowL[1], move, animatable);
        boolean frameR = arrowMotionR.place(arrowR[0], arrowR[1], move, animatable);
        if (window != null) {
            apply();
            frames(frameL || frameR);
        }
    }

    /** Starts the frame loop when an item needs frames, and stops it when none is moving: no frame at rest (L12). */
    private void frames(boolean needed) {
        if (needed) {
            frames.start();
        } else if (!anyMotion()) {
            frames.stop();
        }
    }

    private int[] boxAt(HudSignMotion at, int[] box) {
        return new int[] {at.x(), at.y(), box[2], box[3]};
    }

    /** Takes the look settings of the turn signals; the open view makes its scene again only when they differ. */
    void looks(SignalSpec next) {
        if (sigSpec.sameAs(next)) {
            return;
        }
        sigSpec = next;
        if (window != null) {
            apply();
        }
    }

    /** The Layout page's edits reach the drive's open window: the look settings (not a preview, which its page moves). */
    static void looksLayout(SignalSpec next) {
        if (current != null && !current.preview) {
            current.looks(next);
        }
    }

    /** The demo of the Turn signals page shows these sides on the open window instead of the car's; {@code on} false hands the window back to the real values at once (D9). */
    static void demo(boolean on, boolean left, boolean right) {
        if (current != null) {
            current.demoSides(on, left, right);
        }
    }

    private void demoSides(boolean on, boolean left, boolean right) {
        sigDemoOn = on;
        demoLeft = left;
        demoRight = right;
        if (view != null) {
            view.signalFrozen(preview && !sigDemoOn);
            view.signals(shownLeft(), shownRight());
        }
    }

    private boolean shownLeft() {
        return sigDemoOn ? demoLeft : HudSprint.arrowLit(preview, held, arrowsOn, litLeft);
    }

    private boolean shownRight() {
        return sigDemoOn ? demoRight : HudSprint.arrowLit(preview, held, arrowsOn, litRight);
    }

    /** Shows or hides the power bar and takes its look and box (left, top, width, height in display pixels); the window is the whole display while it shows. */
    void power(boolean wanted, PowerBar.Look look, int[] box) {
        power(wanted, look, box, HudModes.Move.NONE);
    }

    /** As above; {@code move} says how the bar reaches its box: a glide for a change of HUD mode while it shows (L12), else at once. */
    void power(boolean wanted, PowerBar.Look look, int[] box, HudModes.Move move) {
        // A mode with no room for the bar gives a box with no size; nothing is drawn then (power-bar D5)
        boolean on = wanted && PowerHud.room(box);
        if (powerOn == on && look.sameAs(powerLook) && java.util.Arrays.equals(powerBox, box)) {
            return;
        }
        powerOn = on;
        powerLook = look;
        powerBox = box.clone();
        boolean frame = powerMotion.place(powerBox[0], powerBox[1], move, !preview && window != null && on);
        if (window != null) {
            apply();
            frames(frame);
        }
    }

    /** Shows or hides the sprint meter and takes its box and picture; the window is the whole display while it shows. No box (no place clear of the sign) shows nothing. */
    void sprint(boolean wanted, int[] box, SprintHud.Picture pic) {
        sprint(wanted, box, pic, HudModes.Move.NONE);
    }

    /** As above; {@code move} says how the meter reaches its box: a glide for a change of HUD mode while it shows (L12), else at once. */
    void sprint(boolean wanted, int[] box, SprintHud.Picture pic, HudModes.Move move) {
        realWanted = wanted && !preview;
        realBox = box == null ? null : box.clone();
        realPic = pic;
        showSprint(move);
    }

    /** The meter this window shows now: the drive's own, else, while the Layout page is open and Sprint is on, the sample at the box being edited (CP46). */
    private void showSprint(HudModes.Move move) {
        boolean real = HudSprint.real(realWanted, realBox, realPic);
        boolean edit = !real && HudSprint.edit(held, editBox);
        if (edit && samplePic == null) {
            samplePic = SprintHud.sample();
        }
        int changed = sprint.set(real || edit, edit ? editBox : realBox, edit ? samplePic : realPic, move, window != null);
        if (changed == HudSprint.NOTHING || window == null) {
            return;
        }
        if (changed == HudSprint.PICTURE) {
            // only what the meter says changed: its own box is redrawn, the window is left as it is
            int[] meter = sprint.frame(HudLayout.box(motion.x(), motion.y(), motion.size(), area), area);
            view.sprint(meter != null, meter, sprint.picture());
            return;
        }
        apply();
        frames(sprint.active());
    }

    /** The Layout page hands the meter's box for the mode being edited (null: Sprint is off or has no place); the open window shows the sample there while the page is open (CP46). */
    static void sprintLayout(int[] box, HudModes.Move move) {
        editBox = box == null ? null : box.clone();
        if (current != null) {
            current.showSprint(move);
        }
    }

    /** The Layout page opened or left: the arrows and the meter follow at once. */
    private void editChanged() {
        if (view != null) {
            view.signals(shownLeft(), shownRight());
        }
        showSprint(HudModes.Move.NONE);
    }

    /** True while the sprint meter is wanted on this window (it may still be waiting for a display). */
    boolean sprintShown() {
        return sprint.on();
    }

    /** The two bands now, from the drive's feed; a preview window shows the Theme's demo shares instead. */
    void powerLevels(double accel, double regen) {
        powerAccel = accel;
        powerRegen = regen;
        if (view != null && powerLook != null) {
            view.power(powerOn, powerLook, boxAt(powerMotion, powerBox), shownAccel(), shownRegen(), glides());
        }
    }

    /** Whether the bar may glide: the drive's window, and only once it is up (a preview, and a window not yet added, show the value at once). */
    private boolean glides() {
        return !preview && !demoOn && window != null && window.shown();
    }

    /** The drive's feed stopped: the bar is 0 at once, with no glide and no frame loop. */
    void powerStop() {
        powerAccel = 0;
        powerRegen = 0;
        if (view != null) {
            view.powerStop();
        }
    }

    /** Plays the page's demo shares on this window, or ends the demo so the feed's readings show again at once; the window shows nothing new when it has no bar. */
    void demo(boolean on, double accel, double regen) {
        demoOn = on;
        demoAccel = accel;
        demoRegen = regen;
        if (view != null && powerLook != null) {
            view.power(powerOn, powerLook, boxAt(powerMotion, powerBox), shownAccel(), shownRegen(), glides());
        }
    }

    /** The demo on the open window, the drive's or a page's; none open, nothing to do. */
    static void powerDemo(boolean on, double accel, double regen) {
        if (current != null) {
            current.demo(on, accel, regen);
        }
    }

    private double shownAccel() {
        return demoOn ? demoAccel : preview ? Theme.POWER_PREVIEW_ACCEL_PCT / (double) Theme.PERCENT : powerAccel;
    }

    private double shownRegen() {
        return demoOn ? demoRegen : preview ? (powerLook == null ? Theme.POWER_REGEN_ON_PCT : powerLook.regenLen) / (double) Theme.PERCENT : powerRegen;
    }

    /** The Layout page's edits reach the drive's open window: the power bar's switch, look and box (not a preview, which its page moves). */
    static void powerLayout(boolean on, PowerBar.Look look, int[] box) {
        if (current != null && !current.preview) {
            current.power(on, look, box);
        }
    }

    /** Which arrows the car's indicators light now, from the drive's feed. */
    void signals(boolean left, boolean right) {
        litLeft = left;
        litRight = right;
        if (view != null) {
            view.signals(shownLeft(), shownRight());
        }
    }

    /** Configures the HUD blind-spot edge glow/bar; full-display window stays up while enabled. */
    void bsmConfig(HudBsm.Config cfg) {
        HudBsm.Config next = cfg == null ? HudBsm.Config.DEFAULT : cfg;
        if (bsmCfg.same(next)) {
            return;
        }
        bsmCfg = next;
        if (window != null) {
            apply();
        }
    }

    /** Live left/right blind-spot states from the drive's feed. */
    void bsm(int left, int right) {
        bsmLeft = left;
        bsmRight = right;
        if (view != null) {
            view.bsm(shownBsmLeft(), shownBsmRight());
        }
    }

    /** Settings live demo override for the HUD blind-spot glow; {@code on} false hands back to live car readings at once. */
    static void bsmDemo(boolean on, int left, int right) {
        if (current != null) {
            current.bsmDemoSides(on, left, right);
        }
    }

    /** Settings slider/switch edits reach the running HUD window immediately. */
    static void bsmConfigLayout(HudBsm.Config cfg) {
        if (current != null && !current.preview) {
            current.bsmConfig(cfg);
        }
    }

    private void bsmDemoSides(boolean on, int left, int right) {
        bsmDemoOn = on;
        bsmDemoLeft = left;
        bsmDemoRight = right;
        if (view != null) {
            view.bsmConfig(bsmCfg.withOn(bsmCfg.on || bsmDemoOn));
            view.bsmFrozen(false);
            view.bsm(shownBsmLeft(), shownBsmRight());
        }
    }

    private int shownBsmLeft() {
        return bsmDemoOn ? bsmDemoLeft : bsmLeft;
    }

    private int shownBsmRight() {
        return bsmDemoOn ? bsmDemoRight : bsmRight;
    }

    /** The Layout page's edits reach the drive's open window: the arrows' switch and boxes (not a preview, which its page moves). */
    static void arrowsLayout(boolean on, int[] left, int[] right) {
        if (current != null && !current.preview) {
            current.arrows(on, left, right);
        }
    }

    /** Whether the sign is drawn; the window stays up without it while only the border needs it (S117b). */
    void signShown(boolean on) {
        if (signOn == on) {
            return;
        }
        signOn = on;
        if (view != null) {
            view.signShown(drawn());
        }
    }

    /** Whether the view draws a sign now: the switch is on, and the car is not parked with the sign hidden unless a Preview plays (S187b). */
    boolean drawn() {
        return signOn && (!parked || played != null);
    }

    /** Shows or hides the four border lines of the area, while it is adjusted (S103). The window is the whole display while they show. */
    void guides(boolean on) {
        if (guides == on) {
            return;
        }
        guides = on;
        if (window != null) {
            apply();
        }
    }

    static boolean borderOn() {
        return border || held;
    }

    /** The border comes or goes on the open window, whoever owns it, and on any window opened later (S117). */
    static void border(boolean on) {
        border = on;
        if (current != null) {
            current.guides(on || held);
        }
    }

    /** Switches the yellow visible-area border between corners only (false) and full yellow box (true). */
    static void guideFull(boolean full) {
        guideFull = full;
        if (current != null && current.view != null) {
            current.view.guideFull(full);
        }
    }

    /** The Layout page is open: the border lines stay up, whatever the HUD page wants (S129c). */
    static void hold(boolean on) {
        held = on;
        if (!on) {
            editBox = null;
        }
        if (current != null) {
            current.guides(border || on);
            current.editChanged();
        }
    }

    /** The Layout page's edits reach the drive's open window in the same frame: the area, the insets the labels show, and the sign (S129 H3). */
    static void layout(int[] area, int[] stored, int x, int y, int size) {
        if (current != null && !current.preview) {
            current.area(area, stored);
            current.placeAt(x, y, size, HudModes.Move.NONE);
        }
    }

    /** A new area reaches the drive's open window in the same frame as the slider; the preview is moved by its page (S117a row 4). */
    static void adjust(int[] area, int[] stored) {
        if (current != null && !current.preview) {
            current.area(area, stored);
        }
    }

    /** {@code r} runs after the drive's window has closed; null to stop. */
    static void onFreed(Runnable r) {
        freed = r;
    }

    /** As {@link #onFreed}, for the Layout page. */
    static void onFreedLayout(Runnable r) {
        freedLayout = r;
    }

    /** Takes the sign for this refresh; it is drawn only if it looks different from the last one. */
    @Override
    public void show(RailState state, SignState next) {
        rest = state.hudSign();
        parked = state.signHidden;
        // A real warning or caution always wins over a Preview (S144)
        if (played != null && (state.warn > 0 || state.caution > 0)) {
            played = null;
        }
        if (view != null) {
            view.signShown(drawn());
        }
        take(played != null ? played : rest);
    }

    /** Updates the speed-camera HUD badge state from the drive refresh (A6 P4). */
    void camera(CameraState next) {
        camera = next == null ? CameraState.NONE : next;
        if (view != null) {
            view.camera(shownCam());
        }
    }

    /** Shows or clears a live camera alert test preview on the open HUD window. */
    static void camDemo(CameraState demo) {
        if (current != null) {
            current.setCamDemo(demo);
        }
    }

    private void setCamDemo(CameraState demo) {
        camDemo = demo;
        if (view != null) {
            view.camera(shownCam());
        }
    }

    private CameraState shownCam() {
        return camDemo != null ? camDemo : camera;
    }

    /** The Settings HUD page's sample sign takes the HUD's Opacity, in percent (power-bar D28a); the drive's window gets it through its state. */
    void sampleOpacity(int pct) {
        if (preview && sign.opacity != pct) {
            SignState s = new SignState(sign.text, sign.warn, sign.pulse, sign.mismatch, sign.isDefault, sign.caution, sign.look, sign.edited, sign.grow, pct, sign.fade);
            rest = s;
            take(s);
        }
    }

    private void take(SignState mine) {
        boolean edgeChanged = mine.look.edge != sign.look.edge;
        sign = mine;
        if (view != null) {
            // The window is the whole display while the look has an edge, so lay it out before the sign is drawn
            if (edgeChanged && window != null) {
                apply();
            }
            view.show(mine);
        }
    }

    /** True when a HUD window is open, whoever owns it. */
    static boolean up() {
        return current != null && current.open;
    }

    /** True when the drive's window is open: not a page's preview window, which draws the factory outline, and not the Preview's own (S144). */
    static boolean driveUp() {
        return current != null && current.open && !current.preview && !current.run;
    }

    /** True while the Settings Preview's own window is open: a page must not open its window then (S144c). */
    static boolean previewing() {
        return current != null && current.open && current.run;
    }

    /**
     * The Preview that replaced a page's window is over: only the page that is open takes the HUD again, in the same call (S144c, S144f).
     * The Layout page's callback is there only while that page is open.
     */
    static void freedNow() {
        if (freedLayout != null) {
            freedLayout.run();
        } else if (freed != null) {
            freed.run();
        }
    }

    /** True while the Settings Preview is playing on the open window. */
    static boolean playing() {
        return played != null && up();
    }

    /** The text of the open window's real sign; empty with no window. */
    static String restText() {
        return current == null ? "" : current.rest.text;
    }

    /** The open window shows a Preview's sign instead of its real one, until {@link #rest} or a real warning (S144). */
    static void play(SignState next) {
        if (current == null) {
            return;
        }
        played = next;
        if (current.view != null) {
            current.view.signShown(current.drawn());
        }
        current.take(next);
    }

    /** The Preview is over: the open window shows its real sign again. */
    static void rest() {
        if (played == null) {
            return;
        }
        played = null;
        if (current != null) {
            // The real sign is hidden again before it is taken, so no rest text shows for a frame (S187b)
            if (current.view != null) {
                current.view.signShown(current.drawn());
            }
            current.take(current.rest);
        }
    }

    /** Sets the first sign of a window that is not open yet, so it never shows its resting one first. */
    void preset(SignState first) {
        sign = first;
    }

    /** The glow strength changed: the sign takes it again (S97). */
    void restyle() {
        if (view != null) {
            view.restyle();
        }
    }

    /** Removes the window and stops watching. Safe to call twice. */
    void close() {
        if (!open) {
            return;
        }
        open = false;
        if (current == this) {
            current = null;
            played = null;
        }
        displays.unregisterDisplayListener(this);
        drop();
        found = false;
        if (!preview && !run && freed != null) {
            freed.run();
        }
        if (!preview && !run && freedLayout != null) {
            freedLayout.run();
        }
    }

    private void drop() {
        // A glide in progress ends with the window: nothing is left running, and the sign is simply at its place when it comes back (S129e)
        frames.stop();
        motion.place(px, py, sizePct, HudModes.Move.SNAP, false);
        arrowMotionL.place(arrowL[0], arrowL[1], HudModes.Move.SNAP, false);
        arrowMotionR.place(arrowR[0], arrowR[1], HudModes.Move.SNAP, false);
        powerMotion.place(powerBox[0], powerBox[1], HudModes.Move.SNAP, false);
        sprint.drop();
        if (view != null) {
            view.signalStop();
            view.powerStop();
        }
        if (window != null) {
            window.hide();
        }
        window = null;
        view = null;
        shownId = NONE;
    }

    private void apply() {
        int[] w = HudLayout.windowAt(sign.look.edge, preview, guides, arrowsOn || powerOn || bsmCfg.on || bsmDemoOn, sprint.on(), motion.x(), motion.y(), motion.size(), area);
        window.place(w[0], w[1], w[2], w[3]);
        view.setArea(area, stored, guides);
        view.guideFull(guideFull);
        view.signShown(drawn());
        view.signalFrozen(preview && !sigDemoOn);
        view.looks(sigSpec);
        view.arrows(arrowsOn, boxAt(arrowMotionL, arrowL), boxAt(arrowMotionR, arrowR));
        view.signals(shownLeft(), shownRight());
        view.bsmConfig(bsmCfg.withOn(bsmCfg.on || bsmDemoOn));
        view.bsmFrozen(false);
        view.bsm(shownBsmLeft(), shownBsmRight());
        if (powerLook != null) {
            view.power(powerOn, powerLook, boxAt(powerMotion, powerBox), shownAccel(), shownRegen(), glides());
        }
        int[] meter = sprint.frame(HudLayout.box(motion.x(), motion.y(), motion.size(), area), area);
        view.sprint(meter != null, meter, sprint.picture());
        view.layoutBox(w[4], w[5], HudLayout.extent(motion.size(), area), HudLayout.diameter(motion.size(), area));
    }

    /** Which of the displays is the HUD, found by size (S53 H1); an index into the array, or -1. */
    private static int pickAt(Display[] all) {
        int[] ids = new int[all.length];
        int[] widths = new int[all.length];
        int[] heights = new int[all.length];
        Point size = new Point();
        for (int i = 0; i < all.length; i++) {
            all[i].getRealSize(size);
            ids[i] = all[i].getDisplayId();
            widths[i] = size.x;
            heights[i] = size.y;
        }
        return HudLayout.pick(ids, widths, heights);
    }

    /** True when a HUD display exists right now, even if it is off; for a page that has no window of its own to ask. */
    static boolean displayFound(Context context) {
        DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        return pickAt(dm.getDisplays()) >= 0;
    }

    private void recheck() {
        if (!open) {
            return;
        }
        Display[] all = displays.getDisplays();
        int at = pickAt(all);
        found = at >= 0;
        if (at < 0 || all[at].getState() == Display.STATE_OFF) {
            drop();
            return;
        }
        int id = all[at].getDisplayId();
        if (window != null && id == shownId) {
            return;
        }
        drop();
        try {
            window = RailWindow.onDisplay(context, all[at]);
        } catch (RuntimeException e) {
            window = null;
            return;
        }
        view = new HudView(window.context());
        if (sign != null) {
            view.show(sign);
        }
        apply();
        if (window.show(view)) {
            shownId = id;
            if (!preview) {
                view.signIn();
            }
        } else {
            drop();
        }
    }

    @Override
    public void onDisplayAdded(int displayId) {
        recheck();
    }

    @Override
    public void onDisplayRemoved(int displayId) {
        recheck();
    }

    @Override
    public void onDisplayChanged(int displayId) {
        recheck();
    }
}
