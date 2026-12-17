package com.zkerhub.link.app;

import java.util.Arrays;
import java.util.Map;

/**
 * The sprint overlay's size and the place it is kept at (SP6, SP7, SP19, designer-02 section 1): the limits for a free area, the grid, the presets, and the two
 * records, tall and short, that hold width, height and place for the window height in use. Pure Java in dp and shares; nothing here reads or writes the store
 * except {@link #write} and {@link #reset}, which a caller hands the map to.
 */
final class SprintSize {
    /** The ten stored keys: width, height, place (hundredths of a percent of the room, 0 to {@link Theme#FINE_MAX}) and Pod shape flag of the tall record, then of the short one. */
    static final String TALL_W = "spr_tw";
    static final String TALL_H = "spr_th";
    static final String TALL_X = "spr_tx";
    static final String TALL_Y = "spr_ty";
    static final String TALL_POD = "spr_tp";
    static final String SHORT_W = "spr_sw";
    static final String SHORT_H = "spr_sh";
    static final String SHORT_X = "spr_sx";
    static final String SHORT_Y = "spr_sy";
    static final String SHORT_POD = "spr_sp";
    static final int PRESET_SMALL = 0;
    static final int PRESET_MEDIUM = 1;
    static final int PRESET_LARGE = 2;
    static final int PRESET_POD = 3;
    /** Every sprint key starts with this; the drive sends none of them to its full re-apply (designer-02 F6, O28). */
    static final String PREFIX = "spr_";
    static final String[] KEYS = (TALL_W + "|" + TALL_H + "|" + TALL_X + "|" + TALL_Y + "|" + TALL_POD + "|"
            + SHORT_W + "|" + SHORT_H + "|" + SHORT_X + "|" + SHORT_Y + "|" + SHORT_POD).split("\\|");

    private SprintSize() {
    }

    /** One window height's size, place and shape (Capsule when pod is false, Round Pod when true). */
    static final class Record {
        final int w;
        final int h;
        final int x;
        final int y;
        final boolean pod;

        Record(int w, int h, int x, int y) {
            this(w, h, x, y, false);
        }

        Record(int w, int h, int x, int y, boolean pod) {
            this.w = w;
            this.h = h;
            this.x = x;
            this.y = y;
            this.pod = pod;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Record && ((Record) o).w == w && ((Record) o).h == h && ((Record) o).x == x && ((Record) o).y == y && ((Record) o).pod == pod;
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(new int[] {w, h, x, y, pod ? 1 : 0});
        }

        @Override
        public String toString() {
            return w + "x" + h + (pod ? "P" : "") + "@" + x + "," + y;
        }
    }

    /** Medium at the default place: bottom-right of the room, which {@link SprintPlace} then clears of the rail. */
    static Record medium() {
        return new Record(Theme.SPRINT_PRESET_MEDIUM_DP[0], Theme.SPRINT_PRESET_MEDIUM_DP[1], Theme.FINE_MAX, Theme.FINE_MAX);
    }

    /** {least width, greatest width, least height, greatest height} in dp for a free area: the greatest are cut to a share of it, floored to the grid. */
    static int[] limits(int freeWDp, int freeHDp) {
        int step = Theme.SPRINT_STEP_DP;
        int wMax = Math.min(Theme.SPRINT_W_MAX_DP, freeWDp * Theme.SPRINT_W_SHARE_PM / Theme.SPRINT_PM / step * step);
        int hMax = Math.min(Theme.SPRINT_H_MAX_DP, freeHDp * Theme.SPRINT_H_SHARE_PM / Theme.SPRINT_PM / step * step);
        return new int[] {Theme.SPRINT_W_MIN_DP, Math.max(Theme.SPRINT_W_MIN_DP, wMax), Theme.SPRINT_H_MIN_DP, Math.max(Theme.SPRINT_H_MIN_DP, hMax)};
    }

    /** {@code v} on the grid, inside {@code lo} to {@code hi}. */
    static int snap(int v, int lo, int hi) {
        int step = Theme.SPRINT_STEP_DP;
        return Math.max(lo, Math.min(hi, Math.round(v / (float) step) * step));
    }

    /** A width and height cut to the limits {@link #limits} gave, on the grid. */
    static int[] cut(int w, int h, int[] limits) {
        return new int[] {snap(w, limits[0], limits[1]), snap(h, limits[2], limits[3])};
    }

    /** Square limits {min, max, min, max} in dp for the Round Pod shape in a free area. */
    static int[] podLimits(int freeWDp, int freeHDp) {
        int step = Theme.SPRINT_STEP_DP;
        int wMax = freeWDp * Theme.SPRINT_W_SHARE_PM / Theme.SPRINT_PM / step * step;
        int hMax = freeHDp * Theme.SPRINT_H_SHARE_PM / Theme.SPRINT_PM / step * step;
        int hi = Math.max(Theme.SPRINT_POD_MIN_DP, Math.min(Theme.SPRINT_POD_MAX_DP, Math.min(wMax, hMax)));
        return new int[] {Theme.SPRINT_POD_MIN_DP, hi, Theme.SPRINT_POD_MIN_DP, hi};
    }

    /** A preset (0 Small, 1 Medium, 2 Large, 3 Round pod) cut to the free area. */
    static int[] preset(int which, int freeWDp, int freeHDp) {
        if (which == PRESET_POD) {
            int[] lim = podLimits(freeWDp, freeHDp);
            int s = snap(Theme.SPRINT_POD_DEFAULT_DP, lim[0], lim[1]);
            return new int[] {s, s};
        }
        int[] p = which == PRESET_SMALL ? Theme.SPRINT_PRESET_SMALL_DP : which == PRESET_MEDIUM ? Theme.SPRINT_PRESET_MEDIUM_DP : Theme.SPRINT_PRESET_LARGE_DP;
        return cut(p[0], p[1], limits(freeWDp, freeHDp));
    }

    /** Which preset (0 Small, 1 Medium, 2 Large, 3 Round pod) matches {@code r} at this free area, or {@link Theme#NO_CHIP} if custom. */
    static int presetIndex(Record r, int freeWDp, int freeHDp) {
        if (r.pod) {
            return PRESET_POD;
        }
        for (int i = 0; i < PRESET_POD; i++) {
            int[] p = preset(i, freeWDp, freeHDp);
            if (r.w == p[0] && r.h == p[1]) {
                return i;
            }
        }
        return (int) Theme.NO_CHIP;
    }

    /** Whether the free height is the tall window's (the bars hidden): the tall record is used. */
    static boolean tall(int freeHDp) {
        return freeHDp >= Theme.SPRINT_TALL_FREE_H_DP;
    }

    private static boolean has(Map<String, ?> m, String wKey, String hKey) {
        return m.get(wKey) instanceof Integer && m.get(hKey) instanceof Integer;
    }

    private static int num(Map<String, ?> m, String key, int fallback) {
        Object v = m.get(key);
        return v instanceof Integer ? (Integer) v : fallback;
    }

    private static boolean flag(Map<String, ?> m, String key) {
        Object v = m.get(key);
        return v instanceof Boolean && (Boolean) v;
    }

    /**
     * The record for a free area. A window height whose record was never set takes the other's, cut to these limits (a place is kept, a size is cut), else Medium.
     * Reading never writes: the store is the same after.
     */
    static Record read(Map<String, ?> store, int freeWDp, int freeHDp) {
        boolean tall = tall(freeHDp);
        boolean mine = tall ? has(store, TALL_W, TALL_H) : has(store, SHORT_W, SHORT_H);
        boolean other = tall ? has(store, SHORT_W, SHORT_H) : has(store, TALL_W, TALL_H);
        boolean useTall = mine || !other ? tall : !tall;
        String[] k = useTall ? new String[] {TALL_W, TALL_H, TALL_X, TALL_Y, TALL_POD} : new String[] {SHORT_W, SHORT_H, SHORT_X, SHORT_Y, SHORT_POD};
        Record d = medium();
        boolean pod = flag(store, k[4]);
        int[] size;
        if (pod) {
            int[] lim = podLimits(freeWDp, freeHDp);
            int s = snap(num(store, k[0], Theme.SPRINT_POD_DEFAULT_DP), lim[0], lim[1]);
            size = new int[] {s, s};
        } else {
            size = cut(num(store, k[0], d.w), num(store, k[1], d.h), limits(freeWDp, freeHDp));
        }
        return new Record(size[0], size[1], clampFine(num(store, k[2], d.x)), clampFine(num(store, k[3], d.y)), pod);
    }

    /** Stores {@code r} as the record of the window height {@code freeHDp}; the other record is not touched. */
    static void write(Map<String, Object> store, int freeHDp, Record r) {
        boolean tall = tall(freeHDp);
        store.put(tall ? TALL_W : SHORT_W, r.w);
        store.put(tall ? TALL_H : SHORT_H, r.h);
        store.put(tall ? TALL_X : SHORT_X, r.x);
        store.put(tall ? TALL_Y : SHORT_Y, r.y);
        store.put(tall ? TALL_POD : SHORT_POD, r.pod);
    }

    /** Reset and Reset all: both records go back to Medium at the default place (their keys are removed); nothing else is touched. */
    static void reset(Map<String, ?> store) {
        for (String key : KEYS) {
            store.remove(key);
        }
    }

    private static int clampFine(int v) {
        return Math.max(0, Math.min(Theme.FINE_MAX, v));
    }
}
