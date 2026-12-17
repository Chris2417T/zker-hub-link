package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import java.util.ArrayList;
import java.util.List;

/**
 * The charging plot (charge-tracker E4, designer-02 section 10): any combination of Power (kW), Voltage (V), Current (A) and Battery (%) plotted
 * simultaneously against time, each in its own theme colour and independent Y scale, with hours across, gaps shaded, and a colour-coded scale legend
 * across the top. A touch or drag puts a crosshair and hands its readout to the page; nothing is allocated while drawing, and the columns are built
 * again only when the data or the size changes.
 */
final class ChargePlotView extends View {
    /** Where the page shows the readout of the crosshair. */
    interface Readout {
        void show(String text);
    }

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gradFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path areaPath = new Path();
    private final LinearGradient[] areaShaders = new LinearGradient[ChargePlot.SERIES_COUNT];
    private final float density;
    private final float textPx;
    private final DashPathEffect targetDots;
    private float builtTop = -1;
    private float builtBottom = -1;
    private boolean builtNight;
    private final Readout readout;
    private List<ChargeMath.Pt> pts = new ArrayList<>();
    private long span;
    private int seriesMask = ChargePlot.MASK_DEFAULT;
    private double startPct = Double.NaN;
    private double endPct = Double.NaN;
    private double capacityKwh = Double.NaN;
    private double targetSoc = Double.NaN;
    private boolean recordedSoc;
    private long[][] gaps = new long[0][];
    private final double[][][] columns = new double[3][2][0];
    private final double[] tops = new double[] {1, 1, 1};
    private double[] pctCurve = new double[0];
    private int builtWidth = -1;
    private int cross = -1;
    private boolean tips;
    private float tipPulse;
    private final double[] tipValues = new double[ChargePlot.SERIES_COUNT];
    private final ChargeTouch touch;
    private final ChargePeak peak = new ChargePeak();
    private boolean peakChip = true;
    private double peakKw = Double.NaN;
    private String peakText = "";
    private int peakAt = -1;
    private boolean peakBuilt;
    private int peakW = -1;
    private int peakH = -1;

    ChargePlotView(Context context, Readout readout) {
        super(context);
        this.readout = readout;
        density = context.getResources().getDisplayMetrics().density;
        stroke.setStyle(Paint.Style.STROKE);
        fill.setStyle(Paint.Style.FILL);
        gradFill.setStyle(Paint.Style.FILL);
        textPx = Theme.CHARGE_PLOT_TEXT_SP * density;
        text.setTextSize(textPx);
        touch = new ChargeTouch(ViewConfiguration.get(context).getScaledTouchSlop());
        targetDots = new DashPathEffect(new float[] {Theme.CHARGE_LINE_DP * density, Theme.CHARGE_TICK_DP * density}, 0);
    }

    /** Theme colour for each chart series: Power (accent), Voltage (amber), Current (green), Battery % (purple). */
    static int seriesColor(int series) {
        if (series == ChargePlot.POWER) {
            return Theme.accent;
        }
        if (series == ChargePlot.VOLTS) {
            return Theme.amber;
        }
        if (series == ChargePlot.AMPS) {
            return Theme.osmGreen;
        }
        return Theme.chargePct;
    }

    private static String seriesUnit(int series) {
        if (series == ChargePlot.POWER) {
            return "kW";
        }
        if (series == ChargePlot.VOLTS) {
            return "V";
        }
        if (series == ChargePlot.AMPS) {
            return "A";
        }
        return "%";
    }

    /** New data: the samples, the length of the session, the active series bitmask and the typed percentages (NaN when none). */
    void set(List<ChargeMath.Pt> points, long spanMs, int maskNow, double start, double end) {
        set(points, spanMs, maskNow, start, end, Double.NaN);
    }

    /** New data including pack capacity in kWh for estimating cumulative battery % charged when Start/End % are not typed. */
    void set(List<ChargeMath.Pt> points, long spanMs, int maskNow, double start, double end, double capacity) {
        pts = points;
        span = Math.max(spanMs, ChargePlot.spanOf(points));
        seriesMask = maskNow;
        startPct = start;
        endPct = end;
        capacityKwh = capacity;
        recordedSoc = ChargePlot.hasRecordedSoc(points);
        targetSoc = ChargePlot.latestTargetSoc(points);
        gaps = ChargePlot.gaps(points);
        for (int s = 0; s < 3; s++) {
            tops[s] = ChargePlot.axisMax(ChargePlot.top(points, s));
        }
        builtWidth = -1;
        peakBuilt = false;
        invalidate();
    }

    /** The peak mark (CP42): whether the Peak chip is on, and the peak power the page shows (the figure of its Peak power tile; 0 or NaN draws no mark). */
    void setPeak(boolean chipOn, double kw) {
        if (chipOn == peakChip && Double.compare(kw, peakKw) == 0) {
            return;
        }
        peakChip = chipOn;
        peakKw = kw;
        peakBuilt = false;
        invalidate();
    }

    /**
     * The live tips (CP9): a dot at the right edge of each shown curve at the value the page shows now (the glided one), with a ring that pulses with
     * {@code pulse} (0 to 1 over the breath). {@code values} are power, voltage, current and battery percentage; NaN draws none. The curves themselves are
     * drawn from the stored readings and are not touched (CP3).
     */
    void setTips(boolean on, float pulse, double[] values) {
        tips = on;
        tipPulse = pulse;
        for (int s = 0; s < ChargePlot.SERIES_COUNT; s++) {
            tipValues[s] = values[s];
        }
        invalidate();
    }

    private void drawTips(Canvas c, float r, float t, float b) {
        for (int s = 0; s < ChargePlot.SERIES_COUNT; s++) {
            if (!ChargePlot.hasSeries(seriesMask, s) || Double.isNaN(tipValues[s])) {
                continue;
            }
            double top = s == ChargePlot.PERCENT ? Theme.CHARGE_PERCENT : tops[s];
            float y = yOf(tipValues[s], top, t, b);
            int col = seriesColor(s);
            if (tipPulse > 0) {
                float ease = 1 - (1 - tipPulse) * (1 - tipPulse) * (1 - tipPulse);
                fill.setColor((col & Theme.CHARGE_RGB_MASK) | (Math.round(Theme.CHARGE_TIP_ALPHA * (1 - tipPulse)) << Theme.CHARGE_ALPHA_SHIFT));
                c.drawCircle(r, y, (Theme.CHARGE_DOT_DP + Theme.CHARGE_TIP_PULSE_DP * ease) * density, fill);
            }
            fill.setColor(col);
            c.drawCircle(r, y, Theme.CHARGE_DOT_DP * density, fill);
        }
    }

    private boolean typed() {
        return !Double.isNaN(startPct) || !Double.isNaN(endPct);
    }

    private boolean showRightAxis() {
        return (typed() || ChargePlot.hasSeries(seriesMask, ChargePlot.PERCENT)) && ChargePlot.primarySeries(seriesMask) >= 0;
    }

    private float left() {
        return Theme.CHARGE_AXIS_W_DP * density;
    }

    private float right() {
        return getWidth() - (showRightAxis() ? Theme.CHARGE_AXIS_W_DP : Theme.CHARGE_PLOT_PAD_DP) * density;
    }

    private float topEdge() {
        return Theme.CHARGE_PLOT_TOP_DP * density;
    }

    private float bottomEdge() {
        return getHeight() - Theme.CHARGE_PLOT_BOTTOM_DP * density;
    }

    private float xOf(long offset) {
        return left() + (right() - left()) * (span <= 0 ? 0 : (float) offset / span);
    }

    private static float yOf(double value, double seriesTop, float t, float b) {
        return b - (float) ((b - t) * Math.max(0, Math.min(value, seriesTop)) / seriesTop);
    }

    private void build() {
        int width = Math.max(1, Math.round(right() - left()));
        if (width != builtWidth) {
            builtWidth = width;
            for (int s = 0; s < 3; s++) {
                columns[s] = ChargePlot.columns(pts, s, span, width);
            }
            pctCurve = ChargePlot.chargedPercentCurve(pts, span, width, startPct, endPct, capacityKwh);
        }
        float t = topEdge();
        float b = bottomEdge();
        if (!peakBuilt || peakW != getWidth() || peakH != getHeight() || t != builtTop || b != builtBottom) {
            buildPeak(t, b);
        }
        if (t != builtTop || b != builtBottom || builtNight != Theme.night || areaShaders[0] == null) {
            builtTop = t;
            builtBottom = b;
            builtNight = Theme.night;
            for (int s = 0; s < ChargePlot.SERIES_COUNT; s++) {
                int col = seriesColor(s);
                areaShaders[s] = new LinearGradient(0, t, 0, b, Theme.chargeFillTop(col), Theme.chargeFillBot(col), Shader.TileMode.CLAMP);
            }
        }
    }

    /** The peak's text and place, worked out when the data or the size changes (CP42); no mark when there is no peak or no sample. */
    private void buildPeak(float t, float b) {
        peakBuilt = true;
        peakW = getWidth();
        peakH = getHeight();
        peakAt = ChargePlot.peakIndex(pts);
        if (peakAt < 0 || Double.isNaN(peakKw) || peakKw <= 0) {
            peakAt = -1;
            peakText = "";
            return;
        }
        peakText = "Peak " + ChargeFace.fix1(peakKw) + " kW";
        float l = left();
        float x = l + ChargePlot.x(pts.get(peakAt).t, span, builtWidth);
        float y = yOf(pts.get(peakAt).kw, tops[ChargePlot.POWER], t, b);
        float pad = Theme.CHARGE_TICK_DP * density;
        peak.place(x, y, text.measureText(peakText), -text.ascent(), text.descent(), pad, Theme.CHARGE_DOT_DP * density, l, t, right(), b);
    }

    @Override
    protected void onDraw(Canvas c) {
        build();
        float l = left();
        float r = right();
        float t = topEdge();
        float b = bottomEdge();
        stroke.setStrokeWidth(Theme.CHARGE_GRID_DP * density);
        stroke.setColor(Theme.line);
        for (long[] gap : gaps) {
            fill.setColor(Theme.raised);
            c.drawRect(xOf(gap[0]), t, xOf(gap[1]), b, fill);
        }
        int primary = ChargePlot.primarySeries(seriesMask);
        double leftTop = primary >= 0 ? tops[primary] : Theme.CHARGE_PERCENT;
        int lines = ChargePlot.divisions(leftTop);
        int activeCount = ChargePlot.seriesCount(seriesMask);
        boolean showRight = showRightAxis();
        for (int i = 0; i <= lines; i++) {
            float y = b - (b - t) * i / lines;
            c.drawLine(l, y, r, y, stroke);
            if (primary >= 0) {
                text.setColor(activeCount > 1 ? seriesColor(primary) : Theme.pageMuted);
                text.setTextAlign(Paint.Align.RIGHT);
                c.drawText(ChargePlot.label(leftTop * i / lines), l - Theme.CHARGE_TICK_DP * density, y + textPx / 2, text);
            } else if (ChargePlot.hasSeries(seriesMask, ChargePlot.PERCENT)) {
                text.setColor(Theme.chargePct);
                text.setTextAlign(Paint.Align.RIGHT);
                c.drawText(ChargePlot.label(Theme.CHARGE_PERCENT * i / lines) + " %", l - Theme.CHARGE_TICK_DP * density, y + textPx / 2, text);
            }
            if (showRight) {
                text.setColor(ChargePlot.hasSeries(seriesMask, ChargePlot.PERCENT) ? Theme.chargePct : Theme.pageMuted);
                text.setTextAlign(Paint.Align.LEFT);
                c.drawText(ChargePlot.label(Theme.CHARGE_PERCENT * i / lines) + " %", r + Theme.CHARGE_TICK_DP * density, y + textPx / 2, text);
            }
        }
        // Colour-coded legend along the top edge with ample headroom above the top gridline
        text.setTextAlign(Paint.Align.LEFT);
        float lx = l;
        float ly = t - Theme.SPACE_S_DP * density;
        for (int s = 0; s < ChargePlot.SERIES_COUNT; s++) {
            if (!ChargePlot.hasSeries(seriesMask, s)) {
                continue;
            }
            String tag = activeCount > 1
                    ? seriesUnit(s) + " (0-" + ChargePlot.label(s == ChargePlot.PERCENT ? Theme.CHARGE_PERCENT : tops[s]) + ")"
                    : seriesUnit(s);
            text.setColor(seriesColor(s));
            c.drawText(tag, lx, ly, text);
            lx += text.measureText(tag) + Theme.CHARGE_PLOT_PAD_DP * density;
        }
        text.setColor(Theme.pageMuted);
        long step = ChargePlot.minuteStep(span, (r - l) / density);
        text.setTextAlign(Paint.Align.CENTER);
        stroke.setColor(Theme.line);
        for (long at = 0; at <= span; at += step) {
            float x = xOf(at);
            c.drawLine(x, t, x, b, stroke);
            c.drawText(ChargePlot.minuteLabel(at, step, span), x, b + (Theme.CHARGE_PLOT_BOTTOM_DP - Theme.CHARGE_TICK_DP) * density, text);
        }
        if (seriesMask == 0) {
            text.setColor(Theme.pageMuted);
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText("Tap a button above to show a curve", (l + r) / 2, (t + b) / 2, text);
            return;
        }
        boolean pctOn = ChargePlot.hasSeries(seriesMask, ChargePlot.PERCENT);
        if (pts.isEmpty() && !(pctOn && typed())) {
            text.setColor(Theme.pageMuted);
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText("No readings yet", (l + r) / 2, (t + b) / 2, text);
            return;
        }
        stroke.setStrokeWidth(Theme.CHARGE_LINE_DP * density);
        // Two columns are joined when the samples between them are no more than a step apart: the energy's own gap (7.1)
        float join = span <= 0 ? 1 : Math.max(1, (float) Theme.CHARGE_STEP_MS * builtWidth / span + 1);
        for (int s = 0; s < 3; s++) {
            if (!ChargePlot.hasSeries(seriesMask, s)) {
                continue;
            }
            double[][] cols = columns[s];
            double sTop = tops[s];
            // Shaded vertical gradient under each active curve segment
            areaPath.reset();
            boolean inSeg = false;
            float segLastX = -1;
            for (int i = 0; i < cols[0].length; i++) {
                if (Double.isNaN(cols[1][i])) {
                    continue;
                }
                float x = l + i;
                float mid = (yOf(cols[0][i], sTop, t, b) + yOf(cols[1][i], sTop, t, b)) / 2f;
                if (!inSeg) {
                    areaPath.moveTo(x, b);
                    areaPath.lineTo(x, mid);
                    inSeg = true;
                } else if (x - segLastX > join) {
                    areaPath.lineTo(segLastX, b);
                    areaPath.close();
                    areaPath.moveTo(x, b);
                    areaPath.lineTo(x, mid);
                } else {
                    areaPath.lineTo(x, mid);
                }
                segLastX = x;
            }
            if (inSeg) {
                areaPath.lineTo(segLastX, b);
                areaPath.close();
                gradFill.setShader(areaShaders[s]);
                c.drawPath(areaPath, gradFill);
            }
            stroke.setColor(seriesColor(s));
            float lastX = -1;
            float lastY = 0;
            for (int i = 0; i < cols[0].length; i++) {
                if (Double.isNaN(cols[1][i])) {
                    continue;
                }
                float x = l + i;
                float low = yOf(cols[0][i], sTop, t, b);
                float high = yOf(cols[1][i], sTop, t, b);
                c.drawLine(x, low, x, high, stroke);
                float mid = (low + high) / 2;
                if (lastX >= 0 && x - lastX <= join) {
                    c.drawLine(lastX, lastY, x, mid, stroke);
                }
                lastX = x;
                lastY = mid;
            }
        }
        if (pctOn && pctCurve.length > 1) {
            if (!Double.isNaN(targetSoc)) {
                float ty = yOf(targetSoc, Theme.CHARGE_PERCENT, t, b);
                stroke.setStrokeWidth(Theme.CHARGE_LINE_DP * density);
                stroke.setStrokeCap(Paint.Cap.ROUND);
                stroke.setPathEffect(targetDots);
                stroke.setColor(Theme.chargePct);
                c.drawLine(l, ty, r, ty, stroke);
                stroke.setPathEffect(null);
                stroke.setStrokeCap(Paint.Cap.BUTT);
                text.setColor(Theme.chargePct);
                text.setTextAlign(Paint.Align.RIGHT);
                c.drawText("Target " + ChargeText.pct(targetSoc), r - Theme.CHARGE_TICK_DP * density, ty - Theme.CHARGE_TICK_DP * density, text);
            }
            areaPath.reset();
            boolean inPct = false;
            float pctLastX = -1;
            for (int i = 0; i < pctCurve.length; i++) {
                if (Double.isNaN(pctCurve[i])) {
                    continue;
                }
                float x = l + i;
                float y = yOf(pctCurve[i], Theme.CHARGE_PERCENT, t, b);
                if (!inPct) {
                    areaPath.moveTo(x, b);
                    areaPath.lineTo(x, y);
                    inPct = true;
                } else {
                    areaPath.lineTo(x, y);
                }
                pctLastX = x;
            }
            if (inPct) {
                areaPath.lineTo(pctLastX, b);
                areaPath.close();
                gradFill.setShader(areaShaders[ChargePlot.PERCENT]);
                c.drawPath(areaPath, gradFill);
            }
            stroke.setStrokeWidth(Theme.CHARGE_LINE_DP * density);
            stroke.setColor(Theme.chargePct);
            float prevX = -1;
            float prevY = 0;
            for (int i = 0; i < pctCurve.length; i++) {
                if (Double.isNaN(pctCurve[i])) {
                    continue;
                }
                float x = l + i;
                float y = yOf(pctCurve[i], Theme.CHARGE_PERCENT, t, b);
                if (prevX >= 0) {
                    c.drawLine(prevX, prevY, x, y, stroke);
                }
                prevX = x;
                prevY = y;
            }
        }
        if (peakChip && peakAt >= 0 && ChargePlot.hasSeries(seriesMask, ChargePlot.POWER)) {
            fill.setColor(seriesColor(ChargePlot.POWER));
            c.drawCircle(peak.dotX, peak.dotY, Theme.CHARGE_DOT_DP * density, fill);
            fill.setColor((Theme.surface & Theme.CHARGE_RGB_MASK) | (Theme.CHARGE_PEAK_PLATE_ALPHA << Theme.CHARGE_ALPHA_SHIFT));
            c.drawRect(peak.plateL, peak.plateT, peak.plateR, peak.plateB, fill);
            text.setColor(seriesColor(ChargePlot.POWER));
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(peakText, peak.textX, peak.baseY, text);
        }
        if (tips) {
            drawTips(c, r, t, b);
        }
        if (cross >= 0) {
            stroke.setStrokeWidth(Theme.CHARGE_GRID_DP * density);
            stroke.setColor(Theme.pageInk);
            c.drawLine(l + cross, t, l + cross, b, stroke);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            touch.down(e.getX() - left());
        } else if (action == MotionEvent.ACTION_MOVE) {
            touch.move(e.getX() - left());
        } else if (action == MotionEvent.ACTION_UP) {
            if (touch.up()) {
                cross = -1;
                readout.show("");
                invalidate();
            }
            return true;
        } else if (action == MotionEvent.ACTION_CANCEL) {
            touch.cancel();
            return true;
        } else {
            return false;
        }
        if (!touch.visible()) {
            return true;
        }
        int width = Math.max(1, Math.round(right() - left()));
        cross = ChargePlot.column(Math.round(touch.x()), width, width);
        long offset = ChargePlot.offsetAt(cross, width, span);
        int at = ChargePlot.nearest(pts, offset);
        ChargeMath.Pt hit = at < 0 ? null : pts.get(at);
        String line = ChargeText.sampleLine(offset, hit);
        if (hit != null && !Double.isNaN(hit.soc)) {
            line += " · " + ChargeText.pct(hit.soc);
        } else if (cross >= 0 && cross < pctCurve.length && !Double.isNaN(pctCurve[cross])) {
            boolean exact = recordedSoc || (!Double.isNaN(startPct) && !Double.isNaN(endPct));
            line += " · " + (!recordedSoc && Double.isNaN(startPct) ? "+" : "") + ChargeText.pct(pctCurve[cross]) + (exact ? "" : " est");
        }
        readout.show(line);
        invalidate();
        return true;
    }
}
