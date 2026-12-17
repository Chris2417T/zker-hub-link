package com.zkerhub.link.app;

/**
 * Where the HUD sign goes (DECISIONS S53, S54). Pure Java. The size is a percentage of {@link Theme#HUD_SIGN_PX}; X and Y
 * are the sign's place in the range in which the whole drawn ring fits, 0 to 100 %. So 0 % puts the ring on the left or top edge,
 * 100 % on the right or bottom edge (the box may pass the area by {@link #margin}, but never the display: at a display edge the ring stops short by the margin, D26 fault 4, L11b), and no ring can be outside the area. {@link #extent} is the one drawn
 * size: the clamp and the draw both use it.
 */
final class HudLayout {
    static final int DEFAULT_X = Theme.HUD_X_DEFAULT;
    static final int DEFAULT_Y = Theme.HUD_Y_PRESET;
    static final int DEFAULT_SIZE = Theme.HUD_DEFAULT_SIZE;

    private HudLayout() {
    }

    static int clampPct(int v) {
        return Math.max(0, Math.min(Theme.PERCENT, v));
    }

    /** Across, the full 0-100 % (S112). */
    static int clampX(int v) {
        return clampPct(v);
    }

    /** Down, the full 0-100 % (S112). */
    static int clampY(int v) {
        return clampPct(v);
    }

    static int clampSize(int v) {
        return Math.max(Theme.HUD_SIZE_MIN, Math.min(Theme.HUD_SIZE_MAX, v));
    }

    /** The sign's outer diameter in HUD pixels. */
    static float diameter(int sizePct) {
        return Theme.HUD_SIGN_PX * clampSize(sizePct) / (float) Theme.PERCENT;
    }

    /**
     * The side of the square the sign is drawn in: the diameter at its largest (Larger sign), a glow and a shake on each
     * side. The glow is cut to what is left of the shake and the larger sign, so nothing is ever drawn outside it (K27).
     */
    static int extent(int sizePct) {
        return (int) Math.ceil(diameter(sizePct) * (Theme.SCALE_SIGN + 2 * Theme.GLOW_WIDTH + 2 * Theme.SHAKE_AMP));
    }

    /**
     * How far the drawn ring lies inside its box on each side, in whole pixels (rounded down so the ring never passes the edge): the box leaves room for the larger sign, the
     * glow and the shake, which the ring does not use. A place counts from the ring (D26 fault 4), so the box may pass the area by this much.
     */
    static int margin(int sizePct, int[] area) {
        return (int) Math.floor((extent(sizePct, area) - diameter(sizePct, area)) / 2f);
    }

    /** One inset in its range, on the slider's step (S103). */
    static int clampInset(int v) {
        int c = Math.max(Theme.HUD_INSET_MIN, Math.min(Theme.HUD_INSET_MAX, v));
        return c - c % Theme.HUD_INSET_STEP;
    }

    /** The whole display as an area: left, top, width, height. */
    static int[] fullArea() {
        return new int[] {0, 0, Theme.HUD_WIDTH_PX, Theme.HUD_HEIGHT_PX};
    }

    /**
     * The visible area from the four insets (S100, S103): left, top, width, height in HUD pixels. Each inset is clamped to its
     * range, and the area never gets smaller than {@link Theme#HUD_AREA_MIN_PX}: if two insets would cross, the right or bottom
     * one gives way.
     */
    static int[] area(int left, int top, int right, int bottom) {
        int l = clampInset(left);
        int t = clampInset(top);
        int r = Math.min(clampInset(right), Theme.HUD_WIDTH_PX - Theme.HUD_AREA_MIN_PX - l);
        int b = Math.min(clampInset(bottom), Theme.HUD_HEIGHT_PX - Theme.HUD_AREA_MIN_PX - t);
        return new int[] {l, t, Theme.HUD_WIDTH_PX - l - r, Theme.HUD_HEIGHT_PX - t - b};
    }

    /** The side of the box the sign really gets in {@code area}: its extent, cut to the area's shorter side. */
    static int extent(int sizePct, int[] area) {
        return Math.min(extent(sizePct), Math.min(area[2], area[3]));
    }

    /** The sign's diameter in {@code area}: the normal one, scaled down by the same share the box is cut by. */
    static float diameter(int sizePct, int[] area) {
        return diameter(sizePct) * extent(sizePct, area) / extent(sizePct);
    }

    /**
     * A box left cut to its range (D26 fault 4, L11b 2): the ring stays in the area, so the box may pass the area by its margin, but the box never leaves the display, so
     * at a display edge the ring stops short of the edge by the margin.
     */
    static int cutX(int px, int sizePct, int[] area) {
        int e = extent(sizePct, area);
        int m = margin(sizePct, area);
        return Math.max(Math.max(area[0] - m, 0), Math.min(px, Math.min(area[0] + area[2] - e + m, Theme.HUD_WIDTH_PX - e)));
    }

    /** As above for a box top. */
    static int cutY(int py, int sizePct, int[] area) {
        int e = extent(sizePct, area);
        int m = margin(sizePct, area);
        return Math.max(Math.max(area[1] - m, 0), Math.min(py, Math.min(area[1] + area[3] - e + m, Theme.HUD_HEIGHT_PX - e)));
    }

    /** The room the box's left has in {@code area}: its ring runs from the area's left to its right, so the box runs that far and its margin past each side (D26 fault 4). */
    static int roomX(int sizePct, int[] area) {
        return area[2] - extent(sizePct, area) + 2 * margin(sizePct, area);
    }

    static int roomY(int sizePct, int[] area) {
        return area[3] - extent(sizePct, area) + 2 * margin(sizePct, area);
    }

    /** Left edge of the drawn box in {@code area}, in display pixels: 0 % puts the ring on the area's left, 100 % on its right. */
    static int left(int xPct, int sizePct, int[] area) {
        return cutX(area[0] - margin(sizePct, area) + Math.round(clampX(xPct) / (float) Theme.PERCENT * roomX(sizePct, area)), sizePct, area);
    }

    /** Top edge of the drawn box in {@code area}, in display pixels. */
    static int top(int yPct, int sizePct, int[] area) {
        return cutY(area[1] - margin(sizePct, area) + Math.round(clampY(yPct) / (float) Theme.PERCENT * roomY(sizePct, area)), sizePct, area);
    }

    /** Left edge of the drawn box in the whole display. */
    static int left(int xPct, int sizePct) {
        return left(xPct, sizePct, fullArea());
    }

    /** Top edge of the drawn box in the whole display. */
    static int top(int yPct, int sizePct) {
        return top(yPct, sizePct, fullArea());
    }

    /**
     * The HUD window and the sign's box in it: window left, top, width, height, then the box left and top inside the window.
     * With an edge, or in the adjust page's preview, the window is the whole display so the edge can reach its sides; otherwise
     * it is only the box. The box is in the same place on the display either way.
     */
    static int[] window(boolean edge, boolean preview, int xPct, int yPct, int sizePct) {
        return window(edge, preview, xPct, yPct, sizePct, fullArea());
    }

    /** As above, with the sign kept inside {@code area} (S103). */
    static int[] window(boolean edge, boolean preview, int xPct, int yPct, int sizePct, int[] area) {
        return window(edge, preview, false, xPct, yPct, sizePct, area);
    }

    /** As above; with {@code guides} (the border lines of the area) the window is the whole display too, and the box does not move (S117). */
    static int[] window(boolean edge, boolean preview, boolean guides, int xPct, int yPct, int sizePct, int[] area) {
        int extent = extent(sizePct, area);
        int left = left(xPct, sizePct, area);
        int top = top(yPct, sizePct, area);
        if (edge || preview || guides) {
            return new int[] {0, 0, Theme.HUD_WIDTH_PX, Theme.HUD_HEIGHT_PX, left, top};
        }
        return new int[] {left, top, extent, extent, 0, 0};
    }


    /**
     * The sign's drawn box, from its stored place: left, top and side in display pixels (S129d). {@code px} and {@code py} are the
     * box's top-left; the ring is kept whole inside {@code area} and the box may pass its edge by {@link #margin} (D26 fault 4). This is the one placement function: the drive's HUD, the preview, the
     * Layout canvas and the side limits all read the box from here, so they agree to the pixel. It gives back exactly what
     * {@link #left} and {@link #top} give for the percentage a place was converted from.
     */
    static int[] box(int px, int py, int sizePct, int[] area) {
        int e = extent(sizePct, area);
        return new int[] {cutX(px, sizePct, area), cutY(py, sizePct, area), e};
    }

    /** The share of the free range a stored place is at, 0 to 100 %, for the HUD page's sliders. */
    static int pctOf(int pos, int origin, int room) {
        return room <= 0 ? 0 : clampPct(Math.round((pos - origin) * (float) Theme.PERCENT / room));
    }

    /** The place that keeps the sign's centre when its size changes, kept inside {@code area}: the new box's left and top. */
    static int[] recentre(int px, int py, int oldSize, int newSize, int[] area) {
        int[] was = box(px, py, oldSize, area);
        float cx = was[0] + was[2] / 2f;
        float cy = was[1] + was[2] / 2f;
        int e = extent(newSize, area);
        int[] now = box(Math.round(cx - e / 2f), Math.round(cy - e / 2f), newSize, area);
        return new int[] {now[0], now[1]};
    }

    /**
     * The largest value one side's inset can take (0 left, 1 top, 2 right, 3 bottom), on the slider's step (S129c, S129e 4 and 5). A
     * side stops at the sign's drawn box, and at every other placed mode's box too ({@code boxes}: left, top and side of each, as
     * {@link #box} gives them, or the sign's ring with its box side as a fourth number, {@link HudPlaces#ring}), so no mode's sign is ever left outside the area; it stops at the slider's own maximum; and it stops
     * where the area would reach its smallest size, so no other side is pushed. The sign never moves because a side did.
     */
    static int maxInset(int side, int[] insets, int[][] boxes) {
        int limit = Theme.HUD_INSET_MAX;
        int opposite = clampInset(insets[(side + 2) % 4]);
        int span = side % 2 == 0 ? Theme.HUD_WIDTH_PX : Theme.HUD_HEIGHT_PX;
        for (int[] b : boxes) {
            int room = side == 0 ? b[0] : side == 1 ? b[1] : side == 2 ? Theme.HUD_WIDTH_PX - b[0] - b[2] : Theme.HUD_HEIGHT_PX - b[1] - b[2];
            limit = Math.min(limit, room);
            if (b.length > 3) {
                // a fourth number is the sign's box side: the area never gets smaller than it, or the sign would shrink as the side moved (D26 fault 4)
                limit = Math.min(limit, span - opposite - b[3]);
            }
        }
        limit = Math.min(limit, span - Theme.HUD_AREA_MIN_PX - opposite);
        limit = Math.max(Theme.HUD_INSET_MIN, limit);
        return limit - limit % Theme.HUD_INSET_STEP;
    }

    /** One inset, clamped to its range and to {@link #maxInset}. */
    static int clampSide(int side, int value, int[] insets, int[][] boxes) {
        return Math.min(clampInset(value), maxInset(side, insets, boxes));
    }

    /**
     * As {@link #window(boolean, boolean, boolean, int, int, int, int[])} for a place stored in pixels (S129d): window left, top,
     * width, height, then the box left and top inside the window. The box is in the same place on the display whether the window
     * is only the box or the whole display, so a border or an edge appearing mid-glide moves nothing.
     */
    static int[] windowAt(boolean edge, boolean preview, boolean guides, int px, int py, int sizePct, int[] area) {
        return windowAt(edge, preview, guides, false, px, py, sizePct, area);
    }

    /** As above; with {@code arrows} (the turn-signal arrows show) the window is the whole display too, so they can sit at the area's edges. */
    static int[] windowAt(boolean edge, boolean preview, boolean guides, boolean arrows, int px, int py, int sizePct, int[] area) {
        return windowAt(edge, preview, guides, arrows, false, px, py, sizePct, area);
    }

    /** As above; with {@code sprint} (the sprint meter shows) the window is the whole display too: the meter is not in the sign's box and would be cut off (builder-34 Z1). */
    static int[] windowAt(boolean edge, boolean preview, boolean guides, boolean arrows, boolean sprint, int px, int py, int sizePct, int[] area) {
        int[] b = box(px, py, sizePct, area);
        if (edge || preview || guides || arrows || sprint) {
            return new int[] {0, 0, Theme.HUD_WIDTH_PX, Theme.HUD_HEIGHT_PX, b[0], b[1]};
        }
        return new int[] {b[0], b[1], b[2], b[2], 0, 0};
    }

    /** The drive's HUD window is up when the sign shows, or when the border of the area needs it (S117b, refuter 150 item 2). */
    static boolean windowWanted(boolean signShown, boolean border) {
        return signShown || border;
    }

    /** As above, and also while the turn-signal arrows show, with or without a sign (hud-signals D5 C2). */
    static boolean windowWanted(boolean signShown, boolean border, boolean arrows) {
        return signShown || border || arrows;
    }

    /** As above, and also while the power bar shows on the HUD (power-bar D3). */
    static boolean windowWanted(boolean signShown, boolean border, boolean arrows, boolean power) {
        return signShown || border || arrows || power;
    }

    /** As above, and also while the sprint meter shows on the HUD (builder-34 H1). */
    static boolean windowWanted(boolean signShown, boolean border, boolean arrows, boolean power, boolean sprint) {
        return signShown || border || arrows || power || sprint;
    }

    /** As above, and also while the HUD blind-spot edge glow is enabled (hud-bsm). */
    static boolean windowWanted(boolean signShown, boolean border, boolean arrows, boolean power, boolean sprint, boolean bsm) {
        return signShown || border || arrows || power || sprint || bsm;
    }

    /** The indicators are polled only while the switch is on and the drive's HUD window is up (hud-signals D5 C2). */
    static boolean pollWanted(boolean switchOn, boolean windowShowing) {
        return switchOn && windowShowing;
    }

    /** The Layout page's one readout line under the canvas (L2): the four stored insets, given left, top, right, bottom. */
    static String insetLine(int[] insets) {
        return "Top " + insets[1] + " · Left " + insets[0] + " · Bottom " + insets[3] + " · Right " + insets[2];
    }

    /** A border label: the value the slider shows, and the line's real place when the minimum area moved it, like "B 300 → 120" (S117b). */
    static String guideLabel(String side, int stored, int effective) {
        return stored == effective ? side + " " + stored : side + " " + stored + " → " + effective;
    }

    /**
     * Where the left-aligned labels start: just inside the area's left line, and never left of the default visible area (S128),
     * so a label is whole on the car whatever the inset.
     */
    static float guideLeft(int[] area, float edge) {
        return Math.max(area[0] + edge, Theme.HUD_INSET_LEFT);
    }

    /** Where the right-aligned labels end: just inside the area's right line, and never right of the default visible area (S128). */
    static float guideRight(int[] area, float edge) {
        return Math.min(area[0] + area[2] - edge, Theme.HUD_WIDTH_PX - Theme.HUD_INSET_RIGHT);
    }

    /** Which label (0 L, 1 R, 2 T, 3 B) each of the four rows shows in the left and in the right column: top or bottom first, then the side (S132a). */
    static final int[] GUIDE_LEFT_LABEL = {2, 0, 3, 0};
    static final int[] GUIDE_RIGHT_LABEL = {2, 1, 3, 1};

    /**
     * Which text goes where, for all eight labels (S132a). {@code labels} holds L, R, T, B; {@code y} the four row baselines.
     * Indexes 0 to 3 are the left column (drawn left-aligned at {@code left}), 4 to 7 the right column (right-aligned at
     * {@code right}); within a column the rows run top 1, top 2, bottom 1, bottom 2. Fills the three output arrays.
     */
    static void guideTexts(String[] labels, float left, float right, float[] y, String[] text, float[] x, float[] baseline) {
        for (int row = 0; row < 4; row++) {
            text[row] = labels[GUIDE_LEFT_LABEL[row]];
            x[row] = left;
            baseline[row] = y[row];
            text[row + 4] = labels[GUIDE_RIGHT_LABEL[row]];
            x[row + 4] = right;
            baseline[row + 4] = y[row];
        }
    }

    /**
     * Baselines of the two label rows at the top and the two at the bottom of {@code area}, in the order top row 1, top row 2,
     * bottom row 1, bottom row 2 (S132a). Each corner shows the top or bottom value first, then the left or right one. The areas
     * are always wider than two labels, so the columns do not meet; the four rows never overlap even in the smallest area. Each row is kept whole inside the default visible area (S128).
     */
    static float[] guideBaselines(int[] area, float line, float gap, float ascent, float descent) {
        float rows = descent - ascent + gap;
        float low = Theme.HUD_INSET_TOP - ascent;
        float high = Theme.HUD_HEIGHT_PX - Theme.HUD_INSET_BOTTOM - descent;
        float stack = rows + rows + rows;
        float top = Math.max(low, Math.min(area[1] + line + gap - ascent, high - stack));
        float bottom = Math.min(high, Math.max(area[1] + area[3] - line - gap - descent, top + stack));
        return new float[] {top, top + rows, bottom - rows, bottom};
    }

    /** One arrow step in {@code direction} (-1 or 1), clamped. The same value back means the clamp was reached. */
    static int stepX(int pct, int direction) {
        return clampX(pct + direction * Theme.HUD_STEP_PCT);
    }

    static int stepY(int pct, int direction) {
        return clampY(pct + direction * Theme.HUD_STEP_PCT);
    }

    /**
     * Which display is the HUD: the lowest id among displays exactly 1440x480 that are not the centre screen (id 0).
     * Found by size, never by id (S53 H1). Returns an index into the arrays, or -1.
     */
    static int pick(int[] ids, int[] widths, int[] heights) {
        int best = -1;
        for (int i = 0; i < ids.length; i++) {
            if (ids[i] == 0 || widths[i] != Theme.HUD_WIDTH_PX || heights[i] != Theme.HUD_HEIGHT_PX) {
                continue;
            }
            if (best < 0 || ids[i] < ids[best]) {
                best = i;
            }
        }
        return best;
    }
}
