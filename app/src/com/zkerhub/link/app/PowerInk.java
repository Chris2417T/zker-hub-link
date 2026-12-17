package com.zkerhub.link.app;

/**
 * The ink and the outline of the centre-screen bar and meters under their glow (power-bar D26a): pure Java. With Stand out on the map on, every drawn part has a
 * dark glow under it, so every ink element (text, ticks, scale marks, hub, needle, labels) takes the night tokens, which are light, in day and night alike; the
 * fills keep their colours. A part is outlined only when it is a fill or a mark whose colour is under {@link Theme#POWER_STAND_MARK_MIN} to 1 against the glow core
 * over one of the reference map tones of the mode ({@link Theme#POWER_MAP_TONES}); the outline follows the fill: dark on a light fill, light on a dark one, by
 * relative luminance. The answer is remembered per colour and mode, so a frame only looks it up.
 */
final class PowerInk {
    private static final int[] flagKeys = new int[Theme.POWER_STAND_CACHE];
    private static final boolean[] flagValues = new boolean[Theme.POWER_STAND_CACHE];
    private static int flagCount;
    private static int flagNext;
    /** How many outline answers were worked out rather than looked up (a test counts it). */
    static int flagComputed;

    private PowerInk() {
    }

    /** Whether a plan is drawn by the night tokens: the page's own theme, or always with the glow up (its ink is light in both). */
    static boolean nightTokens(boolean night, boolean stand) {
        return night || stand;
    }

    /** The relative luminance, 0 to 1, of the colour's red, green and blue. */
    static double luminance(int colour) {
        double sum = 0;
        for (int i = 0; i < Theme.POWER_M_CHANNEL_SHIFTS.length; i++) {
            double c = ((colour >> Theme.POWER_M_CHANNEL_SHIFTS[i]) & Theme.ALPHA_MAX) / (double) Theme.ALPHA_MAX;
            sum += Theme.POWER_LUM_WEIGHTS[i] * Math.pow(c, Theme.POWER_LUM_GAMMA);
        }
        return sum;
    }

    /** The outline a filled part of {@code fill} gets: dark on a light fill, light on a dark one. */
    static int outline(int fill) {
        return luminance(fill) > Theme.POWER_STAND_LUM_SPLIT ? Theme.POWER_STAND_OUTLINE : Theme.POWER_STAND_OUTLINE_LIGHT;
    }

    /** The outline of a plan part: as {@link #outline}, its alpha scaled by the part's own, so a faded part is not ringed at full strength. */
    static int outlineOf(int fill) {
        int out = outline(fill);
        int own = (fill >>> Theme.POWER_ALPHA_SHIFT) & Theme.ALPHA_MAX;
        if (own == Theme.ALPHA_MAX) {
            return out;
        }
        int a = (out >>> Theme.POWER_ALPHA_SHIFT) & Theme.ALPHA_MAX;
        return (out & Theme.POWER_ALPHA_KEEP) | (Math.round(a * own / (float) Theme.ALPHA_MAX) << Theme.POWER_ALPHA_SHIFT);
    }

    /** The share of full alpha the three glow copies make together where they all overlap (the glow core), 0 to 1, by day (0) or night (1). */
    static double core(boolean night) {
        double clear = 1;
        for (double a : Theme.POWER_HALO_ALPHA[night ? 1 : 0]) {
            clear *= 1 - a;
        }
        return 1 - clear;
    }

    /** The reference map tone {@code tone} of the mode with the glow core over it: the backdrop a part is read against; opaque. */
    static int backdrop(boolean night, int tone) {
        double keep = 1 - core(night);
        int out = Theme.ALPHA_MAX << Theme.POWER_ALPHA_SHIFT;
        for (int shift : Theme.POWER_M_CHANNEL_SHIFTS) {
            int under = (Theme.POWER_MAP_TONES[night ? 1 : 0][tone] >> shift) & Theme.ALPHA_MAX;
            int black = (Theme.POWER_HALO_COLOUR >> shift) & Theme.ALPHA_MAX;
            out |= (int) Math.round(black * (1 - keep) + under * keep) << shift;
        }
        return out;
    }

    /** Whether {@code colour} is read at {@code least} to 1 over the glow core on every reference tone of the mode. */
    static boolean reads(int colour, boolean night, double least) {
        for (int tone = 0; tone < Theme.POWER_MAP_TONES[night ? 1 : 0].length; tone++) {
            if (PowerColour.contrast(colour, backdrop(night, tone)) < least) {
                return false;
            }
        }
        return true;
    }

    /** Forgets every remembered outline answer: a colour setting changed. */
    static synchronized void clearFlags() {
        flagCount = 0;
        flagNext = 0;
    }

    /**
     * Whether a fill or a mark of this colour (its channels; its alpha is the part's own) gets the outline in the mode: it does not read {@link Theme#POWER_STAND_MARK_MIN}
     * to 1 against the glow core over every reference map tone. Which parts may be outlined is the part's type (the caller's); this is the colour's say.
     */
    static synchronized boolean outlined(int colour, boolean night) {
        int key = (colour & Theme.POWER_ALPHA_KEEP) | (night ? 1 << Theme.POWER_ALPHA_SHIFT : 0);
        for (int i = 0; i < flagCount; i++) {
            if (flagKeys[i] == key) {
                return flagValues[i];
            }
        }
        flagComputed++;
        boolean value = !reads(colour | (Theme.ALPHA_MAX << Theme.POWER_ALPHA_SHIFT), night, Theme.POWER_STAND_MARK_MIN);
        int at = flagCount < flagKeys.length ? flagCount++ : flagNext;
        flagKeys[at] = key;
        flagValues[at] = value;
        flagNext = (at + 1) % flagKeys.length;
        return value;
    }
}
