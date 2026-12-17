package com.zkerhub.link.app;

/**
 * Where a free rail sits and what a drop does (DECISIONS S88, S88a, S136, S136a). Pure Java, in pixels of the free area (the
 * screen less the status bar and the dock): no View, no window, so a plain JVM test can drive it.
 *
 * <p>A place is the <b>head</b>: the main sign and the toggle, which never move when the list opens (S136). The stored x and y are
 * shares (hundredths of a percent) of the room the collapsed head leaves in the free area, and the anchor is the main sign's centre. The list opens from the
 * toggle: down (or right, in a row) when it fits whole in the free area, otherwise up (or left); never split (S136a O4, O5). The toggle is
 * on the side the list opens to and circles the sign when that changes (S145); the stored place is the sign's centre worked out with the toggle after
 * it, so the toggle's side never moves the sign (S145a O11).
 *
 * <p>A drop is judged on points that the style change cannot move (S136a): the finger's height for the top and bottom, and the
 * upright rail's own sides for left and right. The edge distance is inclusive: a rail or a finger exactly one zone from an edge is
 * inside the zone.
 */
final class RailPlace {
    static final int FREE = 0;
    static final int LEFT = 1;
    static final int RIGHT = 2;
    static final int TOP = 3;
    static final int BOTTOM = 4;

    private RailPlace() {
    }

    /**
     * What a drop does. {@code sideLeft} and {@code sideRight} are the upright rail's left and right edges, {@code fingerY} is the
     * finger's height in the free area. Off never snaps; the left and right choice snaps to a side; All also snaps to the top or the
     * bottom, the nearer edge winning at a corner and left or right winning a tie. {@code wasRow} (the style the drag shows now)
     * widens the top and bottom zone by {@code leave}, so a finger on the boundary does not flicker the style.
     */
    static int decide(int snap, boolean wasRow, float fingerY, float sideLeft, float sideRight, float areaW, float areaH, float zone,
            float leave) {
        if (snap == Options.SNAP_OFF) {
            return FREE;
        }
        float dLeft = sideLeft;
        float dRight = areaW - sideRight;
        float dSide = Math.min(dLeft, dRight);
        boolean inSide = dSide <= zone;
        int side = dRight < dLeft ? RIGHT : LEFT;
        if (snap == Options.SNAP_SIDES) {
            return inSide ? side : FREE;
        }
        float dTop = fingerY;
        float dBottom = areaH - fingerY;
        float dEdge = Math.min(dTop, dBottom);
        boolean inEdge = dEdge <= zone + (wasRow ? leave : 0);
        if (inSide && inEdge) {
            return dEdge < dSide ? (dTop <= dBottom ? TOP : BOTTOM) : side;
        }
        if (inEdge) {
            return dTop <= dBottom ? TOP : BOTTOM;
        }
        return inSide ? side : FREE;
    }

    /** True for a decision that shows the flat row. */
    static boolean row(int decision) {
        return decision == TOP || decision == BOTTOM;
    }

    /**
     * The window's rectangle {x, y, width, height} for a layout with its list {@code p} open and growing {@code grow}, the main sign's
     * centre at {@code sx}, {@code sy}. The toggle is on the side the list opens to (S145), so the head starts further from the sign
     * when it is before it; the sign's own place is the same either way.
     */
    static float[] rect(RailLayout l, float p, int grow, float sx, float sy) {
        float x = sx - (l.isRow() ? l.signOffset(grow) + l.headOffset(p, grow) : l.signCx[0]);
        float y = sy - (l.isRow() ? l.signCy[0] : l.signOffset(grow) + l.headOffset(p, grow));
        return new float[] {x, y, l.widthAt(p), l.windowHeightAt(p)};
    }

    /**
     * The window while the toggle circles the sign on {@code side} (+1 right or below, -1 left or above): both collapsed heads and
     * the toggle's box at the far point of the half circle, so it is one rectangle for the whole motion and nothing is clipped.
     */
    static float[] arcRect(RailLayout l, float sx, float sy, int side) {
        boolean row = l.isRow();
        int after = row ? RailLayout.RIGHT : RailLayout.DOWN;
        int before = row ? RailLayout.LEFT : RailLayout.UP;
        float[] r = union(rect(l, 0, after, sx, sy), rect(l, 0, before, sx, sy));
        float far = side * l.toggleRadius();
        float half = l.chevronH / 2;
        float[] box = row ? new float[] {sx - half, sy + far - half, l.chevronH, l.chevronH} : new float[] {sx + far - half, sy - half, l.chevronH, l.chevronH};
        return union(r, box);
    }

    /**
     * Which side of the sign the toggle circles on: the screen-inner side (S145b), judged in the free area (S145a O12): right in the
     * left half, left in the right half, below for a row in the top half and above in the bottom half; exactly in the middle it is
     * right or below (O4). 0 when the window that holds the whole half circle would not be on the screen, and the turn is then made
     * without a motion, so nothing is ever drawn off the screen (S145a O10).
     */
    static int arcSide(RailLayout l, float sx, float sy, float areaW, float areaH, float gap) {
        float at = l.isRow() ? sy : sx;
        float len = l.isRow() ? areaH : areaW;
        int side = at * 2 <= len ? 1 : -1;
        float[] r = arcRect(l, sx, sy, side);
        // The room the rail leaves empty above and below its ring may be off the free area (S176b R7), but the toggle may not: its half
        // circle is on the screen from end to end of it, at every size step (S176d)
        float reach = l.toggleRadius();
        float half = l.chevronH / 2;
        float above = l.isRow() ? Math.max(0, -side * reach) : reach;
        float below = l.isRow() ? Math.max(0, side * reach) : reach;
        boolean on = Math.round(r[0]) >= 0 && Math.round(r[0] + r[2]) <= areaW && Math.round(sy - above - half) >= 0 && Math.round(sy + below + half) <= areaH;
        return on ? side : 0;
    }

    /**
     * What the owner decides when the rail has settled: upright grow, row grow, upright arc side, row arc side. The pure rule, with no
     * history, so the same place always gives the same answer (S179a O2).
     */
    static int[] decision(RailLayout up, RailLayout row, float sx, float sy, float areaW, float areaH, float gap) {
        return new int[] {grow(up, sx, sy, areaW, areaH), grow(row, sx, sy, areaW, areaH), arcSide(up, sx, sy, areaW, areaH, gap),
            arcSide(row, sx, sy, areaW, areaH, gap)};
    }

    /** The same while a finger drags the rail: the grow directions keep their side unless {@link #growLive} moves them, from the ones the rail has now. */
    static int[] decisionLive(int curUp, int curRow, RailLayout up, RailLayout row, float sx, float sy, float areaW, float areaH, float gap, float hyst) {
        return new int[] {growLive(up, curUp, sx, sy, areaW, areaH, hyst), growLive(row, curRow, sx, sy, areaW, areaH, hyst), arcSide(up, sx, sy, areaW, areaH, gap),
            arcSide(row, sx, sy, areaW, areaH, gap)};
    }

    /**
     * Hands the side the owner decides to the turns, on every frame: while a finger drags the rail the live one from the sides it is on, else the pure
     * one, and with {@code snap} with no motion. Nothing of it waits for the drop (S179, S179a O8).
     */
    static void settle(RailTurns turns, boolean dragging, boolean snap, RailLayout up, RailLayout row, float sx, float sy, float areaW, float areaH, float gap,
            float hyst) {
        int[] d = dragging ? decisionLive(turns.up.dir(), turns.row.dir(), up, row, sx, sy, areaW, areaH, gap, hyst) : decision(up, row, sx, sy, areaW, areaH, gap);
        if (snap) {
            turns.snap(d[0], d[1]);
        } else {
            turns.decide(d[0], d[1], d[2], d[3]);
        }
    }

    /**
     * The rectangle of what is showing at style progress {@code s} (0 upright, 1 flat row) with the list {@code p} open: the settled one,
     * or with {@code moving} the one that holds a toggle's whole half circle while it is on its way (S145), and both styles while the
     * style turns.
     */
    static float[] bounds(float s, float p, RailLayout up, RailTurn upTurn, RailLayout row, RailTurn rowTurn, float sx, float sy, boolean moving) {
        float[] r = null;
        if (s < 1) {
            r = rectOf(up, upTurn, p, sx, sy, moving);
        }
        if (s > 0) {
            float[] w = rectOf(row, rowTurn, p, sx, sy, moving);
            r = r == null ? w : union(r, w);
        }
        return r;
    }

    private static float[] rectOf(RailLayout l, RailTurn turn, float p, float sx, float sy, boolean moving) {
        return moving && turn.active() ? arcRect(l, sx, sy, turn.side()) : rect(l, p, turn.dir(), sx, sy);
    }

    /**
     * The window for a whole drag (X1a): left, top, width and height in whole pixels, with the sign's centre at 0, 0. It holds the collapsed head on
     * either side in the column, the row and the mirrored row, the toggle's whole half circle on both sides, and all of it grown by {@code peak}, the head's largest hold-ready swell, so
     * nothing the drag shows is clipped and the window never needs another size. It only grows: {@code prev} (null at the start of a drag) is kept
     * whole, so a layout that changes mid-drag can enlarge it once and nothing shrinks it.
     */
    static int[] dragUnion(RailLayout up, RailLayout row, RailLayout mirror, float peak, int[] prev) {
        float[] u = null;
        for (RailLayout l : new RailLayout[] {up, row, mirror}) {
            for (int side = -1; side <= 1; side += 2) {
                float[] a = arcRect(l, 0, 0, side);
                u = u == null ? a : union(u, a);
            }
        }
        u = union(u, new float[] {u[0] * peak, u[1] * peak, u[2] * peak, u[3] * peak});
        int left = (int) Math.floor(u[0]);
        int top = (int) Math.floor(u[1]);
        int right = (int) Math.ceil(u[0] + u[2]);
        int bottom = (int) Math.ceil(u[1] + u[3]);
        if (prev != null) {
            left = Math.min(left, prev[0]);
            top = Math.min(top, prev[1]);
            right = Math.max(right, prev[0] + prev[2]);
            bottom = Math.max(bottom, prev[1] + prev[3]);
        }
        return new int[] {left, top, right - left, bottom - top};
    }

    /**
     * Where the drag window {@code u} (from {@link #dragUnion}) is with the sign's centre at {@code sx}, {@code sy}: left, top, width, height. The size is
     * always {@code u}'s; only the position moves, rounded, and it stops at the free area's edges, so the sign then moves inside the window instead
     * (X1b).
     */
    static int[] dragWindow(int[] u, float sx, float sy, int areaW, int areaH) {
        int x = Math.max(0, Math.min(Math.round(sx) + u[0], areaW - u[2]));
        int y = Math.max(0, Math.min(Math.round(sy) + u[1], areaH - u[3]));
        return new int[] {x, y, u[2], u[3]};
    }

    /** The rectangle holding both. */
    static float[] union(float[] a, float[] b) {
        float x = Math.min(a[0], b[0]);
        float y = Math.min(a[1], b[1]);
        float r = Math.max(a[0] + a[2], b[0] + b[2]);
        float bottom = Math.max(a[1] + a[3], b[1] + b[3]);
        return new float[] {x, y, r - x, bottom - y};
    }

    /**
     * Which way the list opens, a function of the main sign's place alone, so it is the same whichever head it is worked out with
     * and never changes during a motion (S145a). The toggle is on the side the list opens to, so the room after the sign counts the
     * toggle below it and the room before it the toggle above it. Upright: down when the whole list fits below, else up when there
     * is more room above. A row opens on both sides at once, so its answer is which side the buttons take: after the head (right)
     * when both sides fit, else the way that overflows the screen less, and never before the head when that head would leave the
     * screen. {@code l} is the row with its buttons after the head.
     */
    static int grow(RailLayout l, float sx, float sy, float areaW, float areaH) {
        if (l.isRow()) {
            return RailLayout.grow(true, sx - l.signOffset(RailLayout.LEFT) >= 0 && rowOver(l, sx, areaW, true) < rowOver(l, sx, areaW, false));
        }
        float roomAfter = room(l, RailLayout.DOWN, sx, sy, areaW, areaH);
        return RailLayout.grow(false, roomAfter < l.listLen() && room(l, RailLayout.UP, sx, sy, areaW, areaH) > roomAfter);
    }

    /** How far a row overflows the free area sideways with its buttons before the head ({@code mirror}) or after it. */
    private static float rowOver(RailLayout l, float sx, float areaW, boolean mirror) {
        float[] free = rowFree(l, sx, areaW, mirror);
        return Math.max(0, -free[0]) + Math.max(0, -free[1]);
    }

    /** The free length left on the left and on the right of a row with its buttons before the head ({@code mirror}) or after it: negative where it overflows. */
    private static float[] rowFree(RailLayout l, float sx, float areaW, boolean mirror) {
        float start = sx - l.signOffset(mirror ? RailLayout.LEFT : RailLayout.RIGHT);
        float end = areaW - (start + l.headLen());
        return mirror ? new float[] {start - l.after, end - l.before} : new float[] {start - l.before, end - l.after};
    }

    /**
     * The room the list has on the side {@code dir}, in pixels: below the head or above the toggle in the column; in the row the free length
     * left beyond the open list (negative by how far it overflows, when it does not fit). {@code l} is the row with its buttons after the head.
     */
    private static float room(RailLayout l, int dir, float sx, float sy, float areaW, float areaH) {
        if (l.isRow()) {
            float[] free = rowFree(l, sx, areaW, RailLayout.before(dir));
            return Math.min(free[0], free[1]);
        }
        return RailLayout.before(dir) ? sy - l.signOffset(RailLayout.UP) : areaH - (sy - l.signOffset(RailLayout.DOWN) + l.headLen());
    }

    /**
     * As {@link #grow} while a finger drags the rail (S179a O1): the side {@code cur} it is on changes only when the pure rule picks the other
     * and that side's room beats this one's by {@code hyst} pixels, so the toggle does not flicker at a boundary. A row that would leave the
     * screen before the head is not held there. At a drop the pure rule decides (O2).
     */
    static int growLive(RailLayout l, int cur, float sx, float sy, float areaW, float areaH, float hyst) {
        int want = grow(l, sx, sy, areaW, areaH);
        if (want == cur) {
            return cur;
        }
        boolean off = l.isRow() && RailLayout.before(cur) && sx - l.signOffset(cur) < 0;
        // a row side that fits counts as no room short (the pure rule takes the after side whenever it fits, so spare length on the held side is no reason to stay)
        float held = room(l, cur, sx, sy, areaW, areaH);
        return off || room(l, want, sx, sy, areaW, areaH) - (l.isRow() ? Math.min(0, held) : held) >= hyst ? want : cur;
    }

    /** The gap in pixels between the free area's top or bottom and the nearest visible part of the rail at rest: the Theme dp at the screen's density, not scaled by the size step (S176b R2, R3). */
    static float gap(float density) {
        return Theme.RAIL_TOP_GAP_DP * density;
    }

    /** How far the main sign's ring reaches from its centre at rest: the part that is always shown (effects and glow are not counted). */
    static float ringR(RailLayout l) {
        return SignRenderer.diameterOf(l.signBox[0]) * Theme.RING_OUTER;
    }

    /** How far the collapsed upright head may overhang the left or right edge: the empty invisible room beside the resting ring. */
    static float roomSide(RailLayout l) {
        return l.isRow() ? 0 : Math.max(0, l.signCx[0] - ringR(l));
    }

    /** Horizontal span including the invisible left/right overhang beside the ring so the ring can sit flush against the left/right edge. */
    static int spanX(RailLayout l, int areaW) {
        return areaW + 2 * Math.round(roomSide(l));
    }

    /** How far the collapsed head may stand above the free area at the highest place: the empty room over the ring less the gap (S176b R2, R7). */
    static float roomTop(RailLayout l, float gap) {
        return Math.max(0, l.signCy[0] - ringR(l) - gap);
    }

    /** How far the collapsed head may stand below the free area at the lowest place: the empty room under the ring less the gap (S176b R3, R7). */
    static float roomBottom(RailLayout l, float gap) {
        return Math.max(0, headSize(l)[1] - l.signCy[0] - ringR(l) - gap);
    }

    /** The share maths' room: the free area and the two overhangs, in whole pixels. Shares map onto this, so the top stays the top (S176b R10). */
    static int span(RailLayout l, int areaH, float gap) {
        return areaH + Math.round(roomTop(l, gap)) + Math.round(roomBottom(l, gap));
    }

    /** The main sign's highest centre with nothing but the ring shown: the ring is the gap below the free area's top. */
    static float topLimit(RailLayout l, float gap) {
        return l.signCy[0] - Math.round(roomTop(l, gap));
    }

    /** The main sign's lowest centre with nothing but the ring shown: the ring is the gap above the free area's bottom. */
    static float bottomLimit(RailLayout l, int areaH, float gap) {
        return areaH + Math.round(roomBottom(l, gap)) - Math.round(headSize(l)[1]) + l.signCy[0];
    }

    /**
     * How far the topmost part that shows reaches above the main sign's centre: the ring at rest, the toggle when it is above the sign, an
     * off icon that shows, the whole box of a row or the list above a column while a list is out. {@code icons} has a bit per
     * {@link RailOffIcons} icon that shows (S176b R2, R4).
     */
    static float above(RailLayout l, int grow, int icons, boolean open) {
        float a = ringR(l);
        if (l.isRow()) {
            for (int i = 0; i < RailOffIcons.COUNT; i++) {
                if ((icons >> i & 1) != 0) {
                    a = Math.max(a, l.signAcross() - l.iconAcross(i) + l.iconSize / 2);
                }
            }
            return open ? Math.max(a, l.signCy[0]) : a;
        }
        if (RailLayout.before(grow)) {
            return open ? Math.max(a, l.signOffset(grow)) + l.listLen() : Math.max(a, l.toggleReach());
        }
        return icons != 0 ? Math.max(a, l.iconDistance() + l.iconSize / 2) : a;
    }

    /** The same below the centre: the ring at rest, the toggle when it is below the sign, an icon that shows, the list that is out (S176b R3, R4). */
    static float below(RailLayout l, int grow, int icons, boolean open) {
        float b = ringR(l);
        if (l.isRow()) {
            for (int i = 0; i < RailOffIcons.COUNT; i++) {
                if ((icons >> i & 1) != 0) {
                    b = Math.max(b, l.iconAcross(i) - l.signAcross() + l.iconSize / 2);
                }
            }
            return open ? Math.max(b, l.windowHeightAt(0) - l.signCy[0]) : b;
        }
        if (RailLayout.before(grow)) {
            return icons != 0 ? Math.max(b, l.iconDistance() + l.iconSize / 2) : b;
        }
        return open ? Math.max(b, l.headLen() - l.signOffset(grow)) + l.listLen() : Math.max(b, l.toggleReach());
    }

    /** The main sign's highest and lowest centre while these parts show: the limits of the ring alone, tightened by what shows (S176b R4). */
    static float[] limits(RailLayout l, int grow, int icons, boolean open, int areaH, float gap) {
        // With only the ring showing the limits are the stored range's own, so a rail at rest is never moved by a rounding
        float a = above(l, grow, icons, open);
        float b = below(l, grow, icons, open);
        float ring = ringR(l);
        return new float[] {a > ring ? Math.max(topLimit(l, gap), gap + a) : topLimit(l, gap),
            b > ring ? Math.min(bottomLimit(l, areaH, gap), areaH - gap - b) : bottomLimit(l, areaH, gap)};
    }

    /**
     * How far the rail is moved from its stored place for the parts that show: down at the top, up at the bottom, 0 when they fit. The
     * top wins when the free area is too short for both. The stored place never changes with it (S176b R4).
     */
    static int push(RailLayout l, int grow, int icons, boolean open, float sy, int areaH, float gap) {
        float[] lim = limits(l, grow, icons, open, areaH, gap);
        if (sy < lim[0]) {
            return Math.round(lim[0] - sy);
        }
        return sy > lim[1] ? -Math.round(sy - lim[1]) : 0;
    }

    /** The window cropped to the free area: left, top, width, height in whole pixels. What is cut is room the rail leaves empty or an effect (S176b R7, R8). */
    static int[] crop(float[] r, int areaW, int areaH) {
        int x = Math.round(r[0]);
        int y = Math.round(r[1]);
        int x0 = Math.max(0, x);
        int y0 = Math.max(0, y);
        int x1 = Math.min(areaW, x + (int) Math.ceil(r[2]));
        int y1 = Math.min(areaH, y + (int) Math.ceil(r[3]));
        return new int[] {x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0)};
    }

    /** The part of a rail's rectangle {@code w} by {@code h} at {@code rx}, {@code ry} that a window at {@code winX}, {@code winY} shows, in the rectangle's own terms: left, top, right, bottom. A border round it is whole (S176b R9). */
    static float[] shown(float rx, float ry, float w, float h, int winX, int winY, int winW, int winH) {
        return new float[] {Math.max(0, winX - rx), Math.max(0, winY - ry), Math.min(w, winX + winW - rx), Math.min(h, winY + winH - ry)};
    }

    /** The main sign's centre for a stored place: the head's left and top are the shares of the room it leaves, and the room reaches past the free area by what the rail leaves empty (S176b R7, R10). */
    static float[] anchor(RailLayout l, int xFine, int yFine, int areaW, int areaH, float gap) {
        float[] head = headSize(l);
        int overX = Math.round(roomSide(l));
        int left = RailDrag.finePx(xFine, spanX(l, areaW), Math.round(head[0])) - overX;
        int top = RailDrag.finePx(yFine, span(l, areaH, gap), Math.round(head[1])) - Math.round(roomTop(l, gap));
        return new float[] {left + l.signCx[0], top + l.signCy[0]};
    }

    /** The collapsed head's width and height. */
    static float[] headSize(RailLayout l) {
        return new float[] {l.widthAt(0), l.windowHeightAt(0)};
    }

    /** Pulls the anchor so the ring is inside the free area, the gap from its top and bottom, and flush to the left/right edges. */
    static float[] clamp(RailLayout l, float sx, float sy, int areaW, int areaH, float gap) {
        float[] head = headSize(l);
        int overX = Math.round(roomSide(l));
        int over = Math.round(roomTop(l, gap));
        float left = RailDrag.clamp(Math.round(sx - l.signCx[0]) + overX, spanX(l, areaW), Math.round(head[0])) - overX;
        float top = RailDrag.clamp(Math.round(sy - l.signCy[0]) + over, span(l, areaH, gap), Math.round(head[1])) - over;
        return new float[] {left + l.signCx[0], top + l.signCy[0]};
    }

    /** The left of the head in whole pixels after the clamp: what the sides are judged on, so rounding never decides a boundary. */
    static int clampedLeft(RailLayout l, float sx, int areaW) {
        int overX = Math.round(roomSide(l));
        return RailDrag.clamp(Math.round(sx - l.signCx[0]) + overX, spanX(l, areaW), Math.round(l.widthAt(0))) - overX;
    }

    /**
     * What a drop stores: {x, y, style}, the place in hundredths of a percent of the room (Options#FINE_MAX). The upright rail snapped to a side is flush there at the dropped height; the row at
     * the top or bottom is flush to that edge with the sign centred under the anchor, as far as the clamp allows; a free drop stays
     * where it was, upright. {@code up} and {@code row} are the two layouts.
     */
    static int[] drop(int decision, RailLayout up, RailLayout row, float sx, float sy, int areaW, int areaH, float gap) {
        if (row(decision)) {
            float[] c = clamp(row, sx, sy, areaW, areaH, gap);
            float[] head = headSize(row);
            int fineX = RailDrag.fine(Math.round(c[0] - row.signCx[0]), areaW, Math.round(head[0]));
            return new int[] {fineX, decision == TOP ? 0 : Options.FINE_MAX, Options.ROW};
        }
        float[] c = clamp(up, sx, sy, areaW, areaH, gap);
        float[] head = headSize(up);
        int overX = Math.round(roomSide(up));
        int fineY = RailDrag.fine(Math.round(c[1] - up.signCy[0]) + Math.round(roomTop(up, gap)), span(up, areaH, gap), Math.round(head[1]));
        int fineX = decision == LEFT ? 0 : decision == RIGHT ? Options.FINE_MAX
                : RailDrag.fine(Math.round(c[0] - up.signCx[0]) + overX, spanX(up, areaW), Math.round(head[0]));
        return new int[] {fineX, fineY, Options.UPRIGHT};
    }

    /** True for a stored flat row whose edge the snapping choice no longer snaps to: it turns upright at once (S136a O1). Nothing else moves when the choice changes. */
    static boolean turnsUpright(int style, int snap) {
        return style == Options.ROW && snap != Options.SNAP_ALL;
    }

    /** The place a flat row takes when it turns upright: the same main sign anchor, whole inside the area. */
    static int[] upright(RailLayout up, RailLayout row, int xFine, int yFine, int areaW, int areaH, float gap) {
        float[] s = anchor(row, xFine, yFine, areaW, areaH, gap);
        return drop(FREE, up, row, s[0], s[1], areaW, areaH, gap);
    }

    /** What a touch lands on: nothing while the style turns, so a tap in the middle of the change is ignored and nothing jumps. */
    static int touch(boolean styleMoving, RailLayout l, float x, float y, float progress, int grow) {
        return styleMoving ? RailLayout.NONE : l.hit(x, y, progress, grow);
    }

    private static float unit(float v) {
        return Math.max(0, Math.min(1, v));
    }
}
