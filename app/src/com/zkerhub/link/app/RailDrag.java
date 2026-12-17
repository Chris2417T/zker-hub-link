package com.zkerhub.link.app;

/**
 * The maths of moving and hiding the rail (DECISIONS S64, S65 G1): one gesture, a long-press then a drag. A release whose
 * finger is within the edge zone of the screen, after travelling across by at least the travel distance, hides the rail
 * on that side; any other release snaps it to the nearer of the left and right edges, keeping its height. Pure Java; the
 * sizes come from {@link Theme}. "Nearest edge" means left or right only (G1).
 */
final class RailDrag {
    static final int SNAP_LEFT = 0;
    static final int SNAP_RIGHT = 1;
    static final int HIDE_LEFT = 2;
    static final int HIDE_RIGHT = 3;

    private RailDrag() {
    }

    static boolean hides(int outcome) {
        return outcome == HIDE_LEFT || outcome == HIDE_RIGHT;
    }

    static boolean right(int outcome) {
        return outcome == SNAP_RIGHT || outcome == HIDE_RIGHT;
    }

    /**
     * What a release does. {@code rawX} is where the finger lifted and {@code startX} where the long-press began, both
     * in screen pixels; {@code density} turns the Theme dp into pixels.
     */
    static int release(float rawX, float startX, float screenW, float density) {
        float zone = Theme.HIDE_EDGE_DP * density;
        float travel = Theme.HIDE_TRAVEL_DP * density;
        boolean far = Math.abs(rawX - startX) >= travel;
        if (far && rawX <= zone) {
            return HIDE_LEFT;
        }
        if (far && rawX >= screenW - zone) {
            return HIDE_RIGHT;
        }
        return rawX < screenW / 2 ? SNAP_LEFT : SNAP_RIGHT;
    }

    /** True once the finger has moved past the touch slop, so a press that wanders off before the long-press is no drag. */
    static boolean slipped(float dx, float dy, float density) {
        float slop = Theme.DRAG_SLOP_DP * density;
        return dx * dx + dy * dy > slop * slop;
    }

    /** The rail's top in pixels for a stored share (0 to 100 %) of the room above and below it. */
    static int yPx(int yPct, int screenH, int viewH) {
        int room = Math.max(0, screenH - viewH);
        return Math.round(Math.max(0, Math.min(Theme.PERCENT, yPct)) / (float) Theme.PERCENT * room);
    }

    /** The share for a top in pixels, so a stored place survives a different display size. */
    static int yPct(int yPx, int screenH, int viewH) {
        int room = Math.max(0, screenH - viewH);
        if (room == 0) {
            return 0;
        }
        return Math.max(0, Math.min(Theme.PERCENT, Math.round(yPx * (float) Theme.PERCENT / room)));
    }

    /** The left or top in pixels for a place in hundredths of a percent (0 to 10000) of the room the view leaves (S88). */
    static int finePx(int fine, int screen, int view) {
        int room = Math.max(0, screen - view);
        return Math.round(Math.max(0, Math.min(Options.FINE_MAX, fine)) / (float) Options.FINE_MAX * room);
    }

    /** The place in hundredths of a percent for a left or top in pixels: it comes back to within a pixel, and is 0 when there is no room. */
    static int fine(int px, int screen, int view) {
        int room = Math.max(0, screen - view);
        if (room == 0) {
            return 0;
        }
        return Math.max(0, Math.min(Options.FINE_MAX, Math.round(px * (float) Options.FINE_MAX / room)));
    }

    /**
     * Where the window's top is while the list is {@code currentH} high (S96 C3). The stored share anchors the main sign's top
     * in the room left by the collapsed rail, so opening or closing never changes the stored share. Near the bottom edge the
     * window moves up only as far as it needs to stay on the screen, and only while it is taller than it was.
     */
    static int anchoredY(int yPct, int screenH, int collapsedH, int currentH) {
        return Math.min(yPx(yPct, screenH, collapsedH), Math.max(0, screenH - currentH));
    }

    /** Pulls a dragged top-left corner onto the screen so no part of the view is lost. */
    static int clamp(int v, int screen, int view) {
        return Math.max(0, Math.min(Math.max(0, screen - view), v));
    }
}
