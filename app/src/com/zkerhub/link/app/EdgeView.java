package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

/**
 * The screen-edge warning (DECISIONS S18, S20, S21): a full-screen view in a window that takes no touch and no focus
 * ({@link RailWindow#edge}). It draws nothing unless a place is chosen and a warning is showing, so it costs no frames when
 * idle. The drawing is {@link EdgePainter}'s, shared with the HUD; the colour is read in the constructor and in
 * {@link #restyle()}, never while drawing. Glows fall smoothly to nothing (S77).
 */
final class EdgeView extends View implements SignFeed.Sink {
    private final EdgePainter painter = new EdgePainter();
    private int[] colours;
    private SignState sign = new RailState().sign();

    EdgeView(Context context) {
        super(context);
        restyle();
    }

    /** Takes the sign for this refresh; asks for a redraw only when it would look different. */
    @Override
    public void show(RailState state, SignState next) {
        boolean same = sign.sameLook(next);
        sign = next;
        if (!same) {
            invalidate();
        }
    }

    /** The edge colour again, after day or night changed. */
    void restyle() {
        colours = Theme.edge;
        invalidate();
    }

    /** The alpha of a piece: its own strength times the sign's effect, so every piece fades with the warning (S22). */
    static int alpha(float piece, float effect) {
        return EdgePainter.alpha(piece, effect);
    }

    @Override
    protected void onDraw(Canvas c) {
        painter.draw(c, sign, colours, getWidth(), getHeight());
    }
}
