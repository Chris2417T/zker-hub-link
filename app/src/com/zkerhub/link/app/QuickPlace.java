package com.zkerhub.link.app;

/**
 * Where the quick button sits (DECISIONS S67, refuter-87 K57): the maths of keeping it off the rail's hidden tab and of
 * snapping a dragged button to the nearer screen edge. Pure Java, in pixels; the sizes come from {@link Theme} through the
 * caller. The button never overlaps the tab, so the tab's limit and warning stay visible.
 */
final class QuickPlace {
    private QuickPlace() {
    }

    /** The edge gap in pixels: the rail's own, which grows with its size step (S148, S148b). */
    static int keepOut(float density, int railSize) {
        int step = Math.max(0, Math.min(Theme.RAIL_SCALES.length - 1, railSize));
        return Math.round(Theme.RAIL_KEEP_OUT_DP * Theme.RAIL_SCALES[step] * density);
    }

    /**
     * The button's top, moved off the hidden tab when they overlap: above it with a gap, else below it, else where it was.
     * {@code tabSameSide} is false when the tab is on the other edge (or the rail is not hidden), and then nothing moves.
     */
    static int avoid(int y, int h, boolean tabSameSide, int tabY, int tabH, int screenH, int gap) {
        boolean overlap = tabSameSide && y < tabY + tabH && y + h > tabY;
        if (!overlap) {
            return y;
        }
        int above = tabY - gap - h;
        if (above >= 0) {
            return above;
        }
        int below = tabY + tabH + gap;
        return below + h <= screenH ? below : y;
    }

    /**
     * The button's {x, y}, moved off the rail's window {@code rail} {x, y, width, height} so the two are at least {@code gap} apart
     * (S136a O7): above it, else below it, else beside it, else where it was. The rail never moves for the button. A rail that is not
     * there ({@code null}) moves nothing.
     */
    static int[] clear(int x, int y, int size, int[] rail, int areaW, int areaH, int gap) {
        if (rail == null || !near(x, y, size, size, rail, gap)) {
            return new int[] {x, y};
        }
        int above = rail[1] - gap - size;
        if (above >= 0) {
            return new int[] {x, above};
        }
        int below = rail[1] + rail[3] + gap;
        if (below + size <= areaH) {
            return new int[] {x, below};
        }
        int before = rail[0] - gap - size;
        if (before >= 0) {
            return new int[] {before, y};
        }
        int after = rail[0] + rail[2] + gap;
        return after + size <= areaW ? new int[] {after, y} : new int[] {x, y};
    }

    /** True when a box at {@code x}, {@code y} is closer than {@code gap} to the rail's window, or overlaps it. */
    static boolean near(int x, int y, int w, int h, int[] rail, int gap) {
        return x < rail[0] + rail[2] + gap && x + w > rail[0] - gap && y < rail[1] + rail[3] + gap && y + h > rail[1] - gap;
    }

    /**
     * How far item {@code index} of {@code count} has come when the panel is {@code p} open (S78). The items follow one
     * another by the stagger time along the open time, and the last one ends with it. A function of {@code p} alone, so
     * a turn-round in the middle of the motion moves no item with a jump.
     */
    static float itemProgress(float p, int index, int count) {
        float total = Theme.PANEL_OPEN_MS;
        float stagger = Theme.PANEL_ITEM_STAGGER_MS;
        float span = total - Math.max(count - 1, 0) * stagger;
        float at = (p * total - index * stagger) / span;
        return Math.max(0, Math.min(1, at));
    }

    /**
     * The item area's height (quick-hub O2): as tall as the tallest tab's {@code rows} rows, each with the {@code gap} before it, so it is one height
     * for every tab and the tabs and the pinned Hide everything never move; cut to what is left of {@code freeH} after {@code chrome}, and never
     * under one row. A {@code freeH} of 0 is not known yet: no cut.
     */
    static int itemsHeight(int rows, int rowH, int gap, int chrome, int freeH) {
        int want = rows * (rowH + gap);
        return freeH <= 0 ? want : Math.min(want, Math.max(rowH + gap, freeH - chrome));
    }

    /** The panel's height apart from the item area: the padding round it, the Undo bar's room, the tab row and the Hide row, and the gap before the tabs, the item area and Hide. */
    static int chrome(int pad, int barRoom, int rowH, int gap) {
        return 2 * pad + barRoom + 2 * rowH + 3 * gap;
    }

    /** Who opened the panel: the rail's Quick tile or the floating quick button (quick-hub Q8). */
    static final int OPEN_RAIL = 0;
    static final int OPEN_BUTTON = 1;
    /** The rail's style for the panel's placement: upright (beside it) or a flat row (below or above it). */
    static final int STYLE_UPRIGHT = 0;
    static final int STYLE_ROW = 1;

    /**
     * The one place the quick panel is put (quick-hub Q8, Q9, QH7). Every open and every change of size, font, tab count, rail place or colours asks it, with
     * the panel's computed size ({@link #panelHeight}) and never a measured one. {@code rail} is the rail's window {left, top, width, height} or null when it
     * is not shown, {@code railStyle} its stored style, {@code button} the floating button's {left, top, width, height}, {@code area} the free area {width, height},
     * {@code gap} the Theme gap. The rail is an obstacle for both openers. A flat row leaves the panel the band below it or above it, whichever is larger; a
     * level rail leaves it the side clear of it. Opened from the rail: beside a level rail on the side with more room (the right when level), top-aligned, or
     * in the band of a flat row, centred on it, {@code gap} off the rail. Opened from the button: beside it on its inner side, centred up and down (inside the
     * band of a flat row), moved to the inner side of a level rail that lies where the panel would be. Clamped into the free area; a panel taller than the
     * band of a flat row sits against the row and runs on past the area's edge, never over the row. Returns {left, top, pivotX, pivotY}: the pivot is the
     * opener's middle in the panel's own pixels, held inside the panel.
     */
    static int[] place(int[] rail, int railStyle, int[] button, int opener, int panelW, int panelH, int[] area, int gap) {
        int areaW = area[0];
        int areaH = area[1];
        boolean row = rail != null && railStyle == STYLE_ROW;
        boolean under = row && areaH - (rail[1] + rail[3]) >= rail[1];
        int bandTop = row && under ? rail[1] + rail[3] + gap : 0;
        int bandBottom = row && !under ? rail[1] - gap : areaH;
        int[] anchor;
        int left;
        int top;
        if (opener == OPEN_RAIL && rail != null) {
            anchor = rail;
            if (row) {
                top = under ? bandTop : bandBottom - panelH;
                left = rail[0] + (rail[2] - panelW) / 2;
            } else {
                int roomRight = areaW - (rail[0] + rail[2]);
                int roomLeft = rail[0];
                boolean right = roomRight >= roomLeft;
                if (right && roomRight < panelW + gap && roomLeft >= panelW + gap) {
                    right = false;
                } else if (!right && roomLeft < panelW + gap && roomRight >= panelW + gap) {
                    right = true;
                }
                left = right ? rail[0] + rail[2] + gap : rail[0] - gap - panelW;
                top = rail[1];
            }
        } else {
            anchor = button != null ? button : new int[] {areaW, areaH / 2, 0, 0};
            boolean right = anchor[0] * 2 + anchor[2] > areaW;
            left = right ? anchor[0] - gap - panelW : anchor[0] + anchor[2] + gap;
            top = (areaH - panelH) / 2;
            if (row) {
                top = under ? Math.max(bandTop, top) : Math.min(bandBottom - panelH, top);
            } else if (rail != null && near(left, Math.max(0, top), panelW, panelH, rail, gap)) {
                int moved = right ? rail[0] - gap - panelW : rail[0] + rail[2] + gap;
                if (moved >= 0 && moved + panelW <= areaW) {
                    left = moved;
                }
            }
        }
        left = Math.max(0, Math.min(Math.max(0, areaW - panelW), left));
        // A flat row's band is the room: a panel that fits it is held inside the area, one that does not sits against the row
        if (!row || panelH <= bandBottom - bandTop) {
            top = Math.max(0, Math.min(Math.max(0, areaH - panelH), top));
        }
        int midX = (anchor[0] * 2 + anchor[2]) / 2;
        int midY = (anchor[1] * 2 + anchor[3]) / 2;
        return new int[] {left, top, Math.max(0, Math.min(panelW, midX - left)), Math.max(0, Math.min(panelH, midY - top))};
    }

    /** The style the panel is placed by: the stored one while the rail is shown; while it is hidden to its tab, the tab is an upright obstacle whatever was stored (Q9b). */
    static int styleFor(boolean storedRow, boolean railHidden) {
        return storedRow && !railHidden ? STYLE_ROW : STYLE_UPRIGHT;
    }

    /** The height the panel may take: the whole free area, or beside a flat row (for either opener), the larger band below or above the row less the gap. */
    static int freeHeight(int[] rail, int railStyle, int areaH, int gap) {
        if (rail == null || railStyle != STYLE_ROW) {
            return areaH;
        }
        return Math.max(0, Math.max(areaH - (rail[1] + rail[3]), rail[1]) - gap);
    }

    /** What the panel's window takes for a place {@code left}, {@code top}: {right gravity 1 or 0, inset from that edge, offset from the centre line}. */
    static int[] windowAt(int left, int top, int panelW, int panelH, int[] area) {
        boolean fromRight = left * 2 + panelW > area[0];
        return new int[] {fromRight ? 1 : 0, fromRight ? area[0] - left - panelW : left, top - (area[1] - panelH) / 2};
    }

    /** The Undo bar's room in pixels: one panel row at the rail's size step, so the bar's one line never pushes a target (Q9, CP44). */
    static int barRoom(float density, float scale) {
        return Math.round(RailButtons.rowHeight(density, scale));
    }

    /**
     * The panel's height in pixels, computed from the Theme and the rows it draws, never measured (quick-hub Q8): padding, the Undo bar's room, the tab
     * row, the item area ({@link #itemsHeight} of the tallest tab over all tabs) and the pinned Hide row, with the gaps. While only an Undo pill is up
     * ({@code listShown} false) it is the padding and the bar's room.
     */
    static int panelHeight(int signCount, float density, float scale, float font, int freeH, boolean listShown) {
        int pad = Math.round(Theme.GAP_DP * density);
        int bar = barRoom(density, scale);
        if (!listShown) {
            return 2 * pad + bar;
        }
        int rowH = Math.round(RailButtons.rowHeight(density, scale));
        int gap = Math.round(Theme.TARGET_GAP_DP * density);
        int chrome = chrome(pad, bar, rowH, gap);
        return chrome + itemsArea(signCount, density, scale, font, freeH);
    }

    /** The item area's height at a size step, font and free height: the tallest tab's rows cut to the free area (O2). */
    static int itemsArea(int signCount, float density, float scale, float font, int freeH) {
        int pad = Math.round(Theme.GAP_DP * density);
        int rowH = Math.round(RailButtons.rowHeight(density, scale));
        int gap = Math.round(Theme.TARGET_GAP_DP * density);
        return itemsHeight(QuickTabs.tallest(signCount), rowH, gap, chrome(pad, barRoom(density, scale), rowH, gap), freeH);
    }

    /** What a tap on the rail's Quick tile does (quick-hub Q2): nothing, open the panel on Sign, or close the one it opened. */
    static final int RAIL_NOTHING = 0;
    static final int RAIL_OPEN = 1;
    static final int RAIL_CLOSE = 2;

    /**
     * The tile's tap: it closes the panel it opened; it does nothing when the touch itself just closed that panel from outside (the touch arrives
     * outside the panel's window first, and the lift is then the toggle, not a new open); else it opens the panel.
     */
    static int railTap(boolean open, boolean openFromRail, boolean outsideJustClosed) {
        if (open && openFromRail) {
            return RAIL_CLOSE;
        }
        return outsideJustClosed ? RAIL_NOTHING : RAIL_OPEN;
    }

    /** Whether a panel the rail's tile opened stays open: not while the rail is hidden to its tab, dragged, or not shown (Hide everything). */
    static boolean railPanelStays(boolean railHidden, boolean railDragged, boolean railShown) {
        return !railHidden && !railDragged && railShown;
    }

    /** Whether the floating button's window is up: its switch is on, or everything is hidden, when it is the only way back. */
    static boolean buttonShown(boolean switchOn, boolean everythingHidden) {
        return switchOn || everythingHidden;
    }

    /** Whether the panel's window must be up: while it is open, while it holds an Undo, and until the close motion has ended. */
    static boolean panelUp(boolean open, boolean canUndo, boolean moving) {
        return open || canUndo || moving;
    }

    /** Whether the item list is drawn: while the panel is open and through its close motion. */
    static boolean listShown(boolean open, boolean moving) {
        return open || moving;
    }

    /** The edge a released button snaps to: the half of the screen the finger is in. */
    static int sideAt(float rawX, float screenW) {
        return rawX < screenW / 2 ? Options.LEFT : Options.RIGHT;
    }

    /**
     * Where the button goes: {x, y, docked}. It is {@code keep} from the edge it is on and from the top and bottom, and moves off the
     * rail's window {@code rail} (or the tab) by {@code gap} (S136a O7). {@code docked} is 1 when it stayed at its edge, so the window
     * is docked to that side with {@code keep} in from it, 0 when it was moved and is put at the pixel place (S148).
     */
    static int[] spot(boolean right, int yPct, int areaW, int areaH, int size, int keep, int[] rail, int gap) {
        int x = sideX(right, areaW, size, keep);
        int[] at = clear(x, topY(yPct, areaH, size, keep), size, rail, areaW, areaH, gap);
        return new int[] {at[0], at[1], at[0] == x ? 1 : 0};
    }

    /** The button's left in the free area: {@code keep} from the edge it is on (S148). */
    static int sideX(boolean right, int areaW, int size, int keep) {
        return right ? areaW - size - keep : keep;
    }

    /** The button's top for a stored share, kept {@code keep} from the top and the bottom of the free area (S148). */
    static int topY(int yPct, int areaH, int size, int keep) {
        return keep + RailDrag.yPx(yPct, areaH - 2 * keep, size);
    }

    /** A dragged left or top held {@code keep} inside the free area on every side (S148). */
    static int dragClamp(int v, int screen, int size, int keep) {
        return keep + RailDrag.clamp(v - keep, screen - 2 * keep, size);
    }

    /** The share for a top that {@link #topY} gave (S148). */
    static int yPct(int top, int areaH, int size, int keep) {
        return RailDrag.yPct(top - keep, areaH - 2 * keep, size);
    }
}
