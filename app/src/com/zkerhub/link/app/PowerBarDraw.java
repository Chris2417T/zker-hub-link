package com.zkerhub.link.app;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import java.util.List;

/**
 * Draws the power bar (power-bar D3): the track, then the two bands from the centre, solid or in cells, with round or square corners. The one
 * drawing of the centre-screen window, the HUD and the previews, so they look alike; the sizes and shares come from {@link PowerBar}, the
 * colours from {@link Theme}. Remembers the last bar it was given and says whether it changed, so a view invalidates only on a change: a
 * stepped segmented bar only when a lit count changes, any other when a share does (power-bar D6a, D10). Also builds the glide a view drives.
 *
 * <p>With the analog meter on ({@link #meter}) it draws {@link PowerMeter}'s plan instead, built when {@link #set} sees a change; {@link #draw}
 * only replays that plan (power-meters M8c).</p>
 */
final class PowerBarDraw {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private PowerBar.Look look;
    private boolean vertical;
    private double accel;
    private double regen;
    private float width;
    private float height;
    private boolean meter;
    private boolean night;
    private double peak;
    /**
     * Stand out on the map (power-bar D26a): whether every part gets its glow and the colours that need it an outline, the outline's width in pixels and the density the glow's dp are made
     * into pixels with; only the centre-screen view says so, the HUD never does. {@code glowPass} is true while the bar's glow is being drawn: the same walk of the bar, drawing each part's glow.
     */
    private boolean stand;
    private float outlinePx;
    private float density;
    /** The glow's strength in percent of D26a's alphas, and the outline choice (power-bar D26c). */
    private int glowPct;
    private int outlineMode;
    private boolean glowPass;
    /** This place's Visibility (power-bar D14a) the next {@link #set} draws with, and the copy of the look made for it (kept while the same look comes again). */
    private int pendingVis;
    private int pendingOp = Theme.ITEM_OPACITY_DEFAULT;
    private int pendingLookId;
    private PowerBar.Look liftedFrom;
    private PowerBar.Look liftedTo;
    private boolean pendingStand;
    private float pendingOutline;
    private float pendingDensity;
    private int pendingGlow;
    private int pendingOutlineMode;
    private boolean pendingMeter;
    private boolean pendingNight;
    private double pendingPeak;
    /** The growth glow's strength the next {@link #set} draws (0 to 1), from the glide; 0 for a view with none. */
    private double rise;
    private double pendingRise;
    private List<PowerMeter.Op> plan;
    /** The power edge look (hud-edge-glow B2): the visible area and the box with the car's boxes to keep off, null for a bar or a meter; what the next set takes. */
    private final PowerEdgeDraw edgeDraw = new PowerEdgeDraw();
    private int[] edgeArea;
    private int[] edgeBox;
    private int[] pendingEdgeArea;
    private int[] pendingEdgeBox;

    PowerBarDraw() {
        paint.setStyle(Paint.Style.FILL);
    }

    /** The glide of a view's drawn shares (a solid, thin or smooth bar's), with its display-frame loop (Anim.Frames, which calls {@code onFrame}) and the real clock. */
    static PowerGlide glide(Runnable onFrame) {
        final Anim.Frames frames = new Anim.Frames(onFrame);
        return new PowerGlide(new Anim.Clock() {
            @Override
            public long now() {
                return Anim.now();
            }
        }, new PowerGlide.Loop() {
            @Override
            public void start() {
                frames.start();
            }

            @Override
            public void stop() {
                frames.stop();
            }
        });
    }

    /** Says what the next {@link #set} draws: the meter or the bar, by the night tokens or the day ones, with this peak share (0 for none). */
    void meter(boolean on, boolean nightTokens, double peakShare) {
        pendingMeter = on;
        pendingNight = nightTokens;
        pendingPeak = on ? peakShare : 0;
    }

    /**
     * Says this place's Visibility, Opacity and Look id for the next {@link #set}: the HUD's own or the screen's own, never the other's (power-bar D14a, D28a, D30).
     * The Opacity is applied to every colour at the paint, once, after the Visibility's lift; no layer is made.
     */
    void place(int visPct, int opacityPct, int lookId) {
        pendingVis = visPct;
        pendingOp = opacityPct;
        pendingLookId = lookId;
    }

    /** The colour as drawn in this place: its alpha times the place's Opacity (power-bar D28a). */
    private void ink(int colour) {
        paint.setColor(fade(colour, look.op));
    }

    /** {@code colour} with its alpha times {@code opacityPct} percent; a full Opacity gives the colour itself. */
    static int fade(int colour, int opacityPct) {
        if (opacityPct >= Theme.PERCENT) {
            return colour;
        }
        int a = Math.round(((colour >>> Theme.POWER_ALPHA_SHIFT) & Theme.ALPHA_MAX) * opacityPct / (float) Theme.PERCENT);
        return (colour & Theme.POWER_ALPHA_KEEP) | (a << Theme.POWER_ALPHA_SHIFT);
    }

    /** Says whether the next {@link #set} draws the glow under every part and the outline where a colour needs it, at this density; the HUD says nothing and gets none. */
    void stand(boolean on, float density, int glow, int outlineMode) {
        pendingStand = on;
        pendingOutline = on ? Theme.POWER_STAND_OUTLINE_DP * density : 0;
        pendingDensity = on ? density : 0;
        pendingGlow = on ? glow : 0;
        pendingOutlineMode = on ? outlineMode : 0;
    }

    /** Says how strong the growth glow is in the next {@link #set} (the glide's {@code rise()}); a bar and an edge look have none. */
    void rise(double strength) {
        pendingRise = strength;
    }

    /** Says what the next {@link #set} draws along the edge: the visible area and the edge box ({@link PowerEdge#box}), or nulls for a bar or a meter. */
    void edge(int[] area, int[] box) {
        pendingEdgeArea = area == null ? null : area.clone();
        pendingEdgeBox = box == null ? null : box.clone();
    }

    /**
     * Takes the look, the bar's direction (each place has its own, power-bar D9), its size and the two shares; true when anything differs from the
     * last call, so the view must draw again.
     */
    boolean set(PowerBar.Look next, boolean up, float w, float h, double a, double r) {
        next = lifted(next);
        boolean modeChanged = meter != pendingMeter || night != pendingNight || peak != pendingPeak || (pendingMeter && rise != pendingRise) || stand != pendingStand || outlinePx != pendingOutline || density != pendingDensity || glowPct != pendingGlow || outlineMode != pendingOutlineMode;
        meter = pendingMeter;
        stand = pendingStand;
        outlinePx = pendingOutline;
        density = pendingDensity;
        glowPct = pendingGlow;
        outlineMode = pendingOutlineMode;
        rise = pendingRise;
        night = pendingNight;
        peak = pendingPeak;
        // A meter shows its value in every Style, so only a stepped bar compares by lit count
        boolean edgeChanged = !java.util.Arrays.equals(edgeArea, pendingEdgeArea) || !java.util.Arrays.equals(edgeBox, pendingEdgeBox);
        edgeArea = pendingEdgeArea;
        edgeBox = pendingEdgeBox;
        boolean stepped = !meter && (edgeBox != null ? next.hudLook == PowerBar.LOOK_EDGE_LED && next.fill == PowerBar.STEP : PowerBar.cells(next.style, up ? w : h) && next.fill == PowerBar.STEP);
        if (stepped && look != null && !PowerBar.sameDrawn(next, edgeBox != null, PowerBar.litCells(next), accel, regen, a, r)) {
            // a lit count or a drawn colour moved: compare the raw shares, which differ
            stepped = false;
        }
        boolean changed = look == null || modeChanged || edgeChanged || up != vertical || w != width || h != height || !PowerBar.sameShares(stepped, PowerBar.litCells(next), accel, regen, a, r) || !same(look, next);
        if (look != null && (look.accelColour != next.accelColour || look.regenColour != next.regenColour || look.levelColour != next.levelColour || look.fullColour != next.fullColour || look.fullRegen != next.fullRegen)) {
            PowerColour.clearTones();
        }
        look = next;
        vertical = up;
        width = w;
        height = h;
        accel = a;
        regen = r;
        if (changed && meter) {
            plan = PowerMeter.plan(next, w, h, PowerInk.nightTokens(night, stand), a, r, peak, 1, rise);
        }
        return changed;
    }

    /** The look this place draws: the one given, or (when its Visibility differs) a copy carrying the place's own, made again only for another look or another value. */
    private PowerBar.Look lifted(PowerBar.Look next) {
        if (next.vis == pendingVis && next.op == pendingOp && next.hudLook == pendingLookId) {
            return next;
        }
        if (liftedFrom != next || liftedTo.vis != pendingVis || liftedTo.op != pendingOp || liftedTo.hudLook != pendingLookId) {
            liftedFrom = next;
            liftedTo = next.withPlace(pendingVis, pendingOp, pendingLookId);
        }
        return liftedTo;
    }

    private static boolean same(PowerBar.Look a, PowerBar.Look b) {
        return a.corner == b.corner && a.style == b.style && a.fill == b.fill && a.accelColour == b.accelColour && a.regenColour == b.regenColour
                && a.track == b.track && a.labels == b.labels && a.marks == b.marks && a.hudLook == b.hudLook
                && a.edgeAt == b.edgeAt && a.edgeThick == b.edgeThick && a.edgeLen == b.edgeLen && a.edgePos == b.edgePos && a.edgeStr == b.edgeStr && a.edgeReach == b.edgeReach
                && a.segs == b.segs
                && a.show == b.show && a.riseGlow == b.riseGlow && a.riseStr == b.riseStr && a.levelColour == b.levelColour && a.fullColour == b.fullColour && a.fullRegen == b.fullRegen && a.stand == b.stand && a.cut == b.cut && a.brake == b.brake && a.vis == b.vis && a.op == b.op;
    }

    /** Draws the bar or the meter with its top-left corner at {@code x}, {@code y}. */
    void draw(Canvas c, float x, float y) {
        if (look == null) {
            return;
        }
        if (edgeBox != null) {
            int[] flat = PowerEdge.flatColours(look, accel, regen);
            edgeDraw.prepare(flat[0], flat[1]);
            edgeDraw.draw(c, look, look.op, edgeArea, PowerEdge.boxesOf(edgeBox), look.edgeIn, accel, regen);
            return;
        }
        if (meter) {
            c.save();
            c.translate(x, y);
            replay(c);
            c.restore();
            return;
        }
        float thick = vertical ? width : height;
        float radius = PowerBar.radius(thick, look.corner);
        c.save();
        c.translate(x, y);
        if (stand) {
            // every part's glow first, so none darkens a part drawn before it (power-bar D26a)
            glowPass = true;
            body(c, thick, radius);
            glowPass = false;
        }
        body(c, thick, radius);
        c.restore();
    }

    private void body(Canvas c, float thick, float radius) {
        if (PowerBar.cells(look.style, thick)) {
            cells(c, thick);
        } else {
            solid(c, radius);
        }
    }

    /** Replays the meter's plan, op by op: nothing is decided here. */
    void replay(Canvas c) {
        if (stand) {
            // all the glow copies come before the first part, outer to inner for each part
            paint.setStrokeJoin(Paint.Join.ROUND);
            for (int i = 0; i < plan.size(); i++) {
                glow(c, i);
            }
        }
        for (int i = 0; i < plan.size(); i++) {
            PowerMeter.Op o = plan.get(i);
            if (outlined(o)) {
                outline(c, o);
            }
            ink(o.colour);
            if (o.kind == PowerMeter.ARC) {
                arc(c, o, o.stroke);
            } else if (o.kind == PowerMeter.CIRCLE) {
                paint.setStyle(o.stroke > 0 ? Paint.Style.STROKE : Paint.Style.FILL);
                paint.setStrokeWidth(o.stroke);
                c.drawCircle(o.x, o.y, o.a, paint);
            } else if (o.kind == PowerMeter.CLIPPED) {
                paint.setStyle(Paint.Style.FILL);
                paint.setStrokeWidth(0);
                c.save();
                if (o.round) {
                    c.clipRect(o.x, o.d, o.a, o.stroke);
                } else {
                    c.clipRect(o.d, o.y, o.stroke, o.b);
                }
                rect.set(o.x, o.y, o.a, o.b);
                c.drawRoundRect(rect, o.c, o.c, paint);
                c.restore();
            } else if (o.kind == PowerMeter.RECT) {
                paint.setStyle(o.stroke > 0 ? Paint.Style.STROKE : Paint.Style.FILL);
                paint.setStrokeWidth(o.stroke);
                rect.set(o.x, o.y, o.a, o.b);
                if (stand && o.stroke > 0) {
                    paint.setStrokeJoin(Paint.Join.MITER);
                }
                c.drawRoundRect(rect, o.c, o.c, paint);
                if (stand && o.stroke > 0) {
                    paint.setStrokeJoin(Paint.Join.ROUND);
                }
            } else if (o.kind == PowerMeter.LINE) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(o.stroke);
                paint.setStrokeCap(o.round ? Paint.Cap.ROUND : Paint.Cap.BUTT);
                c.drawLine(o.x, o.y, o.a, o.b, paint);
            } else if (o.kind == PowerMeter.FLAG) {
                paint.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(o.x, o.y);
                path.lineTo(o.a, o.b);
                path.lineTo(o.c, o.d);
                path.close();
                c.drawPath(path, paint);
            } else {
                paint.setStyle(Paint.Style.FILL);
                if (stand) {
                    ink(PowerColour.textTone(o.colour));
                }
                textFace(o);
                c.drawText(o.text, o.x, o.y, paint);
            }
        }
        paint.setStyle(Paint.Style.FILL);
        if (stand) {
            paint.setStrokeJoin(Paint.Join.MITER);
        }
    }

    private void solid(Canvas c, float radius) {
        rect.set(0, 0, width, height);
        shape(c, radius, PowerBar.trackColour(look.track, look.vis));
        float[][] bands = PowerBar.bands(vertical, width, height, accel, regen, look.show);
        // Each band is the track's rounded shape cut to the band, so a full band ends in the track's own corner and never past it
        fill(c, bands[0], PowerColour.barAt(look, true, accel), radius);
        fill(c, bands[1], PowerColour.barAt(look, false, regen), radius);
    }

    private void fill(Canvas c, float[] b, int colour, float radius) {
        if (b[2] <= b[0] || b[3] <= b[1]) {
            return;
        }
        rect.set(0, 0, width, height);
        if (glowPass) {
            halo(c, radius, colour, b);
            return;
        }
        if (stand && outlineOf(colour)) {
            ink(PowerInk.outline(colour));
            c.save();
            c.clipRect(b[0] - outlinePx, b[1] - outlinePx, b[2] + outlinePx, b[3] + outlinePx);
            rect.set(-outlinePx, -outlinePx, width + outlinePx, height + outlinePx);
            c.drawRoundRect(rect, radius + outlinePx, radius + outlinePx, paint);
            c.restore();
            rect.set(0, 0, width, height);
        }
        ink(colour);
        c.save();
        c.clipRect(b[0], b[1], b[2], b[3]);
        c.drawRoundRect(rect, radius, radius, paint);
        c.restore();
    }

    /** An arc op stroked {@code width} wide in the paint's colour: the one place an arc is drawn, for the op itself and for its outline. */
    private void arc(Canvas c, PowerMeter.Op o, float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setStrokeCap(o.round ? Paint.Cap.ROUND : Paint.Cap.BUTT);
        rect.set(o.x - o.a, o.y - o.a, o.x + o.a, o.y + o.a);
        c.drawArc(rect, o.b - Theme.POWER_METER_UP_DEG, o.c, false, paint);
    }

    /** Whether a meter op is outlined: Stand out is on, the op is a fill or a mark (by its type, power-bar D26b 3), and its colour reads under 3:1 against the glow (power-bar D26a). */
    private boolean outlined(PowerMeter.Op o) {
        return stand && (o.part == PowerMeter.PART_FILL || o.part == PowerMeter.PART_MARK) && outlineOf(o.colour);
    }

    /** Whether a fill or mark of this colour is outlined: never with the choice Off, always with Always, else where its colour needs it (power-bar D26c). */
    private boolean outlineOf(int colour) {
        return outlineMode == Theme.POWER_OUTLINE_ALWAYS || outlineMode != Theme.POWER_OUTLINE_OFF && PowerInk.outlined(colour, night);
    }

    /** The outline of one filled part of a meter, drawn under it (power-bar D26a): the part again in the outline colour, wider by the outline's width on each side. */
    private void outline(Canvas c, PowerMeter.Op o) {
        float grow = 2 * outlinePx;
        ink(PowerInk.outlineOf(o.colour));
        if (o.kind == PowerMeter.ARC) {
            arc(c, o, o.stroke + grow);
        } else if (o.kind == PowerMeter.LINE) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(o.stroke + grow);
            paint.setStrokeCap(o.round ? Paint.Cap.ROUND : Paint.Cap.BUTT);
            c.drawLine(o.x, o.y, o.a, o.b, paint);
        } else if (o.kind == PowerMeter.CIRCLE) {
            paint.setStyle(o.stroke > 0 ? Paint.Style.STROKE : Paint.Style.FILL);
            paint.setStrokeWidth(o.stroke > 0 ? o.stroke + grow : 0);
            c.drawCircle(o.x, o.y, o.stroke > 0 ? o.a : o.a + outlinePx, paint);
        } else if (o.kind == PowerMeter.FLAG) {
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeWidth(grow);
            flag(c, o, 0);
        } else if (o.kind == PowerMeter.RECT || o.kind == PowerMeter.CLIPPED) {
            boolean framed = o.kind == PowerMeter.RECT && o.stroke > 0;
            paint.setStyle(framed ? Paint.Style.STROKE : Paint.Style.FILL);
            paint.setStrokeWidth(framed ? o.stroke + grow : 0);
            c.save();
            if (o.kind == PowerMeter.CLIPPED) {
                if (o.round) {
                    c.clipRect(o.x - outlinePx, o.d, o.a + outlinePx, o.stroke);
                } else {
                    c.clipRect(o.d, o.y - outlinePx, o.stroke, o.b + outlinePx);
                }
            }
            float pad = framed ? 0 : outlinePx;
            rect.set(o.x - pad, o.y - pad, o.a + pad, o.b + pad);
            if (framed) {
                paint.setStrokeJoin(Paint.Join.MITER);
            }
            c.drawRoundRect(rect, o.c + pad, o.c + pad, paint);
            if (framed) {
                paint.setStrokeJoin(Paint.Join.ROUND);
            }
            c.restore();
        }
    }

    /** The triangle of a flag op, moved down by {@code dy}, drawn in the paint as it is. */
    private void flag(Canvas c, PowerMeter.Op o, float dy) {
        path.reset();
        path.moveTo(o.x, o.y + dy);
        path.lineTo(o.a, o.b + dy);
        path.lineTo(o.c, o.d + dy);
        path.close();
        c.drawPath(path, paint);
    }

    /** A text op's face, size and alignment in the paint: the one place they are set, for the text and for its glow. */
    private void textFace(PowerMeter.Op o) {
        paint.setTypeface(o.bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        paint.setTextSize(o.a);
        paint.setTextAlign(o.align == PowerMeter.LEFT ? Paint.Align.LEFT : o.align == PowerMeter.RIGHT ? Paint.Align.RIGHT : Paint.Align.CENTER);
    }

    /* ------------------------------------------------------------------ the glow (power-bar D26a, D26b) */

    /** How far glow copy {@code ring} (0 the widest) grows its part, in pixels. */
    private float growPx(int ring) {
        return (float) (Theme.POWER_HALO_GROW_DP[ring] * density);
    }

    /** How far glow copy {@code ring} sits below its part, in pixels: the outer copies read as a shadow, the innermost as a rim. */
    private float dropPx(int ring) {
        return ring < Theme.POWER_HALO_GROW_DP.length - 1 ? (float) (Theme.POWER_HALO_DROP_DP * density) : 0;
    }

    /** The colour of glow copy {@code ring} under a part of {@code part}'s colour: the glow's black at the copy's alpha for this mode times the part's own alpha (D26b 5). */
    private int haloColour(int ring, int part) {
        double own = ((part >>> Theme.POWER_ALPHA_SHIFT) & Theme.ALPHA_MAX) / (double) Theme.ALPHA_MAX;
        // the strength scales every ring's alpha, which never goes over 1 (D26c)
        double alpha = Math.min(1, Theme.POWER_HALO_ALPHA[night ? 1 : 0][ring] * glowPct / Theme.PERCENT);
        long a = Math.round(Theme.ALPHA_MAX * alpha * own);
        return (Theme.POWER_HALO_COLOUR & Theme.POWER_ALPHA_KEEP) | ((int) a << Theme.POWER_ALPHA_SHIFT);
    }

    /** The op of op {@code i}'s group before it ({@code step} -1) or after it (1), or -1: its pieces are one shape, so the glow has no seam and no overlap between them (power-bar D26d). */
    private int peer(int i, int step) {
        int group = plan.get(i).group;
        if (group == 0) {
            return -1;
        }
        for (int j = i + step; j >= 0 && j < plan.size(); j += step) {
            if (plan.get(j).group == group) {
                return j;
            }
        }
        return -1;
    }

    /** The glow of op {@code i} of the plan: three black copies of the part grown by the Theme steps, widest first; none for a cut, a glass panel or a soft part. */
    private void glow(Canvas c, int i) {
        PowerMeter.Op o = plan.get(i);
        if (o.part == PowerMeter.PART_CUT || o.part == PowerMeter.PART_GLASS || o.part == PowerMeter.PART_SOFT) {
            return;
        }
        int next = peer(i, 1);
        int prev = peer(i, -1);
        boolean after = next >= 0;
        boolean before = prev >= 0;
        // The pieces of one arc are one arc to the glow: its first piece draws it, over the whole run, with the run's own end caps and one alpha (power-bar D26e)
        int last = i;
        if (o.kind == PowerMeter.ARC && o.group > 0) {
            if (before) {
                return;
            }
            for (int j = next; j >= 0; j = peer(j, 1)) {
                last = j;
            }
        }
        for (int ring = 0; ring < Theme.POWER_HALO_GROW_DP.length; ring++) {
            int colour = haloColour(ring, o.colour);
            if ((colour >>> Theme.POWER_ALPHA_SHIFT) == 0) {
                continue;
            }
            float g = growPx(ring);
            float span = g + g;
            float dy = dropPx(ring);
            ink(colour);
            if (o.kind == PowerMeter.ARC) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(o.stroke + span);
                // one arc over the whole run, in the run's own end caps: a round end's cap grows it by g already, a butt end is grown by g along the arc
                float sweep = plan.get(last).b + plan.get(last).c - o.b;
                paint.setStrokeCap(o.round ? Paint.Cap.ROUND : Paint.Cap.BUTT);
                float turn = o.a <= 0 || o.round ? 0 : (float) Math.toDegrees(g / o.a) * (sweep < 0 ? -1 : 1);
                rect.set(o.x - o.a, o.y - o.a + dy, o.x + o.a, o.y + o.a + dy);
                c.drawArc(rect, o.b - Theme.POWER_METER_UP_DEG - turn, sweep + turn + turn, false, paint);
            } else if (o.kind == PowerMeter.LINE) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(o.stroke + span);
                paint.setStrokeCap(o.round ? Paint.Cap.ROUND : Paint.Cap.BUTT);
                float dx = o.a - o.x;
                float dv = o.b - o.y;
                float len = (float) Math.sqrt(dx * dx + dv * dv);
                float ux = o.round || len <= 0 ? 0 : g * dx / len;
                float uy = o.round || len <= 0 ? 0 : g * dv / len;
                c.drawLine(o.x - ux, o.y - uy + dy, o.a + ux, o.b + uy + dy, paint);
            } else if (o.kind == PowerMeter.CIRCLE) {
                paint.setStyle(o.stroke > 0 ? Paint.Style.STROKE : Paint.Style.FILL);
                paint.setStrokeWidth(o.stroke > 0 ? o.stroke + span : 0);
                c.drawCircle(o.x, o.y + dy, o.stroke > 0 ? o.a : o.a + g, paint);
            } else if (o.kind == PowerMeter.CLIPPED) {
                paint.setStyle(Paint.Style.FILL);
                paint.setStrokeWidth(0);
                c.save();
                // the clip is grown across the shape and, at the ends of the whole shape, along it; a seam between two pieces is where the next begins, so the lap is not glowed twice (power-bar D26d)
                float lo = before ? 0 : g;
                float far = after ? plan.get(next).d : o.stroke + g;
                if (o.round) {
                    c.clipRect(o.x - g, o.d - lo + dy, o.a + g, far + dy);
                } else {
                    c.clipRect(o.d - lo, o.y - g + dy, far, o.b + g + dy);
                }
                rect.set(o.x - g, o.y - g + dy, o.a + g, o.b + g + dy);
                c.drawRoundRect(rect, o.c + g, o.c + g, paint);
                c.restore();
            } else if (o.kind == PowerMeter.RECT) {
                boolean framed = o.stroke > 0;
                paint.setStyle(framed ? Paint.Style.STROKE : Paint.Style.FILL);
                paint.setStrokeWidth(framed ? o.stroke + span : 0);
                float pad = framed ? 0 : g;
                rect.set(o.x - pad, o.y - pad + dy, o.a + pad, o.b + pad + dy);
                if (framed) {
                    // a frame keeps its square corners: the round join of the glow is for flags and text (power-bar D26d)
                    paint.setStrokeJoin(Paint.Join.MITER);
                }
                c.drawRoundRect(rect, o.c + pad, o.c + pad, paint);
                if (framed) {
                    paint.setStrokeJoin(Paint.Join.ROUND);
                }
            } else if (o.kind == PowerMeter.FLAG) {
                paint.setStyle(Paint.Style.FILL_AND_STROKE);
                paint.setStrokeWidth(span);
                flag(c, o, dy);
            } else {
                // a text's glow is its glyphs stroked wide, in the text's own face
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(span);
                textFace(o);
                c.drawText(o.text, o.x, o.y + dy, paint);
            }
        }
    }

    /** One bar shape in {@code rect} with this corner radius: its glow while the glow is drawn, else the shape in {@code colour}. */
    private void shape(Canvas c, float radius, int colour) {
        if (glowPass) {
            halo(c, radius, colour, null);
            return;
        }
        ink(colour);
        c.drawRoundRect(rect, radius, radius, paint);
    }

    /**
     * The glow of the bar shape in {@code rect} (corner {@code radius}) of this colour: three black copies grown by the Theme steps, widest first, the outer ones lower; cut to
     * {@code part} (left, top, right, bottom, grown the same) when only that part of the shape is drawn. {@code rect} is as it was after.
     */
    private void halo(Canvas c, float radius, int colour, float[] part) {
        float l = rect.left;
        float t = rect.top;
        float r = rect.right;
        float b = rect.bottom;
        for (int ring = 0; ring < Theme.POWER_HALO_GROW_DP.length; ring++) {
            int halo = haloColour(ring, colour);
            if ((halo >>> Theme.POWER_ALPHA_SHIFT) == 0) {
                continue;
            }
            float g = growPx(ring);
            float dy = dropPx(ring);
            ink(halo);
            if (part != null) {
                c.save();
                c.clipRect(part[0] - g, part[1] - g + dy, part[2] + g, part[3] + g + dy);
            }
            rect.set(l - g, t - g + dy, r + g, b + g + dy);
            c.drawRoundRect(rect, radius + g, radius + g, paint);
            if (part != null) {
                c.restore();
            }
        }
        rect.set(l, t, r, b);
    }

    private void cells(Canvas c, float thick) {
        if (look.show != PowerBar.SHOW_BOTH) {
            oneSideCells(c, thick);
            return;
        }
        int n = look.segs;
        int litAccel = PowerBar.lit(accel, n);
        int litRegen = PowerBar.lit(regen, n);
        float gap = PowerBar.gap(thick, (vertical ? height : width) / (2 * n));
        float radius = PowerBar.radius(thick, look.corner) / 2;
        for (int i = 0; i < 2 * n; i++) {
            float[] r = PowerBar.cell(vertical, width, height, n, i, gap);
            if (look.fill == PowerBar.SMOOTH) {
                smooth(c, r, i, radius);
                continue;
            }
            int state = PowerBar.cellState(vertical, n, i, litAccel, litRegen);
            rect.set(r[0], r[1], r[2], r[3]);
            if (state == PowerBar.CELL_OFF) {
                shape(c, radius, PowerBar.trackColour(look.track, look.vis));
                continue;
            }
            cellFill(c, state == PowerBar.CELL_ACCEL, (state == PowerBar.CELL_ACCEL ? accel : regen), radius);
        }
    }

    /** The cells with one side shown (M9a): all of them are that side's, lit from the start. */
    private void oneSideCells(Canvas c, float thick) {
        int n = look.segs;
        int total = 2 * n;
        boolean accelSide = look.show == PowerBar.SHOW_ACCEL;
        double share = accelSide ? accel : regen;
        int lit = PowerBar.lit(share, total);
        float gap = PowerBar.gap(thick, (vertical ? height : width) / total);
        float radius = PowerBar.radius(thick, look.corner) / 2;
        for (int i = 0; i < total; i++) {
            float[] r = PowerBar.cell(vertical, width, height, n, i, gap);
            rect.set(r[0], r[1], r[2], r[3]);
            if (look.fill == PowerBar.SMOOTH) {
                shape(c, radius, PowerBar.trackColour(look.track, look.vis));
                double fill = PowerBar.cellFill(share, total, PowerBar.fromStart(vertical, total, i));
                if (fill > 0) {
                    float[] part = PowerBar.onePart(vertical, r, fill);
                    clippedFill(c, part, accelSide, share, radius);
                }
                continue;
            }
            if (PowerBar.oneState(vertical, total, i, lit, accelSide) == PowerBar.CELL_OFF) {
                shape(c, radius, PowerBar.trackColour(look.track, look.vis));
            } else {
                cellFill(c, accelSide, share, radius);
            }
        }
    }

    /** One cell of a smooth bar: the empty cell, then the part its share fills, from the centre outward, in the cell's own rounded shape (power-bar D10). */
    private void smooth(Canvas c, float[] r, int index, float radius) {
        int n = look.segs;
        rect.set(r[0], r[1], r[2], r[3]);
        shape(c, radius, PowerBar.trackColour(look.track, look.vis));
        boolean accelCell = PowerBar.accelCell(vertical, n, index);
        double fill = PowerBar.cellFill(accelCell ? accel : regen, n, PowerBar.fromCentre(n, index));
        if (fill <= 0) {
            return;
        }
        float[] part = PowerBar.cellPart(vertical, n, index, r, fill);
        clippedFill(c, part, accelCell, (accelCell ? accel : regen), radius);
    }

    /** A lit cell in {@code rect}: its colour is the one its own share gives (power-bar D12), under the outline when its colour needs one (power-bar D26a). */
    private void cellFill(Canvas c, boolean accelSide, double share, float radius) {
        int colour = PowerColour.barAt(look, accelSide, share);
        if (glowPass) {
            halo(c, radius, colour, null);
            return;
        }
        if (stand && outlineOf(colour)) {
            float l = rect.left;
            float t = rect.top;
            float r = rect.right;
            float b = rect.bottom;
            ink(PowerInk.outline(colour));
            rect.set(l - outlinePx, t - outlinePx, r + outlinePx, b + outlinePx);
            c.drawRoundRect(rect, radius + outlinePx, radius + outlinePx, paint);
            rect.set(l, t, r, b);
        }
        ink(colour);
        c.drawRoundRect(rect, radius, radius, paint);
    }

    /** The lit part of the cell in {@code rect}, in the colour its own share gives, with its outline when its colour needs one. */
    private void clippedFill(Canvas c, float[] part, boolean accelSide, double share, float radius) {
        int colour = PowerColour.barAt(look, accelSide, share);
        if (glowPass) {
            halo(c, radius, colour, part);
            return;
        }
        if (stand && outlineOf(colour)) {
            float l = rect.left;
            float t = rect.top;
            float r = rect.right;
            float b = rect.bottom;
            ink(PowerInk.outline(colour));
            c.save();
            c.clipRect(part[0] - outlinePx, part[1] - outlinePx, part[2] + outlinePx, part[3] + outlinePx);
            rect.set(l - outlinePx, t - outlinePx, r + outlinePx, b + outlinePx);
            c.drawRoundRect(rect, radius + outlinePx, radius + outlinePx, paint);
            rect.set(l, t, r, b);
            c.restore();
        }
        ink(colour);
        c.save();
        c.clipRect(part[0], part[1], part[2], part[3]);
        c.drawRoundRect(rect, radius, radius, paint);
        c.restore();
    }
}
