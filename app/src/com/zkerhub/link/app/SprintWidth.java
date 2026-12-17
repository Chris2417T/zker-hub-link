package com.zkerhub.link.app;

/**
 * The sprint overlay's text widths (SP19.1): a per-character table of Roboto Regular's advances from {@link Theme}, times the car-font stress. A text is as wide as
 * its characters and its size, never measured, so the overlay's fit rules run on the JVM with the numbers the drawing will use. {@link TextWidth} stays for Settings.
 */
final class SprintWidth {
    /** True while the bundled digit face (Theme.SPRINT_B3_*) draws the clock and the speed; false when it could not be loaded and the system bold does. */
    private static boolean b3 = true;

    private SprintWidth() {
    }

    static boolean b3() {
        return b3;
    }

    /** Which face the clock and the speed are set in; the layouts are made again for it (SprintLayout.cached). */
    static void face(boolean bundled) {
        b3 = bundled;
    }

    /** The width in em of a clock text: the whole part at full size, the point and tenths at their share, in the bundled face's advances or, without it, the system bold's. */
    static double clockEm(String text) {
        int dot = text.indexOf(Theme.SPRINT_DOT);
        String whole = dot < 0 ? text : text.substring(0, dot);
        String tail = dot < 0 ? "" : text.substring(dot);
        return set(whole) + set(tail) * Theme.SPRINT_B3_TENTH_PCT / (double) Theme.PERCENT;
    }

    /** The width in em of {@code text} in the face in use, the point and tenths at full size. */
    static double set(String text) {
        if (!b3) {
            return em(text);
        }
        long pm = 0;
        for (int i = 0; i < text.length(); i++) {
            pm += advance(text.charAt(i));
        }
        return pm / (double) Theme.SPRINT_PM;
    }

    /** The width in em of a speed text: in the bundled face its advances, else as {@link #em}. */
    static double speedEm(String text) {
        return set(text);
    }

    /** The width in dp of a clock text set at {@code sizeDp}. */
    static double clockDp(String text, double sizeDp) {
        return clockEm(text) * sizeDp;
    }

    /** The advance in per mille of the bundled face for {@code c}; what an unknown character takes when it has none. */
    static int advance(char c) {
        int at = Theme.SPRINT_B3_CHARS.indexOf(c);
        return at >= 0 ? Theme.SPRINT_B3_PM[at] : Theme.SPRINT_GLYPH_UNKNOWN_PM;
    }

    /** The width of {@code text} in em (a share of the text size), stress included. */
    static double em(String text) {
        long pm = 0;
        for (int i = 0; i < text.length(); i++) {
            pm += glyph(text.charAt(i));
        }
        return pm * (double) Theme.SPRINT_TEXT_STRESS_PCT / (Theme.PERCENT * (double) Theme.SPRINT_PM);
    }

    /** The width in dp of {@code text} set at {@code sizeDp}. */
    static double dp(String text, double sizeDp) {
        return em(text) * sizeDp;
    }

    /** The largest size not past {@code sizeDp} at which {@code text} is no wider than {@code boxDp}. */
    static double fit(String text, double sizeDp, double boxDp) {
        return Math.min(sizeDp, boxDp / em(text));
    }

    private static int glyph(char c) {
        int at = c - Theme.SPRINT_GLYPH_FIRST;
        if (at >= 0 && at < Theme.SPRINT_GLYPH_PM.length) {
            return Theme.SPRINT_GLYPH_PM[at];
        }
        int extra = Theme.SPRINT_GLYPH_EXTRA.indexOf(c);
        return extra >= 0 ? Theme.SPRINT_GLYPH_EXTRA_PM[extra] : Theme.SPRINT_GLYPH_UNKNOWN_PM;
    }
}
