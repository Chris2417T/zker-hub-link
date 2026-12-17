package com.zkerhub.link.app;

/**
 * Where the chart's peak mark goes (CP42): the dot at the peak and the plate with the text "Peak 244.5 kW". Pure arithmetic in pixels, run when the data or the size
 * changes and never while drawing. The text stands above the dot when its plate fits between the plot's top edge and the dot, else beside it (right, or left when
 * the right has no room); the plate is kept inside the plot on every side, and the dot is kept below the top edge so it never touches the legend above it.
 */
final class ChargePeak {
    float dotX;
    float dotY;
    float plateL;
    float plateT;
    float plateR;
    float plateB;
    /** The left edge of the text and its baseline. */
    float textX;
    float baseY;

    /**
     * @param px the peak sample's x, {@code py} its y
     * @param textW the text's width, {@code ascent} and {@code descent} (both positive) its height above and below the baseline
     * @param pad the plate's padding and the gap to the dot, {@code dotR} the dot's radius
     * @param l the plot's edges
     */
    void place(float px, float py, float textW, float ascent, float descent, float pad, float dotR, float l, float t, float r, float b) {
        dotX = Math.max(l, Math.min(r, px));
        dotY = Math.max(t + dotR, Math.min(b, py));
        float w = textW + 2 * pad;
        float h = ascent + descent + 2 * pad;
        float top;
        float left;
        float roomAbove = dotY - dotR - pad - t;
        if (roomAbove >= h) {
            top = dotY - dotR - pad - h;
            left = dotX - w / 2;
        } else {
            top = dotY - h / 2;
            left = dotX + dotR + pad;
            if (left + w > r) {
                left = dotX - dotR - pad - w;
            }
        }
        left = Math.max(l, Math.min(r - w, left));
        top = Math.max(t, Math.min(b - h, top));
        plateL = left;
        plateT = top;
        plateR = left + w;
        plateB = top + h;
        textX = left + pad;
        baseY = top + pad + ascent;
    }
}
