package com.zkerhub.link.app;

/**
 * Which part of the map is on the screen, and what a tap means (DECISIONS S66). The map is in metres, north up; the view
 * shows it at {@link #scale} pixels to the metre around a centre. Pure Java, so the zoom limits, the level of detail and the
 * tap radius are tested without a screen. A tap reaches the stretches within 38 dp of the finger (half of a 76 dp target),
 * but never less than {@link #MIN_HIT_M}, so a short way can still be hit. There is no upper limit: a finger covers 38 dp at every
 * zoom (K69).
 */
final class MapViewport {
    static final double MIN_HIT_M = 12;
    /** The least width of map {@link #showBox} shows, and the room it leaves round the box (a factor). */
    static final double MIN_SHOWN_M = 300;
    private static final double SHOW_MARGIN = 2.5;
    /** The closest zoom, in metres to the pixel. */
    private static final double MIN_METRES_PER_PX = 0.1;
    /** Below these metres to the pixel the finer level is drawn: level 0, then 1, 2, 3, 4, then the coarsest. */
    private static final double[] LEVEL_BELOW_M_PER_PX = {2.5, 10, 40, 160, 640};
    /** A level holds until the zoom has gone this factor past its limit, so a pinch that wobbles on a limit does not flip it. */
    private static final double LEVEL_HOLD = 1.25;

    private final MapGeometry geo;
    private double cx;
    private double cy;
    private double scale = 1;
    private double minScale;
    private double maxScale = 1 / MIN_METRES_PER_PX;
    private int width;
    private int height;
    /** A view was put back by {@link #restore}, so the first size keeps it instead of fitting the map. */
    private boolean restored;
    /** The level the last {@link #level()} chose; -1 before the first. */
    private int level = -1;

    MapViewport(MapGeometry geo) {
        this.geo = geo;
        cx = geo.minX() + geo.width() / 2.0;
        cy = geo.minY() + geo.height() / 2.0;
    }

    /** The view has a size (or a new one): the first size shows the whole map. */
    void resize(int w, int h) {
        boolean first = width == 0 || height == 0;
        width = w;
        height = h;
        if (w <= 0 || h <= 0) {
            return;
        }
        minScale = fitScale() / 2;
        if (first && !restored) {
            fit();
        } else {
            scale = clamp(scale);
        }
    }

    private double fitScale() {
        double sx = geo.width() > 0 ? width / (double) geo.width() : 1;
        double sy = geo.height() > 0 ? height / (double) geo.height() : 1;
        return Math.min(sx, sy);
    }

    /** Puts a saved view back (a recreate on a change of day or night): the first size then keeps it, and later sizes clamp the scale. */
    void restore(double centreX, double centreY, double scale) {
        cx = centreX;
        cy = centreY;
        this.scale = scale;
        restored = true;
    }

    /** The whole map in view. */
    void fit() {
        cx = geo.minX() + geo.width() / 2.0;
        cy = geo.minY() + geo.height() / 2.0;
        scale = clamp(fitScale());
    }

    private double clamp(double s) {
        return Math.max(minScale, Math.min(maxScale, s));
    }

    double scale() {
        return scale;
    }

    double centreX() {
        return cx;
    }

    double centreY() {
        return cy;
    }

    /** The finger moved by {@code dx}, {@code dy} pixels: the map follows it. */
    void pan(float dx, float dy) {
        cx -= dx / scale;
        cy += dy / scale;
    }

    /** Zooms by {@code factor} about a screen point, which stays where it is. */
    void zoom(float factor, float px, float py) {
        double wx = worldX(px);
        double wy = worldY(py);
        scale = clamp(scale * factor);
        cx = wx - (px - width / 2.0) / scale;
        cy = wy + (py - height / 2.0) / scale;
    }

    /** Centres on a map point with about {@code metresAcross} metres across the view. */
    void focus(double x, double y, double metresAcross) {
        cx = x;
        cy = y;
        scale = clamp(width / Math.max(metresAcross, 1));
    }

    /** Moves the view to a map point and keeps the zoom; the point may lie outside the map. */
    void centreOn(double x, double y) {
        cx = x;
        cy = y;
    }

    /** Moves the view to a map point; if currently zoomed out wider than {@code radiusM} around it, zooms in to that box, otherwise keeps the closer zoom. */
    void centreOnOrZoom(double x, double y, double radiusM) {
        double[] box = {x - radiusM, y - radiusM, x + radiusM, y + radiusM};
        double across = Math.max(MIN_SHOWN_M, Math.max(box[2] - box[0], (box[3] - box[1]) * width / Math.max(height, 1)) * SHOW_MARGIN);
        double target = clamp(width / Math.max(across, 1));
        cx = x;
        cy = y;
        if (target > scale) {
            scale = target;
        }
    }

    /** Shows a box (minX, minY, maxX, maxY) with room round it, at least {@link #MIN_SHOWN_M} across. */
    void showBox(double[] box) {
        double across = Math.max(MIN_SHOWN_M, Math.max(box[2] - box[0], (box[3] - box[1]) * width / Math.max(height, 1)) * SHOW_MARGIN);
        focus((box[0] + box[2]) / 2, (box[1] + box[3]) / 2, across);
    }

    /** The part of the map on the screen, as minX, minY, maxX, maxY in metres, written into {@code out}. */
    void visible(double[] out) {
        out[0] = worldX(0);
        out[1] = worldY(height);
        out[2] = worldX(width);
        out[3] = worldY(0);
    }

    double worldX(float px) {
        return cx + (px - width / 2.0) / scale;
    }

    double worldY(float py) {
        return cy - (py - height / 2.0) / scale;
    }

    float screenX(double x) {
        return (float) ((x - cx) * scale + width / 2.0);
    }

    float screenY(double y) {
        return (float) (height / 2.0 - (y - cy) * scale);
    }

    double lon(float px) {
        return geo.lonOf(worldX(px));
    }

    double lat(float py) {
        return geo.latOf(worldY(py));
    }

    /**
     * The level of detail to draw at this zoom. It follows the zoom alone, never the pan or the content, and keeps the level it
     * had until the zoom is clearly past the limit ({@link #LEVEL_HOLD}).
     */
    int level() {
        double metresPerPx = 1 / scale;
        int top = Math.min(LEVEL_BELOW_M_PER_PX.length, geo.levels() - 1);
        if (level < 0) {
            level = 0;
            while (level < top && metresPerPx >= LEVEL_BELOW_M_PER_PX[level]) {
                level++;
            }
        }
        level = Math.min(level, top);
        while (level < top && metresPerPx >= LEVEL_BELOW_M_PER_PX[level] * LEVEL_HOLD) {
            level++;
        }
        while (level > 0 && metresPerPx < LEVEL_BELOW_M_PER_PX[level - 1] / LEVEL_HOLD) {
            level--;
        }
        return level;
    }

    /**
     * The box a frame draws roads in (minX, minY, maxX, maxY in metres), written into {@code out}: the screen and a road
     * stroke's width round it, so a road whose centre is just off the screen still shows its edge on it.
     */
    void cullBox(double[] out, float density) {
        visible(out);
        double stroke = Theme.MAP_LINE_DP * density / scale;
        out[0] -= stroke;
        out[1] -= stroke;
        out[2] += stroke;
        out[3] += stroke;
    }

    /** How far from a tap a road still counts, in metres, for a screen of this density. */
    double tapRadiusM(float density) {
        return Math.max(MIN_HIT_M, Theme.MAP_HIT_RADIUS_DP * density / scale);
    }
}
