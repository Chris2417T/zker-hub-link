package com.zkerhub.link.app;

import java.util.HashMap;
import java.util.Map;

/**
 * The sprint overlay's window logic (SP5-SP10, SP21, designer-02 sections 1, 3, 4 and 7): when it opens, where the panel sits, what a touch does, and every way it ends.
 * It owns no Android type: the window, the other overlay windows, the free area and the store are the {@link Host}, the speed and the run are the {@link SprintSession}. The
 * drive owns the one instance. Sizing and moving change the one window with a layout update only (never a remove and add), a resize grows it once and shrinks it once, and
 * nothing here looks at gear, speed or the run. Main thread only.
 */
final class SprintOverlay implements SprintSession.Listener, SprintGesture.Out {
    /** The card's line when the notification's Stop is in force (R3). */
    static final String LINE_STOPPED = "Speed limit is stopped. Sleep the screen or use Exit to start it again.";
    static final String LINE_DRIVE = "Start the drive first";
    static final String LINE_PERMISSION = "Allow display over other apps";

    /** The windows and the numbers round the panel; every pixel is in the free area's own space (left and top 0). */
    interface Host {
        boolean canDraw();

        /** Adds the window with this box {left, top, width, height}; false when the system refused. */
        boolean show(int[] box);

        /** The window's box now: a layout update, never a remove and add. */
        void place(int[] box);

        /** Removes the window at once; safe to call twice. */
        void hide();

        /** Adds the edge, the rail, the quick button, the power bar and the quick panel again, in that order, so they are above the panel (V5). */
        void raiseOthers();

        /** The free area: width, height, left and top in pixels. */
        int[] area();

        int[] rail();

        int[] quick();

        int[][] bar();

        /** Shows or hides the panel's window in place (SP23): hidden while any screen of ours is in front; never a remove and add. */
        void visible(boolean shown);

        /** Asks the panel to draw again. */
        void redraw();

        /** Starts or stops calling {@link SprintOverlay#frame} on every display frame: on only while the needle glides. */
        void frames(boolean on);

        Map<String, ?> stored();

        void store(Map<String, Object> writes);

        /** Opens the sprint setup page (the panel's Set up). */
        void setUp();

        /** Brings the app's home to the front (the panel's App button, SP26.2). */
        void openApp();

        /** The panel's size and place inside the window: left, top, width, height. */
        void panel(int[] inWindow);
    }

    /**
     * The HUD's meter is fed from the panel's own draws (designer-04 1.5): the same content on the same throttle, so the HUD adds no read and no timer. {@link #gone} runs in the same call as every
     * end of the panel.
     */
    interface Hud {
        void content(SprintContent c);

        void gone();
    }

    /** Sends our task to the back after the window is up (F1). */
    interface Back {
        void toBack();
    }

    private static SprintOverlay shared;

    private final SprintSession session;
    private final Host host;
    private final Anim.Clock clock;
    private final float density;
    private final SprintGesture gesture = new SprintGesture(this);
    private Hud hud;
    private int wDp;
    private int hDp;
    private boolean pod;
    private int x;
    private int y;
    private boolean tall;
    /** Smooth visual interpolation for the sprint needle and sweep arc between discrete CAN speed ticks. */
    static final class NeedleGlide {
        private double from;
        private double to;
        private long start;
        private long span;
        private long changed;
        private boolean haveChanged;
        private boolean moving;

        void snap(double level) {
            from = level;
            to = level;
            moving = false;
            haveChanged = false;
        }

        /** A new target glides for the gap since the target last changed, between the least and the most; the first change after a snap takes the least. */
        void to(double level, long now) {
            if (level == to) {
                return;
            }
            from = at(now);
            to = level;
            start = now;
            long gap = haveChanged ? now - changed : 0;
            span = Math.max(Theme.SPRINT_NEEDLE_GLIDE_MIN_MS, Math.min(Theme.SPRINT_NEEDLE_GLIDE_MAX_MS, gap));
            changed = now;
            haveChanged = true;
            moving = true;
        }

        /** True while the level is still on its way to the target. */
        boolean active(long now) {
            return moving && now - start < span;
        }

        double at(long now) {
            if (!moving) {
                return to;
            }
            long e = Math.max(0, now - start);
            if (e >= span) {
                moving = false;
                return to;
            }
            return from + (to - from) * e / span;
        }
    }

    private final NeedleGlide needleGlide = new NeedleGlide();
    private boolean glideLive;
    private boolean framing;
    private boolean placed;
    private boolean resizing;
    private boolean left;
    private int stillRight;
    private int[] grown;
    private int[] startBox;
    private int startW;
    private int startH;
    private String lastKey;
    private int lastState = SprintRun.CLOSED;
    private long lastDraw;
    private String limit = "";
    private boolean devMode;
    private int[] areaSeen;
    /** True while one of our screens is in front: the panel is hidden, the run goes on (SP23). */
    private boolean away;

    SprintOverlay(SprintSession session, Host host, Anim.Clock clock, float density) {
        this.session = session;
        this.host = host;
        this.clock = clock;
        this.density = density;
        session.listen(this);
    }

    /** The drive's overlay, or null while no drive runs. */
    static synchronized SprintOverlay shared() {
        return shared;
    }

    static synchronized void install(SprintOverlay o) {
        shared = o;
    }

    SprintSession session() {
        return session;
    }

    /** The HUD's meter, or null for none. */
    void hud(Hud next) {
        hud = next;
    }

    boolean isOpen() {
        return session.isOpen();
    }

    // ---- opening

    /**
     * Arm (V1-V3, R3): the session opens, then the window is added, then our task goes to the back; a second Arm while open changes nothing. Returns "" or the line for the
     * card. It never starts the drive. Simulated counts only with developer mode on.
     */
    String arm(SprintMeasure measure, int splitMode, boolean simulated, boolean dev, Back back) {
        if (OpenStart.stopped()) {
            return LINE_STOPPED;
        }
        if (session.isOpen()) {
            SprintRun old = session.run();
            boolean finished = old != null && (old.state() == SprintRun.DONE || old.state() == SprintRun.STOPPED);
            boolean same = old != null && old.measure().start == measure.start && old.measure().end == measure.end && old.measure().unit == measure.unit;
            if (!finished && (same || old.state() == SprintRun.RUNNING)) {
                back.toBack();
                return "";
            }
            // a finished or idle panel with a different measure is closed and the new measure armed
            session.close();
        }
        if (!host.canDraw()) {
            return LINE_PERMISSION;
        }
        devMode = dev;
        session.open(measure, splitMode, simulated && dev);
        needleGlide.snap(0);
        glideLive = false;
        placed = false;
        resizing = false;
        grown = null;
        lastKey = null;
        resolve(true);
        if (!host.show(box())) {
            // no window, so no sampler: the session ends in this same call (V3)
            session.close();
            return LINE_PERMISSION;
        }
        placed = true;
        away = false;
        host.raiseOthers();
        if (!session.isOpen()) {
            // the drive stopped while the others were raised: nothing to look at, so the task stays where it is (SP22.5)
            return LINE_DRIVE;
        }
        host.panel(new int[] {0, 0, px(wDp), px(hDp)});
        if (hud != null) {
            // Armed shows on the HUD in the same call as the panel
            hud.content(content());
        }
        // our own page is in front until the task has gone back: the panel waits hidden for it (SP23)
        front(OwnScreen.count());
        back.toBack();
        return "";
    }

    /**
     * {@code screens} of ours are in front now (SP23, the drive's listener runs it on 0 to 1 and 1 to 0 only): the panel is hidden in place while any is
     * in front and shown again, settled clear of the rail, the button and the bar, when none is. The run, the sampler and the close timer go on either way.
     */
    void front(int screens) {
        boolean in = screens > 0;
        if (!placed || away == in) {
            return;
        }
        away = in;
        session.hold(in);
        if (hud != null) {
            // an armed or lit run was disarmed to Waiting: the HUD's meter goes in the same call (SP23); a Running one goes on
            hud.content(content());
        }
        if (!in) {
            int[] at = SprintPlace.settle(running(), x, y, px(wDp), px(hDp), room(), px(Theme.SPRINT_CLEAR_DP), host.rail(), host.quick(), host.bar());
            x = at[0];
            y = at[1];
            host.place(box());
        }
        host.visible(!in);
        if (!in) {
            host.redraw();
        }
    }

    /** True while the panel is up but hidden for one of our screens. */
    boolean hiddenForScreen() {
        return placed && away;
    }

    /** The static Arm of the home card: the drive's overlay, or the line that the drive must run first. */
    static String armNow(SprintMeasure measure, int splitMode, boolean simulated, boolean dev, Back back) {
        if (OpenStart.stopped()) {
            return LINE_STOPPED;
        }
        SprintOverlay o = shared();
        if (o == null || !DriveService.running()) {
            return LINE_DRIVE;
        }
        return o.arm(measure, splitMode, simulated, dev, back);
    }

    // ---- ends

    /** The session ended by any path (close button, result timeout, screen off, Exit, own screen in front): the window goes in the same call. */
    @Override
    public void closed() {
        placed = false;
        resizing = false;
        grown = null;
        gesture.cancel();
        lastKey = null;
        stopFrames();
        host.hide();
        if (hud != null) {
            hud.gone();
        }
    }

    private void stopFrames() {
        if (framing) {
            framing = false;
            host.frames(false);
        }
    }

    /** The drive is ending: the sprint ends and the window goes, whatever the session said (V19). */
    void release() {
        session.listen(null);
        session.teardown();
        gesture.cancel();
        stopFrames();
        host.hide();
        placed = false;
        if (hud != null) {
            hud.gone();
        }
    }

    /** Switches an already-open idle sprint panel (not actively running) to {@code measure} immediately. */
    static void rearmIfIdle(SprintMeasure measure) {
        SprintOverlay o = shared();
        if (o == null || measure == null || !o.session.isOpen()) {
            return;
        }
        SprintRun old = o.session.run();
        if (old == null || old.state() == SprintRun.RUNNING) {
            return;
        }
        SprintMeasure cur = old.measure();
        if (cur.start == measure.start && cur.end == measure.end && cur.unit == measure.unit) {
            return;
        }
        boolean sim = o.session.simulated();
        o.session.close();
        o.session.open(measure, SprintMeasure.SPLIT_AUTO, sim);
        o.lastKey = null;
        o.needleGlide.snap(0);
        o.glideLive = false;
        o.resolve(true);
        o.draw(true);
    }

    /** Hide everything is on: the sprint ends and showing again does not bring it back (O31). */
    void hidden() {
        if (session.isOpen()) {
            session.hide();
        }
    }

    // ---- what the panel shows

    /** The meter look the panel is made for: the Motorsport sweep (SP29 A); it falls back to Lamp strip and the plain speed where it does not fit. */
    int look() {
        return SprintLayout.SWEEP;
    }

    SprintLayout layout() {
        SprintRun run = session.run();
        int rows = run == null ? 0 : run.splitSpeeds().length == 0 ? 0 : run.splitSpeeds().length + 1;
        return SprintLayout.cached(wDp, hDp, density, rows, look(), pod);
    }

    SprintContent content() {
        long now = clock.now();
        SprintContent c = SprintContent.of(session, now, limit, devMode);
        if (!c.read()) {
            needleGlide.snap(c.level);
            glideLive = false;
            return c;
        }
        if (!glideLive) {
            // the meter starts showing a speed: it takes it as it is
            needleGlide.snap(c.level);
            glideLive = true;
        }
        needleGlide.to(c.level, now);
        return c.withLevel(needleGlide.at(now));
    }

    /** One display frame of the glide, asked for through {@link Host#frames} only while the level moves. */
    void frame() {
        if (placed) {
            draw(false);
        }
    }

    /** The rail's limit text for the panel's sign; a change redraws. */
    void limit(String text) {
        String next = text == null ? "" : text;
        if (!next.equals(limit)) {
            limit = next;
            if (placed) {
                draw(true);
            }
        }
    }

    /** What the session tells after each read: a redraw only when what is drawn changed, and a running clock at most every {@link Theme#SPRINT_REDRAW_MS} (O38, O39). */
    @Override
    public void changed() {
        if (placed) {
            draw(false);
        }
    }

    private void draw(boolean force) {
        long now = clock.now();
        SprintContent c = content();
        boolean gliding = needleGlide.active(now);
        if (gliding != framing) {
            framing = gliding;
            host.frames(gliding);
        }
        String key = c.key();
        if (key.equals(lastKey)) {
            return;
        }
        boolean steady = lastKey != null && c.state == lastState && c.state == SprintRun.RUNNING;
        if (!force && steady && now - lastDraw < Theme.SPRINT_REDRAW_MS) {
            return;
        }
        lastKey = key;
        lastState = c.state;
        lastDraw = now;
        host.redraw();
        if (hud != null) {
            hud.content(c);
        }
    }

    // ---- place

    private int px(int dp) {
        return Math.round(dp * density);
    }

    private int[] room() {
        int[] a = host.area();
        return SprintPlace.room(a[0], a[1], px(Theme.SPRINT_ROOM_DP));
    }

    private int freeW() {
        return Math.round(host.area()[0] / density);
    }

    private int freeH() {
        return Math.round(host.area()[1] / density);
    }

    private int[] limits() {
        return pod ? SprintSize.podLimits(freeW(), freeH()) : SprintSize.limits(freeW(), freeH());
    }

    private boolean running() {
        SprintRun r = session.run();
        return r != null && r.state() == SprintRun.RUNNING;
    }

    /** The panel's box in the window's space; the window itself is {@link #windowBox}. */
    int[] box() {
        return new int[] {x, y, px(wDp), px(hDp)};
    }

    private int[] windowBox() {
        return grown != null ? grown : box();
    }

    /** The size and place of the stored record for this window height, the panel cleared of the rail, its sign, the quick button and the bar. */
    private void resolve(boolean fresh) {
        SprintSize.Record r = SprintSize.read(host.stored(), freeW(), freeH());
        tall = SprintSize.tall(freeH());
        wDp = r.w;
        hDp = r.h;
        pod = r.pod;
        areaSeen = host.area();
        int[] at = SprintPlace.place(r, px(wDp), px(hDp), room(), px(Theme.SPRINT_CLEAR_DP), host.rail(), host.quick(), host.bar());
        x = at[0];
        y = at[1];
    }

    /**
     * Every tick and every refresh of the drive: a change of free area uses the other height's record and moves the panel inside at once, even Running; a rail, button or
     * bar that moved moves a panel that is not Running the least that clears it (a Running one is held inside only, the rail being above it); a Simulated run ends when
     * developer mode is off (V26).
     */
    void tick(boolean dev) {
        devMode = dev;
        if (!session.isOpen() || !placed) {
            return;
        }
        if (session.simulated() && !dev) {
            session.hide();
            return;
        }
        int[] a = host.area();
        gesture.area(room(), limits());
        boolean areaChanged = areaSeen == null || a[0] != areaSeen[0] || a[1] != areaSeen[1];
        int[] before = box();
        if (areaChanged) {
            // the other height's record, at once, even Running and even under a finger; a resize goes on inside the new limits (O9, V15)
            int wBefore = wDp;
            int hBefore = hDp;
            if (resizing) {
                int[] c = SprintSize.cut(wDp, hDp, limits());
                wDp = c[0];
                hDp = c[1];
                areaSeen = a;
                if (left) {
                    x = stillRight - px(wDp);
                }
            } else {
                resolveSize();
            }
            int[] in = SprintPlace.inside(x, y, px(wDp), px(hDp), room());
            x = in[0];
            y = in[1];
            if (!gesturing()) {
                int[] at = SprintPlace.settle(running(), x, y, px(wDp), px(hDp), room(), px(Theme.SPRINT_CLEAR_DP), host.rail(), host.quick(), host.bar());
                x = at[0];
                y = at[1];
            }
            if (resizing) {
                grown = growBox();
                panelInWindow();
                host.place(grown);
            }
            if (wBefore != wDp || hBefore != hDp) {
                host.redraw();
            }
        } else if (!gesturing()) {
            int[] at = SprintPlace.settle(running(), x, y, px(wDp), px(hDp), room(), px(Theme.SPRINT_CLEAR_DP), host.rail(), host.quick(), host.bar());
            x = at[0];
            y = at[1];
        }
        int[] now = box();
        if (!resizing && !java.util.Arrays.equals(before, now)) {
            host.place(windowBox());
        }
    }

    private void resolveSize() {
        SprintSize.Record r = SprintSize.read(host.stored(), freeW(), freeH());
        tall = SprintSize.tall(freeH());
        wDp = r.w;
        hDp = r.h;
        pod = r.pod;
        areaSeen = host.area();
    }

    /** Applies an overlay size/shape preset (Small, Medium, Large, or Round pod) to an already-open panel immediately. */
    static void applyPreset() {
        SprintOverlay o = shared();
        if (o == null || !o.session.isOpen() || !o.placed || o.gesturing()) {
            return;
        }
        o.resolve(true);
        o.host.place(o.box());
        o.host.panel(new int[] {0, 0, o.px(o.wDp), o.px(o.hDp)});
        o.host.redraw();
    }

    private boolean gesturing() {
        return gesture.active();
    }

    // ---- touch

    /** A finger went down at {@code viewX}, {@code viewY} in the window's view (what it hits) and at the raw point (how far it moves). */
    void touchDown(int pointer, float rawX, float rawY, float viewX, float viewY) {
        if (!placed) {
            return;
        }
        gesture.area(room(), limits());
        SprintContent c = content();
        gesture.down(pointer, rawX, rawY, hitX(viewX), hitY(viewY), layout(), x, y, c.standing, density);
    }

    /** A point in the window's view as a point in the panel's own box (the window is grown for a resize). */
    private int hitX(float viewX) {
        return Math.round(viewX) - (x - windowBox()[0]);
    }

    private int hitY(float viewY) {
        return Math.round(viewY) - (y - windowBox()[1]);
    }

    /** For a point already in the panel's own frame (the free area at the screen's origin): the raw point stands for the view's. */
    void touchDown(int pointer, float rawX, float rawY) {
        touchDown(pointer, rawX, rawY, rawX - windowBox()[0], rawY - windowBox()[1]);
    }

    void touchMove(int pointer, float rawX, float rawY) {
        if (placed) {
            gesture.move(pointer, rawX, rawY);
        }
    }

    void touchUp(int pointer, float rawX, float rawY, float viewX, float viewY) {
        if (placed) {
            gesture.up(pointer, rawX, rawY, hitX(viewX), hitY(viewY));
        }
    }

    void touchUp(int pointer, float rawX, float rawY) {
        touchUp(pointer, rawX, rawY, rawX - windowBox()[0], rawY - windowBox()[1]);
    }

    /** The finger {@code pointer} went up while another stays down: if it is the gesture's own, the gesture ends with no action (SP22.4). */
    void touchLost(int pointer) {
        if (placed) {
            gesture.lost(pointer);
        }
    }

    void touchCancel() {
        gesture.cancel();
    }

    @Override
    public void close() {
        session.close();
    }

    @Override
    public void app() {
        host.openApp();
    }

    @Override
    public void again() {
        session.again();
        draw(true);
    }

    @Override
    public void setUp() {
        host.setUp();
    }

    @Override
    public void resizeBegin(boolean fromLeft) {
        resizing = true;
        left = fromLeft;
        startW = wDp;
        startH = hDp;
        startBox = box();
        stillRight = x + px(wDp);
        grown = growBox();
        // the window grows once; the panel sits at the still corner inside it
        host.place(grown);
        panelInWindow();
    }

    /** The largest box a resize from the still corner can reach: to the room's far corner, cut to the greatest size. */
    private int[] growBox() {
        int[] room = room();
        int[] lim = limits();
        int maxW = Math.max(px(wDp), Math.min(px(lim[1]), left ? stillRight - room[0] : room[2] - x));
        int maxH = Math.max(px(hDp), Math.min(px(lim[3]), room[3] - y));
        return new int[] {left ? stillRight - maxW : x, y, maxW, maxH};
    }

    @Override
    public void resizeTo(int w, int h) {
        wDp = w;
        hDp = h;
        if (left) {
            x = stillRight - px(wDp);
        }
        panelInWindow();
        host.redraw();
    }

    @Override
    public void resizeEnd(boolean cancelled) {
        if (!resizing) {
            return;
        }
        resizing = false;
        if (cancelled) {
            wDp = startW;
            hDp = startH;
            x = startBox[0];
            y = startBox[1];
        }
        grown = null;
        if (!cancelled) {
            int[] at = SprintPlace.settle(running(), x, y, px(wDp), px(hDp), room(), px(Theme.SPRINT_CLEAR_DP), host.rail(), host.quick(), host.bar());
            x = at[0];
            y = at[1];
        }
        host.place(box());
        host.panel(new int[] {0, 0, px(wDp), px(hDp)});
        host.redraw();
        if (!cancelled) {
            store();
        }
    }

    @Override
    public void moveBegin() {
        startBox = box();
    }

    @Override
    public void moveTo(int nx, int ny) {
        if (!placed) {
            return;
        }
        int[] at = SprintPlace.inside(nx, ny, px(wDp), px(hDp), room());
        x = at[0];
        y = at[1];
        host.place(box());
    }

    @Override
    public void moveEnd(boolean cancelled) {
        if (!placed) {
            return;
        }
        if (cancelled) {
            x = startBox[0];
            y = startBox[1];
        } else {
            int[] at = SprintPlace.settle(running(), x, y, px(wDp), px(hDp), room(), px(Theme.SPRINT_CLEAR_DP), host.rail(), host.quick(), host.bar());
            x = at[0];
            y = at[1];
        }
        host.place(box());
        if (!cancelled) {
            store();
        }
    }

    private void panelInWindow() {
        int[] w = windowBox();
        host.panel(new int[] {x - w[0], y - w[1], px(wDp), px(hDp)});
    }

    /** The new size, shape and place are the record of this window height (the other is not touched). */
    private void store() {
        Map<String, Object> writes = new HashMap<>();
        int[] fine = SprintPlace.fine(x, y, px(wDp), px(hDp), room());
        SprintSize.write(writes, freeH(), new SprintSize.Record(wDp, hDp, fine[0], fine[1], pod));
        host.store(writes);
    }
}
