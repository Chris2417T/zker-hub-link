package com.zkerhub.link.readings;

/**
 * Text size on the car screen, as a percentage of the base sizes. The screen is read from the driver's seat, further
 * away than a phone, so the default is above 100%. Kept in memory only (the probe saves nothing): it resets to the
 * default when the app process ends. Pure Java (unit tested).
 */
final class TextScale {
    static final int[] STEPS = {100, 115, 130, 150, 175, 200, 250};
    static final int DEFAULT = 130;

    private TextScale() {
    }

    /** The next larger step, or the largest. */
    static int bigger(int percent) {
        for (int step : STEPS) {
            if (step > percent) {
                return step;
            }
        }
        return STEPS[STEPS.length - 1];
    }

    /** The next smaller step, or the smallest. */
    static int smaller(int percent) {
        for (int i = STEPS.length - 1; i >= 0; i--) {
            if (STEPS[i] < percent) {
                return STEPS[i];
            }
        }
        return STEPS[0];
    }

    static float size(int sp, int percent) {
        return sp * percent / 100f;
    }
}
