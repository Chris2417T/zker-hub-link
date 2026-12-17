package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.List;

/**
 * The analog meter's draw plan (power-meters M8, M8a, M8c). Pure Java, no Android class: the one place that decides what the Motorsport sweep
 * looks like, as a list of ops in drawing order that {@link PowerBarDraw} replays and a JVM test reads. An arc sweep from its start to its end,
 * with the acceleration filling from the centre of the sweep toward the red end and the regeneration the other way (Show = Both); a red zone,
 * scale marks, a peak-hold flag and the figure; no needle and no shade (M8a). Everything is laid out on a board of {@link Theme#POWER_METER_W} by
 * {@link Theme#POWER_METER_H} and scaled uniformly into the box it is given, so it is never squashed; every number is a {@link Theme} value, and
 * the colours are the day or the night tokens (the HUD passes night only).
 */
final class PowerMeter {
    static final int ARC = 0;
    static final int LINE = 1;
    static final int FLAG = 2;
    static final int TEXT = 3;
    /** A filled circle, or a ring when the stroke is set (the other nineteen meters, M9). */
    static final int CIRCLE = 4;
    /** A rounded rectangle, filled, or an outline when the stroke is set. */
    static final int RECT = 5;
    /** A rounded rectangle shown only between two lines: the shape is {@code x}, {@code y}, {@code a}, {@code b} with corner {@code c}; the part is {@code d} to {@code stroke} across (down when {@code round}). */
    static final int CLIPPED = 6;
    static final int LEFT = -1;
    static final int CENTRE = 0;
    static final int RIGHT = 1;
    /**
     * What an op is, for the centre screen's glow and outline (power-bar D26a, D26b 3). FILL: a lit part of the value (bar, arc, lit cell, light, dot, tick, strip piece);
     * MARK: a tick, needle, hub, flag or pointer; TEXT: a figure or label; EMPTY: a track or a dim zone; CUT: a gap drawn in the page colour; GLASS: a slab or its frame;
     * SOFT: a glow ring, a rise glow, the Orbit comet, the Glow ring's layers. Parts of type CUT, GLASS and SOFT get no glow and no outline; FILL and MARK may get the outline.
     */
    static final int PART_FILL = 0;
    static final int PART_MARK = 1;
    static final int PART_TEXT = 2;
    static final int PART_EMPTY = 3;
    static final int PART_CUT = 4;
    static final int PART_GLASS = 5;
    static final int PART_SOFT = 6;

    private PowerMeter() {
    }

    /**
     * One drawing step. ARC: centre {@code x}, {@code y}, radius {@code a}, start angle {@code b} (degrees from straight up, clockwise) and
     * sweep {@code c}. LINE: from {@code x}, {@code y} to {@code a}, {@code b}. FLAG: a filled triangle {@code x}, {@code y}, {@code a}, {@code b},
     * {@code c}, {@code d}. TEXT: baseline start {@code x}, {@code y}, size {@code a}, {@code align}. CIRCLE: centre {@code x}, {@code y}, radius {@code a}.
     * RECT: left {@code x}, top {@code y}, right {@code a}, bottom {@code b}, corner radius {@code c}.
     */
    static final class Op {
        final int kind;
        final int colour;
        final float x;
        final float y;
        final float a;
        final float b;
        final float c;
        final float d;
        final float stroke;
        final boolean round;
        final String text;
        final int align;
        /** What the op is ({@code PART_*}); a text is {@link #PART_TEXT}, anything else a mark until the plan says otherwise. Set by the plan, never read by it. */
        int part;
        /** Non-zero for the pieces of one stepped shape (the same number in each): their glow is one, so it has no seam between them. Set by the plan, never read by it. */
        int group;
        /** A text drawn in the bold face (the tape's figure and numerals); set by the plan, never read by it. */
        boolean bold;

        Op(int kind, int colour, float x, float y, float a, float b, float c, float d, float stroke, boolean round, String text, int align) {
            this.kind = kind;
            this.colour = colour;
            this.x = x;
            this.y = y;
            this.a = a;
            this.b = b;
            this.c = c;
            this.d = d;
            this.stroke = stroke;
            this.round = round;
            this.text = text;
            this.align = align;
            this.part = kind == TEXT ? PART_TEXT : PART_MARK;
        }
    }

    /** The board angle (degrees from straight up, clockwise) at {@code t} of the whole sweep, 0 to 1. */
    static float angle(double t) {
        return (float) (Theme.POWER_METER_START + Theme.POWER_METER_SWEEP * t);
    }

    private static float px(double r, double deg) {
        return (float) (Theme.POWER_METER_CX + r * Math.sin(Math.toRadians(deg)));
    }

    private static float py(double r, double deg) {
        return (float) (Theme.POWER_METER_CY - r * Math.cos(Math.toRadians(deg)));
    }

    private static double unit(double v) {
        return v > 0 ? Math.min(1, v) : 0;
    }

    /** The text of the big figure: the share in per cent. */
    static String figure(double accel, double regen) {
        return Long.toString(Math.round(Theme.PERCENT * (accel > 0 ? unit(accel) : unit(regen))));
    }

    /** The text's width by the shared model: each character's width share of the size, wider for a capital (M8f). */
    static float textWidth(String text, float size) {
        float em = 0;
        for (int i = 0; i < text.length(); i++) {
            em += Theme.POWER_METER_CAPITALS.indexOf(text.charAt(i)) >= 0 ? Theme.POWER_METER_CAP_W : Theme.POWER_METER_CHAR_W;
        }
        return em * size;
    }

    /** The text's box by the same model: left, top, right, bottom. */
    static float[] textBounds(Op o) {
        float width = textWidth(o.text, o.a);
        float left = o.align == LEFT ? o.x : o.align == RIGHT ? o.x - width : o.x - width / 2;
        return new float[] {left, o.y - Theme.POWER_METER_ASCENT * o.a, left + width, o.y + Theme.POWER_METER_DESCENT * o.a};
    }

    /** The box an op's paint can reach, with half its stroke width and its round caps: left, top, right, bottom. */
    static float[] bounds(Op o) {
        float half = o.stroke / 2;
        switch (o.kind) {
            case TEXT:
                return textBounds(o);
            case LINE:
                return new float[] {Math.min(o.x, o.a) - half, Math.min(o.y, o.b) - half, Math.max(o.x, o.a) + half, Math.max(o.y, o.b) + half};
            case CIRCLE:
                return new float[] {o.x - o.a - half, o.y - o.a - half, o.x + o.a + half, o.y + o.a + half};
            case RECT:
                return new float[] {o.x - half, o.y - half, o.a + half, o.b + half};
            case CLIPPED:
                return o.round ? new float[] {o.x, Math.max(o.y, o.d), o.a, Math.min(o.b, o.stroke)} : new float[] {Math.max(o.x, o.d), o.y, Math.min(o.a, o.stroke), o.b};
            case FLAG:
                return new float[] {Math.min(o.x, Math.min(o.a, o.c)), Math.min(o.y, Math.min(o.b, o.d)), Math.max(o.x, Math.max(o.a, o.c)),
                    Math.max(o.y, Math.max(o.b, o.d))};
            default:
                return arcBounds(o, half);
        }
    }

    private static float[] arcBounds(Op o, float half) {
        // Starts from the centre, which is always inside the box: the box is a little wider than the arc where it is open
        double l = o.x;
        double t = o.y;
        double r = o.x;
        double bt = o.y;
        int steps = Math.max(1, (int) Math.ceil(Math.abs(o.c)));
        for (int i = 0; i <= steps; i++) {
            double deg = Math.toRadians(o.b + o.c * i / steps);
            for (int side = -1; side <= 1; side += 2) {
                double rad = o.a + side * half;
                double x = o.x + rad * Math.sin(deg);
                double y = o.y - rad * Math.cos(deg);
                l = Math.min(l, x);
                r = Math.max(r, x);
                t = Math.min(t, y);
                bt = Math.max(bt, y);
            }
        }
        if (o.round) {
            // a round cap reaches half the stroke past each end of the arc
            for (int end = 0; end <= 1; end++) {
                double deg = Math.toRadians(o.b + o.c * end);
                double x = o.x + o.a * Math.sin(deg);
                double y = o.y - o.a * Math.cos(deg);
                l = Math.min(l, x - half);
                r = Math.max(r, x + half);
                t = Math.min(t, y - half);
                bt = Math.max(bt, y + half);
            }
        }
        return new float[] {(float) l, (float) t, (float) r, (float) bt};
    }

    private static boolean inside(float[] b, float w, float h) {
        return b[0] >= 0 && b[1] >= 0 && b[2] <= w && b[3] <= h;
    }

    private static boolean meets(float[] a, float[] b) {
        return a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3];
    }

    /** Adds a text op: at least the least text size, times {@code scale}; dropped when it will not fit the box or would cover another text or the peak flag (M8e). */
    static void text(List<Op> out, String text, float x, float y, float base, float s, float scale, int align, int colour, float w, float h) {
        float size = Math.max(Theme.POWER_METER_MIN_TEXT_PX, base * s) * scale;
        Op o = new Op(TEXT, colour, x, y, size, 0, 0, 0, 0, false, text, align);
        if (!inside(textBounds(o), w, h)) {
            o = new Op(TEXT, colour, x, y, Theme.POWER_METER_MIN_TEXT_PX * scale, 0, 0, 0, 0, false, text, align);
        }
        float[] box = textBounds(o);
        if (!inside(box, w, h)) {
            return;
        }
        for (Op other : out) {
            if (other.kind == TEXT && meets(box, textBounds(other))) {
                return;
            }
            if (other.kind == FLAG && meets(box, bounds(other))) {
                return;
            }
        }
        out.add(o);
    }

    /**
     * The plan for a meter box {@code w} by {@code h} pixels: the shares are the drawn acceleration and regeneration (0 to 1) and {@code peak}
     * the peak-hold share (0 for none). {@code textScale} is the user's text size factor; {@code night} picks the night tokens.
     */
    static List<Op> plan(PowerBar.Look look, float w, float h, boolean night, double accel, double regen, double peak, float textScale) {
        return plan(look, w, h, night, accel, regen, peak, textScale, 0);
    }

    /**
     * As above with {@code rise}, the strength 0 to 1 of the growth glow the glide reports (Glow while rising, M3, M9). The other nineteen meters ({@link PowerBar#LOOK_DIAL} on) are
     * {@link PowerMeters}' plans; the sweep's own colours, colour by level and glow are here, and with both options off its plan is what it was.
     */
    static List<Op> plan(PowerBar.Look look, float w, float h, boolean night, double accel, double regen, double peak, float textScale, double rise) {
        if (look.hudLook >= PowerBar.LOOK_DIAL) {
            return PowerMeters.plan(look, w, h, night, accel, regen, textScale, rise);
        }
        List<Op> out = new ArrayList<>();
        int mode = night ? 1 : 0;
        int ink = Theme.POWER_METER_INK[mode];
        int muted = Theme.POWER_METER_MUTED[mode];
        int red = Theme.POWER_METER_RED[mode];
        float s = Math.min(w / Theme.POWER_METER_W, h / Theme.POWER_METER_H);
        float ox = (w - Theme.POWER_METER_W * s) / 2;
        float oy = (h - Theme.POWER_METER_H * s) / 2;
        float cx = ox + Theme.POWER_METER_CX * s;
        float cy = oy + Theme.POWER_METER_CY * s;
        float stroke = Theme.POWER_METER_STROKE * s;
        float half = Theme.POWER_METER_SWEEP / 2;
        // Show (M9a): with one side its fill is the whole sweep from the start
        boolean both = look.show == PowerBar.SHOW_BOTH;
        double a = look.show == PowerBar.SHOW_REGEN ? 0 : unit(accel);
        double g = look.show == PowerBar.SHOW_ACCEL ? 0 : unit(regen);
        out.add(PowerMeters.part(new Op(ARC, PowerBar.trackColour(look.track, look.vis), cx, cy, Theme.POWER_METER_R * s, angle(0), Theme.POWER_METER_SWEEP, 0, stroke, false, null, 0), PART_EMPTY));
        double zero = both ? 0.5 : 0;
        float len = both ? half : Theme.POWER_METER_SWEEP;
        double reach = both ? 0.5 : 1;
        if (a > 0) {
            if (!PowerColour.stepped(look)) {
                out.add(PowerMeters.lit(new Op(ARC, PowerColour.colourAt(look, true, a), cx, cy, Theme.POWER_METER_R * s, angle(zero), len * (float) a, 0, stroke, false, null, 0)));
            } else {
                PowerMeters.runPx(out, look, true, cx, cy, Theme.POWER_METER_R * s, stroke, angle(zero), angle(zero + reach * a), 0, a, false);
            }
        }
        if (g > 0 && !both) {
            if (!PowerColour.stepped(look)) {
                out.add(PowerMeters.lit(new Op(ARC, PowerColour.colourAt(look, false, g), cx, cy, Theme.POWER_METER_R * s, angle(0), len * (float) g, 0, stroke, false, null, 0)));
            } else {
                PowerMeters.runPx(out, look, false, cx, cy, Theme.POWER_METER_R * s, stroke, angle(0), angle(g), 0, g, false);
            }
        }
        if (g > 0 && both) {
            if (!PowerColour.stepped(look)) {
                out.add(PowerMeters.lit(new Op(ARC, PowerColour.colourAt(look, false, g), cx, cy, Theme.POWER_METER_R * s, angle(0.5 - 0.5 * g), half * (float) g, 0, stroke, false,
                        null, 0)));
            } else {
                PowerMeters.runPx(out, look, false, cx, cy, Theme.POWER_METER_R * s, stroke, angle(0.5), angle(0.5 - 0.5 * g), 0, g, false);
            }
        }
        double zone = both ? 0.5 + 0.5 * Theme.POWER_METER_RED_START : Theme.POWER_METER_RED_START;
        if (look.show != PowerBar.SHOW_REGEN) {
        out.add(new Op(ARC, red, cx, cy, Theme.POWER_METER_RED_R * s, angle(zone), Theme.POWER_METER_SWEEP * (float) (1 - zone), 0, Theme.POWER_METER_RED_W * s,
                true, null, 0));
        }
        if (look.marks) {
            for (int i = 0; i <= Theme.POWER_METER_TICKS; i++) {
                boolean odd = i % 2 == 1;
                float deg = angle(i / (double) Theme.POWER_METER_TICKS);
                float r1 = odd ? Theme.POWER_METER_TICK_R_ODD : Theme.POWER_METER_TICK_R_EVEN;
                out.add(new Op(LINE, muted, ox + px(Theme.POWER_METER_TICK_R0, deg) * s, oy + py(Theme.POWER_METER_TICK_R0, deg) * s, ox + px(r1, deg) * s,
                        oy + py(r1, deg) * s, 0, 0, (odd ? Theme.POWER_METER_TICK_W_ODD : Theme.POWER_METER_TICK_W_EVEN) * s, false, null, 0));
            }
        }
        boolean flag = peak > Theme.POWER_PEAK_MIN && look.show != PowerBar.SHOW_REGEN;
        if (flag) {
            float deg = angle(zero + reach * unit(peak));
            out.add(new Op(LINE, ink, ox + px(Theme.POWER_METER_PEAK_R0, deg) * s, oy + py(Theme.POWER_METER_PEAK_R0, deg) * s,
                    ox + px(Theme.POWER_METER_PEAK_R1, deg) * s, oy + py(Theme.POWER_METER_PEAK_R1, deg) * s, 0, 0, Theme.POWER_METER_PEAK_W * s, true, null, 0));
            // The flag is a triangle on the peak's radius: its tip at the mark's end, its base further out and across the radius
            float hx = (float) Math.cos(Math.toRadians(deg));
            float hy = (float) Math.sin(Math.toRadians(deg));
            float bx = px(Theme.POWER_METER_FLAG_R, deg);
            float by = py(Theme.POWER_METER_FLAG_R, deg);
            out.add(new Op(FLAG, ink, ox + px(Theme.POWER_METER_PEAK_R1, deg) * s, oy + py(Theme.POWER_METER_PEAK_R1, deg) * s,
                    ox + (bx - Theme.POWER_METER_FLAG_HALF * hx) * s, oy + (by - Theme.POWER_METER_FLAG_HALF * hy) * s,
                    ox + (bx + Theme.POWER_METER_FLAG_HALF * hx) * s, oy + (by + Theme.POWER_METER_FLAG_HALF * hy) * s, 0, false, null, 0));
        }
        double share = a > 0 ? a : g;
        text(out, figure(a, g), cx, cy + Theme.POWER_METER_FIGURE_DY * s, Theme.POWER_METER_FIGURE_SIZE, s, textScale, CENTRE,
                share < Theme.POWER_ZERO_SHARE ? muted : ink, w, h);
        if (look.labels) {
            if (flag) {
                text(out, Theme.POWER_METER_PEAK_TEXT + Math.round(unit(peak) * Theme.PERCENT), cx, cy + Theme.POWER_METER_PEAK_DY * s,
                        Theme.POWER_METER_PEAK_SIZE, s, textScale, CENTRE, muted, w, h);
            }
            if (look.show != PowerBar.SHOW_ACCEL) {
                text(out, Theme.POWER_METER_CHARGE_TEXT, cx - Theme.POWER_METER_SIDE_DX * s, cy + Theme.POWER_METER_SIDE_DY * s, Theme.POWER_METER_SIDE_SIZE, s,
                        textScale, LEFT, PowerColour.base(look, false), w, h);
            }
            if (look.show != PowerBar.SHOW_REGEN) {
            text(out, Theme.POWER_METER_POWER_TEXT, cx + Theme.POWER_METER_SIDE_DX * s, cy + Theme.POWER_METER_SIDE_DY * s, Theme.POWER_METER_SIDE_SIZE, s,
                    textScale, RIGHT, PowerColour.base(look, true), w, h);
            }
        }
        double glow = PowerMeters.glowOf(look, a, rise);
        if (glow > Theme.POWER_M_GLOW_MIN) {
            float deg = angle(zero + reach * a);
            int tip = PowerColour.colourAt(look, true, a);
            PowerMeters.haloPx(out, ox + px(Theme.POWER_METER_R, deg) * s, oy + py(Theme.POWER_METER_R, deg) * s,
                    Theme.POWER_METER_GLOW_R * s * (float) (Theme.POWER_M_GLOW_BASE + Theme.POWER_M_GLOW_GROW * glow), tip, glow, w, h);
        }
        return out;
    }
}
