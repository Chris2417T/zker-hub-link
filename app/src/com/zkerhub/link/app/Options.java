package com.zkerhub.link.app;

/**
 * The stored settings that are not engine fields (DECISIONS S64, S65): which sources run and show, which one drives the
 * HUD, the Theme setting, the rail's side, height, hidden state and opacity, and the data-age switch. An immutable value;
 * {@link SettingsCodec#options} builds one from stored values and clamps every field, so a bad stored value cannot widen
 * behaviour. Plain Java, no Android types.
 */
final class Options {
    /** A source is shown (ON), not used at all (OFF), or used but not shown (HIDDEN). */
    static final int ON = 0;
    static final int OFF = 1;
    static final int HIDDEN = 2;
    /** HUD source choices; {@link #FIRST} is "first available" in the order Car, then OSM (TomTom comes with A5). */
    static final int FIRST = 0;
    static final int OSM = 1;
    static final int CAR = 2;
    /** HUD pick answer when no source has a value. */
    static final int NONE = -1;
    static final int LEFT = 0;
    static final int RIGHT = 1;
    static final int Y_MAX = 100;
    /** The rail's style: upright, or one flat row at the top or bottom edge (S88). */
    static final int UPRIGHT = 0;
    static final int ROW = 1;
    /** The Rail snapping choices (S88a): nothing, the left and right edges, or every edge. Off is the default. */
    static final int SNAP_OFF = 0;
    static final int SNAP_SIDES = 1;
    static final int SNAP_ALL = 2;
    static final long[] SNAPS = {SNAP_OFF, SNAP_SIDES, SNAP_ALL};
    /** The legacy stored places had no x: it is read from the side, and this marks "not given". */
    static final int X_FROM_SIDE = -1;
    /** A place is also kept in hundredths of a percent (0 to 10000), so a drop comes back to within a pixel (S88). */
    static final int FINE_MAX = Theme.FINE_MAX;
    static final int FINE_UNIT = FINE_MAX / Y_MAX;
    /** "Not stored": the place is the whole percent. */
    static final int NO_FINE = -1;
    /** The ranges of the margin and the chime volume, as {@link Settings} clamps them; the quick button steps inside them. */
    static final int VOLUME_MIN = 10;
    static final int VOLUME_MAX = 100;
    static final int MARGIN_MAX = Theme.MARGIN_MAX;
    static final int[] OPACITIES = Theme.OPACITY_CHOICES;
    /** The values of the choice rows, in the order the buttons show. */
    static final long[] MODES = {ON, OFF, HIDDEN};
    static final long[] HUD_SOURCES = {FIRST, OSM, CAR};
    /** The rail's size steps, as indexes into {@link Theme#RAIL_SCALES}. */
    static final long[] RAIL_SIZES = {0, 1, 2, 3};

    final int osm;
    final int car;
    final int hudSource;
    final int theme;
    final int side;
    /** The rail's top, 0 to 100 % of the room above and below it. */
    final int yPct;
    /** The rail's left, 0 to 100 % of the room beside it; a place stored before S88 reads from the side, flush. */
    final int xPct;
    /** The left and the top in hundredths of a percent; the whole percents above are these rounded. */
    final int xFine;
    final int yFine;
    /** {@link #UPRIGHT} or {@link #ROW}; stored, never derived from the place (S136a). */
    final int style;
    /** {@link #SNAP_OFF}, {@link #SNAP_SIDES} or {@link #SNAP_ALL}. */
    final int snap;
    final boolean hidden;
    final boolean showAge;
    final int opacity;

    Options(int osm, int car, int hudSource, int theme, int side, int yPct, boolean hidden, boolean showAge, int opacity) {
        this(osm, car, hudSource, theme, side, yPct, X_FROM_SIDE, UPRIGHT, SNAP_OFF, hidden, showAge, opacity);
    }

    Options(int osm, int car, int hudSource, int theme, int side, int yPct, int xPct, int style, int snap, boolean hidden, boolean showAge,
            int opacity) {
        this(osm, car, hudSource, theme, side, yPct, xPct, NO_FINE, NO_FINE, style, snap, hidden, showAge, opacity);
    }

    Options(int osm, int car, int hudSource, int theme, int side, int yPct, int xPct, int xFine, int yFine, int style, int snap,
            boolean hidden, boolean showAge, int opacity) {
        this.osm = in(osm, ON, HIDDEN, ON);
        this.car = in(car, ON, HIDDEN, ON);
        this.hudSource = in(hudSource, FIRST, CAR, FIRST);
        this.theme = in(theme, Theme.THEME_FOLLOW, Theme.THEME_LIGHT, Theme.THEME_FOLLOW);
        this.side = in(side, LEFT, RIGHT, RIGHT);
        this.yPct = Math.max(0, Math.min(Y_MAX, yPct));
        this.xPct = xPct < 0 || xPct > Y_MAX ? (this.side == RIGHT ? Y_MAX : 0) : xPct;
        // A fine value is used only when it agrees with the whole percent stored beside it, so an old writer never leaves a stale one
        this.xFine = fine(xFine, this.xPct);
        this.yFine = fine(yFine, this.yPct);
        this.style = in(style, UPRIGHT, ROW, UPRIGHT);
        this.snap = in(snap, SNAP_OFF, SNAP_ALL, SNAP_OFF);
        this.hidden = hidden;
        this.showAge = showAge;
        this.opacity = opacity >= Theme.OPACITY_MIN && opacity <= Theme.PERCENT && opacity % Theme.OPACITY_STEP == 0 ? opacity
                : Theme.OPACITY_DEFAULT;
    }

    private static int fine(int fine, int pct) {
        boolean agrees = fine >= 0 && fine <= FINE_MAX && Math.round(fine / (float) FINE_UNIT) == pct;
        return agrees ? fine : pct * FINE_UNIT;
    }

    static Options defaults() {
        return new Options(ON, ON, FIRST, Theme.THEME_FOLLOW, RIGHT, Y_MAX / 2, false, true, Theme.OPACITY_DEFAULT);
    }

    private static int in(int v, int lo, int hi, int fallback) {
        return v < lo || v > hi ? fallback : v;
    }

    /** True if the source is used by the engine and the HUD: ON or HIDDEN. */
    static boolean used(int mode) {
        return mode != OFF;
    }

    /**
     * Which source gives the HUD sign its limit (S64 Q12). An explicit choice is used when that source is on and has a
     * value; if it is Off, Hidden or has no value, the choice falls back to "first available". Returns {@link #OSM},
     * {@link #CAR} or {@link #NONE}.
     */
    int hudPick(boolean osmValue, boolean carValue) {
        if (hudSource == OSM && osm == ON && osmValue) {
            return OSM;
        }
        if (hudSource == CAR && car == ON && carValue) {
            return CAR;
        }
        // First available: the car, then OSM, among the sources that are on; a hidden source only when none is on
        if (car == ON && carValue) {
            return CAR;
        }
        if (osm == ON && osmValue) {
            return OSM;
        }
        if (car == HIDDEN && carValue) {
            return CAR;
        }
        return osm == HIDDEN && osmValue ? OSM : NONE;
    }

    /** True when an explicit HUD source is set but is Off or Hidden, so the HUD uses first available instead (Q12). */
    boolean hudFellBack() {
        return (hudSource == OSM && osm != ON) || (hudSource == CAR && car != ON);
    }
}
