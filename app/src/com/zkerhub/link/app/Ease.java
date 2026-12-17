package com.zkerhub.link.app;

/** The growth curve (S141): a cubic-bezier from (0,0) to (1,1) whose two control points are Theme tokens. */
final class Ease {
    private Ease() {
    }

    /** The share of the way done at time {@code t} (0 to 1), found by halving the bezier's own parameter until its x is {@code t}. */
    static double bezier(double t) {
        double lo = 0;
        double hi = 1;
        double s = t;
        for (int i = 0; i < Theme.EASE_STEPS; i++) {
            s = (lo + hi) / 2;
            if (axis(Theme.GROW_EASE_X1, Theme.GROW_EASE_X2, s) < t) {
                lo = s;
            } else {
                hi = s;
            }
        }
        return axis(Theme.GROW_EASE_Y1, Theme.GROW_EASE_Y2, s);
    }

    private static double axis(double p1, double p2, double s) {
        double u = 1 - s;
        return Theme.EASE_COEF * u * u * s * p1 + Theme.EASE_COEF * u * s * s * p2 + s * s * s;
    }
}
