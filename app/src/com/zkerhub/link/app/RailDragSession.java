package com.zkerhub.link.app;

/**
 * One drag of the free rail, from the long-press to the release (DECISIONS S65 G1, S88, S88a, S136a), with no View and no window so
 * a plain JVM test can drive it with a finger. It starts from where the rail is drawn, whatever the stored place says, so a free
 * rail never jumps on the long-press; the main sign follows the finger by how far it moved. The snapping choice is the one in force
 * when the drag began: a change made meanwhile applies from the next drop (S136a). Every judgement is made on points that the style
 * change cannot move (see {@link RailPlace}), so the style cannot flip itself.
 */
final class RailDragSession {
    private final RailLayout up;
    private final RailLayout row;
    private final int snap;
    private final float density;
    private final float gap;
    private final float originSx;
    private final float originSy;
    private float sx;
    private float sy;
    private boolean liveRow;
    private int decision = RailPlace.FREE;
    /** The highest and lowest the sign may be while the parts that show are on screen: they only tighten, within a style, and never past the sign's place now, so it never moves under the finger (S176b R5, S176d). */
    private float lo;
    private float hi;
    private boolean limited;
    private boolean moved;
    private boolean pressedAt;
    private float pressX;
    private float pressY;

    /**
     * @param anchorX the main sign's centre where the rail is drawn now, in the free area
     * @param rowNow whether the flat row is showing now
     */
    RailDragSession(RailLayout up, RailLayout row, int snap, float density, float anchorX, float anchorY, boolean rowNow) {
        this.up = up;
        this.row = row;
        this.snap = snap;
        this.density = density;
        gap = RailPlace.gap(density);
        originSx = anchorX;
        originSy = anchorY;
        sx = anchorX;
        sy = anchorY;
        liveRow = rowNow;
    }

    /**
     * The drag of a rail stored as {@code placed}: it starts from where the rail is drawn, from its stored shares and the style
     * showing, moved by {@code pushed} pixels for the parts that show, whatever the side says (S136a, refuter 172 H1; S176b R4).
     */
    static RailDragSession begin(Options placed, RailLayout up, RailLayout row, boolean rowNow, int[] area, float density, int pushed) {
        float[] s = RailPlace.anchor(rowNow ? row : up, placed.xFine, placed.yFine, area[0], area[1], RailPlace.gap(density));
        return new RailDragSession(up, row, placed.snap, density, s[0], s[1] + pushed, rowNow);
    }

    /** Where the finger was when the long-press was recognised: the move slop is measured from here, so drift before it is no move (S176e). */
    void pressed(float rawX, float rawY) {
        pressedAt = true;
        pressX = rawX;
        pressY = rawY;
    }

    /**
     * The finger is at {@code rawX}, {@code rawY} on the screen, and went down at {@code startRawX}, {@code startRawY}; {@code area}
     * is the free area's width, height, left and top. Puts the sign where the finger has taken it, whole inside the area, and judges
     * the style the drag shows. {@code showing} is what the rail shows now: the off icons' bits, whether a list is out, and the way
     * the list opens in the column and in the row (S176b R4, R5).
     */
    void move(float rawX, float rawY, float startRawX, float startRawY, int[] area, int[] showing) {
        float baseX = pressedAt ? pressX : startRawX;
        float baseY = pressedAt ? pressY : startRawY;
        moved |= Math.hypot(rawX - baseX, rawY - baseY) >= Theme.RAIL_MOVE_SLOP_DP * density;
        float wantX = originSx + (rawX - baseX);
        float wantY = originSy + (rawY - baseY);
        boolean was = liveRow;
        // The sides are the upright rail's, and the height is the finger's: neither moves when the style changes
        int left = RailPlace.clampedLeft(up, wantX, area[0]);
        decision = RailPlace.decide(snap, liveRow, rawY - area[3], left, left + Math.round(up.widthAt(0)), area[0], area[1], Theme.SNAP_ZONE_DP * density,
                Theme.SNAP_LEAVE_DP * density);
        liveRow = RailPlace.row(decision);
        RailLayout l = liveRow ? row : up;
        float[] c = RailPlace.clamp(l, wantX, wantY, area[0], area[1], gap);
        float[] lim = RailPlace.limits(l, liveRow ? showing[3] : showing[2], showing[0], showing[1] != 0, area[1], gap);
        // The first judgement, and the first after the style changes, sets the limits; later ones only tighten them, never past where the sign is now
        boolean same = limited && liveRow == was;
        lo = same ? Math.min(Math.max(lo, lim[0]), sy) : limited ? lim[0] : Math.min(lim[0], sy);
        hi = same ? Math.max(Math.min(hi, lim[1]), sy) : limited ? lim[1] : Math.max(lim[1], sy);
        limited = true;
        sx = c[0];
        sy = Math.max(lo, Math.min(hi, c[1]));
    }

    /** The main sign's centre now, in the free area. */
    float x() {
        return sx;
    }

    float y() {
        return sy;
    }

    /** True while the drag shows the flat row. */
    boolean row() {
        return liveRow;
    }

    /** True once the finger has gone {@code Theme.RAIL_MOVE_SLOP_DP} from where the long-press was recognised, and from then on: a release before that stores nothing (S176b R5, S176d). */
    boolean moved() {
        return moved;
    }

    /** What a release here would do: a {@link RailPlace} decision. */
    int decision() {
        return decision;
    }

    /** What a release here stores: {x, y, style} in hundredths of a percent of the room (S136a). The place drawn, or the edge when the ring itself is at its own top or bottom limit, within a pixel (S176d). */
    int[] drop(int[] area) {
        RailLayout l = liveRow ? row : up;
        float top = RailPlace.topLimit(l, gap);
        float bottom = RailPlace.bottomLimit(l, area[1], gap);
        float y = Math.round(sy - top) <= 1 ? top : Math.round(bottom - sy) <= 1 ? bottom : sy;
        return RailPlace.drop(decision, up, row, sx, y, area[0], area[1], gap);
    }

    /** The share a hidden tab keeps for its height: the head's top in the room the collapsed upright rail leaves; the top or bottom when the sign is held at its own highest or lowest place (S176d). */
    int tabFine(int[] area) {
        if (limited && Math.round(sy - lo) <= 1) {
            return 0;
        }
        if (limited && Math.round(hi - sy) <= 1) {
            return Options.FINE_MAX;
        }
        return RailDrag.fine(Math.round(sy - (liveRow ? row : up).signCy[0]), area[1], Math.round((liveRow ? row : up).windowHeightAt(0)));
    }
}
