package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/**
 * Animated gesture mockup tile for the Guided setup starting page: draws the actual app visuals
 * (real speed limit sign + Camera+ badge, real Quick button, real jiggle drag, and Power bar minimize)
 * inside a framed stage with a gesture pill, on a lightweight {@link Anim.Frames} loop that runs only
 * while attached and visible.
 */
final class WizardTipView extends View {
    static final int CAMERA = 0;
    static final int QUICK = 1;
    static final int JIGGLE = 2;
    static final int POWER = 3;

    private final int kind;
    private final float density;
    private final SignRenderer sign = new SignRenderer(SignRenderer.Look.SCREEN);
    private final SignState sample = new SignState(String.valueOf(Theme.SAMPLE_LIMIT), 0, 0, false, false);
    private final RailButtons buttons = new RailButtons();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Anim.Frames frames = new Anim.Frames(new Runnable() {
        @Override
        public void run() {
            invalidate();
        }
    });
    private long startMs;
    private boolean attached;

    WizardTipView(Context context, int kind) {
        super(context);
        this.kind = kind;
        this.density = context.getResources().getDisplayMetrics().density;
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextAlign(Paint.Align.CENTER);
        startMs = Anim.now();
    }

    private float dp(float v) {
        return v * density;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(w, Math.round(dp(Theme.WIZ_TIP_H_DP)));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        startMs = Anim.now();
        frames.start();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == View.VISIBLE && attached) {
            frames.start();
        } else {
            frames.stop();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        frames.stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float b = dp(Theme.BORDER_DP);
        float rad = dp(Theme.RAIL_RADIUS_DP);
        rect.set(b, b, w - b, h - b);
        fill.setColor(Theme.raised);
        fill.setAlpha(Theme.ALPHA_MAX);
        c.drawRoundRect(rect, rad, rad, fill);
        stroke.setColor(Theme.line);
        stroke.setStrokeWidth(b);
        stroke.setAlpha(Theme.ALPHA_MAX);
        c.drawRoundRect(rect, rad, rad, stroke);

        long elapsed = Math.max(0, Anim.now() - startMs);
        float p = (elapsed % Theme.WIZ_TIP_CYCLE_MS) / (float) Theme.WIZ_TIP_CYCLE_MS;
        if (kind == CAMERA) {
            drawBadge(c, w, "2× TAP");
            drawCameraTip(c, w / 2f, h / 2f, p);
        } else if (kind == QUICK) {
            drawBadge(c, w, "2× TAP");
            drawQuickTip(c, w / 2f, h / 2f, p);
        } else if (kind == JIGGLE) {
            drawBadge(c, w, "HOLD");
            drawJiggleTip(c, w / 2f, h / 2f, p, elapsed);
        } else {
            drawBadge(c, w, "TAP");
            drawPowerTip(c, w / 2f, h / 2f, p);
        }
    }

    /** Small gesture pill in the top-right corner of the stage. */
    private void drawBadge(Canvas c, float w, String label) {
        text.setTextSize(dp(Theme.WIZ_TIP_PILL_TEXT_DP));
        float tw = text.measureText(label);
        float th = text.descent() - text.ascent();
        float px = dp(Theme.WIZ_TIP_BADGE_PAD_X_DP);
        float py = dp(Theme.WIZ_TIP_BADGE_PAD_Y_DP);
        float inset = dp(Theme.WIZ_TIP_BADGE_INSET_DP);
        float bw = tw + px * 2f;
        float bh = th + py * 2f;
        float r = w - inset;
        float l = r - bw;
        float t = inset;
        rect.set(l, t, r, t + bh);
        fill.setColor(Theme.accent);
        fill.setAlpha(Theme.ALPHA_MAX * Theme.WIZ_TIP_BADGE_ALPHA_PCT / Theme.PERCENT);
        c.drawRoundRect(rect, bh / 2f, bh / 2f, fill);
        fill.setAlpha(Theme.ALPHA_MAX);
        text.setColor(Theme.accent);
        text.setAlpha(Theme.ALPHA_MAX);
        c.drawText(label, (l + r) / 2f, t + bh / 2f - (text.ascent() + text.descent()) / 2f, text);
    }

    /** Tap ripple ring expanding around (cx, cy) over [from, to]. */
    private void drawTapRipple(Canvas c, float cx, float cy, float baseR, float p, float from, float to) {
        if (p < from || p > to) {
            return;
        }
        float t = (p - from) / (to - from);
        float r = baseR * (1f + Theme.WIZ_TIP_RING_GROW * t);
        stroke.setColor(Theme.accent);
        stroke.setStrokeWidth(dp(Theme.WIZ_TIP_RING_STROKE_DP));
        stroke.setAlpha(Math.round(Theme.ALPHA_MAX * (1f - t)));
        c.drawCircle(cx, cy, r, stroke);
        stroke.setAlpha(Theme.ALPHA_MAX);
    }

    /** 1. Double-tap speed limit sign -> real Camera+ confirmation badge. */
    private void drawCameraTip(Canvas c, float cx, float cy, float p) {
        float d = dp(Theme.WIZ_TIP_SIGN_DP);
        float r = d / 2f;
        sign.draw(c, cx, cy, d, r, sample);
        drawTapRipple(c, cx, cy, r, p, 0f, Theme.WIZ_TIP_TAP1_END);
        drawTapRipple(c, cx, cy, r, p, Theme.WIZ_TIP_TAP1_END, Theme.WIZ_TIP_TAP2_END);
        if (p >= Theme.WIZ_TIP_TAP2_END && p <= Theme.WIZ_TIP_SHOW_END) {
            float span = Theme.WIZ_TIP_SHOW_END - Theme.WIZ_TIP_TAP2_END;
            float t = (p - Theme.WIZ_TIP_TAP2_END) / span;
            float alpha = t < Theme.WIZ_TIP_TAP1_END ? t / Theme.WIZ_TIP_TAP1_END
                    : t > Theme.WIZ_TIP_SHOW_END ? (1f - t) / (1f - Theme.WIZ_TIP_SHOW_END) : 1f;
            drawCameraMarked(c, cx, cy, d * Theme.CAM_MARK_DISC_SHARE, Math.max(0f, Math.min(1f, alpha)));
        }
    }

    /** Exact Camera+ confirmation badge drawn by RailView when a speed camera is marked. */
    private void drawCameraMarked(Canvas c, float cx, float cy, float r, float a) {
        if (a <= 0 || r <= 0) {
            return;
        }
        fill.setColor(Theme.signInk);
        fill.setAlpha(Math.round(Theme.ALPHA_MAX * Theme.CAM_MARK_DISC_ALPHA * a));
        c.drawCircle(cx, cy, r, fill);
        stroke.setColor(Theme.stateOk);
        stroke.setAlpha(Math.round(Theme.ALPHA_MAX * a));
        stroke.setStrokeWidth(r * Theme.CAM_MARK_RING_SHARE);
        c.drawCircle(cx, cy, r, stroke);
        fill.setColor(Theme.signFace);
        fill.setAlpha(Math.round(Theme.ALPHA_MAX * a));
        float bw = r * Theme.CAM_MARK_BODY_W;
        float bh = r * Theme.CAM_MARK_BODY_H;
        float by = cy + r * Theme.CAM_MARK_BODY_Y;
        float cr = r * Theme.CAM_MARK_BODY_R;
        rect.set(cx - bw, by - bh, cx + bw, by + bh);
        c.drawRoundRect(rect, cr, cr, fill);
        float vw = r * Theme.CAM_MARK_BUMP_W;
        float vh = r * Theme.CAM_MARK_BUMP_H;
        rect.set(cx - vw, by - bh - vh, cx + vw, by - bh + cr);
        c.drawRoundRect(rect, cr / 2f, cr / 2f, fill);
        fill.setColor(Theme.signInk);
        fill.setAlpha(Math.round(Theme.ALPHA_MAX * a));
        c.drawCircle(cx, by, r * Theme.CAM_MARK_LENS_R, fill);
        float px = cx + r * Theme.CAM_MARK_PLUS_X;
        float py = cy + r * Theme.CAM_MARK_PLUS_Y;
        float arm = r * Theme.CAM_MARK_PLUS_ARM;
        stroke.setColor(Theme.stateOk);
        stroke.setAlpha(Math.round(Theme.ALPHA_MAX * a));
        stroke.setStrokeWidth(r * Theme.CAM_MARK_PLUS_STROKE);
        c.drawLine(px - arm, py, px + arm, py, stroke);
        c.drawLine(px, py - arm, px, py + arm, stroke);
        fill.setAlpha(Theme.ALPHA_MAX);
        stroke.setAlpha(Theme.ALPHA_MAX);
    }

    /** 2. Double-tap Quick button -> opens the app window. */
    private void drawQuickTip(Canvas c, float cx, float cy, float p) {
        float shift = dp(Theme.WIZ_TIP_SHIFT_DP);
        float qx = cx - shift;
        float qd = dp(Theme.WIZ_TIP_SIGN_DP);
        c.save();
        c.translate(qx - qd / 2f, cy - qd / 2f);
        buttons.quickCircle(c, qd, density, 1f, false);
        c.restore();
        drawTapRipple(c, qx, cy, qd / 2f, p, 0f, Theme.WIZ_TIP_TAP1_END);
        drawTapRipple(c, qx, cy, qd / 2f, p, Theme.WIZ_TIP_TAP1_END, Theme.WIZ_TIP_TAP2_END);
        if (p >= Theme.WIZ_TIP_TAP2_END && p <= Theme.WIZ_TIP_SHOW_END) {
            float t = (p - Theme.WIZ_TIP_TAP2_END) / (Theme.WIZ_TIP_SHOW_END - Theme.WIZ_TIP_TAP2_END);
            float pop = (float) Ease.bezier(Math.min(1f, t / Theme.WIZ_TIP_TAP1_END));
            float fade = t > Theme.WIZ_TIP_SHOW_END ? (1f - t) / (1f - Theme.WIZ_TIP_SHOW_END) : 1f;
            float ax = cx + shift;
            float aw = dp(Theme.WIZ_TIP_APP_W_DP) * pop;
            float ah = dp(Theme.WIZ_TIP_APP_H_DP) * pop;
            int a = Math.round(Theme.ALPHA_MAX * Math.max(0f, Math.min(1f, fade)));
            rect.set(ax - aw / 2f, cy - ah / 2f, ax + aw / 2f, cy + ah / 2f);
            fill.setColor(Theme.surface);
            fill.setAlpha(a);
            float rad = dp(Theme.RAIL_RADIUS_DP) / 2f;
            c.drawRoundRect(rect, rad, rad, fill);
            stroke.setColor(Theme.accent);
            stroke.setStrokeWidth(dp(Theme.BORDER_DP));
            stroke.setAlpha(a);
            c.drawRoundRect(rect, rad, rad, stroke);
            text.setColor(Theme.accent);
            text.setAlpha(a);
            text.setTextSize(dp(Theme.WIZ_TIP_PILL_TEXT_DP));
            c.drawText("Zker Hub", ax, cy - (text.ascent() + text.descent()) / 2f, text);
            fill.setAlpha(Theme.ALPHA_MAX);
            stroke.setAlpha(Theme.ALPHA_MAX);
            text.setAlpha(Theme.ALPHA_MAX);
        }
    }

    /** 3. Tap & hold speed limit sign -> real unlock nudge + rapid in-place jiggle -> drag move (jiggle pauses while dragging, matching RailView). */
    private void drawJiggleTip(Canvas c, float cx, float cy, float p, long elapsed) {
        float d = dp(Theme.WIZ_TIP_SIGN_DP);
        float r = d / 2f;
        float x = cx;
        float y = cy;
        float sc = 1f;
        if (p < Theme.WIZ_TIP_HOLD_END) {
            // Growing hold ring around the sign while pressed
            float t = p / Theme.WIZ_TIP_HOLD_END;
            float ringR = r + dp(Theme.WIZ_TIP_RING_STROKE_DP) * (1f + t);
            stroke.setColor(Theme.accent);
            stroke.setStrokeWidth(dp(Theme.WIZ_TIP_RING_STROKE_DP));
            stroke.setAlpha(Math.round(Theme.ALPHA_MAX * t));
            c.drawCircle(cx, cy, ringR, stroke);
            stroke.setAlpha(Theme.ALPHA_MAX);
        } else if (p < Theme.WIZ_TIP_JIGGLE_END) {
            // Real unlock nudge pop (1.0 -> RAIL_NUDGE_SCALE -> 1.0) + rapid in-place RailMotion jiggle
            float nudge = 1f;
            if (p < Theme.WIZ_TIP_NUDGE_END) {
                float nt = (p - Theme.WIZ_TIP_HOLD_END) / (Theme.WIZ_TIP_NUDGE_END - Theme.WIZ_TIP_HOLD_END);
                nudge = 1f + (Theme.RAIL_NUDGE_SCALE - 1f) * (float) Math.sin(nt * (Theme.LAYOUT_FULL_TURN / 2));
            }
            double phase = elapsed / (double) Theme.RAIL_JIGGLE_MS * Theme.LAYOUT_FULL_TURN;
            float jx = (float) Math.sin(phase) * Theme.RAIL_JIGGLE_AMP_DP * density;
            float jy = (float) Math.cos(2 * phase) * Theme.RAIL_JIGGLE_AMP_DP * Theme.RAIL_JIGGLE_Y_SHARE * density;
            sc = nudge * (1f + (float) Math.sin(2 * phase) * Theme.RAIL_JIGGLE_SCALE_AMP);
            x = cx + jx;
            y = cy + jy;
        } else if (p <= Theme.WIZ_TIP_SHOW_END) {
            // Smooth drag right and back (jiggle pauses while dragging, matching RailView)
            float t = (p - Theme.WIZ_TIP_JIGGLE_END) / (Theme.WIZ_TIP_SHOW_END - Theme.WIZ_TIP_JIGGLE_END);
            float slide = (float) Math.sin(t * (Theme.LAYOUT_FULL_TURN / 2)) * dp(Theme.WIZ_TIP_SHIFT_DP);
            stroke.setColor(Theme.line);
            stroke.setStrokeWidth(dp(Theme.BORDER_DP));
            stroke.setAlpha(Theme.ALPHA_MAX);
            c.drawCircle(cx, cy, r, stroke);
            x = cx + slide;
        }
        c.save();
        c.scale(sc, sc, x, y);
        sign.draw(c, x, y, d, r, sample);
        c.restore();
    }

    /** 4. Tap power bar/meter -> Minimize to slim bar and restore. */
    private void drawPowerTip(Canvas c, float cx, float cy, float p) {
        float bw = dp(Theme.WIZ_TIP_POWER_W_DP);
        float fullH = dp(Theme.WIZ_TIP_POWER_H_DP);
        float miniH = dp(Theme.WIZ_TIP_POWER_MINI_H_DP);
        float morph = 0f;
        if (p >= Theme.WIZ_TIP_HOLD_END && p <= Theme.WIZ_TIP_SHOW_END) {
            float t = (p - Theme.WIZ_TIP_HOLD_END) / (Theme.WIZ_TIP_SHOW_END - Theme.WIZ_TIP_HOLD_END);
            if (t < Theme.WIZ_TIP_TAP1_END) {
                morph = (float) Ease.bezier(t / Theme.WIZ_TIP_TAP1_END);
            } else if (t > Theme.WIZ_TIP_SHOW_END) {
                morph = 1f - (float) Ease.bezier((t - Theme.WIZ_TIP_SHOW_END) / (1f - Theme.WIZ_TIP_SHOW_END));
            } else {
                morph = 1f;
            }
        }
        float bh = fullH + (miniH - fullH) * morph;
        float rad = bh / 2f;
        // Track
        rect.set(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f);
        fill.setColor(Theme.surface);
        fill.setAlpha(Theme.ALPHA_MAX);
        c.drawRoundRect(rect, rad, rad, fill);
        stroke.setColor(Theme.line);
        stroke.setStrokeWidth(dp(Theme.BORDER_DP));
        c.drawRoundRect(rect, rad, rad, stroke);
        // Active power fill from centre-right (matching the real bar)
        rect.set(cx, cy - bh / 2f, cx + bw * Theme.WIZ_TIP_TAP2_END, cy + bh / 2f);
        fill.setColor(Theme.accent);
        c.drawRoundRect(rect, rad, rad, fill);
        // Single tap ripple before collapsing
        drawTapRipple(c, cx, cy, fullH, p, 0f, Theme.WIZ_TIP_HOLD_END);
        // Brief "Minimized" label while collapsed
        if (morph > Theme.WIZ_TIP_TAP1_END) {
            text.setColor(Theme.pageMuted);
            text.setAlpha(Math.round(Theme.ALPHA_MAX * morph));
            text.setTextSize(dp(Theme.WIZ_TIP_PILL_TEXT_DP));
            c.drawText("Minimized", cx, cy + fullH - text.ascent() / 2f, text);
            text.setAlpha(Theme.ALPHA_MAX);
        }
    }
}
