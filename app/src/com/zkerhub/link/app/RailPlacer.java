package com.zkerhub.link.app;

import android.content.Context;
import android.util.DisplayMetrics;

/**
 * Puts the rail where the stored options say and moves it while it is dragged (DECISIONS S64, S65 G1, G2, S88, S88a, S136). It owns
 * no window params: {@link RailWindow} does. Everything is placed in the free area, the screen less the status bar and the dock, and
 * the maths is {@link RailPlace}: a drag follows the finger from where the rail was, so a rail that was dropped in the middle stays
 * under the finger; a release stores the place in hundredths of a percent, the style and whether it is hidden. With Rail snapping Off
 * the rail stays exactly where it was dropped; the Left and right choice snaps it to a side, and All also to the top or bottom as the
 * flat row. A fling past the left or right edge hides it first. Hiding is visual only: the engine, the chime and the HUD sign keep
 * running (G2), so this class never touches them. The HUD and chime buttons flip their stored switches themselves (S74, S84); the
 * two callbacks are the Settings and Visual buttons. A drop is stored at once and leaves no pill and no history entry (S136a O2).
 */
final class RailPlacer implements RailView.Host {
    private final Context context;
    private final RailWindow window;
    private final AppPrefs prefs;
    private final Runnable onSettings;
    private final Runnable onVisual;
    /** What the Quick tile does: the quick panel opens on Sign beside the rail. Set once the panel's control exists (quick-hub Q2). */
    private Runnable onQuick;
    /** Called when the camera badge pill on the rail is tapped to mute/unmute that camera (S126l). */
    private Runnable onCamMute;
    private long camMuteId;
    /** Called when the speed limit sign (visible or hidden tab) is double-tapped to mark a speed camera. */
    private Runnable onSignDoubleTap;
    private RailView view;
    private boolean dragging;
    /** A drag of the hidden tab, which only slides along an edge. */
    private boolean tabDrag;
    private boolean putUp;
    /** The next settle puts the direction in at once, with no turn: a first put-up, a reveal, a rail turned upright (S145a O1, O3). */
    private boolean snapGrows;
    private int originX;
    private int originY;
    private int lastX;
    private int lastY;
    /** The drag of the rail itself; null for a drag of the tab. */
    private RailDragSession session;
    private final int[] rect = new int[4];
    /** How far the last frame moved the rail from its stored place for the parts that show, in pixels; a drag starts from where the rail is drawn. */
    private int pushed;
    /** The window of a drag of the rail, grown only, from the long-press to the drop; null when no finger drags it (X1a). */
    private int[] dragUnion;
    private Options placed = Options.defaults();

    RailPlacer(Context context, RailWindow window, AppPrefs prefs, Runnable onSettings, Runnable onVisual) {
        this.context = context;
        this.window = window;
        this.prefs = prefs;
        this.onSettings = onSettings;
        this.onVisual = onVisual;
    }

    void attach(RailView v) {
        view = v;
    }

    /** The Quick tile's action: the drive gives it once the quick control is built. */
    void onQuick(Runnable r) {
        onQuick = r;
    }

    /** Callback for toggling mute on the active speed camera from the rail badge (S126l). */
    void onCamMute(Runnable r) {
        onCamMute = r;
    }

    long lastCamMuteId() {
        return camMuteId;
    }

    @Override
    public void camMuteToggle(long cameraId) {
        camMuteId = cameraId;
        if (onCamMute != null) {
            onCamMute.run();
        }
    }

    /** Callback for double-tapping the speed limit sign (visible or hidden tab) to mark a camera. */
    void onSignDoubleTap(Runnable r) {
        onSignDoubleTap = r;
    }

    @Override
    public void signDoubleTap() {
        if (onSignDoubleTap != null) {
            onSignDoubleTap.run();
        }
    }

    private DisplayMetrics screen() {
        return context.getResources().getDisplayMetrics();
    }

    /** The gap between the free area's top or bottom and the nearest visible part of the rail, in pixels (S176b R2, R3). */
    private float gap() {
        return RailPlace.gap(screen().density);
    }

    /** The free area: width, height, then the left and top inset. */
    private int[] area() {
        return window.freeArea();
    }

    /** The window the rail has, or will have when its toggle has turned, in the free area: left, top, width, height. The quick button keeps clear of it (S136a O7). */
    int[] rect() {
        return rect.clone();
    }

    /** True while a finger drags the rail or its tab: the quick panel opened from the rail's tile closes for it. */
    boolean dragging() {
        return dragging;
    }

    /** Shows the stored place, style and hidden state; does nothing while a drag is under the finger. */
    void apply(Options o) {
        placed = o;
        if (dragging) {
            return;
        }
        boolean back = view.isHidden() && !o.hidden;
        view.setHidden(o.hidden, o.side == Options.RIGHT);
        boolean row = o.style == Options.ROW;
        if (RailPlace.turnsUpright(o.style, o.snap)) {
            // A flat row whose edge the choice no longer snaps to turns upright at once, at the same anchor, and is stored (S136a O1)
            int[] a = area();
            int[] d = RailPlace.upright(view.layout(false), view.layout(true), o.xFine, o.yFine, a[0], a[1], gap());
            prefs.setSpot(d[0] * 2 < Options.FINE_MAX ? Options.LEFT : Options.RIGHT, d[0], d[1], d[2], o.hidden);
            placed = prefs.options();
            row = false;
            snapGrows = true;
        }
        view.setRow(row, !putUp || back);
        snapGrows |= !putUp || back;
        putUp = true;
        follow();
    }

    /**
     * Puts the window where the rail is now, in one update: its left, top, width and height together (S96 C2). The head, the sign and
     * the toggle, stays where the place puts it, and the list opens away from it, so the stored place never changes with the motion
     * (S136). While a drag is under the finger the window keeps the finger's place and the toggle circles the sign live as the place
     * changes its side (S179); the list stays shut for the drag and opens again on the settled side.
     */
    void follow() {
        int[] a = area();
        if (view.isHidden()) {
            int w = view.tabWidthPx();
            int h = view.tabHeightPx();
            int x = tabDrag && dragging ? lastX : placed.side == Options.RIGHT ? a[0] - w : 0;
            int y = tabDrag && dragging ? lastY : RailDrag.finePx(prefs.tabFine(placed.yFine), a[1], h);
            place(x, y, w, h);
            return;
        }
        float[] s = dragging ? new float[] {session.x(), session.y()} : RailPlace.anchor(view.layout(placed.style == Options.ROW), placed.xFine,
                placed.yFine, a[0], a[1], gap());
        // The side is decided on every frame, also while the finger is down; during a drag it holds its side inside a band (S179, S179a O1, O8)
        view.settleGrows(dragging, snapGrows, s[0], s[1], a[0], a[1], gap(), Theme.RAIL_SIDE_HYST_DP * screen().density);
        snapGrows = false;
        // A part that shows where the stored place has no room for it moves the rail for as long as it shows; the place is not changed, and a finger's drag is not pushed (S176b R4, R5)
        pushed = dragging ? 0 : view.push(s[1], a[1], gap());
        dragUnion = dragging ? view.dragUnion(dragUnion) : null;
        int[] r = view.frame(s[0], s[1] + pushed, a[0], a[1], dragUnion);
        place(r[0], r[1], r[2], r[3]);
        // The quick button keeps clear of where the rail ends up, so it does not hop while the toggle is on its way (S145)
        int[] settled = view.settledFrame();
        for (int i = 0; i < rect.length; i++) {
            rect[i] = settled[i];
        }
    }

    private void place(int x, int y, int w, int h) {
        rect[0] = x;
        rect[1] = y;
        rect[2] = w;
        rect[3] = h;
        window.placeRail(x, y, w, h);
    }

    /** A tap on the toggle: the list turns round from where it is, and the state is stored (S93, S96 C6, S136). */
    @Override
    public void chevron() {
        prefs.setRailExpanded(view.toggleExpanded());
        follow();
    }

    @Override
    public void hudToggle() {
        prefs.setHudOn(HudToggle.next(prefs.hudOn()));
    }

    @Override
    public void chimeToggle() {
        prefs.setChimeOn(ChimeToggle.next(prefs.chimeOn()));
    }

    /** The Visual button goes the Quick panel's way: the session switch, the engine and the rail follow (S161b O5). */
    @Override
    public void visual() {
        onVisual.run();
    }

    @Override
    public void settings() {
        onSettings.run();
    }

    @Override
    public void quick() {
        if (onQuick != null) {
            onQuick.run();
        }
    }

    @Override
    public void reveal() {
        prefs.setHidden(false);
        apply(prefs.options());
    }

    @Override
    public void dragStart(float rawX, float rawY) {
        dragging = true;
        // A turn on its way ends where it was going, and the drag starts from the place that is drawn (S145a O9)
        view.finishTurn();
        int[] a = area();
        tabDrag = view.isHidden();
        session = null;
        if (tabDrag) {
            originX = rect[0];
            originY = rect[1];
            lastX = originX;
            lastY = originY;
            return;
        }
        // The list shuts while the sign is carried and opens again on the drop (S179)
        view.holdList(true);
        // From where the rail is drawn, whatever the stored place says, so a free rail never jumps on the long-press (S136a, H1)
        session = RailDragSession.begin(placed, view.layout(false), view.layout(true), view.isRow(), a, screen().density, pushed);
        // The move slop counts from where the finger is now, not from where it went down (S176e)
        session.pressed(rawX, rawY);
        // The window takes the drag's one size in this same frame, so the hold needs no move to have it (X1a)
        follow();
    }

    @Override
    public void dragMove(float rawX, float rawY, float startRawX, float startRawY) {
        if (!dragging) {
            return;
        }
        int[] a = area();
        if (tabDrag) {
            lastX = RailDrag.clamp(originX + Math.round(rawX - startRawX), a[0], view.tabWidthPx());
            lastY = RailDrag.clamp(originY + Math.round(rawY - startRawY), a[1], view.tabHeightPx());
            place(lastX, lastY, view.tabWidthPx(), view.tabHeightPx());
            return;
        }
        session.move(rawX, rawY, startRawX, startRawY, a, view.showing());
        view.setRow(session.row(), false);
        follow();
    }

    @Override
    public void dragEnd(float rawX, float rawY, float startRawX, boolean cancelled) {
        if (!dragging) {
            return;
        }
        dragging = false;
        dragUnion = null;
        view.holdList(false);
        if (cancelled) {
            // Nothing half-way is stored (K10): back to the last stored place and style
            session = null;
            apply(placed);
            return;
        }
        DisplayMetrics m = screen();
        int[] a = area();
        int outcome = RailDrag.release(rawX, startRawX, m.widthPixels, m.density);
        if (tabDrag) {
            int side = RailDrag.right(outcome) ? Options.RIGHT : Options.LEFT;
            prefs.setTab(side, RailDrag.fine(lastY, a[1], view.tabHeightPx()));
        } else if (RailDrag.hides(outcome)) {
            // Hide is judged before any snap, and the place and style it comes back to stay as they were (S136a O3)
            prefs.setTab(RailDrag.right(outcome) ? Options.RIGHT : Options.LEFT, session.tabFine(a));
        } else if (session.moved()) {
            int[] d = session.drop(a);
            prefs.setSpot(d[0] * 2 < Options.FINE_MAX ? Options.LEFT : Options.RIGHT, d[0], d[1], d[2], false);
        }
        session = null;
        apply(prefs.options());
    }
}
