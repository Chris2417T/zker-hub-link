package com.zkerhub.link.app;

import java.util.HashMap;
import java.util.Map;

/**
 * The sign's place for each HUD mode, read from and worked out against the stored settings (DECISIONS S129d, S129e, S131). Pure
 * Java: every method takes the stored map and gives a value or the writes to make (a null value in the writes removes the key),
 * so {@link AppPrefs} only applies them and the tests run the real rules.
 *
 * <p>A place is the drawn box's left and top in HUD pixels. Standard always has one. Dynamic and Navigation have none until the
 * user places them (no key stored): they follow Standard. The first time Standard is read with no pixel place, it is converted
 * from the old whole-percent place with no change on the HUD ({@link #migration}); after that the pixel keys decide. Nothing here
 * reads the car's mode.</p>
 *
 * <p>A chosen place (S154, S154c: Left, Beside gear, Right of gear, Bottom right) is one stored number. While it is set, every mode
 * works out its own place from it, in its own car table, at the stored size and area; so a size, inset or mode change re-applies it
 * and no mode copies another's. A drag or a slider clears it by storing what each mode shows ({@link #release}).</p>
 */
final class HudPlaces {
    static final int LEFT = 1;
    static final int BESIDE = 2;
    static final int RIGHT_OF = 3;
    static final int CORNER = 4;
    /** The four buttons' labels, in the order of the numbers above (S154a O3). */
    static final String[] CHOICE_NAMES = {"Left", "Beside gear", "Right of gear", "Bottom right"};

    private HudPlaces() {
    }

    /** The chosen place, 1 to 4, or 0 for a custom one (no key, an old percentage place, or anything that is not a whole 1 to 4). */
    static int choice(Map<String, ?> m) {
        Object v = m.get(SettingsCodec.HUD_PLACE);
        int c = whole(v) ? SettingsCodec.integer(m, SettingsCodec.HUD_PLACE, 0) : 0;
        return c >= LEFT && c <= CORNER ? c : 0;
    }

    /** Every key a release may write, for an Undo snapshot: the chosen place and the six pixel places. */
    static String[] placeKeys() {
        String[] out = new String[1 + 2 * HudMode.values().length];
        int at = 0;
        out[at++] = SettingsCodec.HUD_PLACE;
        for (HudMode mode : HudMode.values()) {
            out[at++] = mode.keys[0];
            out[at++] = mode.keys[1];
        }
        return out;
    }

    /** The writes that choose a place. */
    static Map<String, Object> choose(int choice) {
        Map<String, Object> out = new HashMap<>();
        out.put(SettingsCodec.HUD_PLACE, choice);
        return out;
    }

    /**
     * The box's left and top for a choice in a mode's car state, at a size in an area: Left is Across 0 and Down as the default; beside
     * the gear and right of it use the sign's extent and the gap, centred on the gear; bottom right is the area's corner. Then it is kept
     * inside the area and nothing else: the choice's own place is where the sign rests, over the car's boxes too (L11).
     */
    static int[] choicePlace(int choice, HudMode mode, boolean navigating, int size, int[] area) {
        int e = HudLayout.extent(size, area);
        int[] g = HudCar.gearBox(mode, navigating);
        int left;
        int top = g[1] + g[3] / 2 - e / 2;
        if (choice == LEFT) {
            left = HudLayout.left(HudLayout.DEFAULT_X, size, area);
            top = HudLayout.top(HudLayout.DEFAULT_Y, size, area);
        } else if (choice == BESIDE) {
            left = g[0] - Theme.HUD_GEAR_GAP_PX - e;
        } else if (choice == RIGHT_OF) {
            left = g[0] + g[2] + Theme.HUD_GEAR_GAP_PX;
        } else {
            left = HudLayout.left(Theme.PERCENT, size, area);
            top = HudLayout.top(Theme.PERCENT, size, area);
        }
        int[] b = HudLayout.box(left, top, size, area);
        return new int[] {b[0], b[1]};
    }

    /** The writes that clear a chosen place at {@code size} and keep what each mode shows as its own stored place; empty when none is chosen. */
    static Map<String, Object> release(Map<String, ?> m, int size) {
        return release(m, size, area(m));
    }

    /** As above, with each mode's place worked out in {@code area}, for a change that moves the area too. */
    static Map<String, Object> release(Map<String, ?> m, int size, int[] area) {
        Map<String, Object> out = new HashMap<>();
        int c = choice(m);
        if (c == 0) {
            return out;
        }
        for (HudMode mode : HudMode.values()) {
            int[] p = choicePlace(c, mode, HudCar.navigating(), size, area);
            int[] b = HudLayout.box(p[0], p[1], size, area);
            out.putAll(set(mode, b[0], b[1]));
        }
        out.put(SettingsCodec.HUD_PLACE, null);
        return out;
    }

    /** The size now stored, 10 to 100 %. */
    static int size(Map<String, ?> m) {
        return HudLayout.clampSize(SettingsCodec.integer(m, SettingsCodec.HUD_SIZE, HudLayout.DEFAULT_SIZE));
    }

    /** The four stored insets, left, top, right, bottom, each in range and on the step. */
    static int[] insets(Map<String, ?> m) {
        int[] defaults = {Theme.HUD_INSET_LEFT, Theme.HUD_INSET_TOP, Theme.HUD_INSET_RIGHT, Theme.HUD_INSET_BOTTOM};
        int[] out = new int[4];
        for (int i = 0; i < 4; i++) {
            out[i] = HudLayout.clampInset(SettingsCodec.integer(m, SettingsCodec.HUD_INSETS[i], defaults[i]));
        }
        return out;
    }

    /** The visible area from the stored insets. */
    static int[] area(Map<String, ?> m) {
        int[] in = insets(m);
        return HudLayout.area(in[0], in[1], in[2], in[3]);
    }

    /** The place stored for a mode, cut to the display, or null when it has none (or the keys hold something that is not a number). */
    static int[] stored(Map<String, ?> m, HudMode mode) {
        if (!whole(m.get(mode.keys[0])) || !whole(m.get(mode.keys[1]))) {
            return null;
        }
        int x = SettingsCodec.integer(m, mode.keys[0], 0);
        int y = SettingsCodec.integer(m, mode.keys[1], 0);
        return new int[] {Math.max(0, Math.min(x, Theme.HUD_WIDTH_PX)), Math.max(0, Math.min(y, Theme.HUD_HEIGHT_PX))};
    }

    /** A stored whole number (an int, or a long that is cut to the int range); a text, a boolean or a fraction is not. */
    private static boolean whole(Object o) {
        return o instanceof Integer || o instanceof Long;
    }

    /** Whether the mode has a place of its own. Standard always counts. */
    static boolean placed(Map<String, ?> m, HudMode mode) {
        return mode == HudMode.STANDARD || choice(m) != 0 || stored(m, mode) != null;
    }

    /** Standard's place converted from the old percentage keys, in the given size and area. */
    static int[] fromPercent(Map<String, ?> m, int size, int[] area) {
        int x = HudLayout.clampX(SettingsCodec.integer(m, SettingsCodec.HUD_X, HudLayout.DEFAULT_X));
        int y = HudLayout.clampY(SettingsCodec.integer(m, SettingsCodec.HUD_Y, HudLayout.DEFAULT_Y));
        return new int[] {HudLayout.left(x, size, area), HudLayout.top(y, size, area)};
    }

    /** The place a mode draws at: its own, else Standard's (which is converted from the old percentage while it has no pixel place). */
    static int[] place(Map<String, ?> m, HudMode mode) {
        int c = choice(m);
        if (c != 0) {
            return choicePlace(c, mode, HudCar.navigating(), size(m), area(m));
        }
        int[] own = stored(m, mode);
        if (own != null) {
            return own;
        }
        int[] std = stored(m, HudMode.STANDARD);
        return std != null ? std : fromPercent(m, size(m), area(m));
    }

    /** The drawn box of a mode: left, top, side, kept inside the area. */
    static int[] box(Map<String, ?> m, HudMode mode) {
        int[] p = place(m, mode);
        return HudLayout.box(p[0], p[1], size(m), area(m));
    }

    /** The sign's ring in a mode: left, top and side, then its box's side, inside its box (D26 fault 4); an area's side stops at the ring, never at the box's margin. */
    static int[] ring(Map<String, ?> m, HudMode mode) {
        int[] b = box(m, mode);
        int margin = HudLayout.margin(size(m), area(m));
        return new int[] {b[0] + margin, b[1] + margin, b[2] - 2 * margin, b[2]};
    }

    /** The rings a side must stop at: Standard's, and every other mode that has a place of its own (S129e 5); none while a place is chosen, the sign follows the area. */
    static int[][] boxes(Map<String, ?> m) {
        if (choice(m) != 0) {
            return new int[0][];
        }
        int count = 1;
        for (HudMode mode : HudMode.values()) {
            if (mode != HudMode.STANDARD && stored(m, mode) != null) {
                count++;
            }
        }
        int[][] out = new int[count][];
        int at = 0;
        out[at++] = ring(m, HudMode.STANDARD);
        for (HudMode mode : HudMode.values()) {
            if (mode != HudMode.STANDARD && stored(m, mode) != null) {
                out[at++] = ring(m, mode);
            }
        }
        return out;
    }

    /** The four insets as the area really has them, left, top, right, bottom: the right or bottom one may be less than stored when two would cross. */
    static int[] effectiveInsets(Map<String, ?> m) {
        int[] a = area(m);
        return new int[] {a[0], a[1], Theme.HUD_WIDTH_PX - a[0] - a[2], Theme.HUD_HEIGHT_PX - a[1] - a[3]};
    }

    /** One side's inset (0 left, 1 top, 2 right, 3 bottom) as it may be set now: in range, and stopped at every sign. */
    static int clampSide(Map<String, ?> m, int side, int value) {
        return HudLayout.clampSide(side, value, effectiveInsets(m), boxes(m));
    }

    /**
     * The writes that set one side (S129c): its inset as {@link #clampSide} allows, and any other inset the area had moved stored at
     * the place it is drawn. Without that, setting the top side while a stored bottom inset was being held back would let the bottom
     * line, and the sign with it, jump.
     */
    static Map<String, Object> sideWrites(Map<String, ?> m, int side, int value) {
        Map<String, Object> out = new HashMap<>();
        int[] stored = insets(m);
        int[] drawn = effectiveInsets(m);
        for (int i = 0; i < 4; i++) {
            if (stored[i] != drawn[i]) {
                out.put(SettingsCodec.HUD_INSETS[i], drawn[i]);
            }
        }
        out.put(SettingsCodec.HUD_INSETS[side], clampSide(m, side, value));
        return out;
    }

    /**
     * The one-time rewrite of L11b 5: a sign place stored in a mode that equals the old default (0.14.0: the box at the area's left, {@link Theme#HUD_Y_PRESET_OLD} percent down)
     * becomes the new default (the ring 94 px down); any other stored place is kept. Marks itself done, so it runs once and a place dragged back there later is left alone.
     */
    static Map<String, Object> defaultMigration(Map<String, ?> m) {
        Map<String, Object> out = new HashMap<>();
        if (SettingsCodec.bool(m, SettingsCodec.HUD_PLACE_NEW_DEFAULT, false)) {
            return out;
        }
        out.put(SettingsCodec.HUD_PLACE_NEW_DEFAULT, true);
        int size = size(m);
        int[] area = area(m);
        int[] old = {area[0], area[1] + Math.round(Theme.HUD_Y_PRESET_OLD / (float) Theme.PERCENT * (area[3] - HudLayout.extent(size, area)))};
        int[] seed = seed(m, area);
        for (HudMode mode : HudMode.values()) {
            int[] own = stored(m, mode);
            if (own != null && own[0] == old[0] && own[1] == old[1]) {
                out.putAll(set(mode, seed[0], seed[1]));
            }
        }
        return out;
    }

    /** The writes of the first read of an old percentage place: Standard's keys, in pixels, with no change on the HUD. Empty once they exist. */
    static Map<String, Object> migration(Map<String, ?> m) {
        Map<String, Object> out = new HashMap<>();
        if (stored(m, HudMode.STANDARD) == null) {
            int[] p = fromPercent(m, size(m), area(m));
            out.put(HudMode.STANDARD.keys[0], p[0]);
            out.put(HudMode.STANDARD.keys[1], p[1]);
        }
        return out;
    }

    /** The writes that place a mode. */
    static Map<String, Object> set(HudMode mode, int px, int py) {
        Map<String, Object> out = new HashMap<>();
        out.put(mode.keys[0], px);
        out.put(mode.keys[1], py);
        return out;
    }

    /** The old percentage default place in {@code area} at the stored size, in pixels: what an unplaced Standard draws. */
    static int[] seed(Map<String, ?> m, int[] area) {
        int size = size(m);
        return new int[] {HudLayout.left(HudLayout.DEFAULT_X, size, area), HudLayout.top(HudLayout.DEFAULT_Y, size, area)};
    }

    /** A mode's default place in {@code area} at the stored size, in pixels: its readout (CP50) counted from the ring, cut to the area. */
    static int[] seed(Map<String, ?> m, int[] area, HudMode mode) {
        int size = size(m);
        int margin = HudLayout.margin(size, area);
        int[] at = Theme.HUD_SIGN_DEFAULT_AT[mode.ordinal()];
        int[] b = HudLayout.box(area[0] - margin + at[0], area[1] - margin + at[1], size, area);
        return new int[] {b[0], b[1]};
    }

    /** The writes that put a mode back: each mode to its own default place in {@code area} (CP50). */
    static Map<String, Object> reset(Map<String, ?> m, HudMode mode, int[] area) {
        int[] p = seed(m, area, mode);
        return set(mode, p[0], p[1]);
    }

    /**
     * The writes when the size goes from the stored one to {@code size} (S129e 6): every mode that has a place keeps its centre,
     * then is cut to the area, so none is ever outside it. Standard always has one, converted first if it is still in percent. The
     * size key is not in the writes.
     */
    static Map<String, Object> resize(Map<String, ?> m, int size) {
        Map<String, Object> out = new HashMap<>();
        int was = size(m);
        int[] area = area(m);
        for (HudMode mode : HudMode.values()) {
            if (placed(m, mode)) {
                int[] p = place(m, mode);
                int[] q = HudLayout.recentre(p[0], p[1], was, size, area);
                out.put(mode.keys[0], q[0]);
                out.put(mode.keys[1], q[1]);
            }
        }
        out.putAll(HudArrows.resize(m, size));
        return out;
    }

    /**
     * The writes of the HUD page's sliders (across and down in percent, and the size): Standard goes to a percentage only when it
     * is not the percentage it was at, so a size change alone never nudges the sign; the other modes keep their centres.
     */
    static Map<String, Object> setPercent(Map<String, ?> m, int xPct, int yPct, int size) {
        Map<String, Object> out = new HashMap<>();
        int[] area = area(m);
        int clamped = HudLayout.clampSize(size);
        if (choice(m) != 0) {
            // A chosen place follows the size by itself; whatever moves the sign clears it first ({@link #release}), so only the size is left
            out.put(SettingsCodec.HUD_SIZE, clamped);
            if (clamped != size(m)) {
                out.putAll(HudArrows.resize(m, clamped));
            }
            return out;
        }
        int[] was = percent(m);
        if (clamped != size(m)) {
            out.putAll(resize(m, clamped));
        }
        int[] p = out.containsKey(HudMode.STANDARD.keys[0])
                ? new int[] {(Integer) out.get(HudMode.STANDARD.keys[0]), (Integer) out.get(HudMode.STANDARD.keys[1])}
                : place(m, HudMode.STANDARD);
        int[] b = HudLayout.box(p[0], p[1], clamped, area);
        int px = was[0] == HudLayout.clampX(xPct) ? b[0] : HudLayout.left(xPct, clamped, area);
        int py = was[1] == HudLayout.clampY(yPct) ? b[1] : HudLayout.top(yPct, clamped, area);
        out.put(HudMode.STANDARD.keys[0], px);
        out.put(HudMode.STANDARD.keys[1], py);
        out.put(SettingsCodec.HUD_SIZE, clamped);
        return out;
    }

    /** Standard's across and down as a share of the free range, for the HUD page's sliders. */
    static int[] percent(Map<String, ?> m) {
        int[] area = area(m);
        int[] b = box(m, HudMode.STANDARD);
        int margin = HudLayout.margin(size(m), area);
        return new int[] {HudLayout.pctOf(b[0], area[0] - margin, HudLayout.roomX(size(m), area)), HudLayout.pctOf(b[1], area[1] - margin, HudLayout.roomY(size(m), area))};
    }
}
