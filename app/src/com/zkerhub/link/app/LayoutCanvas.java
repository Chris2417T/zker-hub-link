package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * The Layout page's canvas (DECISIONS S129a to S129d, L8): the visible area and a margin of the HUD ({@link LayoutView}), drawn to scale and as wide as the page,
 * with the area's edge line, corner brackets and readouts and the shaded margin outside it. It is
 * drawn by {@link HudView#paint} on a scaled canvas, so it shows exactly what the HUD draws, plus the car's own items faintly under
 * the sign and, on request, the other two modes' items as dashed ghosts. Touch the sign to drag it, or touch near a side of the visible area to drag that side: the touch goes to
 * {@link LayoutModel}, which stores at once so the real HUD follows. No handle is drawn; the zone of a side shows only while that
 * side is dragged, and the sign gets an outline while it is. A touch that takes nothing is left to the page, which scrolls.
 */
final class LayoutCanvas extends View {
    /** What the page does with a drag. */
    interface Listener {
        void begin();

        void moved();

        void lift(LayoutModel.Entry entry);
    }

    private final LayoutModel model;
    private final Listener listener;
    private final Context context;
    private final HudView hud;
    private final Paint zone = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dashed = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outside = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ghost = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint visible = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** What the canvas shows (left, top, width, height in HUD pixels) and the area it was fitted for: refitted only when no side is being dragged (L8). */
    private float[] view;
    private int[] fitted;
    /** The item the position control moves (a Part: the sign, an arrow or band, the power bar) and whether its matched partner arrow is outlined too. */
    private LayoutModel.Part chosen = LayoutModel.Part.NONE;
    private boolean partner;
    private final SignState sample = new SignState(Theme.HUD_PREVIEW_TEXT, 0, 0, false, false);

    LayoutCanvas(Context context, LayoutModel model, Listener listener) {
        super(context);
        this.context = context;
        this.model = model;
        this.listener = listener;
        hud = new HudView(context);
        hud.guideReadouts(false);
        hud.show(sample);
        hud.letter(HudShift.shared().letter());
        zone.setColor(Theme.accent);
        zone.setStyle(Paint.Style.FILL);
        zone.setAlpha(Math.round(Theme.LAYOUT_ZONE_ALPHA * Theme.ALPHA_MAX));
        ring.setColor(Theme.accent);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(Theme.HUD_OUTLINE_PX);
        dashed.setColor(Theme.accent);
        dashed.setStyle(Paint.Style.STROKE);
        dashed.setStrokeWidth(Theme.HUD_OUTLINE_PX);
        edge.setColor(Theme.hudGuide);
        edge.setStyle(Paint.Style.STROKE);
        edge.setTypeface(Typeface.DEFAULT_BOLD);
        outside.setColor(Theme.hudOutside);
        outside.setStyle(Paint.Style.FILL);
        outside.setAlpha(Math.round(Theme.LAYOUT_OUTSIDE_ALPHA * Theme.ALPHA_MAX));
        visible.setColor(Theme.hudVisible);
        visible.setStyle(Paint.Style.STROKE);
        ghost.setStyle(Paint.Style.STROKE);
        ghost.setStrokeWidth(Theme.LAYOUT_GHOST_STROKE_PX);
        ghost.setTextAlign(Paint.Align.CENTER);
        ghost.setTypeface(Typeface.DEFAULT_BOLD);
    }

    /** What the canvas shows now: the area plus its margin; refitted when the area changed and no side is being dragged, so it holds still under the finger (L8). */
    private void refit() {
        int[] area = model.area();
        if (view != null && (model.dragging() != LayoutModel.Part.NONE || java.util.Arrays.equals(fitted, area))) {
            return;
        }
        view = LayoutView.rect(area);
        fitted = area.clone();
        model.view(view);
        rescale();
    }

    /** The touch zone and the label size follow the view's scale. */
    private void rescale() {
        if (getWidth() > 0 && view != null) {
            model.touch(LayoutModel.zoneHud(Ui.dp(context, Theme.LAYOUT_SIDE_TOUCH_DP), getWidth(), view[2]),
                    LayoutModel.zoneHud(Ui.dp(context, Theme.LAYOUT_SIDE_TOUCH_IN_DP), getWidth(), view[2]));
            hud.labelText(HudBoxes.labelPx(getWidth(), view[2], context.getResources().getDisplayMetrics().density, context.getResources().getConfiguration().fontScale));
        }
    }

    /** The item the position control moves gets the accent outline; its matched partner arrow a dashed one (fine-position F2). */
    void choose(LayoutModel.Part part, boolean matched) {
        if (chosen != part || partner != matched) {
            chosen = part;
            partner = matched;
            invalidate();
        }
    }

    /** A rectangle outline in dashes of Theme.POS_DASH_PX, drawn as short lines (the canvas keeps the car boxes' path effect to the car boxes). */
    private void dashedRect(Canvas c, float l, float t, float r, float b) {
        dashedRect(c, l, t, r, b, Theme.POS_DASH_PX, Theme.POS_DASH_PX, dashed);
    }

    private void dashedRect(Canvas c, float l, float t, float r, float b, float dash, float gap, Paint p) {
        dashes(c, l, t, r, t, dash, gap, p);
        dashes(c, r, t, r, b, dash, gap, p);
        dashes(c, r, b, l, b, dash, gap, p);
        dashes(c, l, b, l, t, dash, gap, p);
    }

    private void dashes(Canvas c, float x0, float y0, float x1, float y1, float dash, float gap, Paint p) {
        float len = (float) Math.hypot(x1 - x0, y1 - y0);
        for (float at = 0; at < len; at += dash + gap) {
            float end = Math.min(len, at + dash);
            c.drawLine(x0 + (x1 - x0) * at / len, y0 + (y1 - y0) * at / len, x0 + (x1 - x0) * end / len, y0 + (y1 - y0) * end / len, p);
        }
    }

    /** The outline of the chosen item while no drag shows one. */
    private void drawChosen(Canvas c, int[] box, int[][] arrows, int[] power) {
        float o = Theme.HUD_OUTLINE_PX;
        if (chosen == LayoutModel.Part.SIGN) {
            c.drawCircle(box[0] + box[2] / 2f, box[1] + box[2] / 2f, HudLayout.diameter(model.size(), model.area()) / 2 + o, ring);
        } else if (chosen == LayoutModel.Part.ARROW_LEFT || chosen == LayoutModel.Part.ARROW_RIGHT) {
            boolean left = chosen == LayoutModel.Part.ARROW_LEFT;
            int[] b = arrows[left ? 0 : 1];
            c.drawRect(b[0] - o, b[1] - o, b[0] + b[2] + o, b[1] + b[3] + o, ring);
            if (partner) {
                int[] q = arrows[left ? 1 : 0];
                dashedRect(c, q[0] - o, q[1] - o, q[0] + q[2] + o, q[1] + q[3] + o);
            }
        } else if (chosen == LayoutModel.Part.BAND_LEFT || chosen == LayoutModel.Part.BAND_RIGHT) {
            int[] b = model.bandRect(chosen == LayoutModel.Part.BAND_LEFT ? 0 : 1);
            if (b != null) {
                c.drawRect(b[0] - o, b[1] - o, b[2] + o, b[3] + o, ring);
            }
        } else if (chosen == LayoutModel.Part.POWER) {
            c.drawRect(power[0] - o, power[1] - o, power[0] + power[2] + o, power[1] + power[3] + o, ring);
        } else if (chosen == LayoutModel.Part.SPRINT) {
            outlineSprint(c);
        }
    }

    /** The accent outline round the sprint meter's sample, where it is. */
    private void outlineSprint(Canvas c) {
        int[] b = model.sprint();
        float o = Theme.HUD_OUTLINE_PX;
        if (b != null) {
            c.drawRect(b[0] - o, b[1] - o, b[0] + b[2] + o, b[1] + b[3] + o, ring);
        }
    }

    /** The canvas fills the width it is given, at the view's fixed proportions (S129c, L8). */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(w, LayoutView.height(w));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        refit();
        rescale();
    }

    /** The drive read a new gear: the gear box's letter changes and only that box is redrawn (L1). */
    void shift(String letter) {
        if (hud.letter(letter)) {
            refit();
            int[] r = HudBoxes.dirty(HudBoxes.shiftBox(model.mode()), LayoutView.scale(getWidth(), view), view[0], view[1]);
            invalidate(r[0], r[1], r[2], r[3]);
        }
    }

    void stop() {
        if (model.dragging() != LayoutModel.Part.NONE) {
            listener.lift(model.up());
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        refit();
        float scale = LayoutView.scale(getWidth(), view);
        int[] area = model.area();
        int[] box = model.shown();
        hud.setArea(area, HudPlaces.insets(model.read()), false);
        hud.signShown(model.signOn());
        hud.carLayer(model.mode());
        hud.cruiseCircles(model.cruise());
        hud.layoutBox(box[0], box[1], box[2], HudLayout.diameter(model.size(), area));
        // The turn-signal arrows are drawn lit, with no poll, so they can be seen and dragged
        int[][] arrows = model.arrows();
        hud.signalFrozen(true);
        hud.arrows(model.signalsOn(), arrows[0], arrows[1]);
        hud.looks(SignalSpec.of(model.read(), model.mode()));
        hud.signals(true, true);
        // The power bar is drawn with the Theme's demo shares, so it can be seen and dragged
        int[] power = model.power();
        PowerBar.Look powerLook = PowerBar.look(model.read(), model.mode());
        hud.power(model.powerOn(), powerLook, power, Theme.POWER_PREVIEW_ACCEL_PCT / (double) Theme.PERCENT,
                powerLook.regenLen / (double) Theme.PERCENT, false);
        // The sprint meter is drawn as a frozen sample (a Running clock), so it can be seen and dragged; only while its switch is on
        int[] sprint = model.sprint();
        hud.sprint(sprint != null, sprint, SprintHud.sample());
        c.save();
        c.scale(scale, scale);
        c.translate(-view[0], -view[1]);
        hud.paint(c);
        drawOutside(c, area, scale);
        drawGhosts(c, area);
        drawVisible(c, scale);
        drawEdge(c, area, scale);
        drawTouch(c, area, box, arrows, power);
        c.restore();
    }

    /** The part of the view outside the visible area, shaded and named once (L8). */
    private void drawOutside(Canvas c, int[] area, float scale) {
        float vl = view[0];
        float vt = view[1];
        float vr = view[0] + view[2];
        float vb = view[1] + view[3];
        float al = area[0];
        float at = area[1];
        float ar = area[0] + area[2];
        float ab = area[1] + area[3];
        c.drawRect(vl, vt, al, vb, outside);
        c.drawRect(ar, vt, vr, vb, outside);
        c.drawRect(al, vt, ar, at, outside);
        c.drawRect(al, ab, ar, vb, outside);
        float k = context.getResources().getDisplayMetrics().density / scale;
        edge.setStyle(Paint.Style.FILL);
        edge.setTextSize(Theme.LAYOUT_EDGE_LABEL_DP * k);
        edge.setTextAlign(Paint.Align.CENTER);
        edge.setAlpha(Math.round(Theme.LAYOUT_OUTSIDE_ALPHA * Theme.ALPHA_MAX));
        float base = ab + Theme.HUD_GUIDE_LABEL_GAP_PX / 2f - edge.ascent();
        if (base + edge.descent() <= vb) {
            c.drawText(Theme.LAYOUT_OUTSIDE_TEXT, (vl + vr) / 2, base, edge);
        }
        edge.setAlpha(Theme.ALPHA_MAX);
    }

    /** The fixed "HUD visible area" (L10): the measured default area, dashed and named, so it stays visible when the yellow area border is moved. */
    private void drawVisible(Canvas c, float scale) {
        float k = context.getResources().getDisplayMetrics().density / scale;
        int[] v = LayoutView.visible();
        visible.setStrokeWidth(Theme.LAYOUT_EDGE_LINE_DP * k);
        dashedRect(c, v[0], v[1], v[0] + v[2], v[1] + v[3], Theme.LAYOUT_DASH_PX, Theme.LAYOUT_DASH_GAP_PX, visible);
        visible.setStyle(Paint.Style.FILL);
        visible.setTextSize(Theme.LAYOUT_EDGE_LABEL_DP * k);
        visible.setTextAlign(Paint.Align.CENTER);
        c.drawText(Theme.LAYOUT_VISIBLE_TEXT, v[0] + v[2] / 2f, v[1] + v[3] - Theme.HUD_GUIDE_LABEL_GAP_PX - visible.descent(), visible);
        visible.setStyle(Paint.Style.STROKE);
    }

    /** The visible area's edge line, its corner brackets and the four corner readouts, as the probe grid writes them (L8). */
    private void drawEdge(Canvas c, int[] area, float scale) {
        float k = context.getResources().getDisplayMetrics().density / scale;
        float l = area[0];
        float t = area[1];
        float r = area[0] + area[2];
        float b = area[1] + area[3];
        edge.setStyle(Paint.Style.STROKE);
        if (SettingsCodec.hudAreaFull(model.read())) {
            edge.setStrokeWidth(Theme.LAYOUT_EDGE_LINE_DP * k);
            c.drawRect(l, t, r, b, edge);
        }
        float len = Theme.LAYOUT_EDGE_CORNER_DP * k;
        edge.setStrokeWidth(Theme.LAYOUT_EDGE_BRACKET_DP * k);
        float[][] corners = {{l, t, 1, 1}, {r, t, -1, 1}, {l, b, 1, -1}, {r, b, -1, -1}};
        for (float[] q : corners) {
            c.drawLine(q[0], q[1], q[0] + q[2] * len, q[1], edge);
            c.drawLine(q[0], q[1], q[0], q[1] + q[3] * len, edge);
        }
        edge.setStyle(Paint.Style.FILL);
        edge.setTextSize(Theme.LAYOUT_EDGE_LABEL_DP * k);
        edge.setAlpha(Theme.ALPHA_MAX);
        String[] text = LayoutView.cornerLabels(area);
        float gap = Theme.HUD_GUIDE_LABEL_GAP_PX;
        for (int i = 0; i < 4; i++) {
            boolean left = i % 2 == 0;
            edge.setTextAlign(left ? Paint.Align.LEFT : Paint.Align.RIGHT);
            float x = left ? l + len + gap : r - len - gap;
            float y = i < 2 ? t + gap - edge.ascent() : b - gap - edge.descent();
            c.drawText(text[i], x, y, edge);
        }
    }

    /** The other two modes' items as dashed ghosts in their own colours, tagged S, D or N; they take no touch (L8). */
    private void drawGhosts(Canvas c, int[] area) {
        for (LayoutModel.Ghost g : model.ghostItems()) {
            ghost.setColor(Theme.LAYOUT_GHOST_COLOURS[g.mode.ordinal()]);
            ghost.setAlpha(Math.round(Theme.LAYOUT_GHOST_ALPHA * Theme.ALPHA_MAX));
            float cx = g.box[0] + g.box[2] / 2f;
            float cy = g.box[1] + g.box[3] / 2f;
            if (g.kind == LayoutModel.GHOST_SIGN) {
                float r = HudLayout.diameter(model.size(), area) / 2f;
                // dashes around the circle, each one a straight line between its two ends (no arc call is allowed outside the meter)
                float step = (Theme.LAYOUT_GHOST_DASH_PX + Theme.LAYOUT_GHOST_GAP_PX) / r;
                float sweep = Theme.LAYOUT_GHOST_DASH_PX / r;
                for (float a = 0; a < Theme.LAYOUT_FULL_TURN; a += step) {
                    c.drawLine(cx + r * (float) Math.cos(a), cy + r * (float) Math.sin(a), cx + r * (float) Math.cos(a + sweep), cy + r * (float) Math.sin(a + sweep), ghost);
                }
            } else {
                dashedRect(c, g.box[0], g.box[1], g.box[0] + g.box[2], g.box[1] + g.box[3], Theme.LAYOUT_GHOST_DASH_PX, Theme.LAYOUT_GHOST_GAP_PX, ghost);
            }
            if (g.kind != LayoutModel.GHOST_ARROW) {
                ghost.setStyle(Paint.Style.FILL);
                float tag = Math.min(g.box[2], g.box[3]) * Theme.LAYOUT_GHOST_TAG_SHARE;
                ghost.setTextSize(tag);
                c.drawText(Theme.LAYOUT_GHOST_TAGS[g.mode.ordinal()], cx, cy - (ghost.ascent() + ghost.descent()) / 2f, ghost);
                ghost.setStyle(Paint.Style.STROKE);
            }
        }
    }

    /** Only while a part is dragged: the faint zone of a side, or the outline of the sign or of an arrow. */
    private void drawTouch(Canvas c, int[] area, int[] box, int[][] arrows, int[] power) {
        LayoutModel.Part p = model.dragging();
        if (p == LayoutModel.Part.NONE) {
            drawChosen(c, box, arrows, power);
        }
        float z = LayoutModel.zoneHud(Ui.dp(context, Theme.LAYOUT_SIDE_TOUCH_DP), getWidth(), view[2]);
        float zi = LayoutModel.zoneHud(Ui.dp(context, Theme.LAYOUT_SIDE_TOUCH_IN_DP), getWidth(), view[2]);
        if (p == LayoutModel.Part.SIGN) {
            c.drawCircle(box[0] + box[2] / 2f, box[1] + box[2] / 2f, HudLayout.diameter(model.size(), area) / 2 + Theme.HUD_OUTLINE_PX, ring);
        } else if (p == LayoutModel.Part.ARROW_LEFT || p == LayoutModel.Part.ARROW_RIGHT) {
            int[] b = arrows[p == LayoutModel.Part.ARROW_LEFT ? 0 : 1];
            float o = Theme.HUD_OUTLINE_PX;
            c.drawRect(b[0] - o, b[1] - o, b[0] + b[2] + o, b[1] + b[3] + o, ring);
        } else if (p == LayoutModel.Part.POWER) {
            float o = Theme.HUD_OUTLINE_PX;
            c.drawRect(power[0] - o, power[1] - o, power[0] + power[2] + o, power[1] + power[3] + o, ring);
        } else if (p == LayoutModel.Part.SPRINT) {
            outlineSprint(c);
        } else if (p == LayoutModel.Part.LEFT) {
            c.drawRect(area[0] - z, view[1], area[0] + zi, view[1] + view[3], zone);
        } else if (p == LayoutModel.Part.RIGHT) {
            c.drawRect(area[0] + area[2] - zi, view[1], area[0] + area[2] + z, view[1] + view[3], zone);
        } else if (p == LayoutModel.Part.TOP) {
            c.drawRect(view[0], area[1] - z, view[0] + view[2], area[1] + zi, zone);
        } else if (p == LayoutModel.Part.BOTTOM) {
            c.drawRect(view[0], area[1] + area[3] - zi, view[0] + view[2], area[1] + area[3] + z, zone);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        refit();
        float[] at = LayoutView.toHud(e.getX(), e.getY(), getWidth(), view);
        float x = at[0];
        float y = at[1];
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (!model.down(x, y)) {
                return false;
            }
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            listener.begin();
            invalidate();
            return true;
        }
        if (model.dragging() == LayoutModel.Part.NONE) {
            return false;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            model.move(x, y);
            listener.moved();
            invalidate();
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            listener.lift(model.up());
            invalidate();
        }
        return true;
    }
}
