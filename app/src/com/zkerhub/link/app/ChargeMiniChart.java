package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/**
 * Compact power-curve sparkline for the homepage Charging card: draws the last session's kW curve with a subtle filled area under it
 * and a peak-power label in the corner, reusing {@link ChargePlot}'s column aggregation with zero per-frame allocations.
 */
final class ChargeMiniChart extends View {
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final float density;
    private final float padPx;
    private final float radiusPx;
    private final float textPx;
    private List<ChargeMath.Pt> pts = new ArrayList<>();
    private long rawSpan;
    private long span;
    private double peak;
    private double top = 1;
    private double[][] columns = new double[2][0];
    private int builtWidth = -1;

    ChargeMiniChart(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        padPx = Theme.CHARGE_MINI_PAD_DP * density;
        radiusPx = Theme.RADIUS_S_DP * density;
        textPx = Theme.CHARGE_MINI_TEXT_SP * density;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        fill.setStyle(Paint.Style.FILL);
        text.setTextSize(textPx);
        text.setTextAlign(Paint.Align.RIGHT);
    }

    /** Updates the sparkline data; returns true when at least one point is available to draw. */
    boolean set(List<ChargeMath.Pt> points, long spanMs) {
        List<ChargeMath.Pt> next = points == null ? new ArrayList<ChargeMath.Pt>() : points;
        if (next == pts && spanMs == rawSpan) {
            return !pts.isEmpty();
        }
        pts = next;
        rawSpan = spanMs;
        span = Math.max(spanMs, ChargePlot.spanOf(pts));
        peak = ChargePlot.top(pts, ChargePlot.POWER);
        top = ChargePlot.axisMax(peak);
        builtWidth = -1;
        invalidate();
        return !pts.isEmpty();
    }

    private float yOf(double value, float t, float b) {
        return b - (float) ((b - t) * Math.min(value, top) / top);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Math.round(Theme.CHARGE_MINI_H_DP * density));
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float edge = Theme.CONTROL_EDGE_DP * density;
        box.set(edge, edge, w - edge, h - edge);
        fill.setColor(Theme.raised);
        c.drawRoundRect(box, radiusPx, radiusPx, fill);
        stroke.setStrokeWidth(edge);
        stroke.setColor(Theme.line);
        c.drawRoundRect(box, radiusPx, radiusPx, stroke);

        float l = padPx;
        float r = w - padPx;
        float t = padPx;
        float b = h - padPx;
        if (r <= l || b <= t || pts.isEmpty()) {
            return;
        }
        float midY = (t + b) / 2;
        stroke.setStrokeWidth(Theme.CHARGE_GRID_DP * density);
        stroke.setColor(Theme.line);
        c.drawLine(l, midY, r, midY, stroke);

        int width = Math.max(1, Math.round(r - l));
        if (width != builtWidth) {
            builtWidth = width;
            columns = ChargePlot.columns(pts, ChargePlot.POWER, span, width);
        }
        fill.setColor(Theme.accent);
        fill.setAlpha(Theme.CHARGE_MINI_FILL_ALPHA);
        stroke.setStrokeWidth(Theme.CHARGE_LINE_DP * density);
        stroke.setColor(Theme.accent);
        float join = span <= 0 ? 1 : Math.max(1, (float) Theme.CHARGE_STEP_MS * builtWidth / span + 1);
        float lastX = -1;
        float lastY = 0;
        for (int i = 0; i < columns[0].length; i++) {
            if (Double.isNaN(columns[1][i])) {
                continue;
            }
            float x = l + i;
            float low = yOf(columns[0][i], t, b);
            float high = yOf(columns[1][i], t, b);
            c.drawRect(x, high, x + 1, b, fill);
            c.drawLine(x, low, x, high, stroke);
            float mid = (low + high) / 2;
            if (lastX >= 0 && x - lastX <= join) {
                c.drawLine(lastX, lastY, x, mid, stroke);
            }
            lastX = x;
            lastY = mid;
        }
        fill.setAlpha(Theme.ALPHA_MAX);
        if (peak > 0) {
            text.setColor(Theme.pageMuted);
            c.drawText(ChargeText.number(peak) + " kW", r, t + textPx, text);
        }
    }
}
