package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * The sprint panel drawn (designer-02 sections 2, 3 and 5): the limit sign, the head line, the Rim sweep meter, the Segment clock, the split rows, the close button and the
 * resize marks, each in the box {@link SprintLayout} gave it, with the words and numbers {@link SprintContent} says. Lines, arcs and flat colours only. It draws again only
 * when the overlay asks, never from a loop of its own. A touch goes to the overlay's gesture whole: the finger's own point in this view for what it hits, and its raw screen point for how far it moved.
 */
final class SprintView extends View {
    private final SprintOverlay overlay;
    private final float density;
    private final Paint paint = new Paint();
    private final RectF rect = new RectF();
    private final Path path = new Path();
    /** The panel's box inside this window: left, top, width, height. */
    private int[] panel = new int[4];
    private final SprintTouch touch;

    SprintView(Context context, SprintOverlay overlay) {
        super(context);
        this.overlay = overlay;
        this.touch = new SprintTouch(overlay);
        this.density = context.getResources().getDisplayMetrics().density;
        paint.setAntiAlias(true);
    }

    /** Where the panel is inside the window (the window is grown for a resize). */
    void panel(int[] box) {
        panel = box.clone();
        invalidate();
    }

    /** Day or night changed: the colours are read at the next draw. */
    void restyle() {
        invalidate();
    }

    // ---- touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float ox = e.getRawX() - e.getX();
        float oy = e.getRawY() - e.getY();
        int i = e.findPointerIndex(touch.pointer());
        float lx = i >= 0 ? e.getX(i) : e.getX();
        float ly = i >= 0 ? e.getY(i) : e.getY();
        touch.motion(e.getActionMasked(), e.getPointerId(e.getActionIndex()), e.getPointerId(0), lx + ox, ly + oy, lx, ly);
        return true;
    }

    // ---- drawing

    private int px(double dp) {
        return Math.round((float) (dp * density));
    }

    private double toDp(int pixels) {
        return pixels / (double) density;
    }

    private int ink(int colour, int pct) {
        return (colour & Theme.POWER_ALPHA_KEEP) | (Math.round(Theme.ALPHA_MAX * pct / (float) Theme.PERCENT) << Theme.POWER_ALPHA_SHIFT);
    }

    @Override
    protected void onDraw(Canvas c) {
        SprintLayout l = overlay.layout();
        SprintContent s = overlay.content();
        c.save();
        c.translate(panel[0], panel[1]);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ink(Theme.surface, Theme.SPRINT_BG_DEFAULT_PCT));
        if (l.pod) {
            c.drawCircle(l.w / 2f, l.h / 2f, Math.min(l.w, l.h) / 2f, paint);
        } else {
            float cr = l.capsuleRadiusPx();
            rect.set(0, 0, l.w, l.h);
            c.drawRoundRect(rect, cr, cr, paint);
        }
        for (SprintPlan.Item it : SprintPlan.of(l, s.standing, !s.rows.isEmpty())) {
            switch (it.kind) {
                case SprintPlan.SIGN: sign(c, l, s); break;
                case SprintPlan.HEAD: head(c, l, s); break;
                case SprintPlan.AGAIN: button(c, it.box, "Again"); break;
                case SprintPlan.SET_UP: button(c, it.box, "Set up"); break;
                case SprintPlan.METER: meter(c, l, s); break;
                case SprintPlan.CLOCK: clock(c, l, s); break;
                case SprintPlan.SPLITS: splits(c, l, s); break;
                case SprintPlan.APP: app(c, it.box, l.pod); break;
                case SprintPlan.CLOSE: close(c, it.box, l.pod); break;
                default: break;
            }
        }
        handles(c, l);
        c.restore();
    }

    private void text(Canvas c, String t, float cx, float baseline, double sizeDp, int colour, Paint.Align align, boolean bold) {
        text(c, t, cx, baseline, sizeDp, colour, align, bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    private void text(Canvas c, String t, float cx, float baseline, double sizeDp, int colour, Paint.Align align, Typeface face) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colour);
        paint.setTextSize(px(sizeDp));
        paint.setTypeface(face);
        paint.setTextAlign(align);
        c.drawText(t, cx, baseline, paint);
    }

    /** The baseline that centres a text of {@code sizeDp} on {@code cy}. */
    private float centre(float cy, double sizeDp) {
        paint.setTextSize(px(sizeDp));
        return cy - (paint.ascent() + paint.descent()) / 2;
    }

    private void sign(Canvas c, SprintLayout l, SprintContent s) {
        int[] b = l.sign;
        float r = Math.min(b[2], b[3]) / 2f;
        float cx = b[0] + b[2] / 2f;
        float cy = b[1] + b[3] / 2f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Theme.signFace);
        c.drawCircle(cx, cy, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        float ring = r * Theme.SPRINT_RING_PCT / (float) Theme.PERCENT;
        paint.setStrokeWidth(ring);
        paint.setColor(Theme.signRed);
        c.drawCircle(cx, cy, r - ring / 2, paint);
        String t = s.limit.isEmpty() ? "--" : s.limit;
        double size = SprintWidth.fit(t, toDp(b[3]) * Theme.SPRINT_CAP_PCT / (double) Theme.PERCENT, toDp(b[2]) * Theme.SPRINT_CAP_PCT / (double) Theme.PERCENT);
        text(c, t, cx, centre(cy, size), size, Theme.signInk, Paint.Align.CENTER, true);
    }

    private void head(Canvas c, SprintLayout l, SprintContent s) {
        int[] b = l.head;
        double size = Math.max(Theme.SPRINT_TEXT_MIN_DP, Math.min(toDp(b[3]) * Theme.SPRINT_SUB_PCT * 2 / (double) Theme.PERCENT, Theme.SPRINT_SUB_MAX_DP));
        String top = s.simulated ? s.measure + " · Simulated" : s.measure;
        String low = s.word.isEmpty() ? s.dev : s.dev.isEmpty() ? s.word : s.word + " · " + s.dev;
        double box = toDp(b[2]);
        double a = SprintWidth.fit(top, size, box);
        text(c, top, b[0], centre(b[1] + b[3] * Theme.SPRINT_HEAD_TOP_PCT / (float) Theme.PERCENT, a), a, s.simulated ? Theme.amber : Theme.pageMuted, Paint.Align.LEFT, false);
        if (!low.isEmpty()) {
            double q = SprintWidth.fit(low, size, box);
            text(c, low, b[0], centre(b[1] + b[3] * Theme.SPRINT_HEAD_LOW_PCT / (float) Theme.PERCENT, q), q, s.state == SprintRun.STOPPED || s.word.startsWith("Speed lost") ? Theme.amber : Theme.pageInk, Paint.Align.LEFT, true);
        }
    }

    private void meter(Canvas c, SprintLayout l, SprintContent s) {
        int[] b = l.meter;
        double w = toDp(b[2]);
        double h = toDp(b[3]);
        int look = SprintLayout.meterFor(overlay.look(), w, h);
        Typeface digits = SprintFont.face();
        if (look == SprintLayout.SWEEP || look == SprintLayout.SWEEP_COMPACT) {
            sweep(c, b, look == SprintLayout.SWEEP_COMPACT, s, digits);
            return;
        }
        double size = SprintLayout.speedPx(look, w, h);
        float cx = b[0] + b[2] / 2f;
        float cy = b[1] + b[3] / 2f;
        if (look == SprintLayout.RIM) {
            float r = px(Math.min(w / 2, h / Theme.SPRINT_RIM_ASPECT) - 1);
            float th = Math.max(px(Theme.SPRINT_RIM_THICK_MIN_DP), Theme.SPRINT_RIM_THICK_PCT / (float) Theme.PERCENT * r);
            // the arc leaves the bottom open: its lowest points are at the start angle, so the circle is moved down to centre the arc in the box
            cy += r * (1 - (float) Math.sin(Math.toRadians(Theme.SPRINT_ARC_START_DEG))) / 2;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(th);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(ink(Theme.pageInk, Theme.SPRINT_TRACK_PCT));
            arc(c, cx, cy, r - th / 2, Theme.SPRINT_ARC_SWEEP_DEG);
            if (s.fill > 0) {
                paint.setColor(Theme.accent);
                arc(c, cx, cy, r - th / 2, (float) (Theme.SPRINT_ARC_SWEEP_DEG * s.fill));
            }
        }
        if (digits != null) {
            text(c, s.speed, cx, SprintFigure.digitBase(cy, size, density), size, Theme.pageInk, Paint.Align.CENTER, digits);
        } else {
            text(c, s.speed, cx, centre(cy, size), size, Theme.pageInk, Paint.Align.CENTER, true);
        }
        if (h >= Theme.SPRINT_UNIT_MIN_BOX_DP && look != SprintLayout.NEEDLE) {
            double unit = Math.max(Theme.SPRINT_TEXT_MIN_DP, Math.min(h * Theme.SPRINT_UNIT_PCT / (double) Theme.PERCENT, Theme.SPRINT_UNIT_MAX_DP));
            text(c, s.unit, cx, centre(cy + px(size * Theme.SPRINT_CAP_PCT / (double) Theme.PERCENT / 2 + unit), unit), unit, Theme.pageMuted, Paint.Align.CENTER, false);
        }
    }

    /** The sweep meter (SP29 A): {@link SprintSweep}'s plan for this box, replayed. The figure and the range ends are digits (the bundled face when loaded), the unit is system text. */
    private void sweep(Canvas c, int[] b, boolean compact, final SprintContent s, final Typeface digits) {
        int[] pal = new int[SprintSweep.COLOURS];
        pal[SprintSweep.INK] = Theme.pageInk;
        pal[SprintSweep.MUTED] = Theme.pageMuted;
        pal[SprintSweep.TRACK] = ink(Theme.pageInk, Theme.SPRINT_TRACK_PCT);
        pal[SprintSweep.FILL] = Theme.accent;
        pal[SprintSweep.ZONE] = Theme.amber;
        pal[SprintSweep.OK] = Theme.stateOk;
        pal[SprintSweep.PANEL] = Theme.surface;
        pal[SprintSweep.TINT] = ink(Theme.amber, Theme.SPRINT_SWEEP_TINT_PCT);
        c.save();
        c.translate(b[0], b[1]);
        SweepDraw.replay(c, SprintSweep.plan(compact, b[2], b[3], density, pal, SprintSweep.of(s)), paint, path, new SweepDraw.Text() {
            @Override
            public void draw(Canvas canvas, PowerMeter.Op o) {
                sweepText(canvas, o, digits, s.unit.equals(o.text));
            }
        });
        c.restore();
    }

    /** A plan text: its {@code y} is the centre of its digits; a digit text is drawn in the bundled face or, without it, the system bold; the unit is plain system text. */
    private void sweepText(Canvas c, PowerMeter.Op o, Typeface digits, boolean unit) {
        double size = o.a / density;
        if (unit) {
            text(c, o.text, o.x, centre(o.y, size), size, o.colour, Paint.Align.CENTER, false);
        } else if (digits != null) {
            text(c, o.text, o.x, SprintFigure.digitBase(o.y, size, density), size, o.colour, Paint.Align.CENTER, digits);
        } else {
            text(c, o.text, o.x, centre(o.y, size), size, o.colour, Paint.Align.CENTER, true);
        }
    }

    /** An arc of the rim from the start angle, drawn as a path of short straight steps (no arc call: only the power meter draws arcs). */
    private void arc(Canvas c, float cx, float cy, float r, float sweep) {
        int steps = Math.max(1, (int) Math.ceil(sweep / Theme.SPRINT_ARC_STEP_DEG));
        path.reset();
        for (int i = 0; i <= steps; i++) {
            double a = Math.toRadians(Theme.SPRINT_ARC_START_DEG + sweep * i / steps);
            float x = cx + r * (float) Math.cos(a);
            float y = cy + r * (float) Math.sin(a);
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        c.drawPath(path, paint);
    }

    private void clock(Canvas c, SprintLayout l, SprintContent s) {
        int[] b = l.clock;
        double w = toDp(b[2]);
        double h = toDp(b[3]);
        String template = SprintLayout.template(s.clock);
        int look = SprintLayout.timerFor(SprintLayout.PLAIN, w, h, template);
        double size = SprintLayout.mainPx(look, w, h, template);
        double sub = SprintLayout.subPx(h);
        float cx = b[0] + b[2] / 2f;
        double areaH = h - sub * Theme.SPRINT_SUB_LEAD_PCT / (double) Theme.PERCENT;
        float cy = b[1] + px(areaH) / 2f;
        int colour = s.state == SprintRun.DONE ? Theme.stateOk : Theme.pageInk;
        if (look == SprintLayout.SEGMENTS) {
            segments(c, s.clock, cx, cy, px(size * Theme.SPRINT_SEG_PCT / (double) Theme.PERCENT), colour);
        } else {
            figure(c, s.clock, cx, cy, size, colour);
        }
        String subText = l.pod && s.sub.isEmpty() ? s.word : s.sub;
        if (!subText.isEmpty()) {
            double q = SprintWidth.fit(subText, sub, w);
            text(c, subText, cx, centre(b[1] + b[3] - px(sub) / 2f, q), q, Theme.pageMuted, Paint.Align.CENTER, false);
        }
    }

    /**
     * The clock: the whole part at {@code size}, the point and tenths smaller, in ink at 78 % (muted ink at 78 % is 3.5:1 on the panel, P7), on one baseline, the whole centred on {@code cx} by the
     * width table. In the bundled face (SP29 B3) or, when it could not be loaded, the system bold.
     */
    private void figure(Canvas c, String t, float cx, float cy, double size, int colour) {
        Typeface digits = SprintFont.face();
        Typeface face = digits != null ? digits : Typeface.DEFAULT_BOLD;
        float base = digits != null ? SprintFigure.digitBase(cy, size, density) : centre(cy, size);
        for (SprintFigure.Part part : SprintFigure.plan(t, cx, base, size, density)) {
            text(c, part.text, part.x, part.baseline, part.sizeDp, part.alphaPct == Theme.PERCENT ? colour : ink(Theme.pageInk, part.alphaPct), Paint.Align.LEFT, face);
        }
    }

    /** The digits as seven-segment strokes: {@code hh} is the height of one digit; the width of the whole text is the layout's own rule. */
    private void segments(Canvas c, String t, float cx, float cy, int hh, int colour) {
        double total = 0;
        for (int i = 0; i < t.length(); i++) {
            total += t.charAt(i) == Theme.SPRINT_DOT ? Theme.SPRINT_SEG_DOT_PM : Theme.SPRINT_SEG_DIGIT_PM;
        }
        total = (total - Theme.SPRINT_SEG_TRIM_PM) / Theme.SPRINT_PM * hh;
        float x = (float) (cx - total / 2);
        float stroke = hh * Theme.SPRINT_BUTTON_PCT / (float) Theme.PERCENT;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(colour);
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            if (ch == Theme.SPRINT_DOT) {
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(x + stroke / 2, cy + hh / 2f - stroke / 2, stroke / 2, paint);
                paint.setStyle(Paint.Style.STROKE);
                x += hh * Theme.SPRINT_SEG_DOT_PM / (float) Theme.SPRINT_PM;
                continue;
            }
            float dw = hh * (Theme.SPRINT_SEG_DIGIT_PM - Theme.SPRINT_SEG_TRIM_PM) / (float) Theme.SPRINT_PM;
            int digit = Theme.SPRINT_SEG_DIGITS.indexOf(ch);
            int mask = digit >= 0 && digit < Theme.SPRINT_SEG_MASKS.length ? Theme.SPRINT_SEG_MASKS[digit] : 0;
            float x0 = x + stroke / 2;
            float x1 = x + dw - stroke / 2;
            float y0 = cy - hh / 2f + stroke / 2;
            float y2 = cy + hh / 2f - stroke / 2;
            float y1 = (y0 + y2) / 2;
            float[][] seg = {{x0, y0, x1, y0}, {x1, y0, x1, y1}, {x1, y1, x1, y2}, {x0, y2, x1, y2}, {x0, y1, x0, y2}, {x0, y0, x0, y1}, {x0, y1, x1, y1}};
            for (int k = 0; k < seg.length; k++) {
                if ((mask >> k & 1) != 0) {
                    c.drawLine(seg[k][0], seg[k][1], seg[k][2], seg[k][3], paint);
                }
            }
            x += hh * Theme.SPRINT_SEG_DIGIT_PM / (float) Theme.SPRINT_PM;
        }
    }

    private void splits(Canvas c, SprintLayout l, SprintContent s) {
        if (l.splits == null || s.rows.isEmpty() || l.shown <= 0) {
            return;
        }
        int[] b = l.splits;
        int n = Math.min(l.shown, s.rows.size());
        int first = s.firstShown(n);
        double boxH = toDp(b[3]);
        double px = SprintLayout.rowPx(boxH, n, false);
        double rowH = SprintLayout.rowHeight(boxH, n);
        for (int i = 0; i < n; i++) {
            SprintContent.Row row = s.rows.get(first + i);
            float top = b[1] + px(i * (rowH + Theme.SPRINT_ROW_GAP_DP));
            float mid = top + px(rowH) / 2f;
            SprintLayout.Row t = SprintLayout.rowText(toDp(b[2]), px, String.valueOf(s.rows.get(s.rows.size() - 1).speed), String.valueOf(row.speed), s.unit, false, row.time,
                    "", "");
            if (t == null) {
                continue;
            }
            text(c, t.label, b[0] + this.px(Theme.SPRINT_ROW_PAD_DP), centre(mid, t.px), t.px, Theme.pageMuted, Paint.Align.LEFT, false);
            text(c, t.value, b[0] + b[2] - this.px(Theme.SPRINT_ROW_PAD_DP), centre(mid, t.px), t.px, row.end ? Theme.stateOk : Theme.pageInk, Paint.Align.RIGHT, true);
        }
    }

    private void button(Canvas c, int[] b, String label) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Theme.raised);
        rect.set(b[0], b[1], b[0] + b[2], b[1] + b[3]);
        c.drawRoundRect(rect, px(Theme.SPRINT_CORNER_DP), px(Theme.SPRINT_CORNER_DP), paint);
        text(c, label, b[0] + b[2] / 2f, centre(b[1] + b[3] / 2f, Theme.SPRINT_BUTTON_TEXT_DP), Theme.SPRINT_BUTTON_TEXT_DP, Theme.pageInk, Paint.Align.CENTER, true);
    }

    private void close(Canvas c, int[] b, boolean round) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Theme.raised);
        float cx = b[0] + b[2] / 2f;
        float cy = b[1] + b[3] / 2f;
        if (round) {
            c.drawCircle(cx, cy, Math.min(b[2], b[3]) / 2f, paint);
        } else {
            rect.set(b[0], b[1], b[0] + b[2], b[1] + b[3]);
            c.drawRoundRect(rect, px(Theme.SPRINT_CORNER_DP), px(Theme.SPRINT_CORNER_DP), paint);
        }
        float k = px(Theme.SPRINT_CROSS_DP) / 2f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(px(Theme.SPRINT_STROKE_DP));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(Theme.pageInk);
        c.drawLine(cx - k, cy - k, cx + k, cy + k, paint);
        c.drawLine(cx - k, cy + k, cx + k, cy - k, paint);
    }

    /** The Back button: a left arrow, in the same raised box (or circle in Pod) as Close, returning to whichever screen armed the sprint. */
    private void app(Canvas c, int[] b, boolean round) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Theme.raised);
        float cx = b[0] + b[2] / 2f;
        float cy = b[1] + b[3] / 2f;
        if (round) {
            c.drawCircle(cx, cy, Math.min(b[2], b[3]) / 2f, paint);
        } else {
            rect.set(b[0], b[1], b[0] + b[2], b[1] + b[3]);
            c.drawRoundRect(rect, px(Theme.SPRINT_CORNER_DP), px(Theme.SPRINT_CORNER_DP), paint);
        }
        float k = px(Theme.SPRINT_CROSS_DP) / 2f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(px(Theme.SPRINT_STROKE_DP));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(Theme.pageInk);
        path.reset();
        path.moveTo(cx + k, cy);
        path.lineTo(cx - k, cy);
        path.moveTo(cx, cy - k);
        path.lineTo(cx - k, cy);
        path.lineTo(cx, cy + k);
        c.drawPath(path, paint);
    }

    /** The L-shaped marks of the resize handles, inside the margin of each bottom corner. */
    private void handles(Canvas c, SprintLayout l) {
        float arm = px(Theme.SPRINT_HANDLE_DP);
        float inset = l.margin / 2f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(px(Theme.SPRINT_STROKE_DP));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(ink(Theme.pageInk, Theme.SPRINT_TRACK_PCT * 2));
        float by = l.h - inset;
        if (l.gripLeft != null) {
            float lx = l.gripLeft[0] + inset;
            c.drawLine(lx, by - arm, lx, by, paint);
            c.drawLine(lx, by, lx + arm, by, paint);
        }
        if (l.gripRight != null) {
            float rx = l.w - inset;
            c.drawLine(rx, by - arm, rx, by, paint);
            c.drawLine(rx, by, rx - arm, by, paint);
        }
    }
}
