package com.zkerhub.link.app;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;

/**
 * Replays {@link PowerEdge}'s drawing on a canvas (hud-edge-glow B2). The glow is one unit gradient per colour, built by {@link PowerEdgeShaders} when the
 * colours change and never while drawing; a glow is that gradient scaled over its rectangle, so it moves and fades with no filter, shadow or software
 * layer (D4a). The paint's alpha is the glow's strength.
 */
final class PowerEdgeDraw implements PowerEdge.Sink {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final PowerEdgeShaders shaders = new PowerEdgeShaders(new PowerEdgeShaders.Factory() {
        @Override
        public Shader make(int colour) {
            return gradient(colour);
        }
    });
    private Canvas canvas;
    /** The place's Opacity in percent for the draw in hand (power-bar D28a): every rect's alpha and every glow's alpha is multiplied by it. */
    private int opacity = Theme.ITEM_OPACITY_DEFAULT;

    PowerEdgeDraw() {
        paint.setStyle(Paint.Style.FILL);
    }

    /** Builds the gradients for these two colours, once; a call with the same colours builds nothing. */
    void prepare(int accel, int regen) {
        shaders.prepare(accel, regen);
    }

    /** One unit gradient from the colour at the band's edge (0) to nothing (1). */
    private static Shader gradient(int colour) {
        return new LinearGradient(0, 0, 0, 1, colour, colour & Theme.POWER_ALPHA_KEEP, Shader.TileMode.CLAMP);
    }

    void draw(Canvas c, PowerBar.Look look, int opacityPct, int[] area, int[][] boxes, int[] inward, double accel, double regen) {
        canvas = c;
        opacity = opacityPct;
        PowerEdge.draw(this, look, area, boxes, inward, accel, regen);
        canvas = null;
    }

    @Override
    public void rect(float left, float top, float right, float bottom, int colour) {
        paint.setShader(null);
        paint.setColor(PowerBarDraw.fade(colour, opacity));
        canvas.drawRect(left, top, right, bottom, paint);
    }

    @Override
    public void glow(float left, float right, float edgeY, float depth, boolean down, int colour, float alpha) {
        if (depth <= 0 || right <= left) {
            return;
        }
        paint.setShader(shaders.of(colour));
        paint.setAlpha(Math.round(Theme.ALPHA_MAX * Math.max(0, Math.min(1, alpha)) * opacity / Theme.PERCENT));
        canvas.save();
        canvas.translate(left, edgeY);
        canvas.scale(right - left, down ? depth : -depth);
        canvas.drawRect(0, 0, 1, 1, paint);
        canvas.restore();
        paint.setShader(null);
    }
}
