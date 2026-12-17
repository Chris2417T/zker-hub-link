package com.zkerhub.link.app;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

/**
 * The Visual page's icon, drawn once for everyone that shows it (DECISIONS S161a, S161b O1): the Settings menu's {@link NavIcon} and the
 * rail's off icon. The shapes are worked out from a side, a unit (a twelfth of the side), the middle and the stroke inset, so
 * that a plain JVM test can compare them. The Settings menu passes whole pixels, as it always did, so its icon is the same pixels as
 * before; the rail passes exact fractions, so a small icon is never squeezed onto a whole-pixel grid.
 */
final class NavGlyph {
    /** A rounded box: {left, top, right, bottom, radius}. */
    static final int BOX = 0;
    /** A circle: {centre x, centre y, radius}. */
    static final int RING = 1;

    private NavGlyph() {
    }

    /** The shapes of the Visual icon: a rounded box, and a circle in the middle of it. Each row is {kind, a, b, c, d, e}. */
    static float[][] visual(float size, float unit, float middle, float inset) {
        return new float[][] {
            {BOX, inset, unit * Theme.NAV_GLYPH_BOX, size - inset, size - unit * Theme.NAV_GLYPH_BOX, unit * Theme.NAV_GLYPH_BOX},
            {RING, middle, middle, unit * Theme.NAV_GLYPH_RING, 0, 0}
        };
    }

    /** Draws the shapes moved to {@code x}, {@code y}, with the paint's own colour and stroke. */
    static void draw(Canvas c, Paint paint, RectF rect, float[][] shapes, float x, float y) {
        for (float[] s : shapes) {
            if (s[0] == BOX) {
                rect.set(x + s[1], y + s[2], x + s[3], y + s[4]);
                c.drawRoundRect(rect, s[5], s[5], paint);
            } else {
                c.drawCircle(x + s[1], y + s[2], s[3], paint);
            }
        }
    }
}
