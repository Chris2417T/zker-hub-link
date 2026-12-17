package com.zkerhub.link.app;

/**
 * The sprint panel's contrast (designer-02 F9): the panel's background carries the alpha, so the text on it is judged on the colour that results over whatever
 * the map is behind. {@link PowerColour#contrast} ignores alpha, so the background is blended first, here.
 */
final class SprintInk {
    private SprintInk() {
    }

    /** {@code fg} at {@code alphaPct} percent over the opaque {@code bg}, as its three channels (no alpha byte; the contrast reads the channels only). */
    static int blend(int fg, int alphaPct, int bg) {
        int a = Math.max(0, Math.min(Theme.PERCENT, alphaPct));
        int out = 0;
        for (int shift : Theme.POWER_M_CHANNEL_SHIFTS) {
            int f = (fg >> shift) & Theme.ALPHA_MAX;
            int b = (bg >> shift) & Theme.ALPHA_MAX;
            out |= Math.round((f * a + b * (Theme.PERCENT - a)) / (float) Theme.PERCENT) << shift;
        }
        return out;
    }

    /** The contrast ratio of {@code text} (solid) on the panel colour {@code surface} at {@code alphaPct} over {@code backdrop}. */
    static double onPanel(int text, int surface, int alphaPct, int backdrop) {
        return PowerColour.contrast(text, blend(surface, alphaPct, backdrop));
    }
}
