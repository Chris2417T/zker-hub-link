package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the screen-edge warning is drawn (DECISIONS S18, S20): pure geometry, so every "where" and "style" can be tested at
 * every strength without a canvas. A piece never leaves the display. Widths are shares of the display's shorter side, from
 * {@link Theme}; the strength scales them and the brightness (S20).
 */
final class EdgeGeometry {
    /** A flat colour. */
    static final int SOLID = 0;
    /** A strip against a display edge that fades away from it. */
    static final int FADE = 1;
    /** A glow round a display corner, inside the square given. */
    static final int CORNER = 2;

    /** Sides of a FADE piece and corners of a CORNER piece. */
    static final int LEFT = 0;
    static final int TOP = 1;
    static final int RIGHT = 2;
    static final int BOTTOM = 3;

    private EdgeGeometry() {
    }

    /** One shape: its type, its rectangle, the edge or corner it belongs to and its opacity at full effect (0 to 1). */
    static final class Piece {
        final int type;
        final float left;
        final float top;
        final float right;
        final float bottom;
        final int side;
        final float alpha;

        Piece(int type, float left, float top, float right, float bottom, int side, float alpha) {
            this.type = type;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.side = side;
            this.alpha = alpha;
        }
    }

    /** S77: the share of peak strength of layer {@code i} of {@code n}, counted from the source outwards. 1 at the first, near 0 at the last. */
    static float glowLevel(int i, int n) {
        float f = (n - i) / (float) n;
        return f * f;
    }

    /** The one effect opacity every group follows: the pulse and the warning opacity of the sign (K23). */
    static float opacity(WarningLook look, float warn, float pulse) {
        return SignRenderer.effect(look, warn, pulse);
    }

    /** False when nothing at all would be drawn: no place chosen, or no warning showing. */
    static boolean drawn(WarningLook look, float warn) {
        return look.edge && warn > 0;
    }

    /** The pieces for a display of {@code w} by {@code h} pixels. Whether the edge is on at all is the caller's business. */
    static List<Piece> pieces(WarningLook.Where where, WarningLook.Style style, int strength, float w, float h) {
        List<Piece> out = new ArrayList<>();
        float s = WarningLook.clampStrength(strength) / (float) Theme.PERCENT;
        float m = Math.min(w, h);
        float bright = Theme.EDGE_BRIGHT_MIN + (1 - Theme.EDGE_BRIGHT_MIN) * s;
        if (where == WarningLook.Where.WHOLE) {
            out.add(new Piece(SOLID, 0, 0, w, h, LEFT, Theme.EDGE_TINT_MAX * s));
            return out;
        }
        if (where == WarningLook.Where.CORNERS) {
            float c = m * Theme.EDGE_CORNER_MAX * s;
            out.add(new Piece(CORNER, 0, 0, c, c, LEFT, bright));
            out.add(new Piece(CORNER, w - c, 0, w, c, TOP, bright));
            out.add(new Piece(CORNER, w - c, h - c, w, h, RIGHT, bright));
            out.add(new Piece(CORNER, 0, h - c, c, h, BOTTOM, bright));
            return out;
        }
        int type = style == WarningLook.Style.GLOW ? FADE : SOLID;
        float t;
        if (style == WarningLook.Style.GLOW) {
            t = m * Theme.EDGE_DEPTH_MAX * s;
        } else if (style == WarningLook.Style.OUTLINE) {
            t = Math.max(1, m * Theme.EDGE_OUTLINE_MAX * s);
        } else {
            t = m * Theme.EDGE_BAND_MAX * s;
        }
        boolean driver = where == WarningLook.Where.DRIVER;
        boolean all = where == WarningLook.Where.ALL;
        boolean sides = where == WarningLook.Where.SIDES;
        boolean rows = where == WarningLook.Where.TOP_BOTTOM;
        if (all || sides || (driver && !Theme.DRIVER_SIDE_RIGHT)) {
            out.add(new Piece(type, 0, 0, t, h, LEFT, bright));
        }
        if (all || rows || where == WarningLook.Where.TOP) {
            out.add(new Piece(type, 0, 0, w, t, TOP, bright));
        }
        if (all || sides || (driver && Theme.DRIVER_SIDE_RIGHT)) {
            out.add(new Piece(type, w - t, 0, w, h, RIGHT, bright));
        }
        if (all || rows || where == WarningLook.Where.BOTTOM) {
            out.add(new Piece(type, 0, h - t, w, h, BOTTOM, bright));
        }
        return out;
    }
}
