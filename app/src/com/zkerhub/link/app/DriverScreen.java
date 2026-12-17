package com.zkerhub.link.app;

/**
 * The rules of the driver screen test (DD2, DD3): which display, whether the car is stopped in P, where the box goes and how big
 * its text may be, and the lines About shows. Numbers in, text out, so each is checked without a screen.
 */
final class DriverScreen {
    static final String NONE = "No driver screen found";
    static final String ONLY_IN_P = "Only in P, stopped";
    static final String ACCEPTED = "accepted";

    private DriverScreen() {
    }

    /**
     * Which display is the driver screen: exactly 2560x536 real pixels, never id 0, the lowest id if two match. Found by size, never by
     * id, like the HUD (S53 H1). Returns an index into the arrays, or -1.
     */
    static int pick(int[] ids, int[] widths, int[] heights) {
        int best = -1;
        for (int i = 0; i < ids.length; i++) {
            if (ids[i] == 0 || widths[i] != Theme.DRIVER_WIDTH_PX || heights[i] != Theme.DRIVER_HEIGHT_PX) {
                continue;
            }
            if (best < 0 || ids[i] < ids[best]) {
                best = i;
            }
        }
        return best;
    }

    /**
     * Whether the test may be up: the gear is P and the speed rounds to 0. A gear or speed that could not be read is not allowed
     * (UNKNOWN, NaN): nothing is drawn while the state is unknown.
     */
    static boolean allowed(Event.Gear gear, double kmh) {
        return gear == Event.Gear.P && !Double.isNaN(kmh) && Math.round(kmh) == 0;
    }

    /** The test box: the display's right {@code DRIVER_BOX_RIGHT_PCT} % by its top {@code DRIVER_BOX_TOP_PCT} %, as x, y, width, height. */
    static int[] box(int displayW, int displayH) {
        int w = displayW * Theme.DRIVER_BOX_RIGHT_PCT / Theme.PERCENT;
        int h = displayH * Theme.DRIVER_BOX_TOP_PCT / Theme.PERCENT;
        return new int[] {displayW - w, 0, w, h};
    }

    /**
     * The text size that fits: {@code wantPx} when the text measured at it ({@code wantW} by {@code wantH}) fits inside the box less the
     * padding on every side, otherwise the size scaled down until it does.
     */
    static float fit(float wantPx, float wantW, float wantH, int boxW, int boxH, int pad) {
        float room = Math.min((boxW - 2 * pad) / wantW, (boxH - 2 * pad) / wantH);
        return room >= 1 ? wantPx : wantPx * Math.max(room, 0);
    }

    /** The wanted text size in px: its dp at the screen density and at the owner's font scale. */
    static float wantPx(float textDp, float density, float fontScale) {
        return textDp * density * fontScale;
    }

    /** The padding in px at the screen density. */
    static int padPx(int padDp, float density) {
        return Math.round(padDp * density);
    }

    /** The flag bits as names, joined by a space; a bit with no name shows as hex; no flags is "none". */
    static String flagNames(int flags) {
        StringBuilder s = new StringBuilder();
        int rest = flags;
        for (int i = 0; i < Theme.DISPLAY_FLAG_BITS.length; i++) {
            if ((rest & Theme.DISPLAY_FLAG_BITS[i]) != 0) {
                s.append(s.length() > 0 ? " " : "").append(Theme.DISPLAY_FLAG_NAMES[i]);
                rest &= ~Theme.DISPLAY_FLAG_BITS[i];
            }
        }
        if (rest != 0) {
            s.append(s.length() > 0 ? " " : "").append("0x").append(Integer.toHexString(rest));
        }
        return s.length() == 0 ? "none" : s.toString();
    }

    static String stateName(int state) {
        return state >= 0 && state < Theme.DISPLAY_STATE_NAMES.length ? Theme.DISPLAY_STATE_NAMES[state] : String.valueOf(state);
    }

    /** One line of the display list: id, name, size, density, flags as names and state. */
    static String displayLine(int id, String name, int widthPx, int heightPx, int dpi, int flags, int state) {
        StringBuilder s = new StringBuilder("Display ").append(id);
        if (name != null && !name.isEmpty()) {
            s.append(" (").append(name).append(")");
        }
        return s.append(" · ").append(widthPx).append("×").append(heightPx).append(" px · ").append(dpi).append(" dpi · flags ")
                .append(flagNames(flags)).append(" · ").append(stateName(state)).toString();
    }

    /** The time of day, UTC, as hh:mm:ss. */
    static String clock(long epochMs) {
        long s = epochMs / Theme.MS_PER_S;
        return two(s / Theme.S_PER_MIN / Theme.S_PER_MIN % Theme.HOURS_PER_DAY) + ":" + two(s / Theme.S_PER_MIN % Theme.S_PER_MIN) + ":"
                + two(s % Theme.S_PER_MIN);
    }

    private static String two(long n) {
        return String.valueOf(Theme.PERCENT + n).substring(1);
    }

    /** The result kept on About until the next test: what happened, the display it went to and when. */
    static String result(String outcome, int displayId, long epochMs) {
        return "Last test: " + outcome + (displayId < 0 ? "" : " · display " + displayId) + " · " + clock(epochMs) + " UTC";
    }
}
