package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

/**
 * A tile on the Visual page that shows a look as the screen or the HUD would (DECISIONS S73 G6, refuter-87 K52): the sign, the
 * border, and the screen edge scaled into the tile. It draws only when the sign it is handed would look different, and it
 * starts no loop and no timer of its own: the page feeds it once per frame while a Preview runs, and once when a group changes.
 * The HUD tile is black like the HUD itself, with the HUD's own sign colours.
 */
final class PreviewTile extends View {
    private final boolean hud;
    private final SignRenderer renderer;
    private final EdgePainter edge = new EdgePainter();
    private final float density;
    private SignState sign = new RailState().sign();
    /** The hidden tab's look the tile shows instead of the sign, or {@link #SIGN} (H2). */
    static final int SIGN = -1;
    private int tab = SIGN;

    PreviewTile(Context context, boolean hud) {
        super(context);
        this.hud = hud;
        this.renderer = new SignRenderer(hud ? SignRenderer.Look.HUD : SignRenderer.Look.SCREEN);
        this.density = context.getResources().getDisplayMetrics().density;
    }

    /** Takes the sign to draw; asks for a redraw only when it would look different. */
    void show(SignState next) {
        boolean same = sign.sameLook(next);
        sign = next;
        if (!same) {
            invalidate();
        }
    }

    /** Shows the hidden tab in this look, docked on the tile's right edge, or the sign again for {@link #SIGN}. */
    void showTab(int look) {
        if (tab != look) {
            tab = look;
            invalidate();
        }
    }

    /** Colours again, after day or night changed. */
    void restyle() {
        renderer.restyle();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        c.drawColor(hud ? Theme.hudBg : Theme.raised);
        if (tab != SIGN) {
            float tw = Theme.TAB_WIDTH_DP * density;
            float th = Theme.TAB_HEIGHT_DP * density;
            c.save();
            c.translate(w - tw, (h - th) / 2);
            renderer.drawTab(c, tw, th, true, sign, 1, tab);
            c.restore();
            return;
        }
        edge.draw(c, sign, hud ? Theme.EDGE_NIGHT : Theme.edge, getWidth(), getHeight());
        // The sign sits in the middle, small enough that Larger sign, Shake and the glow stay inside the tile
        float box = Math.min(w, h);
        float d = box / (Theme.SCALE_SIGN + 2 * Theme.GLOW_WIDTH + 2 * Theme.SHAKE_AMP);
        renderer.draw(c, w / 2, h / 2, d, box / 2, sign);
        renderer.drawBorder(c, 0, 0, w, h, Theme.BORDER_DP * density, Theme.RAIL_RADIUS_DP * density, sign);
    }
}
