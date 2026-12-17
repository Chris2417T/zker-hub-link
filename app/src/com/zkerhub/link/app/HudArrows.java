package com.zkerhub.link.app;

import java.util.HashMap;
import java.util.Map;

/**
 * Where the turn-signal arrows go on the HUD (hud-signals D3 to D6). Pure Java over the stored settings, like {@link HudPlaces}: every
 * method takes the stored map and gives a place or the writes to make (a null value removes the key).
 *
 * <p>Each HUD mode has its own pair. An arrow's place is its inset from its own edge of the visible area (the left arrow from the
 * left edge, the right arrow from the right edge) and its top, in HUD pixels; no key means the default: 50 px from its own side and 20 px down from the area's top ({@link #defaultPlace}, L9). The default depends only on the
 * area, never on where the sign is now. Every place that is read or written is cut to the area and nothing else ({@link #clampPlace}, L11): an arrow rests
 * wherever it is put, over the car's gear, band, picture and route rows too, and over our own sign.</p>
 *
 * <p>The two global switches decide what a drag moves: with "Match height" the other arrow takes the dragged arrow's top, with "Match
 * distance from edges" its inset. Turning one on makes every mode's pair match ({@link #match}).</p>
 */
final class HudArrows {
    static final int LEFT = 0;
    static final int RIGHT = 1;

    private HudArrows() {
    }

    /** The arrow's width and height at a sign size: the sign's size scales it, but never below the least width. An unstored size no longer follows the sign: it is fixed ({@link #size(Map)}). */
    static int[] size(int sizePct) {
        int w = Math.max(Theme.HUD_SIGNAL_MIN_PX, Math.round(Theme.HUD_SIGNAL_W_PX * HudLayout.clampSize(sizePct) / (float) Theme.PERCENT));
        return new int[] {w, Math.round(w * Theme.HUD_SIGNAL_H_PX / (float) Theme.HUD_SIGNAL_W_PX)};
    }

    /** Whether the arrow's width and height are stored (the first slider move stores both): the sign's size then no longer scales the arrow (D4a). */
    static boolean sizeStored(Map<String, ?> m) {
        return stored(m, SettingsCodec.HUD_SIG_AW) != null && stored(m, SettingsCodec.HUD_SIG_AH) != null;
    }

    /** The arrow box's width and height for every path (clamp, default, box, inset, drag, match, resize, draw): stored and cut to 24 to 120, else the fixed default of 35 by 35 (7 Dec list f). */
    static int[] size(Map<String, ?> m) {
        if (!sizeStored(m)) {
            return new int[] {Theme.SIGNAL_ARROW_DEFAULT_W, Theme.SIGNAL_ARROW_DEFAULT_H};
        }
        return new int[] {clamp(stored(m, SettingsCodec.HUD_SIG_AW), Theme.SIGNAL_ARROW_MIN, Theme.SIGNAL_ARROW_MAX), clamp(stored(m, SettingsCodec.HUD_SIG_AH), Theme.SIGNAL_ARROW_MIN, Theme.SIGNAL_ARROW_MAX)};
    }

    /** The writes of a first or later width or height move: both keys, the other seeded from the current box (D4a). */
    static Map<String, Object> sizeWrites(Map<String, ?> m, int width, int height) {
        Map<String, Object> out = new HashMap<>();
        out.put(SettingsCodec.HUD_SIG_AW, clamp(width, Theme.SIGNAL_ARROW_MIN, Theme.SIGNAL_ARROW_MAX));
        out.put(SettingsCodec.HUD_SIG_AH, clamp(height, Theme.SIGNAL_ARROW_MIN, Theme.SIGNAL_ARROW_MAX));
        return out;
    }

    static boolean signalsOn(Map<String, ?> m) {
        return SettingsCodec.bool(m, SettingsCodec.HUD_SIGNALS, true);
    }

    static boolean matchHeight(Map<String, ?> m) {
        return SettingsCodec.bool(m, SettingsCodec.HUD_MATCH_HEIGHT, true);
    }

    static boolean matchDistance(Map<String, ?> m) {
        return SettingsCodec.bool(m, SettingsCodec.HUD_MATCH_DISTANCE, true);
    }

    /** The five keys of a mode: left inset, left top, right inset, right top, and which arrow was dragged last. */
    static String[] keys(HudMode mode) {
        return SettingsCodec.HUD_ARROW_KEYS[mode.ordinal()].clone();
    }

    /** Every key a switch may change with its copies: the two match switches and the arrow keys of every mode. */
    static String[] allKeys() {
        String[] out = new String[2 + 5 * HudMode.values().length];
        int at = 0;
        out[at++] = SettingsCodec.HUD_MATCH_HEIGHT;
        out[at++] = SettingsCodec.HUD_MATCH_DISTANCE;
        for (HudMode mode : HudMode.values()) {
            for (String key : keys(mode)) {
                out[at++] = key;
            }
        }
        return out;
    }

    private static Integer stored(Map<String, ?> m, String key) {
        Object v = m.get(key);
        return v instanceof Integer || v instanceof Long ? Integer.valueOf(SettingsCodec.integer(m, key, 0)) : null;
    }

    private static int clamp(int v, int low, int high) {
        return Math.max(low, Math.min(high, v));
    }

    /** The box's left for an inset from its own edge. */
    private static int left(int side, int inset, int w, int[] area) {
        return side == LEFT ? area[0] + inset : area[0] + area[2] - inset - w;
    }

    /** The inset a box left gives, from its own edge. */
    private static int inset(int side, int left, int w, int[] area) {
        return side == LEFT ? left - area[0] : area[0] + area[2] - left - w;
    }

    /** An arrow's inset and top cut to the area and nothing else (L11): {inset, top}. */
    static int[] clampPlace(int inset, int top, int[] wh, int[] area) {
        return new int[] {clamp(inset, 0, Math.max(0, area[2] - wh[0])), clamp(top, area[1], Math.max(area[1], area[1] + area[3] - wh[1]))};
    }

    /**
     * One arrow's default place for a mode at a size in an area (L9): {@link Theme#HUD_ARROW_DEFAULT_INSET} from its own side and
     * {@link Theme#HUD_ARROW_DEFAULT_DOWN} down from the area's top, the same for both arrows and every mode, cut to the area. It ignores the car's boxes, as every place does (L11). Gives back {inset, top}.
     */
    static int[] defaultPlace(HudMode mode, int size, int side, int[] area) {
        return defaultPlace(mode, size(HudLayout.clampSize(size)), side, area);
    }

    /** As above for an arrow box of {@code wh}. */
    static int[] defaultPlace(HudMode mode, int[] wh, int side, int[] area) {
        int maxTop = Math.max(area[1], area[1] + area[3] - wh[1]);
        return new int[] {clamp(Theme.HUD_ARROW_DEFAULT_INSET, 0, Math.max(0, area[2] - wh[0])), clamp(area[1] + Theme.HUD_ARROW_DEFAULT_DOWN, area[1], maxTop)};
    }

    /** An arrow's {inset, top} as it is drawn now: the stored place, else the default, cut to the area and nothing else (L11). */
    static int[] place(Map<String, ?> m, HudMode mode, int side) {
        int[] size = size(m);
        int[] area = HudPlaces.area(m);
        String[] k = SettingsCodec.HUD_ARROW_KEYS[mode.ordinal()];
        int[] def = defaultPlace(mode, size, side, area);
        Integer in = stored(m, k[side * 2]);
        Integer top = stored(m, k[side * 2 + 1]);
        return clampPlace(in == null ? def[0] : in, top == null ? def[1] : top, size, area);
    }

    /** An arrow's drawn box: left, top, width, height in display pixels. */
    static int[] box(Map<String, ?> m, HudMode mode, int side) {
        int[] p = place(m, mode, side);
        int[] wh = size(m);
        return new int[] {left(side, p[0], wh[0], HudPlaces.area(m)), p[1], wh[0], wh[1]};
    }

    /** Both boxes of a mode: the left arrow's, then the right's. */
    static int[][] boxes(Map<String, ?> m, HudMode mode) {
        return new int[][] {box(m, mode, LEFT), box(m, mode, RIGHT)};
    }

    /** The inset from its own edge that puts an arrow's box at {@code left} in the area, for a drag. */
    static int insetOf(Map<String, ?> m, int side, int left) {
        return inset(side, left, size(m)[0], HudPlaces.area(m));
    }

    /** The arrow dragged last in a mode, or the left one when none was. */
    static int last(Map<String, ?> m, HudMode mode) {
        Integer v = stored(m, SettingsCodec.HUD_ARROW_KEYS[mode.ordinal()][4]);
        return v != null && v == RIGHT ? RIGHT : LEFT;
    }

    /** Adds the writes of an arrow's place (its inset and top keys) to {@code out}. */
    static void put(Map<String, Object> out, HudMode mode, int side, int[] place) {
        String[] k = SettingsCodec.HUD_ARROW_KEYS[mode.ordinal()];
        out.put(k[side * 2], place[0]);
        out.put(k[side * 2 + 1], place[1]);
    }

    /**
     * The writes of a drag: the dragged arrow at {@code inset} and {@code top}, cut and moved off the car's boxes; the other arrow takes
     * the dragged one's top and inset as the match switches say, and is then cut and moved the same way, so neither is ever on a car box.
     * The dragged arrow is remembered as the mode's last.
     */
    static Map<String, Object> drag(Map<String, ?> m, HudMode mode, int side, int inset, int top) {
        int[] size = size(m);
        int[] area = HudPlaces.area(m);
        int[] me = clampPlace(inset, top, size, area);
        int other = 1 - side;
        int[] cur = place(m, mode, other);
        int in = matchDistance(m) ? me[0] : cur[0];
        int t = matchHeight(m) ? me[1] : cur[1];
        Map<String, Object> out = new HashMap<>();
        put(out, mode, side, me);
        put(out, mode, other, clampPlace(in, t, size, area));
        out.put(SettingsCodec.HUD_ARROW_KEYS[mode.ordinal()][4], side);
        return out;
    }

    /**
     * The writes when a match switch is turned on (D6): in every mode, the other arrow takes that mode's last dragged arrow's top (height
     * switch) and inset (distance switch), cut and moved off the car's boxes; a mode whose pair already matches writes nothing.
     */
    static Map<String, Object> match(Map<String, ?> m, boolean height, boolean distance) {
        int[] size = size(m);
        int[] area = HudPlaces.area(m);
        Map<String, Object> out = new HashMap<>();
        for (HudMode mode : HudMode.values()) {
            int from = last(m, mode);
            int to = 1 - from;
            int[] a = place(m, mode, from);
            int[] b = place(m, mode, to);
            int[] f = clampPlace(distance ? a[0] : b[0], height ? a[1] : b[1], size, area);
            if (f[0] != b[0] || f[1] != b[1]) {
                put(out, mode, to, f);
            }
        }
        return out;
    }

    /** The writes that put a mode's two arrows back to the edges: their four place keys go (the last-dragged key and the switches stay). */
    static Map<String, Object> reset(HudMode mode) {
        Map<String, Object> out = new HashMap<>();
        String[] k = SettingsCodec.HUD_ARROW_KEYS[mode.ordinal()];
        for (int i = 0; i < 4; i++) {
            out.put(k[i], null);
        }
        return out;
    }

    /** The writes when the sign's size goes to {@code size}: none. The arrow's size is its own (stored, or the fixed default), so no stored top moves (7 Dec list f). */
    static Map<String, Object> resize(Map<String, ?> m, int size) {
        return new HashMap<>();
    }

    /**
     * The arrow's silhouette for a filled {@code Path}, x and y of each corner in turn (hud-edge-glow D8a): a triangular head of
     * {@link Theme#HUD_SIGNAL_HEAD_PX} (of the full width) across the box's full height, and a square-ended shaft of
     * {@link Theme#HUD_SIGNAL_SHAFT_PX} (of the full height) centred on it, both scaled to the box. {@code left}: the tip is at the box's
     * left side, else at its right (the same corners mirrored).
     */
    static float[] shape(int[] box, boolean left) {
        float w = box[2];
        float head = w * Theme.HUD_SIGNAL_HEAD_PX / Theme.HUD_SIGNAL_W_PX;
        float shaft = box[3] * Theme.HUD_SIGNAL_SHAFT_PX / (float) Theme.HUD_SIGNAL_H_PX;
        float cy = box[1] + box[3] / 2f;
        float[][] corner = {{0, cy}, {head, box[1]}, {head, cy - shaft / 2f}, {w, cy - shaft / 2f}, {w, cy + shaft / 2f}, {head, cy + shaft / 2f}, {head, box[1] + box[3]}};
        float[] out = new float[2 * corner.length];
        for (int i = 0; i < corner.length; i++) {
            out[2 * i] = box[0] + (left ? corner[i][0] : w - corner[i][0]);
            out[2 * i + 1] = corner[i][1];
        }
        return out;
    }
}
