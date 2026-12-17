package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/**
 * The chart of the home Charging card when it is big (home-cards HC11, HC16): the last session's power in the accent with its fill, over 0 to its highest power
 * divided by CHARGE_CARD_PEAK_SHARE, and its battery percentage in the percentage colour, over 0 to 100 %, on the same time axis. The first highest power carries a dot
 * and "Peak 239.7 kW"; the battery's last value is written at the right end. Every decision (the scale, the peak, the curves, the labels' places) is made by
 * {@link HomeCards} when the width is known, so a frame allocates nothing.
 */
final class ChargeCardChart extends View {
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final float density;
    private final float padPx;
    private final float radiusPx;
    private List<ChargeMath.Pt> pts = new ArrayList<>();
    private long rawSpan;
    private long span;
    private double startPct = Double.NaN;
    private double endPct = Double.NaN;
    private int peakAt = -1;
    private double top = 1;
    private int builtWidth = -1;
    private double[][] power = new double[2][0];
    private double[] battery = new double[0];
    private float peakX;
    private float peakY;
    private String peakText = "";
    private float[] peakBox;
    private String endText = "";
    private float endY;
    private float[] endBox;
    private float textAscent;

    ChargeCardChart(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        padPx = Theme.CHARGE_MINI_PAD_DP * density;
        radiusPx = Theme.RADIUS_S_DP * density;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        fill.setStyle(Paint.Style.FILL);
        text.setTextSize(Theme.CHARGE_CARD_LABEL_SP * density);
        textAscent = text.ascent();
    }

    /** Updates the data: the samples, the session's length and the typed start and end percentages (NaN when none); true when something drew differently. */
    boolean set(List<ChargeMath.Pt> points, long spanMs, double start, double end) {
        List<ChargeMath.Pt> next = points == null ? new ArrayList<ChargeMath.Pt>() : points;
        if (next == pts && spanMs == rawSpan && Double.compare(start, startPct) == 0 && Double.compare(end, endPct) == 0) {
            return false;
        }
        pts = next;
        rawSpan = spanMs;
        startPct = start;
        endPct = end;
        span = Math.max(spanMs, ChargePlot.spanOf(pts));
        peakAt = HomeCards.peakIndex(pts);
        top = peakAt < 0 ? 1 : HomeCards.powerTop(pts.get(peakAt).kw);
        builtWidth = -1;
        invalidate();
        return true;
    }

    private float yOf(double value, double scale, float t, float b) {
        return b - (float) ((b - t) * Math.min(value, scale) / scale);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Math.round(Theme.CHARGE_CARD_CHART_H_DP * density));
    }

    /** Everything that depends on the width: the columns of both curves, the peak's place and the two labels' places. */
    private void plan(float l, float r, float t, float b, float edge) {
        int width = Math.max(1, Math.round(r - l));
        builtWidth = width;
        power = ChargePlot.columns(pts, ChargePlot.POWER, span, width);
        battery = HomeCards.batteryColumns(pts, span, width, startPct, endPct);
        peakBox = null;
        endBox = null;
        peakText = "";
        endText = "";
        float[] inside = {padPx, edge, getWidth() - padPx, getHeight() - edge};
        float labelH = text.descent() - textAscent;
        float gap = Theme.CHARGE_CARD_LABEL_GAP_DP * density;
        if (peakAt >= 0) {
            ChargeMath.Pt p = pts.get(peakAt);
            peakX = l + ChargePlot.x(p.t, span, width);
            peakY = yOf(p.kw, top, t, b);
            peakText = "Peak " + ChargeText.number(p.kw) + " kW";
            float dotEdge = (Theme.CHARGE_CARD_PEAK_R_DP + Theme.CHARGE_CARD_RING_DP) * density;
            peakBox = HomeCards.peakLabel(peakX, peakY, dotEdge, gap, text.measureText(peakText), labelH, inside);
        }
        double last = HomeCards.lastValue(battery);
        if (!Double.isNaN(last)) {
            endText = ChargeText.pct(last);
            endY = yOf(last, Theme.CHARGE_PERCENT, t, b);
            endBox = HomeCards.endLabel(r, endY, gap, text.measureText(endText), labelH, inside, peakBox, gap);
        }
    }

    /** One curve of columns: a vertical stroke for each column's range, joined to the column before while no more than a step of time lies between them; the power's also fills under itself. */
    private void curve(Canvas c, double[] low, double[] high, double scale, float l, float t, float b, float join, boolean area) {
        if (area) {
            fill.setColor(Theme.accent);
            fill.setAlpha(Theme.CHARGE_MINI_FILL_ALPHA);
        }
        float lastX = -1;
        float lastY = 0;
        for (int i = 0; i < high.length; i++) {
            if (Double.isNaN(high[i])) {
                continue;
            }
            float x = l + i;
            float lo = yOf(low[i], scale, t, b);
            float hi = yOf(high[i], scale, t, b);
            float mid = (lo + hi) / 2;
            boolean joined = lastX >= 0 && x - lastX <= join;
            if (area) {
                // the columns between two readings have none of their own: their fill follows the joining line
                for (float at = lastX + 1; joined && at < x; at++) {
                    c.drawRect(at, lastY + (mid - lastY) * (at - lastX) / (x - lastX), at + 1, b, fill);
                }
                c.drawRect(x, hi, x + 1, b, fill);
            }
            c.drawLine(x, lo, x, hi, stroke);
            if (joined) {
                c.drawLine(lastX, lastY, x, mid, stroke);
            }
            lastX = x;
            lastY = mid;
        }
        fill.setAlpha(Theme.ALPHA_MAX);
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
        if (builtWidth != Math.max(1, Math.round(r - l))) {
            plan(l, r, t, b, edge);
        }
        float join = span <= 0 ? 1 : Math.max(1, (float) Theme.CHARGE_STEP_MS * builtWidth / span + 1);
        stroke.setStrokeWidth(Theme.CHARGE_LINE_DP * density);
        stroke.setColor(Theme.accent);
        curve(c, power[0], power[1], top, l, t, b, join, true);
        stroke.setColor(Theme.chargePct);
        curve(c, battery, battery, Theme.CHARGE_PERCENT, l, t, b, join, false);
        if (peakAt >= 0) {
            float ring = Theme.CHARGE_CARD_RING_DP * density;
            float dot = Theme.CHARGE_CARD_PEAK_R_DP * density;
            fill.setColor(Theme.accent);
            c.drawCircle(peakX, peakY, dot, fill);
            stroke.setStrokeWidth(ring);
            stroke.setColor(Theme.pageInk);
            c.drawCircle(peakX, peakY, dot + ring / 2, stroke);
            text.setColor(Theme.pageInk);
            c.drawText(peakText, peakBox[0], peakBox[1] - textAscent, text);
        }
        if (endBox != null) {
            text.setColor(Theme.chargePct);
            c.drawText(endText, endBox[0], endBox[1] - textAscent, text);
        }
    }
}
