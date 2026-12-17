package com.zkerhub.link.app;

/**
 * A stored size as the share of the whole it is drawn in (ui-audit U5 Q9, P1): the floating bar's length as a percent of the screen's width and the HUD
 * bar's length as a percent of the HUD's width. Display only: the stored units (dp and HUD pixels) are unchanged, so no setting moves.
 */
final class Shares {
    private Shares() {
    }

    /** {@code part} as a whole percent of {@code whole}, rounded; 0 when there is no whole. */
    static long percentOf(long part, long whole) {
        return whole <= 0 ? 0 : Math.round(part * Theme.PERCENT / (double) whole);
    }

    /** A slider's text for a length that is a share of {@code whole}: "39 %". */
    static Widgets.Format ofWidth(final long whole) {
        return new Widgets.Format() {
            @Override
            public String of(long value) {
                return percentOf(value, whole) + " %";
            }
        };
    }
}
