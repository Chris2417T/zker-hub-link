package com.zkerhub.link.app;

/**
 * Where the car draws its own graphics on the HUD, for each state the car's HUD can be in (DECISIONS S154, S154a, S157, L8). Pure
 * Java over the rows in {@link Theme}: the sign's places beside the gear and the Layout canvas's car layer read the same rows, so one
 * set of numbers serves both. The state is the HUD mode and whether a route is shown ({@link Theme#HUD_CAR_STATE}); no navigation signal can be
 * read yet, so {@link #navigating} stays false.
 *
 * <p>What the Layout canvas draws of them (L11): the gear, the car view's blocked band and the picture, and with a route the route items, as muted reference
 * markings only. Our items are never kept off them, never dimmed and never moved by them: they rest wherever they are put.</p>
 */
final class HudCar {
    private HudCar() {
    }

    /** Whether the car is showing a route. Always false until a signal is found (S154a O1); tests give the seam a true. */
    static boolean navigating() {
        return false;
    }

    /** The table a mode reads, from the one mapping in Theme: Standard's, Dynamic's, or Dynamic with navigation. */
    static int state(HudMode mode, boolean navigating) {
        return Theme.HUD_CAR_STATE[mode.ordinal()][navigating ? 1 : 0];
    }

    /** The gear's box: x, y, width, height. */
    static int[] gearBox(HudMode mode, boolean navigating) {
        return Theme.HUD_CAR_ROWS[state(mode, navigating)][Theme.HUD_CAR_GEAR_ROW].clone();
    }

    /**
     * The cruise and lane-centre circles as cx, cy, radius in HUD pixels (L14): none for 0; for 1 (cruise alone) one centred on the gear's X under its box; for 2
     * both, the same size, the gap between them, the pair centred on the gear's X, cruise on the left. Reference markings only: nothing reads them to block.
     */
    static float[][] cruiseCircles(HudMode mode, boolean navigating, int count) {
        int[] g = gearBox(mode, navigating);
        float r = Theme.HUD_CRUISE_DIAMETER_PX / 2f;
        float x = g[0] + g[2] / 2f;
        float y = g[1] + g[3] + Theme.HUD_CRUISE_BELOW_GEAR_PX + r;
        if (count == 1) {
            return new float[][] {{x, y, r}};
        }
        if (count == 2) {
            float off = r + Theme.HUD_CRUISE_GAP_PX / 2f;
            return new float[][] {{x - off, y, r}, {x + off, y, r}};
        }
        return new float[0][];
    }

    /** The car's opaque environment box ("Car environment"), or null where the state has none (Standard). */
    static int[] carView(HudMode mode, boolean navigating) {
        int s = state(mode, navigating);
        return s == Theme.HUD_CAR_STANDARD ? null : Theme.HUD_CAR_ROWS[s][Theme.HUD_CAR_VIEW_ROW].clone();
    }

    /**
     * The four rectangles of the blocked band of a car view row (x, y, width, height): top and bottom across the full width, left and right between
     * them. Their union is the row less its clear inside (L8).
     */
    static int[][] bandOf(int[] view) {
        int[] b = Theme.HUD_CAR_BAND;
        int midH = view[3] - b[0] - b[3];
        return new int[][] {
            {view[0], view[1], view[2], b[0]},
            {view[0], view[1] + b[0], b[1], midH},
            {view[0] + view[2] - b[2], view[1] + b[0], b[2], midH},
            {view[0], view[1] + view[3] - b[3], view[2], b[3]}};
    }

    /** The blocked band of the state's car view, or none (Standard) (L8). */
    static int[][] bands(int state) {
        return state == Theme.HUD_CAR_STANDARD ? new int[0][] : bandOf(Theme.HUD_CAR_ROWS[state][Theme.HUD_CAR_VIEW_ROW]);
    }

    /** Whether a name of this width and height fits inside a box (x, y, width, height), so it is drawn there (J16). */
    static boolean fits(float textWidth, float textHeight, int[] box) {
        return textWidth <= box[2] && textHeight <= box[3];
    }
}
