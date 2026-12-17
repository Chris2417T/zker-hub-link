package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * The charging plot's maths (charge-tracker E4, designer-02 section 10, T38, T39). Pure Java: a session's samples become one minimum and one maximum
 * per pixel column, so 17 280 samples draw like the panel's width; an axis top is the next 1, 2 or 5 times a power of ten; the minute grid has a step of 1 to 120
 * minutes with at most {@link Theme#CHARGE_GRID_LABELS_MAX} lines across; a touch maps to a column, a column to an offset and an offset to the nearest
 * sample, or none inside a gap. The view only draws what this gives.
 */
final class ChargePlot {
    static final int POWER = 0;
    static final int VOLTS = 1;
    static final int AMPS = 2;
    static final int PERCENT = 3;
    static final int SERIES_COUNT = 4;
    static final int MASK_POWER = 1;
    static final int MASK_VOLTS = 2;
    static final int MASK_AMPS = 4;
    static final int MASK_PERCENT = 8;
    /** What the chart opens with (CP42): Power and Battery %. */
    static final int MASK_DEFAULT = maskOf(POWER) | maskOf(PERCENT);

    private ChargePlot() {
    }

    /** Bitmask for one series index (POWER, VOLTS, AMPS or PERCENT). */
    static int maskOf(int series) {
        return 1 << series;
    }

    /** True when {@code series} is enabled in {@code mask}. */
    static boolean hasSeries(int mask, int series) {
        return (mask & maskOf(series)) != 0;
    }

    /** Toggles {@code series} on or off in {@code mask}. */
    static int toggleMask(int mask, int series) {
        return mask ^ maskOf(series);
    }

    /** First active electrical series (POWER, VOLTS, AMPS) for the left Y-axis, or -1 if none is active. */
    static int primarySeries(int mask) {
        if (hasSeries(mask, POWER)) {
            return POWER;
        }
        if (hasSeries(mask, VOLTS)) {
            return VOLTS;
        }
        if (hasSeries(mask, AMPS)) {
            return AMPS;
        }
        return -1;
    }

    /** Number of active series in {@code mask}. */
    static int seriesCount(int mask) {
        int n = 0;
        for (int s = 0; s < SERIES_COUNT; s++) {
            if (hasSeries(mask, s)) {
                n++;
            }
        }
        return n;
    }

    /**
     * Energy-weighted cumulative battery percentage curve across {@code width} columns from {@code startPct} to {@code endPct}.
     * Falls back to linear interpolation over time when no positive power samples are present; returns NaN columns if either
     * percentage is unknown.
     */
    static double[] percentCurve(List<ChargeMath.Pt> pts, long spanMs, int width, double startPct, double endPct) {
        int n = Math.max(0, width);
        double[] out = new double[n];
        for (int c = 0; c < n; c++) {
            out[c] = Double.NaN;
        }
        if (n == 0 || Double.isNaN(startPct) || Double.isNaN(endPct)) {
            return out;
        }
        if (n == 1 || spanMs <= 0) {
            out[0] = endPct;
            return out;
        }
        double[] cum = new double[pts.size()];
        double total = 0;
        for (int i = 1; i < pts.size(); i++) {
            ChargeMath.Pt a = pts.get(i - 1);
            ChargeMath.Pt b = pts.get(i);
            long dt = b.t - a.t;
            if (dt > 0 && dt <= Theme.CHARGE_STEP_MS) {
                double ka = powerOf(a);
                double kb = powerOf(b);
                if (!Double.isNaN(ka) && !Double.isNaN(kb)) {
                    total += Math.max(0, (ka + kb) / 2.0) * dt;
                }
            }
            cum[i] = total;
        }
        if (total <= 0 || pts.size() < 2) {
            for (int c = 0; c < n; c++) {
                out[c] = startPct + (endPct - startPct) * c / (n - 1);
            }
            return out;
        }
        int idx = 0;
        int last = pts.size() - 1;
        for (int c = 0; c < n; c++) {
            long t = offsetAt(c, n, spanMs);
            while (idx < last && pts.get(idx + 1).t < t) {
                idx++;
            }
            double e;
            if (t <= pts.get(0).t) {
                e = 0;
            } else if (t >= pts.get(last).t) {
                e = total;
            } else {
                long t0 = pts.get(idx).t;
                long t1 = pts.get(idx + 1).t;
                double frac = t1 > t0 ? (double) (t - t0) / (t1 - t0) : 0;
                e = cum[idx] + (cum[idx + 1] - cum[idx]) * frac;
            }
            out[c] = startPct + (endPct - startPct) * (e / total);
        }
        return out;
    }

    private static double powerOf(ChargeMath.Pt p) {
        if (!Double.isNaN(p.kw)) {
            return p.kw;
        }
        if (!Double.isNaN(p.volts) && !Double.isNaN(p.amps)) {
            return p.volts * p.amps / Theme.CHARGE_W_PER_KW;
        }
        return Double.NaN;
    }

    /** True when at least one sample carries a live car-reported battery SoC %. */
    static boolean hasRecordedSoc(List<ChargeMath.Pt> pts) {
        for (ChargeMath.Pt p : pts) {
            if (!Double.isNaN(p.soc)) {
                return true;
            }
        }
        return false;
    }

    /** Most recent recorded battery SoC % in {@code pts}, or NaN when none. */
    static double latestSoc(List<ChargeMath.Pt> pts) {
        for (int i = pts.size() - 1; i >= 0; i--) {
            if (!Double.isNaN(pts.get(i).soc)) {
                return pts.get(i).soc;
            }
        }
        return Double.NaN;
    }

    /** Most recent recorded charge target limit % in {@code pts}, or NaN when none. */
    static double latestTargetSoc(List<ChargeMath.Pt> pts) {
        for (int i = pts.size() - 1; i >= 0; i--) {
            if (!Double.isNaN(pts.get(i).targetSoc)) {
                return pts.get(i).targetSoc;
            }
        }
        return Double.NaN;
    }

    /** Estimated battery percentage added from car-measured kWh and pack capacity (falls back to default pack capacity). */
    static double chargedPct(double carKwh, double capacityKwh) {
        if (Double.isNaN(carKwh) || carKwh <= 0) {
            return Double.NaN;
        }
        double cap = !Double.isNaN(capacityKwh) && capacityKwh > 0 ? capacityKwh : Theme.CHARGE_CAP_START_KWH;
        return Math.min(Theme.CHARGE_PERCENT, carKwh / cap * Theme.CHARGE_PERCENT);
    }

    /**
     * Battery percentage curve across {@code width} columns. Priority:
     * (1) real car-reported {@code p.soc} samples (0.1 % resolution while charging),
     * (2) energy-weighted curve between typed {@code startPct} and {@code endPct},
     * (3) cumulative kWh estimate against {@code capacityKwh}.
     */
    static double[] chargedPercentCurve(List<ChargeMath.Pt> pts, long spanMs, int width, double startPct, double endPct, double capacityKwh) {
        int n = Math.max(0, width);
        if (n > 0 && hasRecordedSoc(pts)) {
            double[] out = new double[n];
            for (int c = 0; c < n; c++) {
                out[c] = Double.NaN;
            }
            for (ChargeMath.Pt p : pts) {
                if (Double.isNaN(p.soc)) {
                    continue;
                }
                int c = x(p.t, spanMs, n);
                out[c] = p.soc;
            }
            return out;
        }
        if (!Double.isNaN(startPct) && !Double.isNaN(endPct)) {
            return percentCurve(pts, spanMs, width, startPct, endPct);
        }
        double[] out = new double[n];
        for (int c = 0; c < n; c++) {
            out[c] = Double.NaN;
        }
        if (n == 0 || pts.isEmpty()) {
            return out;
        }
        double cap = !Double.isNaN(capacityKwh) && capacityKwh > 0 ? capacityKwh : Theme.CHARGE_CAP_START_KWH;
        double base = Double.isNaN(startPct) ? 0 : startPct;
        double[] cumKwh = new double[pts.size()];
        double totalKwh = 0;
        for (int i = 1; i < pts.size(); i++) {
            ChargeMath.Pt a = pts.get(i - 1);
            ChargeMath.Pt b = pts.get(i);
            long dt = b.t - a.t;
            if (dt > 0 && dt <= Theme.CHARGE_STEP_MS) {
                double ka = powerOf(a);
                double kb = powerOf(b);
                if (!Double.isNaN(ka) && !Double.isNaN(kb)) {
                    totalKwh += Math.max(0, (ka + kb) / 2.0) * (dt / Theme.CHARGE_MS_PER_HOUR);
                }
            }
            cumKwh[i] = totalKwh;
        }
        if (n == 1 || spanMs <= 0) {
            out[0] = Math.min(Theme.CHARGE_PERCENT, base + totalKwh / cap * Theme.CHARGE_PERCENT);
            return out;
        }
        int idx = 0;
        int last = pts.size() - 1;
        for (int c = 0; c < n; c++) {
            long t = offsetAt(c, n, spanMs);
            while (idx < last && pts.get(idx + 1).t < t) {
                idx++;
            }
            double kwhAt;
            if (t <= pts.get(0).t) {
                kwhAt = 0;
            } else if (t >= pts.get(last).t) {
                kwhAt = totalKwh;
            } else {
                long t0 = pts.get(idx).t;
                long t1 = pts.get(idx + 1).t;
                double frac = t1 > t0 ? (double) (t - t0) / (t1 - t0) : 0;
                kwhAt = cumKwh[idx] + (cumKwh[idx + 1] - cumKwh[idx]) * frac;
            }
            out[c] = Math.min(Theme.CHARGE_PERCENT, base + kwhAt / cap * Theme.CHARGE_PERCENT);
        }
        return out;
    }

    /** The series of one axis: kW, volts or amps. NaN when the sample has none. */
    static double value(ChargeMath.Pt p, int axis) {
        return axis == POWER ? p.kw : axis == VOLTS ? p.volts : p.amps;
    }

    /** The largest value of a series; 0 when there is none. */
    static double top(List<ChargeMath.Pt> pts, int axis) {
        double most = 0;
        for (ChargeMath.Pt p : pts) {
            double v = value(p, axis);
            if (!Double.isNaN(v)) {
                most = Math.max(most, v);
            }
        }
        return most;
    }

    /** The first sample with the highest power, or -1 when there is none or the highest is 0 (CP42). */
    static int peakIndex(List<ChargeMath.Pt> pts) {
        int best = -1;
        double most = 0;
        for (int i = 0; i < pts.size(); i++) {
            double v = pts.get(i).kw;
            if (!Double.isNaN(v) && v > most) {
                most = v;
                best = i;
            }
        }
        return best;
    }

    /** The axis top for a largest value: the next of 1, 2, 5 and 10 times a power of ten, at least; nothing or zero gives 1, so a flat line sits at 0. */
    static double axisMax(double max) {
        if (Double.isNaN(max) || max <= 0) {
            return 1;
        }
        double base = Math.pow(Theme.CHARGE_TEN, Math.floor(Math.log10(max)));
        double mantissa = max / base;
        int[] nice = {1, 2, 5};
        for (int n : nice) {
            if (mantissa <= n + Theme.CHARGE_NICE_SLACK) {
                return n * base;
            }
        }
        return Theme.CHARGE_TEN * base;
    }

    /** How many gridlines the left axis has for a top: 4 for a top that is 2 times a power of ten (steps of 5, 0.5), else 5 (steps of 2, 1, 0.2), so every step divides it exactly. */
    static int divisions(double top) {
        double base = Math.pow(Theme.CHARGE_TEN, Math.floor(Math.log10(top)));
        return Math.abs(top / base - 2) < Theme.CHARGE_NICE_SLACK * Theme.CHARGE_MILLI ? 4 : 5;
    }

    /** An axis label: rounded to thousandths and written without a trailing ".0". */
    static String label(double v) {
        String s = String.valueOf(Math.round(v * Theme.CHARGE_MILLI) / Theme.CHARGE_MILLI);
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
    }

    /** The pixel column of an offset: the span runs over the width, a zero span is the left edge. */
    static int x(long offsetMs, long spanMs, int width) {
        if (spanMs <= 0 || width <= 1) {
            return 0;
        }
        long col = offsetMs * (width - 1) / spanMs;
        return (int) Math.max(0, Math.min(width - 1, col));
    }

    /** Minimum and maximum of a series for each of {@code width} columns: {mins, maxs}, NaN where a column holds no sample. */
    static double[][] columns(List<ChargeMath.Pt> pts, int axis, long spanMs, int width) {
        double[][] out = new double[2][Math.max(0, width)];
        for (int c = 0; c < width; c++) {
            out[0][c] = Double.NaN;
            out[1][c] = Double.NaN;
        }
        for (ChargeMath.Pt p : pts) {
            double v = value(p, axis);
            if (Double.isNaN(v) || width <= 0) {
                continue;
            }
            int c = x(p.t, spanMs, width);
            out[0][c] = Double.isNaN(out[0][c]) ? v : Math.min(out[0][c], v);
            out[1][c] = Double.isNaN(out[1][c]) ? v : Math.max(out[1][c], v);
        }
        return out;
    }

    /** The stretches with no readings: {from, to} offsets of two neighbouring samples more than the energy's step apart (the same gap the energy bounds, 7.1). */
    static long[][] gaps(List<ChargeMath.Pt> pts) {
        List<long[]> found = new ArrayList<>();
        for (int i = 1; i < pts.size(); i++) {
            long from = pts.get(i - 1).t;
            long to = pts.get(i).t;
            if (to - from > Theme.CHARGE_STEP_MS) {
                found.add(new long[] {from, to});
            }
        }
        return found.toArray(new long[0][]);
    }

    /** The offset of the last sample: the span of a session that has no end yet. */
    static long spanOf(List<ChargeMath.Pt> pts) {
        long last = 0;
        for (ChargeMath.Pt p : pts) {
            last = Math.max(last, p.t);
        }
        return last;
    }

    /**
     * The distance in ms between the minute grid's lines (CP24b, attack 48): the smallest of the Theme's steps (1, 2, 5, 10, 15, 30, 60, 120 minutes) that
     * gives at most {@link Theme#CHARGE_GRID_LABELS_MAX} steps across the span and keeps at least {@link Theme#CHARGE_GRID_LABEL_GAP_DP} dp between two
     * labels in a plot {@code widthDp} wide; when none does (a day or more), the largest.
     */
    static long minuteStep(long spanMs, double widthDp) {
        long step = 0;
        for (int minutes : Theme.CHARGE_MINUTE_STEPS) {
            step = minutes * Theme.CHARGE_MINUTE_MS;
            boolean few = spanMs / step <= Theme.CHARGE_GRID_LABELS_MAX;
            boolean room = spanMs <= 0 || widthDp * step / spanMs >= Theme.CHARGE_GRID_LABEL_GAP_DP;
            if (few && room) {
                return step;
            }
        }
        return step;
    }

    /** A minute label: the minutes into the charge, with " min" on the last one the grid reaches (the drawn "0 1 2 ... 7 min"). */
    static String minuteLabel(long atMs, long stepMs, long spanMs) {
        return atMs / Theme.CHARGE_MINUTE_MS + (atMs + stepMs > spanMs ? " min" : "");
    }

    /** The column a touch at {@code touchX} (pixels from the plot's left) stands on, inside the panel. */
    static int column(int touchX, int width, int columns) {
        if (width <= 0 || columns <= 0) {
            return 0;
        }
        long col = (long) touchX * columns / width;
        return (int) Math.max(0, Math.min(columns - 1, col));
    }

    /** The offset a column stands for. */
    static long offsetAt(int column, int columns, long spanMs) {
        return columns <= 1 ? 0 : spanMs * column / (columns - 1);
    }

    /** The sample nearest an offset, or -1 when there is none or the nearest is more than a step away (inside a gap: "no readings"). */
    static int nearest(List<ChargeMath.Pt> pts, long offsetMs) {
        int best = -1;
        long away = 0;
        for (int i = 0; i < pts.size(); i++) {
            long d = Math.abs(pts.get(i).t - offsetMs);
            if (best < 0 || d < away) {
                away = d;
                best = i;
            }
        }
        return best >= 0 && away <= Theme.CHARGE_STEP_MS ? best : -1;
    }
}
