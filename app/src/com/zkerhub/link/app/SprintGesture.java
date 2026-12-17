package com.zkerhub.link.app;

/**
 * What one finger does on the sprint panel (SP7, SP8, designer-02 section 3): where it goes down decides what the touch is until it lifts. Close and App (a lift inside the
 * button grown by the slop acts, whatever the finger did between; it never turns into a drag), a bottom handle (a resize from the opposite still corner, in grid steps
 * with a dead band), Again or Set up (a tap), anywhere else (a move after the slop, no hold). A second finger is ignored. Nothing here looks at gear or speed.
 * What a finger hits is judged at its point in the panel's own box (SP26.1); how far it moved is raw screen pixels, so the window changing under the finger changes nothing. Pure Java.
 */
final class SprintGesture {
    /** What the touch asks of the panel's owner. */
    interface Out {
        void close();

        void app();

        void again();

        void setUp();

        /** A resize begins: the window grows once to the largest box it can reach; {@code left} is the bottom-left handle, which keeps the top-right corner still. */
        void resizeBegin(boolean left);

        /** The panel is now {@code wDp} by {@code hDp}. */
        void resizeTo(int wDp, int hDp);

        void resizeEnd(boolean cancelled);

        void moveBegin();

        /** The panel's left and top in pixels, as the finger has it; the owner holds it inside the room. */
        void moveTo(int x, int y);

        void moveEnd(boolean cancelled);
    }

    private static final int IDLE = 0;
    private static final int CLOSE = 1;
    private static final int GRIP = 2;
    private static final int BUTTON_AGAIN = 3;
    private static final int BUTTON_SET_UP = 4;
    private static final int WAIT = 5;
    private static final int MOVING = 6;
    private static final int RESIZING = 7;
    private static final int BUTTON_APP = 8;

    private final Out out;
    private int state = IDLE;
    private int id;
    private SprintLayout layout;
    private float density;
    /** The panel's box at the down, in pixels. */
    private int px;
    private int py;
    private int pw;
    private int ph;
    private boolean buttons;
    /** The room (left, top, right, bottom) in pixels and the limits (least width, greatest width, least height, greatest height) in dp, kept up to date by {@link #area}. */
    private int[] room;
    private int[] limits;
    private float downX;
    private float downY;
    private boolean left;
    private float offX;
    private float offY;
    private int curW;
    private int curH;
    /** The size last given to the owner. */
    private int sentW;
    private int sentH;

    SprintGesture(Out out) {
        this.out = out;
    }

    /** True while a finger is down on the panel. */
    boolean active() {
        return state != IDLE;
    }

    /** The room and the limits of this moment: a change of free area mid-gesture reaches the gesture at once (O9). */
    void area(int[] roomPx, int[] limitsDp) {
        room = roomPx.clone();
        limits = limitsDp.clone();
    }

    /**
     * A finger went down at the raw point, which is {@code hitX}, {@code hitY} in the panel's own box. {@code l} is the panel's layout, {@code x}, {@code y} its box in pixels, {@code standing} whether Again and Set up are offered.
     * A second finger while one is down is ignored.
     */
    void down(int pointer, float rawX, float rawY, int hitX, int hitY, SprintLayout l, int x, int y, boolean standing, float dens) {
        if (state != IDLE) {
            return;
        }
        if (!l.inShape(hitX, hitY)) {
            return;
        }
        id = pointer;
        layout = l;
        density = dens;
        px = x;
        py = y;
        pw = l.w;
        ph = l.h;
        buttons = standing;
        downX = rawX;
        downY = rawY;
        int lx = hitX;
        int ly = hitY;
        curW = l.wDp;
        curH = l.hDp;
        sentW = l.wDp;
        sentH = l.hDp;
        if (inside(l.close, lx, ly, 0)) {
            state = CLOSE;
        } else if (inside(l.app, lx, ly, 0)) {
            state = BUTTON_APP;
        } else if (inside(l.gripLeft, lx, ly, 0) || inside(l.gripRight, lx, ly, 0)) {
            left = inside(l.gripLeft, lx, ly, 0);
            // the finger holds the handle where it was taken: the corner follows it by that offset
            offX = rawX - (px + (left ? 0 : pw));
            offY = rawY - (py + ph);
            state = GRIP;
        } else if (standing && inside(l.again, lx, ly, 0)) {
            state = BUTTON_AGAIN;
        } else if (standing && inside(l.setUp, lx, ly, 0)) {
            state = BUTTON_SET_UP;
        } else {
            state = WAIT;
        }
    }

    void move(int pointer, float rawX, float rawY) {
        if (state == IDLE || pointer != id) {
            return;
        }
        float dx = rawX - downX;
        float dy = rawY - downY;
        if (state == GRIP) {
            if (far(dx, dy, Theme.SPRINT_RESIZE_SLOP_DP)) {
                state = RESIZING;
                out.resizeBegin(left);
                resize(rawX, rawY);
            }
        } else if (state == RESIZING) {
            resize(rawX, rawY);
        } else if (state == WAIT) {
            if (far(dx, dy, Theme.SPRINT_MOVE_SLOP_DP)) {
                state = MOVING;
                out.moveBegin();
                out.moveTo(px + Math.round(dx), py + Math.round(dy));
            }
        } else if (state == MOVING) {
            out.moveTo(px + Math.round(dx), py + Math.round(dy));
        }
    }

    void up(int pointer, float rawX, float rawY, int hitX, int hitY) {
        if (state == IDLE || pointer != id) {
            return;
        }
        int was = state;
        state = IDLE;
        int lx = hitX;
        int ly = hitY;
        int slop = Math.round(Theme.SPRINT_CLOSE_SLOP_DP * density);
        if (was == CLOSE) {
            if (inside(layout.close, lx, ly, slop)) {
                out.close();
            }
        } else if (was == BUTTON_APP) {
            if (inside(layout.app, lx, ly, slop)) {
                out.app();
            }
        } else if (was == BUTTON_AGAIN) {
            if (inside(layout.again, lx, ly, slop)) {
                out.again();
            }
        } else if (was == BUTTON_SET_UP) {
            if (inside(layout.setUp, lx, ly, slop)) {
                out.setUp();
            }
        } else if (was == RESIZING) {
            out.resizeEnd(false);
        } else if (was == MOVING) {
            out.moveEnd(false);
        }
    }

    /** The gesture's own finger went up under a second one: it ends cancelled, so a close, a button or a lift does nothing (SP22.4). */
    void lost(int pointer) {
        if (state != IDLE && pointer == id) {
            cancel();
        }
    }

    /** The touch was taken away: a resize or a move ends, cancelled; nothing else happens. */
    void cancel() {
        int was = state;
        state = IDLE;
        if (was == RESIZING) {
            out.resizeEnd(true);
        } else if (was == MOVING) {
            out.moveEnd(true);
        }
    }

    private void resize(float rawX, float rawY) {
        int step = Theme.SPRINT_STEP_DP;
        int[] lim = limits;
        double wantW = (left ? px + pw - (rawX - offX) : (rawX - offX) - px) / density;
        double wantH = ((rawY - offY) - py) / density;
        // the room holds both heights: the panel cannot grow past its far edges
        double roomW = (left ? px + pw - room[0] : room[2] - px) / density;
        double roomH = (room[3] - py) / density;
        double hiW = Math.min(lim[1], Math.floor(roomW / step) * step);
        double hiH = Math.min(lim[3], Math.floor(roomH / step) * step);
        if (layout.pod) {
            int hi = (int) Math.max(lim[0], Math.min(hiW, hiH));
            int s = stepTo(curW, Math.max(wantW, wantH), lim[0], hi);
            curW = s;
            curH = s;
        } else {
            curW = stepTo(curW, wantW, lim[0], (int) Math.max(lim[0], hiW));
            curH = stepTo(curH, wantH, lim[2], (int) Math.max(lim[2], hiH));
        }
        if (curW != sentW || curH != sentH) {
            sentW = curW;
            sentH = curH;
            out.resizeTo(curW, curH);
        }
    }

    /** The grid value for {@code want}, changed from {@code cur} only when it is a half step and the dead band past it (a shaking finger does not flicker). */
    static int stepTo(int cur, double want, int lo, int hi) {
        int step = Theme.SPRINT_STEP_DP;
        double w = Math.max(lo, Math.min(hi, want));
        if (Math.abs(w - cur) >= step / 2.0 + Theme.SPRINT_DEAD_DP) {
            return SprintSize.snap((int) Math.round(w), lo, hi);
        }
        return cur;
    }

    private boolean far(float dx, float dy, int dp) {
        float s = dp * density;
        return dx * dx + dy * dy >= s * s;
    }

    private static boolean inside(int[] b, int x, int y, int grow) {
        return b != null && x >= b[0] - grow && x < b[0] + b[2] + grow && y >= b[1] - grow && y < b[1] + b[3] + grow;
    }
}
