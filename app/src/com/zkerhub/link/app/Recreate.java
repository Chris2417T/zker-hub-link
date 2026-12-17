package com.zkerhub.link.app;

/**
 * What an activity keeps across a recreate on a change of day or night (DECISIONS S89a). The car's top panel reads the
 * window's appearance when the window is made, so each screen is made again instead of rebuilt in place. {@link #once} lets one
 * instance ask for that a single time, and the static methods pack and read back what the new instance needs: the page and
 * scroll of Settings, the scroll of the main screen, and the tab, map view and selected stretch of Corrections. The state is a
 * plain array of numbers (one Bundle entry); a missing or damaged one reads as "nothing kept". Holds no view, so it is tested
 * without a screen.
 */
final class Recreate {
    private boolean asked;

    /**
     * Whether to recreate now: only when day or night differs from the one the screen was made for, and only the first time. The
     * checks that arrive before the old screen is gone (a configuration change and a stored change) ask for nothing more. The
     * new instance reads the day or night afresh, so it never asks for the change it was made for.
     */
    boolean once(boolean nightNow, boolean nightBefore) {
        return once(nightNow, nightBefore, 0, 0);
    }

    /**
     * {@link #once(boolean, boolean)} for a Settings screen that also has a UI size: a change of either asks, and both share the one guard, so a size change
     * and a day or night change that arrive together recreate once, and the new instance reads both afresh (U21a).
     */
    boolean once(boolean nightNow, boolean nightBefore, int sizeNow, int sizeBefore) {
        if (asked || nightNow == nightBefore && sizeNow == sizeBefore) {
            return false;
        }
        asked = true;
        return true;
    }

    /* Settings (and the main screen): the page and the scroll position. */

    static double[] settings(int page, int scrollY) {
        return new double[] {page, scrollY};
    }

    /** The page to open: 0 for no state or one that is not a page of {@code pages}. */
    static int page(double[] state, int pages) {
        if (state == null || state.length != 2 || !(state[0] >= 0 && state[0] < pages)) {
            return 0;
        }
        return (int) state[0];
    }

    /** The scroll position: 0 (the top) for no state or a negative one. */
    static int scrollY(double[] state) {
        if (state == null || state.length != 2 || !(state[1] > 0)) {
            return 0;
        }
        return (int) state[1];
    }

    /* Settings: the open feature (idea 16), in its own entry so the page and scroll above stay as they were. */

    static double[] featureState(int feature) {
        return new double[] {feature};
    }

    /** The feature that was open: -1 for no state, a damaged one, or one that is not a feature of {@code features}. */
    static int featureOf(double[] state, int features) {
        if (state == null || state.length != 1 || !(state[0] >= 0 && state[0] < features)) {
            return -1;
        }
        return (int) state[0];
    }

    /* The guided setup: open, first start, step, the Try a speed choice, the three column scrolls and Settings' scroll under it (C3). */

    static double[] wizard(boolean on, boolean first, int step, int tried, int[] scrolls, int settingsScroll) {
        return new double[] {on ? 1 : 0, first ? 1 : 0, step, tried, scrolls[0], scrolls[1], scrolls[2], settingsScroll};
    }

    /** No setup open. */
    static double[] wizardOff() {
        return wizard(false, false, 0, -1, new int[3], 0);
    }

    private static boolean wizardState(double[] state) {
        return state != null && state.length == 8;
    }

    static boolean wizardOn(double[] state) {
        return wizardState(state) && state[0] == 1;
    }

    static boolean wizardFirst(double[] state) {
        return wizardState(state) && state[1] == 1;
    }

    static int wizardStep(double[] state) {
        return wizardState(state) ? WizardModel.validStep((int) state[2]) : 0;
    }

    /** The Try a speed choice, or -1 for none. */
    static int wizardTried(double[] state) {
        return wizardState(state) && state[3] > 0 && state[3] < Theme.WIZ_TRIED_MAX ? (int) state[3] : -1;
    }

    /** The scroll of a column (0 explanation, 1 rows, 2 preview): 0 for no state or a damaged one. */
    static int wizardScroll(double[] state, int column) {
        return wizardState(state) && state[4 + column] > 0 ? (int) state[4 + column] : 0;
    }

    static int wizardSettingsScroll(double[] state) {
        return wizardState(state) && state[7] > 0 ? (int) state[7] : 0;
    }

    /* Corrections: the tab, the map view (centre and scale) and the selected record (-1 for none). */

    static double[] map(int tab, double centreX, double centreY, double scale, int selected) {
        return new double[] {tab, centreX, centreY, scale, selected};
    }

    private static boolean mapState(double[] state) {
        return state != null && state.length == 5;
    }

    static int tab(double[] state, int tabs) {
        if (!mapState(state) || !(state[0] >= 0 && state[0] < tabs)) {
            return 0;
        }
        return (int) state[0];
    }

    /** A map view was saved: a state of the right size whose centre and scale are numbers and whose scale is above zero. */
    static boolean hasView(double[] state) {
        return mapState(state) && state[3] > 0 && !Double.isInfinite(state[3]) && !Double.isNaN(state[1]) && !Double.isNaN(state[2])
                && !Double.isInfinite(state[1]) && !Double.isInfinite(state[2]);
    }

    static double centreX(double[] state) {
        return state[1];
    }

    static double centreY(double[] state) {
        return state[2];
    }

    static double scale(double[] state) {
        return state[3];
    }

    /** The record of the stretch that was selected, or -1 for none or for no state. */
    static int selected(double[] state) {
        if (!mapState(state) || !(state[4] >= 0)) {
            return -1;
        }
        return (int) state[4];
    }
}
