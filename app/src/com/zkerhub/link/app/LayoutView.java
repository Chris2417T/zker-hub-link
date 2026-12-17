package com.zkerhub.link.app;

/**
 * The part of the HUD the Layout canvas shows (DECISIONS L8, designer-24 item 4): the visible area plus {@link Theme#LAYOUT_VIEW_MARGIN_PX} each side, in
 * the fixed aspect {@link Theme#LAYOUT_VIEW_ASPECT_W} to {@link Theme#LAYOUT_VIEW_ASPECT_H} (the default area's), so the canvas never changes its shape; a
 * larger area is fitted inside it, centred, with the extra margin. Pure Java: the canvas draws through {@link #scale}, and a touch comes back through
 * {@link #toHud}, so the round trip is exact. All sizes are in HUD pixels unless named.
 */
final class LayoutView {
    private LayoutView() {
    }

    /** The fixed HUD visible area (L10): the default insets' area, always shown. */
    static int[] visible() {
        return HudLayout.area(Theme.HUD_INSET_LEFT, Theme.HUD_INSET_TOP, Theme.HUD_INSET_RIGHT, Theme.HUD_INSET_BOTTOM);
    }

    /**
     * The view for an area: {left, top, width, height} in HUD pixels, centred on what encloses both the adjustable area and the fixed visible area (L10a) plus the
     * margin, at the fixed aspect.
     */
    static float[] rect(int[] adjustable) {
        int[] v = visible();
        int l = Math.min(adjustable[0], v[0]);
        int t = Math.min(adjustable[1], v[1]);
        int r = Math.max(adjustable[0] + adjustable[2], v[0] + v[2]);
        int b = Math.max(adjustable[1] + adjustable[3], v[1] + v[3]);
        int[] area = {l, t, r - l, b - t};
        float dw = area[2] + 2f * Theme.LAYOUT_VIEW_MARGIN_PX;
        float dh = area[3] + 2f * Theme.LAYOUT_VIEW_MARGIN_PX;
        float s = Math.max(dw / Theme.LAYOUT_VIEW_ASPECT_W, dh / Theme.LAYOUT_VIEW_ASPECT_H);
        float w = Theme.LAYOUT_VIEW_ASPECT_W * s;
        float h = Theme.LAYOUT_VIEW_ASPECT_H * s;
        return new float[] {area[0] - Theme.LAYOUT_VIEW_MARGIN_PX + (dw - w) / 2, area[1] - Theme.LAYOUT_VIEW_MARGIN_PX + (dh - h) / 2, w, h};
    }

    /** The canvas height for a width, at the view's fixed aspect. */
    static int height(int widthPx) {
        return Math.round(widthPx * (float) Theme.LAYOUT_VIEW_ASPECT_H / Theme.LAYOUT_VIEW_ASPECT_W);
    }

    /** Canvas pixels per HUD pixel for a canvas {@code canvasPx} wide showing {@code view}. */
    static float scale(float canvasPx, float[] view) {
        return canvasPx / view[2];
    }

    /** The HUD pixel under a canvas point (x, y) for a canvas {@code canvasPx} wide showing {@code view}. */
    static float[] toHud(float x, float y, float canvasPx, float[] view) {
        float s = scale(canvasPx, view);
        return new float[] {view[0] + x / s, view[1] + y / s};
    }

    /** The canvas point of a HUD pixel: the inverse of {@link #toHud}. */
    static float[] toCanvas(float hx, float hy, float canvasPx, float[] view) {
        float s = scale(canvasPx, view);
        return new float[] {(hx - view[0]) * s, (hy - view[1]) * s};
    }

    /** The corner readouts of the visible area, "left,top", "right,top", "left,bottom", "right,bottom" as the probe grid writes them (item 4). */
    static String[] cornerLabels(int[] area) {
        int r = area[0] + area[2];
        int b = area[1] + area[3];
        return new String[] {area[0] + "," + area[1], r + "," + area[1], area[0] + "," + b, r + "," + b};
    }
}
