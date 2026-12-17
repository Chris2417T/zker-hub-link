package com.zkerhub.link.app;

/**
 * The one text-width model of the layout rules (F4a): a text is as wide as its characters times an em width (a share of the text size)
 * times the text size and the user's font scale. It is a deliberately generous estimate, so a test that holds a text in a box with it
 * leaves the real font room to spare; it holds no view, so every font-axis rule is tested on the JVM with the same numbers.
 */
final class TextWidth {
    private static final String DIGITS = "0123456789";

    private TextWidth() {
    }

    /** The width in dp of {@code text} set at {@code sizeSp} when the text size is {@code fontPct} percent of normal, rounded up. */
    static int dp(String text, int sizeSp, int fontPct) {
        int pct = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            pct += DIGITS.indexOf(c) >= 0 ? Theme.TEXT_DIGIT_EM_PCT : " ".indexOf(c) >= 0 ? Theme.TEXT_SPACE_EM_PCT : Theme.TEXT_LETTER_EM_PCT;
        }
        long scaled = (long) pct * sizeSp * fontPct;
        long whole = (long) Theme.PERCENT * Theme.PERCENT;
        return (int) ((scaled + whole - 1) / whole);
    }

    /** The lines {@code text} needs in a box {@code boxDp} wide, breaking between words; a word wider than the box is cut across lines. */
    static int lines(String text, int sizeSp, int fontPct, int boxDp) {
        int lines = 1;
        int used = 0;
        int space = dp(" ", sizeSp, fontPct);
        for (String word : text.split(" ")) {
            int w = dp(word, sizeSp, fontPct);
            if (used > 0 && used + space + w > boxDp) {
                lines++;
                used = 0;
            }
            if (used > 0) {
                used += space;
            }
            while (w > boxDp && boxDp > 0) {
                lines++;
                w -= boxDp;
            }
            used += w;
        }
        return lines;
    }
}
