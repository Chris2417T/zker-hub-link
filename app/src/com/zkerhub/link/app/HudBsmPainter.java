package com.zkerhub.link.app;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;

/**
 * Draws the HUD blind-spot orange edge glow and/or solid bar (hud-bsm) inside the visible HUD {@code area}. Shaders are
 * built only when the area or glow depth changes, so animation frames allocate nothing and cost zero frames when idle.
 */
final class HudBsmPainter {
    private final Paint[] glow = {new Paint(Paint.ANTI_ALIAS_FLAG), new Paint(Paint.ANTI_ALIAS_FLAG)};
    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] cachedArea = new int[4];
    private final int[] cachedDepth = {-1, -1};
    private final int[] colours = new int[Theme.BSM_GRAD_ALPHAS.length];

    HudBsmPainter() {
        glow[0].setStyle(Paint.Style.FILL);
        glow[1].setStyle(Paint.Style.FILL);
        core.setStyle(Paint.Style.FILL);
        core.setColor(Theme.BSM_CORE);
        bar.setStyle(Paint.Style.FILL);
        bar.setColor(Theme.BSM_ORANGE);
        for (int i = 0; i < colours.length; i++) {
            int a = Math.round(Theme.BSM_GRAD_ALPHAS[i] * Theme.ALPHA_MAX);
            colours[i] = (a << Theme.SIGNAL_ALPHA_SHIFT) | (Theme.BSM_ORANGE & Theme.RGB_MASK);
        }
    }

    /** Draws any active side's orange glow and/or solid bar inside {@code area} with calm pulse (LIT) or fast blink (BLINK). */
    void draw(Canvas c, int[] area, HudBsm.State state, HudBsm.Config cfg, boolean frozen, long now) {
        if (!(frozen ? state.active() : state.active(now)) || area[2] <= 0 || area[3] <= 0) {
            return;
        }
        boolean drawGlow = HudBsm.hasGlow(cfg.style);
        boolean drawBar = HudBsm.hasBar(cfg.style);
        int barW = HudBsm.barPx(cfg.style, cfg.thickPx);
        int[] y = HudBsm.verticalSpan(area, cfg.lengthPct);
        c.save();
        c.clipRect(area[0], area[1], area[0] + area[2], area[1] + area[3]);
        for (int side = 0; side < 2; side++) {
            int s = frozen ? state.side(side) : state.drawSide(side, now);
            if (s == HudBsm.OFF) {
                continue;
            }
            float f = frozen ? 1f : state.fade(side, now);
            if (f <= 0f) {
                continue;
            }
            long elapsed = state.elapsed(side, now);
            if (drawGlow) {
                float ga = (frozen ? HudBsm.frozenGlowAlpha(s, cfg.strengthPct, cfg.opacityPct)
                        : HudBsm.glowAlpha(s, elapsed, cfg.strengthPct, cfg.opacityPct, cfg.pulseMs, cfg.blinkMs)) * f;
                if (ga > 0f) {
                    int depth = HudBsm.depthPx(s, cfg.reachPct, area[2]);
                    ensureShader(area, side, depth);
                    glow[side].setAlpha(toAlphaByte(ga));
                    int[] r = HudBsm.edgeRect(area, side, depth, cfg.lengthPct);
                    c.drawRect(r[0], r[1], r[2], r[3], glow[side]);
                }
            }
            if (drawBar && barW > 0) {
                float ba = (frozen ? HudBsm.frozenBarAlpha(s, cfg.opacityPct)
                        : HudBsm.barAlpha(s, elapsed, cfg.opacityPct, cfg.pulseMs, cfg.blinkMs)) * f;
                if (ba > 0f) {
                    int strip = Math.min(barW, area[2]);
                    Paint p = drawGlow ? core : bar;
                    p.setAlpha(toAlphaByte(ba));
                    if (side == HudBsm.LEFT) {
                        c.drawRect(area[0], y[0], area[0] + strip, y[1], p);
                    } else {
                        c.drawRect(area[0] + area[2] - strip, y[0], area[0] + area[2], y[1], p);
                    }
                }
            }
        }
        c.restore();
    }

    private static int toAlphaByte(float a) {
        return Math.max(0, Math.min(Theme.ALPHA_MAX, Math.round(a * Theme.ALPHA_MAX)));
    }

    /** Dirty bounding rectangle for active or fading side(s), or null if idle. */
    int[] bounds(int[] area, HudBsm.State state, HudBsm.Config cfg, long now) {
        if (!state.active(now) || area[2] <= 0 || area[3] <= 0) {
            return null;
        }
        int dl = HudBsm.extentPx(cfg.style, state.drawSide(HudBsm.LEFT, now), cfg.reachPct, cfg.thickPx, area[2]);
        int dr = HudBsm.extentPx(cfg.style, state.drawSide(HudBsm.RIGHT, now), cfg.reachPct, cfg.thickPx, area[2]);
        if (dl > 0 && dr > 0) {
            int[] y = HudBsm.verticalSpan(area, cfg.lengthPct);
            return new int[] {area[0], y[0], area[0] + area[2], y[1]};
        }
        return dl > 0 ? HudBsm.edgeRect(area, HudBsm.LEFT, dl, cfg.lengthPct) : HudBsm.edgeRect(area, HudBsm.RIGHT, dr, cfg.lengthPct);
    }

    private void ensureShader(int[] area, int side, int depth) {
        boolean sameArea = cachedArea[0] == area[0] && cachedArea[1] == area[1] && cachedArea[2] == area[2] && cachedArea[3] == area[3];
        if (sameArea && cachedDepth[side] == depth) {
            return;
        }
        if (!sameArea) {
            for (int i = 0; i < 4; i++) {
                cachedArea[i] = area[i];
            }
            cachedDepth[0] = -1;
            cachedDepth[1] = -1;
        }
        cachedDepth[side] = depth;
        float x0 = side == HudBsm.LEFT ? area[0] : area[0] + area[2];
        float x1 = side == HudBsm.LEFT ? area[0] + depth : area[0] + area[2] - depth;
        glow[side].setShader(new LinearGradient(x0, area[1], x1, area[1], colours, Theme.BSM_GRAD_STOPS, Shader.TileMode.CLAMP));
    }
}
