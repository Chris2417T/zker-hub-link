package com.zkerhub.link.app;

/**
 * Where everything sits in the sprint overlay and what gives way as it shrinks (SP6, SP19, designer-02 sections 2 and 3): a pure function of the panel's width
 * and height in dp, the display density and the number of split rows. It never depends on the value that is running, so nothing moves while the clock runs.
 * Boxes are {left, top, width, height} in whole pixels: the margins are equal, the gaps are one gap, the blocks of a line sum to the inner width (the shares'
 * remainder goes to one block). The text rules below are in dp and take the box a block was given.
 */
final class SprintLayout {
    static final int STRIP = 0;
    static final int BLOCK = 1;
    static final int TALL = 2;
    static final int PANEL = 3;
    static final int WIDE = 4;
    /** C2 Round Pod (designer-04 2.1): chosen by the record's shape flag, square 288-480 dp. */
    static final int POD = 5;
    /** The meter and timer looks (designer-02 section 5); {@link #PLAIN} is the speed or plain digits alone. */
    static final int RIM = 0;
    static final int NEEDLE = 1;
    static final int LAMPS = 2;
    static final int COLUMNS = 3;
    static final int CHEVRONS = 4;
    /** The Motorsport sweep (SP29 A): the sprint's default meter; {@link #SWEEP_COMPACT} is only ever returned by {@link #meterFor}, for a box that holds the arc but not the whole board. */
    static final int SWEEP = 5;
    static final int SWEEP_COMPACT = 6;
    /** How many meter looks a layout can be asked for (the sweep tests walk them all). */
    static final int LOOKS = 6;
    static final int LIGHTS = 0;
    static final int SEGMENTS = 1;
    static final int TOWER = 2;
    static final int TREE = 3;
    static final int FLIP = 4;
    static final int PLAIN = -1;

    final int wDp;
    final int hDp;
    final float density;
    final int rows;
    /** The meter look the layout was made for. */
    final int look;
    /** Whether this layout is the C2 Round Pod shape. */
    final boolean pod;
    /** Whether the bundled digit face was in use when this layout was made (SprintWidth.b3): the speed and the clock are sized for it. */
    final boolean b3;
    final int w;
    final int h;
    final int margin;
    final int kind;
    final String name;
    /** The split rows that fit the splits box (0 with no splits column). */
    final int shown;
    final int[] sign;
    final int[] close;
    /** The App button beside Close (SP26.2): the same size and clear zone, left of it. */
    final int[] app;
    /** Null where the layout has none: the head line (strips have none), the splits column. */
    final int[] head;
    final int[] meter;
    final int[] clock;
    final int[] splits;
    /** The resize handles' touch areas: bottom-left always, bottom-right from the block height (null in a strip). */
    final int[] gripLeft;
    final int[] gripRight;
    /** The standing buttons in the meter's place, clear of the handles; null when the meter's place has no room for a button of the least size. */
    final int[] again;
    final int[] setUp;

    private static SprintLayout last;

    private SprintLayout(int wDp, int hDp, float density, int rows, int look, boolean pod, SprintLayout.Build b) {
        this.wDp = wDp;
        this.hDp = hDp;
        this.density = density;
        this.rows = rows;
        this.look = look;
        this.pod = pod;
        this.b3 = SprintWidth.b3();
        this.w = b.w;
        this.h = b.h;
        this.margin = b.m;
        this.kind = b.kind;
        this.name = b.name;
        this.shown = b.shown;
        this.sign = b.sign;
        this.close = b.close;
        this.app = b.app;
        this.head = b.head;
        this.meter = b.meter;
        this.clock = b.clock;
        this.splits = b.splits;
        this.gripLeft = b.gripLeft;
        this.gripRight = b.gripRight;
        this.again = b.again;
        this.setUp = b.setUp;
    }

    /** What {@link #of} fills in. */
    private static final class Build {
        int w;
        int h;
        int m;
        int kind;
        String name;
        int shown;
        int[] sign;
        int[] close;
        int[] app;
        int[] head;
        int[] meter;
        int[] clock;
        int[] splits;
        int[] gripLeft;
        int[] gripRight;
        int[] again;
        int[] setUp;
        float d;
        int g;
        int rows;

        int px(double dp) {
            return (int) Math.round(dp * d);
        }

        double dp(int px) {
            return px / (double) d;
        }

        double meterW(int[] box) {
            int w = box[2];
            return dp(w);
        }

        double meterH(int[] box) {
            int h = box[3];
            return dp(h);
        }

        /** The split rows a box this high holds: one row's pitch each, the last without its gap. */
        int fitRows(int boxH) {
            return Math.min(rows, (int) Math.floor((dp(boxH) + Theme.SPRINT_ROW_GAP_DP) / Theme.SPRINT_ROW_PITCH_DP + Theme.SPRINT_EPS));
        }

        /** Meter, clock and splits in one line at {@code x}, {@code y}: the splits column, then the clock, and the meter takes the rest. */
        void line(int x, int y, int wide, int boxH, double clockMaxDp, boolean withSplits) {
            int sp = 0;
            if (withSplits) {
                sp = px(Math.round(Math.min(Theme.SPRINT_SPLIT_COL_MAX_DP, Theme.SPRINT_SPLIT_COL_MIN_DP
                        + Theme.SPRINT_SPLIT_COL_PCT / (double) Theme.PERCENT * (dp(wide) - Theme.SPRINT_STRIP_SPLIT_DP))));
            }
            int rest = wide - (withSplits ? sp + g : 0) - g;
            long cl = Math.round(Math.min(clockMaxDp, Theme.SPRINT_CLOCK_MIN_DP + Theme.SPRINT_CLOCK_PCT / (double) Theme.PERCENT * (dp(rest) - Theme.SPRINT_CLOCK_BASE_DP)));
            int clockW = px(Math.max(Theme.SPRINT_CLOCK_MIN_DP, cl));
            int meterW = rest - clockW;
            meter = new int[] {x, y, meterW, boxH};
            clock = new int[] {x + meterW + g, y, clockW, boxH};
            if (withSplits) {
                splits = new int[] {x + meterW + g + clockW + g, y, sp, boxH};
                shown = fitRows(boxH);
            } else {
                splits = null;
                shown = 0;
            }
        }
    }

    /** The named layout for a size (the rule {@link #of} follows; separate so its edges are tested alone). */
    static int kindOf(int wDp, int hDp) {
        if (hDp < Theme.SPRINT_STRIP_H_DP) {
            return STRIP;
        }
        if (hDp < Theme.SPRINT_BLOCK_H_DP) {
            return BLOCK;
        }
        return wDp < Theme.SPRINT_PANEL_W_DP ? TALL : wDp < Theme.SPRINT_WIDE_W_DP ? PANEL : WIDE;
    }

    /** The same inputs as the last call give that call's layout, with no work at a redraw; a different width, height, density, row count, meter look, shape or digit face gives its own. */
    static SprintLayout cached(int wDp, int hDp, float density, int rows, int look) {
        return cached(wDp, hDp, density, rows, look, false);
    }

    static SprintLayout cached(int wDp, int hDp, float density, int rows, int look, boolean pod) {
        SprintLayout l = last;
        if (l != null && l.wDp == wDp && l.hDp == hDp && l.density == density && l.rows == rows && l.look == look && l.pod == pod && l.b3 == SprintWidth.b3()) {
            return l;
        }
        l = of(wDp, hDp, density, rows, look, pod);
        last = l;
        return l;
    }

    /**
     * The layout of a panel {@code wDp} by {@code hDp} at {@code density} px per dp with {@code rows} split rows wanted (0 or 1 means no splits column), for the meter look {@code look}.
     * A strip's splits column takes room only while that look keeps its own least size.
     */
    static SprintLayout of(int wDp, int hDp, float density, int rows, int look) {
        return of(wDp, hDp, density, rows, look, false);
    }

    static SprintLayout of(int wDp, int hDp, float density, int rows, int look, boolean pod) {
        Build b = new Build();
        b.d = density;
        b.rows = rows;
        b.g = b.px(Theme.SPRINT_GAP_DP);
        if (pod) {
            int sDp = SprintSize.snap(wDp, Theme.SPRINT_POD_MIN_DP, Theme.SPRINT_POD_MAX_DP);
            b.w = b.px(sDp);
            b.h = b.w;
            podLayout(b, sDp);
            return new SprintLayout(sDp, sDp, density, rows, look, true, b);
        }
        b.w = b.px(wDp);
        b.h = b.px(hDp);
        int kind = kindOf(wDp, hDp);
        b.kind = kind;
        b.m = b.px(kind == STRIP ? Theme.SPRINT_MARGIN_LOW_DP : Theme.SPRINT_MARGIN_DP);
        int m = b.m;
        int g = b.g;
        int sign = b.px(Theme.SPRINT_SIGN_DP);
        int closeW = b.px(Theme.SPRINT_CLOSE_DP);
        int iw = b.w - 2 * m;
        int ih = b.h - 2 * m;
        if (kind == STRIP) {
            b.sign = new int[] {m, m, sign, ih};
            b.close = new int[] {b.w - m - closeW, m, closeW, ih};
            int wide = iw - sign - closeW - 2 * g;
            boolean sp = rows > 1 && wide >= b.px(Theme.SPRINT_STRIP_SPLIT_DP);
            long clockMax = Math.round(b.dp(ih) * Theme.SPRINT_STRIP_CLOCK_PM / (double) Theme.SPRINT_PM);
            b.line(m + sign + g, m, wide, ih, clockMax, sp);
            if (sp) {
                int withW = b.meter[2];
                int withH = b.meter[3];
                b.line(m + sign + g, m, wide, ih, clockMax, false);
                // the split column gives way before the chosen meter falls back (designer-02 section 2, SP19b)
                int freeW = b.meter[2];
                int freeH = b.meter[3];
                if (meterFor(look, b.dp(withW), b.dp(withH)) == meterFor(look, b.dp(freeW), b.dp(freeH))) {
                    b.line(m + sign + g, m, wide, ih, clockMax, true);
                } else {
                    sp = false;
                }
            }
            b.name = sp ? "Strip with splits" : wide >= b.px(Theme.SPRINT_STRIP_METER_DP) ? "Strip with meter" : "Strip";
        } else {
            b.sign = new int[] {m, m, sign, sign};
            b.head = new int[] {m + sign + g, m, iw - sign - 2 * closeW - 3 * g, sign};
            b.close = new int[] {b.w - m - closeW, m, closeW, closeW};
            b.app = new int[] {b.close[0] - g - closeW, m, closeW, closeW};
            int y = m + sign + g;
            int hb = ih - sign - g;
            if (kind == BLOCK) {
                boolean sp = rows > 1 && iw >= b.px(Theme.SPRINT_BLOCK_SPLIT_DP);
                b.name = sp ? "Block with splits" : "Block";
                b.line(m, y, iw, hb, Math.round(b.dp(hb) * Theme.SPRINT_BLOCK_CLOCK_PM / (double) Theme.SPRINT_PM), sp);
            } else if (kind == TALL) {
                tall(b, rows, iw, y, hb);
            } else if (kind == PANEL) {
                panel(b, rows, iw, y, hb);
            } else {
                wide(b, rows, iw, y, hb);
            }
        }
        grips(b, wDp, hDp);
        buttons(b);
        if (kind == STRIP) {
            stripApp(b, look);
        }
        return new SprintLayout(wDp, hDp, density, rows, look, false, b);
    }

    /** C2 Round Pod layout from {@link Theme#SPRINT_POD_TABLE}: circular disc with corner sign/Close/App circles, bottom-right square resize grip, centred sweep meter and clock below. */
    private static void podLayout(Build b, int sDp) {
        int idx = Math.max(0, Math.min(Theme.SPRINT_POD_TABLE.length - 1, (sDp - Theme.SPRINT_POD_MIN_DP) / Theme.SPRINT_STEP_DP));
        int[] row = Theme.SPRINT_POD_TABLE[idx];
        double k = row[1] / (double) Theme.PERCENT;
        int cyDp = row[2];
        int cw = b.px(row[3]);
        int ch = b.px(row[4]);
        int ctop = b.px(row[5]);
        int sign = b.px(Theme.SPRINT_SIGN_DP);
        int close = b.px(Theme.SPRINT_CLOSE_DP);
        int grip = b.px(Theme.SPRINT_GRIP_DP);
        b.kind = POD;
        b.name = "Pod";
        b.m = b.px(Theme.SPRINT_MARGIN_DP);
        b.sign = new int[] {0, 0, sign, sign};
        b.close = new int[] {b.w - close, 0, close, close};
        b.app = new int[] {0, b.h - close, close, close};
        b.gripLeft = null;
        b.gripRight = new int[] {b.w - grip, b.h - grip, grip, grip};
        b.head = null;
        b.splits = null;
        b.shown = 0;
        int mw = b.px(Theme.SPRINT_POD_BOARD_W * k);
        int mh = b.px(Theme.SPRINT_POD_BOARD_H * k);
        int mx = (b.w - mw) / 2;
        int my = b.px(cyDp - Theme.SPRINT_POD_ARC_CY * k);
        b.meter = new int[] {mx, my, mw, mh};
        b.clock = new int[] {(b.w - cw) / 2, ctop, cw, ch};
        int btnH = b.px(Theme.TOUCH_MIN_DP);
        int clear = b.px(Theme.SPRINT_SIGN_DP + Theme.SPRINT_POD_CLEAR_DP);
        int availW = Math.min(mw, b.w - 2 * clear);
        int btnY = Math.max(my, b.px(cyDp) - btnH / 2);
        if (availW >= b.px(Theme.SPRINT_BUTTON_PAIR_W_DP)) {
            int each = (availW - b.g) / 2;
            int bx = (b.w - availW) / 2;
            b.again = new int[] {bx, btnY, each, btnH};
            b.setUp = new int[] {bx + each + b.g, btnY, availW - b.g - each, btnH};
        } else if (availW >= b.px(Theme.SPRINT_BUTTON_MIN_W_DP)) {
            b.again = new int[] {(b.w - availW) / 2, btnY, availW, btnH};
        }
    }

    /** The capsule corner radius in pixels (H/2 in strips, 40 dp in all other non-Pod kinds; S/2 in Pod). */
    float capsuleRadiusPx() {
        if (pod || kind == STRIP) {
            return Math.min(w, h) / 2f;
        }
        return Math.min(Math.min(w, h) / 2f, Math.round(Theme.SPRINT_CAPSULE_CORNER_DP * density));
    }

    /** True when {@code hitX}, {@code hitY} (in panel pixels) lies inside the drawn Capsule or Round Pod shape, or inside a resize handle; sliver touches outside start nothing (P15). */
    boolean inShape(int hitX, int hitY) {
        if (inBox(gripLeft, hitX, hitY) || inBox(gripRight, hitX, hitY)) {
            return true;
        }
        if (pod) {
            if (inCircle(w / 2f, h / 2f, Math.min(w, h) / 2f, hitX, hitY)) {
                return true;
            }
            return inBoxCircle(sign, hitX, hitY) || inBoxCircle(close, hitX, hitY) || inBoxCircle(app, hitX, hitY);
        }
        if (hitX < 0 || hitX >= w || hitY < 0 || hitY >= h) {
            return false;
        }
        float r = capsuleRadiusPx();
        float cx = hitX < r ? r : hitX > w - r ? w - r : hitX;
        float cy = hitY < r ? r : hitY > h - r ? h - r : hitY;
        float dx = hitX - cx;
        float dy = hitY - cy;
        return dx * dx + dy * dy <= r * r;
    }

    private static boolean inBox(int[] b, int x, int y) {
        return b != null && x >= b[0] && x < b[0] + b[2] && y >= b[1] && y < b[1] + b[3];
    }

    private static boolean inCircle(float cx, float cy, float r, int x, int y) {
        float dx = x - cx;
        float dy = y - cy;
        return dx * dx + dy * dy <= r * r;
    }

    private static boolean inBoxCircle(int[] b, int x, int y) {
        return b != null && inCircle(b[0] + b[2] / 2f, b[1] + b[3] / 2f, Math.min(b[2], b[3]) / 2f, x, y);
    }

    /**
     * App beside Close in a strip (SP26a): only while the meter still shows the look that was chosen at its least size (which holds a readable speed), and Again keeps its place (SP19a; Set up gives way to App where the pair no longer fits); else the strip
     * is as it was and has no App. The splits' own edges do not move: the column that was chosen stays.
     */
    private static void stripApp(Build b, int look) {
        int[] meter = b.meter;
        int[] clock = b.clock;
        int[] splits = b.splits;
        int shown = b.shown;
        int[] again = b.again;
        int[] setUp = b.setUp;
        int appW = b.close[2] + b.g;
        int ih = b.h - 2 * b.m;
        long clockMax = Math.round(b.dp(ih) * Theme.SPRINT_STRIP_CLOCK_PM / (double) Theme.SPRINT_PM);
        int wide = b.w - 2 * b.m - b.sign[2] - b.close[2] - 2 * b.g;
        b.line(b.m + b.sign[2] + b.g, b.m, wide - appW, ih, clockMax, splits != null);
        b.again = null;
        b.setUp = null;
        buttons(b);
        int drawn = meterFor(look, b.meterW(b.meter), b.meterH(b.meter));
        // the sweep's Full and Compact are one family: App may not take the meter from Full to Compact, but a meter that was Compact already keeps App
        boolean keeps = b.meter[2] > 0 && (drawn == look || look == SWEEP && drawn == SWEEP_COMPACT && meterFor(look, b.meterW(meter), b.meterH(meter)) == SWEEP_COMPACT)
                && (again == null || b.again != null);
        if (keeps) {
            b.app = new int[] {b.close[0] - b.g - b.close[2], b.m, b.close[2], ih};
            return;
        }
        b.meter = meter;
        b.clock = clock;
        b.splits = splits;
        b.shown = shown;
        b.again = again;
        b.setUp = setUp;
    }

    private static void tall(Build b, int rows, int iw, int y, int hb) {
        int m = b.m;
        int g = b.g;
        b.name = "Tall";
        boolean sp = rows > 1 && b.dp(hb) >= Theme.SPRINT_TALL_SPLIT_DP;
        int sh = 0;
        if (sp) {
            b.shown = Math.min(rows, Math.max(2, (int) Math.floor((b.dp(hb) - Theme.SPRINT_TALL_ROWS_DP) / Theme.SPRINT_ROW_PITCH_DP + Theme.SPRINT_EPS)));
            sh = b.px(b.shown * Theme.SPRINT_ROW_PITCH_DP - Theme.SPRINT_ROW_GAP_DP);
            b.name = "Tall with splits";
        }
        int rest = hb - (sp ? sh + g : 0) - g;
        int cl = b.px(Math.max(Theme.SPRINT_TALL_CLOCK_MIN_DP, Math.round(b.dp(rest) * Theme.SPRINT_TALL_CLOCK_PCT / (double) Theme.PERCENT)));
        b.clock = new int[] {m, y, iw, cl};
        b.meter = new int[] {m, y + cl + g, iw, rest - cl};
        if (sp) {
            b.splits = new int[] {m, y + cl + g + rest - cl + g, iw, sh};
        }
    }

    private static void panel(Build b, int rows, int iw, int y, int hb) {
        int m = b.m;
        int g = b.g;
        b.name = "Panel";
        int me = (int) Math.round(Theme.SPRINT_PANEL_METER_PCT / (double) Theme.PERCENT * (iw - g));
        int rx = m + me + g;
        int rw = iw - me - g;
        b.meter = new int[] {m, y, me, hb};
        double want = Theme.SPRINT_PANEL_CLOCK_PCT / (double) Theme.PERCENT * b.dp(hb);
        int cl = b.px(Math.round(Math.max(Theme.SPRINT_PANEL_CLOCK_MIN_DP, Math.min(Theme.SPRINT_PANEL_CLOCK_MAX_DP, want))));
        int n = rows > 1 ? b.fitRows(hb - cl - g) : 0;
        if (n >= 2) {
            b.clock = new int[] {rx, y, rw, cl};
            b.splits = new int[] {rx, y + cl + g, rw, hb - cl - g};
            b.shown = n;
        } else {
            b.clock = new int[] {rx, y, rw, hb};
        }
    }

    private static void wide(Build b, int rows, int iw, int y, int hb) {
        int m = b.m;
        int g = b.g;
        b.name = "Wide";
        if (rows > 1) {
            int r = iw - 2 * g;
            int me = (int) Math.round(Theme.SPRINT_WIDE_METER_PCT / (double) Theme.PERCENT * r);
            int cl = (int) Math.round(Theme.SPRINT_WIDE_CLOCK_PCT / (double) Theme.PERCENT * r);
            b.meter = new int[] {m, y, me, hb};
            b.clock = new int[] {m + me + g, y, cl, hb};
            b.splits = new int[] {m + me + g + cl + g, y, r - me - cl, hb};
            b.shown = b.fitRows(hb);
        } else {
            int me = (int) Math.round(Theme.SPRINT_WIDE_ONE_METER_PCT / (double) Theme.PERCENT * (iw - g));
            b.meter = new int[] {m, y, me, hb};
            b.clock = new int[] {m + me + g, y, iw - me - g, hb};
        }
    }

    /** The handles' touch areas: bottom-left at every height, bottom-right from the block height; in a strip the left one starts right of the limit sign (A14, SP19.2). */
    private static void grips(Build b, int wDp, int hDp) {
        int grip = b.px(Theme.SPRINT_GRIP_DP);
        int left = b.kind == STRIP ? b.sign[0] + b.sign[2] + b.px(Theme.SPRINT_GRIP_CLEAR_DP) : 0;
        b.gripLeft = new int[] {left, b.h - grip, grip, grip};
        if (hDp >= Theme.SPRINT_STRIP_H_DP) {
            b.gripRight = new int[] {b.w - grip, b.h - grip, grip, grip};
        }
    }

    /** Again and Set up take the meter's place after a result at a standstill, clear of the handles; none when no button of the least size fits. */
    private static void buttons(Build b) {
        int[] box = b.meter;
        int x0 = box[0];
        int x1 = box[0] + box[2];
        int clear = b.px(Theme.SPRINT_GRIP_CLEAR_DP);
        if (box[1] + box[3] > b.h - b.gripLeft[3]) {
            x0 = Math.max(x0, b.gripLeft[0] + b.gripLeft[2] + clear);
            x1 = Math.min(x1, b.gripRight != null ? b.gripRight[0] - clear : b.w);
        }
        int bw = x1 - x0;
        int bh = Math.min(b.px(Theme.SPRINT_BUTTON_MAX_H_DP), box[3]);
        int y = box[1] + (box[3] - bh) / 2;
        int least = b.px(Theme.SPRINT_BUTTON_MIN_W_DP);
        if (bh < b.px(Theme.SPRINT_BUTTON_MIN_H_DP) || bw < least) {
            return;
        }
        int maxW = b.px(Theme.SPRINT_BUTTON_MAX_W_DP);
        if (bw >= b.px(Theme.SPRINT_BUTTON_PAIR_W_DP)) {
            int q = Math.min(maxW, (bw - b.g) / 2);
            int x = x0 + (bw - 2 * q - b.g) / 2;
            b.again = new int[] {x, y, q, bh};
            b.setUp = new int[] {x + q + b.g, y, q, bh};
        } else {
            int q = Math.min(maxW, bw);
            b.again = new int[] {x0 + (bw - q) / 2, y, q, bh};
        }
    }

    /** The meter look that is drawn in a box {@code wDp} by {@code hDp}: the chosen one while it fits, else Lamp strip, else the plain speed (section 2, step 4). */
    static int meterFor(int look, double wDp, double hDp) {
        if (look == SWEEP || look == SWEEP_COMPACT) {
            if (fits(sweepLeast(false), wDp, hDp)) {
                return SWEEP;
            }
            if (fits(sweepLeast(true), wDp, hDp)) {
                return SWEEP_COMPACT;
            }
            return fits(Theme.SPRINT_LAMP_SIDE_MIN_DP, wDp, hDp) || fits(Theme.SPRINT_LAMP_OVER_MIN_DP, wDp, hDp) ? LAMPS : PLAIN;
        }
        if (look == RIM && fits(Theme.SPRINT_RIM_MIN_DP, wDp, hDp)) {
            return RIM;
        }
        if (look == NEEDLE && fits(Theme.SPRINT_NEEDLE_MIN_DP, wDp, hDp)) {
            return NEEDLE;
        }
        if (look == COLUMNS && fits(Theme.SPRINT_COLUMN_MIN_DP, wDp, hDp)) {
            return COLUMNS;
        }
        boolean lamps = fits(Theme.SPRINT_LAMP_SIDE_MIN_DP, wDp, hDp) || fits(Theme.SPRINT_LAMP_OVER_MIN_DP, wDp, hDp);
        if (look == CHEVRONS && lamps) {
            return CHEVRONS;
        }
        return lamps ? LAMPS : PLAIN;
    }

    /** The sweep's figure in board units: the board's figure, or what the chord holds three digits of in the face in use. */
    static double sweepFigure() {
        return Math.min(Theme.SPRINT_SWEEP_FIGURE, Theme.SPRINT_SWEEP_CHORD / SprintWidth.speedEm("888"));
    }

    /** The board the sweep look is drawn on, in board units: the whole meter board, or the arc's own box for Compact. */
    static int[] sweepBoard(boolean compact) {
        return compact ? new int[] {Theme.SPRINT_SWEEP_COMPACT[2], Theme.SPRINT_SWEEP_COMPACT[3]} : new int[] {(int) Theme.POWER_METER_W, (int) Theme.POWER_METER_H};
    }

    /** The least box (whole dp) of a sweep look: the one whose scale puts the speed at the least speed size, by the face in use (SP29: the face's digits set the edge, refuter-29 6). */
    static int[] sweepLeast(boolean compact) {
        double s = Theme.SPRINT_SPEED_MIN_DP / sweepFigure();
        int[] board = sweepBoard(compact);
        return new int[] {(int) Math.ceil(board[0] * s - Theme.SPRINT_EPS), (int) Math.ceil(board[1] * s - Theme.SPRINT_EPS)};
    }

    private static boolean fits(int[] least, double wDp, double hDp) {
        return wDp >= least[0] && hDp >= least[1];
    }

    /** The speed's size in dp when a box holds just the speed and its unit under it. */
    static double speedBoxPx(double wDp, double hDp) {
        boolean unit = hDp >= Theme.SPRINT_UNIT_MIN_BOX_DP;
        double u = unit ? unitPx(hDp) : 0;
        return Math.min((hDp - (unit ? u * Theme.SPRINT_UNIT_LEAD_PCT / (double) Theme.PERCENT : 0)) * Theme.SPRINT_BOX_FILL_PCT / (double) Theme.PERCENT / Theme.SPRINT_CAP_PCT * Theme.PERCENT,
                wDp * Theme.SPRINT_BOX_FILL_PCT / (double) Theme.PERCENT / SprintWidth.speedEm("888"));
    }

    private static double unitPx(double hDp) {
        return Math.max(Theme.SPRINT_TEXT_MIN_DP, Math.min(hDp * Theme.SPRINT_UNIT_PCT / (double) Theme.PERCENT, Theme.SPRINT_UNIT_MAX_DP));
    }

    /** The speed's size in dp in a meter box, by the look {@link #meterFor} gave. */
    static double speedPx(int look, double wDp, double hDp) {
        if (look == SWEEP || look == SWEEP_COMPACT) {
            int[] board = sweepBoard(look == SWEEP_COMPACT);
            return Math.min(wDp / board[0], hDp / board[1]) * sweepFigure();
        }
        if (look == RIM) {
            double r = Math.min(wDp / 2, hDp / Theme.SPRINT_RIM_ASPECT) - 1;
            double th = Math.max(Theme.SPRINT_RIM_THICK_MIN_DP, Theme.SPRINT_RIM_THICK_PCT / (double) Theme.PERCENT * r);
            double ri = r - th - (r >= Theme.SPRINT_RIM_LABELS_DP ? Theme.SPRINT_RIM_LABEL_ROOM_DP : Theme.SPRINT_RIM_TICK_ROOM_DP);
            return Math.min(ri * Theme.SPRINT_RIM_FILL_PCT / (double) Theme.PERCENT, ri * Theme.SPRINT_RIM_CHORD_PM / (double) Theme.SPRINT_PM / SprintWidth.speedEm("888"));
        }
        if (look == NEEDLE) {
            double r = Math.min(wDp / 2, hDp / Theme.SPRINT_NEEDLE_ASPECT) - 1;
            return r * Theme.SPRINT_NEEDLE_SPEED_PCT / (double) Theme.PERCENT;
        }
        if (look == COLUMNS) {
            double sw = Math.max(Theme.SPRINT_COLUMN_SPEED_MIN_DP, Math.min(wDp * Theme.SPRINT_COLUMN_SPEED_PCT / (double) Theme.PERCENT, hDp * Theme.SPRINT_COLUMN_SPEED_H_PM / (double) Theme.SPRINT_PM));
            return speedBoxPx(sw, hDp);
        }
        if (look == LAMPS || look == CHEVRONS) {
            boolean side = hDp < Theme.SPRINT_LAMP_OVER_MIN_DP[1] || wDp < Theme.SPRINT_LAMP_OVER_MIN_DP[0];
            if (side) {
                double sw = Math.max(Theme.SPRINT_LAMP_SPEED_MIN_DP, Math.min(wDp * Theme.SPRINT_LAMP_SPEED_PCT / (double) Theme.PERCENT, hDp * Theme.SPRINT_LAMP_SPEED_H_PM / (double) Theme.SPRINT_PM));
                return speedBoxPx(sw, hDp);
            }
            return speedBoxPx(wDp, hDp - hDp * Theme.SPRINT_LAMP_ROW_PCT / (double) Theme.PERCENT - Theme.SPRINT_GAP_DP);
        }
        return speedBoxPx(wDp, hDp);
    }

    /** The size in dp of the one line under the clock's main figure (the ±, the state word, the measure). */
    static double subPx(double hDp) {
        double want = Math.max(Theme.SPRINT_TEXT_MIN_DP, Math.min(hDp * Theme.SPRINT_SUB_PCT / (double) Theme.PERCENT, Theme.SPRINT_SUB_MAX_DP));
        double room = (hDp - Theme.SPRINT_MAIN_MIN_DP * Theme.SPRINT_SUB_CAP_PCT / (double) Theme.PERCENT) / (Theme.SPRINT_SUB_LEAD_PCT / (double) Theme.PERCENT);
        return Math.max(Theme.SPRINT_TEXT_MIN_DP, Math.min(want, room));
    }

    /** The template a clock is sized for: its text with every digit an 8 and at least two whole digits ("88.8" under 100 s, "888.8" from 100 s, "88.88", "888.88"), so nothing moves while it runs. */
    static String template(String text) {
        int dot = text.indexOf(Theme.SPRINT_DOT);
        int whole = dot < 0 ? text.length() : dot;
        StringBuilder t = new StringBuilder();
        for (int i = whole; i < 2; i++) {
            t.append(Theme.SPRINT_TEMPLATE_DIGIT);
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            t.append(Theme.SPRINT_SEG_DIGITS.indexOf(c) >= 0 ? Theme.SPRINT_TEMPLATE_DIGIT : c);
        }
        return dot < 0 ? t.append(Theme.SPRINT_DOT).append(Theme.SPRINT_TEMPLATE_DIGIT).toString() : t.toString();
    }

    private static double segWidth(String text) {
        double sum = 0;
        for (int i = 0; i < text.length(); i++) {
            sum += text.charAt(i) == Theme.SPRINT_DOT ? Theme.SPRINT_SEG_DOT_PM : Theme.SPRINT_SEG_DIGIT_PM;
        }
        return (sum - Theme.SPRINT_SEG_TRIM_PM) / (double) Theme.SPRINT_PM;
    }

    private static double flipWidth(String text) {
        double sum = 0;
        for (int i = 0; i < text.length(); i++) {
            sum += text.charAt(i) == Theme.SPRINT_DOT ? Theme.SPRINT_FLIP_DOT_PM : Theme.SPRINT_FLIP_DIGIT_PM;
        }
        return sum / (double) Theme.SPRINT_PM;
    }

    /** The clock's room for its main figure: the box less the line under it. */
    private static double area(double hDp) {
        return hDp - subPx(hDp) * Theme.SPRINT_SUB_LEAD_PCT / (double) Theme.PERCENT;
    }

    /** The timer look that is drawn in a clock box: Segment clock and Flip board fall back to plain digits when their digits would be under the main figure's least. */
    static int timerFor(int look, double wDp, double hDp, String template) {
        if (look == SEGMENTS) {
            double hh = Math.min(area(hDp), wDp * Theme.SPRINT_BOX_FILL_97_PCT / (double) Theme.PERCENT / segWidth(template));
            return hh >= Theme.SPRINT_MAIN_MIN_DP * Theme.SPRINT_SEG_PCT / (double) Theme.PERCENT ? SEGMENTS : PLAIN;
        }
        if (look == FLIP) {
            double hh = Math.min(area(hDp), wDp * Theme.SPRINT_BOX_FILL_97_PCT / (double) Theme.PERCENT / flipWidth(template));
            return hh * Theme.SPRINT_FLIP_CARD_PCT / (double) Theme.PERCENT >= Theme.SPRINT_MAIN_MIN_DP ? FLIP : PLAIN;
        }
        return look == PLAIN ? PLAIN : look;
    }

    /** The main figure's size in dp (as text size) for the template, by the look {@link #timerFor} gave. */
    static double mainPx(int look, double wDp, double hDp, String template) {
        double area = area(hDp);
        if (look == SEGMENTS) {
            double hh = Math.min(area, wDp * Theme.SPRINT_BOX_FILL_97_PCT / (double) Theme.PERCENT / segWidth(template));
            return hh / (Theme.SPRINT_SEG_PCT / (double) Theme.PERCENT);
        }
        if (look == FLIP) {
            double hh = Math.min(area, wDp * Theme.SPRINT_BOX_FILL_97_PCT / (double) Theme.PERCENT / flipWidth(template));
            return hh * Theme.SPRINT_FLIP_CARD_PCT / (double) Theme.PERCENT;
        }
        return Math.min(area / (Theme.SPRINT_CAP_PCT / (double) Theme.PERCENT), wDp * Theme.SPRINT_BOX_FILL_PCT / (double) Theme.PERCENT / SprintWidth.clockEm(template));
    }

    /** The index of the first text of {@code list} that fits {@code boxDp} at {@code sizeDp} with the least size or more; the last when none does. */
    static int firstFit(String[] list, double sizeDp, double boxDp, double least) {
        for (int i = 0; i < list.length; i++) {
            if (SprintWidth.fit(list[i], sizeDp, boxDp) >= least) {
                return i;
            }
        }
        return list.length - 1;
    }

    /** The first split row shown when only {@code shown} of {@code total} fit and {@code done} are crossed: the oldest go first, so the newest crossing and the next to come stay. */
    static int firstShown(int total, int done, int shown) {
        return Math.max(0, Math.min(total - shown, done - shown + (done < total ? 1 : 0)));
    }

    /** The size of a split row's text in dp for {@code count} rows in a box {@code boxHDp} high. */
    static double rowPx(double boxHDp, int count, boolean big) {
        double pitch = Math.min(Theme.SPRINT_ROW_MAX_H_DP, (boxHDp + Theme.SPRINT_ROW_GAP_DP) / count);
        return Math.max(Theme.SPRINT_TEXT_MIN_DP, Math.min(big ? Theme.SPRINT_ROW_BIG_DP : Theme.SPRINT_ROW_MAX_DP, (pitch - Theme.SPRINT_ROW_GAP_DP) / 2));
    }

    /** The height of one split row in dp (never under the pitch less the gap). */
    static double rowHeight(double boxHDp, int count) {
        return Math.min(Theme.SPRINT_ROW_MAX_H_DP, (boxHDp + Theme.SPRINT_ROW_GAP_DP) / count) - Theme.SPRINT_ROW_GAP_DP;
    }

    private static double need(String label, String value, String gap, double px) {
        double sum = SprintWidth.dp(label, px) + Theme.SPRINT_ROW_TEXT_GAP_DP + SprintWidth.dp(value, px);
        return gap.isEmpty() ? sum : sum + Theme.SPRINT_ROW_TEXT_GAP_DP + SprintWidth.dp(gap, px);
    }

    /** One split row's text and the size it is set at (never under the least). */
    static final class Row {
        final String label;
        final String value;
        final String gap;
        final double px;

        Row(String label, String value, String gap, double px) {
            this.label = label;
            this.value = value;
            this.gap = gap;
            this.px = px;
        }
    }

    /**
     * One split row's text for a column {@code boxWDp} wide at {@code px}: in the first of five forms that fits at {@code px}; the last form is then set smaller, down to the least text size, and null when even that does not fit. The
     * column's form is chosen by the widest ordinary row ({@code end}, the measure's end, with its unit, and an ordinary time with its ±), so rows never differ
     * in form; a row with a longer real value drops further on its own. {@code value} is the row's own speed, {@code time} and {@code pm} a crossed row's time
     * and ± (null {@code time} for a row still to come).
     */
    static Row rowText(double boxWDp, double px, String end, String value, String unit, boolean ghost, String time, String pm, String gap) {
        double wide = boxWDp - 2 * Theme.SPRINT_ROW_PAD_DP;
        String ordinary = Theme.SPRINT_ROW_ORDINARY_TIME;
        String ordinaryPm = ordinary + " " + Theme.SPRINT_ROW_PM_SIGN + " " + Theme.SPRINT_ROW_ORDINARY_PM;
        String ordinaryGap = ghost ? Theme.SPRINT_ROW_ORDINARY_GAP : "";
        int form = 4;
        for (int i = 0; i < 5; i++) {
            String l = i == 0 ? end + " " + unit : end;
            boolean fit = i < 2 ? need(l, ordinaryPm, ordinaryGap, px) <= wide : i == 2 ? need(l, ordinary, ordinaryGap, px) <= wide
                    : i == 3 ? need(l, ordinaryPm, "", px) <= wide : need(l, ordinary, "", px) <= wide;
            if (fit) {
                form = i;
                break;
            }
        }
        for (int i = form; i < 5; i++) {
            String l = i == 0 ? value + " " + unit : value;
            String v;
            String g;
            if (time == null) {
                v = Theme.SPRINT_ROW_PENDING;
                g = "";
            } else {
                String full = time + (pm.isEmpty() ? "" : " " + Theme.SPRINT_ROW_PM_SIGN + " " + pm);
                v = i < 2 ? full : i == 2 ? time : i == 3 ? full : time;
                g = i < 3 ? gap : "";
            }
            if (need(l, v, g, px) <= wide) {
                return new Row(l, v, g, px);
            }
        }
        String l = value;
        String v = time == null ? Theme.SPRINT_ROW_PENDING : time;
        double fit = (wide - Theme.SPRINT_ROW_TEXT_GAP_DP) / (SprintWidth.em(l) + SprintWidth.em(v));
        return fit >= Theme.SPRINT_TEXT_MIN_DP ? new Row(l, v, "", fit) : null;
    }
}
