package com.zkerhub.link.app;

/**
 * The level a "fade to" slider shows on the Sign page's tile while it moves and for {@link Theme#SIGN_FADE_SAMPLE_MS} after (DECISIONS sign-fade
 * O19, S3). Pure: the clock comes with each call. It is the fade the real sign would draw at the place's item Opacity, floor included, and it touches
 * nothing but the tile.
 */
final class FadeSample {
    private float level = 1;
    private long until;

    /** A slider moved to {@code pct} percent at an item Opacity of {@code opacity} percent: the tile shows it, and the span starts again. */
    void show(int pct, int opacity, long now) {
        level = floored(pct / (float) Theme.PERCENT, opacity);
        until = now + Theme.SIGN_FADE_SAMPLE_MS;
    }

    /** A fade level lifted to the floor of the whole sign: at an item Opacity of {@code opacity} percent, 10 % in all is a larger share of what is drawn (SF3 P2). */
    static float floored(float f, int opacity) {
        float floor = Theme.SIGN_FADE_FLOOR / (float) Math.max(1, opacity);
        return f >= 1 ? 1 : Math.min(1, Math.max(f, floor));
    }

    /** True while the sample shows. */
    boolean active(long now) {
        return now < until;
    }

    /** The level to draw: the sample's while it shows, else full. */
    float at(long now) {
        return active(now) ? level : 1;
    }
}
